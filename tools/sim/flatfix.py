"""Proever flad-rettelsen af et ANKER, DER ALLEREDE ER LA AST (5.72).

8/12 kl. 16.36 blev ankeret lagt paa 15.31.15 - midt i et fladt stykke og 36
minutter foer ilden. 5.71 havde en rettelse til netop det, men den var spaerret
af `fastAt <= 0`, og `fastAt` svarer paa, om der findes en hurtig stigning i
vinduet. Efter en optaending findes den altid, saa rettelsen koerte aldrig, og
ankeret blev staaende hele natten.

Proeven laaser et anker paa minut 5 i kurven (midt i det flade stykke), lader
appens egen kode koere kurven, og kraever:

  1. at der skrives `braende;anker;ret;...;grund=flad` - altsaa at rettelsen
     koerer, ogsaa naar der findes en hurtig stigning, og
  2. at det viste anker flytter sig frem til rejsningen (mindst minut 55).

Koeres med: py -3 tools/sim/flatfix.py
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
CURVE = os.path.join("curves", "flad_laast_60.csv")
FLOOR = 50  # ankeret skal mindst flyttes hertil (det flade stykke slutter ved 60)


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


def anchors(output):
    """(basis, [(minut, anker)] - alle tider hvor ankeret staar i tabellen."""
    base = None
    rows = []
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
        rows.append((int(parts[0]), (int(float(start)) - base) / 60.0))
    return base, rows


def main():
    output = run_sim()
    if output is None:
        return 1
    base, rows = anchors(output)
    if base is None or not rows:
        print("  FEJL ankeret blev aldrig vist")
        return 1

    fejl = 0
    first_from = min(a for _, a in rows)
    last_to = rows[-1][1]
    print("  anker foer rettelsen: minut %.0f, efter: minut %.0f"
          % (first_from, last_to))

    ret = [line.strip() for line in output.splitlines() if "grund=flad" in line]
    ok = len(ret) > 0
    print(("  ok   " if ok else "  FEJL ")
          + "flad-rettelsen skriver braende;anker;ret;...;grund=flad")
    if not ok:
        print("    rettelsen koerte ikke - ankeret blev staaende, som det gjorde 9/12")
        fejl += 1

    ok = last_to >= FLOOR
    print(("  ok   " if ok else "  FEJL ")
          + "ankeret blev flyttet frem til rejsningen (%.0f >= %d)"
          % (last_to, FLOOR))
    if not ok:
        fejl += 1

    ok = last_to > first_from + 20
    print(("  ok   " if ok else "  FEJL ")
          + "ankeret flyttede sig mere end 20 minutter (%.0f -> %.0f)"
          % (first_from, last_to))
    if not ok:
        fejl += 1

    print("OK: flad-proeven bestaaet" if fejl == 0
          else "FEJL: %d flad-proever fejlede" % fejl)
    return 0 if fejl == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
