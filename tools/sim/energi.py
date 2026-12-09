# -*- coding: utf-8 -*-
"""Proever loftet fra energibudgettet (5.74).

Braendkammeret saetter et loft over, hvor lang en fyring kan blive. Proeven
koerer en kurve med et lille kammer (48 l), saa loftet rammer med det samme,
og kraever:

  1. at `braende;energi` skrives med kg, kWh, brugt, rest og loft,
  2. at det viste tal aldrig kommer over loftet, og
  3. at `braende;total` heller ikke kommer over det.

Kurven er en kopi af varm_topop_1000.csv med én linje tilfoejet:
`# kammer: 40;30;40`. Uden den linje er kammeret ikke maalt, og loftet er 0 -
praecis som paa en telefon uden maalte maal.

Koeres med: py -3 tools/sim/energi.py
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
CURVE = "kammer.csv"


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


def tal_efter(line, marker):
    at = line.find(marker)
    if at < 0:
        return None
    rest = line[at + len(marker):]
    match = re.match(r"-?\d+(\.\d+)?", rest)
    return float(match.group(0)) if match else None


def main():
    output = run_sim(CURVE)
    if output is None:
        return 1
    fejl = 0

    linjer = [line for line in output.splitlines() if ";braende;energi;" in line]
    print("  kurve: %s" % CURVE)
    if not linjer:
        print("  FEJL braende;energi blev ikke skrevet")
        return 1
    line = linjer[0]
    kg = tal_efter(line, ";kg=")
    kwh = tal_efter(line, ";kwh=")
    loft = tal_efter(line, ";loft=")
    brugt = tal_efter(line, ";brugt=")
    rest = tal_efter(line, ";rest=")
    print("    " + re.sub(r"^\S+ \S+;", "", line.strip()).strip())
    for navn, vaerdi in (("kg", kg), ("kwh", kwh), ("loft", loft),
                         ("brugt", brugt), ("rest", rest)):
        if vaerdi is None:
            print("  FEJL %s mangler i linjen" % navn)
            fejl += 1
    if fejl:
        return 1

    # 48 l x 0,8 x 300 kg/m3 = 11,5 kg. Ved 4,0 kWh/kg og 0,8 naar huset er
    # det 36,8 kWh, og ved 5,0 kW bliver loftet 442 min.
    if not (11.0 <= kg <= 12.0):
        print("  FEJL kg=%s, forventede 11,5 for 48 l" % kg)
        fejl += 1
    if not (36.0 <= kwh <= 37.5):
        print("  FEJL kwh=%s, forventede 36,8 for 48 l" % kwh)
        fejl += 1
    if not (440 <= loft <= 445):
        print("  FEJL loft=%s, forventede 442 minutter" % loft)
        fejl += 1

    vist = []
    totaler = []
    for out_line in output.splitlines():
        if out_line.startswith("# kurve=") or out_line.startswith("# kammer"):
            continue
        dele = out_line.split("\t")
        if len(dele) < 9 or not dele[0].strip().isdigit():
            continue
        if dele[4].strip() != "-":
            vist.append(int(dele[4]))
        if dele[5].strip() != "-":
            totaler.append(int(dele[5]))

    if not vist or not totaler:
        print("  FEJL der blev ikke vist et tal nok")
        return 1
    over = [vaerdi for vaerdi in vist if vaerdi > loft + 1]
    ok = not over
    print(("  ok   " if ok else "  FEJL ")
          + "vist tal holder sig under loftet (hoejst %d, loft %d)"
          % (max(vist), loft))
    if not ok:
        print("    over loftet: %s" % sorted(over)[:5])
        fejl += 1
    over = [vaerdi for vaerdi in totaler if vaerdi > loft + 1]
    ok = not over
    print(("  ok   " if ok else "  FEJL ")
          + "total holder sig under loftet (hoejst %d)" % max(totaler))
    if not ok:
        print("    over loftet: %s" % sorted(over)[:5])
        fejl += 1

    print("OK: energiloftet bestaaet" if fejl == 0
          else "FEJL: %d proever fejlede" % fejl)
    return 0 if fejl == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
