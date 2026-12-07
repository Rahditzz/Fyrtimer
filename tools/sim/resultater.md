# Simuleringsresultater

Koert med `py -3 tools/sim/run_all.py` (samme som

`bash tools/sim/run.sh curves/<fil>.csv [--no-seed]` for hver kurve).

Kolonneme: **bud** er det foerste bud, appen gemte (det fejlen maales

paa), **inde** er hvor mange minutter inde i fyringen det blev gemt,

**fejl** er buddets afvigelse fra kurvens facit i procent, **sidste** er

det sidste rolige bud foer fyringen sluttede.


## Med seed

| Kurve | Facit (min) | Foerste bud | ved inde | Fejl | Sidste bud | Fejl | Dom (median/vaerst) | Slip | Holdt | Loft | Daempet |
|---|---|---|---|---|---|---|---|---|---|---|---|
| flad_883 | 1010 | 697 | 40 | -27 % | 1 | -22 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 2 | 5 | 0 | 7 |
| kold_start_700 | 700 | 697 | 40 | 5 % | 9 | 0 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 1 | 17 | 0 | 9 |
| lille_fyld_357 | 350 | 697 | 40 | 111 % | 34 | 7 % | braende;dom;antal=4;median=103;vaerst=278;graense=15 | 1 | 2 | 0 | 18 |
| paafyldning_300 | 910 | 697 | 40 | -19 % | 10 | -1 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 2 | 6 | 0 | 1 |
| pille_stadig_60 | 810 | 717 | 30 | -8 % | 9 | -8 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 1 | 18 | 0 | 10 |
| sving_omkring_60 | 640 | 697 | 40 | 15 % | 47 | 6 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 2 | 6 | 0 | 5 |
| tapning_midt | 750 | 697 | 40 | -2 % | 3 | -1 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 3 | 16 | 0 | 17 |
| varm_topop_1000 | 1000 | 717 | 40 | -24 % | 28 | 0 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 2 | 31 | 0 | 9 |

## Uden seed

| Kurve | Facit (min) | Foerste bud | ved inde | Fejl | Sidste bud | Fejl | Dom (median/vaerst) | Slip | Holdt | Loft | Daempet |
|---|---|---|---|---|---|---|---|---|---|---|---|
| flad_883 | 1010 | 50 | 210 | -74 % | 4 | -13 % | braende;dom;antal=1;median=720;vaerst=720;graense=15 | 2 | 18 | 24 | 8 |
| kold_start_700 | 700 | 50 | 210 | -63 % | 9 | 0 % | braende;dom;antal=1;median=720;vaerst=720;graense=15 | 1 | 14 | 24 | 8 |
| lille_fyld_357 | 350 | 10 | 180 | -46 % | 5 | -1 % | - | 1 | 3 | 5 | 7 |
| paafyldning_300 | 910 | 50 | 210 | -71 % | 10 | -1 % | braende;dom;antal=1;median=1460;vaerst=1460;graense=15 | 2 | 4 | 7 | 0 |
| pille_stadig_60 | 810 | 50 | 220 | -67 % | 9 | -8 % | braende;dom;antal=1;median=840;vaerst=840;graense=15 | 1 | 12 | 23 | 8 |
| sving_omkring_60 | 640 | 50 | 210 | -59 % | 47 | 6 % | braende;dom;antal=1;median=860;vaerst=860;graense=15 | 2 | 6 | 2 | 4 |
| tapning_midt | 750 | 50 | 210 | -65 % | 45 | 5 % | braende;dom;antal=1;median=800;vaerst=800;graense=15 | 4 | 15 | 16 | 18 |
| varm_topop_1000 | 1000 | 50 | 240 | -71 % | 28 | 0 % | braende;dom;antal=1;median=1180;vaerst=1180;graense=15 | 1 | 28 | 31 | 7 |

## Saadan laeses tabellen

- **Uden seed** er historikken tom: estimatet staar `provisional` i over

  to timer, og det foerste gemte bud kommer sent og lavt. Det er ikke en

  fejl i kurven, men en anden tilstand end telefonen.

- **Med seed** staar modellen som i drift: 13 fyringer, komplet=13,

  skaevhed 0,25 og svinggraense 1,10.

- `Slip`/`Holdt`/`Loft`/`Daempet` er antal loglinjer af hver slags i

  simuleringen. `Slip` > 0 betyder, at klampen gav efter for kurven.

## Med rigtige traek (--seed-real, 15 loggede fyringer, komplet=16)

