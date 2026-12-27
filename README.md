# Fyrtimer

Android-app til et **Blackstar pillefyr med Styring v7** på StokerCloud. Appen viser
fyrets status, tænder og slukker det — med eller uden tidsbegrænsning — og holder øje
med det, også når telefonen ligger i lommen.

## Hent og installér

Hent den nyeste APK:

<https://github.com/Rahditzz/Fyrtimer/raw/main/releases/Fyrtimer.apk>

Åbn filen på telefonen og godkend installationen. Første gang skal Android have lov til
at installere fra Fyrtimer: **Indstillinger → Apps → Særlig adgang → Installer ukendte
apps → Fyrtimer**. Derefter opdaterer appen sig selv (se nedenfor).

Første gang i appen skal du under **StokerCloud-login** skrive dit brugernavn og din
adgangskode. De gemmes kun på telefonen.

## Funktioner

**Status** — fyrets tilstand (drift, optænding, rensning, stoppet, fejl) med
kedeltemperatur, ønsket temperatur, effekt og forbrug det seneste døgn. Status hentes
hvert 25. sekund og straks, når appen kommer frem igen.

**Tjek af telefonen** — holder batterioptimeringen appen tilbage, eller har Android
afvist præcise alarmer, vises en bjælke øverst med en knap, der åbner den rigtige
indstilling. Under Status står desuden den sidste fejl, hvis appen er gået ned.

**Manuel styring** — *Tænd fyret* og *Sluk fyret* uden nogen timer. Pillefyret har altid
strøm, så knapperne bestemmer, om det skal være aktivt: *Tænd fyret* aktiverer det, og
*Sluk fyret* sætter det i off. Det gælder også, når fyret er tændt, men venter, fordi
kedeltemperaturen er opnået. Fyret kører, til du slukker det, og knapperne retter sig efter
fyrets faktiske tilstand. Her ligger også
**Tvangskør ekstern snegl**: skriv antal minutter (1–15) og tryk knappen, når fyret har været
løbet tør for piller, så den eksterne snegl bliver fyldt helt op. Mens sneglen kører,
står der *Stop tvangskøring* på knappen; den standser ellers selv, når tiden er gået.
Feltet husker det antal minutter, du sidst satte tvangskørslen til — også efter at appen
har været lukket.

**Timer** — tænd i et valgt antal minutter (1–1440). Appen slukker selv, når tiden er
gået, også hvis appen er lukket. *Stop nu* slukker med det samme; *Lad den køre*
annullerer kun timeren.

**Tving fyr i gang** — til når fyret står stille og ikke selv vil starte: differensen
under sættes midlertidigt til 0, fyret tændes, og den oprindelige værdi lægges tilbage
automatisk bagefter (eller når du afslutter). Appen husker den sidste gyldige værdi, så
en afbrudt tving-tilstand ikke ødelægger indstillingen.

**Bekræftelse af tænd og sluk** — efter start tjekkes det efter 90 sekunder, at fyret
faktisk kører; efter stop efter 120 sekunder, at det er slukket. Sker det ikke, kommer
der en alarm med fyrets egen status. Står fyret **tændt, men ikke aktivt**, fordi
kedeltemperaturen allerede er opnået, tælles det som en vellykket start — det er ikke
en fejl.

**Baggrundsovervågning** — hvert 5.–30. minut (standard 10) tjekkes fyret i baggrunden.
Du advares ved fejl fra styringen (fx fejloptænding eller tomt magasin), hvis fyret går
ud af sig selv, og hvert tilstandsskift skrives i hændelsesloggen. At fyret står tændt
uden at være aktivt, fordi temperaturen er opnået, er normal drift og giver ingen alarm.
Samme tjek giver en besked, når pillefyret begynder at brænde piller: effekten går fra
0 kW til en målbar værdi, og der advares én gang pr. opstart. Det kan også ses, når
appen er åben, og beskeden afspejler effekten i det øjeblik, fyret startede.

