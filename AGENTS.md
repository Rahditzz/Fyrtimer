# LÆS HELE AGENTS.md, FØR DU GØR NOGET

**Hele filen skal læses — ikke kun toppen.** Reglerne står overalt i den, også
langt nede: versionsnummeret (efter 5.99 kommer 6.0), hvordan loggen hentes,
hvad der må bygges, og hvad der ikke må røres. Den blev glemt 14/12, fordi den
regel står nede i afsnittet om 5.0. Læs derfor filen til ende ved hver ny
opgave, og slå efter i den, før du bygger, før du skriver et tal, og før du
melder noget færdigt.

# Fyrtimer

To udgaver af samme app:

- `app.py` + `static/` — lokal Python-server til computeren (port 8770).
- `fyrtimer-android/` — native Android-app med samme UI i en WebView.

## Husk

- **Brug det antal agenter, der giver det bedste og mest præcise
  resultat.** Er opgaven ikke bare én lille rettelse, så sæt agenter på de
  dele, der kan undersøges hver for sig: én måler noget op mod loggen, én
  kortlægger koden, én efterprøver et tal eller en antagelse. Giv hver agent
  en klart afgrænset opgave — gerne read-only, og aldrig to agenter i samme
  fil — og saml deres svar, før der rettes. Små eller tæt sammenknyttede
  rettelser laves selv. Antallet bestemmes af opgaven, ikke af vane: hellere
  tre agenter der måler hver sin ting end én der gætter.
- **Gennemprøv altid ændringer med Maks agenter.** Ingen ændring bygges
  eller meldes færdig, før review-agenter har læst den: én på logik og
  regressioner i den ændrede kode, én der læser de berørte filer og leder
  efter det, der blev overset. Read-only, og aldrig to agenter i samme fil.
  Finder de noget, rettes det, og gennemgangen køres igen, hvis rettelsen er
  væsentlig. Det gælder også små rettelser.
- **Flere vinkler, så vælg det bedste.** En problemstilling undersøges
  altid fra mindst to sider, før der vælges løsning: stil agenterne det
  samme spørgsmål med hver sit udgangspunkt — fx én der vil rette årsagen
  i koden, én der vil lægge et værn eller en måling ved siden af, og én
  der læser loggen for at se, hvad der faktisk skete — og stil forslagene
  op mod hinanden. Vælg det bedste forslag, eller en kombination af to, når
  de dækker hver sin halvdel af problemet. Skriv kort i svaret, hvad der
  blev valgt, og hvorfor de andre blev valgt fra — også når kun ét forslag
  kunne bruges. Er agenter ikke til at starte, sig det åbent og lav de
  samme vinkler selv.
- **Loggen må ikke ryddes endnu.** `Ryd` under *Log* sletter både
  `fyrtimer-log.txt` og `fyrtimer-log.1.txt`, altså hele historikken. Sig
  først til, når 4.96 er set i en rigtig fyring: `fyr;diff_over=` og et
  `over=` uden `null`, `braende;start;temp=;stigning=;pellet=`, `start=` i
  `optænding;udfald` og gerne `pille;kort;sek=`/`sek=` i `pille;stop`. Indtil
  da skal loggen blive liggende, så de linjer kan læses.
- **Versionsnumre: efter 5.99 kommer 6.0 — ikke 5.100.** Altid to cifre efter
  punktum (6.0, 6.01, 6.02 …), saa de sorterer rigtigt som tekst, og et nummer
  maa kun bruges én gang. `appVersionCode` stiger med én for hver build, uanset
  navnet. Reglen staar ogsaa i afsnittet om 5.0 nedenfor; den staar her, fordi
  den blev glemt 14/12, hvor 6.0 blev kaldt 5.100.
- **Loggen hentes altid fra GitHub — spørg aldrig om den.** Appen uploader
  selv til `logs/fyrtimer-log.txt` på gren `main` i `Rahditzz/Fyrtimer` (se
  `GitHubLog.java`: `PATH = "logs/fyrtimer-log.txt"`, `BRANCH = "main"`, filen
  overskrives). Start hvert log-tjek med `git fetch origin` og læs filen fra
  `origin/main`. Bed aldrig om vedhæftning, udklip eller «send loggen» — den
  ligger der allerede. Er der ingen ny upload, sig det og vent: filen kommer
  først ved næste upload fra telefonen, og den kan ikke hentes før.
- **Paamindelsesfilen skal altid være ladt igen.** `logs/paamindelse.json` er
  engangs: et `id` vises kun én gang, og derefter gør filen ingenting. Efter
  hver afsendelse, hver test og hver fejlretning skal der stå et **nyt, ubrugt**
  `id` med `"naar": "udfald"`, `"send": true` og et `efter` fra samme dag —
  ellers kommer der ingen log ved næste fyring. Tjek det ved hvert log-tjek,
  sammen med loggen: står id'et allerede i en `paamindelse;vist` eller
  `paamindelse;sendt`-linje, er filen brugt op og skal lades igen med det
  samme. Sig det højt, når den lades, og hvad det nye id er.
- **Siden 5.07 behøver filen intet `id`.** Nøglen laves da af fyringens
  slutning (`udfald-<tid>`), og filen kan ligge permanent. Står der et `id`,
  vinder det. Et nyt `id` på en fyring, der allerede er sendt, giver en ekstra
  afsendelse — og en fyring, der måles om med en anden længde, får en ny nøgle
  og sender igen.
- **Før hver build: skriv først, hvad der er under test lige nu, og om
  ændringen rører ved det** - fyrlogik, estimat, ur eller en loglinje vi
  venter på. Rører den ved noget, der måles, skal den vente eller deles op.
  Svaret skal komme før byggeriet, ikke bagefter.
- **Commit og push altid efter en ny build.** Når en ny version er bygget og
  APK'en er kopieret til `releases/Fyrtimer.apk`, skal ændringerne committes og
  pushes til `origin/main` med det samme. Appen henter selv næste APK fra
  GitHub, så en version, der kun ligger lokalt, kan telefonen ikke få. Tag kun
  filerne for den nye version med — ikke untracked skrammel. Thomas bad om
  dette 27/12 (efter 6.21).
- **Sig altid, om der skal opdateres nu eller senere.** Hver gang der er bygget
  en ny version, skal svaret indeholde et klart «opdater nu» eller «vent til …»
  med grunden. «Nu» når ændringen retter noget, der er i drift (fx et skævt bud
  midt i en fyring), eller når den er harmløs at installere. «Senere» når
  fyringen er ved at blive målt færdig, eller når ændringen rører det, der
  testes.
- **«Slet sidste fyring» bruges kun, når jeg siger det.** Thomas har aldrig brugt
  den. Den sletter den nyeste målte optænding og mærker den som ignoreret, så
  den ikke bliver lært igen fra historikken. Den er kun rigtig, når en målt
  fyring er beviseligt forkert: en prøvefyring med et par brænde, en fyring hvor
  pillefyret tog over, eller en fyring målt fra et startpunkt der lå timer
  forkert. Aldrig for at rette et fyldmærke eller et skævt bud. Sig altid til
  først, og skriv hvilken fyring (`start=`) der ryger.
- **Det må ikke være nemt at lave en menneskelig fejl.** Enhver handling, der
  ændrer noget, skal kunne ses bagefter (vis den valgte tilstand, ikke kun en
  kvittering der forsvinder), og en fejl skal kunne fortrydes uden at gætte.
  Farlige handlinger — sletning af en målt fyring, rydning af loggen — skal have
  en bekræftelse. Er en knap let at ramme ved et uheld, skal den enten vise sin
  tilstand eller spørge først. Fyldmængden er et eksempel: knappen viser sit
  mærke efter en genindlæsning (`config.wood_fill`), og fortryd virker kun i to
  minutter, så et fornyet tryk ikke sletter et rigtigt mærke.
- **Spørg om betaling, når det bliver nødvendigt.** Ikke som et generelt
  tilbud, og ikke fordi en opgave er svær. Sig til, når (a) dagens timeloft er
  ramt midt i en opgave, eller (b) en opgave tydeligt kræver en model, der ikke
  er på gratisplanen. Starter er 8 $/md: 50 timer i døgnet i stedet for 30,
  plus GPT-6 Luna, Muse Spark, Claude Haiku 5.5, Muse Ember og GPT-6.1 Terra.
- **Log alt, der ellers skulle gættes eller huskes.** Enhver beslutning,
  appen tager, skal stå i loggen med sine tal — også når den beslutter *ikke* at
  gøre noget. Er en gren, en afvisning eller et fravalg uden en linje, er det en
  fejl i logningen, ikke et frit slag for gæt. Kendte huller, der lukkes i 5.0:
  `braende;beholdt;burn_start=;spring=;dip=` når et spring afvises som ny
  optænding, `braende;paafyldt;nej;grund=lavt_spring;rise=` når en påfyldning
  afvises, `braende;bias=;foer=;ny=` når skævheden ændres, og
  `laert;nej;grund=kort|lang;min=` når en fyring er uden for grænserne.
- **Brændefyret er altid der; pillefyret kan være slukket.** Brændefyret er
  selve kedlen og findes altid — der er ingen til/fra for det. Kun pillefyret
  kan være «ikke aktivt» (giver ingen varme), og der er altid strøm på det.
  Siger Thomas bare «fyret», skal der spørges, hvilket af de to fyr der menes,
  før der svares.
- **Alle målinger kommer fra pillefyret.** Brændefyret har også sin egen
  kedel, men alle data — temperatur, effekt, forbrug — læses på **pillefyrets**
  kedel, hvor sensorerne sidder. Estimatet for brændet regner derfor ud fra
  pillefyrets kedeltemperatur, ikke brændefyrets egen.
  De to kedler **deler vand**, og cirkulationen er en automatisk adaptiv
  cirkulationspumpe. Hvor hurtigt varmen fra brændefyret når den målte kedel
  afhænger derfor af pumpens aktuelle trin og af anlægget — ikke af et fast
  tal. Forsinkelsen skal læses af temperaturkurven, ikke regnes ud fra pumpen.
- **Uret på fyret passer — det er StokerCloud, der skriver lokal tid som UTC.**
  Thomas kan ikke stille fyrets ur, og det skal han heller ikke. Forskellen er
  +1 time om vinteren og +2 om sommeren, og appen trækker den fra selv
  (`froe;offset=…;brugt=ja` og `graf;offset=…;brugt=ja`). Bed aldrig om at
  stille uret — flyt i stedet rettelsen ind i appen, så tiden passer dér.
- **Spoerg om skalaen, naar et tal ikke kan laeses alene.** `pct=29` eller
  `kw=4,9` siger intet, foer baade bunden og toppen er kendt - her 10 % til
  16 kW. Staar skalaen, enheden eller en graense ikke i loggen, saa spoerg om
  den i stedet for at bygge videre paa tallet. 5.13 var paa vej til at bygge
  en regel paa `pct` uden at vide, at pillefyret har et gulv paa 10 %, og
  derfor blev 0,9 K/min foreslaaet som graense for noget, et 16 kW fyr selv
  kan overskride.
- **Anlaeggets indstillinger skal i loggen, ikke i en besked.** `Stoker
  .settingValue("boiler", "boiler.diff_under", ...)` kan allerede laese
  fyrets menu, og StokerCloud svarer med `val`/`min`/`max`. Log dem én gang
  pr. version som `pille;anlaeg;...`, saa skalaen staar i loggen. Kun
  telefonen kan hente dem.
- **Naar loggen ikke kan svare, saa mind om `tools/stoker.ts`.** Beslutning
  5/12: anlaeggets indstillinger og feltnavne skal i loggen én gang pr.
  version (`pille;anlaeg`, `pille;noegler`), saa der ikke skal et projekt mere
  til for at laese dem. Viser det sig to gange, at vi mangler et opslag, som
  loggen ikke kan give, saa foreslaa `tools/stoker.ts` i dette repo: den skal
  ligge uden for `app/src`, saa den aldrig kommer i APK'en, og dens `.env`
  skal i `.gitignore`.
- **Fyldknapperne fjernes kun, hvis det giver mening.** De tre knapper
  (Lille/Normal/Fyldt) er en overgangsløsning, og fyldningen skal helst tælles af
  optændingen selv. Men de bliver stående, indtil loggen viser, at en fyring
  aldrig bliver uden mærke - og at mængden stadig kan læses. En knap, der fjernes
  for tidligt, giver et forbrug, der er for lavt uden at nogen opdager det.
- **2026 er delvis med vilje.** `wood_fills_year` tæller kun tryk fra 5.13 og
  frem, og der findes ingen data fra før: loggen er 24 timer og bliver
  overskrevet ved hver upload. Thomas har besluttet at regne forbruget for resten
  af året i stedet for at taste en startbeholdning. 2026 bliver altså "fra
  5. december", og 2027 er det første hele år. Sig det som et faktum - og foreslå
  ikke en startbeholdning igen.
- **`trend` i `braende` er en 120-minutters hældning, ikke temperaturen nu.**
  Et fyr, der lige er tændt, kan stige i ti minutter, mens `trend` stadig er
  stærkt negativ (5/12: 37,7 → 37,7 → 38,0 → 38,8 på otte minutter, mens
  `trend=-12.8`). Læs de målte temperaturer, før du siger, at varmen ikke er
  kommet.
- **Mind Thomas om at maale braendkammeret, foer der taendes op naeste gang.**
  Der skal bruges tre indvendige maal i cm: hoejde x bredde x laengde. Uden
  dem viser kortet "Braendeforbrug" en streg, og der kan ikke regnes rummeter.
  Braendet er laengere end normalt og skal kunne ligge i kammeret, saa det er
  laengden indvendigt, der taeller.
- **Fyldningsgraden er en fast antagelse, ikke en knap.** Thomas vil ikke
  justere i appen, og der bliver ikke maalt maengder. Derfor regnes der med
  0,9 - lidt under 100 %, fordi som i pallebraendet stikker ud og fyret ikke
  bliver pakket helt taet. Tallet staar ét sted i koden med begrundelsen, og
  det ganges paa ved visning, saa en senere rettelse rammer alle aar paa én
  gang. Det rettes kun, hvis aarstallet viser sig forkert mod et kendt indkoeb.

## Sådan regulerer brændefyret (Vigas)

Brændefyret er en Vigas-forgasningskedel med digital styring, og **setpunktet
står på 70 °C** (set på displayet 3/12). Den holder selv temperaturen ved at
**pausefyring**: er kedlen over setpunktet, stopper blæseren, og temperaturen
falder; når den er faldet nok, starter blæseren igen, og temperaturen rejser sig
hurtigt.

Cirkulationspumpen er en **Grundfos ALPHA2 D** (elektronisk, adaptiv). Den
skifter selv trin efter modstanden i kredsen, så den kan også lave små bølger i
temperaturen — men det er blæserens pause og start, der dominerer svinget.

**Brug aldrig displayets setpunkt som loft for kurven.** Det står på 70 °C, men
kedlen går langt over: loggen viser **80,8 °C 2/12 kl. 18.22** (`top=81`) og
74,4 °C 3/12 kl. 10.42 på et lille fyr. Kun de **mælte** temperaturer i loggen
må bruges — ikke hvad styringen står på.

Et fyldt fyr giver altså både **højere top og større udsving** end et lille. Det
er stadig udsvingene i opstartsfasen, der er det rene signal om fyldmængden,
men toppen må ikke afvises som konstant.

Det betyder for estimatet:

- Svinget på omkring 1 K i loggen (`amp`, `swing`) er **blæserens pause og
  start** — ikke cirkulationspumpen. Båndets bredde og pausens længde er
  styringens egenskaber.
- Mens der er brænde nok, ligger temperaturen på setpunktet. Toppen siger altså
  ikke, hvor meget brænde der er tilbage.
- Faldet begynder først, når brændet ikke længere kan holde setpunktet. Det er
  det fald, fremskrivningen regner på.
- Efter en pause rejser temperaturen sig hurtigt. Derfor må et spring **kun**
  være en ny optænding, hvis temperaturen har været under tom-grænsen i mindst
  10 minutter først (4.99.7) — ellers blev hver pause læst som en ny fyring.
- **Udsvingene i starten af kurven afhænger af, hvor meget der er fyldt i — men
  de hører kun til, indtil bålet falder til ro.** Lidt brænde giver små udsving,
  et helt fyldt fyr giver store, og derefter lægger ilden sig på setpunktet og
  svinger ens uanset fyldmængde. Det betyder:
  - `amp` kan kun sige noget om fyldmængden, hvis den måles i **opstartsvinduet**,
    mens bålet falder til ro (5.0) — ikke over hele fyringen.
  - Små udsving tidligt må **ikke** læses som et svagt fyr.
  - Estimatet er ikke til at stole på i den første time, mens bålet falder til
    ro; kurven er drevet af optændingen og overophedningen, ikke af brændet.

## 4.96 (i drift)

1. Optændingen tælles fra springet — stigning over 0,9 K/min i fem minutter —
   ikke fra 60 °C. Log: `braende;start;temp=;stigning=;pellet=`.
2. Starttemperaturen er temperaturen lige før springet. Den skrives som
   `start=` i estimatet og i `optænding;udfald`, og indgår i modellen som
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

## 4.97 (i drift)

1. Ét ur: `froe;offset=…;brugt=…` (hed før `froe;forskudt`, som lød som en fejl på
   fyrets ur). Det er StokerClouds lokal-tid-som-UTC: +1 t om vinteren, +2 om
   sommeren. Grafen trækker samme forskydning fra (`graf;offset=…;brugt=…`), så
   værktøjstippet viser samme tid som telefonen. Uret behøver ikke stilles.
2. Alarmen står i loggen: `alarm;ring;grund=lav|snooze;temp=;graense=`,
   `alarm;afvist;ringede=;snoozet=` og `alarm;snooze=<min>min;til=`. Et
   temperaturtjek, der fejler, skrives som `alarm;tjek=fejl;…` i stedet for at
   forsvinde.
3. Stille-tiden gælder alle appens beskeder: i vinduet går de til kanalen
   `fyrtimer-stille` (ingen lyd, vibration eller tændt skærm) og logges med
   `;stille=ja`. Slås stille-tiden til, mens alarmen ringer, tier den straks.
   Klokkeslættet vælges i lister med timer og minutter.
4. `diff=` i statuslinjen falder tilbage til den kendte differens under, som
   `over=` allerede gjorde.
5. `braende;venter;grund=pille;stigning=;kw=;temp=` skrives, når brændefyret
   stiger, mens pillefyret stadig har effekt (højst hvert 30. minut).
6. `braende;spring;start=;burn_start=;temp=` skrives, når en ny fyring
   registreres, så starttemperaturen kan læses uden at grave i JSON'en.

`optænding;udfald` skrives med æ - både i koden og i loggen.

## 4.98 (i drift)

Buddet blev aldrig gemt, og det var grunden til, at præcisionen stod stille:
`optænding;udfald` havde altid `bud=0` (2/12 kl. 04.12), så skævheden blev rettet
af 2 målinger efter flere ugers brug.

1. Fyringen læres, når den er brændt ud. `estimate` vendte før om med `below`,
   inden `learnHistory` blev kaldt, så den levende vej kunne aldrig lære en
   fyring, der sluttede - kun grafen (froe), som ikke kender buddet.
   `learnHistory` kaldes nu lige før `below`-returen.
2. Det viste bud gemmes pr. fyring (`TimerStore.setWoodBud` / `woodBudNear`,
   12 stk., det første ikke-foreløbige bud). `buildBurn` bruger det i stedet for
   at regne `predicted` forfra, så skævheden rettes efter det, appen faktisk
   sagde. Fyringer, appen ikke så fra starten, har stadig intet bud.
3. `WoodModel.Burn.shownBud` markerer, at buddet er ægte. Kun sådan et bud må
   rette skævheden.
4. `braende;laert;grund=levende|froe;bud=;min=;start=` viser, hvilken vej
   fyringen blev lært.

Rører ikke udregningen af buddet - kun hvad der gemmes, og hvornår der læres.

## 4.98.1 (besluttet 2/12 - udskudt fra 4.98)

De tre ting nedenfor rører ikke fyrlogikken, men de ændrer logformatet, så de
venter til 4.98 er set i en fyring.

Loggen er 880 linjer og 257 kB pr. døgn. `status` er 54 % og `baggrund;temp`
35 %, fordi `braende={…}` skrives med `"updated":<epoch>` hver gang og derfor
aldrig afdubber. `baggrund;temp` skrives af `WoodCheckReceiver`, altså når appen
er lukket - den er den eneste linje om natten og må ikke fjernes, kun afdubbes.

1. Afdub `braende={…}`: drop `"updated"` fra `WoodFire.forLog`, og skriv kun
   blokken, når den er ændret siden sidste linje. Er den uændret, skrives
   `braende=uændret;gentaget=<antal>`, og næste ændring skriver den fulde blok
   med `gentaget=` med. Intet forsvinder - kun gentagelser. Rører hverken model
   eller bud.
2. Støj: `pille;min=…;grund=ok` (130 linjer) og `braende;historik;foer=;efter=`
   (170 linjer) skrives kun, når noget er ændret.
3. «Brændet er snart brugt» må ikke skrives, når buddet er urimeligt (677 min =
   11 timer den 2/12): spring besked og hændelse over, når `left` er over 180
   min, og skriv i stedet `braende;venter;grund=bud;min=…` i loggen.


## Kriteriet for at estimatet er faerdigt (aftalt 5/12)

**15 %.** Maalt paa fyringer EFTER 5.20 — de aeldre er maalt med det gamle
anker og taeller ikke med i samme stikproeve.

- **Fungerer:** median fejl <= 15 % over de sidste fem fyringer, og ingen
  enkelt over 25 %.
- **Stabilt:** det holder fem fyringer i traek **uden at koden rettes imellem**.
  Rettes der noget for hver fyring, er det tilpasset, ikke faerdigt.
- **Faerdigt kraever derudover:** ankeret inden for ca. 15 min af den maalte
  optaending, at nedtaellingen aldrig naar nul, mens fyret er over tom-graensen,
  og at hver linje i loggen kan forklares uden at gaette.
- **100 % kan ikke naas.** Fem fyringer med samme bud paa 801 min gav 695, 721,
  760 og 763 minutter — 68 minutters spredning (9 %) paa det samme fyr. Modellen
  kan ikke blive bedre end spredningen i det, den maaler.
- Buffy siger til, naar kriteriet er opfyldt — paa fem fyringer i traek, ikke paa
  én god aften.

## Prøveside uden telefon (12/12)

`tools/ui/proev.html` viser appens EGEN `index.html` i en ramme i browseren, med
en falsk Android-bro i stedet for `window.Native`. Siden er den samme fil, som
ligger i APK'en, så knapper, felter og tekster kan ses og trykkes på uden en
telefon.

```
py -3 -m http.server 8781 --bind 127.0.0.1     (fra repo-roden)
åbn http://127.0.0.1:8781/tools/ui/proev.html
```

Broen svarer med faste tal (67,6 °C, grænse 60, brændet om 660 min) og gemmer
`saveTempAlarm`, så valget «kun vibration» kan ses i kortet.

`py -3 tools/ui/replay.py` kører kurverne i `tools/sim/curves/` gennem appens
egen kode og skriver `tools/ui/replay.json`. Prøvesiden afspiller dem i 1×-300×,
så Status-kortet viser temperatur, tal og ur fra en rigtig fyring i stedet for
fra StokerCloud. Det er den samme beregning som telefonen laver, ikke en
efterligning i JavaScript. Den kan IKKE vise
noget, der kræver Android: vibration, lyd, notifikationer, baggrundstjek og
StokerCloud. Til det skal en emulator til, og den er ikke installerede i
`.toolchain/sdk` (der er hverken `emulator/` eller `system-images/`).

## 6.21 (bygget 27/12)

**Manuel tænd/sluk virker nu også, når pillefyret er tændt uden at varme.** 24/12 gik
pillefyret fra `state_14` (off) til `state_9` efter et tryk på «Tænd fyret», og bagefter
kunne det ikke slukkes igen fra Manuel styring: «Sluk fyret» blev låst, og der kom ingen
`stop;grund=tryk` i loggen. Årsagen er, at StokerCloud melder `running=false` i `state_9`
(«Stoppet – temperaturen er opnået»), selv om fyret stadig er tændt/aktiveret. Appen brugte
`running` til at styre knapperne.

- Pillefyret har altid strøm. On/off betyder aktivt eller slukket, og off er `state_14`.
  `Controller.parse` sætter nu `active` = ikke off, også i `state_9`. Mangler
  tilstandskoden, bruges `running` som før. `state_14` hedder fortsat «Slukket» i loggen.
- Under «Manuel styring» er «Tænd fyret» kun aktiv, når fyret er i off, og «Sluk fyret» er
  aktiv i alle andre tilstande — også `state_9`. «Sluk fyret» virker også under en kørende
  timer eller tving-tilstand, som før. Mister appen forbindelsen, er begge knapper låst.
- Hintet viser, når fyret er tændt men venter på temperaturen, og at «Sluk fyret» sætter det
  i off.
- `VerifyReceiver` bekræfter nu kun stop, når fyret er i off. Bliver det stående i `state_9`
  efter et stop, kommer alarmen «Fyret stoppede ikke». `WatchReceiver` regner `state_9` som
  tændt, så et fald til `state_14` under manuel drift giver «Fyret er gået ud».
- Prøvesiden (`tools/ui/proev.html`) har fået en falsk off-tilstand og svarer på manuel
  start/stop.
