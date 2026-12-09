# -*- coding: utf-8 -*-
"""Proever loftet fra energibudgettet (5.74).

Braendkammeret saetter et loft over, hvor lang en fyring kan blive. Proeven
koerer en kurve med et lille kammer (48 l), saa loftet rammer med det samme,
og kraever:

  1. at `braende;energi` skrives med kg, kWh, brugt, rest og loft,
  2. at tallet sammen med den tid, der er gaaet, holder sig under loftet:
     `inde + vist <= loft`. Det er resten af tiden, loftet daekker - ikke den
     samlede fyring. Foer 5.74 blev loftet sat mod den samlede fyring, og saa
     kunne nedtaellingen love dobbelt saa meget som budgettet.

Uden `# kammer: 40;30;40` i kurven er kammeret ikke maalt, og loftet er 0 -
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
    print("    " + re.sub(r"^[\s\S]*;braende;", "braende;", line.strip()))
    vaerdier = {}
    for navn in ("kg", "kwh", "brugt", "rest", "loft"):
        vaerdier[navn] = tal_efter(line, ";" + navn + "=")
        if vaerdier[navn] is None:
            print("  FEJL %s mangler i linjen" % navn)
            fejl += 1
    if fejl:
        return 1
    # Linjen skrives, foerste gang loftet kapper. Staten kan gaa tabt paa et
    # tjek, hvor tallet er ukendt, saa den maa skrives nogle faa gange - men
    # ikke ved hvert tjek.
    if len(linjer) > 3:
        print("  FEJL braende;energi skrives %d gange, forventede hoejst 3" % len(linjer))
        fejl += 1

    # 48 l x 0,8 x 300 kg/m3 = 11,5 kg. Ved 4,0 kWh/kg og 0,8 naar huset er
    # det 36,8 kWh, og ved 5,0 kW bliver loftet 442 min.
    kg = vaerdier["kg"]
    kwh = vaerdier["kwh"]
    loft = vaerdier["loft"]
    if not (11.0 <= kg <= 12.0):
        print("  FEJL kg=%s, forventede 11,5 for 48 l" % kg)
        fejl += 1
    if not (36.0 <= kwh <= 37.5):
        print("  FEJL kwh=%s, forventede 36,8 for 48 l" % kwh)
        fejl += 1
    if not (440 <= loft <= 445):
        print("  FEJL loft=%s, forventede 442 minutter" % loft)
        fejl += 1

    par = []
    for out_line in output.splitlines():
        if out_line.startswith("#"):
            continue
        dele = out_line.split("\t")
        if len(dele) < 9 or not dele[0].strip().isdigit():
            continue
        if dele[4].strip() == "-" or dele[6].strip() == "-":
            continue
        par.append((int(dele[6]), int(dele[4])))
    if len(par) < 10:
        print("  FEJL der blev ikke vist et tal nok")
        return 1

    # Klampen fra 5.73 maa kun flytte tallet et trin ad gangen, saa loftet
    # naas i trin og ikke i et spring. Proeven kraever derfor, at tallet ER
    # kommet under loftet, da fyringen slutter - ikke at det sker med det samme.
    # Resten af budgettet er loft - inde, og gulvet er 5 min. Staar der mere
    # end det til sidst, virker loftet ikke.
    sidste = par[-10:]
    over = [(inde, vist) for inde, vist in sidste
            if vist > max(5, loft - inde) + 1]
    ok = not over
    print(("  ok   " if ok else "  FEJL ")
          + "tallet holder sig under resten af budgettet til sidst (loft %d)"
          % loft)
    if not ok:
        for inde, vist in over[:5]:
            print("    inde=%d + vist=%d = %d" % (inde, vist, inde + vist))
        fejl += 1
    vaerst = max(inde + vist for inde, vist in par)
    print("  stoerste inde + vist undervejs: %d (loft %d)" % (vaerst, loft))

    print("OK: energiloftet bestaaet" if fejl == 0
          else "FEJL: %d proever fejlede" % fejl)
    return 0 if fejl == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