**Temperaturalarm** — alarm når kedeltemperaturen falder under en grænse du vælger.
Alarmen ringer med lyd og vibration, indtil du afviser den — og den bliver ved, selv om
du ikke har appen åben. I beskeden kan du afvise den eller snooze den 15, 30 eller 60
minutter; ved snooze stopper lyden, og alarmen ringer igen på det aftalte tidspunkt,
hvis temperaturen stadig er under grænsen. Et snooze-forløb overlever, at telefonen bliver genstartet. Der advares én gang pr. dyk: alarmen armeres igen, når temperaturen
er kommet 2 grader over grænsen.

Et **lydløst tidsrum** kan slås til, så alarmen ikke vækker nogen om natten; start og slut vælges selv i to lister (fra start 22.00–07.00).
I tidsrummet er appen lydløs: alarmen ringer ikke, og alle appens andre beskeder — «Pillefyret er
tændt», «Brændet er ved at være brugt» og advarsler fra styringen — kommer som stille beskeder
uden lyd, uden vibration og uden at tænde skærmen. Temperaturen følges stadig, og er den under
grænsen, når tidsrummet slutter, ringer alarmen som normalt. En alarm der allerede ringer, når
tidsrummet begynder, bliver lydløs med det samme. Tidsrummet må gerne gå over midnat. Alarmen tænder skærmen og vises over låseskærmen —
på Android 14 og nyere skal Android have givet tilladelse til fuldskærmsnotifikationer,
ellers vises den "kun" som en højt prioriteret alarm.

Alarmtonen vælges under *Temperaturalarm* med **Vælg alarmtone**, som åbner Androids
egen tonevælger, så alle telefonens alarmer og egne lydfiler kan bruges; **Afspil**
hører den valgte tone med det samme. Tonen spilles på telefonens alarmkanal, så den
også lyder, når telefonen er på lydløs. Kan den valgte lydfil ikke åbnes, falder appen
tilbage til systemets alarmtone i stedet for at ringe lydløst, og står telefonens
alarmstyrke på 0, skriver appen det under tonen.

