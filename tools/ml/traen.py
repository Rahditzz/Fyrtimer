# -*- coding: utf-8 -*-
"""Traener og proever en lille model paa appens egne fyringer.

Grundlaget er `braende;traen;...`-linjen, som appen skriver, hver gang en
fyring gemmes (5.79). Linjen har de tal, en model kan laere af, og den skrives
fra den KODE, der ogsaa regner estimatet - ikke fra en efterregning.

Sammenligningen er aerlig: modellen proeves paa hver fyring, den IKKE har set
(leave-one-out), og den holdes op mod den regel, appen bruger i dag - p75 af de
otte nyeste fyringer (p90 til og med 5.85).

To modeller proeves:

  1. `start`  - kun tal, der findes ved optaendingen: udetemperatur, vind,
                starttemperatur og fyldmaerke.
  2. `midt`   - ogsaa top, stigning og fald i den foerste time. De findes
                foerst et stykke inde i fyringen, saa den kan kun bruges,
                naar fyringen har en form.

Koeres med:
    py -3 tools/ml/traen.py                 (den nyeste log)
    py -3 tools/ml/traen.py --syntetisk 120 (proever roeret med falske tal)
    py -3 tools/ml/traen.py --skriv-model   (gemmer model.json, hvis den vinder)

Der er ingen tredjepart: tallene er smaa, og baade standardisering og
ridgeregression er skrevet ud her.
"""
import argparse
import glob
import json
import math
import os
import random
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
LOG = os.path.join(REPO, "logs", "fyrtimer-log.txt")
MODEL = os.path.join(HERE, "model.json")

# Hvor mange fyringer der skal til, foer dommen betyder noget.
MIN_ROWS = 40
# Hvor haardt modellen straffes for at saette et tal paa et tal.
RIDGE = 1.0
# Saa mange fyringer grundtallet bruger (samme som WoodModel.recentQuantile).
BASELINE_KEEP = 8

FEJL = "FEJL"


def parse_line(line):
    """Én `braende;traen`-linje som en dict. None, hvis den ikke er en."""
    if ";braende;traen;" not in line:
        return None
    row = {}
    for part in line.split(";")[2:]:
        if "=" not in part:
            continue
        key, value = part.split("=", 1)
        row[key.strip()] = value.strip()
    return row if "at" in row and "min" in row else None


def number(row, key):
    """Tallet, eller None hvis det ikke blev maalt."""
    value = row.get(key, "?")
    if value in ("?", "", "null"):
        return None
    try:
        return float(value.replace(",", "."))
    except ValueError:
        return None


def rows_from_log(path):
    rows = {}
    with open(path, "r", encoding="utf-8", errors="replace") as handle:
        for line in handle:
            row = parse_line(line)
            if row is None:
                continue
            try:
                at = int(row["at"])
            except ValueError:
                continue
            # Samme fyring kan blive gemt igen, naar den maales om.
            rows[at] = row
    return [rows[at] for at in sorted(rows)]


def nyeste_log():
    if os.path.exists(LOG):
        return LOG
    kandidater = sorted(glob.glob(os.path.join(REPO, "logs", "*.txt")))
    return kandidater[-1] if kandidater else None


def syntetiske(n):
    """Falske fyringer, saa roeret kan proeves uden rigtige data.

    Talen er ikke en model af fyret; de skal kun have samme stoerrelser som de
    rigtige, saa traeningen og proeven kommer igennem alle veje.
    """
    random.seed(7)
    rows = []
    for i in range(n):
        ude = round(random.uniform(-8, 12), 1)
        vind = round(random.uniform(0, 9), 1)
        starttemp = round(random.uniform(35, 60), 1)
        top = round(starttemp + random.uniform(8, 25), 1)
        fyld = random.choice(["lille", "normal", "fyldt"])
        faktor = {"lille": -90, "normal": 0, "fyldt": 110}[fyld]
        # Sandheden: koldt vejr og et lille fyld giver en kortere fyring.
        minutter = (900 - 12 * ude + 20 * vind + faktor
                    + random.gauss(0, 55))
        rows.append({
            "at": str(1800000000 + i * 3600 * 20),
            "min": str(int(max(120, minutter))),
            "top": str(top),
            "ude": str(ude),
            "vind": str(vind),
            "starttemp": str(starttemp),
            "stigning": str(round(random.uniform(0.5, 3.0), 1)),
            "fald1t": str(round(random.uniform(-6, 0), 1)),
            "aftap": str(random.choice([0, 0, 0, 1, 2])),
            "fyldhast": str(round(random.uniform(0.01, 0.08), 3)),
            "fyld": fyld,
            "ro": "?",
            "bud": str(int(900 + random.gauss(0, 80))),
            "flad": "0",
        })
    return rows


