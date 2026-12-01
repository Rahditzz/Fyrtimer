# Fyrtimer

To udgaver af samme app:

- `app.py` + `static/` — lokal Python-server til computeren (port 8770).
- `fyrtimer-android/` — native Android-app med samme UI i en WebView.

## Arbejdsgang

**Læs loggen, før du konkluderer.** Alt, hvad appen beslutter, står i loggen —
`Kopiér log` i appen giver de sidste 24 timer. Sæt aldrig et forløb sammen ud fra,
hvad der "må" være sket, når der kan findes en linje, der viser det. Et tryk står
fx som `tryk …`, og et tilstandsskift som `pille;tilstand=a→b`.

**Kan loggen ikke svare, så spørg.** Det gælder især, når en handling slet ikke
skrives — så er det en fejl i logningen, ikke et frit slag for gæt. Spørg Thomas,
hvad der skete, og skriv den manglende linje bagefter.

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
