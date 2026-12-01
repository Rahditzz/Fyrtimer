# Fyrtimer

To udgaver af samme app:

- `app.py` + `static/` — lokal Python-server til computeren (port 8770).
- `fyrtimer-android/` — native Android-app med samme UI i en WebView.

## Husk

- **Thomas stiller pillefyrets ur 2. december.** Fyrets tid er en time foran telefonen
  (`froe;forskudt=60min;raa=3582s`). Mind ham om det, når vi taler sammen. Efter
  rettelsen skal `froe;forskudt` forsvinde af loggen og forskydningen blive ~0.

## Næste version (4.96)

1. Optænding tælles fra springet — stigning over 0,9 K/min i fem minutter og
   pillefyret ikke i drift — ikke fra 60 °C. Log: `braende;start;temp=;stigning=;pellet=`.
2. Ét ur: grafen trækker samme forskydning fra som historikken, og forskydningen
   skrives som `froe;offset=…;brugt=…` (punkt 23).
3. Dobbelt-læring: overlap erstatter, en `flad` slutning må ikke låses, og
   `laert;nej;grund=dublet` logges (punkt 1 og 3). Afventer nattens log.
4. `empty` sættes kun, når appen selv forventer, at det er slut (punkt 2).
5. `unknown` erstattes af et foreløbigt bud (`prov=1`).
6. `diff_over` læses fra fyrindstillingerne — nu står der `over=null`.
7. `pille;drift` og `pille;forbrug` skal også tænde på effekt og `hopper`
   (punkt 16 gjorde ingenting, da fyret meldte `state_14` under drift).
8. `pille;kort;sek=` for korte kørsler.
9. "Slet sidste fyring", så posten på 677 min kan fjernes (punkt 26).

Ikke planlagt endnu: 17 (`graf;timer=`), 18 og 19 (`besked;`), 20 (`baggrund;hul=`),
22 (`tryk` med element), 24 (én stavemåde), 28 (bekræftelse før tving), 29 (gammel
data som frisk nedtælling; punkt 31 `froe;rest=` og 32 rå-serie hører sammen med den).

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