**Brændefyr** — et estimat for, hvornår brændet er brændt ud. Slå funktionen til under
*Brændefyr*, tryk **Brug telefonens position**, så appen ved hvor vejret skal hentes, og gem.
Kontakten **Vis estimat for, hvornår brændet er brugt** gemmer med det samme: slås den fra,
forsvinder tiden fra *Status* og fra kedeltemperaturbeskeden, og slås den til, kommer den
igen, så snart der er et bud — uden at man skal trykke **Gem**.
Grænsen er den samme som temperaturalarmens. Appen gemmer en usynlig historik med
kedeltemperaturen — hvert 2. minut til der er otte målinger, derefter hvert 5. minut — og
regner ud, hvornår den udjævnede temperatur rammer grænsen. Ved den første optænding hentes
StokerClouds eget døgn ind som historik, så estimatet ikke skal vente på egne målinger; kan
grafen ikke hentes, prøves der igen hvert tiende minut. Der regnes **kun**, når temperaturen
svinger som på et brændefyr — et pillefyr svinger for lidt og får intet estimat. Et lille
udsving skal ses i et kvarter i træk, før brændefyret opgives, så estimatet ikke forsvinder,
netop når ilden ebber ud og udsvingene bliver små. Pillefyrets
effekt i kW afgør det også: står den på 0 kW, er det brændet, der varmer, og er der effekt på,
kører pillefyret. Et brændefyr varmer desuden hurtigere op end pillefyret, hvilket også tæller
som tegn på brændefyr. Svingningerne måles omkring en ret linje gennem de sidste 30 minutter
(60, hvis der er for få målinger), så et koldt pillefyr, der varmer jævnt op, heller ikke
tæller som brændefyr.
Temperaturen på et brændefyr svinger meget, så beregningen bygger på et 30-minutters
glidende gennemsnit og en hældning fittet fra den nyeste top og frem. »Nu« er den levende
temperatur fra føleren, og punkter fra grafen, der ligger efter nu — fx fordi StokerClouds ur
går foran — kasseres, så de hverken flytter »nu« eller hældningen. Mens fyret brænder,
holder det temperaturen oppe, så der tælles også ned fra, hvor længe de seneste optændinger
varede: fra den udjævnede temperatur krydsede op over tom-grænsen, til den var under den
igen. Optændingen findes på den udjævnede kurve, for et brændefyr svinger op og ned, mens
der er ild i det: hver top er **ikke** en ny optænding, og en påfyldning midt i ilden
starter ikke tiden forfra. Er fyret fyldt op, mens der stadig var brænde, brænder det
længere end de målte optændinger — så tælles der ikke ned fra varigheden (den er allerede
brugt op). Så svarer fremskrivningen, men kun når temperaturen faktisk falder; holder den sig
oppe, vises intet bud i stedet for et opfundet tal. Er
temperaturen begyndt at falde, bruges den fremskrevne tid i stedet, hvis den er kortere.
Varigheden gemmes for de fem seneste optændinger, så der også er et estimat, lige når der er
fyldt på, og temperaturen igen er på vej mod de 80 grader — også før faldet er begyndt. De
nyeste optændinger vejer tungest, og hver optænding gemmes med top, stigning fra niveauet før
påfyldningen, vejr, fald i den første time og antal varmtvandsaftapninger. En ny optænding
vejes efter, hvor meget den ligner de tidligere, så et halvt fyld og en kold, blæsende dag
får deres eget bud. Fremskrivningen starter allerede et kvarter efter toppen, men bruges kun,
når den udjævnede kurve falder med mindst 0,3 grad i timen — ellers ville et pumpesving blive
læst som et fald og give et alt for kort bud. Falder temperaturen hurtigere end ved de
tidligere optændinger sættes tiden ned. Små udsving bruges
ikke som tegn på, at brændet er brugt: et fyr, der lige er fyldt op, brænder også jævnt, og
det gav falske "snart brugt"-beskeder. Tiden kommer i stedet fra fremskrivningen og fra
forløbskurven, som er lært af målte optændinger. Et ekstra
varmtvandsforbrug forkorter optændingen, og både den første og den sidste time måles
temperaturen hvert minut. Fremskrivningen og nedtællingen blandes blødt, og vægten mellem
dem må kun flytte sig lidt ad gangen, så tallet ikke springer, når faldet begynder; toppen,
faldet måles fra, findes på den udjævnede kurve, så pumpens små toppe ikke flytter det. Mens
faldet varer, bruges en kortere udjævning. Efter 15
optændinger skifter vægtningen til en lille lært model, hvor faldet i den første time indgår
som en egenskab. Appen gemmer også det bud, den gav ved hver optænding: spændet kalibreres
efter de faktiske fejl, og der vises, hvor mange af de seneste bud der ramte inden for 20
minutter. Spændet bliver bredere, jo længere tid der er tilbage. Appen henter så lang en
historik, StokerCloud tillader (op til tre døgn, ellers det seneste døgn), og lærer af alle
de optændinger, den rummer. Gamle optændinger vejer mindre end nye, udsvingsgrænsen og
varmetabskoefficienten læres løbende, og en lille vedvarende korrektion retter skævhed, fx
et nyt brændeparti. For hver optænding gemmes temperaturforløbet, så appen kan lære, hvor
langt en optænding typisk er nået, når temperaturen står et bestemt sted. Den lærte model
bruges kun, hvis den er bedre end den simple vægtning på de optændinger, den ikke selv har
set. Tom-temperaturen er stadig den, du selv sætter. Er der
endnu ikke målt en hel optænding, tælles der ned fra tre timer, så længe fyret ikke har
brændt længere end det; derefter bruges medianen af de målte varigheder. Et kort bud — under
45 minutter — vises først, når faldet i temperaturen har holdt ved i en halv time, så en
pumpesvingning ikke bliver til »20 minutter tilbage« midt i en fyring, der varer timer endnu.
Fremskrivningen bruges også ved et svagt fald (fra 0,3 °C i timen), og der regnes højst et nyt
bud i minuttet, så samtidige tjek ikke får tallet til at springe. Et foreløbigt bud kaldes aldrig »sikkert«, og det gør et tal, der
springer mere end 20 % fra tjek til tjek, heller ikke. Under *Status* vises tiden i timer og minutter,
klokkeslættet og hvornår den sidst blev opdateret. Der regnes frem til den temperatur, hvor **du** regner
brændefyret for tomt; den sætter du selv under *Brændefyr* (standard 60 °C).
Vejr og vind kommer fra DMI's åbne data: den nærmeste stations aktuelle ude-temperatur og
vind samt timeprognosen, som der regnes frem med — blæser det op, falder temperaturen
hurtigere. Estimatet vises som en nedtælling og et klokkeslæt under *Status*, og der kan
komme en besked 30 minutter før (kan slås fra); den kræver seks minutter i træk under en
halv time og kommer højst hver tredje time. Historikken gemmes op til et døgn på
telefonen, vises ikke i appen og slettes ved logout.

