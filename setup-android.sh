#!/usr/bin/env bash
# Henter JDK 17, Android SDK (cmdline-tools + platform 34 + build-tools) og Gradle
# ned i .toolchain/ i projektmappen - intet installeres systembredt.
set -euo pipefail

T="$PWD/.toolchain"
mkdir -p "$T"
cd "$T"

echo "[1/6] Henter JDK 17"
if [ ! -d jdk ]; then
  curl -sSL -o jdk17.zip "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse"
  python -c "import zipfile;zipfile.ZipFile('jdk17.zip').extractall('jdk')"
  rm -f jdk17.zip
fi
JDK_HOME="$(find "$T/jdk" -maxdepth 1 -type d -name 'jdk-*' | head -1)"
echo "JDK: $JDK_HOME"

echo "[2/6] Henter Android cmdline-tools"
if [ ! -d sdk/cmdline-tools/latest ]; then
  mkdir -p sdk/cmdline-tools
  curl -sSL -o cmdtools.zip "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip"
  python -c "import zipfile;zipfile.ZipFile('cmdtools.zip').extractall('sdk/cmdline-tools')"
  mv sdk/cmdline-tools/cmdline-tools sdk/cmdline-tools/latest
  rm -f cmdtools.zip
fi

echo "[3/6] Henter Gradle 8.7"
if [ ! -d gradle-8.7 ]; then
  curl -sSL -o gradle.zip "https://services.gradle.org/distributions/gradle-8.7-bin.zip"
  python -c "import zipfile;zipfile.ZipFile('gradle.zip').extractall('.')"
  rm -f gradle.zip
fi

export JAVA_HOME="$JDK_HOME"
export ANDROID_HOME="$T/sdk"
export ANDROID_SDK_ROOT="$T/sdk"
PATH="$JAVA_HOME/bin:$PATH"

echo "[4/6] Accepterer SDK-licenser"
yes 2>/dev/null | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager.bat" --sdk_root="$ANDROID_HOME" --licenses >/dev/null || true

echo "[5/6] Installerer platform-tools, android-34 og build-tools 34.0.0"
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager.bat" --sdk_root="$ANDROID_HOME" \
  "platform-tools" "platforms;android-34" "build-tools;34.0.0" 2>&1 | tail -5

echo "[6/6] Færdig"
java -version 2>&1 | head -2
ls "$ANDROID_HOME/platforms" "$ANDROID_HOME/build-tools"
