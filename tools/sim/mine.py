# -*- coding: utf-8 -*-
"""Graver de rigtige fyringer ud af loggens historik og maaler dem.

Logfilen overskrives ved hver upload, og appen viser kun de sidste 24 timer,
saa der staar hoejst en maalbar fyring i den. Men git gemmer hver version af
filen. Dette script laegger alle versioner sammen, finder hver fyring (en
krydsning op over graensen og en varig slutning under den) og skriver dem som
kurver til tmp-prove/kurver/.

Derefter koeres hver kurve gennem appens EGEN kode (Sim.java), og det viste
tal sammenlignes med den rigtige slutning - samme maaling som maal.py, men paa
fyringer der virkelig er sket.

    py -3 tools/sim/mine.py            grav ud og maal
    py -3 tools/sim/mine.py --maal     maal de kurver, der allerede er gravet
    py -3 tools/sim/mine.py --vis      skriv kurverne, men maal ikke

Intet i repoet bliver aendret: kurverne laves i tmp-prove/kurver/.
"""
import os
import re
import subprocess
import sys
from datetime import datetime

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(REPO, "tmp-prove", "kurver")
LOG_STI = "logs/fyrtimer-log.txt"

GRENSE = 60.0
MINDST_MIN = 120        # kortere fyringer kan ikke maales fornuftigt
DVAEL_MIN = 10          # et lavt stykke skal holde ti minutter
FORSPRING_MIN = 120     # kurven starter to timer foer krydsningen
HALE_MIN = 20           # og slutter tyve minutter efter slutningen
MINDST_PUNKTER = 60
STORT_HUL_MIN = 30      # et hul i data lukker fyringen
MAKS_MIN = 1200         # laengere end kammerets 1050 min: to fyringer smeltet sammen

MAANED = ["", "jan", "feb", "mar", "apr", "maj", "jun", "jul", "aug", "sep",
          "okt", "nov", "dec"]

sys.path.insert(0, HERE)
import maal  # noqa: E402  (samme maaling som maal.py)


# ---------------------------------------------------------------- loggen

def git(*args):
    svar = subprocess.run(["git", "-C", REPO] + list(args),
                          capture_output=True, text=True,
                          encoding="utf-8", errors="replace")
    if svar.returncode != 0:
        raise SystemExit("FEJL: git %s\n%s" % (" ".join(args), svar.stderr[-800:]))
    return svar.stdout