- Loggen: `stop;grund=tryk;timer=…;manuel=…` og `pille;tilstand=…→state_14` som før.
- Rører ikke brændefyr, pilleestimat, ur, anker eller fyringslogik.
- Ikke set i drift endnu.

## 6.20 (bygget 25/12)

**Logafsendelser viser, hvilken telefon de kommer fra.** To telefoner skriver
fortsat til samme fil og overskriver den. Nu står telefonens mærke og model
(fx `samsung SM-S942B` eller `Google Pixel 10`) i commit-beskeden og på
`log;github;sendt`-linjen.

- `GitHubLog.device()` tager `Build.MANUFACTURER` og `Build.MODEL`, trimmet.
  Semikolon og linjeskift erstattes, så værdien ikke kan dele loglinjens felter.
  Er begge tomme, står der `ukendt`.
- Commit-beskeden er nu `Log fra telefonen (6.20) - N linjer - samsung SM-S942B`.
- `log;github;sendt` har fået `enhed=…` efter `sti=…`. Linjen skrives efter
  upload, så `enhed=` på den linje står i den næste log fra samme telefon; den
  aktuelle afsendelse ses straks i commit-beskeden.
- Rører ikke fyrlogik, pilleestimat, ur, anker eller andre loglinjer.
- Ikke set i drift endnu.

## 6.19 (bygget 24/12)

**Minutfeltet husker det sidste valg.** Under «Manuel styring» står antallet af
minutter tilbage som det, du sidst satte tvangskørslen af den eksterne snegl
til — også efter at appen har været lukket eller telefonen har været genstartet.

- Valget gemmes i `TimerStore` som `auger_force_minutes` (1–15, standard 15).
  Det gemmes, når knappen starter en manuel tvangskørsel (`startAugerForce`),
  også hvis StokerCloud afviser kaldet bagefter. Stop ændrer det ikke, og
  kalibreringens eget minutfelt (`calFillMin`) rører det ikke.
- `status()` har fået `config.auger_minutes`, og siden sætter feltet ud fra det
  én gang (`augerMinutesLoaded`), så de faste statusopdateringer hver 25. sekund
  ikke skriver over det, brugeren er ved at taste. Mangler feltet, eller er
  værdien uden for 1–15, bliver feltet stående på 15.
- Når værdien ændres, skrives `snegl;minutter;fra=…;til=…` i loggen.
  `auger_force_` er fortsat undtaget i `SettingsLog`, så valget ikke støjer i
  indstillingsloggen.
- Valget følger med i en fuld backup som de andre ikke-hemmelige indstillinger.
  En gammel backup uden nøglen giver 15. Logout rydder det ikke.
- Prøvesiden (`tools/ui/proev.html`) efterligner også den huskede værdi.
- Rører ikke brændefyr, pilleestimat, ur, anker eller fyringslogik.
- Ikke set i drift endnu.

## 6.18 (bygget 24/12)

**Knap til at tvangskøre den eksterne snegl.** Under «Manuel styring» er der
kommet et felt til antal minutter og en knap, der tvangskører den eksterne
snegl, når fyret har været løbet tør for piller og sneglen skal fyldes helt op.
Mens sneglen kører, skifter knappen til «Stop tvangskøring».

- Feltet er NBE's «Tvangskør Ekstern Snegl» (`auger.forced_run`, menuen
  `hopper`), det samme kald kalibreringen bruger (`Stoker.forceAuger`).
  Det er den eksterne snegl, ikke den interne doseringssnegl.
- 1–15 minutter pr. gang. 15 minutter er NBE's anbefaling og samme loft
  (900 sekunder) som kalibreringen allerede klipper ved.
- Tryk på knappen spørger først «Tvangskør ekstern snegl i X min?». Stop
  spørger ikke. Imens den kører, er minutfeltet låst.
- Tilstanden ligger i `TimerStore` (`auger_force_until`,
  `auger_force_seconds`), så knappen også viser «Stop tvangskøring», hvis
  appen genstartes eller åbnes igen, mens sneglen kører. Feltet
  `auger.forced_run` standser selv efter det antal sekunder, der er sendt.
  En fuld backup rydder tilstanden ved gendannelse, så en gammel kørsel ikke
  dukker op igen.
- `status()` har fået `auger` med `{active, until}`. Er tiden gået, ryddes
  tilstanden i `status()` efter opslaget, og slutningen skrives i loggen.
  Knappen går tilbage til «Tvangskør ekstern snegl i X min».
- Kalibreringens `augerRun` bruger samme hjælper (`driveAuger`), så en
  snegl, der kører fra kalibreringen, også vises som «Stop tvangskøring».
  Kører kalibreringen sneglen, er Manuel-knappen låst med en henvisning til
  guiden, så et tryk ikke ødelægger en afvejning. Låsen følger guidens egne
  flag (`calActive` og `calAugerForced`) fra første sekund, og `calRunAuger`
  og `calAbort` henter straks frisk status, så knappen ikke venter op til
  25 sekunder. «Videre til afvejning» stopper sneglen, hvis den stadig
  kører. `calAugerForced` ryddes nu både i trin 2 (feltet standser selv) og
  i trin 3 (via `calRunAuger(0)`), så en senere «Afbryd kalibrering» ikke
  stopper en manuel kørsel.
- Trykkes Stop efter udløb, men før næste statuskald, skriver `driveAuger`
  alligevel `snegl;tvang;slut;grund=tid;…`, så slutningen ikke mangler i
  loggen. `logout` rydder en udløbet tilstand.
- En afvist skrivning fra StokerCloud bliver stående i fejlboxen efter
  `refresh()`, så knappen ikke bare ser død ud.
- Loggen: `snegl;tvang;kilde=manuel|kalibrering;sek=…;til=…`,
  `snegl;stop;kilde=…`, `snegl;tvang;slut;grund=tid;sek=…;til=…` og
  `snegl;tvang;nej;…;fejl=…` (eller `snegl;stop;nej;…`). Tryk logges som
  `tryk;…` som de andre knapper.
- Hændelseslisten får en linje ved start, stop (kun hvis noget kørte) og
  udløb.
- `logout` nægter at logge ud, mens sneglen tvangskører.
- `auger_force_` er undtaget i `SettingsLog`, så tilstanden ikke støjer i
  indstillingsloggen.
- Prøvesiden (`tools/ui/proev.html`) har fået en falsk `auger`-tilstand, så
  knappen kan ses skifte uden telefon.
- Rører ikke brændefyr, pilleestimat, ur, anker eller fyringslogik.
- Ikke set i drift endnu.

## 6.17 (bygget 22/12)

**Fyldknapperne virker hele fyringen.** Thomas kunne ikke mærke en fyring med
«Halv», når den havde brændt i mere end tre timer. 22/12 kl. 06.37 trykkede han
«Halv» 6 timer inde i fyringen fra kl. 00.30: loggen viste
`braende;fyldning=halv;burn_start=-;kl=…;levende=0`, og mærket blev lagt på
tryktidspunktet i stedet for på fyringen. Efter næste opdatering af kortet stod
der intet mærke, så det så ud som om knappen ikke virkede — og et nyt tryk
fjernede mærket igen.

- Årsagen: `setWoodFillLevel` og `setWoodFill` brugte kun `burn_start` som
  anker, når `now − start ≤ 3 timer`. En fyring brænder i 7–15 timer.
- Nu bruges `TimerStore.woodAnchorBurn` — det anker, kurven holder for den
  fyring, der brænder — hele fyringen igennem. Det slippes, når fyringen er
  slut. Er der ingen fyring, lægges mærket fortsat på nu, så `woodFillNear` kan
  finde det ved næste optænding inden for halvanden time.
- `config.wood_fill` (det aktive mærke på knappen) bruger samme anker, så
  mærket bliver stående på kortet efter en opdatering.
- Et mærke sat midt i en fyring virker nu også på buddet, fordi `estimate`
  læser mærket på ankeret. Klampen sørger for, at tallet kun falder.
- Knappen viser mærket med det samme efter et tryk. Samme knap fjerner kun
  mærket, hvis knappen allerede blev vist aktiv — to hurtige tryk sletter ikke
  et mærke, man ikke nåede at se (loggen 06.37.16–20 viste sæt/fjern/sæt/fjern
  på fire sekunder).
- `config.wood_fill_live` siger, om mærket hører til en fyring, der brænder,
  så kortets tekst og knapperne er enige med Java.
- `TimerStore.clearWood` rydder nu også `wood_anchor_burn` og
  `wood_rise_anchor`, så et gammelt anker ikke overlever historikken.
- Kortets tekster siger nu «på den næste fyring», når ingen fyring brænder, og
  at «Halv» giver kortere tid (det har været sandt siden 6.14).
- Rører ikke pillefyr, klamp, hale-loft, vejr eller upload. Ankeret bruges
  uændret; kun `clearWood` rydder nu et gammelt anker.
- Ikke set i drift endnu.

## 6.16 (bygget 22/12)

**Brændeforbruget skelner nu halv fra fuld.** Før talte hver fyring, kurven
fandt, som et helt kammer — også de halve. Så voksede årstallet med ca. 0,091 rm
pr. fyring, uanset om der var fyldt halv eller helt.

- `TimerStore` har fået to nye tællere i halv-enheder:
  `wood_auto_units_year` og `wood_auto_units_day` (1 = halv fyring, 2 = fuld
  eller uden mærke). 2 enheder er ét fuldt kammer. Antallet af fyldninger
  tælles uændret i `wood_auto_year`/`wood_auto_day`.
- `WoodVolume.units(fyld)` giver 1 for "halv" og 2 ellers; `rmOfUnits` regner
  rummeter = enheder / 2 × `perFill`.
- `fyld;auto=1` har fået `;fyld=`, så loggen viser vægten for hver fyring.
- `rebuildFillAuto` bygger tællerne om én gang (version 616). Poster, der blev
  lært før 6.14 uden mærke, slås op i `wood_fill`, hvis mærket findes der
  endnu; ellers tæller de som fuld. `WoodFire.ensureFillAuto` kaldes fra
  status og dagsresumeet, så ombygningen også sker, mens pillefyret kører.
- Sættes, rettes eller fjernes et mærke på en fyring, der allerede er talt —
  eller måles fyringen igen med et andet mærke — rettes halv-enhederne med det
  samme (`adjustWoodFillAutoUnits`).
- `dag;resume`: `rm_auto_dag` og `rm_auto_aar` er nu vejede; nye felter
  `auto_halv_dag` og `auto_halv_aar`.
- Kortet «Brændeforbrug» viser samme antal fyldninger, men rummeterne regnes af
  halv-enhederne. Teksten siger, at en halv fyring tæller som et halvt kammer,
  og at en fyring uden mærke tæller som et helt.
- Rører ikke estimat, bud, ur, anker, klamp, pillefyr, vejr eller upload.
  Opdateringen er harmløs at installere, også midt i en fyring.
- Ikke set i drift endnu.

## 6.15 (bygget 20/12)

**Halv-faktoren er rettet til 0,60.** Nu er der tre mærkede halve og seks
mærkede fulde fyringer, så reglen fra 6.14 siger, at `HALV_FAKTOR` skal måles
igen.

- Halve: 431, 491 og 507 min (median 491).
- Fulde: 649, 754, 782, 853, 866 og 906 min (median 817,5). 491 / 817,5 =
  0,600, rundet til 0,60.
- Den nye halvfyring 20/12 var ikke med, da 0,56 blev sat: bud 467 mod målt
  507 (+9 %). Med 0,60 ville buddet være 500 (+1 %). Thomas fyldte lidt over
  halv, så den halve fyring kan være en anelse længere end en ren halv.
- Kun `HALV_FAKTOR` og dens kommentar er ændret. Fuld og tom er stadig 1,0.
  Rører ikke pillefyr, anker, klamp, hale-loft, vejr eller upload.

## 6.14 (bygget 18/12)

**Fyldmængden bruges i buddet, og mærket gemmes på fyringen.** 18/12 viste
loggen, at buddet slet ikke reagerede på fyldningen: nattens halve fyring fik
868 min mod målt 431 min (−50 %), og fyringen 14/12 med mærket halv fik 916
mod 491 (−46 %). Fuld-fyringerne fik 754, 782, 853 og 906 min (bud 1040, 819,
1047 og 889). Mærket fandtes kun i loggen og i `wood_fill`, som kun husker 8
mærker — ikke på `WoodModel.Burn`.

- `WoodModel.Burn.fyld` er nyt 17. felt ("halv"/"fuld" eller tom). Gamle
  poster med 16 felter læses stadig, blot uden mærke. `buildBurn` sætter
  feltet med `TimerStore.woodFillNear(context, start)`.
- `braende;traen;fyld=` og `braende;laert;…;fyld=` skriver nu `burn.fyld`.
- `WoodModel.fillFactor(fyld)`: "halv" giver 0,56, alle andre og tom 1,0.
  Faktoren er målt på 2 halve (431, 491; median 461) mod 4 fulde (754, 782,
  853, 906; median 818): 461 / 818 = 0,563. Konstanten står ét sted
  (`HALV_FAKTOR`). Ret den, når der er mindst tre fyringer i hver klasse.
- `WoodFire.estimate` ganger `length` med faktoren, før `total` og loftet
  regnes. `braende;bud` har fået `;fyld=` og `;faktor=`. Båndet (`low`/`high`)
  ganges med samme faktor, så det passer til det skalerede tal.
- `braende;traen` har fået `;opstart=` (middel afvigelse fra en ret linje i de
  første 60 minutter efter optændingen) og `;sving=` (p75 af 60-minutters
  bølger). De måles kun; tallet røres ikke. Sammen med `fald1t` skal de vise,
  om kurven selv kan skelne halv fra fuld, så knapperne kan fjernes senere.
- Målt på de 6 mærkede fyringer (loggens git-historik): starttemp, stigning,
  top, tid til 70 °C og sving overlapper helt mellem halv og fuld. Loggens rå
  kurve er 1 °C, og appens 0,1 °C-prøver i opstartsvinduet blev ikke gemt.
  Derfor er der ingen automatisk fyld-aflæsning i 6.14; knapperne bliver, til
  loggen viser både dækning (10/10) og et signal, der skiller.
- Rører ikke pillefyr, anker, klamp, hale-loft, vejr eller upload.
- Ikke set i drift endnu.

## 6.13 (bygget 17/12)

**Tallet må kun falde i samme fyring.** Thomas: «Tallet må kun falde! Alt
andet er urealistisk. Jeg har jo ikke puttet mere brænde i midt i en fyring.»
16/12 hævede `braende;slip` det viste tal tre gange (381 → 501 → 621 → 660),
efter at hale-loftet havde halveret det til 382 kl. 17.57. 17/12 svingede
`total` 881 → 923 → 886 med vejret, og det viste tal stod stille et minut,
hver gang længden steg.

- Slippet fra 5.54/5.78/5.82 er fjernet. Klampen tillader ikke, at det viste
  tal stiger i samme fyring; når det rå tal er højere, fortsætter tallet ned
  med ét minut pr. forløbne minut: `shown = min(rå, sidste viste − hele
  minutter siden sidst)`. Så fryser tallet ikke i timer (5.78), og
  klokkeslættet følger tallet.
- `wood_min_at` opdateres nu kun, når `wood_min_burn` eller `wood_min_value`
  ændrer sig, så «hele minutter siden» er tiden siden sidste skift — ikke
  siden sidste tjek. `hold` kræver også `wood_min_at > 0`, så en gammel gemt
  værdi uden tid ikke kan klemme tallet.
- En ny fyring (nyt anker, som ikke er en fortsættelse efter et kort dyk)
  rydder `wood_min_*` og får et friskt tal. Før kunne en kort fyring og en
  ny optænding inden for en time arve det gamle tal (fx 10 min), og uden
  slip ville det låse på 1 min.
- `braende;tal;fra=;onsket=;til=;inde=` har nu `onsket` = det rå tal før
  klampen og `til` = det viste, så en undertrykt stigning kan læses
  (fx `fra=381;onsket=758;til=380`).
- Undtaget som før (5.33): en påfyldning må løfte tallet, og en ny
  fyring/nyt anker giver et nyt tal. Rører ikke ankerreglen, læring, hale-loft,
  vejr, `braende;bud`, temperaturlog eller upload.
- `wood_slip_burn`/`wood_slip_since` og `woodSlip*` er fjernet.
  `tools/sim/visning.py` kræver nu nul stigninger.
- Konsekvens: et midlertidigt hale-loft (16/12 kl. 17.57: 764 → 382) kan
  ikke rettes op igen. Tallet fortsætter fra 382 og kan nå «1 min», før
  fyringen slutter (16/12 ca. 3½ time før). Hale-loftet er urørt; det kræver
  en egen måling at ændre.
- Ikke set i drift endnu.

## 6.12 (bygget 17/12)

**Temperaturnøglen bliver på fyringen hele fyringen.** 16/12 gav samme
fyring to bekræftede automatiske «over 60»-logs: kl. 15:32:49
`id=temperatur-60-fyr1797430954` og kl. 18:23:01
`id=temperatur-60-dag2026-12-16`. Kl. 00:00 kom loggen `fd3eb4b`, samme tid
som dagsnøglen skiftede til 17/12; dens sendelinje står i næste log. Reglen
fra 5.58 skulle give én log pr.
fyring, men `LogReminder.tempKey()` brugte kun fyrnøglen, mens fyringen var
under tre timer gammel (`updated - burn <= 3 timer`). Kl. 18:22:58 var
fyringen lige over tre timer, så nøglen blev dagsnøglen for 16/12, og
spærren på en time var udløbet. Ved midnat skiftede dagsnøglen igen.

- `tempKey()` bruger nu `fyr<start>`, så længe estimatet er en levende fyring
  (`ok=true` og `burn_start > 0`), uden tidsgrænse. Dagsnøglen bruges kun,
  når der ikke er en levende fyring.
- Rører ikke estimat, anker, klamp, slip eller logformatet for målingerne.
- Ikke set i drift endnu: næste lange fyring skal vise én «over 60»-log med
  `id=temperatur-60-fyr<start>`, også efter 3 timer og efter midnat.

## 6.11 (bygget 16/12)

**Vejr-korrektionen bliver staaende, men vejret er nu middel over fyringen.**
16/12 viste maalingen mod de 25 laerte fyringer, at fyringens vejr blev
gemt som vejret i det sekund, fyringen blev laert - altsaa naar den var
slut - selv om `WoodModel` beskriver det som et middel over hele fyringen.
Det gjorde vejr-korrektionen skaev, og 16/12 skubbede den p75 fra 857 til
1564 minutter, saa 1050-loftet kappede den. Rettelsen bevarer varmetabs-
formlen og retter baade maalingen og den maalte konstant:

- `WoodFire.sample` gemmer hvert nyt DMI-svar i `wood_weather_hist` (48 t,
  hoejst hvert halve time, hoejst 2 t gammelt pr. svar). `Weather.mean`
  regner middel-vejr over fyringen fra start til slut. Daekker svarene under
  halvdelen af fyringen, bruges vejret ved slutningen som foer.
- `buildBurn` gemmer midlet i `Burn.outdoor/wind`. `braende;traen` faar
  `;vejr=middel|nu;vejr_n=<antal>`, saa det kan ses, hvilke fyringer der har
  middel-vejr. Gamle fyringer beholder det vejr, de blev laert med.
- `WoodModel.VEJR_REF` (foer `VEJR_INDE`) er maalt paa ny mod de 25 maalte
  fyringer: **60 C i stedet for 16 C**. Formlen er den samme:
  `faktor = (VEJR_REF - foelt_fra) / (VEJR_REF - foelt_nu)`, saa koldere
  vejr eller mere vind forkorter fyringen. I rullende proeve med middel-vejr
  (12 fyringer) gav 16 C 152 min i middel (21,4 %), mens 60 C giver 130 min
  (18,5 %) og 0 af 12 rammer loftet; raa p75 giver 136 min. Fra 30 til 80 C
  ligger fejlen mellem 130 og 131 min. 16/12 med ude 9,6 og vind 6,9 giver
  raa p75 857 min og middel-vejr 946 min uden loft.
- Proeven er maalt med vejr-serien fra loggens git-historik; for de 5 nyeste
  fyringer er den gemte `braende;traen` brugt som kontrol. De 20 aeldste
  fyringers gemte vejr er slutvejret, og vejr-serien har huller, saa tallene
  er et grundlag, ikke en facitliste.
- Roerer ikke pillefyr, anker, log-upload, paamindelsesfilen eller 1050-loftet.

## 6.10 (bygget 15/12)

**Længere timeout og fuld fejllogning for påmindelsesfilen.** 15/12 timede
hentningen af `logs/paamindelse.json` (raw.githubusercontent.com) ud to gange,
kl. 12:09:59 og 20:15:49, begge præcis 5 s efter et vellykket StokerCloud-tjek.
Fejlen var `SocketTimeoutException: timeout` — det ligner en læse-timeout:
forbindelsen kom op, men der kom intet svar inden for 5 s. Næste tjek kl.
12:10:55 og 20:16:45 gik normalt.

- `LogReminder.fetch` bruger nu 7 s til at forbinde og 10 s til svar, som
  StokerCloud og DMI, i stedet for 5 + 5.
- Hver fejl skrives som `paamindelse;fejl=…`, og et andet HTTP-svar end 200
  skrives som `paamindelse;http=<kode>`. Før blev fejlen skjult i seks timer
  (`ERROR_EVERY`), så to linjer i døgnet var et minimum og ikke et mål for,
  hvor tit det skete. Spærren gælder nu kun `app;sendt;nej;fejl=`.
- Gentagelserne er uændrede: næste tjek (1 min under en fyring, ellers 5 min)
  prøver igen. Næste alarm sættes før påmindelsesfilen hentes, så en timeout
  forsinker ikke målingen.
- Rører hverken fyrlogik, anker, estimat, ur eller logformatet for målingerne.

## 6.09 (bygget 15/12)

**Loggen må nu være 2 MB, før den skæres.** 15/12 ramte uploaden loftet på
900 kB (`log;beskaaret=ja;udeladt=14;grund=900kB`): et døgn med en fyring på
14 timer giver ca. 1070 `baggrund`-linjer (511 kB) og 45 `wood_weather`-linjer
(151 kB), og de 14 ældste linjer blev skåret væk.

- `GitHubLog.MAX_BYTES` er 2000 * 1024 i stedet for 900 * 1024.
  `log;beskaaret` skriver `grund=2000kB`, hvis loftet alligevel nås.
- GitHub tager imod filen som base64 i JSON op til 100 MB gennem API'et.
  Over 1 MB viser GitHubs API ikke indholdet i JSON-svaret, men raw-linket
  og `git show` virker, og `existingSha` læser stadig `sha`.
- Telefonens to logfiler er uændrede (1 MB hver, se `Diag`). Tilsammen ca.
  2 MB, så et døgn som 15/12 (0,9 MB målt) er dækket med god plads.
- Rører hverken fyrlogik, anker, estimat, ur eller logformatet.

## 6.08 (bygget 14/12)

**Kun to fyldknapper: Halv og Fyldt.** 6.06 havde fire — Lille, Halv,
Normal og Fuld — og de to yderste trin blev ikke brugt: den ene mærkede
fyring 14/12 (16.38.41) er `halv`, og alle `fyld=`-felter i loggen fra det
døgn er ellers tomme. Med to trin bliver valget hurtigere, og der kommer
flere mærkede fyringer at måle på.

- Knappen «Fyldt» skriver fortsat `fuld` i loggen, og «Halv» skriver
  `halv`. Det er de samme ord som i 6.06 og 6.07, så gamle og nye
  fyringer kan læses sammen.
- Et gammelt mærke (`lille`, `normal`) bliver stående i loggen og vises
  med sit eget ord; ingen knap lyser, og et nyt tryk retter det.
- Estimatet er uændret. Mærket tæller stadig ikke som en fyldning.
- 6.07s `start;version=` og `braende;naeste;min=1` blev set i drift
  18.27.26 den 14/12, midt i fyringen fra 16.38.

## 6.07 (bygget 14/12)

**Vejret står på hver minutlinje, og en lang indstilling bliver ikke længere
skjult.** 14/12 stod `wood_weather` skiftevis som `(ny)` og `(fjernet)` i
loggen, selv om vejret lå i appen hele tiden. Årsagen var `SettingsLog`:

- En værdi over 120 tegn blev udeladt af øjebliksbilledet. Vejrsvaret er kort
  uden DMI's timeprognose og flere hundrede tegn med den, så nøglen skiftede
  mellem at være med og ikke at være med — og blev skrevet som `(fjernet)`,
  som betyder «slettet».
- `wood_weather` skrives nu i sin fulde længde, uanset de 120 tegn. Andre for
  lange værdier skrives som `(for lang;N tegn)`, så `(fjernet)` igen betyder,
  at indstillingen faktisk er slettet.
- Minutlinjen i loggen (`baggrund;…`) har fået vejret med: `ude=`, `vind=`,
  `station=`, `vejr=<minutter siden hentet>` og `prog=<timer i prognosen>`.
  Vejret hentes fortsat højst hvert halve time; det er det samme svar, der
  skrives ved hvert tjek. Mangler vejret, står der `vejr=-`.
- Så længe en fyring brænder, tjekkes der hvert minut (`WoodFire.reschedule`),
  ikke hvert 5. Prisen er op til 60 kald i timen til StokerCloud i stedet for
  12; den første og den sidste time blev allerede tjekket hvert minut.
