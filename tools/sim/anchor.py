# -*- coding: utf-8 -*-
"""Proever ankeret paa en kurve, hvor temperaturen staar stille i 60 minutter.

5.76: ankeret findes med to regler. Krydsningen op over tom-graensen bekræfter,
at der er en ny fyring, og starten lægges ved det laveste punkt i de 120 minutter
foer. Paa en kurve, der staar fladt og saa rejser sig, er det den flade ende -
altsaa hvor ilden blev taendt - og ikke det foerste punkt i det flade stykke.

Proeven kraever derfor:

  1. at der saettes praecis ét anker,
  2. at ankeret ligger hoejst 15 minutter fra den flade endes slutning.

Maalt paa 11 rigtige fyringer: median 6 minutter, p90 15.

Koeres med: py -3 tools/sim/anchor.py
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
CURVE = os.path.join("curves", "flad_start_60.csv")
MAX_OFF = 15


def curve_points():
    points = []
    with open(os.path.join(HERE, CURVE), "r", encoding="utf-8") as f:
        for raw in f:
            line = raw.strip()
            if not line or line.startswith("#"):
                continue
            parts = line.split(";")
            if len(parts) < 2:
                continue
            points.append((int(parts[0]), float(parts[1].replace(",", "."))))
    return points


def run_sim():
    result = subprocess.run(["bash", os.path.join(HERE, "run.sh"), CURVE],
                            cwd=HERE, capture_output=True, text=True,
                            encoding="utf-8", errors="replace")
    if result.returncode != 0:
        print("  FEJL simulatoren stoppede med kode %d" % result.returncode)
        print(result.stdout[-3000:])
        print(result.stderr[-3000:])
        return None
    return result.stdout


def parse(output):
    base = None
    starts = []
    for line in output.splitlines():
        if line.startswith("# kurve="):
            m = re.search(r"basis=(\d+)", line)
            if m:
                base = int(m.group(1))
            continue
        parts = line.split("\t")
        if len(parts) < 9 or not parts[0].strip().isdigit():
            continue
        start = parts[7].strip()
        if start == "-" or base is None:
            continue
        value = int(float(start))
        if not starts or starts[-1] != value:
            starts.append(value)
    return base, starts


def main():
    points = curve_points()
    start_temp = points[0][1]
    rise_at = None
    for minute, temp in points:
        if temp >= start_temp + 2.0:
            rise_at = minute
            break
    if rise_at is None:
        print("  FEJL kurven har ingen 2 K-stigning")
        return 1
    # Den flade ende: det sidste minut inden stigningen, hvor temperaturen
    # stadig er inden for 0,5 K af starten.
    flat_end = 0
    for minute, temp in points:
        if minute <= rise_at and abs(temp - start_temp) <= 0.5:
            flat_end = minute
    print("kurve=%s: fladt 0-%d min, 2 K-stigning ved %d min"
          % (CURVE, flat_end, rise_at))

    output = run_sim()
    if output is None:
        return 1
    base, starts = parse(output)
    if not starts:
        print("  FEJL ankeret blev aldrig sat")
        return 1

    fejl = 0
    ok = len(starts) == 1
    print(("  ok   " if ok else "  FEJL ")
          + "praecis ét anker (%d)" % len(starts))
    fejl += 0 if ok else 1

    anchor_min = (starts[0] - base) / 60.0
    print("  anker sat ved minut %d" % round(anchor_min))
    ok = abs(anchor_min - flat_end) <= MAX_OFF
    print(("  ok   " if ok else "  FEJL ")
          + "ankeret ligger hoejst %d min fra den flade ende (%.0f mod %d)"
          % (MAX_OFF, anchor_min, flat_end))
    fejl += 0 if ok else 1

    print("OK: ankerproeven bestaaet" if fejl == 0
          else "FEJL: %d ankerproever fejlede" % fejl)
    return 0 if fejl == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
