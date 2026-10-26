#!/usr/bin/env python3
"""Fyrtimer - tænd Blackstar-pillefyret (Styring v7) i X minutter via StokerCloud.

Appen taler med StokerClouds (uofficielle) web-API:

    GET  login.php?user=<bruger>&password=<kode>   -> {"token": "..."}
    GET  controllerdata2.php?token=<token>         -> controllerdata (JSON)
    POST updatevalue.php?name=misc.start&token=..  -> starter fyret
    POST updatevalue.php?name=misc.stop&token=..   -> stopper fyret

Timeren kører server-side: når antallet af minutter er gået, sendes misc.stop.
Kræver ingen tredjeparts-pakker - kun Python 3.9+.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parent
STATIC_DIR = ROOT / "static"
CONFIG_FILE = ROOT / "config.json"
STATE_FILE = ROOT / "state.json"

BASE_URL = "https://stokercloud.dk/v2/dataout2/"
DEFAULT_PORT = 8770
TICK_SECONDS = 5          # hvor ofte timeren kigger efter om tiden er gået
RETRY_SECONDS = 15        # pause før et mislykket stop-forsøg prøves igen
MIN_MINUTES = 1
MAX_MINUTES = 1440


class StokerError(Exception):
    """Fejl fra StokerCloud (netvaerk, login eller afvist kommando)."""


# --------------------------------------------------------------------------- #
# StokerCloud-klient
# --------------------------------------------------------------------------- #

def _request(path: str, params: dict, data: dict | None = None, timeout: int = 20):
    url = BASE_URL + path + "?" + urllib.parse.urlencode(params)
    body = urllib.parse.urlencode(data).encode() if data is not None else None
    req = urllib.request.Request(
        url, data=body, headers={"User-Agent": "Fyrtimer/1.0 (+lokal app)"}
    )
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as exc:
        raise StokerError(f"StokerCloud svarede HTTP {exc.code}") from exc
    except urllib.error.URLError as exc:
        raise StokerError(f"Kan ikke nå StokerCloud: {exc.reason}") from exc
    except TimeoutError as exc:
        raise StokerError("StokerCloud svarede ikke i tide") from exc

    raw = raw.strip()
    if not raw:
        return {}
    try:
        return json.loads(raw)
    except json.JSONDecodeError:
        raise StokerError(f"Uventet svar fra StokerCloud: {raw[:120]}")


class StokerCloud:
    """Tynd klient der holder styr på token og fornyer det ved udløb."""

    def __init__(self, config: dict):
        self.user = (config.get("user") or "").strip()
        self.password = config.get("password") or ""
        self.token = None
        self._lock = threading.Lock()

    @property
    def configured(self) -> bool:
        return bool(self.user)

    def login(self) -> str:
        if not self.user:
            raise StokerError("StokerCloud-brugernavn mangler i indstillingerne")
        params = {"user": self.user}
        if self.password:
            params["password"] = self.password
        data = _request("login.php", params)
        token = data.get("token") if isinstance(data, dict) else None
        if not token:
            message = ""
            if isinstance(data, dict):
                message = str(data.get("message") or "")
            raise StokerError(message or "Login afvist af StokerCloud")
        self.token = token
        return token

    def _call(self, path: str, data: dict | None = None):
        with self._lock:
            if not self.token:
                self.login()
            try:
                return _request(path, {"token": self.token}, data)
            except StokerError as exc:
                if "token" not in str(exc).lower():
                    raise
            # Token er udløbet - log ind igen og prøv en enkelt gang mere.
            self.login()
            return _request(path, {"token": self.token}, data)

    def controller_data(self) -> dict:
        payload = self._call("controllerdata2.php")
        if isinstance(payload, dict) and str(payload.get("status")) == "error":
            message = payload.get("message") or "ukendt fejl"
            if "token" in str(message).lower():
                with self._lock:
                    self.login()
                payload = self._call("controllerdata2.php")
            if isinstance(payload, dict) and str(payload.get("status")) == "error":
                raise StokerError(str(payload.get("message") or "fejl fra StokerCloud"))
        return payload if isinstance(payload, dict) else {}

    def start(self) -> dict:
        return self._write("misc.start")

    def stop(self) -> dict:
        return self._write("misc.stop")

    def _write(self, name: str) -> dict:
        with self._lock:
            if not self.token:
                self.login()
            token = self.token
        payload = _request(
            "updatevalue.php", {"name": name, "token": token}, {"value": "1"}
        )
        if isinstance(payload, dict) and str(payload.get("status")) == "error":
            raise StokerError(str(payload.get("message") or f"{name} blev afvist"))
        return payload if isinstance(payload, dict) else {}


# --------------------------------------------------------------------------- #
# Parsing af controllerdata (felterne kan variere lidt mellem styringer)
# --------------------------------------------------------------------------- #

def _clean_value(value):
    if isinstance(value, str):
        value = value.replace("&deg;C", "\u00b0C").replace("&deg;", "\u00b0")
        value = value.replace("&nbsp;", " ").strip()
    return value


def _walk(node):
    stack = [node]
    while stack:
        current = stack.pop()
        if isinstance(current, dict):
            yield current
            stack.extend(current.values())
        elif isinstance(current, list):
            stack.extend(current)


def _find_key(payload, key):
    for obj in _walk(payload):
        if key in obj:
            return obj[key]
    return None


def _collect_by_id(payload) -> dict:
    found = {}
    for obj in _walk(payload):
        ident = obj.get("id")
        if isinstance(ident, str) and "value" in obj:
            found.setdefault(ident, _clean_value(obj["value"]))
    return found


def _to_number(value):
    if isinstance(value, (int, float)):
        return value
    if isinstance(value, str):
        cleaned = value.replace("\u00b0C", "").replace("%", "").replace(",", ".")
        cleaned = cleaned.replace("&deg;C", "").strip().split(" ")[0]
        try:
            return float(cleaned)
        except ValueError:
            return None
    return None


def _to_bool(value):
    if isinstance(value, bool):
        return value
    if isinstance(value, (int, float)):
        return value != 0
    if isinstance(value, str):
        return value.strip().lower() in {"1", "true", "on", "ja", "running", "drift"}
    return None


def _state_text(payload) -> str:
    state = _find_key(payload, "state")
    if isinstance(state, dict):
        state = state.get("value") or state.get("text")
    if state is None:
        return ""
    text = str(_clean_value(state))
    return text.replace("state_", "tilstand ").strip()


def parse_status(payload: dict) -> dict:
    by_id = _collect_by_id(payload)
    running = _to_bool(_find_key(payload, "running"))
    status = {
        "running": running,
        "state": _state_text(payload),
        "boiler_temp": _to_number(by_id.get("boilertemp")),
        "boiler_temp_wanted": _to_number(by_id.get("-wantedboilertemp"))
        or _to_number(by_id.get("wantedboilertemp")),
        "dhw_temp": _to_number(by_id.get("dhw")),
        "dhw_temp_wanted": _to_number(by_id.get("dhwwanted")),
        "hopper": _to_number(by_id.get("hoppercontent")),
        "output_pct": _to_number(_find_key(payload, "outputpct")),
        "output_kw": _to_number(_find_key(payload, "output")),
    }
    return status


# --------------------------------------------------------------------------- #
# Konfiguration og tilstand på disk
# --------------------------------------------------------------------------- #

def load_json(path: Path, default):
    try:
        with path.open("r", encoding="utf-8") as handle:
            data = json.load(handle)
        return data if isinstance(data, type(default)) else default
    except (OSError, json.JSONDecodeError):
        return default


def save_json(path: Path, data) -> None:
    tmp = path.with_suffix(path.suffix + ".tmp")
    with tmp.open("w", encoding="utf-8") as handle:
        json.dump(data, handle, indent=2, ensure_ascii=False)
    os.replace(tmp, path)
    try:
        os.chmod(path, 0o600)
    except OSError:
        pass


# --------------------------------------------------------------------------- #
# Timer-motor
# --------------------------------------------------------------------------- #

class TimerEngine:
    """Holder styr på "tænd i X minutter" og slukker fyret når tiden er gået."""

    def __init__(self, client_provider):
        self._client_provider = client_provider
        self._lock = threading.Lock()
        self._state = load_json(STATE_FILE, {})
        self._events = []          # seneste hændelser til UI'et
        self._thread = None
        self._running = False

    # -- tilstand ---------------------------------------------------------- #
    def snapshot(self) -> dict:
        with self._lock:
            stop_at = self._state.get("stop_at")
            return {
                "active": bool(stop_at),
                "stop_at": stop_at,
                "seconds_left": max(0, int(stop_at - time.time())) if stop_at else 0,
                "minutes": self._state.get("minutes"),
                "started_at": self._state.get("started_at"),
                "last_error": self._state.get("last_error"),
                "events": self._events[-8:],
            }

    def _log(self, message: str) -> None:
        self._events.append({"at": time.time(), "message": message})
        del self._events[:-20]

    def _save(self) -> None:
        save_json(STATE_FILE, self._state)

    # -- kommandoer -------------------------------------------------------- #
    def begin(self, minutes: int) -> dict:
        client = self._client_provider()
        if not client.configured:
            raise StokerError("Sæt StokerCloud-brugernavn op først")
        client.start()
        now = time.time()
        with self._lock:
            self._state = {
                "started_at": now,
                "stop_at": now + minutes * 60,
                "minutes": minutes,
                "last_error": None,
            }
            self._save()
        self._log(f"Fyret er tændt - slukker automatisk om {minutes} min.")
        return self.snapshot()

    def stop_now(self, reason: str = "Stoppet manuelt") -> dict:
        client = self._client_provider()
        if not client.configured:
            raise StokerError("Sæt StokerCloud-brugernavn op først")
        client.stop()
        with self._lock:
            had_timer = bool(self._state.get("stop_at"))
            self._state = {}
            self._save()
        if had_timer:
            self._log(reason)
        else:
            self._log(reason + " (ingen aktiv timer)")
        return self.snapshot()

    def cancel(self) -> dict:
        with self._lock:
            self._state = {}
            self._save()
        self._log("Timeren er annulleret - fyret kører videre")
        return self.snapshot()

    # -- baggrundsløkke ---------------------------------------------------- #
    def start_background(self) -> None:
        if self._thread:
            return
        self._running = True
        self._thread = threading.Thread(target=self._loop, daemon=True, name="fyrtimer")
        self._thread.start()

    def stop_background(self) -> None:
        self._running = False

    def _loop(self) -> None:
        while self._running:
            try:
                self.tick()
            except Exception as exc:  # noqa: BLE001 - må ikke dræbe tråden
                self._log(f"Uventet fejl i timeren: {exc}")
            time.sleep(TICK_SECONDS)

    def tick(self, now: float | None = None) -> bool:
        """Sluk fyret hvis tiden er gået. Returnerer True hvis der blev sendt stop."""
        now = time.time() if now is None else now
        with self._lock:
            stop_at = self._state.get("stop_at")
            next_try = self._state.get("next_try", 0)
        if not stop_at or now < stop_at or now < next_try:
            return False

        client = self._client_provider()
        if not client.configured:
            with self._lock:
                self._state["last_error"] = "Kan ikke slukke: StokerCloud er ikke sat op"
                self._state["next_try"] = now + RETRY_SECONDS
            return False
        try:
            client.stop()
        except StokerError as exc:
            with self._lock:
                self._state["last_error"] = f"Stop mislykkedes: {exc}"
                self._state["next_try"] = now + RETRY_SECONDS
                self._save()
            self._log(f"Stop mislykkedes ({exc}) - prøver igen om {RETRY_SECONDS} s")
            return False

        with self._lock:
            self._state = {}
            self._save()
        self._log("Tiden er gået - fyret er slukket")
        return True


# --------------------------------------------------------------------------- #
# HTTP-server
# --------------------------------------------------------------------------- #

class App:
    def __init__(self):
        self.config = load_json(CONFIG_FILE, {})
        self.client = StokerCloud(self.config)
        self.timer = TimerEngine(lambda: self.client)
        self.status_cache = {"at": 0.0, "status": None, "error": None}
        self._cache_lock = threading.Lock()

    def set_config(self, user: str, password: str | None) -> None:
        self.config["user"] = user
        if password is not None:
            self.config["password"] = password
        save_json(CONFIG_FILE, self.config)
        self.client = StokerCloud(self.config)

    def status(self, force: bool = False) -> dict:
        with self._cache_lock:
            fresh = time.time() - self.status_cache["at"] < 8
            if fresh and not force:
                return self.status_cache
            payload = None
            error = None
            if not self.client.configured:
                error = "StokerCloud-brugernavn er ikke sat op endnu"
            else:
                try:
                    payload = self.client.controller_data()
                except StokerError as exc:
                    error = str(exc)
            result = {
                "at": time.time(),
                "status": parse_status(payload) if payload is not None else None,
                "error": error,
            }
            self.status_cache = result
            return result

    def invalidate(self) -> None:
        with self._cache_lock:
            self.status_cache = {"at": 0.0, "status": None, "error": None}


class Handler(BaseHTTPRequestHandler):
    app: App = None  # type: ignore[assignment]
    server_version = "Fyrtimer/1.0"

    def log_message(self, fmt, *args):  # mere stille log
        sys.stderr.write("%s - %s\n" % (self.address_string(), fmt % args))

    # -- hjaelpere --------------------------------------------------------- #
    def _send(self, code: int, body: bytes, content_type: str) -> None:
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        if self.command != "HEAD":
            self.wfile.write(body)

    def _json(self, code: int, data) -> None:
        self._send(code, json.dumps(data, ensure_ascii=False).encode("utf-8"),
                   "application/json; charset=utf-8")

    def _error(self, code: int, message: str) -> None:
        self._json(code, {"ok": False, "error": message})

    def _body(self) -> dict:
        length = int(self.headers.get("Content-Length") or 0)
        if not length:
            return {}
        try:
            data = json.loads(self.rfile.read(length).decode("utf-8"))
            return data if isinstance(data, dict) else {}
        except (json.JSONDecodeError, UnicodeDecodeError):
            return {}

    # -- routing ----------------------------------------------------------- #
    def do_GET(self):  # noqa: N802
        parsed = urllib.parse.urlparse(self.path)
        route = parsed.path
        if route in ("/", "/index.html"):
            return self._serve_static("index.html")
        if route == "/api/status":
            payload = self.app.status(force=True)
            return self._json(200, {
                "ok": payload["error"] is None,
                "error": payload["error"],
                "controller": payload["status"],
                "timer": self.app.timer.snapshot(),
                "config": {"configured": self.app.client.configured,
                           "user": self.app.config.get("user", "")},
            })
        if route == "/api/raw":
            try:
                raw = self.app.client.controller_data()
            except StokerError as exc:
                return self._error(502, str(exc))
            return self._json(200, {"ok": True, "raw": raw})
        if route == "/api/timer":
            return self._json(200, {"ok": True, "timer": self.app.timer.snapshot()})
        return self._error(404, "Ukendt sti")

    def do_POST(self):  # noqa: N802
        parsed = urllib.parse.urlparse(self.path)
        route = parsed.path
        body = self._body()
        try:
            if route == "/api/run":
                minutes = int(body.get("minutes") or 0)
                if not MIN_MINUTES <= minutes <= MAX_MINUTES:
                    return self._error(400, f"Antal minutter skal være "
                                            f"{MIN_MINUTES}-{MAX_MINUTES}")
                timer = self.app.timer.begin(minutes)
                self.app.invalidate()
                return self._json(200, {"ok": True, "timer": timer})
            if route == "/api/stop":
                timer = self.app.timer.stop_now()
                self.app.invalidate()
                return self._json(200, {"ok": True, "timer": timer})
            if route == "/api/cancel":
                return self._json(200, {"ok": True, "timer": self.app.timer.cancel()})
            if route == "/api/config":
                user = str(body.get("user") or "").strip()
                password = body.get("password")
                if not user:
                    return self._error(400, "Brugernavn må ikke være tomt")
                self.app.set_config(user, password if password is not None else None)
                payload = self.app.status(force=True)
                return self._json(200, {
                    "ok": payload["error"] is None,
                    "error": payload["error"],
                    "config": {"configured": True, "user": user},
                })
        except StokerError as exc:
            return self._error(502, str(exc))
        except ValueError:
            return self._error(400, "Ugyldigt antal minutter")
        return self._error(404, "Ukendt sti")

    def _serve_static(self, name: str) -> None:
        path = (STATIC_DIR / name).resolve()
        if not str(path).startswith(str(STATIC_DIR)) or not path.is_file():
            return self._error(404, "Fil ikke fundet")
        content_type = {"html": "text/html; charset=utf-8",
                        "css": "text/css; charset=utf-8",
                        "js": "application/javascript; charset=utf-8"}.get(
            path.suffix.lstrip("."), "application/octet-stream")
        self._send(200, path.read_bytes(), content_type)


def _default_port() -> int:
    """Port fra miljoeet, men 0/tom betyder "brug standardporten"."""
    raw = (os.environ.get("PORT") or "").strip()
    if raw.isdigit() and int(raw) > 0:
        return int(raw)
    return DEFAULT_PORT


def main() -> int:
    try:
        sys.stdout.reconfigure(encoding="utf-8")
        sys.stderr.reconfigure(encoding="utf-8")
    except (AttributeError, OSError):
        pass

    parser = argparse.ArgumentParser(description="Fyrtimer til StokerCloud")
    parser.add_argument("--port", type=int, default=_default_port())
    parser.add_argument("--host", default="127.0.0.1")
    args = parser.parse_args()

    app = App()
    Handler.app = app
    app.timer.start_background()

    server = ThreadingHTTPServer((args.host, args.port), Handler)
    host, port = server.server_address[:2]
    print(f"Fyrtimer kører på http://{host}:{port}/", flush=True)
    if not app.client.configured:
        print("Tip: sæt StokerCloud-brugernavn op i indstillingerne i web-UI'et.", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nStopper...")
    finally:
        app.timer.stop_background()
        server.server_close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
