# Fyrtimer

To udgaver af samme app:

- `app.py` + `static/` — lokal Python-server til computeren (port 8770).
- `fyrtimer-android/` — native Android-app med samme UI i en WebView.

## Husk

- **Loggen må ikke ryddes endnu.** `Ryd` under *Log* sletter både
  `fyrtimer-log.txt` og `fyrtimer-log.1.txt`, altså hele historikken. Sig
  først til, når 4.96 er set i en rigtig fyring: `fyr;diff_over=` og et
  `over=` uden `null`, `braende;start;temp=;stigning=;pellet=`, `start=` i
  `optaending;udfald` og gerne `pille;kort;sek=`/`sek=` i `pille;stop`. Indtil
  da skal loggen blive liggende, så de linjer kan læses.
- **Thomas stiller pillefyrets ur 2. december.** Fyrets tid er en time foran telefonen
  (`froe;forskudt=60min;raa=3582s`). Mind ham om det, når vi taler sammen. Efter
  rettelsen skal `froe;forskudt` forsvinde af loggen og forskydningen blive ~0.

## 4.96 (i drift)

1. Optændingen tælles fra springet — stigning over 0,9 K/min i fem minutter —
   ikke fra 60 °C. Log: `braende;start;temp=;stigning=;pellet=`.
2. Starttemperaturen er temperaturen lige før springet. Den skrives som
   `start=` i estimatet og i `optaending;udfald`, og indgår i modellen som
   syvende egenskab (et koldt fyr brænder kortere end et, der vedligeholder).
3. Falske påfyldninger: et spring skal blive liggende på det nye niveau i ti
   minutter. To pumpesving 1/12 blev ellers læst som påfyldninger.
4. Pillefyret tælles ned eksponentielt mod udeluften i stedet for på en ret
   linje (natten var 132 min mod reelt 448).
5. `empty` sættes kun, når nedtællingen også er løbet ud.
6. `unknown` er erstattet af et foreløbigt bud (`prov=1`).
7. `diff_over` hentes fra fyrindstillingerne og skrives som `over=` og
   `fyr;diff_over=` (der stod `over=null`).
8. `pille;drift` og `pille;forbrug` tænder også på effekt og fyldningsgrad.
9. `pille;kort;sek=` skrives, når en kørsel er for kort til at blive bekræftet,
   og `pille;stop` får `sek=`.
10. Dobbelt-læring: `laert;nej;grund=dublet` logges, en flad slutning kan
    erstattes af en bedre måling, og en slettet fyring læres ikke igen.
11. "Slet sidste fyring" i Brændefyr-kortet.

## 4.96.2 (i drift)

Stille-tid for temperaturalarmen: lydløs mellem to klokkeslæt, også et vindue der går
over midnat. I vinduet skrives `alarm;stille;temp=;graense=;fra=;til=` (én gang pr. dyk)
og der postes kun en stille besked (`besked;fyrtimer-stille;…`). Alarmen forbliver
armeret, og et vækkeur ved vinduets start (`TEMP_QUIET`) stopper en alarm, der ringer.
En snooze, der løber ud i vinduet, venter i stedet for at ringe.

## Næste version (4.97)

1. Ét ur: grafen trækker samme forskydning fra som historikken, og forskydningen
   skrives som `froe;offset=…;brugt=…` (punkt 23). Kræver at Thomas stiller
   pillefyrets ur fysisk først.

Ikke planlagt endnu: 17 (`graf;timer=`), 18 og 19 (`besked;`), 20 (`baggrund;hul=`),
22 (`tryk` med element), 24 (én stavemåde), 26 (sletning er lavet, men posten på
677 min skal stadig fjernes i appen), 28 (bekræftelse før tving), 29 (gammel
data som frisk nedtælling; punkt 31 `froe;rest=` og 32 rå-serie hører sammen med den).

## Arbejdsgang

**Læs loggen, før du konkluderer.** Alt, hvad appen beslutter, står i loggen —
`Kopiér log` i appen giver de sidste 24 timer, og **Send log til GitHub** under *Log*
lægger dem i `logs/fyrtimer-log.txt` i repoet, hvor de kan hentes med `git pull`. Sæt aldrig et forløb sammen ud fra,
hvad der "må" være sket, når der kan findes en linje, der viser det. Et tryk står
fx som `tryk …`, og et tilstandsskift som `pille;tilstand=a→b`.

**Kan loggen ikke svare, så spørg.** Det gælder især, når en handling slet ikke
skrives — så er det en fejl i logningen, ikke et frit slag for gæt. Spørg Thomas,
hvad der skete, og skriv den manglende linje bagefter.

## Links, ikke klikveje

Skal der laves et token, en nøgle eller en konto, så send et **direkte link med
felterne udfyldt** i stedet for en trin-for-trin-klikvej. Det gælder alle
tjenester — kan et link forudfylde felterne, så gør det altid.

GitHub udfylder fine-grained PAT'er via URL: `name`, `description`,
`target_name` (ejeren), `expires_in` (1–366 dage eller `none`) og én parameter
pr. tilladelse, fx `contents=write`. Selve reposvalget kan ikke udfyldes — det
skal vælges i hånden (Only select repositories → `Rahditzz/Fyrtimer`).

Fyrtimer-loggens token:

<https://github.com/settings/personal-access-tokens/new?name=Fyrtimer+log&description=Log-upload+fra+Fyrtimer-appen&target_name=Rahditzz&expires_in=365&contents=write>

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
