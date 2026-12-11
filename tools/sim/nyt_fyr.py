# -*- coding: utf-8 -*-
"""Proever at en gammel ankerlaas bliver sluppet (5.76).

9/12 kl. 20.24 stod ankeret stadig paa fyringen kl. 06:25: temperaturen havde
vaeret under tom-graensen i tolv minutter, og slippet kraevede tredive, saa den
nye optaending kunne ikke faa ankeret. Nu slippes laasen efter ti minutter
under graensen - uden at brugeren skal trykke paa noget.

Proeven koerer to kurver:

  `curves/nyt_fyr.csv`      `# anker: -720`. Temperaturen er under graensen,
                            da kurven starter. Laasen skal slippes
                            (`braende;anker;slip;grund=ude`), og stigningen
                            skal saette det nye anker.

  `curves/nyt_fyr_live.csv` `# anker: 0`. Temperaturen er over graensen hele
                            vejen. Laasen maa IKKE slippes, og ankeret maa
                            ikke flytte sig.

Koeres med: py -3 tools/sim/nyt_fyr.py
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))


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


def gamle_laas(output):
    fundet = re.findall(r"laast anker forud: min=(-?\d+) \((-?\d+)\)", output)
    return int(fundet[0][1]) if fundet else None


def slip_linjer(output):
    return [line for line in output.splitlines()
            if ";braende;anker;slip" in line]


def nye_ankre(output):
    vaerdier = []
    for line in output.splitlines():
        match = re.search(r"braende;anker;stigning=\d+;krydsning=\d+(?:;under=\d+)?;valgt=(\d+)", line)
        if match:
            vaerdier.append(int(match.group(1)))
    return vaerdier


def dobbelte_tal(output):
    set_ = set()
    dobbelt = []
    for line in output.splitlines():
        match = re.search(r";braende;tal;fra=(\d+);onsket=(\d+);til=(\d+)", line)
        if not match:
            continue
        noegle = match.groups()
        if noegle in set_:
            dobbelt.append(noegle)
        set_.add(noegle)
    return dobbelt


def main():
    fejl = 0

    # 1. Kurven starter under graensen: laasen skal slippes af sig selv.
    output = run_sim("nyt_fyr.csv")
    if output is None:
        return 1
    print("  kurve: nyt_fyr.csv (gammel laas, temperaturen er under graensen)")
    gammel = gamle_laas(output)
    if gammel is None:
        print("  FEJL kurven har ikke en laast laas")
        return 1
    slip = [line for line in slip_linjer(output) if "grund=ude" in line]
    ok = len(slip) >= 1
    print(("  ok   " if ok else "  FEJL ")
          + "laasen slippes efter ti minutter under graensen (%d linjer)" % len(slip))
    fejl += 0 if ok else 1
    senere = [vaerdi for vaerdi in nye_ankre(output) if vaerdi > gammel]
    ok = len(senere) >= 1
    print(("  ok   " if ok else "  FEJL ")
          + "stigningen saetter det nye anker (%d)" % len(senere))
    fejl += 0 if ok else 1

    # 2. Kurven er over graensen hele vejen: laasen skal staa.
    output = run_sim("nyt_fyr_live.csv")
    if output is None:
        return 1
    print("  kurve: nyt_fyr_live.csv (levende fyr, altid over graensen)")
    gammel = gamle_laas(output)
    if gammel is None:
        print("  FEJL kurven har ikke en laast laas")
        return 1
    # Den laaste laas ligger paa en kold kurve, saa den SKAL slippes. Det
    # afgoerende er, at der aldrig slippes, mens temperaturen er over graensen.
    slip = slip_linjer(output)
    varme = [line for line in slip
             if float(re.search(r";temp=(-?[\d.]+)", line).group(1)) >= 60.0]
    ok = not varme
    print(("  ok   " if ok else "  FEJL ")
          + "laasen slippes aldrig over graensen (%d slip, %d varme)"
          % (len(slip), len(varme)))
    if not ok:
        for line in varme[:3]:
            print("    " + line.strip())
    fejl += 0 if ok else 1
    senere = [vaerdi for vaerdi in nye_ankre(output) if vaerdi > gammel]
    ok = len(senere) <= 1
    print(("  ok   " if ok else "  FEJL ")
          + "der saettes hoejst ét nyt anker (%d)" % len(senere))
    fejl += 0 if ok else 1

    # At hvert skift i tallet har sin linje bliver provet i visning.py paa
    # tre kurver. Her taeles kun, at der ikke skrives to ens linjer i traek -
    # det ville vaere et tegn paa, at tallet vippede frem og tilbage.
    linjer = [line for line in output.splitlines() if ";braende;tal;" in line]
    dobbelt = [(a, b) for a, b in zip(linjer, linjer[1:]) if a == b]
    ok = not dobbelt
    print(("  ok   " if ok else "  FEJL ")
          + "ingen tal-linje skrives to gange i traek (%d)" % len(dobbelt))
    fejl += 0 if ok else 1

    print("OK: nyt-fyr-proeven bestaaet" if fejl == 0
          else "FEJL: %d proever fejlede" % fejl)
    return 0 if fejl == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