def fyld_vaerdi(name):
    """Fyldmaerket som tal. Ukendt fyld er det samme som «normal»."""
    return {"lille": 0.8, "normal": 1.0, "fyldt": 1.2}.get(name, 1.0)


def start_features(row):
    """Tal, der findes ved optaendingen."""
    ude, vind, starttemp = number(row, "ude"), number(row, "vind"), number(row, "starttemp")
    if None in (ude, vind, starttemp):
        return None
    return [ude, vind, starttemp,
            fyld_vaerdi(row.get("fyld")),
            1.0 if row.get("fyld") == "lille" else 0.0,
            1.0 if row.get("fyld") == "fyldt" else 0.0]


def midt_features(row):
    """Ogsaa de tal, der foerst findes et stykke inde i fyringen."""
    base = start_features(row)
    top, stigning, fald = number(row, "top"), number(row, "stigning"), number(row, "fald1t")
    if base is None or None in (top, stigning, fald):
        return None
    return base + [top, top - number(row, "starttemp"), stigning, fald,
                   number(row, "aftap") or 0.0]


def p90(values, share=0.9):
    if not values:
        return None
    sorteret = sorted(values)
    plads = int(share * (len(sorteret) - 1))
    return sorteret[plads]


def solve(matrix, vector):
    """Gaussisk elimination med delvis pivotering. Smaa systemer, saa det slaar til."""
    n = len(vector)
    a = [row[:] + [vector[i]] for i, row in enumerate(matrix)]
    for col in range(n):
        pivot = max(range(col, n), key=lambda r: abs(a[r][col]))
        if abs(a[pivot][col]) < 1e-12:
            return None
        a[col], a[pivot] = a[pivot], a[col]
        for r in range(col + 1, n):
            faktor = a[r][col] / a[col][col]
            if faktor == 0:
                continue
            for c in range(col, n + 1):
                a[r][c] -= faktor * a[col][c]
    svar = [0.0] * n
    for r in range(n - 1, -1, -1):
        sum_ = sum(a[r][c] * svar[c] for c in range(r + 1, n))
        svar[r] = (a[r][n] - sum_) / a[r][r]
    return svar


def train(features, mål):
    """Ridgeregression paa standardiserede tal. Giver (middel, spredning, vaegte)."""
    if not features:
        return None
    bredde = len(features[0])
    middel = [sum(row[j] for row in features) / len(features) for j in range(bredde)]
    spredning = []
    for j in range(bredde):
        varians = sum((row[j] - middel[j]) ** 2 for row in features) / len(features)
        spredning.append(math.sqrt(varians) if varians > 1e-9 else 1.0)
    # Kolonne 0 er skaeringspunktet (altid 1), resten er de standardiserede tal.
    design = [[1.0] + [(row[j] - middel[j]) / spredning[j] for j in range(bredde)]
              for row in features]
    bredde = len(design[0])
    xtx = [[sum(row[a] * row[b] for row in design) for b in range(bredde)]
           for a in range(bredde)]
    xty = [sum(row[a] * y for row, y in zip(design, mål)) for a in range(bredde)]
    # Straffen rammer ikke skaeringspunktet.
    for a in range(1, bredde):
        xtx[a][a] += RIDGE
    vaegte = solve(xtx, xty)
    return None if vaegte is None else (middel, spredning, vaegte)


def predict(model, features):
    middel, spredning, vaegte = model
    tal = [1.0] + [(features[j] - middel[j]) / spredning[j] for j in range(len(middel))]
    return sum(w * x for w, x in zip(vaegte, tal))


def leave_one_out(features, mål):
    """Hver fyring forudsiges af en model, der ikke har set den."""
    svar = []
    for i in range(len(features)):
        andre = [features[j] for j in range(len(features)) if j != i]
        andre_mål = [mål[j] for j in range(len(mål)) if j != i]
        model = train(andre, andre_mål)
        if model is None:
            return None
        svar.append(predict(model, features[i]))
    return svar


def baseline(mål):
    """Appens regel: p75 af de otte nyeste fyringer, der ligger foer (5.86)."""
    svar = []
    for i in range(len(mål)):
        tidligere = mål[max(0, i - BASELINE_KEEP):i]
        if len(tidligere) < 3:
            svar.append(None)
            continue
        svar.append(p90(tidligere, 0.75))
    return svar


