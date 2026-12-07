# -*- coding: utf-8 -*-
"""
Genererer syntetiske braendefyrings-kurver til simulering af Fyrtimer-estimatet.

Hver kurve er en raekke knudepunkter (minut, temperatur). Der interpoleres paa
10-minutters skridt, og der laegges en lille deterministisk svingning paa, saa
kurven ligner en maalt kurve og ikke en lineal. Facit (varighed) regnes ud af
de fardige data: det er det foerste punkt, hvor temperaturen er under 60 og
bliver der.

Kurverne erstatter ikke maalte fyringer - de er lavet efter de maalte
forloeb (698, 763, 883/1005, 357 min) for at kunne proeve klamp, slip, anker,
paafyldning og flad slutning uden at vente paa vejr og fyring.
"""

import math
import os

THRESHOLD = 60.0
STEP = 10
AFTER = 60  # minutter kurven fortsaetter efter den er under graensen

OUT = os.path.dirname(os.path.abspath(__file__))


def curve(points):
    """Interpolerer knudepunkterne paa 10-minutters skridt til og med sidste punkt."""
    rows = []
    for i in range(len(points) - 1):
        (m0, t0), (m1, t1) = points[i], points[i + 1]
        m = m0
        while m < m1:
            frac = (m - m0) / float(m1 - m0)
            rows.append([m, t0 + (t1 - t0) * frac])
            m += STEP
    rows.append([points[-1][0], points[-1][1]])
    return rows


def wobble(rows, amp=0.3, period=70.0, from_min=30, only_above=61.0):
    """Lille maalt svingning - kun hvor temperaturen er klart over graensen."""
    for row in rows:
        if row[0] >= from_min and row[1] >= only_above:
            row[1] += amp * math.sin(row[0] / period * 2 * math.pi)
    return rows


def duration(rows):
    """Foerste punkt hvor temperaturen er under graensen og bliver der."""
    last_above = -1
    for row in rows:
        if row[1] >= THRESHOLD:
            last_above = row[0]
    for row in rows:
        if row[0] > last_above:
            return row[0]
    return rows[-1][0]


def write(name, note, points, amp=0.3, period=70.0, only_above=61.0):
    rows = curve(points)
    if amp > 0:
        wobble(rows, amp=amp, period=period, only_above=only_above)
    # Kurven skal fortsaette lidt efter den er under graensen.
    dur = duration(rows)
    while rows[-1][0] < dur + AFTER:
        prev = rows[-1]
        rows.append([prev[0] + STEP, prev[1] - 0.25])
    start = rows[0][1]
    top = max(r[1] for r in rows)
    path = os.path.join(OUT, name + ".csv")
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("# navn: %s\n" % name)
        f.write("# start: %.1f\n" % start)
        f.write("# top: %.1f\n" % top)
        f.write("# varighed_minutter: %d\n" % dur)
        f.write("# beskrivelse: %s\n" % note)
        f.write("# format: minut;temperatur (braende-graense 60,0)\n")
        for m, t in rows:
            f.write("%d;%.1f\n" % (m, t))
    print("%-22s start=%5.1f top=%5.1f facit=%4d min  (%d punkter)"
          % (name, start, top, dur, len(rows)))
    return name, start, top, dur


