# Projekt-regler: Fyrtimer

Kort opsummering af de faste standarder for dette projekt. **`AGENTS.md` i
repo-roden er den fulde og gældende regelbog.** Ved uenighed vinder `AGENTS.md`,
og denne fil rettes bagefter.

## Sprog

- Brugerflade, svar og loglinjer: **dansk**.
- Kommentarer i app-koden (`fyrtimer-android/`): **dansk**, som resten af filen —
  ikke engelsk. Værktøjsscripts i `tools/` og `tmp-prove/` er også danske.
- Kode-identifikatorer: engelsk camelCase som i forvejen (`woodEmptyTemp`,
  `WoodModel.tops`).
- Commit-beskeder: ASCII-dansk, én til to sætninger, ingen AI-footer.

## Tech-stack (det, der faktisk bruges)

- **App:** native Android, Java 17, WebView med `fyrtimer-android/app/src/main/assets/index.html`
  (ren HTML + CSS + JavaScript, ingen framework, ingen bundler i appen).
- **Byg:** Gradle 8.7 i `../.toolchain`, JDK 17, `assembleDebug`. APK kopieres til
  `releases/Fyrtimer.apk` og committes sammen med kilden.
- **Værktøjer:** Python 3 (`py -3`) i `tools/` og `tmp-prove/`, plus et par
  Java-harnesser, der kører appens egen kode (`tools/sim/build.sh`,
  `tmp-prove/Replay.java`).
- **Nye pakker:** kun efter aftale. Projektet har ingen npm/pip-afhængigheder, og
  det skal det helst blive ved med.

## Design og UX

- Mørkt tema, høj kontrast, tydeligt hierarki; kort med overskrift og `hint`-linjer.
- Mobil først; siden ligger i en WebView, så alt skal kunne bruges med tommelfinger.
- Ingen nye farver, skrifttyper eller ikoner uden grund. Tallene er indholdet.
- Hver ændring i `index.html` kræver, at scriptblokken parses, før APK'en bygges.

## Data og log (projektets kerne)

- Appen logger beslutninger som `emne;noegle=vaerdi;…` — også fravalg
  (`braende;toppe;nej;grund=…`), så en manglende linje aldrig kan betyde to ting.
- Kun målte tal. Et tal, der ikke er målt på rigtige fyringer, må ikke styre
  estimatet; det må kun logges.
- Loggen hentes altid fra `origin/main:logs/fyrtimer-log.txt` efter `git fetch`.
- `hopper`/magasin ses der altid bort fra.

## Fejlhåndtering

- Appen må ikke kunne stoppes af en fejl: `try/catch` omkring logning, netværk og
  parsing, med en fallback-værdi.
- Netværkskald har timeout og en klar dansk fejlbesked; en fejl skrives i loggen
  (`alarm;tjek=fejl;…`, `paamindelse;fejl=…`).
- Farlige handlinger (slet fyring, ryd log) kræver bekræftelse og skal kunne ses
  bagefter.

## Sikkerhed

- Ingen nøgler, tokens eller passwords i `AGENTS.md`, `SKILL.md` eller kildekoden.
- Hemmeligheder ligger i `.env` (står i `.gitignore`) eller i Android-prefs, som
  loggen aldrig skriver ud.
- GitHub-token og fyrets login logges aldrig.

## Arbejdsgang (kort)

1. Læs hele `AGENTS.md`.
2. Hent loggen fra GitHub.
3. Mål før du bygger. Byg ikke noget uden at spørge.
4. Review-agenter, read-only, før noget meldes færdigt.
5. Byg APK, verificér version med `aapt2 dump badging`, commit og push til
   `origin/main`, giv APK-link, og sig «opdater nu» eller «vent til …».
