# -*- coding: utf-8 -*-
"""Bygger tools/ui/replay.json af simuleringen.

Hver kurve køres gennem appens egen kode (tools/sim/run.sh), og hvert minut
gemmes som én linje: minut, temperatur, vist tal, budget, minutter inde og
starttidspunkt. Prøvesiden (tools/ui/proev.html) afspiller linjerne, så kortet
kan ses og trykkes på med tal fra en rigtig fyring i stedet for fra StokerCloud.

Køres med: py -3 tools/ui/replay.py
"""
import json
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SIM = os.path.join(os.path.dirname(HERE), "sim")
UD = os.path.join(HERE, "replay.json")

# De to fyringer fra loggen først; en syntetisk kurve med påfyldning bagefter,
# så springet i tallet også kan ses.
KURVER = ["rigtig_11dec.csv", "rigtig_10dec.csv", "paafyldning_300.csv"]


def koer(curve):
    result = subprocess.run(["bash", os.path.join(SIM, "run.sh"),
                             os.path.join("curves", curve)],
                            cwd=SIM, capture_output=True, text=True,
                            encoding="utf-8", errors="replace")
    if result.returncode != 0:
        print("FEJL: simulatoren stoppede paa %s" % curve)
        print(result.stderr[-2000:])
        sys.exit(1)
    return result.stdout


def rækker(tekst):
    ud = []
    for line in tekst.splitlines():
        dele = line.split("\t")
        if len(dele) < 8 or not dele[0].strip().isdigit():
            continue
        try:
            minut = int(dele[0])
            temp = float(dele[1])
            vist = int(dele[4]) if dele[4].strip().isdigit() else 0
            budget = int(dele[5]) if dele[5].strip().isdigit() else 0
            inde = int(dele[6]) if dele[6].strip().isdigit() else 0
            start = int(dele[7]) if dele[7].strip().lstrip("-").isdigit() else 0
        except ValueError:
            continue
        ud.append([minut, round(temp, 1), vist, budget, inde, start])
    return ud


def main():
    kurver = []
    for navn in KURVER:
        sti = os.path.join(SIM, "curves", navn)
        if not os.path.exists(sti):
            print("springer over (findes ikke): " + navn)
            continue
        rows = rækker(koer(navn))
        if not rows:
            print("springer over (ingen linjer): " + navn)
            continue
        kurver.append({"name": navn[:-4], "rows": rows})
        print("%-22s %4d minutter" % (navn[:-4], len(rows)))
    with open(UD, "w", encoding="utf-8") as f:
        json.dump({"curves": kurver}, f, separators=(",", ":"))
    print("skrevet " + UD)
    return 0


if __name__ == "__main__":
    sys.exit(main())
