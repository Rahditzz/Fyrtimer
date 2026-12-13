# -*- coding: utf-8 -*-
"""Maaler om fyringens laengde foelger udetemperaturen.

Logfilerne i git indeholder baade kedeltemperaturen og DMI's udetemperatur
("out") og vind ("wind") fra brændefyr-estimatet. Dette script laegger alle
versioner sammen, finder fyringerne med samme regel som mine.py og regner
gennemsnitlig udetemperatur for hver fyring.

    py -3 tools/sim/vejr.py

Skriver kun til skaermen. Intet i repoet bliver aendret.
"""
import math
import os
import re
import subprocess
import sys
from datetime import datetime

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
LOG_STI = "logs/fyrtimer-log.txt"

sys.path.insert(0, HERE)
import mine  # noqa: E402


def git(*args):
    svar = subprocess.run(["git", "-C", REPO] + list(args),
                          capture_output=True, text=True,
                          encoding="utf-8", errors="replace")
    if svar.returncode != 0:
        raise SystemExit("FEJL: git %s\n%s" % (" ".join(args), svar.stderr[-800:]))
    return svar.stdout


def tal(tekst, noegle):
    m = re.search(r'"%s":(-?[\d.]+)' % noegle, tekst)
    if not m:
        return None
    try:
        return float(m.group(1))
    except ValueError:
        return None


def saml():
    """(minut -> (kedel, ude, vind)) fra alle versioner af loggen."""
    hashes = git("log", "--all", "--format=%H", "--", LOG_STI).split()
    punkter = {}
    for h in hashes:
        for raw in git("show", h + ":" + LOG_STI).splitlines():
            if "braende={" not in raw:
                continue
            dele = raw.strip().split(";", 1)
            try:
                naar = datetime.strptime(dele[0], "%Y-%m-%d %H:%M:%S")
            except ValueError:
                continue
            kedel = tal(raw, "now")
            if kedel is None:
                continue
            minut = int(naar.timestamp()) // 60
            gammel = punkter.get(minut, (None, None, None, None))
            punkter[minut] = (kedel,
                              tal(raw, "out") if tal(raw, "out") is not None else gammel[1],
                              tal(raw, "wind") if tal(raw, "wind") is not None else gammel[2],
                              tal(raw, "kw") if tal(raw, "kw") is not None else gammel[3])
    return punkter


def gennemsnit(vaerdier):
    brug = [v for v in vaerdier if v is not None]
    if not brug:
        return None
    return sum(brug) / len(brug)


def pearson(xs, ys):
    n = len(xs)
    if n < 3:
        return None
    mx = sum(xs) / n
    my = sum(ys) / n
    tæller = sum((x - mx) * (y - my) for x, y in zip(xs, ys))
    nx = math.sqrt(sum((x - mx) ** 2 for x in xs))
    ny = math.sqrt(sum((y - my) ** 2 for y in ys))
    if nx == 0 or ny == 0:
        return None
    return tæller / (nx * ny)


def linje(xs, ys):
    """Mindste kvadraters linje: y = a + b x."""
    n = len(xs)
    if n < 3:
        return None, None
    mx = sum(xs) / n
    my = sum(ys) / n
    over = sum((x - mx) * (y - my) for x, y in zip(xs, ys))
    under = sum((x - mx) ** 2 for x in xs)
    if under == 0:
        return None, None
    b = over / under
    return my - b * mx, b


def skriv_serie(punkter):
    """Skriver hele serien og fyringerne som CSV, saa andre kan maale paa
    dem uden at koere git igen (tmp-prove/ er ikke med i repoet)."""
    ud = os.path.join(REPO, "tmp-prove")
    os.makedirs(ud, exist_ok=True)
    with open(os.path.join(ud, "vejr-serie.csv"), "w", encoding="utf-8",
              newline="\n") as f:
        f.write("tid;minut;kedel;ude;vind;kw\n")
        for m in sorted(punkter):
            kedel, ude, vind, kw = punkter[m]
            f.write("%s;%d;%.1f;%s;%s;%s\n"
                    % (datetime.fromtimestamp(m * 60).strftime("%Y-%m-%d %H:%M"),
                       m, kedel,
                       "" if ude is None else "%.1f" % ude,
                       "" if vind is None else "%.1f" % vind,
                       "" if kw is None else "%.1f" % kw))
    return len(punkter)