**Pillefyr — tid til næste start** — under *Status* står også, hvor lang tid der er,
til pillefyret begynder at brænde igen. Styringen starter, når kedeltemperaturen er
faldet til setpunktet minus *differens under* (fx 60 − 35 = 25 °C), og begge tal læses
fra fyrets egne data og vises sammen med buddet. Appen følger nedkølingen over den
sidste time og regner ud, hvornår grænsen nås; brænder pillefyret allerede, står det i
stedet, og estimatet vises også i kedeltemperaturbeskeden. Er der endnu ikke målinger
nok, fremskrives tiden med fyrets eget varmetab (lært ved hver brændefyr-optænding) og
udeluften, og buddet markeres som **foreløbigt**, så der altid står en tid — også lige
når brændet er brændt ud. Brænder brændefyret, vises ingen pillefyrstid — den
hører til, når det er pillefyret, der skal tage over. I stedet står der, at
pillefyret ikke starter, mens brændefyret brænder, og tiden dukker først op igen,
når brændet er brændt ud og temperaturen falder mod grænsen.

**Kedeltemperatur som besked** — appen viser fyrets aktuelle kedeltemperatur som en
almindelig, stille besked i notifikationslisten. Temperaturen står først, med fyrets
tilstand og hvornår værdien blev hentet under. Er brændefyr-estimatet slået til, står der
også, hvornår brændet er brugt (fx "om ca. 2 t 45 min (kl. 17.06)") og hvornår pillefyret
starter, og beskeden opdateres
af de samme baggrundstjek. Beskeden opdateres hver gang appen henter
status og ved hvert baggrundstjek — også når appen er lukket. Der er ingen lyd, ingen
vibration og ingen badge, og beskeden kan skyves væk som enhver anden besked; den kommer
igen ved næste opdatering. Et tryk åbner appen.

Funktionen kan slås til og fra med afkrydsningen **Kedeltemperatur som besked** under
*App*, og knappen **Vis besked nu** viser beskeden med det samme, så det kan ses om
Android tillader den. Står der en advarsel under afkrydsningen, er det Androids
godkendelse eller beskedindstillingerne for Fyrtimer, der mangler — teksten siger hvilken.

**Grafer** — appen tegner StokerClouds egne grafer, ligesom deres side *Grafer*: vælg
historik fra 1 til 48 timer, og sæt flueben i de kurver, du vil se. Der er tre at vælge
imellem — **ydelse, effekt og kedel** — og man kan vise én, to eller alle tre ad gangen.
Både perioden og kurverne huskes næste gang, så grafen åbner, som du forlod den; første gang er perioden 24 timer og alle tre kurver slået til. Farveprikken ud for
hver kurve kan trykkes på, hvis du vil have en anden farve — den huskes også. Et tryk — eller et træk — hen over selve grafen sætter en markør og viser en lille boks
ved fingeren med kurvens navn, tidspunktet og værdien, ligesom værktøjstippet på
StokerClouds egen graf. Et tryk uden for grafen fjerner den igen. Serierne kommer direkte fra
StokerClouds `getchartv2.php`, så du ser samme kurver som på deres hjemmeside — også
perioder hvor appen ikke var åben. StokerCloud skriver grafens tider i lokal tid, men som om
de var UTC; appen trækker den time fra, så tidspunkterne i grafen passer med din telefon. Der samles intet lokalt.

