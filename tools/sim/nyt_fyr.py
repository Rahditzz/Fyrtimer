# -*- coding: utf-8 -*-
"""Proever at et «Fyld Fyldt»-tryk kun slipper en fyring, der er slut (5.75).

9/12 kl. 20.24 stod ankeret stadig paa fyringen kl. 06:25. Temperaturen havde
kun vaeret under tom-graensen i tolv minutter, og slippet kraever tres, saa den
nye optaending kunne ikke faa ankeret - og nedtaellingen talte en fyr, der var
slukket.

Proeven koerer to kurver:

  `curves/nyt_fyr.csv`      `# anker: -720`, `# fyld: 20`. Temperaturen er
                            under graensen, da der trykkes. Slippet skal ske
                            (`braende;anker;slip;grund=nyt_fyr`), og stigningen
                            skal saette det nye anker.

  `curves/nyt_fyr_live.csv` `# anker: 0`, `# fyld: 240`. Trykket falder midt i
                            en levende fyring, og temperaturen er over graensen.
                            Ankeret maa IKKE flytte sig, og der maa ikke komme
                            et slip. En braendefyring varer i median 900 min,
                            saa et tryk efter tre timer er det normale.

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
        match = re.search(r"braende;anker;stigning=\d+;krydsning=\d+;valgt=(\d+)", line)
        if match:
            vaerdier.append(int(match.group(1)))
    return vaerdier


def dobbelte_tal(output):
    """Tal-linjer, der staar to gange med samme fra/onsket/til."""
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

    # 1. Tryk paa en fyr, der er slukket: laasen skal slippes.
    output = run_sim("nyt_fyr.csv")
    if output is None:
        return 1
    print("  kurve: nyt_fyr.csv (tryk efter en slukket fyr)")
    gammel = gamle_laas(output)
    if gammel is None:
        print("  FEJL kurven har ikke en laast laas")
        return 1
    slip = [line for line in slip_linjer(output) if "grund=nyt_fyr" in line]
    ok = len(slip) == 1
    print(("  ok   " if ok else "  FEJL ")
          + "trykket slipper den gamle laas (%d linjer)" % len(slip))
    fejl += 0 if ok else 1
    senere = [vaerdi for vaerdi in nye_ankre(output) if vaerdi > gammel]
    ok = len(senere) == 1
    print(("  ok   " if ok else "  FEJL ")
          + "stigningen saetter det nye anker (%d)" % len(senere))
    fejl += 0 if ok else 1

    # 2. Tryk midt i en levende fyr: laasen skal staa.
    output = run_sim("nyt_fyr_live.csv")
    if output is None:
        return 1
    print("  kurve: nyt_fyr_live.csv (tryk midt i en levende fyr)")
    gammel = gamle_laas(output)
    if gammel is None:
        print("  FEJL kurven har ikke en laast laas")
        return 1
    # Et slip maa kun ske, naar temperaturen er under graensen - ellers er det
    # en levende fyr, og saa skal laasen staa.
    slip = [line for line in slip_linjer(output) if "grund=nyt_fyr" in line]
    varme = [line for line in slip
             if float(re.search(r";temp=(-?[\d.]+)", line).group(1)) >= 60.0]
    ok = not varme
    print(("  ok   " if ok else "  FEJL ")
          + "trykket slipper IKKE en levende fyr (%d slip, %d over graensen)"
          % (len(slip), len(varme)))
    if not ok:
        for line in varme[:3]:
            print("    " + line.strip())
    fejl += 0 if ok else 1
    senere = [vaerdi for vaerdi in nye_ankre(output) if vaerdi > gammel]
    ok = not senere
    print(("  ok   " if ok else "  FEJL ")
          + "ankeret staar stille midt i fyringen")
    fejl += 0 if ok else 1

    dobbelt = dobbelte_tal(output)
    ok = not dobbelt
    print(("  ok   " if ok else "  FEJL ")
          + "hver tal-linje skrives én gang (%d dobbelte)" % len(dobbelt))
    if not ok:
        for noegle in dobbelt[:3]:
            print("    fra=%s onsket=%s til=%s" % noegle)
    fejl += 0 if ok else 1

    print("OK: nyt-fyr-proeven bestaaet" if fejl == 0
          else "FEJL: %d proever fejlede" % fejl)
    return 0 if fejl == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
