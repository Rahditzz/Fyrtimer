# Rigtige træk pr. fyring (fra log-historikken)

Udtrukket af **94 git-versioner** af `logs/fyrtimer-log.txt`
(`git log --all --format=%h -- logs/fyrtimer-log.txt`) ved at samle alle linjer

```
optænding;udfald=<min>;bud=<min>;top=<K>;start=<K>;stigning=<K>;fald1t=<K>;aftapninger=<n>;flad=<0/1>
```

og koble dem til `braende;laert;grund=…;bud=…;min=…;start=<epoch>;…`.

**20 unikke payloads** blev fundet. Efter at dobbeltmålinger af samme fyring er
slået sammen (883/1005, 869/966, 632/754, 600/695, 760/763) står der **15
distinkte fyringer med målte træk** — nok til at `LEARN_COUNT = 15` nås, så
`WoodModel.predict` skifter fra vægtet gennemsnit til den lineære model.

| Varighed | Bud | Top | Start | Stigning | Fald/time | Start (epoch) |
|---|---|---|---|---|---|---|
| 1005 | 632 | 80 | 45 | 35 | −6 | 1796566386 |
| 899 | 238 | 76 | 38 | 38 | −5 | 1796505668 |
| 823 | 340 | 76 | 50 | 26 | −5 | 1796510214 |
| 966 | 601 | 79 | 54 | 25 | −16 | 1796308698 |
| 847 | 0 | 81 | 49 | 32 | −1 | 1796229309 |
| 763 | 631 | 77 | 25 | 52 | −6 | 1796455084 |
| 698 | 631 | 77 | 34 | 43 | −6 | 1796458806 |
| 680 | 631 | 77 | 41 | 36 | −6 | 1796459888 |
| 763 | 801 | 74 | 27 | 48 | −2 | 1796386265 |
| 721 | 801 | 75 | 46 | 29 | −3 | 1796388544 |
| 695 | 801 | 75 | 43 | 32 | −2 | 1796390164 |
| 357 | 325 | 74 | 44 | 31 | −3 | 1796284804 |
| 307 | 325 | 74 | 46 | 29 | −3 | 1796287716 |
| 754 | 537 | 80 | 69 | 11 | −14 | 1796234945 |
| 490 | 0 | 78 | 43* | 41 | −4 | 1796147465 |

\* den ene gættede værdi: fyringen på 490 minutter har ingen logget
starttemperatur, så gennemsnittet (43) er brugt. `udetemperatur` og `vind`
logges ikke pr. fyring og er sat til 4,0 og 2,5 for alle — det er den anden
begrænsning i forsøget, fordi `WoodModel.features` bruger dem.

Fem ældre fyringer (315, 581, 677, 822, 840) ligger uden for log-historikken og
har ingen målte træk; de indgår ikke i `seed-real`.

## Kørsel: `--seed-real`

```
bash tools/sim/run.sh curves/<kurve>.csv --seed-real
```

Med 15 seedede fyringer + kurvens egen = **komplet=16**, så den lineære model er
aktiv. Det tidlige bud (gemt 30-40 min inde):

| Kurve | Facit | Lært varighed | Første bud | Fejl |
|---|---|---|---|---|
| kold_start_700 | 700 | 750 | 233 | −67 % |
| tapning_midt | 750 | 800 | 233 | −69 % |
| pille_stadig_60 | 800 | 800 | 248 | −69 % |
| sving_omkring_60 | 640 | 670 | 234 | −63 % |
| lille_fyld_357 | 350 | 400 | 250 | −29 % |
| paafyldning_300 | 910 | 950 | 234 | −74 % |
| flad_883 | 1010 | 1060 | 234 | −77 % |
| varm_topop_1000 | 1000 | 1050 | 251 | −75 % |

## Konklusion

**Nej — det tidlige bud ændrer sig ikke fra kurve til kurve.** Med målte træk
ligger det på **233-251 minutter** for alle otte kurver, altså ±4 %, mens de
sande varigheder spænder fra 350 til 1010 minutter (3×). Det gælder begge
modeller:

- vægtet gennemsnit (komplet < 15): **697 min** til alle kurver,
- lineær model (komplet ≥ 15, målte træk): **233-251 min** til alle kurver.

Årsagen er, at de træk modellen måler på — top, stigning, starttemperatur,
fald — er næsten ens for alle kurver på det tidspunkt, hvor buddet gemmes
(30-40 min inde). Det, der skiller en fyring på 350 fra en på 1000, er hvor
hurtigt temperaturen falder **senere**, og den information findes ikke endnu.

Derfor kan 15 %-kriteriet ikke opfyldes af det tidlige bud, uanset hvor pænt
gennemsnittet eller den lineære model er regnet. Kriteriet kan kun opfyldes, hvis
det måles på det bud, appen giver, når fyringen har en form (det «rolige» bud),
eller hvis buddet må skrives igen, når fyringen udvikler sig.

Bemærk også niveauet: den lineære model giver ca. 233 min, hvor gennemsnittet gav
697 — altså markant for kort. Med kun 15 fyringer og to felter (vejr) holdt
konstante er det et usikkert fit, men det er værd at vide, at skiftet ved
komplet=15 ikke nødvendigvis gør det tidlige bud bedre.