def samples():
    """Alle temperaturpunkter fra alle versioner af loggen, eet pr. minut."""
    hashes = git("log", "--all", "--format=%H", "--", LOG_STI).split()
    punkter = {}
    for num, h in enumerate(hashes, 1):
        tekst = git("show", h + ":" + LOG_STI)
        for raw in tekst.splitlines():
            line = raw.strip()
            if "braende={" not in line:
                continue
            dele = line.split(";", 1)
            try:
                naar = datetime.strptime(dele[0], "%Y-%m-%d %H:%M:%S")
            except ValueError:
                continue
            temp = None
            m = re.search(r'"now":(-?[\d.]+)', line)
            if m:
                try:
                    temp = float(m.group(1))
                except ValueError:
                    temp = None
            if temp is None:
                m = re.search(r";temp=(-?[\d,]+)", line)
                if m:
                    temp = float(m.group(1).replace(",", "."))
            if temp is None:
                continue
            punkter[int(naar.timestamp()) // 60] = temp
        if num % 40 == 0:
            print("  ... %d af %d versioner" % (num, len(hashes)))
    return sorted(punkter.items())


def lav_runs(punkter):
    """Indeks for hvert lavt stykke, og om det varer mindst ti minutter."""
    n = len(punkter)
    run = [None] * n
    runs = []
    i = 0
    while i < n:
        if punkter[i][1] < GRENSE:
            j = i
            while (j + 1 < n and punkter[j + 1][1] < GRENSE
                   and punkter[j + 1][0] - punkter[j][0] <= STORT_HUL_MIN):
                j += 1
            runs.append((i, j))
            for k in range(i, j + 1):
                run[k] = len(runs) - 1
            i = j + 1
        else:
            i += 1
    dvael = [punkter[j][0] - punkter[i][0] >= DVAEL_MIN for i, j in runs]
    return run, runs, dvael


def find_fyringer(punkter):
    """Hver fyring: (start, slut) som indeks i punkter."""
    run, _, dvael = lav_runs(punkter)
    n = len(punkter)
    ud = []
    i = 1
    while i < n:
        if not (punkter[i][1] >= GRENSE and punkter[i - 1][1] < GRENSE):
            i += 1
            continue
        if not dvael[run[i - 1]]:
            i += 1
            continue
        # Krydsning op: find den varige slutning bagefter.
        j = i + 1
        slut = None
        while j < n:
            if punkter[j][0] - punkter[j - 1][0] > STORT_HUL_MIN:
                break
            if punkter[j][1] < GRENSE and dvael[run[j]]:
                if punkter[j][0] - punkter[i][0] >= MINDST_MIN:
                    slut = j
                break
            j += 1
        if slut is None:
            i += 1
            continue
        antal = slut - i + 1
        lang = punkter[slut][0] - punkter[i][0]
        if (antal >= MINDST_PUNKTER and lang <= MAKS_MIN
                and max(v for _, v in punkter[i:slut]) >= GRENSE + 5):
            ud.append((i, slut))
            i = slut + 1
        else:
            i += 1
    return ud


def skriv_kurve(punkter, start, slut, nummer):
    fra_min = punkter[start][0] - FORSPRING_MIN
    til_min = punkter[slut][0] + HALE_MIN
    udvalg = [(t, v) for t, v in punkter if fra_min <= t <= til_min]
    naar = datetime.fromtimestamp(punkter[start][0] * 60)
    slutter = datetime.fromtimestamp(punkter[slut][0] * 60)
    navn = "rigtig_%02d%s_%02d%02d" % (naar.day, MAANED[naar.month],
                                       naar.hour, naar.minute)
    os.makedirs(OUT, exist_ok=True)
    path = os.path.join(OUT, navn + ".csv")
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("# navn: %s\n" % navn)
        f.write("# fyring %d fra loggen: taendt %s, slut %s, %.0f min\n"
                % (nummer, naar.strftime("%d/%m %H:%M"),
                   slutter.strftime("%d/%m %H:%M"),
                   punkter[slut][0] - punkter[start][0]))
        f.write("# start: %.1f\n" % udvalg[0][1])
        f.write("# format: minut;temperatur (braende-graense 60,0)\n")
        for t, v in udvalg:
            f.write("%d;%.1f\n" % (t - fra_min, v))
    return navn, path, len(udvalg)


# ---------------------------------------------------------------- maalingen

def maal_kurve(path):
    punkter = maal.laes(path)
    slut = maal.facit(punkter)
    tekst = maal.koer(path)
    fejl = []
    for minute, vist in maal.rækker(tekst):
        if minute < 30:
            continue
        reelt = slut - minute
        if reelt < 0:
            continue
        fejl.append(vist - reelt)
    return slut, fejl


def maal_alle():
    if not os.path.isdir(OUT):
        raise SystemExit("FEJL: %s findes ikke - koer uden --maal foerst" % OUT)
    navne = sorted(n for n in os.listdir(OUT) if n.endswith(".csv"))
    print("%-20s %6s %7s %6s %6s %8s %5s" %
          ("kurve", "facit", "median", "rel", "middel", "vaerst", "n"))
    alle = []
    tegn = []
    for navn in navne:
        slut, fejl = maal_kurve(os.path.join(OUT, navn))
        if not fejl:
            print("%-20s %6d %7s" % (navn[:-4], slut, "-"))
            continue
        vaerdier = sorted(fejl)
        absol = sorted(abs(v) for v in fejl)
        alle.extend(absol)
        tegn.extend(fejl)
        median = vaerdier[len(vaerdier) // 2]
        print("%-20s %6d %7d %5.0f%% %6.0f %8d %5d"
              % (navn[:-4], slut, median, 100.0 * median / slut,
                 sum(absol) / len(absol), absol[-1], len(absol)))
    if alle:
        alle.sort()
        print("\nrigtige fyringer: n=%d, middel absolut fejl=%.0f min, "
              "p90=%.0f min, andel over 240 min=%.0f %%"
              % (len(alle), sum(alle) / len(alle),
                 alle[int(0.9 * (len(alle) - 1))],
                 100.0 * sum(1 for v in alle if v > 240) / len(alle)))
        if tegn:
            print("retning: %.0f %% af punkterne viser for meget, "
                  "middelfejl %+.0f min"
                  % (100.0 * sum(1 for v in tegn if v > 0) / len(tegn),
                     sum(tegn) / len(tegn)))
    else:
        print("\nIngen maalbare punkter.")
    return 0


def main(argv):
    if "--maal" in argv:
        return maal_alle()
    punkter = samples()
    if not punkter:
        print("FEJL: ingen temperaturpunkter i loggens historik")
        return 1
    print("logpunkter fra git: %d (fra %s til %s)"
          % (len(punkter),
             datetime.fromtimestamp(punkter[0][0] * 60).strftime("%d/%m %H:%M"),
             datetime.fromtimestamp(punkter[-1][0] * 60).strftime("%d/%m %H:%M")))
    fyringer = find_fyringer(punkter)
    print("fyringer med en rigtig slutning: %d" % len(fyringer))
    for nummer, (start, slut) in enumerate(fyringer, 1):
        navn, _, antal = skriv_kurve(punkter, start, slut, nummer)
        print("  %-20s %4d punkter  %6.0f min"
              % (navn, antal, punkter[slut][0] - punkter[start][0]))
    if "--vis" in argv:
        return 0
    return maal_alle()


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