def main():
    made = []

    # 1. Kold start, normal fyldning. Appens typiske forloeb: 698 og 763 min.
    made.append(write(
        "kold_start_700",
        "Kold start 45 grader, top 78 ved 100 min, jaevnt fald til under 60 ved ca. 700 min.",
        [(0, 45.0), (10, 47.5), (20, 52.0), (30, 58.5), (40, 64.0), (50, 68.5),
         (60, 72.0), (70, 74.5), (80, 76.5), (90, 77.8), (100, 78.2),
         (150, 77.3), (200, 75.2), (300, 72.1), (400, 69.1), (500, 66.0),
         (600, 63.0), (700, 59.8), (760, 58.2)]))

    # 2. Varm top-op: den fying der gav median 59 % fejl (1005 min).
    made.append(write(
        "varm_topop_1000",
        "Varm top-op fra 46 til 80 over 120 min, derefter meget langsom ulmen til under 60 ved ca. 1000 min.",
        [(0, 46.0), (10, 47.0), (20, 49.0), (30, 52.0), (40, 56.0), (50, 60.0),
         (60, 64.0), (70, 68.0), (80, 71.5), (90, 74.5), (100, 77.0),
         (110, 79.0), (120, 80.0), (150, 79.9), (200, 79.4), (300, 76.9),
         (400, 74.5), (500, 72.1), (600, 69.7), (700, 67.3), (800, 64.8),
         (900, 62.4), (990, 60.6), (1000, 59.6), (1060, 58.4)]))

    # 3. Lille fyld: kort fying som de 357 min i loggen.
    made.append(write(
        "lille_fyld_357",
        "Lille fyldning: hurtig top 72 ved 60 min og hurtigt fald til under 60 ved ca. 350 min.",
        [(0, 46.0), (10, 49.0), (20, 54.0), (30, 60.0), (40, 66.0), (50, 70.5),
         (60, 72.0), (100, 70.5), (150, 68.2), (200, 65.9), (250, 63.5),
         (300, 61.9), (340, 60.2), (360, 59.6), (410, 57.6)]))

    # 4. Paafyldning midt i fyingen: spring paa 12 K ved 300 min.
    made.append(write(
        "paafyldning_300",
        "Som kold start, men der fyldes paa ved 300 min (+12 K), saa fyingen varer til ca. 900 min.",
        [(0, 45.0), (10, 47.5), (20, 52.0), (30, 58.5), (40, 64.0), (50, 68.5),
         (60, 72.0), (80, 76.5), (100, 78.2), (200, 75.2), (290, 72.5),
         (300, 84.5), (400, 80.4), (500, 76.3), (600, 72.2), (700, 68.1),
         (800, 64.0), (900, 60.0), (960, 57.8)],
        amp=0.0))

    # 5. Flad slutning: 883 min hvis appen tror den er ude, 1005 min i virkeligheden.
    made.append(write(
        "flad_883",
        "Faldet flader ud omkring 61-62 grader fra ca. 700 min. En flad slutning giver 883 min, den rigtige krydsning er ca. 1005 min.",
        [(0, 45.0), (10, 47.5), (20, 52.0), (30, 58.5), (40, 64.0), (50, 68.5),
         (60, 72.0), (80, 76.5), (100, 78.2), (200, 75.2), (300, 72.1),
         (400, 69.1), (500, 66.0), (600, 63.6), (700, 61.9), (780, 61.6),
         (860, 61.5), (930, 61.6), (980, 61.3), (1000, 60.6), (1010, 59.7),
         (1070, 58.2)],
        amp=0.0))

    # 6. Pillefyret holder 50 grader, derefter tager braendet over (dagens situation).
    made.append(write(
        "pille_stadig_60",
        "Pillefyret holder 50 grader de foerste 60 min, derefter tager braendet over: top 80 ved 160 min, under 60 ved ca. 800 min.",
        [(0, 50.0), (10, 50.2), (20, 50.1), (30, 50.3), (40, 50.0), (50, 50.6),
         (60, 52.0), (70, 56.0), (80, 60.5), (90, 65.0), (100, 69.0),
         (110, 72.5), (120, 75.5), (130, 77.5), (140, 79.0), (150, 79.8),
         (160, 80.0), (200, 79.2), (300, 76.0), (400, 72.8), (500, 69.6),
         (600, 66.4), (700, 63.2), (800, 60.0), (860, 58.1)]))

    # 7. Sving omkring graensen: test af klamp og slip.
    made.append(write(
        "sving_omkring_60",
        "Temperaturen svinger mellem 57 og 63 omkring graensen i to timer for den falder under ved ca. 640 min.",
        [(0, 45.0), (10, 47.5), (20, 52.0), (30, 58.5), (40, 64.0), (50, 68.5),
         (60, 72.0), (80, 76.5), (100, 78.2), (200, 75.2), (300, 71.0),
         (400, 66.5), (460, 63.0), (480, 57.5), (500, 62.8), (520, 57.2),
         (540, 62.5), (560, 57.6), (580, 62.2), (600, 57.4), (620, 61.8),
         (640, 59.2), (700, 57.6)],
        amp=0.0))

    # 8. Tapning af varmt vand midt i fyingen.
    made.append(write(
        "tapning_midt",
        "Som kold start, men et fald paa 6 K ved 400-410 min (varmtvandstapning) og genopbygning, saa fyingen varer ca. 760 min.",
        [(0, 45.0), (10, 47.5), (20, 52.0), (30, 58.5), (40, 64.0), (50, 68.5),
         (60, 72.0), (80, 76.5), (100, 78.2), (200, 75.2), (300, 72.1),
         (400, 69.1), (410, 63.0), (420, 66.0), (430, 68.0), (440, 69.0),
         (500, 67.1), (600, 64.0), (700, 60.9), (760, 59.7), (820, 57.8)],
        amp=0.3))

    print("\n%d kurver skrevet i %s" % (len(made), OUT))


if __name__ == "__main__":
    main()
