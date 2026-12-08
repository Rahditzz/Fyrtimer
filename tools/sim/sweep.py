# -*- coding: utf-8 -*-
"""Parameter-sweep for braendefyrings-estimatet.

Koerer alle kurver i tools/sim/curves gennem appens egen kode for hver
kombination af de tre konstanter, der styrer, hvornaar en fyring slutter:

  END_HOLD_MINUTES   hvor laenge temperaturen skal blive under graensen,
                     foer krydsningen maa bruges som fyringens slutning
  SMOOTH_MINUTES     udjaevningen, der bruges til at finde optaending/toppen
  FLAT_MINUTES       hvor laenge det skal have vaeret stille, foer den flade
                     slutning (noodloesningen) maa tage over

App-koden i fyrtimer-android/ roeres ikke: kilderne kopieres (build.sh) og
kun i kopien erstattes de tre tal. Hver variant kompileres for sig, saa
resultaterne ikke blandes sammen.

Brug (fra repoets rod):

  bash tools/sim/build.sh
  py -3 tools/sim/sweep.py                # standard-grid
  py -3 tools/sim/sweep.py --hold 30,45   # kun de hold-vinduer

Skriver tools/sim/sweep-resultater.md.
"""

import os
import re
import shutil
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
WS = os.path.dirname(os.path.dirname(REPO))
JAVA_HOME = os.environ.get("JAVA_HOME") or os.path.join(
    WS, ".toolchain", "jdk", "jdk-17.0.21.1+2")
JAVA = os.path.join(JAVA_HOME, "bin", "java")
JAVAC = os.path.join(JAVA_HOME, "bin", "javac")

BUILD = os.path.join(HERE, "build")
BASE_SRC = os.path.join(BUILD, "src")
SWEEP = os.path.join(BUILD, "sweep")
JSON = os.path.join(HERE, "lib", "json.jar")
CURVES = os.path.join(HERE, "curves")

HOLD_GRID = [15, 30, 45, 60, 90]
SMOOTH_GRID = [20, 30, 40]
FLAT_GRID = [120, 180, 240]


def curves():
    return sorted(f for f in os.listdir(CURVES) if f.endswith(".csv"))


def patch(text, hold, smooth, flat, rawflat=False, holdsmoothed=False,
          nosmoothfall=False):
    """Erstatter de tre konstanter i kopien af WoodFire.java."""
    text = text.replace("\r\n", "\n")
    before = text
    text = re.sub(r"private static final int END_HOLD_MINUTES = \d+;",
                  "private static final int END_HOLD_MINUTES = %d;" % hold, text)
    text = re.sub(r"private static final int SMOOTH_MINUTES = \d+;",
                  "private static final int SMOOTH_MINUTES = %d;" % smooth, text)
    if "FLAT_MINUTES" not in text:
        text = text.replace(
            "private static final int END_HOLD_MINUTES = %d;" % hold,
            "private static final int END_HOLD_MINUTES = %d;\n"
            "    private static final int FLAT_MINUTES = %d;" % (hold, flat), 1)
    text = re.sub(r"private static final int FLAT_MINUTES = \d+;",
                  "private static final int FLAT_MINUTES = %d;" % flat, text)
    text = text.replace("180 * 60L", "FLAT_MINUTES * 60L")
    if rawflat:
        # Den flade slutning maa ogsaa se paa den RAA kurve: en kurve, der
        # svinger 57-63 om graensen, ser stille ud efter udjaevning, men er
        # det ikke. Ellers lukkes fyringen midt i den.
        old = ("        double high = Double.NEGATIVE_INFINITY;\n"
               "        double low = Double.POSITIVE_INFINITY;\n"
               "        for (int i = back; i <= last; i++) {\n"
               "            high = Math.max(high, smoothed[i]);\n"
               "            low = Math.min(low, smoothed[i]);\n"
               "        }\n")
        new = ("        double high = Double.NEGATIVE_INFINITY;\n"
               "        double low = Double.POSITIVE_INFINITY;\n"
               "        for (int i = back; i <= last; i++) {\n"
               "            high = Math.max(high, smoothed[i]);\n"
               "            low = Math.min(low, smoothed[i]);\n"
               "        }\n"
               "        for (int i = back; i <= last; i++) {\n"
               "            high = Math.max(high, values.get(i));\n"
               "            low = Math.min(low, values.get(i));\n"
               "        }\n")
        if old not in text:
            raise SystemExit("FEJL: flad-blokken blev ikke fundet")
        text = text.replace(old, new)
        # flatEnd skal have de raa maalinger ind, foer den kan se paa dem.
        text = re.sub(
            r"private static int flatEnd\(double\[\] smoothed, List<Long> times,\s*"
            r"int up, int threshold\)",
            "private static int flatEnd(double[] smoothed, List<Long> times,\n"
            "            List<Double> values, int up, int threshold)", text)
        text = text.replace("down = flatEnd(smoothed, times, i, threshold);",
                            "down = flatEnd(smoothed, times, values, i, threshold);")
        if "flatEnd(smoothed, times, values" not in text:
            raise SystemExit("FEJL: kaldet til flatEnd blev ikke fundet")
    SMOOTH_FALLBACK = (
        "            if (down < 0) {\n"
        "                // Ingen raa krydsning i historikken: brug den udjaevnede.\n"
        "                for (int j = i + 1; j < values.size(); j++) {\n"
        "                    if (smoothed[j] <= threshold - 1 && smoothed[j - 1] > threshold - 1) {\n"
        "                        down = j;\n"
        "                        break;\n"
        "                    }\n"
        "                }\n"
        "            }\n")
    if holdsmoothed:
        # Ogsaa den udjaevnede krydsning skal holde i END_HOLD_MINUTES, ellers
        # lukker et sving midt i fyringen den.
        new = ("            if (down < 0) {\n"
               "                int lastIdx = Math.min(values.size(), times.size()) - 1;\n"
               "                for (int j = i + 1; j < lastIdx; j++) {\n"
               "                    if (smoothed[j] <= threshold - 1 && smoothed[j - 1] > threshold - 1) {\n"
               "                        if (times.get(lastIdx) - times.get(j) < END_HOLD_MINUTES * 60L) {\n"
               "                            break;\n"
               "                        }\n"
               "                        boolean heldS = true;\n"
               "                        for (int k = j; k <= lastIdx; k++) {\n"
               "                            if (times.get(k) - times.get(j) > END_HOLD_MINUTES * 60L) {\n"
               "                                break;\n"
               "                            }\n"
               "                            if (smoothed[k] > threshold - 1) {\n"
               "                                heldS = false;\n"
               "                                break;\n"
               "                            }\n"
               "                        }\n"
               "                        if (heldS) {\n"
               "                            down = j;\n"
               "                        }\n"
               "                        break;\n"
               "                    }\n"
               "                }\n"
               "            }\n")
        if SMOOTH_FALLBACK not in text:
            raise SystemExit("FEJL: den udjaevnede slutning blev ikke fundet")
        text = text.replace(SMOOTH_FALLBACK, new)
    if nosmoothfall:
        if SMOOTH_FALLBACK not in text:
            raise SystemExit("FEJL: den udjaevnede slutning blev ikke fundet")
        text = text.replace(SMOOTH_FALLBACK, "")
    if text == before:
        raise SystemExit("FEJL: konstanterne blev ikke fundet i WoodFire.java")
    return text


