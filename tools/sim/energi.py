# -*- coding: utf-8 -*-
"""Proever loftet fra brændkammeret (5.76).

Loftet er ét tal, `MAKS_MINUTTER = 1050`, med regnestykket i kommentaren. Det
skal skrives én gang pr. fyring, og det viste tal maa ikke love mere end
resten af budgettet.

Proeven kraever:

  1. at `braende;loft;til=1050;grund=kammer` skrives praecis én gang,
  2. at `inde + vist <= loft` i de sidste maalinger.

Koeres med: py -3 tools/sim/energi.py
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
CURVE = "kammer.csv"
LOFT = 1050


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

    linjer = [line for line in output.splitlines() if ";braende;loft;" in line]
    print("  kurve: %s" % CURVE)
    ok = len(linjer) == 1
    print(("  ok   " if ok else "  FEJL ")
          + "braende;loft skrives én gang pr. fyring (%d)" % len(linjer))
    if not ok:
        return 1
    line = linjer[0]
    match = re.search(r"braende;loft;til=(\d+);grund=(\w+)", line)
    ok = bool(match) and int(match.group(1)) == LOFT and match.group(2) == "kammer"
    print(("  ok   " if ok else "  FEJL ")
          + "loftet er %d minutter fra kammeret (%s)" % (LOFT, line.strip()[-40:]))
    fejl += 0 if ok else 1

    par = []
    for out_line in output.splitlines():
        if out_line.startswith("#"):
            continue
        dele = out_line.split("\t")
        if len(dele) < 9 or not dele[0].strip().isdigit():
            continue
        if dele[4].strip() == "-" or dele[6].strip() == "-":
            continue
        par.append((int(dele[6]), int(dele[4])))
    if len(par) < 10:
        print("  FEJL der blev ikke vist et tal nok")
        return 1

    over = [(inde, vist) for inde, vist in par
            if inde + vist > LOFT + 1]
    ok = not over
    print(("  ok   " if ok else "  FEJL ")
          + "tallet lover ikke mere end resten af budgettet")
    if not ok:
        for inde, vist in over[:5]:
            print("    inde=%d + vist=%d = %d" % (inde, vist, inde + vist))
        fejl += 1

    print("OK: energiloftet bestaaet" if fejl == 0
          else "FEJL: %d proever fejlede" % fejl)
    return 0 if fejl == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