- Estimatet er uændret. Retningen af de 120 tegn var kun et logspørgsmål.

## 6.06 (bygget 14/12)

**Fyldningen bliver mærket igen — men den rører ikke tallet.** 14/12 blev
fyret tændt med kammeret kun halvt fyldt, og buddet passede ikke på det.
Fyldningen er netop den information, appen mangler for at kunne sige noget
om korte og mellemlange fyringer, men den findes ikke i historikken: alle 23
fyringer har tomt `fyld=`. Derfor er knapperne tilbage — uden at de tæller
noget og uden at de ændrer estimatet.

- Status-kortet har fire knapper — Lille, Halv, Normal, Fuld — der mærker
  den fyring, der brænder. Mærket gemmes pr. fyringens start (samme
  `wood_fill` som 5.13) og vises efter en genindlæsning.
- Et tryk mere på samme knap inden to minutter fjerner mærket, så et forkert
  tryk kan fortrydes. En anden knap inden for to minutter retter mærket.
- Mærket skrives som `braende;fyldning=<mærke>;burn_start=;kl=;levende=` og
  står på fyringen i `braende;traen;fyld=` og `braende;laert;…;fyld=`.
- Det tælles **ikke** som en fyldning: `wood_fills_year` og de automatiske
  tællere er urørte, så «Brændeforbrug» ikke bliver dobbelt.
- Estimatet er uændret. En skalering efter fyldning kan først måles, når der
  ligger fyringer med både mærke og længde; indtil da er tallet som i 6.05.
- 5.83 fjernede knapperne. De kommer tilbage her, fordi reglen siger, at de
  skal blive, til loggen viser, at en fyring aldrig står uden mærke. Det gør
  den ikke endnu.

## 6.05 (bygget 14/12)

**Nedtællingen lyver ikke længere i det sidste kvarter.** Fyringen 13/12 kl.
20.39 blev sluppet 14/12 kl. 09.44 efter 786 min. Historikken sagde 840, saa
kl. 08.39 stod der 115 min tilbage mod 65 rigtige. Værre: kl. 09.33 stod der
32 min, mens kedlen gik under 60 °C allerede kl. 09.35 — og fra 09.35 til 09.44
stod tallet stille paa 32, selv om temperaturen var under grænsen. Tre
rettelser i `WoodFire`:

- `endGameCap`s faste buffer paa 15 min foelger nu afstanden: 15 min ved 12 K,
  1 min under 2 K (`pad = min(15, max(1, margin * 1.5 - 2))`). Kl. 09.33 gav
  den gamle buffer 20 min; den nye giver 5.
- Halvdelsreglen fra 5.80 gælder kun over 3 K fra grænsen. Under 3 K bruges
  hale som den er, dog aldrig under 10 min. Kl. 09.33: 32 → 10 min (rigtigt:
  11 min). Reglen fra 5.80 blev indfoert ved 7 K, hvor der stadig var tid til
  et sving; det er der ikke ved 0,5 K.
- Staar temperaturen under grænsen i fem minutter, sættes tallet til 1. Ankeret
  slippes fortsat foerst efter ti minutter, saa et dyk ikke stopper uret; et
  enkelt punkt paa 60 (13/12 kl. 10.52) rører ikke tallet.
- Uændret: toppe, læring, anker og historikkens længde — kun de sidste 12 K.
- Maalt med `tmp-prove/tal-fejl.py` paa alle 15 kurver (fejl paa det VISTE
  tal, 2.388 tjek): middelfejl 114 → 113, median 79 → 60, p90 235 → 235,
  andel over 240 min 7 % → 7 %. Det er ikke et bedre bud; det er et aerligt
  tal i det sidste kvarter.

## 6.04 (bygget 14/12)

Tre ting: pillefejlen er rettet, loglinjen er gjort rigelig, og kurvens egne tal
staar nu paa samme linje som fyringen.

- **Pillefejlen (fundet 14/12).** Naar en fyring blev maalt igen, blev den gamle
  post slettet, FOER pille-tjekket. Saa den nye maaling ud som en pillefyring,
  forsvandt hele fyringen — baade den gamle og den nye. Tjekket staar nu foer
  sletningen i `WoodFire.learnHistory`. Fejlen blev ikke set i loggen, men koden
  kaldte `WoodModel.remove` foer `if (burn.peak < threshold + 8)`.
- **Rigelig logning.** `braende;traen` bærer nu ogsaa `maal=` (antal maalinger),
  `afst=` (typisk afstand i sekunder), `sd=` (spredning paa kurven), `middel=`,
  `overmaal=`, `overmin=` (tid over toem-graensen), `taender=` og `toppe=` (hele
  top-serien). Saa kan et nyt spoergsmaal proeves paa loggen uden en ny version.
- `braende;toppe` har faaet `antal=` (antal toppe), `temp=` og `margin=`, saa det
  kan ses, hvor kurven stod, da linjen blev skrevet. `WoodModel.tops` giver nu
  ogsaa antallet som 6. felt.
- Loggen bliver stoerre. Det er med vilje: bedre end at mangle et felt senere.
- Tallet er uroert: replayen giver stadig 115 min, p90 235, 9 % over 240.

## 6.03 (bygget 14/12)

**Fyringen gemmer nu sine toppe.** Toppene blev kun skrevet i loggen, og loggen
er 24 timer. Uden dem på fyringen kan en regel ikke prøves på de fyringer, appen
allerede har lært — kun på det, der står i loggen lige nu.

- `WoodModel.Burn.toppe` er det 16. felt i fyringsformatet: `minut:værdi` adskilt
  af `|`, de sidste tyve toppe. Gamle fyringer med 15 felter læses stadig; deres
  felt er tomt.
- `WoodModel.peakSeries` og `WoodModel.tops` deler samme algoritme (`peaks`), så
  det, der gemmes, og det, der logges, er målt ens: 2-minutters udjævning,
  tom-grænse og vindue efter målingernes afstand.
- `ModelTest` prøver det nye felt: en post med 16 felter, en gammel post uden
  feltet, og en kurve med to tydelige toppe.
- En post fylder nu ca. 300-400 tegn, så 200 fyringer er ca. 60-80 kB
  indstillinger. Det er målt, ikke gættet.
- De 22 fyringer, der ligger nu, er skrevet med 15 felter og har tomt felt. De
  får først toppe, når de bliver målt igen — altså virker læring af toppe kun på
  fyringer lært efter 6.03.
- Toppe på en fyring, der blev lært fra grafen, er målt på 5-minuttersdata;
  de levende fyringer er målt hvert minut. Feltet blander de to kvaliteter.
- Tallet er urørt: replayen giver stadig 115 min, p90 235, 9 % over 240.

## 6.02 (bygget 14/12)

6.0 (`versionCode` 241) og 6.01 (242) blev bygget og pushet, men er afløst af
6.02 (243), som retter loglinjen efter en gennemgang af hele AGENTS.md. Nummeret var først sat
til 5.100 og rettet til 6.0, fordi reglen siger, at der kun er to cifre efter
punktum; linjerne fra 5.99, 5.100 og 6.0 i loggen står uændret.

**Toppene måles nu — tallet røres ikke.** Brugeren spurgte, om det ikke er toppene
og ikke dyk, der skal læses på, fordi toppene bliver mindre henimod tom. Det er
rigtigt, og det løser et målt problem: blæseren i brændefyret tænder og slukker
for at holde temperaturen, og den flytter dykket men ikke toppen. Målt på de 15
rigtige fyringer (`tmp-prove/toppe.py`): toppene falder 8,8 K fra den højeste til
den sidste, midt i fyringen står de stille (−0,10 K/time), og de sidste tre timer
falder de −1,32 K/time.

Prøvet i replayen med leave-one-out på de 2.626 tjekpunkter
(`tmp-prove/toppe-prov.py` og `tmp-prove/toppe-grid.py`), med appens tal som
sammenligning (115 min, p90 235, 9 % over 240). Toppene måles mod den højeste
top **indtil nu** — ikke hele fyringens top, for den kan appen ikke kende:

| Regel | Middelfejl | p90 | Over 240 | Slår til på |
|---|---|---|---|---|
| Toppe 3 K under den højeste | 138 | 215 | 6 % | 15 af 15 |
| Toppe 4 K under den højeste | 148 | 238 | 8 % | 15 af 15 |
| Toppe 6 K under den højeste | 132 | 251 | 13 % | 13 af 15 |
| Toppe 8 K under, efter 300 min | 122 | 235 | 10 % | 9 af 15 |
| Fald mere end 1 K/time | 162 | 324 | 27 % | 15 af 15 |

**Ingen toppe-regel slår appens 115 min.** En tidligere måling gav 91 min for
4 K-reglen, men den brugte hele fyringens højeste top — altså et kig frem i
tiden, som appen ikke kan. Det tal gælder ikke. Derfor skrives målingen nu i
loggen som
`braende;toppe;hoej=;sidste=;fald=;hoejmin=;sidstmin=;inde=;fra=`
(`WoodModel.tops`, `TimerStore.woodTopText` og `woodTopBurn`), og `rest` er
uændret. 6.04 tilfoejede `antal=`, `temp=` og `margin=`.

- Linjen skrives, når faldet ændrer sig med 1 K — i begge retninger, fordi
  `sidste` er den nyeste top og blæseren løfter og sænker den.
- Kan der ikke findes en top endnu, skrives `braende;toppe;nej;grund=` én gang
  pr. fyring — med `under_graense`, `for_faa_maalinger` eller `ingen_top`.
  Ellers kunne «ingen linje» bagefter betyde både «ingen top» og «aldrig målt».
- Et fald på nul skrives ikke; det siger intet.
- Felterne heder `hoej` og `hoejmin`, ikke `top`: `top=` betyder allerede
  fyringens toptemperatur i `braende;traen`.
- `tops` læser en udjævning på 2 minutter — den samme som målingen. Både 5 og
  30 minutters udjævning fladede toppene ud: fyr12 gav 8,5 og 5,3 K i stedet
  for de 17,7 K, der er målt på kurven.
- Vinduet følger målingernes afstand: mindst ±5 minutter, men 2,5 gange
  medianen af de sidste ti mellemrum, så telefonen i lommen (et punkt hvert
  femte minut) også finder toppe, uden at en enkelt pause flytter vinduet.
- En top skal ligge over tom-grænsen, som i `tmp-prove/toppe.py`.
- Det giver 12-13 linjer pr. fyring (målt på fyr05 og fyr12 i replayen).
  `wood_top_` er undtaget i `SettingsLog`, så hver linje ikke også bliver en
  indstilling. Der skrives ingen linje, når fyringen slutter — det er et åbent
  punkt.

## 5.98 (bygget 14/12)

**Kortet forklarer, hvorfor «Sidste 7 dage» kan falde.** Brugeren så 9 fyldninger
og dagen efter 7 og spurgte hvorfor, for tallet må da kun gå opad. De to andre
tal i kortet går kun op: «I dag» starter på 0 ved midnat, og årstallet tælles af
`countWoodFillAuto`, der afviser en fyring, der starter før den sidst talte.
«Sidste 7 dage» er derimod et rullende tal: ved midnat lægges dagens til, og den
ældste dag tages ud af vinduet. Brugeren valgte at beholde tallet og få det
skrevet: en fast linje under tallene i *Brændeforbrug* siger nu, at de syv dage
ruller, at «I dag» starter på 0, og at årstallene kun går opad. Ingen tal er
rettet.

## 5.97 (bygget 13/12)

**Tænderne og skævheden måles, men tallet røres ikke.** Seks agenter spillede de
15 rigtige fyringer igennem med appens egen kode, og hver fyring blev vurderet
af de 14 andre (leave-one-out, n=2626 tjekpunkter):

| Udgave | Middelfejl | p90 | Over 240 |
|---|---|---|---|
| 5.95/5.96 som bygget | 126 min | 271 | 11 % |
| Uden tænder-loft | 115 min | 235 | 9 % |
| Tænder kun under 400 min tilbage | 120 min | 235 | 10 % |

Tænder-loftet slog til 87-90 min inde med over 700 min tilbage og halverede
tallet (748 → 374). Det er den samme fejl som 5.80 og 5.90: appen dømmer for
tidligt. Derfor skrives `braende;tand;forslag=` nu uden at ændre `rest`, og
`braende;skaevhed;fejl=;forslag=` uden at ændre `length`.

Fund fra de øvrige agenter, som ikke er rettet endnu:

- Loftet på 16 hak binder på alle 15 fyringer, så «første række af tre dybere
  tænder» ikke er fyringens første. Hæves, når forslaget skal prøves.
- `measuredCap` er sikkert: én fejlmålt lang fyring hæver det ikke (p95).
- 1 minut holder kun, når appen er åben (1,2 punkt/min). I lommen: 0,32 punkt
  og huller op til 5 min. Grafen løfter et lukket døgn til 1,00 og fjerner
  hullerne. Tændernes dybde har 0,66 K fejl ved 2 min og 1,09 K ved 5 min, så
  de bør læres af grafens 1-minutsdata.
- `tools/sim/resultater.md` er forældet siden 5.73 (8 kurver, kolonne «Dæmpet»).

## 5.96 (bygget 13/12)

**Et punkt i minuttet, og tal, der retter sig selv.** Brugeren spurgte, om appen
ikke skulle måle hvert minut for at få nok at lære af, og om den ikke selv
skulle rette sine parametre, når noget ikke passer.

- `Samples.add` gemte kun et punkt, når der var gået 120 sekunder. Appen
  tjekker hvert 25. sekund, men historikken fik derfor kun ét punkt hver anden
  til fjerde minut — og tænderne forsvandt, før modellen så dem. Grænsen er nu
  50 sekunder.
- Loftet over en fyring er ikke længere kun regnestykket fra 5.76:
  `WoodModel.measuredCap` giver p95 af de målte fyringer, og loftet er det
  største af de to. Bliver en fyring længere end loftet, følger det med op.
- `WoodModel.bias` giver medianen af (målt − budt) over de sidste tyve fyringer.
  Er den over 15 % af længden, rettes grundtallet med halvdelen, højst til
  1,8 × p75. Kun bud, appen selv viste, tæller: `predicted` gemmes kun, når der
  var et bud ved optændingen. `shownBud` kan ikke bruges — det gemmes ikke med
  fyringen og er altid falsk efter en genindlæsning.
- Én linje pr. fyring: `braende;skaevhed;fejl=;fra=;til=;n=`.
- Simmen er uændret: 129 min, p90 216, 10 % over 240 (n=1237). Den kan ikke
  vise skævheden, fordi dens fyringer ikke har et gemt bud; tallene er derfor
  prøvet i `ModelTest` (seks tilfælde, alle OK).

## 5.95 (bygget 13/12)

**Appen lærer af kurvens tænder.** Brugeren tegnede tre cirkler på grafen:
start, midte og slut, og spurgte «kan du se mønstret?». Kurven er ikke flad;
den hakker op og ned, fordi huset tapper varme. Så længe der er brænde nok,
kommer den op igen. Til sidst bliver hakkerne dybere og dybere.

- Først blev det målt forkert: med 15 minutters udjævning og 40 minutters
  afstand mellem toppe blev der kun 2-4 toppe pr. fyring. Uden udjævning og
  med ±5 minutters vindue er der **median 10** tænder (5-19) i loggen — og
  loggen har kun ét punkt hver anden til fjerde minut, så telefonen ser
  fire gange flere.
- Et enkelt hak kan ikke skelne start fra slut: hakket i den blå cirkel og
  hakket i den røde er lige dybe (ca. 52 °C). Kun rækken af hak kan.
- `WoodModel.teeth` gemmer de sidste 16 hak pr. fyring som `minut:dybde` i
  fyringens 15. felt. `WoodModel.deepening` finder den første række af tre
  tænder, der hver er mindst 1 K dybere end den forrige. `WoodModel.learnedEnd`
  slår mønstret op i alle tidligere fyringer og svarer med medianen af,
  hvor længe de brændte videre fra samme sted. **Hver ny fyring giver et nyt
  svar** — modellen er ikke fittet én gang.
- Hak under tom-grænsen tælles ikke: der brænder ikke længere. Uden det kom
  svaret på 0 min, fordi de dybeste hak ligger efter slukning.
- Loftet må højst tage halvdelen af tiden (som 5.80) og kun én gang pr.
  fyring (`TimerStore.woodTandBurn`). Ellers halverede hvert tjek tallet.
- Målt med samme algoritme i Python på de 15 fyringer: 11 af 15 har mønstret.
  Medianen af det første dyb er 114 min tilbage, men spredningen er 0-314,
  så det bruges kun som loft, aldrig som tallet selv.
- Simmen er uændret: 129 min, p90 216, 10 % over 240 (n=1237).

## 5.94 (bygget 13/12)

**Estimatet skal følge sine data, ikke en politik.** Brugeren spurgte, hvorfor
der overhovedet er grænser. Der er tre slags, og kun to har en grund:

1. **Fysisk:** kammeret kan ikke brænde i mere end `MAKS_MINUTTER = 1050`
   minutter. Den bliver stående.
2. **Matematisk:** nævneren i varmetabet må ikke gå mod nul. Under 4 K
   forskel til husets temperatur standses regnestykket. Den bliver stående.
3. **Politik:** vejrfaktorens grænser. 5.92 klippede ved 50 %, 5.93 ved 25 %.
   Begge steder stod tallet stille, når frosten blev hårdere. **De er fjernet.**

Vejrfaktoren er nu ren varmetab. Den kan gå mod 0 i streng frost og op til ca.
11,5 i mildt vejr, fordi de følte temperaturer klippes ved 12 °C og nævneren
er mindst 4 K. Den bliver aldrig 0, negativ eller uendelig. Målt på de 15
fyringer giver det 104 min — samme som med grænserne, fordi ingen af dem blev
ramt i de data.

I mildt vejr klippes de følte temperaturer stadig ved 12 °C, så tælleren ikke
bliver negativ, og kammerets 1050 minutter kapper resten.

Tilbage er de regler, der skal hindre spring i tallet midt i en fyring, og de
fysiske værn:

- `DIP_MINUTES` (5.85): et dyk skal vare 10 minutter. Anti-støj.
- `RISE_LIMIT` og ankerets aldersgrænse: fysiske krav til et anker.
- `hold`/`slip`: 30 minutters ventetid, højst +120 min ad gangen. Smoothing.
- Halvdels-reglen i `endGameCap`, gulv 10 min. Smoothing, målt.
- 5.87's 30 minutter og 5 K for en fortsættelse. Politik, målt.

Ingen af dem er ændret her.

## 5.93 (bygget 13/12)

**Loftet standsede frosten.** 5.92 klippede vejrfaktoren ved 50 %, så kortet
stod stille på 434 minutter under -15 °C — også ved -25 °C. Et bud, der ikke
falder i streng frost, er ikke realistisk.

Grænserne er nu 0,25 og 1,5 i stedet for 0,5 og 1,5. Varmetabet må altså gøre
buddet fire gange kortere, før det stopper.

| Ude (vind 2 m/s) | 5.92 | 5.93 |
|---|---|---|
| -15 °C | 434 | 434 |
| -20 °C | 434 | 375 |
| -25 °C | 434 | 331 |
| -30 °C | 434 | 295 |

Målt på de 15 fyringer: middel 104 min mod 101 ved loft 50 % og 106 for den
rette linje. Forskellen er lille, fordi ingen af de målte fyringer ligger i
frost — men det er netop frost, reglen skal ramme.

Ved mildt vejr rammer 1,5 loftet, og kammerets 1050 minutter kapper tallet.

## 5.92 (bygget 13/12)

**Loftet og hældningen var for små.** 5.91 kunne højst gøre buddet 15 %
kortere, så et fyr i streng frost kun blev 130 minutter kortere end et fyr i
plusgrader. En simulering på DMI's koldeste måned for station 06065 (januar
1982, -25,0 °C) viste, at loftet ramte i 6 af 139 timer, og at kortet stadig
ville vise 12 timer 18 minutter (738 min) i den kulde.

Reglen er nu husets varmetab i stedet for en ret linje: den samme mængde
brænde varer omvendt så længe som forskellen mellem inde og ude.

    følt = ude - 0,5 * vind
    faktor = (16 - følt_fra) / (16 - følt_nu)

De 16 °C er ikke stuen — der er ingen rumføler — men den værdi der passer
bedst med de målte fyringer.

Målt på de samme 15 fyringer og samme rullende prøve som før:

| Regel | Middel | Median | Skævhed |
|---|---|---|---|
| Linje, loft 15 % (5.91) | 106 | 130 | +99 |
| Varmetab, loft 25 % | 90 | 118 | +16 |
| **Varmetab, loft 50 % (valgt)** | **101** | **119** | **+27** |

25 % måler bedst, men den stopper allerede ved -3,7 °C, så streng frost giver
intet ekstra. 50 % måler næsten lige så godt og følger brugerens mønster: tre
fyringer i døgnet ved streng frost.

Med 868 min som grundtal: +6 °C 1263 (kappes af kammerets 1050), +1 °C 868,
-3,7 °C 671, -8 °C 556, -15 °C 434.

**Varmt vejr:** bliver den følte temperatur højere end de 16 °C, ville
formlen give en negativ tæller. Begge temperaturer klippes derfor ved 12 °C,
hvor faktoren er 1,0, så et mildt forår ikke halverer buddet.

**Ikke målt:** ingen fyring har kørt med reglen endnu. Simmen er uændret
(129 min), fordi den ikke har vejr.

## 5.91 (bygget 13/12)

**5.90 var en fejl og er rullet tilbage.** Den fjernede pillefyrets stop fra
brændefyr-estimatet. Det skal ikke fjernes: kører pillefyret, er det ikke
brændet, der varmer, og så siger temperaturen intet om brændefyret. Estimatet
skal stoppe med `reason=pellet`, og ankeret skal ikke ligge inde i en
pillefyring (5.84). Begge er tilbage via `git revert` af 5.90.

Det, der stadig gælder: pillefyrets tal må ikke indgå i **selve regnestykket**
for længden. Setpunktet på 50 °C, magasinet og effekten bruges ikke til at
regne et bud — de bruges kun til at afgøre, om pillefyret kører, og det er en
anden sag. Flad-stund-reglen fra 5.90 er væk igen; den flyttede ankeret på
almindelige kurver (simmen gik fra 129 til 141 minutter).

## 5.89 (bygget 13/12)

**Estimatet tager nu højde for vejret: udetemperatur og vind.** Kortet viste samme bud
under frost som i plusgrader, fordi længden var p75 af de 8 nyeste fyringer
og intet andet. Vejret blev hentet og gemt sammen med hver fyring, men det
blev ikke brugt.

Målt først (`tools/sim/vejr.py`, 15 fyringer 1.-13. dec, ude -3,7 til
+6,5 °C, vind fra DMI): udetemperatur r = -0,11, vind r = -0,30. Ingen
brugbar sammenhæng — og den målte temperaturlinje havde endda omvendt
fortegn: koldere gav længere fyr. Prøvet på de 7 fyringer, hvor de 8 forrige
er kendt (middelfejl i minutter, median, skævhed):

| regel | middel | median | skævhed |
|---|---|---|---|
| uden vejr | 122 | 156 | +116 |
| ude som målt | 140 | 183 | +131 |
| vind som målt | 145 | 172 | +113 |
| **ude, fysisk fortegn** | 108 | 128 | +97 |
| vind + ude | 123 | 158 | +96 |
| **vindchill 1 m/s = 0,5 K** | **106** | 130 | +99 |
| vindchill 1 m/s = 1,0 K | 108 | 135 | +101 |

Fire agenter målte derefter på samme data med hver sin vinkel (dagsniveau,
flerfaktor-fit, opdeling i læs, og om der findes mere historik). Resultatet:

- 13 døgn har 1-2 fyringer i døgnet — aldrig 3. Mønstret «1 mod 3 gange i
døgnet» findes ikke i en periode med ude fra -3,7 til +7,2 °C.
- Minutter over 60 °C pr. døgn følger kulden med r = -0,40. Retningen er
rigtig, styrken er svag.
- Vind og kulde kan ikke skilles i disse døgn (r = 0,61): de blæsende dage var
de milde. Et frit vindled vendte temperaturens fortegn, når det blev fittet på
de 8 første fyringer, så koefficienterne er fastlåst, ikke fittede.
- Kulden mangler helt: **nul fyringer under -5 °C**, én under -4 °C.

Valgt: udetemperaturen med fysisk fortegn plus vinden som vindchill — 1 m/s
tæller som en halv grad koldere. Det er den bedst målte regel (106 mod 108
min) og det eneste vindled, der ikke overtilpasser.

Reglen flytter hver af de 8 nyeste fyringer fra sit eget vejr til det, der
gælder nu:

    foelt = ude - 0,5 * vind
    faktor = (737 + 5,8 * foelt_nu) / (737 + 5,8 * foelt_fyring)

Faktoren klippes til 0,85-1,15, så en fejl i DMI ikke kan vælte tallet. Er
udetemperaturen ukendt, er tallet præcis som før. `braende;bud` har fået
`;raa=` (grundtal uden vejr), `;ude=` og `;vind=`, og båndet (p25-p75) klemmer nu om
det viste tal, fordi båndet ikke bliver flyttet med vejret.

