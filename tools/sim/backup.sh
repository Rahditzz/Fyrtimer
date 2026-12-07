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
