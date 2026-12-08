# Simulering af brændefyrings-estimatet

Et lille JVM-værktøj, der afspiller en syntetisk temperaturkurve gennem **appens
egen kode** — ikke en kopi af reglerne. Det gør det muligt at måle estimatets
fejl, ankret, klampen, slippet og læringen uden at vente på rigtige fyringer.

## Sådan kører du det

```bash
bash tools/sim/build.sh              # bygger (kopierer app-kilden, se nedenfor)
bash tools/sim/run.sh demo.csv       # kører en kurve (med seed, se nedenfor)
bash tools/sim/run.sh curves/kold_start_700.csv   # en af kurverne
bash tools/sim/run.sh curves/x.csv --no-seed      # tom historik (den gamle adfaerd)
bash tools/sim/run.sh curves/x.csv 1796600000     # valgfrit: andet starttidspunkt (epoch)
py -3 tools/sim/run_all.py           # alle kurver, med og uden seed -> resultater.md
```

Kurveformat: én linje pr. måling, `minutter;temperatur` med semikolon. Linjer, der
starter med `#`, springes over. Skridt på 10 minutter svarer til appens eget tjek.

To slags `#`-linjer styrer pillefyret, som ellers er slukket (`state_9`, 0 kW):

```
# state: state_5     pillefyret kører
# kw: 11             dets effekt
```

## Parameter-sweep og støj-stress

To værktøjer prøver slutningen systematisk i stedet for én kurve ad gangen:

```bash
bash tools/sim/build.sh
py -3 tools/sim/sweep.py                  # hold 15-90, alle kurver pr. variant
py -3 tools/sim/sweep.py --rawflat       # + raa krav i flad-slutningen
py -3 tools/sim/sweep.py --nosmoothfall  # uden udjaevnét noed-krydsning
py -3 tools/sim/stress.py --reps 8 --tail 60 \
    tools/sim/build/sweep/<variant>/classes
```

`sweep.py` retter `END_HOLD_MINUTES`, `SMOOTH_MINUTES` og `FLAT_MINUTES` i en
**kopi** af `WoodFire.java`, kompilerer hver variant for sig og måler den
lærte varighed mod kurvens facit. `stress.py` laver AR(1)-støjede udgaver af
kurverne (sigma 1 K, rho 0,7, en fast forskydning pr. kurve) og måler, hvor
ofte slutningen rammer ved siden af. Med `--tail 60` fortsætter kurven 60
minutter efter sit sidste punkt, som appen gør, når den bliver ved med at
måle. Begge skriver en `*-resultater.md` ved siden af.

## Hvad der køres

`build.sh` kopierer disse syv klasser fra `fyrtimer-android/` til
`tools/sim/build/src/`:

`WoodFire`, `TimerStore`, `WoodModel`, `PelletEstimate`, `Diag`, `Weather`,
`WoodStart`

Derefter kaldes `WoodFire.sample(context, temp, false, 0.0, NaN)` for hvert punkt
— præcis den vej appen selv måler. Anker, klamp (5.27), slip (5.54), bud (5.55),
`braende;dom` og læringen kører derfor i den rigtige kode.

**App-koden i `fyrtimer-android/` ændres ikke.** To ting patches kun i kopien, og
kun fordi Windows opfører sig anderledes end Android:

1. **Uret.** `System.currentTimeMillis() / 1000` erstattes med `Clock.now()`, så
   simuleringen kan sætte tiden til hvert kurvepunkt. `Clock` er en ny klasse i
   kopien; uden et sat ur returnerer den den rigtige tid.
2. **Historikfilen.** `File.renameTo` overskriver ikke en eksisterende fil på
   Windows, så `TimerStore.writeText` blev tavst ved med at beholde den første
   måling. Kopien bruger `Files.move(..., REPLACE_EXISTING)` i stedet. På
   telefonen (Linux) er det ikke et problem.

## Historikken seedes (vigtigt)