**Grænse:** nul fyringer er målt under -5 °C. Effekten skal måles igen, når
der er fyringer i streng frost — og gerne både stille og blæsende frost, ellers
kan vindleddet ikke tjekkes. Den ældre log (`fyrtimer-log.1.txt`) bliver
liggende på telefonen og uploades ikke; den rummer de døgn, der ligger før den
nuværende log. `maal.py` og `mine.py` er uændrede, fordi
simmen ikke har vejr (`Sim.java` sender ingen udetemperatur): 129 og 134 min
 er tal uden vejr.

## 5.87 (bygget 13/12)

**En ny fyring skal altid kunne ses.** 5.77 indførte en regel om at fortsætte
den gamle fyring, når temperaturen kom op igen inden for **to timer** efter
slutningen. Reglen løste et rigtigt problem (et dyk på atten minutter gav
18 → 978 min), men den gjorde også en ægte ny fyring usynlig: 13. dec sluttede
fyringen 19.15, og et nyt fyr før 21.15 ville blive talt videre på det gamle ur
— timevis for lavt, og den nye fyring ville aldrig blive målt.

Et dyk, der må give en fortsættelse, er både **kort** og **lavt**:

- slutningen er højst **30 minutter** gammel, og
- kedlen faldt højst **5 K** under grænsen efter slutningen.

Ellers starter en ny fyring med sit eget anker, og linjen
`braende;anker;nyt_fyr;slukket=;siden=;temp=` skrives.

**Prisen, med vilje:** et dyk, der varer over en halv time eller går mere end
5 K under grænsen, bliver nu en ny fyring og giver et spring i tallet. Det er
byttet: hellere et spring end at skjule en rigtig fyring. Dybden måles på den
udjævnede kurve, så et enkelt støjpunkt ikke tæller.

Proevet i simmen: `curves/prove_nyt_fyr_efter_slut.csv` (13. dec-fyringen,
igen tændt 79 min efter slutningen) giver `braende;anker;nyt_fyr;siden=79min`
og et nyt anker med `inde=1min`. `curves/prove_kort_dyk.csv` (17 minutter under
60 midt i en levende fyring) giver stadig `braende;anker;fortsaet`.
`maal.py` og `mine.py` er uændrede.

## 5.86 (bygget 13/12)

**Grundtallet var for hoejt, og nu er det maalt paa alle fyringer.** Indtil nu
blev reglen maalt paa 13 kurver, hvoraf kun een var en rigtig fyring. Loggen
vises kun 24 timer, saa der staar hoejst een maalbar fyring i den - men git
gemmer hver version af filen, og der har vaeret 158 af dem siden 2. dec.

- `tools/sim/mine.py` lægger alle versioner sammen, finder hver fyring (en
  krydsning op over 60 K og en varig slutning under den) og skriver dem som
  kurver til `tmp-prove/kurver/` - repoet bliver ikke rørt. Derefter køres de
  gennem appens egen kode og måles som før.
- `maal.py`s `facit()` tager nu det **første** punkt i det sidste lave stykke,
  og stykket skal vare ti minutter. Før tog den det sidste punkt: 12. dec-
  fyringen sluttede 02.30.53, men blev maalt til 08.38, hvor loggen stoppede.
- `recentQuantile(burns, 0.9)` er ændret til **0,75**. Maalt paa de 14 rigtige
  fyringer (2788 punkter):

| | p90 (5.85) | p75 (5.86) |
|---|---|---|
| middel absolut fejl | 168 min | **129 min** |
| p90 af fejlen | 281 min | **249 min** |
| punkter over 240 min | 34 % | **10 %** |
| skævhed (middel) | +137 min | **+83 min** |
| punkter der viser for meget | 89 % | 77 % |

p70 gav 118 min i middel, men en længere hale (p90 258 mod 249), saa p75 er det
bedste leje. p80 gav 142 min og p90 168.

Bemærk at de to tal ikke kan sammenlignes med før: facit flyttede sig ~20 min
paa de rigtige kurver og 55-70 min paa de konstruerede, fordi den gamle regel
tog det sidste punkt i stedet for det første. `maal.py` gik 136 -> 129 min, men
det er netto af to ændringer - en tidligere slutning trækker fejlen op, p75
trækker den ned. Sammenligningen p90 mod p75 ovenfor bruger den NYE facit i
begge rækker, saa den er ren.
- Den brugerrettede besked ved `over > 0` siger nu «over de 8 nyeste fyringer,
  appen har målt» i stedet for «over det længste, appen har set»: med p75 er
  grundtallet ikke længere den længste fyring.
- Hale-grænsen (12 K → 20 K) blev prøvet på de samme 14 fyringer og gav **nul**
  ændring (168 min begge veje), saa den er ikke rettet. Paa de konstruerede
  kurver giver den p90 218 → 156, men det er ikke set i en rigtig fyring.

Proev dette: `py -3 tools/sim/mine.py` (grav ud og maal, ca. et halvt minut)
eller `py -3 tools/sim/mine.py --maal` (maal de kurver, der ligger).
`tmp-prove/forsog.sh <navn> <fraktil> <hale-K>` prøver en variant af reglen i
simmen uden at røre app-koden.

Kurverne er ikke lagt i `tools/sim/curves/`, fordi `tmp-prove/` ikke er med i
repoet. Flyt dem derind, hvis de skal tælle med i `maal.py`.

## 5.85 (bygget 13/12)

**Et dyk paa faa minutter er ikke et tomt kammer.** 13. dec kl. 10.41 forsvandt
stroemmen til hele huset. Temperaturen faldt fra 75 grader kl. 10.42 til 59,7
kl. 10.52 og var 66 igen kl. 10.57. Appen skrev `braende;tilstand=below`, skjulte
uret og lod temperaturalarmen ringe kl. 10.54 - men braendet braendte hele tiden.

Retningen: temperaturen skal ligge under graensen i ti minutter, foer fyringen
regnes for slut. Det er samme vindue, som ankerlaasen bruger.

- `WoodFire`: `current <= threshold` giver kun `grund=below`, naar
  `belowWindow(historyTimes, historyValues, threshold, DIP_MINUTES)` er sand.
  Ellers regnes der videre paa den udjaevnede kurve, og den maalte temperatur
  staar stadig i `now`. Linjen `braende;dyk;temp=;kurve=;graense=` skrives
  hoejst hvert femte minut.
- `TempAlarm`: den foerste maaling under graensen gemmes i `temp_below_at`
  (ny i `TimerStore`). Alarmen venter `DWELL_MINUTES` (ti minutter) og ringer
  ellers som foer. `alarm;dyk;temp=;graense=;venter=10min` skrives ved dykket,
  og `alarm;dyk;slut` naar temperaturen er over graensen igen.

Proevet paa `tools/sim/curves/prove_stroem.csv` (13. dec kl. 07.57-14.00 trukket
ud af loggen med `tmp-prove/kurve_stroem.py`, 67 punkter). Minut 175 gav
`59,7  nej  below  -  978` foer og `59,7  ja  -  833` efter, altsaa et tal hele
dykket igennem. `maal.py`: 136 min i middel, p90 218, 9 % over 240, n=1238 mod
1221 foer - de 17 ekstra punkter er dyk, der nu beholder et tal i stedet for at
falde ud af maalingen.

## 5.84 (bygget 13/12)

**Ankeret maa ikke ligge under pilledrift.** 13. dec blev braendet taendt kl.
08.17, men appen satte optaendingen til kl. 07.25, saa uret viste 874 minutter i
stedet for cirka 926 - 52 minutter for meget hele fyringen igennem.

Aarsagen: `lowestBefore` tager det sidste punkt, der ligger inden for 1 K af
bunden i de 120 minutter foer krydsningen. Fra kl. 06.53 til kl. 08.28 holdt
pillefyret kedlen paa 48-50 grader, saa hele det flade stykke laa inden for 1 K
af bunden, og valget faldt paa dets sidste punkt. Det var pillerne, der
loeftede kurven - ikke braendet.

Retningen: naar `isPelletState(state)` eller `effectKw > EFFECT_LIMIT` giver
`grund=pellet`, gemmes tiden i `wood_pellet_at`. Ankeret flyttes derefter frem
til den tid, hvis den ligger nyere end det fundne anker. Linjen
`braende;anker;pille;fra=;til=` skrives, naar flytningen sker.

Proevet paa `tools/sim/curves/prove_pille_foran.csv` (piller 0-50 min, 14 kW,
braende taendt ved minut 50): ankeret flyttede fra minut 30 til minut 50, som
er det rigtige. Kurver, der starter med `prove_`, taeller ikke med i `maal.py`,
saa maalingen er uaendret: 135 min i middel, p90 218, 9 % over 240.

## 5.83 (bygget 13/12)

- Fyldknapperne («Fyldte du?» Lille/Normal/Fyldt) er fjernet fra Status, og
  forbruget viser ikke laengere «Fyldknapperne» eller «Automatisk (kurven)» - kun
  én taelling: I dag, Sidste 7 dage og aar. Koeen af tryk og koden bag dem er
  ogsaa fjernet. `setWoodFill` i Java ligger uroert til gamle installationer.
- En fyldning taeles nu kun, naar fyringen begyndte under graensen + 2 K. 11.
  dec blev et falsk spring midt i en varm fyring (kl. 23.06) laert som en ny
  fyring, saa tallet sagde to for én fyring. Taellerne bygges om én gang fra
  historikken (`fyld;ombygget;antal=`), saa den gamle fejl forsvinder.

## 5.82 (bygget 13/13)

**Magasinet ses der altid bort fra.** `hopper` staar paa -44/-49 kg, og «Forbrug
24 t» passer ikke. Det er ikke braendefyret, og det skal ikke naevnes som en fejl
eller rettes uden at spoerge.

- `braende;slip` tager nu hoejst 120 min op ad gangen. 12. dec sprang tallet
  170 -> 579 (409 min) paa et sekund, og kortet skiftede fra «2 t 50 min» til
  «9 t 40 min». Resten kommer efter 30 min mere, hvis den holder. Linjen skriver
  nu `fra=;til=;rest=;holdt=`.
- Stille-beskeden sendes ikke laengere ved hvert tjek. 13. dec gav det fire
  linjer i loggen paa to minutter. Den sendes, naar et nyt dyk begynder, naar
  temperaturen har flyttet sig 2 K, eller naar der er gaaet en time.

## 5.81 (bygget 12/12)

**Temperaturalarmen kan vaere lydloes med vibration.** Nyt valg i kortet
«Temperaturalarm», under «Slå alarmen til»: «Lyd og vibration» (som foer) eller
«Lydløs — kun vibration».

- `TimerStore.tempSound` / `setTempSound` gemmer valget (`temp_sound`), og det
  sendes til siden som `temp_sound`, saa kortet viser det rigtige.
- `AlarmSoundService.startSound` springer `AlarmTone.start` over, naar valget er
  «vibration»; telefonen vibrerer i stedet (moenster 800 ms vibration, 500 ms
  pause). Beskeden bliver liggende med Afvis og Snooze som foer, og
  `TempAlarm.silence` stopper vibrationen paa samme maade som lyden.
- Maatte servicen ikke starte, vibrerer `vibrateOnce` tre gange i stedet for at
  spille tonen.
- Loggen skriver valget: `alarm;ring;...;lyd=lyd` eller `;lyd=vibration`, og
  hændelsen «kun vibration».

Ikke proevet paa en telefon: baade lyd, vibration og den lydloese vej kraever et
rigtigt dyk under graensen.

## 5.80 (bygget 12/12)

**Slutningsloftet tog for meget.** Loggen fra 5.77/5.78 viser fyringen 12. dec
(taendt 14.39): kl. 17.45, 185 min inde, satte `braende;hale;loft=200` tallet fra
831 til 200 - 631 minutter vaek. Temperaturen laa paa 67 K og steg igen senere;
fyringen var ikke slut. Kl. 19.55 og 20.11 loftede det igen (199 og 170), og
det er praecis det tal, skaermbilledet kl. 20.31 viste.

Loftet maa nu hoejst tage halvdelen af den tid, der staar tilbage:
`rest = min(rest, max(max(10, rest * 0.5), hale))`.

**Maalt** paa de 12 kurver (1221 punkter), 5.80 mod 5.79:

| | 5.78/5.79 | 5.80 |
|---|---|---|
| middel absolut fejl | 143 min | 137 min |
| p90 af fejlen | 218 min | 218 min |
| punkter over 240 min fejl | 9 % | 9 % |
| vaerste fejl, 11. dec | 243 min | 191 min |
| vaerste fejl, tapning midt | 343 min | 158 min |

40 % af tiden gav 139 min, 60 % gav 138 min og p90 245. Halvdelen er bedst.
Fyringen 12. dec er IKKE en kurve endnu - den brandt stadig, da loggen blev
sendt (temp 68.7 kl. 21.15), saa dens rigtige slutning kendes ikke.

## 5.79 (bygget 12/12)

**Grundlaget for en laert model.** Appen gemte kun 40 fyringer, og de tal, en
model kan laere af (udetemperatur, vind, top, starttemperatur, stigning, fald,
aftapninger, fyld), stod spredt i flere loglinjer - udetemperatur og vind blev
slet ikke skrevet sammen med fyringen.

- `WoodModel.KEEP` er hævet fra 40 til 200. En fyring fylder ca. 120 tegn, saa
  200 er ca. 24 kB i indstillingerne.
- Hver fyring, der gemmes, skriver nu én linje: `braende;traen;at=..;min=..;`
  `top=..;ude=..;vind=..;starttemp=..;stigning=..;fald1t=..;aftap=..;`
  `fyldhast=..;fyld=..;ro=..;bud=..;flad=..`. Den skrives fra den kode, der
  ogsaa regner estimatet, saa tallene ikke er en efterregning.
- `tools/ml/traen.py` laeser linjen og proever en lille ridgeregression paa hver
  fyring, den ikke har set (leave-one-out), mod appens egen regel - p90 af de
  otte nyeste. To modeller: `start` (kun tal ved optaendingen) og `midt` (ogsaa
  top, stigning og fald). Der er ingen tredjepart; baade standardisering og
  regression er skrevet ud i scriptet.

**Ikke maalt paa rigtige fyringer endnu.** Linjen findes foerst fra 5.79, og
der er 0 fyringer med den i loggen. Paa 120 falske fyringer (hvor sandheden er
lineaer med vilje) vinder modellen stort - 44 mod 162 min - men det viser kun,
at roeret virker, ikke at appen bliver bedre.

**Vejen frem:** saml 40+ fyringer, koer `py -3 tools/ml/traen.py`, og skriv kun
en model ind i appen, hvis den vinder paa fyringer, den ikke har set. Foerst da
kommer TensorFlow Lite (eller en haandskrevet model) i APK'en.

## 5.78 (bygget 12/12)

**Klokkeslaettet passede ikke til tallet.** Kortet stod paa «Braendet er brugt
om ca. 2 t 50 min - kl. 07.30», mens klokken var 20.31 og fyringen havde
braendt i 5 t 51 min. 20.31 + 2.50 er 23.21, ikke 07.30. Der var to fejl i
samme linje:

- **To tal, to regnestykker.** `min` blev klemt af reglen «tallet maa ikke
stige» (`wood_min_value`), mens `clock` blev regnet af det UKLEMTE tal. Nu
regnes klokkeslaettet af det tal, der vises: `out.put("clock", now +
Math.round(shown * 60.0))`.
- **Klampen stod fast for altid.** `setWoodMin` skrev `wood_min_at` ved hvert
  tjek, saa «et ungt tal» aldrig blev gammelt, og var tallet foerst klemt, blev
  det staaende i timer: 12. dec 170 min, mens det uklemte tal var 659. Nu
  slipper klampen, naar et hoejere tal har holdt ved i 30 minutter
  (`braende;slip;fra=..;til=..`), og et gemt nul klemmer ikke laengere. Slippet
  staar i loggen, saa `visning.py` og `tal.py` stadig kan se, at hvert hop har
  en grund.

**Maalt** paa de 12 kurver, hvert 5. minut (1221 punkter):

| | 5.77 | 5.78 |
|---|---|---|
| middel absolut fejl | 142 min | 143 min |
| p90 af fejlen | 242 min | 218 min |
| punkter over 240 min fejl | 10 % | 9 % |

Middelfejlen staar stille (1 min), mens halen bliver 24 min kortere. En vaerdi,
der staar fast i timer, er vaerre end et hop, der staar i loggen.

## 5.77 (bygget 12/12)

**Tre fejl, der hver isaer kostede timer.** Fyringen 11. dec viste 299 min
tilbage kl. 21.38, mens temperaturen var 62,0 og faldt mod graensen 60. Den
ramte graensen kl. 22.22 - ca. 30 minutter senere. Fire timer tidligere viste
appen 702 min for meget. Der var tre grunde, og alle tre er rettet.

- **Ankeret var 17 timer gammelt.** Kl. 10.55 blev krydsningen fra kl. 17.32
dagen foer valgt som anker, fordi den var den sidste krydsning i doegnet.
Fyringen var startet, mens pillefyret koerte. Det skete igen kl. 23.04, da en
ny fyring blev taendt: ankeret blev den forrige fyrings start kl. 10.15, og
appens tal viste 1011 i stedet for den nye fyrings 940. Nu skal krydsningen
ligge EFTER det sidste punkt paa eller under graensen (`lastBelowAt`); er den aeldre, bruges det sidste punkt under graensen
som optaending. Et anker, der er aeldre end kammerets 1050 minutter, afvises,
og det samme anker kan ikke vaelges igen, naar laasen er sluppet.
- **Syv falske paafyldninger.** Fyret svingede selv 6-8 K paa under et minut
(maalt: 10,8 K over en hel cyklus paa 40 min). Den gamle regel (8 K over det
laveste i 30 min) gav derfor syv fyld paa én fyring, hver med et spring paa op
til 1000 min i det viste tal. Nu kraeves fire ting: dalen ligger mindst 90 min
efter antaendingen, springet er stoerre end fyrets eget sving (p75 af 60-min
udswing, mindst 8 K), alle punkter 15-45 min efter dalen ligger over halve
springet, og niveauet er mindst 3 K hoejere end de 15 min foer dalen.
- **Et dyk paa atten minutter blev laest som en ny fyring.** Tallet sprang
  18 -> 978. Kommer temperaturen op igen inden for to timer efter et slip, og
  fyret har braendt for nylig, fortsaetter uret fra det gamle anker.
  (5.87 har strammet vinduet til en halv time og 5 K - se 5.87.)
- **Slutningen kan maales.** Er fyret inden for 12 K af graensen, falder det og
staar ved det laveste i to timer, saa er tiden tilbage afstand divideret med
faldet. Det bruges kun som loft: 11. dec gik 702 min til 41 min en halv time
foer slutningen. Loftet maa kun saenke tallet.

**Maalt** paa 12 kurver, hvert 5. minut, mod den rigtige slutning (begge
rigtige fyringer fra 10. og 11. dec med):

| | 5.76 | 5.77 |
|---|---|---|
| middel absolut fejl | 238 min | 142 min |
| p90 af fejlen | 568 min | 242 min |
| punkter over 240 min fejl | 42 % | 10 % |
| falske paafyldninger, 11. dec | 10 | 0 |
| median fejl, 11. dec | +464 min | +191 min |

Grundtallet er ikke aendret: p90 af de 8 nyeste er stadig det bedste af de
proevede (MAE 158 min mod 171 for p75 og 196 for median af 5; forskellene er
de i stojen). Skævheden paa +94 min bliver staaende, fordi to-tre korte fyringer
driver den. Loesningen ligger i ankeret, paafyldningen og slutningen.

**Proever:** `tools/sim/backup.sh` er groen i alle otte grupper. `nyt_fyr.py`
kan nu laese ankerlinjen, der har faaet `;under=`. `tmp-prove/maal.py` koerer
alle kurver gennem den rigtige kode og skriver fejlen pr. kurve.

**Ikke bevist endnu:** at det viste tal holder i drift. Det kraever en fyring,
der starter efter 5.77 er installeret.

## 5.76

Den simple beregning. 53 tal bestemte det viste tal; nu er der ti. To runder
med ti agenter maalte sig frem til, hvad der kan fjernes, og hvad der skal
blive.

**Det, der blev maalt (11 fyringer med fuld 5-minutterskurve):**

- Fyringens laengde kan ikke forudsiges af temperaturen. Kurven ligger fladt
  paa 70-73 K i 400-700 minutter og knaekker foerst til sidst. Et rent faldstal
  giver 288 % fejl 120 min foer slutningen og 21 % 30 min foer.
- p90 af de 8 nyeste giver 120 min fejl ved halvdelen af fyringen og 91 ved
  75 %. Medianen giver 176.
- Ankeret: krydsning bekræfter, dalen i de 120 min foer saetter starten.
  Median 6 min fra kurvens knaek, p90 15, praecis ét anker pr. fyring.
- Laasen skal slippes efter 10 min under graensen, ikke 30. 9/12 var
  temperaturen 12 min under, og den gamle laas stod 14,5 timer ind i naeste
  fyring. Ti minutter giver samme anker uden et tryk fra brugeren.
- Med et fast historik-tal falder tallet 5 min pr. tjek: 0 hop over trinnet og
  0 stigninger. Glatning, klamp, daempning og gulvet paa 5 min kan fjernes.
- Fejlbaandet viste ±10 %, mens dets eget tal sagde p80 = 1,03. Det er væk.

**Regnestykket:**

```
anker = dalen i 120 min før krydsning op over grænsen (lås slippes efter 10 min under)
L     = p90 af de 8 nyeste komplette fyringer
rest  = L − minutter siden anker
loft  = 1050 min (kammeret, ét tal)
```

Ved paafyldning starter uret forfra (spring ≥ 8 K paa 30 min). Er uret loebet
forbi L, vises «Brændet brænder længere end maalt — Y min over det laengste,
appen har set» i stedet for et tal.

Et faldstal til sidst blev proevet og forkastet: paa en kurve, der svinger
omkring graensen, sprang tallet 1 -> 32 -> 438, fordi faldet kun gaelder, mens
afstanden er lille. Nu falder tallet altid med uret.

**Fjernet:** `WoodModel.predict`, den vaegtede lighedskerne, `fit`/`means`/
`features`/`solve`, `linearWins`/`learned`, `progressAt`, `driftFactor`,
`errorBand`/`errorQuantiles`/`hits`, `longest`, `woodBias`-rettelsen,
fremskrivningen, `BY_FALL_MINUTES`, `TAL_GLAT`, klampen, `taet`/`slip` og
fejlbaandet. `MAKS_MINUTTER` erstatter de fire energikonstanter og deres
metoder.

**Log:** `braende;anker;stigning` / `braende;anker;slip;under=10`,
`braende;paafyldt`, `braende;tal;fra=;til=;inde=` ved hvert skift, og
`braende;bud` én gang pr. fyring.

**Ikke bevist endnu:** at det viste tal er roligt i drift. Det kraever en
fyring, der starter efter 5.76 er installeret.

## 5.75 (bygget 9/12)

**En gammel fyring skal slippes, naar du trykker «Fyld Fyldt».** 9/12 kl. 20.24
stod ankeret paa fyringen kl. 06:25 - over tolv timer efter. Temperaturen havde
kun vaeret under tom-graensen i tolv minutter, og slippet kraever tres, saa den
nye optaending kunne ikke faa ankeret. Nedtaellingen talte en fyr, der var
slukket, og den steg 49 -> 74 min efter et taet-spring.

- **Slippet:** et tryk slipper laasen, naar (a) maerket er sat efter laasen,
  (b) estimatet har meldt `below`, saa temperaturen var under tom-graensen,
  (c) laasen er over en halv time gammel, og (d) trykket ikke er brugt foer.
  Alder alene er ikke nok: en braendefyring varer i median 900 min, og et tryk
  midt i en levende fyring maa ikke flytte ankeret. Trykket bliver ikke ankeret
  (5.48). Det skrives som `braende;anker;slip;grund=nyt_fyr`, og stigningen
  saetter det nye anker.
- **Faldet:** et saadant tryk tæller som det fald, der beviser, at den gamle
  fyring er slut, saa ankeret kan flyttes.
- **Log:** `braende;tal` skrives nu ved hver aendring af det viste tal, ikke kun
  naar trinnet holder igen. `;foer=` i `braende;taet` er det viste tal.
  `braende;baand` og `braende;energi` skrives én gang pr. fyring, fordi maerket
  nu ligger i indstillingerne og ikke i estimatet.
- **Ny proeve:** `tools/sim/nyt_fyr.py` koerer to kurver. `curves/nyt_fyr.csv`
  (`# anker: -720`, `# fyld: 20`) kraever slippet og det nye anker.
  `curves/nyt_fyr_live.csv` (`# anker: 0`, `# fyld: 240`) kraever det modsatte:
  et tryk midt i en levende fyring maa ikke flytte ankeret.

## 5.74 (bygget 9/12)

**Braendkammeret saetter et loft over det, der er tilbage.** Et fyldt kammer
kan ikke give mere varme, end der er braende i det. Loftet kappes mod resten af
tiden - ikke mod den samlede fyring - saa tallet ikke lover mere, end kammeret
kan holde til.

- **Regnestykket:** 114 l x 0,8 = 91 l stablet braende. 300 kg/m3 giver ca.
  27 kg, og 4,0 kWh/kg giver ca. 109 kWh i braendet. 0,8 af det naar huset:
  ca. 87 kWh.