Historikken er her seedet med de traek, appen selv har logget (top, stigning,
fald, starttemperatur) fra alle git-versioner af loggen - se seed-real.md.

| Kurve | Facit (min) | Laert varighed | Foerste bud | Fejl | Total ved bud |
|---|---|---|---|---|---|
| kold_start_700 | 700 | 750 | 233 | -67 % | 273 |
| tapning_midt | 750 | 800 | 233 | -69 % | 273 |
| pille_stadig_60 | 810 | 800 | 248 | -69 % | 278 |
| sving_omkring_60 | 640 | 670 | 234 | -63 % | 274 |
| lille_fyld_357 | 350 | 400 | 250 | -29 % | 290 |
| paafyldning_300 | 910 | 950 | 234 | -74 % | 274 |
| flad_883 | 1010 | 1060 | 234 | -77 % | 274 |
| varm_topop_1000 | 1000 | 1050 | 251 | -75 % | 291 |

Det tidlige bud ligger paa 233-251 min for ALLE kurver (+/-4 %), mens facit
spaender 350-1010 min. Baade vaegtet gennemsnit (697 min) og den lineære
model (233-251 min) er altsaa praktisk taget konstante - se konklusionen i
seed-real.md.


## 5.59: roligt bud - foer og efter

Koert 7/12 efter 5.59 med `bash run.sh curves/<fil>.csv --seed-real`.
"Foerste" er det bud appen gemmer ca. 30-40 min inde (gennemsnit eller
lineaer model). "Roligt" er buddet fra `braende;bud;igen`, gemt naar
fyringen er mindst 180 min inde - det er den samlede laengde fra ankeret,
sa den kan holdes direkte op mod facit.

| Kurve | Facit | Foerste bud | Fejl | Roligt bud | ved inde | Fejl |
|---|---|---|---|---|---|---|
| flad_883 | 1010 | 234 | -73 % | 707 | 240 | **-30 %** |
| kold_start_700 | 700 | 233 | -61 % | 677 | 240 | **-3 %** |
| lille_fyld_357 | 350 | 250 | -17 % | 370 | 180 | **+6 %** |
| paafyldning_300 | 910 | 234 | -70 % | 707 | 240 | **-22 %** |
| pille_stadig_60 | 810 | 248 | -66 % | 773 | 230 | **-5 %** |
| sving_omkring_60 | 640 | 234 | -57 % | 639 | 240 | **0 %** |
| tapning_midt | 750 | 233 | -64 % | 716 | 250 | **-5 %** |
| varm_topop_1000 | 1000 | 251 | -71 % | 1019 | 250 | **+2 %** |

Median af det rolige buds fejl: **5 %** (6 af 8 under 15 %, to over 25 %:
flad_883 -30 % og paafyldning_300 -22 %). Det foerste bud ligger paa 233-251
min for alle otte kurver, mens facit spænder 350-1010.

Med standard-seed (13 fyringer, gennemsnitsmodel) giver det rolige bud
-30, -8, +61, -22, -5, +8, -6 og +3 % - median 8 %. Det er den samme
ordensstoerrelse: det rolige bud kan maales, det foerste kan ikke.

`braende;dom` viser nu begge tal, fx
`ro_antal=1;ro_median=50;ro_vaerst=50`. Bemærk at dommen maaler mod den
laerte varighed (simuleringen laerte 1060 min for flad_883 mod kurvens 1010),
mens tabellen ovenfor maaler mod kurvens facit.

## 5.60: kurvens tal foer klampen

5.59 blev maalt igen med den rettede betingelse. Klampen holder nu i 7 af de
8 kurver (holdt=ja paa linjen), og det rolige bud skrives alligevel:

| kurve | facit | roligt bud | fejl |
|---|---|---|---|
| sving_omkring_60 | 640 | 693 | +8 % |
| kold_start_700 | 700 | 644 | -8 % |
| tapning_midt | 750 | 708 | -6 % |
| pille_stadig_60 | 810 | 770 | -5 % |
| flad_883 | 883 | 707 | -20 % |
| paafyldning_300 | 910 | 707 | -22 % |
| varm_topop_1000 | 1000 | 1074 | +7 % |
| lille_fyld_357 | 350 | 370 | +6 % (holdt=nej) |

Medianfejl 8 %, vaerst 22 %. Foer 5.60 blev der slet ikke skrevet et roligt
bud, naar klampen holdt - altsaa i 7 af 8 fyringer.
