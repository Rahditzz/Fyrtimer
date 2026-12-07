#!/usr/bin/env bash
# Koerer simuleringen paa en kurve. Bygger foerst, hvis der ikke er bygget.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
WS="$(cd "$REPO/../.." && pwd)"
export JAVA_HOME="${JAVA_HOME:-$WS/.toolchain/jdk/jdk-17.0.21.1+2}"

if [ ! -d "$HERE/build/classes" ]; then
  "$HERE/build.sh"
fi

cd "$HERE"
CURVE="${1:-demo.csv}"
shift || true
# Windows-java vil have ';' som classpath-separator, ogsaa naar det koeres fra Git Bash.
"$JAVA_HOME/bin/java" -cp 'build/classes;lib/json.jar' dk.fyrtimer.app.Sim "$CURVE" "$@"