- **Kalibrering:** ved 5,0 kW bliver loftet ca. 1050 min. Det ligger over
  medianen for de 16 maalte fyringer (ca. 900 min) og under det loft paa
  1129 min, som fremskrivningen selv bruger i 5.70 (laengste maalte fyring x
  1,1), saa loftet ikke kapper en normal fyring.
- **Resten af tiden:** loftet regnes fra fyringens start, men fra den sidste
  paafyldning, naar der er fyldt paa. En paafyldning giver altsaa et nyt
  kammer braende, uden at der taelles byrder.
- **Log:** `braende;energi;kg=;kwh=;brugt=;rest=;loft=` skrives én gang pr.
  fyring, foerste gang loftet kapper tallet.
- **Roligt tal:** loftet kapper tallet foer klampen, saa 5.73's trin stadig
  gaelder. Det viste tal kan derfor ikke springe, selv om loftet er meget
  lavere. Prisen er, at tallet gaar ned i trin mod loftet i stedet for i ét
  spring.
- **Ny proeve:** `tools/sim/energi.py` koerer `curves/kammer.csv` med
  `# kammer: 40;30;40` (48 l). Den kraever, at `braende;energi` skrives, og at
  det viste tal er kommet under loftet, inden fyringen slutter.

## 5.73 (bygget 9/12)

**Nedtællingen må kun bevæge sig roligt.** 9/12 hoppede det viste tal mellem
822 og 1054 min seks gange i fyringens første kvarter: `braende;daempet` trak
12 % ned, og `braende;slap` trak 25 % op. De to regler er slået sammen til én.

- **Glatning:** det rå tal lægges i `jaevn` i estimatet og glattes med
  `TAL_GLAT` (0,3) mod det forrige tjek. Et spring (`byFall`) og en påfyldning
  (`refilledNow`) glattes ikke.
- **Et trin begge veje:** det viste tal må flytte sig højst
  `max(TAL_TRIN = 5, TAL_SHARE = 5 %)` af det forrige tal pr. tjek. Undtaget:
  en påfyldning må stige frit (`braende;tal_op`), og et `byFall`-spring må
  falde frit.
- **Log:** `braende;tal;fra=;onsket=;til=;vej=op|ned;trin=` skrives, når
  trinnet holder tallet tilbage. Et frit hop skrives også: `;grund=taet` når
  springet mod grænsen må falde frit, og `braende;tal_op;...;grund=slip` når
  det ene tjek efter et slip må stige frit. En påfyldning skriver
  `braende;tal_op;...;grund=paafyldt`. `braende;daempet` og `braende;slap`
  findes ikke længere, og et slip nulstiller ikke længere det viste tal.
- **Ny prøve:** `tools/sim/tal.py` kræver, at hvert hop, der er større end
  trinnet, har sin egen linje med `fra=` og `til=` i loggen. Den køres af
  `backup.sh`.

## 5.72

5.71's ankerettelse koerte aldrig, og nedtaellingen lovede timer, naar ilden var
naesten slukket. Loggen 8.-9/12 viste begge dele.

- **Flad-rettelsen var spaerret af `fastAt <= 0`.** `fastAt` svarer paa, om der
  findes en hurtig stigning i vinduet - ikke om ankeret kom fra kurven. Efter en
  optaending findes den altid, saa rettelsen var doed fra foerste tjek, og
  ankeret 15.31.15 blev staaende hele natten. Nu springes kun et anker over, der
  er en maalt pille-tid (`woodPelletStart`). Fyringen 8/12 blev laert som
  747 minutter fra 15.36.35 i stedet for ca. 717 fra 16.07.
- **Naer tom-graensen svarer faldet.** Er der under 5 K til graensen, er faldet
  maalt i mindst 60 min, og er den over -0,3 K pr. time, bruges
  `(temperatur - graense) / fald`, hoejst `BY_FALL_MINUTES` = 120. Er
  temperaturen senere 8 K over graensen igen, slippes laasen, saa det aerlige
  tal vises. 9/12 kl.
  03.58 viste nedtaellingen 179 min med 0,8 K til graensen; ilden slukkede 6
  min senere. Tallet maa i det tilfaelde falde i et spring, og linjen
  `braende;taet` skrives.
- **Proeve:** `tools/sim/flatfix.py` laaser et anker midt i et fladt stykke
  (`curves/flad_laast_60.csv`) og kraever, at `braende;anker;ret;...;grund=flad`
  flytter det frem til rejsningen. Proeven fejler paa 5.71.

## 5.71

Ankeret blev lagt 36 minutter for tidligt, og spaendet var alt for bredt. Begge
dele er rettet, og de haenger sammen: et for tidligt anker goer hver laert fyring
for lang, og historikken er det, spaendet blev bygget af.

- **Ankeret maa ikke ligge i et fladt stykke.** 8/12 stod temperaturen stille
  paa 48,9-49,2 K fra 15.42 til 16.17, og ankeret blev lagt paa 15.31 - 36
  minutter foer ilden. Ny regel: kurven skal have rejst sig mindst 2 K inden for
  15 minutter, og ankeret flyttes frem til det seneste punkt foer rejsningen,
  hvor temperaturen laa paa sit laveste (`riseConfirmed`/`lowestBefore`).
- **Den maalte pille-tid vinder altid** inden for 120 minutter
  (`fromPelletFast` kraever ikke laengere `fastAnchorAt > riseAt`). Gulvet
  gaelder ogsaa den vej, saa en foraeldet pille-tid bliver trukket frem.
- **Den laerte startrettelse er begraenset til plus/minus 30 minutter.** Den var
  55 minutter - en sum af gamle tryk, ikke en maalt forsinkelse (maalt i 5.48:
  4-9 min).
- **Et laast anker maa rettes én gang pr. fyring**, naar en rejsning er maalt
  mere end 20 minutter senere, og kun mens temperaturen er over graensen. Log:
  `braende;anker;ret;fra=;til=;grund=flad`. Ellers blev fyringen laert for lang,
  og ankeret stod fast hele fyringen.
- **Baandet bygges af appens egne fejl**, ikke af laengdernes percentiler:
  `WoodModel.errorQuantiles(burns, 0.20, 0.80)` over de komplette fyringer med
  gemt bud, mindst 6 stk. Baandet ligger om det viste tal, har mindst 10 % og
  hoejst 50 % bredde, holdes inden for det maalte omraade minus forloebet, og
  det viste tal ligger altid inde i baandet. Det regnes foerst EFTER klampen, saa
  baand og nedtaelling ikke peger paa hver sin fyr. Log:
  `braende;baand;grund=fejl;n=;p20=;p80=;mid=;lav=;hoej=`. Under 6 fejl bruges
  5.70's historikbaand som reserve.
- **«Maalt omraade» er vaek fra skaermen** (134-845 min sagde intet), og
  klokkeslaet vises kun, naar baandet er under 4 timer; ellers vises en varighed,
  og baandet staar i anden linje.
- **Nedtaellingen maa indhente en flyttet laengde hurtigere**: 25 % pr. tjek,
  naar kurven ikke har overtaget, ellers 12 %. 8/12 stod den paa 315 min, mens
  laengden minus forloeb sagde 574.

Proever: `tools/sim/backup.sh` koerer nu ogsaa `BandTest` (fejlkvantiler og
baandets graenser) og `anchor.py` (flad kurve i 60 min; ankeret skal ligge efter
det flade stykke og hoejst 20 min foer den maalte rejsning). 5.70 bestod ikke
ankerproeven.

Naeste fyring skal vise: `braende;anker;...;grund=pille_hurtig;ret=0` eller et
anker efter rejsningen, `braende;baand;grund=fejl;...;mid=` hvor `mid` er
`wood_min_value`, og `braende;laert;...;min=` mod den virkelige optaending.

## 5.70

- **Foerste bud er medianen af de sidste 8 fyringer.** Maalt i leave-one-out
  og i den raekkefoelge appen moeder fyringerne: lighedsvaegtningen gav
  23,9-26,8 % median fejl med -15,5 % bias, medianen 9,3-10,4 % med -0,4 %.
  Traekkene kan ikke skelne en fyring paa 315 fra en paa 1026 minutter (73 %
  rigtigt mod 80 % ved at gaette "lang"), saa lighedskaernen kan ikke baere
  noget. Den linexaere model saetter ikke laengere tallet.
- **Baandet kommer fra historikken.** `low`/`high` er p25/p75 minus forloebet,
  `wide_low`/`wide_high` er hele det maalte omraade. Foer blev baandet regnet
  ud fra det viste tal, og dets nederste kant laa pr. konstruktion under
  tallet, saa det kunne ikke sige "senere". Hovedlinjen i `index.html` viser
  "mellem kl. X og kl. Y", indtil kurven har vaeret maalt i 10 minutter, og
  kun naar baandet er mindst 45 min bredt - ellers kollapser det til 5-9 min
  sent i en fyring, som braender laengere end p75.
- **Laengden maa flytte sig begge veje.** `total = 0,75*gammel + 0,25*median`
  ved hvert tjek, ogsaa efter 45 min, med loft 1,1 x den laengste maalte
  fyring. Klampen paa det viste tal maa ogsaa stige, hoejst 12 % pr. tjek.
  Maalet er den fulde laengde, ikke `forloeb + median`: den fejl blev fanget i
  gennemgangen og ville have gjort, at nedtaellingen aldrig naaede nul (der
  stod 239 min, da fyret slukkede, i stedet for 10).
  Gevinsten er IKKE maalt: simuleringens historik er stationaer, saa `total`
  har intet at flytte hen imod, og stress-tallene er uaendrede. Det skal ses
  paa de naeste 3-5 rigtige fyringer.
- Prisen for den bevægelige længde: den trækkes mod medianen ogsaa paa en
  kort fyring, saa et lille fyr nu bliver overvurderet. Det er den modsatte
  fejl af de 219 min, og baandet p25-p75 og den raa krydsning (`rawEnd`)
  holder den i ave.
- **Kurven overtager senere og klemt.** Fremskrivningen faar foerst vaegt efter
  90 min under toppen og mindst 5 K fald, og et fremskrivningsdrevet `total`
  klemmes til 0,5-2,0 x det maalte omraade. Forloebsniveauet laeses som maksimum
  over de sidste 60 min og bruges kun over 0,35.
- Maalt: 26 proever groenne, stress 32 fyringer med median 3 %, p90 9 %, 1 over
  15 %, 0 over 25 %. Det er simulationens stationaere historik; virkningen paa
  telefonen skal ses i de naeste 3-5 fyringer.
- Antagelser der staar: om 15 % kan naas, naar facit selv spreder 28 % ved at
  flytte ankeret; om median-8 er bedre end median-alle; og om graenserne
  90 min / 5 K er de rigtige.

## 5.69

- **Ankeret maa ikke skubbes af den laerte startrettelse, naar tiden er
  maalt.** `braende;pille;hurtig` satte 8/12 optaendingen rigtigt til 16.26.15
  (temp 55,3), men `woodStartShift` trak 55 minutter fra, saa ankeret blev
  15.31.15 - midt i pille-drift paa 48-49 K, 55 minutter foer der blev taendt.
  Fyringen blev talt 55 minutter for lang: `inde=65min` i stedet for 10, og
  buddet startede 55 minutter bagud. Rettelsen hoerer kun til `riseStart`-stien;
  kommer tiden fra pille-hurtig-punktet, bruges den ubeskaaret, og loggen
  skriver `grund=pille_hurtig;ret=0`. Hullet er ikke lukket: er
  pille-hurtig-punktet mere end 120 min gammelt, da ankeret blev sat,
  springes det over, og rettelsen traekkes stadig fra en sen `riseStart`.
- **Loggen siger nu, om kurven var maalt.** `braende;bud` har faaet
  `;maalt=0/1`. Feltet beskriver tjekket, ikke hvem der satte `total`:
  laasen falder efter 45 min, mens kurven foerst er maalt efter 60, saa den
  linexaere model kan ikke laengere saette den laaste laengde. Forloebs-
  blandingen bruger ogsaa den laaste laengde, saa et lavt fit ikke kan
  halvere nedtaellingen midt i fyringen. Det andet kald til `predict` (naar
  en fyring laeres uden et vist bud) regner nu som `measured=false`, saa
  `burn.predicted` og skaevhedslaeringen bygger paa vaegtningen.
- **Den linexaere model maa ikke saette det foerste bud.** 8/12 kl. 16.36 gav
  `learned=1` og fittet 219 min til en fyring, der lige havde passeret 60 K. I
  gaar gav samme fit 634 min for samme slags fyring, saa tallet er ustabilt,
  netop naar kurven ikke findes endnu. `WoodModel.predict` har nu en
  `measured`-parameter, og den gamle signatur regner som `measured=false`, saa
  en glemt kaldesti ikke kan give det lave tal. `WoodFire` saetter flaget, naar
  toppen er sat, kurven har vaeret paa vej ned i 30 min, og fyringen har
  braendt i 60 min. Foer det er svaret vaegtningen af de tidligere fyringer.
- Maalt: `assembleDebug` groen, 26 proever groenne. Simulatoren kan ikke
  skelne reglerne, fordi dens historik faar fittet til at falde tilbage til
  vaegtningen; virkningen skal derfor ses i en rigtig fyring, hvor
  `braende;bud` skal ligge paa historikkens niveau og ikke under den korteste
  maalte fyring.

## 5.68

- **Den linexaere model skal vinde, foer den bruges.** `WoodModel.predict`
  skiftede til den log-lineaere regression, saa snart der var 15 komplette
  fyringer (`LEARN_COUNT`), uden at spoerge, om den var bedre. Telefonen naaede
  15 kl. 12.56 8/12, og maalt i simulatoren gav regressionen 233-251 min for
  baade en 350- og en 1010-minutters fyring: 66 % median fejl paa det foerste
  bud mod 21 % for vaegtningen.
- Nu kraever den ogsaa `linearWins(burns)`, som holder hver fyring ude af
  fittet og sammenligner de to modeller. Funktionen blev allerede regnet hvert
  tjek via `learned()`, saa gaten koster ingen ny beregning. Er den linexaere
  model ikke bevist bedre, bliver appen paa vaegtningen - praecis som foer 15.
- Maalt med `tools/sim/model.py`: gate 21 % median og 2 af 8 over 25 %, 50/50
  blanding 44 % og 7 af 8, ingen gate 66 % og 7 af 8. Blanding er valgt fra,
  fordi den arver den degenererede models fejl.
- Det dybere problem staar tilbage: ogsaa vaegtningen er naesten konstant
  (lille_fyld_357 +106 %, flad_883 -29 %). Det kraever, at buddet tidligt
  bruger kurvens eget fald i stedet for historikkens gennemsnit.


## 5.67

- **Den flade noodregel skal ogsaa se den raa kurve.** Reglen doemte alene
  paa den 30-minutters udjaevnede kurve. Et sving paa +/-3 K om graensen
  udligner sig i gennemsnittet, saa `sving_omkring_60` blev laert som 480 min
  mod kurvens 640 - 160 minutter for tidligt. Nu skal baade den udjaevnede og
  den raa kurve ligge inden for 2 K i de tre timer, foer reglen bruges.
- **Den udjaevnede noed-krydsning er fjernet.** Den blev fundet uden
  hold-krav og kunne lukke en fyring, mens den raa krydsning endnu ikke havde
  holdt i 30 minutter (`END_HOLD_MINUTES`). Tilbage er den raa krydsning med
  hold og den flade regel, som tilsammen rammer alle otte kurver.
- Maalt med `tools/sim/sweep.py` og `tools/sim/stress.py` (8 forloeb x 8
  kurver, AR(1)-sto ej 1 K, 60 min ekstra hale): forloeb over 15 % fejl faldt
  fra 4 til 0, for tidlige lukninger fra 9 til 5, median fra 4 % til 2 %.
  Paa de rene kurver rammer begge varianter 8/8; 26 proever og
  `assembleDebug` groenne.


## 5.66

- **En fyring slutter, naar temperaturen gaar under tom-graensen - og det
  skal maales paa den raa kurve.** Slutningen blev foer soegt paa den
  30-minutters udjaevnede kurve og ved graensen minus en grad. Udjaevningen
  haler 15-20 minutter bagefter, saa krydsningen skubbede slutningen frem i
  tid: natten til 8/12 krydsede raa-kurven 60 kl. 07.15, men fyringen blev
  laert med slut 07.35 og 906 min i stedet for 886.
- `rawEnd` tager den foerste maaling under graensen, men foerst naar
  temperaturen er blevet under den i 30 minutter (`END_HOLD_MINUTES`).
  Tidsstemplet er krydsningen selv, ikke der hvor vi blev sikre, saa
  efterslæbet ikke flytter slutningen. Et braende, der svinger omkring
  graensen, bliver dermed ikke afsluttet paa et dyk.
- **Den flade slutning er nu en noedloesning efter tre timer**, ikke 45
  minutter. Kl. 06.31 blev fyringen lukket som «flad» med slut 05.45, fordi
  en langsomt koelet aften ser flad ud paa den udjaevnede kurve - 90 minutter
  foer den raa kurve krydsede 60. Den bruges kun, naar der slet ingen raa
  krydsning findes i historikken.
- Maalt i simulatoren paa de ni kurver: den gamle kode laa 40-50 minutter
  for hoejt paa alle kurver med en rigtig krydsning; den nye rammer
  krydsningen paa dem alle. 26 proever og `assembleDebug` groenne.

## 5.65

- **`gendan_fuldfort` husker, hvilken fil der blev lagt ind.** Efter en
  gennemført gendannelse er loggen filens egen log, så
  `flytning;backup_skrevet` og `flytning;gendan_startet` er væk; tilbage stod
  kun antallet, login-linjen og `gendan_fuldfort`. Den linje har nu også
  `fil_tid=` med filens `created`, altså det tidspunkt backuppen blev gemt, så
  en flytning kan spores til den fil, den kom fra. Mangler feltet i en gammel
  fil, står der `fil_tid=`.
- Feltet hedder `fil_tid=` og ikke `fil=`, fordi `fil=` i forvejen betyder
  filnavn og filnummer i `log;roteret` og `log;start`.
- `created` kommer fra filen og er det eneste felt på linjen, der ikke er
  skrevet af appen selv. `Diag` undslipper ikke `;`, så værdien renses for `;`,
  trimmes og afkortes til 40 tegn, før den skrives.

## 5.64

- **«0 fyringer» i backuppen var en tællefejl, ikke manglende data.**
  `countBurns` i 5.61 læste `wood_burns` som et JSON-array, men appen gemmer fyringerne
  som `;`-adskilte poster med kommafelter (`650,79.0,…,49.3,0,0;280,…`), altså
  ren tekst. En backup med 13 fyringer blev derfor vist som «0 fyringer»; filen
  indeholdt dem hele tiden, fordi `exportPrefs` skriver `wood_burns` som `s`.
- Tolkningen ligger nu ét sted: `WoodModel.parse(String)` er skilt ud af
  `WoodModel.load(Context)`, og `countBurns` tæller med samme parser — også den,
  der afviser en post med en varighed uden for 20-1440 minutter.
- `BackupTest` brugte selv et JSON-array som prøvedata og kunne derfor ikke fange
  fejlen. Den bruger nu to rigtige poster (14 kommafelter og ni kurvepunkter, som
  `record` skriver dem) plus en ødelagt og prøver både den eksporterede og den
  indlæste tekst. Den dækker **parseren**, ikke `countBurns` selv — `MainActivity`
  er ikke med i simuleringens `CORE` — så en tilbagerulning af selve tællingen
  skal ses i en rigtig backup.

## 5.63

- **Flytningen kan følges i loggen.** Der var kun ét spor før
  (`flytning;login_gendannet`), så en gemt backup efterlod ingen linje, og en
  gendannelse kunne ikke ses, før den var gennemført. Nu skrives tre linjer:
  `flytning;backup_skrevet`, når filen er skrevet, `flytning;gendan_startet`, når
  en fil er læst og godkendt (intet er skrevet endnu), og
  `flytning;gendan_fuldfort`, når indstillingerne, historikken og loggen er
  lagt ind, og alarmerne er sat igen. Alle tre har `vaerdier=`, `fyringer=` og
  `hemmeligheder=ja/nej`; `hemmeligheder=` betyder «findes i filen» på
  startlinjen og «blev lagt ind» på fuldført-linjen. Startlinjen har
  `fra_version=` — filens version, altså den gamle telefon — mens
  fuldført-linjen har `version=`, den kørende app (5.65 giver den også
  `fil_tid=`, se ovenfor). Kunne et login eller en
  GitHub-nøgle ikke gemmes, får det sin egen linje (`login_skal_tastes_igen`,
  `token_kunne_ikke_gemmes`).
- `gendan_startet` skrives kun, når filen er godkendt; en afvist fil giver ingen
  linje. Står den alene, betyder det, at brugeren trykkede «Annuller» i
  bekræftelsen, at appen blev dræbt eller genstartet mellem læsning og «Læg
  backupen ind» (`pendingAllBackup` lever kun i hukommelsen), at der bagefter
  blev valgt en anden fil, eller at skrivningen faldt fra hinanden. Afbrud får
  ingen egen linje.
- Ved en gennemført gendannelse erstattes loggen af filens log, så
  `gendan_startet` forsvinder igen (undtagen når filens logfelt er tomt).
  `gendan_fuldfort` skrives bagefter og bliver liggende. Omvendt står
  `backup_skrevet` kun i den **gamle** telefons log: linjen skrives efter, at
  logfeltet er læst ind i filen, så den nye telefon ser den ikke bagefter.
- `flytning;lagt_ind` hedder nu `flytning;gendan_fuldfort`. Det er samme sted i
  koden (efter `TempAlarm`/`WatchReceiver`/`WoodFire.reschedule`), og der er
  intet skrevet, der læser det gamle navn.

## 5.62

- **Login-oplysningerne kommer nu med i backuppen — pakket med et kodeord.**
  Telefonens Keystore-nøgle (alias `fyrtimer-secret`) kan ikke flyttes, så
  `password` og `github_token` kan ikke følge med i den form. `Sealed` udleder
  i stedet en nøgle fra et kodeord, brugeren selv vælger: PBKDF2-HMAC-SHA1 med
  200 000 iterationer og 16 byte tilfældigt salt, og AES-256-GCM med 12 byte
  IV. Formatet er `pbe1:` + base64(salt | iv | chiffertekst), så alt ligger i
  én streng. GCM afviser selv et forkert kodeord eller en ændret fil.
- Kodeordet står i feltet «Kodeord til backup-filen» under Flyt til ny
  telefon. Er det tomt, kommer login-oplysningerne ikke med — resten af
  backuppen virker som før. Kodeordet gemmes ikke og forlader ikke telefonen.
- Ved gendannelse åbnes pakken **før** noget ryddes, så et forkert kodeord
  ikke efterlader telefonen tom. Passer kodeordet, skrives brugernavn,
  adgangskode og GitHub-nøgle ind og krypteres straks med den **nye** telefons
  nøgle via `TimerStore.setCredentials`/`setGitHubToken`.
- Er der ingen pakke i filen, gælder den gamle regel: `user` ryddes, hvis
  adgangskoden ikke kan dekrypteres, så login-kortet vises.
- Simulatoren har fået `Sealed` i `CORE` og en `android.util.Base64`-stub, og
  `BackupTest` prøver rundtur, forkert kodeord, tomt kodeord og at der ikke
  pakkes noget uden kodeord.

## 5.61

- **Fuld backup og gendannelse i appen.** Fyrindstillinger-knapperne i
  5.2x gemte kun de værdier, der stod på fyret, og krævede login. Nu findes
  «Gem fuld backup» og «Indlæs fuld backup» under Fyrindstillinger → Flyt til
  ny telefon: hele appens tilstand i én JSON-fil (`format` 2) med læring,
  indstillinger, historik og log.
- Transporten er telefonens filvælger (Storage Access Framework), som kan
  pege på Google Drive — så overlever filen, at den gamle telefon forsvinder.
  Der kræves ingen tilladelse og ingen adb. Ved indlæsning ledes der bredt
  (`*/*` + `application/json`, `text/plain`, `application/octet-stream`),
  fordi Drive kan omskrive typen; indholdet afgøres ved at læse det som JSON.
- Hver værdi gemmes med sin type (`s`, `i`, `l`, `f`, `b`, `ss`), fordi
  SharedPreferences læser med den type, den blev skrevet med. `user`,
  `password` og `github_token` er udeladt i 5.61: de er krypteret med telefonens
  egen nøgle og kan ikke læses på en ny telefon — de skal tastes igen. (Fra 5.62
  kommer de med som en pakke, se ovenfor.)
- Gendannelsen rydder alt undtagen hemmelighederne, skriver med `commit()`,
  lægger historik og log ind, og sætter `TempAlarm`, `WatchReceiver` og
  `WoodFire` igen, fordi alarmer ikke ligger i indstillingerne. Loggen skrives
  via `Diag.replace` til en midlertidig fil og flyttes på plads.
- Filen er afvist, hvis `app` ikke er «Fyrtimer», eller `format` ikke er 2 —
  så en backup af fyrindstillingerne (`format` 1) ikke bliver lagt ind som
  var den hele appen. Hver værdi skal have en gyldig type, og mindst én kendt
  nøgle (`wood_burns` eller `temp_threshold`) skal findes — ellers ryddede en
  tom fil alt og meldte succes. Læsegrænsen er 4 MB, og loggen klippes til
  400 000 tegn.

## 5.60