def skriv_fyringer(kedel, punkter, fyringer):
    ud = os.path.join(REPO, "tmp-prove")
    os.makedirs(ud, exist_ok=True)
    sti = os.path.join(ud, "fyringer.csv")
    with open(sti, "w", encoding="utf-8", newline="\n") as f:
        f.write("nr;taendt;slut;min;ude_gns;ude_min;ude_maks;vind_gns;vind_min;vind_maks\n")
        for nummer, (start, slut) in enumerate(fyringer, 1):
            fra, til = kedel[start][0], kedel[slut][0]
            ude = [punkter[m][1] for m in sorted(punkter)
                   if fra <= m <= til and punkter[m][1] is not None]
            vind = [punkter[m][2] for m in sorted(punkter)
                    if fra <= m <= til and punkter[m][2] is not None]
            f.write("%d;%s;%s;%d;%s;%s;%s;%s;%s;%s\n"
                    % (nummer,
                       datetime.fromtimestamp(fra * 60).strftime("%Y-%m-%d %H:%M"),
                       datetime.fromtimestamp(til * 60).strftime("%Y-%m-%d %H:%M"),
                       til - fra,
                       "" if not ude else "%.1f" % gennemsnit(ude),
                       "" if not ude else "%.1f" % min(ude),
                       "" if not ude else "%.1f" % max(ude),
                       "" if not vind else "%.1f" % gennemsnit(vind),
                       "" if not vind else "%.1f" % min(vind),
                       "" if not vind else "%.1f" % max(vind)))
    return sti


def main():
    punkter = saml()
    if not punkter:
        print("FEJL: ingen punkter i loggens historik")
        return 1
    if "--skriv" in sys.argv:
        antal = skriv_serie(punkter)
        minutter = sorted(punkter)
        kedel = [(m, punkter[m][0]) for m in minutter]
        fyringer = mine.find_fyringer(kedel)
        sti = skriv_fyringer(kedel, punkter, fyringer)
        print("skrev tmp-prove/vejr-serie.csv (%d minutter) og %s (%d fyringer)"
              % (antal, os.path.relpath(sti, REPO), len(fyringer)))
        return 0
    minutter = sorted(punkter)
    kedel = [(m, punkter[m][0]) for m in minutter]
    fyringer = mine.find_fyringer(kedel)
    print("logpunkter: %d, fyringer: %d, fra %s til %s\n"
          % (len(kedel), len(fyringer),
             datetime.fromtimestamp(minutter[0] * 60).strftime("%d/%m %H:%M"),
             datetime.fromtimestamp(minutter[-1] * 60).strftime("%d/%m %H:%M")))

    print("%-6s %-12s %6s %7s %7s %7s %7s"
          % ("nr", "taendt", "min", "ude", "ude_min", "ude_maks", "vind"))
    xs, ys = [], []
    ws, wy = [], []
    for nummer, (start, slut) in enumerate(fyringer, 1):
        fra, til = kedel[start][0], kedel[slut][0]
        ude = [punkter[m][1] for m in minutter if fra <= m <= til
               and punkter[m][1] is not None]
        vind = [punkter[m][2] for m in minutter if fra <= m <= til
                and punkter[m][2] is not None]
        laengde = til - fra
        naar = datetime.fromtimestamp(fra * 60)
        gns = gennemsnit(ude)
        print("%-6d %-12s %6d %7s %7s %7s %7s"
              % (nummer, naar.strftime("%d/%m %H:%M"), laengde,
                 "-" if gns is None else "%.1f" % gns,
                 "-" if not ude else "%.1f" % min(ude),
                 "-" if not ude else "%.1f" % max(ude),
                 "-" if not vind else "%.1f" % gennemsnit(vind)))
        if gns is not None:
            xs.append(gns)
            ys.append(laengde)
        if vind:
            ws.append(gennemsnit(vind))
            wy.append(laengde)

    for navn, x, y, hvad in (("ude", xs, ys, "ude"), ("vind", ws, wy, "vind")):
        if len(x) < 3:
            continue
        r = pearson(x, y)
        a, b = linje(x, y)
        print("\n%s: par: %d, korrelation r=%s"
              % (navn, len(x), "-" if r is None else "%.2f" % r))
        if b is not None:
            print("%s-linje: min = %.0f %+.1f * %s" % (navn, a, b, hvad))
            if hvad == "ude":
                print("  (ved -2 C: %.0f min, ved -8 C: %.0f min)"
                      % (a - 2 * b, a - 8 * b))
            else:
                print("  (ved 0 m/s: %.0f min, ved 6 m/s: %.0f min)"
                      % (a, a + 6 * b))
    return 0


if __name__ == "__main__":
    sys.exit(main())
