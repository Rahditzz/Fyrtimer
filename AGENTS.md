# Fyrtimer

To udgaver af samme app:

- `app.py` + `static/` — lokal Python-server til computeren (port 8770).
- `fyrtimer-android/` — native Android-app med samme UI i en WebView.

## Udgivelse af Android-appen

**Efter enhver ændring i `fyrtimer-android/` skal den nye APK med i `releases/`.**

- `gradle assembleDebug` kopierer selv den byggede APK til `releases/Fyrtimer.apk`
  (Gradle-tasken `copyApkToReleases`), så filen altid er den nyeste.
- Kildekode og `releases/Fyrtimer.apk` committes sammen, og `main` pushes til
  `origin/main` (`https://github.com/Rahditzz/Fyrtimer.git`).
- APK'en er debug-signeret. Skiftes der til en release-nøgle, kan den ikke
  installeres oveni den gamle uden at appen afinstalleres først.

Værktøjskæden (JDK, Android SDK, Gradle) ligger uden for repoet i `.toolchain/`
og er ignoreret i git. Byg med:

```bash
export JAVA_HOME="$PWD/fyrtimer-android/../../.toolchain/jdk/jdk-17.0.21.1+2"
export ANDROID_HOME="$PWD/fyrtimer-android/../../.toolchain/sdk"
export GRADLE_USER_HOME="$PWD/fyrtimer-android/../../.toolchain/gradle-home"
cd fyrtimer-android && "$PWD/../../.toolchain/gradle-8.7/bin/gradle" assembleDebug
```