**Fyrindstillinger** — appen henter fyrets egne værdier, så du ser hvad styringen står
på. Hver indstilling har en kort dansk forklaring på hvad den gør, og felter appen ikke
kan forklare, vises ikke i listen.

**Felterne kan klappes sammen** — hele appen er bygget som sammenklappelige kort. Et
klik på overskriften åbner eller lukker kortet, og tilstanden huskes, så appen åbner med
de samme felter som sidst. Første gang er kun **Status** åben.

**Styringstype** — under *Styring* vælger du, om fyret er en Styring 7 eller en Styring 10.
Appen retter menunumrene i teksterne efter valget — blæseren er **Menu 9** på V7 og
**Menu 10** på V10 — så vejledningerne passer til dit anlæg. Kortet forklarer også, hvor
versionen aflæses: **System**-menuen på styringen viser *Software version* (fx 10.0463),
og serienummeret står i StokerCloud under *Indstillinger → Brugerkonto*.

**Justering af blæser** — en interaktiv gennemgang i NBE's rækkefølge. Først en tjekliste
(er sneglen afvejet, kører fyret stabilt), derefter tre trin, hvor guiden selv sætter
ydelsen til 100 %, 50 % og 10 % og venter på, at fyret kører på trinnet. Du vurderer
flammen som **fed**, **passende** eller **mager** og justerer **Blæser høj, midt eller lav**
med ±2 eller ±5 % direkte i appen — alt går gennem StokerCloud, så intet skal tastes på
styringen. Til sidst en opsummering med de sendte ændringer og en log på telefonen.
Afkrydsningen **Testtilstand** holder alle skrivninger tilbage i appen og simulerer fyrets
tal, så forløbet kan prøves uden at røre fyret.

**Kalibrering af piller** — en interaktiv guide til afvejning af sneglen, efter NBE's
egen fremgangsmåde for Styring 7. Guiden starter først, når du trykker **Start
kalibrering**, og en **Afbryd kalibrering**-knap stopper forløbet igen — herunder sneglen,
hvis guiden har startet den. Den slukker aldrig fyret af sig selv.

**Testtilstand** — afkrydsningen *Testtilstand – fyret kontaktes ikke* i samme kort lader
dig gennemløbe hele guiden uden at fyret røres. Stop, snegl og vægt holdes tilbage i appen,
før de sendes, og guiden svarer med et simuleret fyr, der stopper og køler af, så trin 1 kan
prøves på under et minut. En linje øverst i guiden viser hele tiden, hvad der *ville* være
sendt. Nedtællingerne går cirka 20 gange hurtigere, afvejningsloggen ændres ikke, og
testtilstanden slår sig selv fra, når appen genstartes.

Forløbet er seks trin:

1. **Tjek og sluk fyret.** Guiden stopper ikke fyret af sig selv. Kører det, viser den en
   **Stop fyr**-knap, som du selv trykker på. Derefter venter guiden — mens den viser
   kedeltemperaturen — til kedlen er under 45 °C, og går så selv videre.
2. **Fyld sneglen.** Appen starter sneglen med `auger.forced_run` i det antal minutter, du
   vælger, og stopper den igen. Ingen tastetryk på styringen.
3. **Afvejning i 6 minutter.** Sneglen kører præcis 360 sekunder, mens appen tæller ned,
   og stopper den bagefter. Afvejningen laves **tre gange**: når du har tastet vægten,
   sender appen dig selv videre til næste omgang af de 6 minutter.
4. **Vej pillerne.** Skriv gram for den enkelte afvejning. De vejninger du allerede har
   tastet, står ovenover, så du kan se dem.
5. **Gennemsnit gemmes.** Appen regner gennemsnittet af de tre vejninger ud og skriver det
   **selv** til `auger.auger_capacity` — fyrets eget felt for sneglens ydelse pr. 6
   minutter. Der skal ikke trykkes gem; fejler skrivningen, kommer der en *Prøv igen*-knap.
