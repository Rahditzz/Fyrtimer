# -*- coding: utf-8 -*-
"""Koerer alle kurver i tools/sim/curves med og uden seed og skriver resultater.md.

Brug:  py -3 tools/sim/run_all.py      (fra repoets rod)
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))


def run(curve, no_seed):
    cmd = ["bash", os.path.join(HERE, "run.sh"), curve]
    if no_seed:
        cmd.append("--no-seed")
    out = subprocess.run(cmd, cwd=HERE, capture_output=True, text=True,
                         encoding="utf-8", errors="replace")
    if out.returncode != 0:
        print("FEJL for %s: %s" % (curve, out.stderr.strip()[:400]))
        sys.exit(1)
    return out.stdout


def grab(pattern, text, group=1, cast=str):
    match = re.search(pattern, text)
    if not match:
        return None
    try:
        return cast(match.group(group))
    except (TypeError, ValueError):
        return None


def parse(out, name):
    row = {"kurve": name}
    row["seed"] = grab(r"seed=(\w+)", out)
    row["facit"] = grab(r"kurvens facit \(filen\)=(\d+)", out, cast=int)
    row["kryds"] = grab(r"krydsning under \d+=(\d+)", out, cast=int)
    m = re.search(r"foerste gemte bud: (-?\d+) min ved inde=(-?\d+) \(total=([^)]+)\)"
                  r" -> forudsagt (-?\d+) min fra anker, fejl=(-?\d+) %", out)
    if m:
        row["bud"] = int(m.group(1))
        row["inde"] = int(m.group(2))
        row["total"] = m.group(3)
        row["bud_fejl"] = int(m.group(5))
    m = re.search(r"sidste rolige bud: (-?\d+) min ved min=(-?\d+) \(inde=(-?\d+)\)"
                  r" -> forudsagt (-?\d+) min fra anker, fejl=(-?\d+) %", out)
    if m:
        row["sidste"] = int(m.group(1))
        row["sidste_min"] = int(m.group(2))
        row["sidste_fejl"] = int(m.group(5))
    row["dom"] = grab(r"braende;dom;antal=(\d+);median=(-?\d+);vaerst=(-?\d+);graense=(\d+)",
                      out, 0)
    row["slip"] = out.count(";braende;slip;")
    row["holdt"] = out.count(";braende;holdt;")
    row["loft"] = out.count(";braende;loft;")
    row["daempet"] = out.count(";braende;daempet;")
    row["pellet_reason"] = out.count("pellet")
    return row


def fmt(value, suffix=""):
    return "-" if value is None else "%s%s" % (value, suffix)


def main():
    curves = sorted(f for f in os.listdir(os.path.join(HERE, "curves"))
                    if f.endswith(".csv"))
    rows = []
    for curve in curves:
        for no_seed in (False, True):
            out = run(os.path.join("curves", curve), no_seed)
            row = parse(out, curve)
            row["mode"] = "uden seed" if no_seed else "med seed"
            rows.append(row)

    lines = []
    lines.append("# Simuleringsresultater\n")
    lines.append("Koert med `py -3 tools/sim/run_all.py` (samme som\n")
    lines.append("`bash tools/sim/run.sh curves/<fil>.csv [--no-seed]` for hver kurve).\n")
    lines.append("Kolonneme: **bud** er det foerste bud, appen gemte (det fejlen maales\n")
    lines.append("paa), **inde** er hvor mange minutter inde i fyringen det blev gemt,\n")
    lines.append("**fejl** er buddets afvigelse fra kurvens facit i procent, **sidste** er\n")
    lines.append("det sidste rolige bud foer fyringen sluttede.\n")
    for mode in ("med seed", "uden seed"):
        lines.append("\n## %s\n" % mode.capitalize())
        lines.append("| Kurve | Facit (min) | Foerste bud | ved inde | Fejl | Sidste bud | "
                     "Fejl | Dom (median/vaerst) | Slip | Holdt | Loft | Daempet |")
        lines.append("|---|---|---|---|---|---|---|---|---|---|---|---|")
        for row in rows:
            if row["mode"] != mode:
                continue
            lines.append("| %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s |"
                         % (row["kurve"].replace(".csv", ""),
                            fmt(row.get("facit")),
                            fmt(row.get("bud")),
                            fmt(row.get("inde")),
                            fmt(row.get("bud_fejl"), " %"),
                            fmt(row.get("sidste")),
                            fmt(row.get("sidste_fejl"), " %"),
                            fmt(row.get("dom")),
                            row["slip"], row["holdt"], row["loft"], row["daempet"]))
    lines.append("\n## Saadan laeses tabellen\n")
    lines.append("- **Uden seed** er historikken tom: estimatet staar `provisional` i over\n")
    lines.append("  to timer, og det foerste gemte bud kommer sent og lavt. Det er ikke en\n")
    lines.append("  fejl i kurven, men en anden tilstand end telefonen.\n")
    lines.append("- **Med seed** staar modellen som i drift: 13 fyringer, komplet=13,\n")
    lines.append("  skaevhed 0,25 og svinggraense 1,10.\n")
    lines.append("- `Slip`/`Holdt`/`Loft`/`Daempet` er antal loglinjer af hver slags i\n")
    lines.append("  simuleringen. `Slip` > 0 betyder, at klampen gav efter for kurven.\n")

    path = os.path.join(HERE, "resultater.md")
    with open(path, "w", encoding="utf-8", newline="\n") as handle:
        handle.write("\n".join(lines) + "\n")
    print("\n".join(lines))
    print("\nSkrevet til %s" % path)


if __name__ == "__main__":
    main()