def dom(facit, svar):
    par = [(f, s) for f, s in zip(facit, svar) if s is not None]
    if not par:
        return None
    fejl = [abs(f - s) for f, s in par]
    relativ = [abs(f - s) / f for f, s in par]
    sorteret = sorted(fejl)
    return {
        "n": len(par),
        "mae": sum(fejl) / len(fejl),
        "median": sorteret[len(sorteret) // 2],
        "p90": sorteret[int(0.9 * (len(sorteret) - 1))],
        "inden_15": 100.0 * sum(1 for r in relativ if r <= 0.15) / len(relativ),
    }


def vis(navn, tal):
    if tal is None:
        print("  %-10s -" % navn)
        return
    print("  %-10s n=%3d  middel=%4.0f min  median=%4.0f  p90=%4.0f  "
          "inden 15 %%: %3.0f %%" % (navn, tal["n"], tal["mae"], tal["median"],
                                     tal["p90"], tal["inden_15"]))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--syntetisk", type=int, default=0,
                        help="brug saa mange falske fyringer i stedet for loggen")
    parser.add_argument("--skriv-model", action="store_true",
                        help="gem model.json, hvis modellen vinder over reglen")
    parser.add_argument("log", nargs="?", default=None, help="logfil")
    args = parser.parse_args()

    if args.syntetisk:
        rows = syntetiske(args.syntetisk)
        kilde = "falske tal"
    else:
        path = args.log or nyeste_log()
        if not path or not os.path.exists(path):
            print("Der er ingen log at laese endnu.")
            return 1
        rows = rows_from_log(path)
        kilde = os.path.relpath(path, REPO)

    mål = []
    brugbare = []
    for row in rows:
        try:
            mål.append(float(row["min"]))
        except (KeyError, ValueError):
            continue
        brugbare.append(row)
    if not brugbare:
        print("Ingen `braende;traen`-linjer i %s endnu." % kilde)
        print("Linjen skrives, naar appen gemmer en fyring - altsaa fra 5.79 og frem.")
        return 0

    print("Kilde: %s" % kilde)
    print("Fyringer: %d" % len(brugbare))
    start = [start_features(row) for row in brugbare]
    midt = [midt_features(row) for row in brugbare]
    start_par = [(f, y) for f, y in zip(start, mål) if f is not None]
    midt_par = [(f, y) for f, y in zip(midt, mål) if f is not None]
    print("Med tal nok til modellen: start %d, midt %d"
          % (len(start_par), len(midt_par)))
    print()

    print("Proeve (leave-one-out - hver fyring er ny for modellen):")
    base = baseline(mål)
    vis("reglen", dom(mål, base))
    start_svar = leave_one_out([f for f, _ in start_par], [y for _, y in start_par])
    if start_svar is None:
        print("  %-10s -" % "start")
    else:
        vis("start", dom([y for _, y in start_par], start_svar))
    midt_svar = leave_one_out([f for f, _ in midt_par], [y for _, y in midt_par])
    if midt_svar is None:
        print("  %-10s -" % "midt")
    else:
        vis("midt", dom([y for _, y in midt_par], midt_svar))
    print()

    if len(brugbare) < MIN_ROWS:
        print("For faa fyringer til en dom: der skal mindst %d til, og der er %d."
              % (MIN_ROWS, len(brugbare)))
        print("Saml flere, og koer scriptet igen - det koster ingenting.")
        return 0

    midt_dom = dom([y for _, y in midt_par], midt_svar) if midt_svar else None
    base_dom = dom(mål, base)
    if midt_dom and base_dom and midt_dom["mae"] < base_dom["mae"]:
        print("Modellen er bedre end reglen: %.0f mod %.0f min i middel."
              % (midt_dom["mae"], base_dom["mae"]))
        if args.skriv_model:
            model = train([f for f, _ in midt_par], [y for _, y in midt_par])
            with open(MODEL, "w", encoding="utf-8") as handle:
                json.dump({"navn": "midt", "middel": model[0],
                           "spredning": model[1], "vaegte": model[2]},
                          handle, ensure_ascii=False, indent=2)
            print("Skrevet: %s" % os.path.relpath(MODEL, REPO))
    else:
        print("Modellen er ikke bedre end reglen. Den bliver ikke lagt ind.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
