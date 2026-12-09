#!/usr/bin/env bash
# Proever den fulde backup som en rundtur mellem to telefoner.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
WS="$(cd "$REPO/../.." && pwd)"
export JAVA_HOME="${JAVA_HOME:-$WS/.toolchain/jdk/jdk-17.0.21.1+2}"

"$HERE/build.sh"
cd "$HERE"
# Windows-java vil have ; som classpath-separator, ogsaa fra Git Bash.
"$JAVA_HOME/bin/java" -cp 'build/classes;lib/json.jar' dk.fyrtimer.app.BackupTest
echo "--- baand (5.71) ---"
"$JAVA_HOME/bin/java" -cp 'build/classes;lib/json.jar' dk.fyrtimer.app.BandTest
echo "--- anker (5.71) ---"
if command -v py >/dev/null 2>&1; then
    py -3 "$HERE/anchor.py"
    echo "--- flad-rettelse af et laast anker (5.72) ---"
    py -3 "$HERE/flatfix.py"
    echo "--- nedtaelling naer tom-graensen (5.72) ---"
    py -3 "$HERE/taet.py"
    echo "--- tallet maa kun bevaege sig roligt (5.73) ---"
    py -3 "$HERE/tal.py"
    echo "--- loftet fra energibudgettet (5.74) ---"
    py -3 "$HERE/energi.py"
    echo "--- et gammelt anker slippes af et tryk (5.75) ---"
    py -3 "$HERE/nyt_fyr.py"
else
    python3 "$HERE/anchor.py"
    echo "--- flad-rettelse af et laast anker (5.72) ---"
    python3 "$HERE/flatfix.py"
    echo "--- nedtaelling naer tom-graensen (5.72) ---"
    python3 "$HERE/taet.py"
    echo "--- tallet maa kun bevaege sig roligt (5.73) ---"
    python3 "$HERE/tal.py"
    echo "--- loftet fra energibudgettet (5.74) ---"
    python3 "$HERE/energi.py"
    echo "--- et gammelt anker slippes af et tryk (5.75) ---"
    python3 "$HERE/nyt_fyr.py"
fi
