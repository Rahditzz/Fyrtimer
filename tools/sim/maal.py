# -*- coding: utf-8 -*-
"""Maaler det viste tal mod den rigtige slutning paa alle kurver.

Hver kurve koeres gennem appens EGEN kode (Sim.java), og hvert 5. minut
sammenlignes det viste tal med de minutter, der reelt er tilbage til
temperaturen varigt falder under 60. Positiv fejl = for meget tid.

Kurverne `rigtig_10dec.csv` og `rigtig_11dec.csv` er de to fyringer fra
loggen 10.-12. december (5-min-punkter, trukket ud med tmp-prove/kurve_ud.py).

Koeres med: py -3 tools/sim/maal.py
"""
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
CURVES = os.path.join(HERE, "curves")
GRENSE = 60.0


def laes(path):
    punkter = []
    with open(path, "r", encoding="utf-8") as f:
        for raw in f:
            line = raw.strip()
            if not line or line.startswith("#"):
                continue
            dele = line.split(";")
            if len(dele) < 2:
                continue
            punkter.append((int(dele[0]), float(dele[1].replace(",", "."))))
    return punkter


def facit(punkter):
    """Minuttet, hvor temperaturen varigt falder under graensen."""
    slut = punkter[-1][0]
    fald = None
    for minute, temp in punkter:
        if temp < GRENSE:
            fald = minute
        elif fald is not None:
            # Den var over graensen igen: ikke en varig slutning.
            fald = None
    return fald if fald is not None else slut


def koer(path):
    result = subprocess.run(["bash", os.path.join(HERE, "run.sh"), path],
                            cwd=HERE, capture_output=True, text=True,
                            encoding="utf-8", errors="replace")
    if result.returncode != 0:
        raise SystemExit("FEJL: simulatoren stoppede paa %s\n%s"
                         % (path, result.stderr[-2000:]))
    return result.stdout


def rækker(tekst):
    ud = []
    for line in tekst.splitlines():
        dele = line.split("\t")
        if len(dele) < 9 or not dele[0].strip().isdigit():
            continue
        if not dele[4].strip().isdigit():
            continue
        ud.append((int(dele[0]), int(dele[4].strip())))
    return ud


def main():
    # Kurver, der starter med "prove_", er lavet for at proeve en regel og
    # taeller ikke med i maalingen af det viste tal.
    navne = sorted(n for n in os.listdir(CURVES)
                   if n.endswith(".csv") and not n.startswith("prove_"))
    print("%-26s %6s %7s %7s %6s %5s %5s" %
          ("kurve", "facit", "median", "p90", ">240", "max", "fyld"))
    alle = []
    for navn in navne:
        path = os.path.join(CURVES, navn)
        punkter = laes(path)
        slut = facit(punkter)
        tekst = koer(path)
        rows = rækker(tekst)
        fyld = tekst.count(";braende;paafyldt;")
        fejl = []
        for minute, vist in rows:
            if minute < 30:
                continue
            reelt = slut - minute
            if reelt < 0:
                continue
            fejl.append(vist - reelt)
        if not fejl:
            print("%-26s %6d %7s" % (navn[:-4], slut, "-"))
            continue
        vaerdier = sorted(fejl)
        alle.extend(vaerdier)
        print("%-26s %6d %7d %7d %6d %5d %5d"
              % (navn[:-4], slut, vaerdier[len(vaerdier) // 2],
                 vaerdier[int(0.9 * (len(vaerdier) - 1))],
                 sum(1 for v in vaerdier if abs(v) > 240),
                 max(abs(v) for v in vaerdier), fyld))
    if alle:
        vaerdier = sorted(abs(v) for v in alle)
        print("\nalle punkter: n=%d, middel absolut fejl=%.0f min, p90=%.0f min, "
              "andel over 240 min=%.0f %%"
              % (len(vaerdier), sum(vaerdier) / len(vaerdier),
                 vaerdier[int(0.9 * (len(vaerdier) - 1))],
                 100.0 * sum(1 for v in vaerdier if v > 240) / len(vaerdier)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