def build_variant(name, hold, smooth, flat, rawflat=False, holdsmoothed=False,
                  nosmoothfall=False):
    """Kopierer kilderne, retter de tre tal og kompilerer varianten."""
    folder = os.path.join(SWEEP, name)
    src = os.path.join(folder, "src")
    classes = os.path.join(folder, "classes")
    shutil.rmtree(folder, ignore_errors=True)
    shutil.copytree(BASE_SRC, src)
    path = os.path.join(src, "dk", "fyrtimer", "app", "WoodFire.java")
    with open(path, "r", encoding="utf-8", newline="") as f:
        text = f.read()
    with open(path, "w", encoding="utf-8", newline="") as f:
        f.write(patch(text, hold, smooth, flat, rawflat, holdsmoothed,
                      nosmoothfall))
    os.makedirs(classes, exist_ok=True)
    sources = []
    for root, _dirs, files in os.walk(src):
        for file in files:
            if file.endswith(".java"):
                sources.append(os.path.join(root, file))
    result = subprocess.run([JAVAC, "-encoding", "UTF-8", "-nowarn",
                             "-cp", JSON, "-d", classes] + sources,
                            capture_output=True, text=True, cwd=folder)
    if result.returncode != 0:
        print(result.stdout[-2000:])
        print(result.stderr[-2000:])
        raise SystemExit("FEJL: varianten %s kunne ikke kompileres" % name)
    return classes


def run_curve(classes, curve, base):
    """Koerer en kurve og returnerer det, tabellen skal bruge."""
    # Sim sletter selv den gamle log og rydder historikken, saa her maa kun
    # sikres, at mappen findes - ellers ville stoejkurverne blive slettet.
    os.makedirs(os.path.join(BUILD, "tmp"), exist_ok=True)
    path = curve if os.path.isabs(curve) else os.path.join("curves", curve)
    out = subprocess.run(
        [JAVA, "-cp", classes + os.pathsep + JSON, "dk.fyrtimer.app.Sim",
         path, str(base)],
        capture_output=True, text=True, cwd=HERE,
        encoding="utf-8", errors="replace")
    if out.returncode != 0:
        raise SystemExit("FEJL for %s: %s" % (curve, out.stderr.strip()[:400]))
    return out.stdout


def number(text, pattern, group=1):
    match = re.search(pattern, text)
    return int(match.group(group)) if match else None


