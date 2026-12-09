# -*- coding: utf-8 -*-
"""Proever at et «Fyld Fyldt»-tryk slipper en gammel fyring (5.75).

9/12 kl. 20.24 stod ankeret stadig paa fyringen kl. 06:25. Temperaturen havde
kun vaeret under tom-graensen i tolv minutter, og slippet kraever tres, saa den
nye optaending kunne ikke faa ankeret - og nedtaellingen talte en fyr, der var
slukket.

Kurven har `# anker: -720` (en laas tolv timer tilbage) og `# fyld: 20` (et
tryk tyve minutter inde, sat som «hører til fyringen, der starter nu»).
Proeven kraever:

  1. at der skrives `braende;anker;slip;grund=nyt_fyr`, og
  2. at ankeret derefter flyttes af stigningen
     (`braende;anker;stigning=...;valgt=` senere end den gamle laas).

Koeres med: py -3 tools/sim/nyt_fyr.py
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
CURVE = "nyt_fyr.csv"


def run_sim(curve):
    result = subprocess.run(["bash", os.path.join(HERE, "run.sh"),
                             os.path.join("curves", curve)],
                            cwd=HERE, capture_output=True, text=True,
                            encoding="utf-8", errors="replace")
    if result.returncode != 0:
        print("  FEJL simulatoren stoppede med kode %d" % result.returncode)
        print(result.stdout[-3000:])
        print(result.stderr[-3000:])
        return None
    return result.stdout


def main():
    output = run_sim(CURVE)
    if output is None:
        return 1
    fejl = 0
    print("  kurve: %s" % CURVE)

    gamle = re.findall(r"laast anker forud: min=(-?\d+) \((-?\d+)\)", output)
    if not gamle:
        print("  FEJL kurven har ikke en laast laas")
        return 1
    gammel = int(gamle[0][1])
    print("    gammel laas: %d" % gammel)

    slip = [line for line in output.splitlines()
            if ";braende;anker;slip;grund=nyt_fyr" in line]
    ok = len(slip) == 1
    print(("  ok   " if ok else "  FEJL ")
          + "trykket slipper den gamle laas (grund=nyt_fyr, %d linjer)" % len(slip))
    if not ok:
        fejl += 1
        for line in output.splitlines():
            if ";braende;anker" in line:
                print("    " + line.strip())

    nye = []
    for line in output.splitlines():
        match = re.search(r"braende;anker;stigning=(\d+);krydsning=(\d+);valgt=(\d+)", line)
        if match:
            nye.append(int(match.group(3)))
    senere = [vaerdi for vaerdi in nye if vaerdi > gammel]
    ok = bool(senere)
    print(("  ok   " if ok else "  FEJL ")
          + "ankeret flyttes af stigningen (%d nye ankre)" % len(senere))
    if ok:
        print("    nyt anker: %d" % senere[0])
    else:
        fejl += 1

    print("OK: nyt-fyr-proeven bestaaet" if fejl == 0
          else "FEJL: %d proever fejlede" % fejl)
    return 0 if fejl == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
