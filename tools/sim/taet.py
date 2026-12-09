"""Proever nedtaellingen naer tom-graensen (5.72).

9/12 kl. 03.58 viste appen 179 min tilbage, mens der var 0,8 K til tom-graensen
og ilden slukkede 6 min senere. Proeven koerer en lang fyring, der gaar i staa
paa 60-62 K (curves/varm_topop_1000.csv), og kraever:

  1. at reglen skriver `braende;taet`, og
  2. at det viste tal ved sidste maaling over graensen er hoejst 60 min - foer
     5.72 stod det paa over 90.

Koeres med: py -3 tools/sim/taet.py
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
CURVE = os.path.join("curves", "varm_topop_1000.csv")
LIMIT = 60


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


def main():
    output = run_sim()
    if output is None:
        return 1

    threshold = None
    last_min = None
    last_at = None
    for line in output.splitlines():
        if line.startswith("# kurve="):
            continue
        parts = line.split("\t")
        if len(parts) < 9 or not parts[0].strip().isdigit():
            continue
        try:
            temp = float(parts[1].strip())
        except ValueError:
            continue
        bud = parts[4].strip()
        if bud == "-":
            continue
        if temp >= 60:
            last_min = int(bud)
            last_at = int(parts[0])
            threshold = temp
    if last_min is None:
        print("  FEJL der blev ikke vist et tal over graensen")
        return 1

    fejl = 0
    print("  sidste maaling over graensen: minut %d, %.1f K, vist %d min"
          % (last_at, threshold, last_min))

    lines = [line.strip() for line in output.splitlines() if "braende;taet" in line]
    ok = len(lines) > 0
    print(("  ok   " if ok else "  FEJL ") + "braende;taet skrives")
    if not ok:
        fejl += 1
    else:
        for line in lines[:3]:
            print("    " + re.sub(r"^\S+ \S+;", "", line))

    ok = last_min <= LIMIT
    print(("  ok   " if ok else "  FEJL ")
          + "det viste tal naer graensen er hoejst %d min (%d <= %d)"
          % (LIMIT, last_min, LIMIT))
    if not ok:
        fejl += 1

    print("OK: naer-graense-proeven bestaaet" if fejl == 0
          else "FEJL: %d naer-graense-proever fejlede" % fejl)
    return 0 if fejl == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
