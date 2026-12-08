# -*- coding: utf-8 -*-
"""Maaler hvad der skal ske, naar de 15 fyringer er naaet.

Naar `komplet` naar LEARN_COUNT (15), skifter WoodModel.predict til den
log-lineaere regression. Maalt gennem appens egen kode giver den 233-251 min
for baade en 350- og en 1010-minutters fyring. Dette værktoej afproever fire
maader at haandtere det paa, uden at roere app-koden:

  v0-nu      regressionen bruges, saa snart der er 15 (det appen goer nu)
  v1-gate    kun naar linearWins() siger, at den er bedre end vaegtningen
  v2-blend   50/50 af regression og vaegtning
  v3-gate-bl 50/50, men kun naar linearWins() siger ja

Brug (fra repoets rod):

  bash tools/sim/build.sh
  py -3 tools/sim/model.py                 # alle fire, to seed-tilstande
  py -3 tools/sim/model.py --seed-real     # kun den maalte historik
"""

import os
import re
import shutil
import subprocess
import sys

import sweep as sw

WORK = os.path.join(sw.BUILD, "model")

VARIANTS = ("v0-nu", "v1-gate", "v2-blend", "v3-gate-bl")

GATE_OLD = ("        if (usable.size() >= LEARN_COUNT) {\n"
            "            double[] means = means(usable);")
GATE_NEW = ("        if (usable.size() >= LEARN_COUNT && linearWins(burns)) {\n"
            "            double[] means = means(usable);")

BLEND_OLD = ("                if (minutes >= 20 && minutes <= 24 * 60) {\n"
             "                    return minutes;\n"
             "                }")
BLEND_NEW = ("                if (minutes >= 20 && minutes <= 24 * 60) {\n"
             "                    return 0.5 * minutes + 0.5 * weighted;\n"
             "                }")


def build(name):
    src = os.path.join(WORK, name, "src")
    classes = os.path.join(WORK, name, "classes")
    shutil.rmtree(os.path.join(WORK, name), ignore_errors=True)
    shutil.copytree(sw.BASE_SRC, src)
    path = os.path.join(src, "dk", "fyrtimer", "app", "WoodModel.java")
    with open(path, "r", encoding="utf-8", newline="") as f:
        text = f.read().replace("\r\n", "\n")
    if name in ("v1-gate", "v3-gate-bl"):
        if text.count(GATE_OLD) != 1:
            raise SystemExit("FEJL: gate-linjen blev ikke fundet")
        text = text.replace(GATE_OLD, GATE_NEW)
    if name in ("v2-blend", "v3-gate-bl"):
        if text.count(BLEND_OLD) != 1:
            raise SystemExit("FEJL: blend-linjen blev ikke fundet")
        text = text.replace(BLEND_OLD, BLEND_NEW)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)
    os.makedirs(classes, exist_ok=True)
    sources = []
    for root, _dirs, files in os.walk(src):
        for file in files:
            if file.endswith(".java"):
                sources.append(os.path.join(root, file))
    out = subprocess.run([sw.JAVAC, "-encoding", "UTF-8", "-nowarn",
                          "-cp", sw.JSON, "-d", classes] + sources,
                         capture_output=True, text=True,
                         cwd=os.path.join(WORK, name))
    if out.returncode != 0:
        print(out.stderr[-1500:])
        raise SystemExit("FEJL: %s kunne ikke kompileres" % name)
    return classes


def grab(pattern, text, group=1):
    match = re.search(pattern, text)
    return int(match.group(group)) if match else None


def run(classes, curve, extra):
    args = [sw.JAVA, "-cp", classes + os.pathsep + sw.JSON,
            "dk.fyrtimer.app.Sim", os.path.join("curves", curve),
            "1796600000"]
    out = subprocess.run(args + extra, capture_output=True, text=True,
                         cwd=sw.HERE, encoding="utf-8", errors="replace")
    if out.returncode != 0:
        raise SystemExit("FEJL %s: %s" % (curve, out.stderr[:300]))
    text = out.stdout
    return {
        "komplet": grab(r"komplet=(\d+)", text),
        "bud": grab(r"foerste gemte bud: -?\d+ min ved inde=-?\d+ "
                    r"\(total=[^)]*\) -> forudsagt -?\d+ min fra anker, "
                    r"fejl=(-?\d+) %", text),
        "ro": grab(r"roligt gemte bud: -?\d+ min fra anker ved inde=-?\d+, "
                   r"fejl=(-?\d+) %", text),
        "slut": grab(r"sidste rolige bud: -?\d+ min ved min=-?\d+ "
                     r"\(inde=-?\d+\) -> forudsagt -?\d+ min fra anker, "
                     r"fejl=(-?\d+) %", text),
    }


def summarize(rows, key):
    values = [abs(r[key]) for r in rows if r.get(key) is not None]
    if not values:
        return "-", "-", 0, 0
    ordered = sorted(values)
    return (ordered[len(ordered) // 2], max(ordered),
            sum(1 for v in values if v > 15),
            sum(1 for v in values if v > 25))


def main():
    if not os.path.isdir(sw.BASE_SRC):
        raise SystemExit("Koer bash tools/sim/build.sh foerst")
    only_real = "--seed-real" in sys.argv[1:]
    modes = [("froe", ["--seed-real"]),
             ("gaettet+2", ["--seed-extra=2"])]
    if only_real:
        modes = modes[:1]
    names = sw.curves()
    lines = ["# Hvad skal ske ved 15 fyringer?\n",
             "Foerste bud er det, appen gemmer ca. 40 min inde; roligt bud er",
             "det, den staar paa efter 180 min; slut er nedtaellingen til sidst.\n",
             "| variant | historik | foerste bud median/vaerst | over 25 % "
             "| roligt median/vaerst | slut median/vaerst |",
             "|---|---|---|---|---|---|"]
    for name in VARIANTS:
        print("== %s" % name, flush=True)
        classes = build(name)
        for mode, extra in modes:
            rows = [run(classes, curve, extra) for curve in names]
            bud = summarize(rows, "bud")
            ro = summarize(rows, "ro")
            slut = summarize(rows, "slut")
            lines.append("| %s | %s (komplet=%s) | %s/%s %% | %d/%d "
                         "| %s/%s %% | %s/%s %% |" % (
                             name, mode, rows[0]["komplet"],
                             bud[0], bud[1], bud[2], bud[3],
                             ro[0], ro[1], slut[0], slut[1]))
            print(lines[-1], flush=True)
            for curve, row in zip(names, rows):
                print("   %-22s bud=%-5s ro=%-5s slut=%-5s"
                      % (curve, row["bud"], row["ro"], row["slut"]))
    path = os.path.join(sw.HERE, "model-resultater.md")
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")
    print("Skrevet til %s" % path)


if __name__ == "__main__":
    main()
