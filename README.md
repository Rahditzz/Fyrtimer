# Fyrtimer

Lille lokal app til et **Blackstar pillefyr med Styring v7** på StokerCloud: bed fyret
tænde i et valgt antal minutter — og appen slukker det igen, når tiden er gået.

## Kom i gang

```bash
python app.py
```

Åbn derefter <http://127.0.0.1:8770/>.

Første gang skal du under **Indstillinger** skrive dit StokerCloud-brugernavn (og
adgangskode, hvis du bruger det). Det gemmes lokalt i `config.json`, som er undtaget i
`.gitignore`. Klik **Gem og test forbindelse** — status for fyret skulle nu dukke op.

Kræver kun Python 3.9+ (testet med 3.13). Ingen pip-pakker.

## Sådan virker det

1. Appen logger ind på StokerCloud og henter et token.
2. Du vælger et antal minutter (fx 60) og trykker **Tænd**.
3. Appen sender `misc.start` til styringen og gemmer sluttiden i `state.json`.
4. En baggrundstråd tjekker hvert 5. sekund. Når tiden er gået, sendes `misc.stop`,
   og fyret slukkes.
5. Hvis et stop fejler (netværk/StokerCloud), prøves der igen hvert 15. sekund indtil
   det lykkes — sluttiden ligger fast, så appen giver ikke op.

Appen skal køre, mens timeren løber. Genstartes den, mens timeren er aktiv, overtager
den den gemte sluttid fra `state.json`.

**Stop nu** slukker fyret med det samme. **Lad den køre** annullerer kun timeren, så
fyret fortsætter indtil du stopper det selv.

## API'et der bruges

StokerCloud har ikke et officielt dokumenteret API; appen bruger de samme kald som
open source-integrationerne (fx `chaichuk/stokercloud_write` og
`KristianOellegaard/stokercloud-client`):

| Formål | Kald |
| --- | --- |
| Login | `GET /v2/dataout2/login.php?user=<bruger>&password=<kode>` → `{"token": ...}` |
| Status | `GET /v2/dataout2/controllerdata2.php?token=<token>` |
| Start | `POST /v2/dataout2/updatevalue.php?name=misc.start&token=<token>`, body `value=1` |
| Stop | `POST /v2/dataout2/updatevalue.php?name=misc.stop&token=<token>`, body `value=1` |

Tokenet udløber efter et stykke tid; appen logger automatisk ind igen og prøver kaldet
en gang mere. Der findes ingen "kør i X minutter"-funktion i API'et — derfor er
timeren implementeret i appen.

Felterne i `controllerdata2.php` kan variere lidt mellem styringer. Appen læser dem
forsigtigt (`miscdata.running`, `miscdata.state`, `frontdata` med id'er som `boilertemp`
og `-wantedboilertemp`) og falder tilbage til en dybdesøgning. **Vis rå controllerdata**
i indstillingerne viser det fulde JSON-svar, hvis et felt mangler.

## Endpoints i appen

| Metode | Sti | Beskrivelse |
| --- | --- | --- |
| `GET` | `/api/status` | Fyrstatus, aktiv timer og konfiguration |
| `GET` | `/api/raw` | Rå JSON fra styringen |
| `POST` | `/api/run` | `{"minutes": 60}` — tænd og sæt sluttid |
| `POST` | `/api/stop` | Sluk nu |
| `POST` | `/api/cancel` | Annullér timer, lad fyret køre |
| `POST` | `/api/config` | `{"user": "...", "password": "..."}` |

Serveren lytter kun på `127.0.0.1`. Porten kan ændres med `--port` eller `PORT`.

## Sikkerhed og forbehold

- Login-oplysningerne ligger i klartekst i `config.json` på din maskine — del den ikke.
- Appen er beregnet til at køre lokalt; eksponér den ikke på internettet.
- StokerCloud-API'et er uofficielt og kan ændre sig uden varsel.
- Brug appen med omtanke: den tænder og slukker for rigtigt udstyr.
