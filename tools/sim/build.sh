#!/usr/bin/env bash
# Bygger simuleringsvaerktoejet. App-koden i fyrtimer-android/ roeres IKKE:
# kilderne kopieres herind, og kun i kopien erstattes uret med Clock.now().
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
APP="$REPO/fyrtimer-android/app/src/main/java/dk/fyrtimer/app"
WS="$(cd "$REPO/../.." && pwd)"
export JAVA_HOME="${JAVA_HOME:-$WS/.toolchain/jdk/jdk-17.0.21.1+2}"
JAVAC="$JAVA_HOME/bin/javac"

BUILD="$HERE/build"
rm -rf "$BUILD/src" "$BUILD/classes" "$BUILD/tmp"
mkdir -p "$BUILD/src/dk/fyrtimer/app" "$BUILD/classes" "$BUILD/tmp"

# 1. Appens egne kerneklasser - kopieret, ikke redigeret i repoet.
CORE="WoodFire TimerStore WoodModel PelletEstimate Diag Weather WoodStart Sealed WoodVolume"
for name in $CORE; do
  cp "$APP/$name.java" "$BUILD/src/dk/fyrtimer/app/$name.java"
done

# 2. Kun i kopien: uret bliver styrbart.
py -3 - "$BUILD/src/dk/fyrtimer/app" <<'PY'
import os, sys
folder = sys.argv[1]
changed = 0
for name in sorted(os.listdir(folder)):
    if not name.endswith(".java"):
        continue
    path = os.path.join(folder, name)
    with open(path, "r", encoding="utf-8", newline="") as f:
        text = f.read()
    before = text
    for pattern in ("System.currentTimeMillis() / 1000L", "System.currentTimeMillis()/1000L",
                    "System.currentTimeMillis() / 1000", "System.currentTimeMillis()/1000"):
        text = text.replace(pattern, "Clock.now()")
    if text != before:
        with open(path, "w", encoding="utf-8", newline="") as f:
            f.write(text)
        changed += 1
print("uret gjort styrbart i %d filer" % changed)
PY

# 2b. Kun i kopien: File.renameTo overskriver IKKE en eksisterende fil paa
# Windows, saa historikfilen blev aldrig opdateret efter foerste punkt.
# Appen paa telefonen er upaavirket (Android/Linux overskriver).
py -3 - "$BUILD/src/dk/fyrtimer/app/TimerStore.java" <<'PY'
import sys
path = sys.argv[1]
with open(path, "r", encoding="utf-8", newline="") as f:
    text = f.read()
old = ("            if (!temporary.renameTo(file)) {\r\n"
       "                //noinspection ResultOfMethodCallIgnored\r\n"
       "                temporary.delete();\r\n"
       "            }")
new = ("            try {\r\n"
       "                java.nio.file.Files.move(temporary.toPath(), file.toPath(),\r\n"
       "                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);\r\n"
       "            } catch (Exception ignored) {\r\n"
       "                //noinspection ResultOfMethodCallIgnored\r\n"
       "                temporary.delete();\r\n"
       "            }")
if text.count(old) != 1:
    raise SystemExit("FEJL: renameTo-blokken blev ikke fundet (fundet %d gange)" % text.count(old))
with open(path, "w", encoding="utf-8", newline="") as f:
    f.write(text.replace(old, new))
print("historikfilen kan overskrives paa Windows")
PY

# 3. Stubs (android + de faa app-klasser simuleringen ikke bruger) og selve Sim.
cp -r "$HERE/stubs/." "$BUILD/src/"
cp -r "$HERE/src/." "$BUILD/src/"

# 4. Kompilér. Der koeres fra build/ med relative stier, fordi stien til
# repoet indeholder et mellemrum, og javac deler argfiler ved whitespace.
mkdir -p "$BUILD/lib"
cp "$HERE/lib/json.jar" "$BUILD/lib/json.jar"
cd "$BUILD"
find src -name "*.java" | sort > sources.txt
"$JAVAC" -encoding UTF-8 -nowarn -cp lib/json.jar -d classes @sources.txt

echo "OK: bygget i tools/sim/build/classes"
