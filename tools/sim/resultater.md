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
| lille_fyld_357 | 350 | 697 | 40 | 111 % | 34 | 7 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 1 | 2 | 0 | 18 |
| paafyldning_300 | 910 | 697 | 40 | -19 % | 10 | -1 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 2 | 6 | 0 | 1 |
| pille_stadig_60 | 810 | 717 | 30 | -8 % | 9 | -8 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 1 | 18 | 0 | 10 |
| sving_omkring_60 | 640 | 697 | 40 | 15 % | 47 | 6 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 2 | 6 | 0 | 5 |
| tapning_midt | 750 | 697 | 40 | -2 % | 3 | -1 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 3 | 16 | 0 | 16 |
| varm_topop_1000 | 1000 | 717 | 40 | -24 % | 28 | 0 % | braende;dom;antal=4;median=100;vaerst=278;graense=15 | 2 | 31 | 0 | 9 |

## Uden seed

| Kurve | Facit (min) | Foerste bud | ved inde | Fejl | Sidste bud | Fejl | Dom (median/vaerst) | Slip | Holdt | Loft | Daempet |
|---|---|---|---|---|---|---|---|---|---|---|---|
| flad_883 | 1010 | 50 | 210 | -74 % | 525 | 51 % | braende;dom;antal=1;median=1140;vaerst=1140;graense=15 | 2 | 10 | 0 | 0 |
| kold_start_700 | 700 | 50 | 210 | -63 % | 9 | 0 % | braende;dom;antal=1;median=1300;vaerst=1300;graense=15 | 1 | 14 | 0 | 8 |
| lille_fyld_357 | 350 | 10 | 180 | -46 % | 5 | -1 % | - | 1 | 3 | 0 | 7 |
| paafyldning_300 | 910 | 50 | 210 | -71 % | 10 | -1 % | braende;dom;antal=1;median=1720;vaerst=1720;graense=15 | 2 | 4 | 0 | 0 |
| pille_stadig_60 | 810 | 50 | 220 | -67 % | 9 | -8 % | braende;dom;antal=1;median=1420;vaerst=1420;graense=15 | 1 | 12 | 0 | 8 |
| sving_omkring_60 | 640 | 50 | 210 | -59 % | 47 | -2 % | braende;dom;antal=1;median=860;vaerst=860;graense=15 | 2 | 4 | 0 | 4 |
| tapning_midt | 750 | 50 | 210 | -65 % | 3 | -1 % | braende;dom;antal=1;median=1400;vaerst=1400;graense=15 | 4 | 15 | 0 | 10 |
| varm_topop_1000 | 1000 | 50 | 240 | -71 % | 28 | 0 % | braende;dom;antal=1;median=1900;vaerst=1900;graense=15 | 1 | 28 | 0 | 7 |

## Saadan laeses tabellen

- **Uden seed** er historikken tom: estimatet staar `provisional` i over

  to timer, og det foerste gemte bud kommer sent og lavt. Det er ikke en

  fejl i kurven, men en anden tilstand end telefonen.

- **Med seed** staar modellen som i drift: 13 fyringer, komplet=13,

  skaevhed 0,25 og svinggraense 1,10.

- `Slip`/`Holdt`/`Loft`/`Daempet` er antal loglinjer af hver slags i

  simuleringen. `Slip` > 0 betyder, at klampen gav efter for kurven.

## 5.66: parameter-sweep (tools/sim/sweep.py)

Alle 8 kurver koert gennem appens egen kode for hver kombination. `laert-fejl`
er den laerte fyrings varighed mod kurvens facit; `for tidlig` er antal kurver,
hvor fyringen blev lukket mere end 5 % for tidligt.

| hold | smooth | flat | laert median/vaerst | for tidlig |
|---|---|---|---|---|
| 15 | 30 | 180 | 0/19 % | 1 (sving 520 mod 640) |
| **30** | **30** | **180** | **0/0 %** | **0** |
| 45 | 30 | 180 | 0/5 % | 0 |
| 60 | 30 | 180 | 5/14 % | 0 |
| 90 | 30 | 180 | 5/14 % | 0 |
| 30 | 20 | 180 | 0/5 % | 0 (sving 610) |
| 30 | 40 | 180 | 0/0 % | 0 |
| 30 | 30 | 120 | 0/0 % | 0 |
| 30 | 30 | 240 | 0/0 % | 0 |

30 minutter er det eneste hold-vindue, der rammer alle otte kurver praecist.
15 minutter lukker sving-kurven midt i fyringen (520 mod 640), og 45 minutter
og derover flytter slutningen 30-50 min bagud, fordi der ikke er maalt langt
nok efter krydsningen. Udjaevning 30 og flad-vindue 180 staar derfor fast.

Sweepen fandt ogsaa to fejl i selve slutningen, som de rene kurver afsloerer:

- Den flade noodregel doemte paa den UDJAEVNEDE kurve. sving_omkring_60
  svinger 57-63 K, men efter 30-minutters udjaevning ligger den stille, saa
  fyringen blev laert som 480 min (25 % for tidligt). Rettelse: den raa kurve
  skal ogsaa ligge stille i vinduet.
- Den udjaevnede noed-krydsning (uden hold-krav) kunne lukke en fyring, naar
  den raa krydsning endnu ikke havde holdt i 30 min. Rettelse: fjern den, og
  lad den flade regel og den raa krydsning klare det.

## 5.66: sto ej-stress (tools/sim/stress.py)

12 sto ejede udgaver af hver kurve, AR(1) sigma 1,0 K, rho 0,7, en fast
forskydning pr. kurve, og 60 minutters ekstra hale (appen holder ikke op med
at maale, fordi kurven slutter). 8 replikationer x 8 kurver = 64 forloeb pr.
variant.

| variant | maalt | median | 90 % | over 15 % | over 25 % | for tidlig | uden lært |
|---|---|---|---|---|---|---|---|
| 5.66 som bygget | 64 | 4 % | 9 % | 4 | 0 | 9 | 0 |
| + raa krav i flad-slutningen | 62 | 3 % | 9 % | 4 | 1 | 11 | 2 |
| + ogsaa hold paa udjaevnet krydsning | 60 | 3 % | 9 % | 1 | 0 | 9 | 4 |
| **+ ingen udjaevnet noed-krydsning** | **62** | **2 %** | **7 %** | **0** | **0** | **5** | **2** |

Den sidste variant har ingen forloeb over 15 % fejl og halvt saa mange
for-tidlige lukninger. Prisen er 2 af 64 forloeb, hvor fyringen endnu ikke var
laert, da vinduet sluttede - ikke en forkert varighed.