Uden historik er estimatet `provisional` i over to timer, og det foerste bud
bliver gemt sent og lavt — fx 50 min ved 210 min inde paa en 700-minutters
fyring. Det er appens adfaerd paa en frisk installation, men **ikke** den
tilstand telefonen staar i, hvor der ligger 13 laerte fyringer.

`Sim` seeder derfor de 13 fyringer, appen har (start=varighed fra
`braende;gemt` 7/12), gennem `WoodModel.add`, saa `komplet` ender paa 13 som i
drift. Felter, der ikke findes pr. fyring i 24-timers-loggen, er sat til de
typiske vaerdier fra loggens udfaldslinjer: top 76-80, stigning 31-34 K, fald
-6 K/time, start 45,5. Kun de tre bud, loggen kender (632, 238, 340), er sat;
resten staar som NaN og taeller ikke med i fejlbaand og traefsikkerhed.

Skaevhed (0,25) og svinggraense (pille 0,497 / braende 1,817 — altsaa graense
1,10) seedes ogsaa, fordi de indgaar i buddet. Se `fund.md` for hvad forskellen
mellem seed og ingen seed betyder for resultaterne.

## Stubs

`tools/sim/stubs/` indeholder det, en JVM ikke har:

- `android.content.Context` og `android.content.SharedPreferences` — prefs i
  hukommelsen, `getFilesDir()` peger på `tools/sim/build/tmp`.
- `dk.fyrtimer.app.Secret` — ingen keystore, værdier gemmes som klartekst.
- `dk.fyrtimer.app.Stoker` — henter intet fra StokerCloud.
- `dk.fyrtimer.app.Notify`, `AlarmScheduler` — ingen notifikationer eller alarmer.
- `dk.fyrtimer.app.BuildConfig` — version "sim".

`org.json` hentes som rigtig jar i `lib/json.jar` (Maven Central), fordi Androids
egen `org.json` kun findes på telefonen.

## Output

Pr. kurvepunkt: minut, temperatur, `ok`, `reason`, `min` (det viste tal), `total`
(den låste længde), `inde` (minutter inde i fyringen), `burn_start` og `prov`.

Til sidst: de lærte fyringer (`WoodModel.load`), et facit og de loglinjer, appen
selv skrev (`braende;…`, `optaending;…`), så klamp, slip og dom kan læses direkte.

Facit har to tal, og de svarer til hvert sit spørgsmål:

- **første gemte bud** — det bud appen faktisk gemte (`braende;bud`), med
  minutter inde og `total`. Det er dét, fejlen måles på i `braende;dom`.
- **sidste rolige bud** — det tal appen stod på, lige før fyringen sluttede. Det
  viser, om nedtællingen nåede frem i tide.
- **facit** læses fra kurvens `# varighed_minutter`; krydsningen under grænsen
  regnes også ud af kurven, så de to kan holdes op mod hinanden.

`total` kan stå som `-` i den første tid efter optændingen: den låste længde
sættes først, når fyringen er "settled" (45 min inde). Det er appens adfærd, ikke
en fejl i værktøjet.

## Kilder til kurver

Kurverne i `tools/sim/curves/` er lavet med kendt facit (varighed, top,
starttemperatur) ud fra de målte fyringer i `logs/fyrtimer-log.txt` — fx 823,
899, 883/1005, 763 og 357 minutter. Se `tools/sim/kurver.md` for hvilken kurve
der prøver hvad. Kør dem enkeltvis eller i en løkke:

```bash
for f in tools/sim/curves/*.csv; do echo "== $f"; bash tools/sim/run.sh "$f" | tail -20; done
```

## Historik: gaettede eller maalte traek

- `--seed` (standard): 13 fyringer med gaettede top/stigning/fald.
- `--seed-extra=N`: som ovenstående plus N syntetiske ældre fyringer.
- `--seed-real`: 15 fyringer med de traek, appen selv har logget
  (`seed-real.csv`, dokumenteret i `seed-real.md`). Bruges til at afproeve den
  lineære model, der først tager over ved `LEARN_COUNT = 15`.
