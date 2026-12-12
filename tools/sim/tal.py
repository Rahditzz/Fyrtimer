# -*- coding: utf-8 -*-
"""Proever at det viste tal kun bevæger sig roligt (5.73).

9/12 hoppede nedtællingen mellem 822 og 1054 min seks gange i fyringens
første kvarter, fordi dæmpningen trak 12 % ned og klampen trak 25 % op.
5.73 glatter det rå tal og flytter det viste tal højst et trin ad gangen.

Prøven kører tre kurver og kræver:

  1. at `braende;tal` skrives, når trinnet holder tallet tilbage, og
  2. at hvert hop, der er større end trinnet (max(5, 5 % af det forrige
     tal)), har sin egen linje i loggen med både `fra=` og `til=`. Det gælder
     også de hop, der er meningen: `braende;tal_op` (påfyldning eller slip)
     og `braende;tal;...;grund=taet` (spring mod grænsen). Står der et hop
     uden en linje, er det en fejl.

Køres med: py -3 tools/sim/tal.py
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
CURVES = ["varm_topop_1000.csv", "flad_883.csv", "sving_omkring_60.csv"]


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


def shown_values(output):
    """Det viste tal pr. måling, i den rækkefølge det blev vist."""
    values = []
    for line in output.splitlines():
        if line.startswith("# kurve="):
            continue
        parts = line.split("\t")
        if len(parts) < 9 or not parts[0].strip().isdigit():
            continue
        bud = parts[4].strip()
        if bud == "-":
            continue
        try:
            values.append((int(parts[0]), int(bud)))
        except ValueError:
            continue
    return values


def step_limit(previous):
    return max(5, int(round(0.05 * previous)))


def main():
    fejl = 0
    for curve in CURVES:
        output = run_sim(curve)
        if output is None:
            return 1
        print("  kurve: %s" % curve)

        values = shown_values(output)
        if len(values) < 10:
            print("  FEJL der blev ikke vist et tal nok")
            fejl += 1
            continue

        hops = []
        for i in range(1, len(values)):
            previous = values[i - 1][1]
            current = values[i][1]
            if abs(current - previous) > step_limit(previous) + 1:
                hops.append((values[i][0], previous, current))
        lines = [line for line in output.splitlines() if ";braende;tal;" in line]
        ok = len(lines) > 0
        print(("  ok   " if ok else "  FEJL ")
              + "braende;tal skrives (%d linjer)" % len(lines))
        if not ok:
            fejl += 1
        for line in lines[:3]:
            print("    " + re.sub(r"^\S+ \S+;", "", line.strip()))

        logged = set()
        for line in output.splitlines():
            match = re.search(r"braende;tal;fra=(\d+);onsket=\d+;til=(\d+)", line)
            if not match:
                match = re.search(r"braende;tal_op;fra=(\d+);til=(\d+)", line)
            # 5.78: klampen slipper, naar et hoejere tal har holdt ved.
            if not match:
                match = re.search(r"braende;slip;fra=(\d+);til=(\d+)", line)
            if match:
                logged.add((int(match.group(1)), int(match.group(2))))
        biggest = 0
        for i in range(1, len(values)):
            biggest = max(biggest, abs(values[i][1] - values[i - 1][1]))
        print("  stoerste hop: %d min (trin ved 1000 min = %d)"
              % (biggest, step_limit(1000)))
        missing = [hop for hop in hops if (hop[1], hop[2]) not in logged]
        ok = not missing
        print(("  ok   " if ok else "  FEJL ")
              + "%d hop over trinnet, alle med egen linje i loggen"
              % len(hops))
        if not ok:
            fejl += 1
            for minute, previous, current in missing[:5]:
                print("    minut %d: %d -> %d uden linje"
                      % (minute, previous, current))

    print("OK: rolig-tal-proeven bestaaet" if fejl == 0
          else "FEJL: %d proever fejlede" % fejl)
    return 0 if fejl == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