6. **Færdig.** Gennemsnittet gemmes i en log i appen, så du kan se vægten over tid.

NBE anbefaler at gentage afvejningen efter 7 dage, og når du skifter pillemærke.

**Backup af indstillingerne** — *Gem backup* skriver alle fyrets indstillinger til en
JSON-fil, du selv bestemmer hvor skal ligge (telefonens filvælger, ingen tilladelser
nødvendige). *Indlæs backup* læser filen, viser forskellene mod fyrets nuværende værdier,
og skriver dem tilbage når du bekræfter. Felter fyret ikke har, springes over, og hvert
skriv bekræftes af StokerCloud. Brugernavnet gemmes ikke i filen, så den kan deles.

**Hændelseslog** — de seneste 20 hændelser: tændt, slukket, timere, alarmer og
tilstandsskift.

**Selvopdatering** — se nedenfor.

## Log

Appen skriver en kort log over det, den beslutter: hvert statuskald med kedeltemperatur, effekt
og brændefyr-estimat, hver optænding med bud kontra faktisk udfald, hver besked og alarm der blev
sendt, og de fejl der opstod. Adgangskoden står aldrig i loggen.

Manuelle indgreb skrives med, så de kan ses bagefter: `tving;start` og `tving;slut` med
`grund` (`stop`, `annuller` eller `tid`), differensen før og efter, og om skrivningen blev
bekræftet — og `stop` når fyret slukkes. Pillefyrets start meldes først, når effekten har
været over grænsen to målinger i træk; den første måling skrives som `pille;venter`, så en
enkeltstående måling ikke bliver til "Pillefyret er tændt" i telefonen.

Under *Status* findes **Kopiér log**, som lægger de sidste 24 timer af loggen i udklipsholderen,
så den kan sættes ind i en besked, og **Del**, som åbner Androids delingsmenu. **Ryd** tømmer den.
Filen fylder højst 1 MB; når loftet nås, flyttes den til `fyrtimer-log.1.txt` og en ny startes, så
der aldrig slettes noget — og den bliver aldrig sendt nogen steder hen af sig selv.

**Send log til GitHub** — knappen under de tre andre lægger de sidste 24 timer af loggen i
`logs/fyrtimer-log.txt` i appens GitHub-repo, så den kan læses derfra uden at skulle kopieres ind i
en besked. Filen overskrives ved hvert tryk, så der altid ligger én frisk log, og git gemmer hver
afsendelse i historikken. Der sendes kun, når du selv trykker; intet går af sig selv.

Telefonens mærke og model står i commit-beskeden og på `log;github;sendt`-linjen, så afsendelser fra
to telefoner kan skelnes.

Knappen kræver et **fine-grained token** fra GitHub med adgang til kun dette repo og tilladelsen
**Contents: read and write**. Tokenet limes ind under *Log* og gemmes krypteret på telefonen med
samme nøgle som StokerCloud-adgangskoden — det står hverken i appen eller i repoet. Under knappen
står, hvornår loggen sidst blev sendt, eller hvad GitHub svarede hvis det fejlede.

## Opdatering

Ved hvert start tjekker appen, om der ligger en nyere version i dette repo. Er der det,
vises en bane øverst: *"Ny version x.y er klar"* — ét tryk henter og installerer.

- APK'en hentes gennem GitHubs API, som altid giver den nyeste fil (det direkte
  raw-link kan være et par minutter bagud efter en udgivelse). Falder API'et tilbage,
  bruges det direkte link.
- Før installation sammenlignes signaturen på den hentede APK med den installerede app.
  Er de ikke ens, slettes filen, og du får besked.
- Android viser altid sit eget installationsvindue med **Opdater**. Det tryk kan en
  almindelig app ikke fjerne.
- Repoet skal være offentligt, ellers kan appen ikke hente filen.

## Byg selv

Kræver JDK 17, Android SDK 34 og Gradle 8.7. `setup-android.sh` henter det hele i
`.toolchain/` uden at installere noget systembredt.