- **Det rolige bud blev aldrig skrevet i drift.** 5.59 satte det kun, naar
  klampen ikke holdt tallet (`!held`) og brugte `minutes`, som klampen har
  skrevet tilbage til det viste tal. Men klampen holder hvert minut i en
  fyrings anden halvdel, saa betingelsen var næsten altid falsk, og tallet
  ville i givet fald have været det klampede. 7/12 kl. 17:41-18:26 stod
  kurven paa 644-653 minutter, mens displayet blev holdt paa 634: intet
  `braende;bud;igen` blev skrevet.
- Nu gemmes kurvens eget tal i `rawMin`, før klampen rører `minutes`, og det er
  `raw`, der bliver det rolige bud. `;holdt=ja/nej` på linjen viser, om
  klampen holdt i det sekund buddet blev sat, saa et skævt bud kan forklares
  bagefter i stedet for at gættes.
- Simuleringen fandt det ikke, fordi klampen aldrig holdt i de otte kurver.
  Det er en blind plet i værktøjet: en kurve, hvor estimatet ligger stille
  oven over nedtællingen, mangler.

## 5.59 (bygget 7/12)

**Buddet skrives igen, naar fyringen har en form - og dommen viser begge fejl.**

Simuleringen (`tools/sim/`) viste, at det **foerste** bud er strukturelt
konstant: gennemsnitsmodellen gav 697 min og den lineære model 233-251 min
til alle otte kurver, mens fyringerne bag dem varede 350-1010 min. Aarsagen er,
at top, stigning og fald er næsten ens 30-40 min inde; det, der skelner en
kort fra en lang fyring, kommer senere. Det rolige bud sent i fyringen ramte
-1 ... +8 % paa seks af otte kurver.

- Det foerste bud gemmes uændret (`braende;bud`).
- Et **roligt** bud gemmes ved siden af (`braende;bud;igen`), naar fyringen er
  mindst 180 min inde, estimatet er ok og ikke foreloebigt, og tallet ikke er
  holdt af klampen. Det skrives **én gang pr. fyring**: skrives det igen hvert
  tiende minut, ender det med at vaere sluttallet (simulering: 5 min efter en
  fyring paa 1060), og saa kan det ikke maales.
- Fyringen gemmes med baade `bud` og `ro`, og `braende;laert` skriver `;ro=`.
- `braende;dom` beholder `median`/`vaerst` for det foerste bud og får
  `;ro_antal=;ro_median=;ro_vaerst=` for det rolige.
- Estimatberegningen, ankeret, klampen og slip-tiden er urørt.

## 5.58 (bygget 7/12)

**Temperaturbeskeden kommer én gang pr. fyring - ikke én gang pr. dag.**

7/12 kl. 00.02 udloeste «over 60»-reglen, mens kedlen stadig stod paa 73
grader fra aftenens fyring. Dermed var dagens kvote brugt, og da den nye
fyring om eftermiddagen krydsede 60, kom der hverken besked eller automatisk
log. Reglen noegles nu paa fyringens start, naar fyringen er levende
(én besked pr. fyring), og ellers paa dagen som før.

- Kredser temperaturen om grænsen i samme fyring, gives der stadig kun
  én besked.
- Er fyringen ikke fundet endnu, bruges dagsnoeglen. Er der sendt en
  temperaturlog inden for den sidste time, sendes der ikke igen - ellers ville
  aftenens fyring give to: én fra dagsnoeglen, mens estimatet endnu stod på
  pillefyr, og én fra fyrnoeglen, da fyringen blev kendt.
- Rører ikke estimatet, ankeret, klampen eller slip-tiden.

## 5.57 (bygget 7/12)

**Fyldmaerket: ret fortrydelsen og taellingen - og skriv ikke den forkerte
fyring som ejer.**

7/12 16.11 blev der trykket «Fyld Fyldt» tre gange paa to sekunder:
`fyldt` -> `fjernet` -> `fyldt`. To ting gik galt:

- Fortrydelsen blev kun fundet, hvis det andet tryk faldt i **samme sekund**,
  fordi maerket ligger paa tryktidspunktet, naar fyringen ikke er fundet endnu.
  Nu findes det nyeste maerke inden for to minutter, saa et tryk paa den anden
  side af et sekundskifte ogsaa fortrydes.
- `addWoodFill` blev kaldt ved hvert saet, ikke ved hver paafyldning. Nu
  traekker `dropWoodFill` én fra, naar maerket fjernes, og en rettelse af
  maengden inden for to minutter taeller ikke som en ny paafyldning.
- Loglinjen skrev `burn_start=<den forrige fyring>`, selv om maerket laa paa
  `kl=`. Nu skrives `burn_start=-`, naar fyringen ikke er fundet endnu, og
  `;aar=<taeller>` viser, hvad fyldningerne staar paa bagefter.

Rører ikke estimatet, ankeret, klampen eller slip-tiden.

## 5.56 (bygget 7/12)

**En over-sprunget fyring skrives én gang, ikke ved hvert graf-hent.**

7/12 stod `optaending;springes;grund=lang;min=1484` fire gange (00.22, 06.26,
09.31, 12.34) med samme tal: kandidaten er over `MAX_LEARN_MINUTES` (24 t) og
blev afvist, hver gang grafen blev hentet. Nu skrives den én gang pr. kandidat,
og med `;start=`, så det kan ses, hvilket spænd der springes over. Samme
kandidat skrives højst hver tolvte time, så to kandidater ikke skiftes til at
fylde loggen.

- Grænsen røres ikke. Et spænd på over et døgn er som regel to fyringer, der
  er løbet sammen, og så må det ikke læres som én.
- Rører ikke estimatet, ankeret, klampen eller slip-tiden. Kun logningen.

## 5.55 (bygget 7/12)

**Buddet skrives i loggen, når det gemmes - kun logning.**

Estimatet, ankeret og slip-logikken er urørt. 7/12 sprang `braende;dom` fra
median 40 til 59, fordi samme fyring blev målt igen (883 → 1005 min), og
loggen kunne ikke vise, hvorfor buddet på 632 min var så langt fra. Nu skrives
tallene bag:

- `braende;bud;start=…;min=…;total=…;inde=…min` én gang pr. fyring, når buddet
  gemmes: den viste nedtælling, den samlede længde og hvor langt inde i
  fyringen ankeret blev sat. Et sent anker kan dermed ses direkte.
- `braende;gemt;…;liste=start=min/bud;…` har buddet med, når fyringen har et.
- `min` i `braende;bud` er det viste tal efter skævhed og klamp, mens `total` er
  den låste længde. De skal derfor ikke nødvendigvis gå op i `total - inde`;
  netop forskellen er det, linjen skal vise.
- `braende;dom` har `;fejl=start:fejl;…` med de fem enkeltfejl og fortegn
  (positiv = fyringen varede længere end buddet), så en systematisk
  undervurdering kan ses uden at regne efter.
- Ingen ændring i `WoodModel`, ankeret, klampen eller slip-tiden.

## 5.54 (bygget 7/12)

**Klampen må slippe, når kurven bliver ved at være højere.**

6/12 blev det viste tal låst på 86 min fra ca. 04.18 og indtil fyret faldt
under brænde-grænsen, mens kurven ville vise 135–255. Nedtællingen var ikke
bare upålidelig — den var forkert i timer, fordi klampen (5.27) aldrig må lade
tallet stige.

- Tallet må nu stige, når kurvens tal i mindst 20 minutter i træk har ligget
  mindst 30 min over det viste. Så skrives
  `braende;slip;fra=…;til=…;grund=kurve;holdt=…min;start=…`, og det nye tal
  overtager klampen.
- Under 20 minutter eller under 30 min: uændret adfærd, `braende;holdt` som
  før.
- En påfyldning (5.33/5.51) rydder slip-tiden, så påfyldning stadig er den
  hurtige vej op.
- Rører ikke estimatet: bud, læring og anker er de samme. Kun det viste tal.

## 5.53 (bygget 7/12)

**Forbruget måles to gange — af kurven og af knapperne.**

Brændeforbruget blev kun regnet på trykkene på fyldknapperne, mens det er
kurvens egen optælling (5.49), der skal bære forbruget, når knapperne fjernes.
Nu står begge tal ved siden af hinanden, så de kan måles op mod hinanden i
drift:

- **Kortet «Brændeforbrug»** har to blokke: «Automatisk (kurven)» og
  «Fyldknapperne», hver med i dag, sidste 7 dage og år (højst ti år), hver med
  sin rummeter. Samme `perFill` og samme regnestykke som før — kun tællingen
  er ny.
- **`dag;resume`** har fået `rm_dag=` (tryk, dagen der gik), `rm_auto_dag=`
  og `rm_auto_aar=` ved siden af det uændrede `rm_i_aar=` (tryk, året), så
  forskellen kan læses i loggen uden at åbne appen.
- **Konfigurationen** har fået `wood_auto_fills_today`, `wood_auto_fills_week`
  og `wood_auto_fills_year`; `wood_fills_*` er uændrede.
- **Uændret:** optællingen selv (`wood_auto_day`/`wood_auto_year`), ankeret,
  estimatet, nedtællingen, klampen og `braende;dom`. Ingen ændring i
  `WoodFire`, `WoodModel` eller trykkets vej gennem `setWoodFill`.

## 5.52 (bygget 7/12)

**Hver paamindelsesregel har sin egen kvittering.**

- **Fejlen:** 7/12 blev loggen sendt automatisk to gange paa fem minutter:
  `00:02:20 paamindelse;sendt;id=temperatur-60-2026-12-07` og derefter
  `00:07:40 paamindelse;sendt;id=udfald-1796559608` - samme udfalds-id som
  6/12 kl. 13.40. `autoSend` valgte noegle ud fra et boolean-flag (`warn`), saa
  temperaturreglen skrev sit id i `log_reminder_shown`, som er udfaldsreglens
  «allerede sendt»-markoer. Naeste tjek saa et andet id og sendte igen.
- **Rettelsen:** `autoSend` tager nu en markoer (`MARK_SHOWN`/`MARK_TEMP`/
  `MARK_WARN`), og hver regel skriver kun sin egen noegle:
  `log_reminder_shown` (udfald), `log_reminder_temp` (temperatur),
  `log_reminder_warn` (tavshed). Udfaldsreglen bruger samme noegle som foer.
- **Loggen viser nu hvilken:** `paamindelse;sendt;id=…;linjer=…;mark=udfald`
  (eller `temperatur`/`stille`), saa naeste gang kan forskellen ses uden at
  grave i koden.
- **Uaendret:** maalingen, ankeret, daempningen, klampen, 8 K-graensen og
  `braende;dom`. Ingen aendring i `WoodFire` eller `WoodModel`.

## 5.51 (bygget 6/12)

- **En paafyldning nulstiller vaegten mellem varighedsuret og forloebskurven.**
  6/12 19.45 blev der fyldt paa (`braende;paafyldt;for=104min`), men `share` stod
  paa 1,0, saa tallet var 100 % kurvens `proj`. Kurven svingede 305 -> 105
  minutter paa under en time, fordi temperaturen dykkede 4 K, og loftet blev
  derfor kun 210 minutter. Derefter holdt klampen det nede tre gange:
  `braende;holdt;min=128;ville=160/205/235`. Nu saettes `share` til 0 i den
  koersel, hvor paafyldningen opdages (`braende;vaegt;share=0;grund=paafyldt`),
  saa tallet loeftes til varighedsuret - det ur, der beskriver, hvor meget
  braende der er tilbage. Maalt 5/12: et loft til `by`=309 ramte inden for +7 %,
  mens et loft til `proj`=210 ramte 30 % forkert.
- **Loftet maa ogsaa ske i selve opdagelses-koerslen.** `justFilled`-vinduet
  (20 min, 5.33) var for snaevert: 6/12 faldt opdagelsen sammen med den koersel,
  hvor loftet skulle ske. Derfor er `refilledNow` nu undtaget direkte, og
  vinduet bliver som reserve, hvis koerslen returnerer `unstable`/`learning`.
- **Et falsk paafyldningsfund loefter nu hoejere.** Foer gik et loft til
  `proj`, nu til varighedsuret (6/12: 443 mod 205). Gaten er uaendret (8 K,
  90 min inde, 20 min forsinkelse), men et falsk fund (fx 2/12 19.09 med
  10,2 K) holder tallet for hoejt i ca. 40 min. Det er den rigtige side at
  fejle paa - et for hoejt tal retter sig selv ned, et for lavt fryser - men
  graensen skal maales, foer den aendres.
- **`share` nulstilles ogsaa naar `measured` er NaN.** Lige efter en fyldning
  stiger temperaturen, saa `falling` er falsk og `measured` er NaN. Uden
  `share`=0 i den gren arvede naeste tjek 1,0, og kurven tog tallet tilbage;
  det blev fundet i gennemgangen foer commit.
- **Daempningen (12 % pr. tjek) er ikke aendret.** Simulering paa den ene fyring
  med komplet serie (5/12, 188 tjek) gav MAE 53 med daempning mod 54 uden: den
  flytter intet maalt. «Fald hoest 1x urtiden» var 26-77 minutter vaerre
  (MAE 79) og blev derfor ikke bygget.
- **8 K-graensen for paafyldning er uroert.** Der er ingen maaling af, hvor
  lille et rigtigt spring kan vaere paa et varmt fyr; 6/12 gav fyldningen kl.
  19.15 ingen stigning over svinget (amp 0,9-1,2) og blev derfor ikke set som
  paafyldning. Det skal maales, foer graensen aendres.

## 5.50 (bygget 6/12)

**Ankeret findes paa den hurtige stigning - og 5.48's anker rettes én gang.**

5.48's knæk-tilpasning landede 15.48.30 paa fyringen 6/12 (optaending
16.19.30), fordi vinduet kun gik 3,5 timer tilbage (et brud i serien kl. 13.00)
og pillefyrets drift blev taget med som en del af stigningen. Knækket er
forkastet.

`riseFromFast` finder i stedet den foerste tid, hvor den raa 15-minutters
stigning naar PELLET_RISE (0,4 K/min; pillefyret alene gav 0,09), og gaar et
halvt liv tilbage til det koldeste punkt og frem til det sidste punkt, der
ligger inden for 1 K af det. Soegningen starter efter den forrige udbraending
og hoejst seks timer foer krydsningen, saa halen af en gammel fyring ikke kan
vaelges. Maalt: 6/12 16.23.47 (+4,3 min), nattefyringen 5/12 +8,7 min - lidt
sent, aldrig for tidligt.

Engangs-rettelsen (`wood_anchor_550`) flytter en laas, der er under seks timer
gammel, naar det nye anker ligger 10-60 min senere. Den redder fyringen 6/12
(15.48.30 -> 16.23.47) og kan ikke roere et anker, 5.50 selv har sat. Slippet
og ankerlinjen skriver nu `hurtig=` i stedet for `knæk=`.

## 5.49 (bygget 6/12)

**Fyldningerne taeles af kurven - trykket skal ikke huskes.**

En optaending eller en paafyldning er en fyldning, og begge findes allerede
paa kurven (`learnHistory` og `braende;paafyldt`). `countFillAuto` tael-ler
dem i sine egne noegler (`wood_auto_at`, `wood_auto_day`, `wood_auto_year`),
saa den trykkede taelling staar urørt ved siden af og kan sammenlignes:
`dag;resume;...;fyld_i_dag=2;fyld_i_aar=9;auto_i_dag=2;auto_i_aar=8` og
`fyld;auto=1;grund=optaending;kl=...;dag=...;aar=...` pr. fyldning.

Der taeles kun fremad i tid, og kun fyldninger fra de sidste 24 timer -
en fyring, der bliver laert igen (ret), bliver ikke talt to gange, og
grafen maa ikke fylde historikken op bagefter. Taellingen rører hverken
anker, estimat, nedtaelling eller dom.

## 5.48 (bygget 6/12)

**Trykket paa «Fyld» maa ikke vaere ankeret - knapperne skal kunne fjernes.**

5.47 satte ankeret paa fyldmaerket, og det virkede, men det binder fyrlogikken
til en knap, der skal vaek. Ankeret findes nu i kurven: `kneeStart` finder
knækket, hvor haeldningen skifter fra doegnets drift til den stigning, baalet
giver (to-linjes tilpasning med faelles punkt og mindste kvadratfejl). Foer
knækket maa haeldningen ikke stige mere end 0,02 K/min, efter skal den vaere
mindst 0,10 K/min - pillefyret alene loeftede 6/12 kedlen 0,03 K/min.
Temperaturen ved knækket skal ligge under tom-graensen, og stigningen derefter
mindst 8 K.

Vinduet gaar fra den forrige udbraending og op til 12 timer tilbage, saa et
anker ogsaa kan saettes, naar fyringen er flere timer gammel. Prototypen paa loggen gav 6/12
16.11 mod optaendingen 16.19,5 (-8,5 min), stabilt fra en til tre timer inde;
nattefyringen 5/12 gav +8 til -5 min. Grundlaget er kun to fyringer med kendt
optaending, saa knækket skrives altid i loggen (`braende;anker;stigning=...;
knæk=...`, og `braende;anker;slip;...;knæk=...` ved et slip).

**I drift 6/12 kl. 17.35 landede knækket 15.48.30 mod optaendingen 16.19.30 —
31 minutter for tidligt.** Slippet virkede (`grund=udbraendt;fra=1796506280`),
men `outStart` fandt kun 3,5 timer tilbage (kl. 13.00), saa tilpasningen tog
pillefyrets langsomme drift med som en del af stigningen. Knækket er altsaa
ikke praecist nok alene, og fyringen kan ikke bruges som fyring 1 af 5.

`TimerStore.woodFillSince` er slettet. Resten af fyldtrykket er kun laering og
statistik (`woodFillNear`, `braende;laert;fyld=`, `dag;resume;fyld_i_*`), saa
knapperne kan fjernes uden at røre fyrlogikken.

## 5.47 (bygget 6/12)

**En gammel ankerlaas skal slippes, ogsaa naar fyret staar over graensen.**

Fyringen 6/12 (fyldt og taendt 16.19, set i drift fra 16.49) kunne ikke
maales: ankeret stod paa 5/12 kl. 22.31, atten timer for tidligt. 5.45 havde
gemt den forkerte laas kl. 16.43, og 5.46 stoppede kun med at saette nye
forkerte laase - den gamle blev aldrig sluppet, for slippet laa i grenen under
tom-graensen, og der kom temperaturen ikke ned igen i den fyring.

Nu slippes laasen ogsaa over graensen, naar den er over atten timer gammel,
eller naar temperaturen har ligget en time under graensen efter den (en
udbraending - optaendingens egen opvarmning varer tyve minutter). Slippet
skrives som `braende;anker;slip;grund=udbraendt;fra=;ude=;temp=`.

Ankeret sættes derefter paa fyldmaerket (`braende;anker;stigning=...;
grund=fyld`): et tryk paa «Fyld» efter den forrige udbraending er den eneste
praecise optaending, appen har. Uden et maerke bruges kurven som foer. Kurven
kan kun se en time tilbage, saa den peger paa vinduets kant, naar fyringen er
aeldre - 6/12 ville den have sat ankeret op mod en time for sent.

## 5.46 (bygget 6/12)

**Ankeret skal overleve, og det skal måles på de rå tal.**

Fyringen 6/12 (tændt 16.22, pillefyr 10 kW til 16.43) havde fire fejl:

1. Ankeret blev sat, men overskrevet: `riseStart` satte og låste et anker,
   og `burn_start`-blokken satte bagefter den forrige fyrings start ind igen,
   fordi låsen nu var sat. `freshAnchor` bærer nu ankeret forbi blokken.
2. `riseStart` tog det koldeste punkt i en time — midt i pillefyrets langsomme
   opvarmning (~16.00) i stedet for 16.30, hvor bålet tog over. Den målte
   hurtige start (5.43) har forrang.
3. `PELLET_RISE` blev målt på den udjævnde kurve, som hænger 12-15 min efter:
   den nåede 0,35 K/min, mens den rå stigning var 0,54-1,36. Grenen blev
   aldrig brugt (`braende;pille;hurtig` fandtes ikke). Nu måles der også rå.
4. 5.44's værn brugte et fast niveau (tom-grænsen minus 10). En kold kedel på
   45 grader ligger altid derunder, så en ægte målt start blev afvist. Nu
   afvises der først ved et fald på 5 K under temperaturen ved starten.

Dommen (`braende;dom`) tog de fem nyest gemte poster, og en rettelse flyttede
en gammel fyring forrest. Nu sorteres der på fyringens eget tidspunkt.
## 5.45 (bygget 6/12)

**Ankerlåsen må ikke låse den forrige fyrings start.**

5.26 spurgte, om hele den sidste halve time havde ligget under tom-grænsen
(`belowWindow`). Ved krydsningen har temperaturen netop været over, så svaret
var altid nej, og den gamle fyrings start blev låst som anker: 6/12 kl. 16.43
blev ankeret 5/12 kl. 22.31 — 18 timer 13 minutter for tidligt — på en fyring,
der blev tændt 16.22. Fyringen kunne derfor ikke måles.

Nu bruges `dipSince`: har temperaturen ligget under grænsen i mindst 10
minutter efter starten, er det ikke en fyring, der er i gang, og ankeret
sættes som normalt. En fyring, der virkelig kører (fx appen opdateret midt i
den), har ikke været under grænsen og bliver stadig låst.

## 5.44 (bygget 6/12)

**5.43 må ikke røre ankeret, når det kun er brændet, der varmer.**

Reglen om den hurtige stigning kunne bruge et gammelt tidspunkt. Kom pillefyrets
egen opvarmning af en kold kedel over 0,4 K/min, blev det gemt som en start, og
et brændefyr, der blev tændt senere samme eftermiddag, kunne få det tidspunkt som
anker i stedet for sin egen optænding.

Nu bruges tiden kun, hvis kedlen ikke har været under tom-grænsen minus 10 efter
den (`droppedBelow`). Et brændefyr, der tændes på en kold kedel, har altid været
der, og så bliver ankeret sat, som det plejer. Vinduet er samtidig strammet fra
180 til 120 minutter.

## 5.43 (bygget 6/12)

**Ankeret sættes, hvor det begynder at gå hurtigt — også mens pillefyret kører.**

Pillefyret starter ved 45 (setpunkt − `diff_under` 5) og stopper ved 60
(setpunkt + `diff_over` 10). Brænde-grænsen er også 60 (`woodEmptyTemp`), så et
brændefyr, der blev tændt, mens pillefyret kørte, blev først registreret ved
krydsningen — starten faldt sent, selv om stigningen viste, at begge fyr varmede.

Pillefyret alene løftede kedlen 0,15 K/min (7 kW, 14.00-14.20 6/12). Stiger
temperaturen hurtigere end 0,4 K/min, mens pillefyrets tilstand eller effekt
stadig siger pillefyr, er brændet også tændt. Appen gemmer det tidspunkt, hvor
den hurtige stigning begyndte (`wood_pellet_start`), skriver
`braende;pille;hurtig=..;start=..;temp=..;kw=..` og bruger tiden som anker, når
fyringen bliver bekræftet ved 60 — med `grund=pille_hurtig` i
`braende;anker;stigning`. Tiden ryddes ved slip og ved en fyring, der er forbi.

Reglen ændrer intet, når pillefyret kører alene: der skal mere end 0,4 K/min
til, før noget gemmes. 0,4 ligger bevidst under `RISE_LIMIT` (0,9), fordi
brændet kan tage over, mens pillefyret stadig varmer, og stigningen derfor er
svagere end ved en kold optænding.

## 5.42 (bygget 6/12)

**En fyring læres én gang — og med den start, der var låst.**

Fyringen 22.31-13.00 blev lært to gange: kl. 13.20 med start 23.36 (823 min)
og kl. 13.40 med start 22.21 (899 min). Den sidste overskrev den første, fordi
en ny måling måtte erstatte den gamle, blot varigheden var mere end 5 % + 15
min anderledes. `braende;dom` sprang fra `vaerst=61` til `vaerst=278`.

To rettelser. Læringen bruger nu `wood_rise_anchor` — den start, appen selv
låste under fyringen, og som brugeren kan rette — når den ligger højst 90
minutter før den udledte start. Og en fyring, der sluttede ved en rigtig
krydsning, må kun måles igen, hvis den gamle måling endte fladt (`near.flat`).
Den låste start skrives som `braende;laert;start;laast=..;udledt=..`.

Fyringen 22.31-13.00: vist bud 310 minutter, faktisk ca. 868. Fejlen ligger i
buddet, ikke i læringen — historikken har en fyring på 966 minutter, så 14
timer er normalt her.

## 5.41 (bygget 6/12)

**Låsen må ikke vokse på en næsten vandret kurve.**

`measured` er `(temperatur − 60) / fald`. Ved 71 grader og halvanden grad i
timen giver det syv timer; ved en fladere kurve sytten. Låsen voksede derfor
60 minutter ved hvert tjek (09.00-09.32: 656 → 716 → 776 → 836 → 896), og
klampen måtte holde igen hver gang — så nedtællingen frøs på 310, mens
fremskrivningen ville 430.

To grænser: fremskrivningen kappes ved 1,1 × den længste målte fyring
(`WoodModel.longest`), og låsen vokser kun, hvis kurven reelt falder (mindst
1 grad i timen). Kappen skrives som `braende;loft;fra=..;til=..`.

Det er en rettelse af kilden, ikke endnu et værn: klampen skulle ikke behøve at
holde 60 minutter hvert femte minut.

## 5.40 (bygget 6/12)

