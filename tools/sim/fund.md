# Hvad simuleringen viser

Kørt 7/12 med `py -3 tools/sim/run_all.py` (tabel i `resultater.md`). App-koden er
den samme som på telefonen; kun uret og historikfilen er patchet i kopien.

Tallene nedenfor er **simulerede**, ikke målte i drift. De viser, hvordan den
rigtige kode opfører sig på kurver med kendt facit — ikke hvordan dit fyr opfører
sig i aften.

## 1. Det gemte bud bliver sat, før fyringen har en form

Med seed (13 fyringer, som på telefonen) får alle otte kurver næsten samme bud,
fordi det gemmes efter 40 minutter, hvor toppen endnu ikke er nået:

| Kurve | Facit | Første bud (inde=40) | Fejl |
|---|---|---|---|
| lille_fyld_357 | 350 | 697 | **+111 %** |
| sving_omkring_60 | 640 | 697 | +15 % |
| kold_start_700 | 700 | 697 | +5 % |
| tapning_midt | 750 | 697 | −2 % |
| pille_stadig_60 | 810 | 717 | −8 % |
| paafyldning_300 | 910 | 697 | −19 % |
| varm_topop_1000 | 1000 | 717 | −24 % |
| flad_883 | 1010 | 697 | −27 % |

Modellen siger altså «ca. 700 minutter» næsten uanset kurven. Fejlen ligger ikke
i regnestykket, men i **hvornår** tallet gemmes: 40 minutter inde er der kun en
stigning at gå efter, ikke en top eller et fald.

Det sidste rolige bud rammer derimod inden for −1 … +7 % på seks af de otte
kurver — appen *kan* følge fyringen, men det er det første bud, `braende;dom`
måler på. Det er derfor medianen i dommen ikke bliver bedre, selv om
nedtællingen bliver det.

## 2. En flad top bliver kaldt «pillefyr» efter 15 minutter

`kold_start_700`, med pillefyret slukket (`state_9`, 0 kW):

```
130  77.4  ja  -        min=631
140  77.5  ja  -        min=626
150  77.5  nej pellet   min=-        <- her opgives estimatet
160  77.2  nej pellet   min=-
170  76.6  nej pellet   min=-
180  75.9  nej pellet   min=-
190  75.3  nej pellet   min=-
200  75.0  nej pellet   min=-
210  74.9  ja  -        min=50        <- og kommer igen med et nyt tal
```

Årsagen står i `WoodFire` omkring linje 336: `looksLikePellet` er sand, når
amplituden er under `min(swingLimit, 1.2)`, der ikke er nogen stigning, og
fyret ikke er ved at brænde ud. Holder det i 15 minutter, returneres
`reason(out, "pellet")`.

På et rigtigt fyr betyder det, at en top, der ligger stille i et kvarter —
fx mens kedlen varmer huset op — sætter estimatet ud af spil. I simuleringen
varede det 60 minutter, og da det kom tilbage, var tallet 50 minutter.

## 3. Nedtællingen går i bund 220 minutter før fyringen slutter

`flad_883`, som netop er den fælde, 6/12 ramte (883 min «flad» slutning mod
1005 min rigtig):

```
740  61.8  ja  -   min=42
760  61.7  ja  -   min=20
780  61.6  ja  -   min=7
790  61.6  ja  -   min=1     <- bunden, mens temperaturen stadig er 61,6
...
910  62.0  ja  -   min=276   <- braende;slip;fra=1;til=276;grund=kurve;holdt=20min
1010 59.7  nej below
```

Mekanismen er `braende;daempet`-kæden, der tager 12 % ad gangen hvert tjek:
102 → 90 → 78 → 66 → 54 → 42 → 30 → … → 1. Når kurven ligger stille omkring
61 grader, bliver tallet altså dæmpet ned til bunden, og der står «1 min» i
140 minutter.

Det bryder det krav, der står i `AGENTS.md`: *at nedtællingen aldrig naar nul,
mens fyret er over tom-graensen.* 5.54-slippet redder den til sidst
(`fra=1;til=276` efter 20 minutter), men det kommer 220 minutter for sent.

## 4. Dommen kan ikke bruges som facit i en enkelt kørsel

`braende;dom` tager de fem nyeste fyringer med et bud. Med seed ligger de gamle
bud fra telefonen (632, 238, 340) i listen og giver 59 %, 278 % og 142 %.
Derfor står dommen på `median=100` i næsten alle kørsler, uanset hvordan den nye
kurve klarede sig. Brug kolonnen **Fejl** (det gemte bud mod kurvens facit) —
den hører til den kurve, der blev afspillet.

## Hvad der stadig ikke kan simuleres

- **Vejret.** `allowNetwork=false`, så udetemperatur og vind er `NaN`, og
  estimatet regner uden dem. På telefonen indgår DMI's prognose.
- **Pillefyret som varmekilde.** Kurven kan sætte `state_5`/`kw`, men
  simuleringen lægger ikke pillefyrets egen varmetilførsel oveni kurven.
- **Historikken er delvist rekonstrueret.** Varighederne er de rigtige; top,
  stigning, fald og forløb er typiske værdier, fordi 24-timers-loggen ikke har
  dem pr. fyring.
- **Rigtige ure.** Alt kører på et sat ur, så tidsstemplerne i logudskriften er
  simuleringens, ikke telefonens.