def measure(text, base):
    """Facit, den laerte varighed og de to bud, som kurven gav."""
    row = {}
    row["facit"] = number(text, r"kurvens facit \(filen\)=(\d+)")
    if row["facit"] is None:
        row["facit"] = number(text, r"krydsning under \d+=(\d+)")
    # Den sidste "laert;grund"-linje er fyringen, som appen endte med at
    # laere for kurvens anker. Listen (gemt;liste) skrives kun, naar den
    # aendrer sig, saa den kan ikke bruges alene.
    laert = None
    for match in re.finditer(
            r";braende;laert;grund=[^;]*;bud=-?\d+;min=(\d+);start=(\d+)", text):
        # Varigheden regnes fra fyringens start, saa den skal flyttes til
        # kurvens egen tidsakse, foer den kan holdes op mod facit.
        offset = (int(match.group(2)) - base) // 60
        laert = offset + int(match.group(1))
    if laert is None:
        for line in text.splitlines():
            if ";braende;gemt;liste=" in line:
                match = re.search(r"\b%d=(\d+)" % base, line)
                if match:
                    laert = int(match.group(1))
    row["laert"] = laert
    row["ret"] = len(re.findall(r";laert;ret;", text))
    row["flad"] = 1 if re.search(r";laert;ret;[^\r\n]*flad=true", text) else 0
    row["flad"] += text.count(";braende;laert;grund=levende;bud=0") * 0
    row["bud_fejl"] = number(
        text, r"foerste gemte bud: -?\d+ min ved inde=-?\d+ \(total=[^)]*\) "
              r"-> forudsagt -?\d+ min fra anker, fejl=(-?\d+) %")
    row["slut_fejl"] = number(
        text, r"sidste rolige bud: -?\d+ min ved min=-?\d+ \(inde=-?\d+\) "
              r"-> forudsagt -?\d+ min fra anker, fejl=(-?\d+) %")
    row["anker"] = number(text, r"anker ved min=(\d+)")
    return row


def summarize(rows):
    slut = [abs(r["slut_fejl"]) for r in rows if r["slut_fejl"] is not None]
    bud = [abs(r["bud_fejl"]) for r in rows if r["bud_fejl"] is not None]
    laert = [abs(r["laert"] - r["facit"]) * 100.0 / r["facit"]
             for r in rows if r["laert"] and r["facit"]]
    def stat(values):
        if not values:
            return (None, None, 0, 0)
        ordered = sorted(values)
        median = ordered[len(ordered) // 2]
        return (round(median), round(max(ordered)),
                sum(1 for v in values if v > 15),
                sum(1 for v in values if v > 25))
    return {"slut": stat(slut), "bud": stat(bud), "laert": stat(laert),
            "flad": sum(r["flad"] for r in rows),
            "ret": sum(r["ret"] for r in rows),
            "tidlig": sum(1 for r in rows if r["laert"] and r["facit"]
                          and r["laert"] < r["facit"] * 0.95)}


def main():
    if not os.path.isdir(BASE_SRC):
        raise SystemExit("Koer bash tools/sim/build.sh foerst")
    args = sys.argv[1:]
    holds, smooths, flats = HOLD_GRID, [30], [180]
    rawflat = "--rawflat" in args
    holdsmoothed = "--holdsmoothed" in args
    nosmoothfall = "--nosmoothfall" in args
    if "--hold" in args:
        holds = [int(v) for v in args[args.index("--hold") + 1].split(",")]
    if "--smooth" in args:
        smooths = [int(v) for v in args[args.index("--smooth") + 1].split(",")]
    if "--flat" in args:
        flats = [int(v) for v in args[args.index("--flat") + 1].split(",")]
    base = 1796600000
    names = curves()
    lines = ["# Parameter-sweep\n",
             "Hver raekke er alle %d kurver gennem appens egen kode.\n" % len(names),
             "| hold | smooth | flat | slut-fejl median/vaerst | over 15/25 % "
             "| laert-fejl median/vaerst | for tidlig | flad | ret |",
             "|---|---|---|---|---|---|---|---|---|"]
    for hold in holds:
        for smooth in smooths:
            for flat in flats:
                name = "h%d-s%d-f%d%s%s%s" % (
                    hold, smooth, flat, "-raw" if rawflat else "",
                    "-holdsm" if holdsmoothed else "",
                    "-nofb" if nosmoothfall else "")
                print("== %s" % name, flush=True)
                classes = build_variant(name, hold, smooth, flat, rawflat,
                                        holdsmoothed, nosmoothfall)
                rows = []
                for curve in names:
                    rows.append(measure(run_curve(classes, curve, base), base))
                s = summarize(rows)
                lines.append("| %d | %d | %d | %s/%s %% (n=%d) | %d/%d | %s/%s %% "
                             "| %d | %d | %d |" % (
                                 hold, smooth, flat,
                                 s["slut"][0], s["slut"][1], len(names),
                                 s["slut"][2], s["slut"][3],
                                 s["laert"][0], s["laert"][1],
                                 s["tidlig"], s["flad"], s["ret"]))
                for curve, row in zip(names, rows):
                    print("   %-22s facit=%-5s laert=%-5s slut=%-4s bud=%-4s flad=%d"
                          % (curve, row["facit"], row["laert"],
                             row["slut_fejl"], row["bud_fejl"], row["flad"]))
    path = os.path.join(HERE, "sweep-resultater.md")
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")
    print("\n".join(lines))
    print("\nSkrevet til %s" % path)


if __name__ == "__main__":
    main()