**Påfyldningsvinduet hører nu til én bestemt fyring.**

6/12 kl. 09.05 steg tallet 245 → 400 med `grund=paafyldt` uden en påfyldning:
5.37 havde sat tidsstemplet ved sit sidste tjek (08.47.36), og 5.39s tjek faldt
to minutter inde i det vindue, som den gamle version havde åbnet.

Første forsøg (`refillAt >= burnStart`) holdt ikke: fyringen startede 22.31 dagen
før, så det gamle tidsstempel lå *efter* starten og slap igennem. Nu gemmes
fyringen sammen med tidsstemplet (`wood_refill_burn`), og klampen kræver at
begge passer: mindre end tyve minutter siden **og** samme fyring.

Den tilladte stigning skrives med alderen (`;alder=..min`), så en falsk
påfyldning kan kendes med det samme.

## 5.39 (bygget 6/12)

**Antallet af målte optændinger er vist igen.**

`#woodCount` blev indsat i 5.13 som en pladsholder med en bindestreg og blev
aldrig fyldt - `burns`, `complete` og `learned` blev sendt fra Java, men ingen
læste dem. Nu står der «11 målte optændinger · 11 brændt ud · længden er ikke
lært endnu». Lært kræver 15 fyringer med udfald (`LEARN_COUNT`), og at den
lineære model vinder.

## 5.38 (bygget 6/12)

**Ret 5.33: påfyldningsvinduet stod åbent hele tiden.**

`setWoodRefillAt` blev kaldt på **hvert** tjek i stedet for kun, når der blev fyldt
på. Så var «lige fyldt på»-vinduet på tyve minutter altid åbent (tjek hvert femte
minut), og klampen kunne ikke holde noget: 6/12 kl. 08.31 steg tallet 196 → 284
(`braende;tal_op;grund=paafyldt`) uden at der var fyldt på — der var intet
temperatursving. Kaldet står nu inde i `refilled`-grenen.

Læren: et tidsstempel, der åbner en undtagelse, skal kun sættes dér, hvor
undtagelsen gælder — ellers gælder den altid.

## 5.37 (bygget 6/12)

**De gamle tryk foldes sammen til ét tal.**

5.36 ændrede formatet til `anker:minutter`. Rettelserne fra før stod som
enkelttryk (`-15,-15,15,…`), og summen af dem **er** facit for fyringen — frem og
tilbage ophæver hinanden. Ved første læsning lægges de derfor sammen til `0:55`,
så 6/12's 55 minutter bliver lært med det samme i stedet for at gå tabt.

## 5.36 (bygget 6/12)

**Lærdommen måles pr. fyring, og død kode er fjernet.**

- 6/12 blev starten rettet med ni tryk frem og tilbage. Facit var 55 minutter,
  men medianen af trykkene sagde 15. Nu gemmes **første anker minus den start, man
  endte med** (`wood_start_fixes` = `anker:minutter`), og de ti nyeste fyringer
  bruges. Gamle linjer uden anker ignoreres, så den forkerte 15 forsvinder af sig
  selv.
- Flere tryk i samme fyring overskriver samme linje (`wood_fix_last` holder styr
  på, hvad vi selv skrev).
- Loggen skriver `;min=<dette tryk>;net=<facit>;laert=<median>`.
- Fjernet som død kode: `AlarmScheduler.cancelSafety`, `peakIndex(double[])`,
  `wood_burns`/`wood_complete` i status, to gamle swing-nøgler og den dobbelte
  javadoc over `anchorIndex`. `.card-title` og `aria-label="Fyld Fyldt"` bliver:
  det første bruges i `querySelector`, det andet er en rigtig tilgængelighedsetiket.

## 5.35 (bygget 6/12)

**Ret 5.34: scriptet kunne ikke parses, saa appen hentede ingen data.**

5.34 fjernede knapperne, men lod fem linjer stå fra den gamle lytter
(`setError(null); … });` og en løs `}`). Hele scriptblokken fejlede ved
indlæsning — og så virkede hverken datahentning eller husk-af-kort.

**Regel herfra:** efter enhver ændring i `index.html` skal scriptblokken
parses, før APK'en bygges: udtræk indholdet mellem `<script>` og `</script>` til
en .js-fil og kør `bun build` på den. Et `Unexpected }` eller `Expected ")"`
betyder, at siden ikke kører — uanset hvor pænt APK'en blev bygget.

## 5.34 (bygget 6/12)

**Start rettes ved at skrive klokkeslættet.**

- Knapperne (−15/−5/+5/+15) er væk. I stedet står der et tidsfelt og «Gem»:
  man skriver fx 22.30 og trykker Gem.
- Java lægger klokkeslættet på den dag, fyringen startede. Ligger det mere end
  tolv timer væk, hører det til dagen før eller efter, så en fyring over midnat
  også kan rettes (`atOnDay`).
- Feltet skrives ikke over, mens der tastes.
- Lærdommen er den samme: hver rettelse gemmes, og medianen flytter de næste
  ankere.

## 5.33 (bygget 6/12)

**Påfyldning er godkendt som den ene stigning.**

Thomas: «Efter en påfyldning må tallet gerne stige. Derefter må det kun falde
igen, indtil næste påfyldning sker.»

- Stigningen var kun tilladt på det ene tjek, hvor påfyldningen blev opdaget. Faldt
  det nye tal først et tjek senere, blev den kvalt. Nu åbner påfyldningen et vindue
  på tyve minutter (`wood_refill_at`), hvor tallet må stige; derefter er der lukket
  igen, indtil den næste påfyldning.
- Vinduet regnes fra, når påfyldningen opdages — ikke fra mærket, som kan være sat
  et halvt døgn før.

## 5.32 (bygget 6/12)

**«Ret start» — og appen lærer af rettelsen.**

Ankeret sættes, når temperaturen begynder at stige, og det er pr. definition
senere end optændingen: natten til 6/12 blev fyret tændt 22.30, men ankeret faldt
23.26 — 56 minutter for sent.

- I kortet står nu «Start 23.26» med −15/−5/+5/+15, mens fyringen brænder. Et tryk
  flytter `burn_start`, ankerlåsen og estimatet med det samme (`WoodStart.shift`).
- Hver rettelse gemmes i `wood_start_fixes` som «hvor mange minutter appen var for
  sen». De ti nyeste bruges; deres median flytter de næste ankere, så starten
  havner, hvor Thomas vil have den, uden at han skal rette hver gang
  (`braende;anker;stigning=…;ret=56`).
- Rettelsen er pr. fyring; lærdommen er fælles. Flytter man den samme vej hver
  gang, bliver ankeret sat der af sig selv — og retter man den tilbage, trækker
  medianen den samme vej igen.
- `braende;total;fra=…;til=…;maal=…` logges nu, når låsen vokser (det var den ene
  ændring af tallet, der ikke stod i loggen).

## 5.31 (bygget 6/12)

**«Brændet er brugt» må ikke stå ved siden af et højt tal.**

- `usedUp` læste både det viste tal og `byDuration` (`total − elapsed`). Den
  anden kan løbe ud, mens klampen holder tallet højt, og så stod der «brændet er
  brugt» ved siden af «brugt om 400 min». Nu følger den kun det viste tal.
- 5.29-kommentaren om `held` var havnet over et-minuts-gulvet; den står nu ved
  flaget igen, og `held = true;` sættes ét sted i stedet for i begge grene.

## 5.30 (bygget 6/12)

**Det døde loft fjernet, og nul-hullet lukket.**

- `braende;loft` og op-halvdelen af `braende;daempet` satte tallet op, og klampen
  satte det straks tilbage: 31 loft-linjer og 29 dæmpet-linjer i døgnet beskrev
  et tal, ingen så. De er slettet; dæmpningen tager nu kun fald (som før).
- Et tal mellem 0 og 1 minut blev rundet til 0, og så var der ingen bund at
  holde igen med. Nu er minimum 1 minut.
- Stigningen ved påfyldning skrives som `braende;tal_op;fra=…;til=…;grund=paafyldt`,
  så den ikke blandes sammen med `braende;paafyldt;for=…;top=…`.
- Den tæller også som et spring for konfidensen (`held`).

## 5.29 (bygget 6/12)

**Et holdt tal er ikke et roligt tal.**

Naar klampen holder tallet nede, stod `steady` stadig paa 1, fordi historikken
ikke flyttede sig - og saa blev konfidensen «sikkert» selvopfyldende. Nu saetter
klampen et `held`-flag, og `steady` er 0, naar den har bidt i dette tjek.
`hist` gemmer fortsat det viste tal, saa kurven kan ikke stige.

## 5.28 (bygget 6/12)

**Klampen gjort tæt.**

- `wasShown >= 5` blev `wasShown > 0`: når tallet stod på 1–4 min, var klampen
  slået fra, og næste tjek kunne vise 300. Det var netop fyret, der vender, når
  tallet er næsten nul.
- Den gælder nu også et foreløbigt bud (det gemmes stadig ikke som `bud`).
- `braende;holdt` skriver `;start=`, så linjen kan knyttes til fyringen.
- En påfyldning skrives som `braende;tal_op;fra=…;til=…;grund=paafyldt` (hed
  `braende;paafyldt;min_fra=…` i 5.28–5.29): den ene stigning, der er tilbage,
  og den er altid logget.
- Der skrives kun til prefs, når tallet ændrer sig.

## 5.27 (bygget 6/12)

**Nedtællingen kan ikke længere stige — kun falde.**

Thomas' regel: tallet skal være live og svare på, hvor tæt brændet er på at
slippe op. Det må derfor gerne falde midt i en fyring, men det må ikke stige.

Før kunne det stige seks steder: påfyldning, vækst i låsen op til +60 min pr.
tjek, `braende;loft`, `braende;daempet`, `braende;share` og et foreløbigt bud —
de sidste to uden en linje i loggen. Målt 5/12–6/12 gik tallet op 55 gange i
døgnet.

Nu ligger klampen lige før `out.put("min", …)`: den viste værdi gemmes pr.
fyring (`wood_min_burn`/`wood_min_value`), og en ny beregning må ikke ligge over
den. Klampen skriver `braende;holdt;min=…;ville=…`, så enhver undertrykt
stigning kan ses i loggen bagefter.

- Undtagelse: når der fyldes på (`braende;paafyldt`), må tallet stige — der er
  kommet mere brænde i, og ellers ville nedtællingen gå i nul, mens fyret stadig
  brændte. En ny fyring (nyt anker) giver også et nyt tal.
- Et foreløbigt bud gemmes nu også som klampens bund (5.28). Det låser derfor
  fyringen, hvis det er for lavt — prisen for at tallet aldrig må stige.
- Skal bekræftes ved næste fyring: `braende;holdt` må kun optræde, når kurven
  faktisk ville have hævet tallet, og `braende;dom` skal stadig kunne måles.

## 5.26 (bygget 6/12)

**To fejl i 5.25's egen ankerlås, fundet ved gennemlæsning samme dag.**

- Overtagelses-blokken (en fyring, der allerede brænder ved opdateringen) så
  kun på `burn_start` i det gemte estimat og på alderen. `keepState` bevarer
  `burn_start` efter en afsluttet fyring, så en ny optænding kunne låse den
  **gamle** fyrings start. Nu kræves også, at temperaturen ikke har været under
  grænsen i de sidste 30 minutter (`belowWindow`) — så er fyringen i gang, og
  starten er dens egen.
- Når `estimate` smider en fyring, der har kørt alt for længe (`burnStart = 0`),
  blev låsen stående. Nu slippes den samme sted, så «ét anker pr. fyring» også
  holder ad den vej.
- Ankerreglen er ellers uændret: ét anker pr. fyring, og det sættes i starten.
- Referencen for fyringen natten til 6/12: tændt **22.30** (Thomas), appens
  anker stod 23.26 — 56 minutter for sent.

## 5.25 (bygget 6/12)

**Ankeret sættes nu ÉN gang pr. fyring — og det er i starten.**

Natten til 6/12 blev samme fyring «startet» ni gange: `braende;start` kl.
23.43, 00.02, 00.07, 00.12, 00.17, 00.22, 00.27, 00.32 og 00.37 — ankeret gik
fra 22.38 til 23.26, mens temperaturen lå på 66–74 °C og faldt. Thomas havde
tændt 22.30 og intet fyret siden.

Hvorfor 5.20 ikke kunne holde det fast:

- `dippedSince` talte **det kolde stykke før optændingen** som dykket. Ankeret
  blev sat 23.11 ved 56,6 °C, og fra det øjeblik og op til krydsningen 23.26 lå
  temperaturen under 60 °C i 48 minutter — så `dipSince(...) >= 10` var sandt.
  Summen bliver aldrig mindre, så betingelsen blev ved med at være sand.
- `armed` blev også ved med at være sand: `lastUp > earlierStart` (krydsningen
  23.26 ligger efter ankeret 22.38) ændrer sig ikke.
- Til sidst gled `riseStart`s koldeste punkt i den sidste time fremad, fordi det
  gamle minimum forlod vinduet. Så kom der et nyt, senere anker hvert femte
  minut, og 00.37 greb `spring`-reglen ind og landede på 23.26.

Reglen nu: `TimerStore.woodAnchorBurn` gemmer det anker, der er låst for den
fyring, der er i gang. Begge ankerveje (`grund=stigning` og `spring`) kræver, at
låsen er 0, og de låser i samme øjeblik, de sætter ankeret. Låsen slippes kun,
når temperaturen har været **over** grænsen efter ankeret og derefter har ligget
**under** den i 30 minutter (`belowWindow`) — eller efter 18 timer
(`braende;anker;slip;efter=`).

- Ankerlinjen har fået `;laast=1`.
- En fyring, der allerede brænder ved opdateringen, får sit anker låst med det
  samme, hvis det er over to timer gammelt (`braende;anker;laast;fra=`) — så
  gælder reglen også for den fyring, der er i gang.
- Sikringstesten er bestået (hvert femte minut 23.53–03.08 uden hul), så
  `SAFETY_MINUTES` er tilbage på 30 og `SAFETY_TEST` på false.
- Skal bekræftes ved næste fyring: der må kun komme **én** `braende;anker`-linje
  pr. fyring, og `braende;start` må ikke gentages, mens temperaturen er over
  grænsen.

## 5.24 (bygget 5/12)

**Forbruget vises nu pr. dag og pr. uge**, ikke kun pr. år. Tallene fandtes
allerede — `wood_fills_day` er talt pr. dato siden 5.13 — så det er kun visning:
`I dag`, `Sidste 7 dage` og derefter år for år, alle med samme skrivemåde
`N fyldninger · X rm` via `fillText`.

- `wood_fills_today` = `woodFillsDay(dayText(now))`
- `wood_fills_week` = sum af de sidste syv dage inkl. i dag
- Ugen er **rullende syv dage**, ikke kalenderuge. Et forbrug er lettere at læse
  som «de sidste syv dage» end som en uge, der lige er startet. Skal det være
  kalenderuge (mandag-søndag), er det kun de linjer i `MainActivity`, der skal
  skiftes.

## 5.23 (bygget 5/12)

**Hjælpeteksten sagde stadig 0,9.** 5.18 satte `FILL_SHARE` til 0,8, men
forklaringen i kortet «Brændeforbrug» er skrevet i hånden og blev ikke rettet. Så
skærmen regnede med 0,8 og forklarede 0,9 — 114 L × 0,8 = 0,0912 rm — og det får
et rigtigt tal til at se forkert ud. Teksten siger nu 0,8.

- Rummeter vises med **tre cifre under 1** (0,091) og to derover (1,09), så én
  fyldning ikke bliver rundet til 0,09.
- «1 fyldning», ikke «1 fyldninger».

Læren er den samme som i 5.20: en konstant, der står to steder, er en fejl der
venter. Konstanten står i `WoodVolume.FILL_SHARE` — teksten i `index.html`
henviser til den og skal rettes med.

## 5.22 (bygget 5/12) — TESTUDGAVE

**Sikringsalarmen skal afprøves.** Den bliver planlagt otte gange i døgnet, men
har aldrig ringet (`tjek;sikring=1` findes ikke i loggen), fordi det normale tjek
altid kom først. Den er appens livline, hvis kæden knækker — og en livline, der
aldrig er prøvet, er ingen livline.

- `SAFETY_MINUTES = 5` og `SAFETY_TEST = true`: den normale kæde holdes på 60
  minutter, så det er sikringen, der vælter den. Ellers ville sikringen blot
  blive planlagt 5 minutter frem ved hvert normalt tjek og aldrig nå at ringe.
- Testen er bestået, når `tjek;sikring=1` står i loggen med jævne mellemrum.
- **Bagefter:** `SAFETY_MINUTES = 30` og `SAFETY_TEST = false` (5.23).
- Under testen måler appen hvert 5. minut via sikringsvejen i stedet for den
  normale kæde. Det er de samme målinger, blot en anden vækkeur-vej.

Tre ting mere i samme udgave:

1. **`braende;dom;antal=5;median=…;vaerst=…;graense=15`** — appen måler nu selv
   kriteriet på de fem nyeste fyringer med et bud. `braende;laert;…` har også
   fået `;fejl=` pr. fyring (positiv = fyringen varede længere end buddet).
2. **Ankerlinjen skrives kun, når ankeret flytter sig.** Før blev den skrevet ved
   hvert tjek, så længe temperaturen lå inden for 2 K af grænsen (5/12: 23.11,
   23.23, 23.26, 23.28 — samme værdi hver gang).
3. **Ankeret vælges nu på den rå kurve** inden for tyve minutter af det udjævnede
   minimum, så de ~10 minutters efterslæb forsvinder (5/12: 22.36 mod 22.25).
   Vinduet holder pumpens sving væk fra resten af timen.

## 5.21 (bygget 5/12)

**Notifikationen sagde "Log sendt", ogsaa naar det var temperaturen.** 5/12 kl.
23.27 slog temperaturreglen til (`temp=62;over=60`) og sendte loggen — men
beskeden hed "Log sendt" i titlen, og så lignede det en logfil-besked i stedet
for en advarsel om kedlen. `autoSend` tager nu titlen med:

- Temperatur: titel «Temperaturen er 62 grader», tekst «Over graensen 60 —
  loggen er sendt.»
- Ingen målinger: titel «Ingen maalinger».
- Udfald: titel «Log sendt» (uændret).

## 5.20 (bygget 5/12)

**5.19 virkede ikke, fordi ankerblokken lå efter returen ved 60 °C.** Hele
ankerkoden (`candidate`, `dipped`, `burnStart`, `braende;anker`) ligger efter
`if (current <= threshold) return reason(out, "below")`. Derfor kunne reglen om
at sætte ankeret under grænsen **aldrig** køre — loggen fra 23.06 viste 5.19 på
telefonen, 54,4 °C, pillefyret stoppet, og ingen ankerlinje.

Læren: en regel, der skal gælde *under* en tidlig retur, skal stå **før** den.
Det blev ikke fanget af build (koden kompilerede fint) — kun af loggen.

- Ankeret sættes nu før returen: `riseStart` (koldeste punkt i den sidste time,
  mindst 1 K rejsning) bliver `burn_start`, og `out` gemmes af kalderen.
- `armed`-værnet (`TimerStore.woodRiseAnchor`): ankeret må kun flyttes, når den
  fyring, der står i estimatet, er forbi — enten er starten ikke sat af denne
  regel, eller også er den krydset og slukket siden (`lastUp > earlierStart`).
  Uden det ville en påfyldning midt i en fyring flytte starten (fejlen 2/12) og
  det koldeste punkt ville vandre med vinduet.
- `dippedSince`: temperaturen skal have været nede ved tom-grænsen siden den
  gamle start, ellers er det ikke en ny optænding.
- Linjen skriver `;foer=` med den start, der blev erstattet.

## 5.19 (bygget 5/12)

**Ankeret sættes nu ud fra pillefyrets fravær — ikke ud fra en stigningstærskel.**
Thomas' regel: pillefyret er den eneste anden varmekilde på den målte kedel.
Kører det ikke, og stiger temperaturen, er det brændefyret — og så er der en ny
fyring, uanset om kurven er over tom-grænsen endnu.

- `woodRiseOnly = !pelletEffect && recentRise > WOOD_RISE` (**0,05 K/min**). Den
  er med i `looksLikePellet`, så et langsomt fyr ikke længere bliver kaldt
  «pillefyr» i 15 minutter, før det krydser 60.
- `riseStart(times, smooth)`: det koldeste punkt i den sidste time, og der skal
  være rejst mindst 1 K. Det er ankeret, og loggen skriver
  `grund=stigning`. Det slår `pille_top` og `spring`, når det ligger senere.
- `RISE_LIMIT` (0,9 K/min) står **urørt**: den bruges stadig til spring og til
  `braende;venter` under pillefyrets drift. Målt: 0,33 K/min 5/12, 0,88 K/min
  4/12 — begge under grænsen, og det var derfor ankeret faldt ved krydsningen.

## 5.18 (bygget 5/12)

**Fyldningsgraden er 0,8, ikke 0,9.** Billedet af det fyldte 114-liters kammer
5/12 viste store luftlommer mellem stykkerne og en ujævn top, så 0,9 gjorde
årstallet for højt. Rummeter pr. fyldning er nu 114 ÷ 1000 × 0,8 = **0,091**.
Tallet står ét sted (`WoodVolume.FILL_SHARE`) og ganges på ved visning.

**Hvorfor ankeret kommer sent — målt, ikke gættet.** 5/12 steg kedlen 37,7 →
44,2 °C på tyve minutter, ca. **0,33 K/min**, og appen kaldte det stadig
«pellet»: `RISE_LIMIT` er **0,9 K/min**, og under den er et fyr med små udsving
ikke et brændefyr i estimatets øjne. 4/12 målte 0,88 — også under grænsen.
Derfor bliver fyringen først oprettet ved krydsningen af 60 °C.

Dertil: så længe krydsningen ikke er sket, er `rawUp` (sidste krydsning op over
grænsen) den **forrige** fyrings, og `next = max(candidate, rawUp)` holder
derfor starten fast på den gamle.

Næste skridt (5.19) er to ting, som skal besluttes **uden for** en igangværende
måling: (a) sænk `RISE_LIMIT` mod de målte 0,3 K/min, og (b) brug stigningen
selv — ikke `rawUp` — når kurven endnu er under grænsen.

## 5.17 (bygget 5/12)

Teksten for `rise` sagde «der er noget andet, der varmer kedlen». Det er
brændefyret — og der er ingen anden varmekilde på den målte kedel, når
pillefyret ikke kører. Den siger nu: «Temperaturen stiger, fordi brændefyret
varmer kedlen — så starter pillefyret ikke lige nu.» Kun teksten er ændret;
`rise`-reglen og loglinjen er de samme.

## 5.16 (bygget 5/12)

**Pillefyr-linjen lovede en start, mens kedlen allerede steg.** 5/12 stod der
"Pillefyret starter om ca. 3 t 26 min — kl. 02.10 (ved 25 °C)", mens
temperaturen gik 37,7 → 38,8 på otte minutter. Årsagen er fittet: det regner på
60 minutters nedkøling, og efter et langt fald peger det nedad længe efter, at
temperaturen er vendt.

- Der regnes nu på de sidste tyve minutter **først**. Stiger temperaturen mere
  end **0,15 K/min** dér, vises ingen nedtælling, men `reason=rise`:
  «Temperaturen stiger, så pillefyret starter ikke lige nu — der er noget andet,
  der varmer kedlen.» Pumpens sving er ca. 0,015 K/min og et nyttændt fyr ca.
  0,5 K/min, så grænsen kan skelne dem.
- `rise=` (K/time) skrives i pille-estimatet, så grunden kan ses.

To ting mere, som ikke rører fyringens måling:

1. **`stigning25=`** i `braende`: den korte hældning (25 min) ved siden af
   `trend` (120 min), så en stigning ikke bliver læst som fortsat fald.
2. **`fyld_daekning=9/10`** i `dag;resume`: hvor mange af de seneste ti
   fyringer der har et fyldmærke. Det er tallet, der afgør, om fyldknapperne kan
   fjernes — og om et tryk bliver tabt.

## 5.15 (bygget 5/12)

**En temperaturregel i påmindelsesfilen.** Filen kan nu have sin egen blok ved
siden af udfaldsreglen, så begge virker samtidig:

    "temperatur": {"over": 60, "send": true, "tekst": "..."}

- Beskeden kommer, når den målte kedeltemperatur går over grænsen — og kun hvis
  målingen er højst 30 minutter gammel. Ellers kunne et gammelt tal udløse den.
- Én gang pr. dag pr. grænse (`temperatur-60-<dato>`, gemt i
  `log_reminder_temp`), så et fyr, der svinger omkring grænsen, ikke giver
  besked ved hvert tjek.
- Med `send: true` sendes loggen med det samme, og der vises «Log sendt» — så
  loggen er på GitHub uden at nogen skal trykke.
- Reglen rører ikke udfaldsreglen: `naar`, `efter` og `minutter` gælder som
  før. Filen kan altså både sende ved 60 grader og 15 minutter efter udfaldet.
- Log: `paamindelse;temperatur;id=;temp=;over=` (eller `;vist;` hvis der
  ikke blev sendt).

Filen står nu med `over: 60` og `send: true`, mens udfaldsreglen er urørt.

## 5.14 (bygget 5/12)

De fem punkter, der ventede på at se 5.13, plus batteristatus i log og UI.

