# Syntetiske brændefyrings-kurver

Kurverne er lavet til at prøve estimatet uden at vente på vejr og fyring. De er
**ikke** målte fyringer — de er former efter de forløb, appen selv har målt, så
klamp, slip, anker, påfyldning og flad slutning kan afprøves på kendte svar.

Format: `minut;temperatur`, 10-minutters skridt, `#`-linjer er metadata.
`varighed_minutter` i hovedet er **facit**: det første punkt, hvor temperaturen
er under 60 og bliver der. Kurven fortsætter 60 min efter, så udfaldet kan måles.

| Fil | Start | Top | Facit | Tester |
|---|---|---|---|---|
| `kold_start_700.csv` | 45,0 | 78,3 | 700 min | Grundforløbet: kold start, normal fyldning (appens 698/763 min) |
| `varm_topop_1000.csv` | 46,0 | 80,1 | 1000 min | Varm top-op med lang ulmefase — fyringen der gav median 59 % fejl |
| `lille_fyld_357.csv` | 46,0 | 71,8 | 350 min | Lille fyldning, hurtigt fald (appens 357 min) |
| `paafyldning_300.csv` | 45,0 | 84,5 | 910 min | Påfyldning midt i fyringen: spring på 12 K ved 300 min |
| `flad_883.csv` | 45,0 | 78,2 | 1010 min | Faldet flader ud omkring 61–62 K — en «flad slutning» ville sige 883 min |
| `pille_stadig_60.csv` | 50,0 | 80,3 | 810 min | Pillefyret holder 50 K i 60 min, derefter tager brændet over |
| `sving_omkring_60.csv` | 45,0 | 78,2 | 640 min | Svinger 57–63 K omkring grænsen i to timer (klamp og slip) |
| `tapning_midt.csv` | 45,0 | 78,3 | 750 min | Varmtvandstapning: 6 K fald ved 400 min og genopbygning |

## Hvad det rigtige svar er

**Varigheden** er det entydige facit: minuttet hvor kurven krydser under 60 og
bliver der. Det er den samme definition appen bruger, når den lærer en fyring
(`braende;laert;min=`).

**Buddet** er derimod et bud, ikke et facit. Det, der kan måles, er om *buddets
sluttidspunkt* holder: `vist bud + minutter inde i fyringen ≈ facit`. Et bud på
500 min efter 200 min er lige så rigtigt som 300 min efter 400 min — begge
peger på 700.

Tolerancer, som simulatoren bør dømme efter (samme kriterium som appen selv
måler, 15 %):

- **Ved 30 min:** buddets sluttidspunkt inden for ±25 % af facit. Tidligt i
  forløbet er toppen ikke sat, og spredningen på det samme fyr er 9 %.
- **Ved 120 min:** ±15 %.
- **Ved slutningen:** den viste nedtælling skal ramme 0 inden for ±15 % af det
  rigtige udfald — og må aldrig nå 0, mens temperaturen stadig er over 60.

## Kurve for kurve

**`kold_start_700`** — referenceforløbet. Ingen særlige fælder; hvis denne ikke
kan rammes, er der noget galt i grundmodellen.

**`varm_topop_1000`** — den svære. Starten er varm (46 K), toppen kommer sent
(120 min), og faldet er så langsomt (0,24 K pr. 10 min), at et «hurtigt fald»
eller en stor stigning som lighedstræk trækker buddet mod en kortere fyring.
Det er præcis den, der gav `bud=632; min=1005; fejl=59`.

**`lille_fyld_357`** — kort fyring. Her skal appen ikke holde fast i et langt
bud, fordi historikken overvejende er lange fyringer.

**`paafyldning_300`** — efter springet på 12 K ved 300 min skal fyringen regnes
forlænget, ikke for «ny fyring»: `braende;paafyldt` skal komme, og den viste
nedtælling må gerne stige (5.33/5.51-reglen).

**`flad_883`** — filen hedder 883, fordi det er det tal en flad slutning giver;
facit er 1010. Det er 6/12-fejlen: appen målte 883, rettede til 1005, og
medianen sprang fra 40 til 59. Simuleringen skal vise, at den flade slutning
ikke bliver låst fast som fyringens længde.

**`pille_stadig_60`** — dagens situation: pillefyret holder 50 K, så appen står
på `reason=pellet` og kan intet se, før brændet løfter temperaturen over
grænsen. Ankeret skal sættes ved overgangen, ikke ved pillefyrets start.

**`sving_omkring_60`** — klamp og slip. Temperaturen krydser grænsen op og ned
flere gange, før den falder endeligt ved 640 min. Et slip må kun komme, når
kurvens tal vedvarende er højere end det viste — ikke ved hvert sving.

**`tapning_midt`** — et fald på 6 K ved 400 min er tapning, ikke udbrændt
brænde. Fyringen skal fortsætte, og nedtællingen må ikke ryge i nul.

## Regenerering

`generate.py` skriver alle otte filer og regner facit ud af de færdige data.
Ret knudepunkterne i scriptet og kør `py -3 generate.py` — så stemmer
`varighed_minutter` altid med kurven, også efter en ændring.