```bash
export JAVA_HOME="$PWD/.toolchain/jdk/jdk-17.0.21.1+2"
export ANDROID_HOME="$PWD/.toolchain/sdk"
export GRADLE_USER_HOME="$PWD/.toolchain/gradle-home"

cd fyrtimer-android
"$PWD/../../.toolchain/gradle-8.7/bin/gradle" --no-daemon assembleDebug
```

Gradle-tasken `copyApkToReleases` kopierer selv den byggede APK til
`releases/Fyrtimer.apk`, så filen altid følger med i repoet. Husk at hæve
`appVersionCode` og `appVersionName` i `fyrtimer-android/app/build.gradle` ved hver
udgivelse — det er dem, appen sammenligner for at finde en nyere version. `versionName`
bliver også lagt i User-Agent'en mod DMI, så versionsnummeret står kun ét sted.

APK'en er **debug-signeret**. Skiftes der til en release-nøgle, kan den ikke installeres
oveni den gamle, uden at appen afinstalleres først.

## Sådan virker det

UI'et er en WebView med HTML/JS i `app/src/main/assets/index.html`; alt netværk køres i
Java, så StokerCloud kan kaldes uden CORS-bøvl. WebView'en sættes på pause, når appen går
i baggrunden, så status ikke hentes unødigt, og skriftstørrelsen følger telefonens
indstilling. De to dele taler sammen gennem broen
`window.Native` (JS → Java, callback via `window.onNative(id, svar)`).

| Fil | Ansvar |
| --- | --- |
| `MainActivity.java` | WebView, JS-bro, status, tænd/sluk, timer, tving-tilstand, opdatering |
| `Stoker.java` | Kald til StokerCloud: login, status, skrivning, menu-værdier |
| `Controller.java` | Udtræk af felter fra `controllerdata2.php` og tilstandsnavne |
| `TimerStore.java` | Al tilstand i SharedPreferences: timer, tving, indstillinger, hændelser |
| `GitHubLog.java` | Sender de sidste 24 timer af loggen til GitHub, når du trykker på knappen |

| `AlarmScheduler.java` | Alle alarmer: slukning, temperatur, bekræftelse, overvågning |
| `StopReceiver`, `TempCheckReceiver`, `VerifyReceiver`, `WatchReceiver` | Baggrundsarbejde uden appen åben |
| `BootReceiver` | Sætter alarmerne op igen efter genstart eller opdatering |
| `Notify.java` | Notifikationer og alarmer |
| `ApkProvider`, `InstallReceiver` | Udlevering af den hentede APK til Androids installationsprogram |

## StokerCloud-API'et

Der findes ikke et officielt dokumenteret API; appen bruger de samme kald som
open source-integrationerne (fx `chaichuk/stokercloud_write` og
`KristianOellegaard/stokercloud-client`), alle under `https://stokercloud.dk/v2/dataout2/`:

| Formål | Kald |
| --- | --- |
| Login | `GET login.php?user=<bruger>&password=<kode>` → `{"token": ...}` |
| Status | `GET controllerdata2.php?token=<token>&screen=<felter>` |
| Indstillinger | `GET getmenudata.php?menu=<menu>&token=<token>` (fallback: `getusermenu.php`) |
| Skriv indstilling | `POST updatevalue.php?menu=<menu>&name=<navn>&token=<token>`, body `value=<værdi>` |
| Start | `POST updatevalue.php?name=misc.start&token=<token>`, body `value=1` |
| Stop | `POST updatevalue.php?name=misc.stop&token=<token>`, body `value=1` |
| Grafer | `GET getchartv2.php?hours=<1\|3\|6\|12\|24\|48>&token=<token>` → liste af serier med `label` og `data` som `[[tid, værdi], …]` |

Tokenet genbruges i 20 minutter og fornyes automatisk, hvis StokerCloud afviser det.
Der findes ingen "kør i X minutter"-funktion i API'et — derfor ligger timeren i appen.

