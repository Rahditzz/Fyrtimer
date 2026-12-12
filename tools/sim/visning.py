# -*- coding: utf-8 -*-
"""Proever at det viste tal opfoerer sig, som det skal (5.76).

Med et fast historik-tal er der ingen glatning, klamp eller daempning tilbage.
Til gengaeld skal tre ting holde paa tre kurver:

  1. Tallet falder eller staar stille - det stiger aldrig af sig selv. Et
     enkelt hop op er tilladt: 5.78 lader klampen slippe, naar et hoejere tal
     har holdt ved i en halv time, og det hop skal have sin egen linje
     (`braende;slip;fra=..;til=..`) i loggen.
  2. Tallet er aldrig 0, naar temperaturen er over graensen.
  3. Hvert skift har sin linje i loggen (`braende;tal`).

Koeres med: py -3 tools/sim/visning.py
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
CURVES = ["varm_topop_1000.csv", "flad_883.csv", "sving_omkring_60.csv"]
THRESHOLD = 60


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


def rows(output):
    out = []
    for line in output.splitlines():
        if line.startswith("#"):
            continue
        dele = line.split("\t")
        if len(dele) < 9 or not dele[0].strip().isdigit():
            continue
        tal = dele[4].strip()
        if tal == "-":
            continue
        out.append((float(dele[1]), int(tal)))
    return out


def main():
    fejl = 0
    for curve in CURVES:
        output = run_sim(curve)
        if output is None:
            return 1
        print("  kurve: %s" % curve)
        values = rows(output)
        if len(values) < 10:
            print("  FEJL der blev ikke vist et tal nok")
            fejl += 1
            continue

        # 5.78: et hop op er kun tilladt, naar slippet selv har skrevet det.
        slip = set()
        for line in output.splitlines():
            match = re.search(r"braende;slip;fra=(\d+);til=(\d+)", line)
            if match:
                # Samme raekkefoelge som stigninger: (ny, gammel).
                slip.add((int(match.group(2)), int(match.group(1))))
        stigninger = [(values[i][1], values[i - 1][1])
                      for i in range(1, len(values))
                      if values[i][1] > values[i - 1][1]]
        ukendte = [par for par in stigninger if par not in slip]
        ok = not ukendte
        print(("  ok   " if ok else "  FEJL ")
              + "tallet stiger aldrig af sig selv (%d stigninger, %d uden slip)"
              % (len(stigninger), len(ukendte)))
        if not ok:
            for ny, gammel in ukendte[:3]:
                print("    %d -> %d" % (gammel, ny))
        fejl += 0 if ok else 1

        nul = [(temp, tal) for temp, tal in values if tal == 0 and temp > THRESHOLD]
        ok = not nul
        print(("  ok   " if ok else "  FEJL ")
              + "tallet er aldrig 0 over graensen (%d tjek)" % len(nul))
        fejl += 0 if ok else 1

        linjer = [line for line in output.splitlines() if ";braende;tal;" in line]
        tal = [tal for _, tal in values]
        skift = sum(1 for i in range(1, len(tal)) if tal[i] != tal[i - 1])
        ok = len(linjer) >= skift
        print(("  ok   " if ok else "  FEJL ")
              + "hvert skift er logget (%d skift, %d linjer)" % (skift, len(linjer)))
        fejl += 0 if ok else 1

    print("OK: visningsproeven bestaaet" if fejl == 0
          else "FEJL: %d proever fejlede" % fejl)
    return 0 if fejl == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
