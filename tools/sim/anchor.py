"""Proever ankeret paa en kurve, hvor temperaturen staar stille i 60 minutter.

8/12 kl. 16.36 blev ankeret lagt paa 15.31, mens temperaturen laa fladt paa
48,9-49,2 fra 15.42 til 16.17 og foerst rejste sig derefter. Ankeret laa altsaa
36 minutter foer den maalte stigning - midt i et fladt stykke.

Proeven koerer den syntetiske kurve gennem appens EGEN kode (run.sh -> Sim) og
kraever, at ankeret ikke ligger mere end 20 minutter foer den foerste maalte
stigning paa 2 K. Det er den regel, der skal holde ankeret ude af det flade
stykke.

Koeres med: py -3 tools/sim/anchor.py  (fra repo-roden eller her)
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
CURVE = os.path.join("curves", "flad_start_60.csv")
MAX_EARLY = 20  # minutter ankeret maa ligge foer den maalte stigning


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


def first_rise(points, kelvin=2.0):
    """Det foerste minut, hvor temperaturen er kelvin grader over kurvens start."""
    start = points[0][1]
    for minute, temp in points:
        if temp >= start + kelvin:
            return minute
    return None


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
    anchors = []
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
        anchors.append((int(parts[0]), int(float(start))))
    return base, anchors


def main():
    points = curve_points()
    rise_at = first_rise(points)
    if rise_at is None:
        print("  FEJL kurven har ingen 2 K-stigning")
        return 1
    floor = rise_at - MAX_EARLY
    print("kurve=%s: fladt 0-%d min, 2 K-stigning ved %d min, gulv %d min"
          % (CURVE, points[0][0], rise_at, floor))

    output = run_sim()
    if output is None:
        return 1
    base, anchors = parse(output)
    if not anchors:
        print("  FEJL ankeret blev aldrig sat")
        return 1

    fejl = 0
    first = anchors[0]
    anchor_min = (first[1] - base) / 60.0
    print("  anker sat ved minut %d (vaerdi %d)" % (first[0], round(anchor_min)))

    ok = anchor_min >= floor
    print(("  ok   " if ok else "  FEJL ")
          + "ankeret ligger ikke mere end %d min foer stigningen (%.0f >= %d)"
          % (MAX_EARLY, anchor_min, floor))
    if not ok:
        fejl += 1

    # Ankeret maa heller ikke ligge midt i det flade stykke: kurven staar
    # stille indtil det sidste minut, hvor temperaturen stadig er inden for
    # 0,5 K af starten.
    start_temp = points[0][1]
    flat_end = 0
    for minute, temp in points:
        if minute <= rise_at and abs(temp - start_temp) <= 0.5:
            flat_end = minute
    ok = anchor_min >= flat_end - 5
    print(("  ok   " if ok else "  FEJL ")
          + "ankeret ligger ikke i det flade stykke, der slutter ved %d min"
            " (%.0f >= %d)"
          % (flat_end, anchor_min, flat_end - 5))
    if not ok:
        fejl += 1

    print("OK: ankerproeven bestaaet" if fejl == 0
          else "FEJL: %d ankerproever fejlede" % fejl)
    return 0 if fejl == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