Felterne i `controllerdata2.php` kan variere mellem styringer. Appen læser dem forsigtigt
(`miscdata.running`, `miscdata.state`, `frontdata` med id'er som `boilertemp` og
`-wantedboilertemp`) og falder tilbage til en dybdesøgning.

For at skåne den uofficielle API hentes status hvert 25. sekund, indstillingerne højst
hvert halve time, og overvågningen med eget interval.

## Sikkerhed

Appen er lavet til at ligge på flere telefoner, men hver telefon har **sit eget login**.
Der er ingen fælles konto og ingen server imellem — hver bruger skriver sine egne
StokerCloud-oplysninger, og de bliver på den telefon.

- **Adgangskoden gemmes krypteret.** Den krypteres med en AES-256-nøgle, der kun findes i
  telefonens Keystore, så en kopi af appens data er ulæselig og ikke kan flyttes til en
  anden telefon. Gamle klartekst-oplysninger bliver krypteret automatisk ved første læsning.
  Kan nøglen ikke bruges (fx efter gendannelse til ny telefon), bliver adgangskoden tom,
  og appen beder om login igen.
- **Ingen backup.** `allowBackup=false`, så login og historik ikke ryger i skyen eller med
  over i en ny telefon.
- **Kun HTTPS.** Klartekst-trafik er slået fra i manifestet, så oplysningerne ikke kan
  sendes ukrypteret, selv ikke ved en fejl.
- **WebView'en er lukket af.** UI-siden ligger i appens egne assets; den må ikke hente
  indhold udefra, ikke læse filer eller indhold uden for appen, og al navigation væk fra
  siden afvises. Broen til Java kan derfor ikke nås af fremmed indhold.
- **Ingen eksporterede modtagere.** Alarmer, opdateringsstatus og baggrundstjek kan kun
  udløses af appen selv og af Android — ikke af andre apps på telefonen.
- **Sidste fejl gemmes på telefonen.** Går appen ned, skrives tid, tråd og stak i appens
  egne data og vises i Status næste gang. Der sendes intet til en server, og fejlen kan
  ryddes med ét tryk.
- **APK-udleveringen er låst.** Den hentede opdatering gives kun til Androids
  installationsprogram gennem en midlertidig tilladelse, og signaturen kontrolleres, før
  den installeres.
- **Log ud** i login-menuen sletter brugernavn og adgangskode fra telefonen — og det GitHub-token,
  der bruges til log-upload — praktisk hvis telefonen skal lånes ud eller sælges. Den nægter, hvis en timer eller tving-tilstand
  kører, fordi de skal bruge loginoplysningerne til at stoppe fyret.

Forbehold, som appen ikke kan løse:

- Den er **debug-signeret** til hobbybrug og skal ikke på Play Butik. Signaturen er den
  samme i alle versioner, så opdateringer kan installeres oveni — men den er ikke hemmelig,
  så sæt kun APK'er ind i repoet, du selv har bygget.
- Der er **ingen PIN-kode**. Har nogen først telefonen oplåst, kan de bruge appen som dig.
  Vil du have det, er en kort PIN ved start den næste naturlige sikring.
- Appen tænder og slukker for rigtigt udstyr. Baggrundsjob kan dræbes af telefonens
  batteristyring, og netværket kan svigte — brug øjnene og fyrets egne grænser som
  sikkerhedsnet. Står batterioptimeringen til, siger appen det øverst med en knap til
  indstillingen.
- **Vejret hentes fra DMI's åbne data** (uden nøgle og konto). Det eneste, der sendes, er
  telefonens omtrentlige position — den bruges kun til at finde den nærmeste station og
  gemmes på telefonen sammen med brændefyr-indstillingerne.
- StokerCloud-API'et er uofficielt og kan ændre sig uden varsel.

## Tidligere version

`app.py` + `static/` er den oprindelige version: en lille Python-server, der kun kører på
computerens egen maskine (`python app.py`, åbn <http://127.0.0.1:8770/>). Den har samme
idé, men timeren kræver, at computeren kører hele tiden. Android-appen er den version,
der vedligeholdes.
