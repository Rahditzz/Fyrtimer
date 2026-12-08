# -*- coding: utf-8 -*-
"""Stress-test af slutningen paa mange stoejede kurver.

De otte kurver i curves/ er perfekte. En rigtig maaling svinger 1-2 K, og
sensorfejl er ikke uafhaengig fra maaling til maaling. Dette værktoej laver
derfor N stoejede udgaver af hver kurve - AR(1)-sto ej plus en fast
forskydning pr. kurve - og maaler, hvor godt appen finder fyringens
slutning paa dem.

Facit er kurvens egen varighed (den rene kurve), ikke den stoejede: en
stoetjet kurve kan sagtens vippe under graensen et par maalinger ad gangen,
og saa ville facit flytte sig med sto ejen.

Brug (fra repoets rod):

  py -3 tools/sim/stress.py [--reps 8] [--sigma 1.0] [--rho 0.7] \
      build/sweep/h30-s30-f180/classes build/sweep/h30-s30-f180-raw/classes

Skriver tools/sim/stress-resultater.md.
"""

import math
import os
import random
import shutil
import sys

import sweep as sw

BUILD = sw.BUILD
OUT = os.path.join(BUILD, "tmp", "stress")


def read_curve(path):
    """Punkter og facit fra en kurvefil."""
    points = []
    facit = None
    with open(path, "r", encoding="utf-8", errors="replace") as f:
        for raw in f:
            line = raw.strip()
            if not line:
                continue
            if line.startswith("#"):
                if line.lower().startswith("# varighed_minutter:"):
                    facit = int(round(float(line.split(":", 1)[1].strip()
                                            .replace(",", "."))))
                continue
            part = line.split(";")
            if len(part) < 2:
                continue
            points.append((float(part[0]), float(part[1])))
    return points, facit


def noisy(points, facit, rng, sigma, rho, bias, path, tail=0):
    """Skriver en sto ejet udgave af kurven og returnerer dens sti.

    tail forlaenger kurven efter det sidste punkt med samme temperatur (kun
    sto ej). Appen paa telefonen holder ikke op med at maale, fordi kurven
    slutter, saa en kort hale kan faa en fyring til at se ulært ud.
    """
    error = rng.gauss(0, sigma)
    rows = ["# navn: stress", "# varighed_minutter: %d" % facit,
            "# beskrivelse: AR(1)-sto ej sigma=%.2f rho=%.2f bias=%.2f"
            % (sigma, rho, bias)]
    for minute, temp in points:
        error = rho * error + math.sqrt(1 - rho * rho) * rng.gauss(0, sigma)
        rows.append("%g;%.1f" % (minute, temp + bias + error))
    minute, temp = points[-1]
    for step in range(10, tail + 1, 10):
        error = rho * error + math.sqrt(1 - rho * rho) * rng.gauss(0, sigma)
        rows.append("%g;%.1f" % (minute + step, temp + bias + error))
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(rows) + "\n")
    return path


def main():
    args = sys.argv[1:]
    reps = 8
    sigma = 1.0
    rho = 0.7
    tail = 0
    if "--tail" in args:
        tail = int(args[args.index("--tail") + 1])
    if "--reps" in args:
        reps = int(args[args.index("--reps") + 1])
    if "--sigma" in args:
        sigma = float(args[args.index("--sigma") + 1])
    if "--rho" in args:
        rho = float(args[args.index("--rho") + 1])
    # Java koeres fra tools/sim, saa stien skal vaere absolut.
    classes = [os.path.abspath(a) for a in args if os.path.isdir(a)]
    if not classes:
        raise SystemExit("Angiv mindst en mappe med kompilerede klasser")
    names = sw.curves()
    os.makedirs(OUT, exist_ok=True)
    lines = ["# Stress-test med sto ej\n",
             "%d sto ejede udgaver af hver af de %d kurver, AR(1) sigma=%.2f "
             "rho=%.2f, fast forskydning pr. kurve.\n" % (reps, len(names),
                                                          sigma, rho),
             "| variant | n | laert-fejl median | 90 % | over 15 % | over 25 % "
             "| for tidlig | uden lært fyring |",
             "|---|---|---|---|---|---|---|---|"]
    details = []
    for folder in classes:
        # Mappen heder "classes"; variantens navn staar lige over den.
        label = os.path.basename(os.path.dirname(folder.rstrip("/\\")))
        errors = []
        early = 0
        missing = 0
        per_curve = {}
        for curve in names:
            path = os.path.join(sw.CURVES, curve)
            points, facit = read_curve(path)
            if not facit:
                continue
            for rep in range(reps):
                rng = random.Random("%s|%s|%d" % (curve, label, rep))
                bias = rng.gauss(0, 0.5)
                target = os.path.join(OUT, "%s-%02d.csv" % (curve[:-4], rep))
                noisy(points, facit, rng, sigma, rho, bias, target, tail)
                out = sw.run_curve(folder, target, sw_base())
                row = sw.measure(out, sw_base())
                if row["laert"] is None:
                    missing += 1
                    per_curve.setdefault(curve, {"err": [], "missing": 0})
                    per_curve[curve]["missing"] += 1
                    continue
                error = (row["laert"] - facit) * 100.0 / facit
                errors.append(error)
                per_curve.setdefault(curve, {"err": [], "missing": 0})
                per_curve[curve]["err"].append(error)
                if error < -5:
                    early += 1
        ordered = sorted(abs(e) for e in errors)
        median = ordered[len(ordered) // 2] if ordered else 0
        p90 = ordered[int(len(ordered) * 0.9)] if ordered else 0
        lines.append("| %s | %d | %.0f %% | %.0f %% | %d | %d | %d | %d |" % (
            label, len(errors), median, p90,
            sum(1 for e in errors if abs(e) > 15),
            sum(1 for e in errors if abs(e) > 25),
            early, missing))
        print(lines[-1], flush=True)
        details.append((label, per_curve))
    lines.append("\n## Kurve for kurve\n")
    lines.append("| variant | kurve | n | median | vaerst | tidligst | uden lært |")
    lines.append("|---|---|---|---|---|---|---|")
    for label, per_curve in details:
        for curve in names:
            row = per_curve.get(curve, {"err": [], "missing": 0})
            if not row["err"]:
                lines.append("| %s | %s | 0 | - | - | - | %d |"
                             % (label, curve, row["missing"]))
                continue
            ordered = sorted(row["err"])
            lines.append("| %s | %s | %d | %.0f %% | %.0f %% | %.0f %% | %d |" % (
                label, curve, len(ordered),
                ordered[len(ordered) // 2],
                max(ordered, key=abs), min(ordered), row["missing"]))
    path = os.path.join(sw.HERE, "stress-resultater.md")
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")
    print("Skrevet til %s" % path)


def sw_base():
    return 1796600000


if __name__ == "__main__":
    main()