1. **Ankeret kan ligge ved pillefyrets effekttop.** Pillefyrets største effekt
   gemmes med sit tidspunkt (`pellet_top_at`, `pellet_top_kw`). Findes der
   intet spring, og ligger toppen efter en eventuel påfyldning og højst 180 min
   før krydsningen, bruges den som anker. Log:
   `braende;anker;…;grund=pille_top|spring;pille_top=`. Grunden: 4/12 steg
   fyret 0,88 K/min mod grænsen 0,9, og ankeret faldt 53 min for sent.
2. **Et fyld-tryk uden forbindelse går i kø** (localStorage, højst 5) og prøves
   igen ved næste 30-sekundstjek. Mærket gemmes med tryktiden, så det stadig
   rammer den rigtige fyring.
3. **Præcise alarmer.** `scheduleWood` bruger `setExactAndAllowWhileIdle` og
   falder tilbage til den upræcise, hvis tilladelsen mangler.
4. **Kæden kan ikke dø.** (a) næste alarm planlægges før netværkskaldet og igen
   i `finally`; (b) en sikringsalarm 30 min ude på sit eget request code
   (4719) rejser kæden, hvis den planlagte bliver spist, og genarmes også i
   `onResume`; (c) tavshedsadvarslen (`stille`) skrives nu kun af
   sikringsalarmen — ellers afhang den af den kæde, den skal overvåge.
   Log: `braende;naeste;min=;sikring=30;exact=ja` og `tjek;sikring=1`.
5. **Nedtællingens loft følger låsen.** Loftet er det højeste af det viste tal
   og `total - burn`. 5/12 stod `min` stille på 244, sprang til 480, og
   fyringen sluttede med 128 min tilbage, selv om låsen sagde 1041. Log:
   `braende;loft;min=;ny=;laas=`.
6. **Batteristatus.** Én gang pr. version:
   `batteri;undtaget=;fabrikant=;model=;sdk=;stromspare=;alarmer=`. Status har
   desuden `battery_exempt`, `battery_manufacturer`, `battery_model`,
   `battery_sdk` og `battery_power_save`, og appen viser linjen
   «Batteri: undtaget · Samsung SM-… · SDK 34». Producentens egen styring
   (Samsung, Xiaomi, Huawei) er **ikke** dækket af Androids undtagelse.

Ved næste optænding: `braende;anker;…;grund=` skal vise `pille_top` eller
`spring` med en `valgt=` ved det tidspunkt, ilden blev tændt, og
`braende;laert;…;anker=` omkring 67.

## 5.13 (bygget 5/12)

Tolv punkter, der ikke rører det, der måles på: **ankeret**, **kadencen**,
**nedtællingen** og **fyld-trykket**. De seks, der gør, venter til 5.14 —
ankeret ved pillefyrets effekttop (4), afventende fyld-tryk (6), præcise
alarmer (11), kædens sikring (15a-c) og nedtællingens loft (16).

1. **Optælling i Brændefyr-kortet.** `wood_burns` og `wood_complete` i
   config; kortet viser, hvor mange fyringer der er målt, og hvor mange der er
   komplette.
2. **`pille`-linjen hvert kvarter, mens pillefyret kører.** Grunden skiftede
   sjældent, så en drift på flere timer kunne se ud som stilhed. Grænsen er
   15 min, når `pelletRunAt > 0`, og ellers 10 min som før.
3. **`derefter` i påmindelsesfilen skrives med** i
   `paamindelse;laest;…;derefter=`. Feltet ændrer ingen adfærd endnu — men en
   fil, der holder igen, kan ses i loggen i stedet for at gættes.
5. **`pille;noegler` og `pille;anlaeg`** én gang pr. version: fyrets feltnavne
   plus `diff_under` og `diff_over` læst med `Stoker.settingValue`. Kun
   telefonen kan hente dem.
7. **`braende;gemt;antal=;liste=`** skrives, når historikken ændrer sig, med
   hele listen som `start=minutter`.
8. **Dagsresumé** ved første tjek efter midnat, for dagen der gik:
   `dag;resume;dato=;maalte_i_dag=;fyld_i_dag=;fyld_i_aar=;rm_i_aar=;kammer=`.
9. **Kortet «Brændeforbrug»** med brændkammerets tre indvendige mål i cm,
   fyldninger pr. år (højst ti år) og rummeter regnet **ved visning**:
   liter ÷ 1000 × 0,9. Fyldningen tælles på trykket på fyldknappen
   (`wood_fills_year`, `wood_fills_day`) og skrives som `braende;kammer`.
10. **Generisk indstillingslog.** `indstilling;<nøgle>=<fra>→<til>` for enhver
    ændring i SharedPreferences. Standarden er at blive logget; hemmeligheder
    og maskintilstand er undtaget, og en ny nøgle skrives som `(ny)`.
12. **`hopper=` med på `baggrund`-linjen**, så forbruget kan ses ved hvert
    tjek.
13. Batteriknappen og `battery_ok` fandtes allerede i 5.12 — ingen ændring.
14. **UI hvert 30. sekund** i stedet for hvert 5. minut, mens appen er åben.
17. **En besked, der ikke må vises, skrives i loggen**
    (`besked;nej;grund=tilladelse`), så «der kom ingen besked» kan forklares i
    stedet for at gættes.

Målt i 5.13's log: `besked;fyrtimer-braende;Log sendt` kom 21:14:31, 83 s efter
auto-afsendelsen var sat til (20:58:28 + 15 min). Beskeden virkede altså — den
kom bare sent, fordi kæden blev samlet op af Doze. Det er punkt 11/15, som
venter.

## 5.12 (bygget 5/12)

Ankeret skal ligge ved **optændingen**, ikke ved den krydsning, hvor
temperaturen nåede tom-grænsen.

- Målt 4/12: fyret blev tændt kl. 13.07, men hele optændingen steg med højst
  **0,88 K/min** — aldrig over grænsen 0,9, som `jumpStart` krævede. Der blev
  derfor intet spring fundet, og ankeret faldt ved krydsningen kl. 13.59.
- Den **gemte** fyring var værre: `learnHistory` tog den udjævnede kurves
  krydsning, altså 14.16 — 69 minutter inde i fyringen. Fyringen blev gemt som
  695 min i stedet for ca. 764, og det var det tal, modellen lærte af. Appens
  bud var 801, altså kun 5 % for højt: det var **målingen**, der var gal.
- `jumpStart` er delt i `anchorIndex(times, values, up, threshold)` (indeks) og
  en tynd `jumpStart` (tid). Uden et spring bruges `coldStart(...)`: det nyeste
  af de koldeste punkter op til 180 min før krydsningen, kræver under
  `threshold - 10` og mindst 8 K stigning. Ingen nye tal — begge grænser
  fandtes i forvejen.
- `learnHistory` bruger nu samme anker, så estimat og gemt fyring ikke længere
  kan pege på hvert sit tidspunkt. `braende;laert` har fået `;anker=` (minutter
  fra optænding til krydsning).
- Skal bekræftes ved næste fyring: `braende;anker;…;valgt=` skal ligge ved det
  tidspunkt, ilden blev tændt, og `braende;laert;…;anker=` skal vise ~67.
- Fyringen 4/12 ligger stadig i historikken til ca. 13.07 den 5/12. Når den
  måles igen med det nye anker, retter den sig selv til ca. 764 min.

## 5.11 (bygget 4/12)

5.10 blev bygget paa tre tal, der var gaettet, ikke maalt. De er rettet her,
foer nogen version blev installeret:

- **Ankerets tilbageloeb kraever et koldt fyr** (`threshold - 10`), saa det
  ikke gaar tilbage gennem en paafyldning paa et fyr, der braender.
- **Det foerste bud laases**, naar det bygger paa fyringen selv (10 minutter
  inde). 5.10 havde en procentgraense paa 15 %, som ikke var maalt.
- **Paafyldning kraever 90 minutter**, men temperaturen er tilbage paa 8 K.
  5.10 haevede den til 10 K efter én falsk maaling - og 10,2 K var netop den
  falske, saa en rigtig paafyldning paa et varmt fyr kunne blive kastet væk.
- **`braende;anker` skrives** med stigning, krydsning og valgt tidspunkt, saa
  ankeret kan efterproeves mod den virkelige optaending.

## 5.10 (bygget 4/12 - aldrig installeret)

- **Ankeret ligger ved optaendingen.** Der vaelges nu den tidlige af
  stigningen og krydsningen (hoejst 2 timer fra hinanden), og ankeret gaaes
  tilbage til det koldeste punkt op til halvanden time foer stigningen.
  4/12: taendt 13.09, anker 13.59 - halvtreds minutter inde i fyringen.
- **Den foerste time er stabil.** Laengden regnes ud fra de aeldre fyringer,
  maa flytte sig hoejst 15 % pr. tjek og laegges fast efter tyve minutter.
- **Ét ur.** "Tomt" afgoeres nu af samme tal som nedtaellingen
  (`by`), ikke af `total`, der var 45 minutter foran 4/12.
- **Paafyldning kraever 90 minutter og 10 K.** Optaendingen blev 4/12 laest
  som paafyldning, fordi reglen ikke skelnede mellem at varme op og fylde paa.

## 5.09 (bygget 4/12)

- **Versionen melder sig, naar appen aabnes.** `MainActivity.onCreate` kalder
  `Diag.logVersionOnce` og `LogReminder.announceVersion` i en egen traad, saa
  en opdatering kan ses fra GitHub i det oejeblik appen aabnes - ikke foerst
  ved naeste baggrundstjek. Der sendes stadig kun én gang pr. version, og et
  forsoeg uden net proeves igen ved naeste aabning eller tjek.

## 5.08 (bygget 4/12)

- **En ny version melder sig selv.** Det foerste tjek efter en installation
  skriver versionslinjen og sender loggen én gang (`app;sendt;version=…`).
  Fejler det, proeves der igen ved naeste tjek.
- **Baandet er klippet.** Den oevre graense bindes til 1,3 gange den laengste
  fyring, der er maalt, og den nedre maa ikke ligge over buddet selv. Foer
  kunne et bud paa 650 minutter faa en oevre graense paa 27 timer.
- Udsat til 5.09, fordi det roerer maalingen: anker ved optaendingen,
  frysning af vist bud, aeldre gennemsnit i den foerste time, ét ur i stedet
  for to (`total` og `min` er uenige med 7 %), strammere paafyldningsregel i
  optaendingsfasen, omdoebning af `fill_at`, log-komprimering og fyldmodellen
  (alle 9 gemte fyringer har et fyldmaerke).

## 5.07 (bygget 4/12)

- **Paamindelsesfilen kan undvaere `id`.** Uden id laves noeglen af fyringens
  slutning (`udfald-<tid>`), saa filen gaelder én gang pr. fyring og kan ligge
  permanent i repoet. Staar der et id i filen, vinder det.
- **`stille`-regel:** `{"stille":{"minutter":180,"send":true}}` giver en besked,
  naar appen ikke har maalt i tre timer. Det er den eneste maade, tavshed kan
  ses paa - ellers ligner en doed forbindelse en stille nat.
- **Versionslinje:** det foerste tjek efter en ny version skriver
  `app;version=5.07;kode=147;burns=…;fyld=…`, saa "kom den nye version paa
  telefonen?" kan laeses i loggen.
- Udsat til 5.08, fordi de roerer maalingen: anker ved optaendingen i stedet
  for ved 60 grader, frysning af det viste bud inde i baandet, klippet baand
  med aeldre gennemsnit den foerste time, og fyldmodellen.

## 5.06 (bygget 4/12)

Fyringen går typisk ud om natten, og der bliver ikke sendt en log kl. 05.55 af
sig selv. Med `"send": true` i `logs/paamindelse.json` sender appen nu loggen
selv, når påmindelsen er due — med det samme token og den samme
`GitHubLog.send` som knappen «Send log til GitHub», inkl. 409-forsøget hvis
filen er ændret i mellemtiden.

Rækkefølgen er:

1. Hentes filen og er tiden inde, sendes loggen. Virker det, står der
   `paamindelse;sendt;id=;linjer=`, og der vises en kort besked «Log sendt».
2. Findes intet token (`grund=token`) eller svarer GitHub nej (`fejl=`),
   vises den almindelige besked om selv at sende loggen. Loggen mangler altså
   ikke bare i tavshed.

Feltet er valgfrit; uden det opfører 5.05 sig som før. Ingen ændring i
`WoodFire`, `WoodModel`, dæmpningen eller målingen af fyringen.

## 5.05 (bygget 4/12)

Tre huller i påmindelsen fra 5.04 er lukket:

1. **Kvittering for læsning.** Når appen henter et nyt id, skriver den
   `paamindelse;laest;id=;naar=;efter=;minutter=` én gang. Før kunne «der kom
   ingen besked» og «filen blev aldrig hentet» ikke ses fra hinanden i loggen.
2. **Vinduet er 72 timer** i stedet for 18. En telefon, der er offline et døgn
   efter udfaldet, får stadig beskeden — den kommer bare bagefter.
3. **Eget notifikations-id** (`REMINDER_ID = 4724`). Før delte påmindelsen id med
   «brændet er snart brugt», så den ene erstattede den anden i skuffen.

Forsinkelsen kan stadig ikke give en forkert besked: alt er absolutte
tidspunkter, og et mislykket hent forsøges igen ved næste tjek (5–10 min). Der
går op til ~15 min fra filen lægges ind, til beskeden vises — op til 5 min
CDN-cache på `raw.githubusercontent.com` plus op til 10 min mellem tjekkene.

## 5.04 (bygget 4/12)

Appen kan minde om at sende en log. Hvornaar står ikke i appen, men i
`logs/paamindelse.json` i repoet:

    {"id": "log-4-12-udfald", "naar": "udfald", "minutter": 15, "tekst": "..."}

- `naar: "udfald"` minder X minutter efter, at appen selv har målt en fyring
  færdig — den seneste fyring i `WoodModel`, altså dét tidspunkt hvor et udfald
  faktisk findes. Ikke et fast klokkeslæt, som kan ramme forkert, hvis fyringen
  brænder længere end ventet.
- Uden `naar` kan et fast tidspunkt bruges: `"at": <unix-tid>`.
- `efter` (unix-tid) springer fyringer over, der sluttede før dette tidspunkt.
  Det bruges, så en fyring fra tidligere på dagen ikke udløser beskeden med det
  samme, når filen lægges ind.
- `id` er engangs. Samme id vises kun én gang; vil jeg minde igen, skriver jeg et
  nyt id i filen.

Filen hentes i `WoodCheckReceiver` **efter** målingen, i sin egen try/catch, så
en manglende fil eller et netværkshick ikke kan påvirke et tjek. Den hentes fra
`raw.githubusercontent.com` med 5 s timeout, og GitHub cacher den i op til 5 min
— beskeden kan derfor komme op til ~10 min efter tidspunktet.

Ingen ændring i `WoodFire`, `WoodModel`, fyld-mærkerne, `burn_avg` eller
dæmpningen fra 5.02. Kun to nye indstillingsnøgler: `log_reminder_shown` og
`log_reminder_error_at`.

## 5.03 (bygget 4/12)

Loggen druknede i gentagelser: **398 af 1272 linjer** den 4/12 var den samme
`laert;nej;grund=dublet`. En fyring bliver målt igen ved hvert tjek, så længe
den står i historikken, og hvert tjek skrev en linje — også når den nye måling
var præcis den samme som den gemte.

Linjen skrives nu kun, når målingen **faktisk erstatter** den gamle, og hedder
`laert;ret;gammel=;ny=;flad=;gammel_start=;ny_start=;ny_slut=`. Afviste
gentagelser står ikke længere i loggen.

Grænsen for, hvornår en ny måling er bedre end den gemte, er samtidig strammet
fra 15 % + 20 min til **5 % + 15 min**. 18/11 blev 854 min afvist som dublet af
754 min, fordi forskellen på 100 min lå under 0,15 × 754 = 113 — den længere
måling blev aldrig gemt. To målinger skal nu ligge inden for 5 % for at tælles
som den samme.

Ingen ændring i `WoodModel`, `burn_avg`, dæmpningen fra 5.02 eller i hvordan
optænding og udfald findes — fyringens længde måles stadig på samme måde.

## 5.02 (bygget 3/12)

Buddet gik op og ned. På samme fyring 3/12 svingede det viste tal mellem 232 og
516 minutter: 249 ved 20.40 → 503 ved 20.43, 459 ved 21.12 → 320 ved 21.16,
232 ved 21.24 → 404 ved 21.40. Temperaturen svinger omkring 68-76 grader, når
fyret holder igen, og forløbskurven i `WoodFire` blev læst af netop den
temperatur — hvert sving flyttede hele nedtællingen.

Buddet må nu højst flytte sig **12 % (mindst 12 minutter)** fra det ene tjek til
det næste, når det er samme fyring. Kurven må stadig rette tallet, men over
flere tjek i stedet for i ét spring. Linjen `braende;daempet;min=;ny=` skrives,
når grænsen rammes, så en dæmpning kan ses i loggen.

Loftet fra 3/12 (som kun gælder, mens temperaturen falder) er uændret og kommer
først. Ingen ændring i `WoodModel`, `TimerStore`, `learnHistory`, `burn_avg`
eller det gemte første bud — kun den viste nedtælling.

## 5.01 (bygget 3/12)

Der kunne ikke ses, hvor længe en fyring havde været i gang. Nu står der under
Status-kortet: «Fyringen har brændt i 1 t 23 min — tændt kl. 15.07.»

Tiden tælles fra `burn_start` i estimatet — samme optænding, som loggen og
nedtællingen bruger — så uret og buddet aldrig peger på hver to tidspunkter.
Siden er ren visning: `index.html` regner alderen ud hvert halve minut, så
tallet tæller, selv om der går fem minutter mellem tjekkene.

Uret vises **kun, mens der brænder**. `burn_start` bliver stående i estimatet
efter `braende;udfald` (`keepState`), så det ville ellers tælle videre på en kold
kedel. Det skjules derfor, når estimatet siger `below` eller `pellet`, og når
brændefyr-estimatet er slået fra.

Ingen ændring i `WoodFire`, `WoodModel`, `TimerStore` eller logformatet —
modellen, læringen og buddet er urørt, mens fyringen 3/12 testes.

## 5.0 (bygget 3/12)

Versionsnumrene er tilbage til x.xx: 4.99.10 hedder nu 5.0, så der ikke længere
er tre led. Et x.xx-nummer kan kun bruges én gang, så denne build tager 5.0, og
fyld-modellen på 5.0-listen nedenfor bliver **5.07**.

**Versionsnumre herfra:** 5.0, 5.01, 5.02, 5.03 osv. - altid to cifre efter
punktum, så de sorterer rigtigt som tekst. `appVersionCode` stiger med én for
hver build, uanset navnet. **Efter 5.99 kommer 6.0**, ikke 5.100 - og så
fortsætter det 6.01, 6.02 … på samme måde.

1. **Fyldknapperne skriver deres eget navn i loggen.** De hedder nu `Fyld Lille`,
   `Fyld Normal` og `Fyld Fyldt` i `aria-label`, så et tryk står som
   `tryk Fyld Lille` i stedet for det tvetydige `tryk Lille`, der lige så godt
   kunne være en anden knap. Mærket skrives fortsat lige efter som
   `braende;fyld=…;kl=…`. Trykkene har været logget hele tiden - også 3/12
   08.59.34 og 09.04.43 - men linjen kunne ikke skelnes fra andre knapper.

## 4.99 (bygget 3/12 - i drift)

Nattens log (2/12 16.54 → 3/12 07.21, 867 min) viste, at 4.98 gjorde sit
arbejde: `optænding;udfald=632;bud=537` og `braende;laert;grund=levende;bud=537`
– det første rigtige bud, der blev gemt. Til gengæld blev samme fyring talt som
seks optændinger, og `burn_start` endte 3 timer 39 min for sent.

1. **Ét `burn_start` pr. fyring.** Et nyt spring er kun en ny optænding, hvis
   temperaturen var nede ved tom-grænsen (+2 K) imellem (`dipSince`). Ellers
   beholdes fyringen, der er i gang. Det fjerner både genstarerne og de falske
   `braende;start`-linjer.
2. **Låsen må vokse.** `total` stod stille på 612, mens fyringen varede 867, så
   nedtællingen stod på 1 minut i timer. Nu hæves den med `elapsed + proj`,
   højst 60 min ad gangen.
3. **Nedtællingen må ikke gå op.** `min` må kun falde, mens fyret brænder (2/12:
   224 → 277 → 490 mellem 04.14 og 06.33). Undtaget: foreløbige bud og en
   registreret påfyldning.
4. **Påfyldning skal være set for mindst 20 min siden**, før den forlænger låsen.
5. **`bias` nulstilles én gang** (`wood_bias_v499`), fordi den blev lært, mens
   starten lå for sent. Selve målingen er uændret: tidligt bud mod udfald.
6. **`laert;ny=` tæller ikke længere en gentaget måling som ny.** Erstatninger
   står som `ret=`.
7. **Fyldmængde: Lille / Normal / Fyldt** på Status-kortet, kun mens der er et
   bud. Valget gemmes pr. `burn_start` (`wood_fill`), gælder ikke næste fyring
   og skrives som `braende;fyld=` og `;fyld=` på `braende;laert`. Modellen bruger
   det ikke endnu - det er ren indsamling.

Ikke med: sanity-filter på lærte fyringer. 14½ time er en rigtig fyring (varm
kedel, mildt vejr), så et fast loft ville kaste gode fyringer væk.

## 4.99.1 (bygget 3/12)

3/12-fyringen blev lært som 754 min mod de sande 867, fordi `LONG_BURN_MINUTES`
(12 timer) flyttede ankeret til «sidste påfyldning» kl. 19.09. Der var ingen
påfyldning: sidste fyldning var 17.09 (grafen), og springet kl. 19.09 var et
pumpesving. To rettelser:

1. `LONG_BURN_MINUTES` er 18 timer. En varm kedel og mildt vejr holdt brændet
   14½ time, så 12 timer lå under det, en enkelt fyldning kan brænde.
2. En påfyldning skal stige mindst 8 K for at forlænge låsen - samme regel som
   ved optændingen (`jumpStart`). Et spring på 1-2 K forlængede låsen med 121
   min og blev læst som brænde.

Sanity-filter på lærte fyringer er stadig droppet: 14½ time er en rigtig fyring,
så et fast loft ville kaste gode fyringer væk.

## 4.99.2 (bygget 3/12)

Fyldmængde-knapperne stod kun fremme, når der var et bud, så man ikke kunne
fylde, når det passede. Nu står de fremme, så længe estimatet for brændefyret
er slået til,
og et tryk uden en fundet optænding gemmes på «nu» i stedet for at blive afvist
(`braende;fyld=…;burn_start=0;kl=…`). `woodFillNear` finder fyringen inden for
halvanden time, så mærket hænger på den rigtige fyring. Det valgte står
fremhævet, til siden skiftes.

## 5.0-listen (besluttet 3/12 - bliver 5.07 og senere)

1. Punkt 28: spørg «Er du sikker?» før «Tving fyr i gang».
2. Punkt 29: et gammelt bud må ikke vises som en frisk nedtælling. Find først ud
   af, hvor tallet kommer fra, og ret det derefter.
3. Fyldmængden skal bruges i modellen, når der er mindst 3 fyringer pr. trin.
   Først skal størrelsen gemmes **på** fyringen (`WoodModel.Burn`, felt efter
   `flat`) - i 4.99.2 står den kun i loglinjen `braende;laert;…;fyld=`, og
   `wood_fill` rydder sig selv efter 8 fyringer. Mærkerne kan hentes tilbage fra
   loggens git-historik, så dagens fyringer går ikke tabt.

### Målte fyldmængder 3/12

Første gang to trin er målt i samme døgn, med samme fyr og samme setpunkt:

- **Morgen, `lille`:** 09.28.36 → 14.35.06 = **307 min**, `amp` **2,5**.
- **Eftermiddag, `fyldt`:** start 15.07.44, `amp` **4,0** (top 29 min efter
  start). Udfald 4/12 kl. 07.43 = **966 min** — buddet sagde 601 min, altså
  61 % for lavt.
- **Aften, `fyldt` (anden måling):** tændt 4/12 kl. 13.09.39, mærket sat samme
  minut (`kl=1796386179`, ikke gårsdagens `burn_start`). `amp` og udfald
  kendes ikke endnu.

`amp` er altså ca. **1,6× større** på den fyldte fyring. Det er det målte
fyldsignal til 5.0, og det skal læses i opstartsvinduet, ikke over hele fyringen.

Mærkerne hænger rigtigt: `setWoodFill` gemmer tryktidspunktet, og når der ikke
står en levende fyring, er ankeret selve trykket (`kl=` = tryktiden). Derfor
ramte `lille` (trykket 09.04) fyringen, der startede 09.28, og `fyldt` (trykket
15.03) den, der startede 15.07. `burn_start=` i `braende;fyld=` er derimod
fyringen ved trykket og kan pege på den foregående - den må ikke bruges til at
parre med.

## Droppet 2/12

17 (`graf;timer=`), 18/19 (resten af `besked;`), 22 (resten af `tryk`), 31
(`froe;rest=`) og 32 (rå grafserie): de gør loggen større, og vi gør den mindre.
20 (`baggrund;hul=`) tages kun, hvis natten viser huller. Backup af appens egne
indstillinger og ét grafhent ved optænding ligger længere ude.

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
