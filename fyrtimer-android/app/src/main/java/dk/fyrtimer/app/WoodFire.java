package dk.fyrtimer.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Estimat for, hvornår brændefyret er brændt ud.
 *
 * 5.76: tiden kommer fra de målte fyringer og ikke fra en model. Ankeret er
 * dalen før temperaturen krydser op over tom-grænsen, og længden er p75 af de
 * 8 nyeste målte fyringer (p90 til og med 5.85). Temperaturen bruges kun til at finde ankeret og til
 * at se, at fyret stadig er over grænsen: kurven ligger fladt i flere timer,
 * så hverken dens niveau eller hældning kan sige, hvor længe plateauet holder.
 * Målt på 11 fyringer med fuld kurve giver et faldstal 288 % fejl 120 minutter
 * før slutningen og 21 % 30 minutter før.
 *
 * Historikken gemmes usynligt som "tid:temperatur" i tiendedele, op til et
 * døgn. Den vises ikke i appen, men er det, beregningen bygger på.
 */
final class WoodFire {

    /** Så langt tilbage fittes hældningen. */
    private static final int FIT_MINUTES = 180;
    /** Glidende gennemsnit, der tager toppen af blafrende ild. */
    private static final int SMOOTH_MINUTES = 30;
    /** 5.66: saa laenge skal temperaturen blive under graensen, foer en
     * raa krydsning gaelder som fyringens slutning. */
    private static final int END_HOLD_MINUTES = 30;
    /**
     * 5.85: saa laenge skal temperaturen ligge under graensen, foer et dyk
     * gaelder som et tomt kammer. 13. dec kl. 10.41 forsvandt stroemmen til
     * hele huset: temperaturen faldt fra 75 til 60 K paa ti minutter og var
     * 66 K igen fem minutter senere. Appen skrev alligevel «under graensen»,
     * skjulte uret og lod alarmen ringe. Ti minutter er samme vindue, som
     * ankerlaasen bruger, saa de to regler ikke kan komme i utakt.
     */
    private static final int DIP_MINUTES = 10;
    /** Hældningen til visning regnes over de sidste par timer. */
    private static final int TREND_MINUTES = 120;
    private static final long KEEP_SECONDS = 24L * 3600L;
    /**
     * 5.76: hvor laenge et fyldt kammer kan braende.
     *
     * Kammeret er 114 liter, 0,8 fyldt, med ca. 300 kg stablet braende pr.
     * kubikmeter og 4,0 kWh pr. kg; 0,8 af varmen naar huset. Det er ca. 27 kg
     * og 87 kWh, som ved 5,0 kW varer ca. 1050 minutter.
     *
     * De fem tal var foer fem konstanter og fire metoder. De kan ikke maales
     * hver for sig - kun deres produkt kan - og ±20 % paa effekten flytter
     * loftet 219 minutter. Derfor staar de nu som ét tal med regnestykket i
     * kommentaren. Loftet har aldrig kappet en maalt fyring: den laengste er
     * 1026 minutter, og den er selv ca. 145 minutter for lang.
     */
    private static final int MAKS_MINUTTER = 1050;

    /** Saa et dyk ikke skrives i loggen ved hvert eneste tjek. */
    private static long dipLoggedAt;

    /**
     * Pillefyret melder 0 kW, når det ikke kører. Grænsen er sat et stykke over
     * nul, så en lille resting i målingen ikke får brændefyret til at ligne et
     * kørende pillefyr.
     */
    private static final double EFFECT_LIMIT = 1.0;
    /** Et brændefyr varmer hurtigere op end pillefyret (°C pr. minut). */
    private static final double RISE_LIMIT = 0.9;
    /** Saa taet paa tom-graensen skal fyret vaere, foer der advares. */
    private static final double NOTIFY_MARGIN = 12;
    /** Over denne laengde er en fyring som regel fyldt op undervejs. */
    // En fyring over denne graense antages at vaere fyldt op undervejs, og saa
    // flyttes ankeret til den sidste paafyldning. Graensen var 12 timer, men
    // 3/12 varede en fyring fra 16.54 til 07.21 (867 min) uden en eneste
    // paafyldning - den blev derfor laert fra et falsk spring kl. 19.09 og
    // endte 13 % for kort. En varm kedel og mildt vejr holder braendet laenge,
    // saa graensen skal ligge over det, en enkelt fyldning kan brænde.
    private static final int LONG_BURN_MINUTES = 18 * 60;
    /** Laengste optaending, der gemmes - telefonen har alligevel kun et doegn. */
    private static final int MAX_LEARN_MINUTES = 24 * 60;
    private WoodFire() {
    }

    /**
     * Gemmer en måling og regner et nyt estimat. Pillefyrets effekt i kW
     * afgør, hvem der varmer: 0 kW betyder, at det er brændet.
     */
    static synchronized JSONObject sample(Context context, double boilerTemp, boolean allowNetwork,
            double effectKw, double dhwTemp) {
        return sample(context, boilerTemp, allowNetwork, effectKw, dhwTemp, "", null, null, null);
    }

    /**
     * Samme, men med fyrets egen tilstand og pilleforbruget med. De skrives kun
     * i loggen endnu - afgørelsen af, hvem der varmer, er uændret, så dagens
     * målinger kan sammenlignes med de foregående.
     */
    static synchronized JSONObject sample(Context context, double boilerTemp, boolean allowNetwork,
            double effectKw, double dhwTemp, String state, Double pct, Double hopper,
            Double hopper24) {
        long now = System.currentTimeMillis() / 1000L;
        double pctValue = pct == null ? Double.NaN : pct;
        double hopperValue = hopper == null ? Double.NaN : hopper;
        double hopper24Value = hopper24 == null ? Double.NaN : hopper24;
        if (!Double.isNaN(dhwTemp)) {
            double previous = TimerStore.woodDhwLast(context);
            if (!Double.isNaN(previous) && dhwTemp < previous - 2) {
                // Et fald i varmtvandstemperaturen betyder, at der er tappet vand,
                // og så skal fyret yde mere for den samme optænding.
                TimerStore.addWoodDhw(context, now);
            }
            TimerStore.setWoodDhwLast(context, dhwTemp);
        }
        Samples samples = Samples.load(context);
        int loaded = samples.at.size();
        samples.add(now, boilerTemp);
        samples.prune(now - KEEP_SECONDS);
        samples.save(context);
        // Skulle der nogen sinde blive faerre punkter, skal det kunne ses i loggen.
        if (samples.at.size() < loaded) {
            Diag.log(context, "braende;historik;foer=" + loaded + ";efter=" + samples.at.size());
        }

        JSONObject weather = null;
        try {
            weather = Weather.get(context, allowNetwork);
        } catch (Exception ignored) {
            // Uden vejr regnes der på den målte hældning alene.
        }
        // 6.11: gem svaret, saa fyringens middel-vejr kan regnes ud bagefter.
        Weather.remember(context, weather);

        JSONObject previous = TimerStore.woodEstimateJson(context);
        // Flere tjek kan falde i samme sekund, fx naar appen og baggrunden
        // spoerger samtidig. Foer regnede hvert af dem et nyt bud, saa tallet
        // sprang, selv om fyret stod stille. Der regnes derfor hoejst én gang i
        // minuttet; maalingen gemmes stadig hver gang.
        long made = previous.optLong("updated", 0L);
        if (made > 0 && now - made < 20
                && previous.optInt("threshold", -1) == TimerStore.woodEmptyTemp(context)) {
            return previous;
        }
        JSONObject estimate = estimate(context, samples, weather, effectKw, boilerTemp, state,
                pctValue, hopperValue, hopper24Value);
        // Et tjek uden bud maa ikke smide den laaste laengde og paafyldningen
        // vaek - saa ville det samme paafyld blive talt med igen ved næste tjek.
        keepState(previous, estimate);
        try {
            estimate.put("updated", now);
        } catch (JSONException ignored) {
            // Kan ikke ske med disse typer.
        }
        TimerStore.setWoodEstimate(context, estimate.toString());
        logTransition(context, previous, estimate, boilerTemp, effectKw, weather, state,
                pctValue, hopperValue);
        if (TimerStore.woodNotifyOn(context)) {
            maybeNotify(context, estimate, boilerTemp);
        }
        return estimate;
    }

    /**
     * 5.76: den simple beregning.
     *
     * Tre tal og én regel: ankeret, laengden og - til sidst - faldet.
     *
     * Laengden er p75 af de 8 nyeste maalte fyringer (5.86; p90 foer). Den er
     * ikke praecis, og
     * det kan den ikke blive: de maalte fyringer er 357-1026 minutter, og
     * kurven ligger fladt paa 70-73 K i 400-700 minutter. Maalt paa de 11
     * fyringer med fuld kurve giver et rent faldstal 288 % fejl 120 minutter
     * foer slutningen og 21 % 30 minutter foer. Derfor baerer historikken
     * tallet, og faldet maa kun forkorte det til sidst.
     *
     * Ankeret findes med to regler: krydsningen op over tom-graensen bekræfter,
     * at der er en ny fyring, og starten laegges ved det laveste punkt i de 120
     * minutter foer. Maalt mod kurvens knaek: median 6 minutter, p90 15.
     *
     * Alt det andet - den linexaere model, lighedskernen, forloebskurven,
     * skaevheden, fremskrivningen, klampen og fejlbaandet - er fjernet. Det
     * styrede 53 tal, og kun 3 af dem havde en loglinje, hvor de beviseligt
     * flyttede noget.
     */
    private static JSONObject estimate(Context context, Samples samples, JSONObject weather,
            double effectKw, double boilerTemp, String state, double pct, double hopper,
            double hopper24) {
        JSONObject out = new JSONObject();
        int threshold = TimerStore.woodEmptyTemp(context);
        long now = System.currentTimeMillis() / 1000L;
        try {
            out.put("threshold", threshold);
            List<Long> times = new ArrayList<>();
            List<Double> values = new ArrayList<>();
            // Punkter efter "nu" kan kun komme fra grafen, hvis uret ikke stemmer.
            samples.copyBetween(now - FIT_MINUTES * 60L, now, times, values);
            if (times.size() < 4
                    || times.get(times.size() - 1) - times.get(0) < 10 * 60L) {
                if (boilerTemp <= threshold) {
                    out.put("now", round(boilerTemp, 1));
                    return reason(out, "below");
                }
                return reason(out, "nodata");
            }

            double[] smooth = smooth(times, values, SMOOTH_MINUTES);
            double current = smooth[smooth.length - 1];
            double trend = trendPerMinute(times, smooth, now - TREND_MINUTES * 60L);
            // Er faldet i gang, bruges en kortere udjaevnning, saa tallet ikke
            // halter. Foeleren er hvor fyret staar nu og maa ikke flyttes.
            if (trend * 60.0 < -3.0) {
                current = smooth(times, values, 10)[values.size() - 1];
            }
            if (!Double.isNaN(boilerTemp)) {
                current = boilerTemp;
            }

            List<Long> historyTimes = new ArrayList<>();
            List<Double> historyValues = new ArrayList<>();
            samples.copyBetween(now - KEEP_SECONDS, now, historyTimes, historyValues);
            double[] historySmooth = smooth(historyTimes, historyValues, SMOOTH_MINUTES);
            long lastUp = lastUpCross(historyTimes, historySmooth, threshold);

            out.put("now", round(current, 1));
            out.put("trend", round(trend * 60.0, 1));
            out.put("margin", round(current - threshold, 1));
            out.put("samples", times.size());
            if (!Double.isNaN(effectKw)) {
                out.put("kw", round(effectKw, 1));
            }
            if (state != null && !state.isEmpty()) {
                out.put("state", state);
            }
            if (!Double.isNaN(pct)) {
                out.put("pct", Math.round(pct));
            }
            if (!Double.isNaN(hopper)) {
                out.put("hopper", round(hopper, 1));
            }
            if (!Double.isNaN(hopper24)) {
                out.put("hopper24", round(hopper24, 1));
            }

            // Pillefyrets tilstand og effekt er det sikreste svar: koerer det,
            // er det ikke braendet, der varmer. Det er den eneste grund til at
            // opgive estimatet - en flad kurve er ikke et pillefyr.
            if (isPelletState(state)
                    || (!Double.isNaN(effectKw) && effectKw > EFFECT_LIMIT)) {
                // 5.84: mens pillen varmer, siger temperaturen intet om braendet.
                // Tiden gemmes, for et anker maa ikke ligge foer den sidste gang,
                // pillen drev fyret. 13. dec blev fyret taendt kl. 08.17, men
                // ankeret faldt kl. 07.25, fordi hele den flade kurve under
                // pilledriften laa inden for 1 K af bunden - og saa viste uret
                // 52 minutter for meget fyringen igennem.
                if (now - TimerStore.woodPelletAt(context) >= 60) {
                    TimerStore.setWoodPelletAt(context, now);
                }
                return reason(out, "pellet");
            }

            double outdoor = weather == null ? Double.NaN : weather.optDouble("out", Double.NaN);
            double wind = weather == null ? Double.NaN : weather.optDouble("wind", Double.NaN);
            if (!Double.isNaN(outdoor)) {
                out.put("out", round(outdoor, 1));
            }
            if (!Double.isNaN(wind)) {
                out.put("wind", round(wind, 1));
            }

            // Laeringen skal koere, ogsaa naar fyringen er braendt ud.
            learnHistory(context, historyTimes, historyValues, threshold, outdoor, wind, true);

            // ---- ankeret: én laas, to regler ----
            long anchor = TimerStore.woodAnchorBurn(context);
            // Laasen slippes, naar temperaturen har ligget under graensen i ti
            // minutter, eller naar den har siddet i atten timer. Ti og ikke
            // tredive: 9/12 var temperaturen kun tolv minutter under, og den
            // gamle laas blev derfor staaende 14,5 timer ind i den naeste fyring.
            boolean away = now - anchor > 18 * 3600L;
            // Slippet kraever, at laasen er mindst en time gammel, og at
            // temperaturen HAR ligget under graensen i ti minutter. Uden
            // alderskravet blev et nyt anker, der blev sat i bunden foer ilden,
            // sluppet igen med det samme - og saa i det uendelige.
            boolean under = anchor > 0 && now - anchor >= 60 * 60L
                    && current <= threshold
                    && belowWindow(historyTimes, historyValues, threshold, 10);
            long released = 0L;
            if (anchor > 0 && (away || under)) {
                TimerStore.setWoodAnchorBurn(context, 0L);
                Diag.log(context, "braende;anker;slip;fra=" + anchor
                        + ";grund=" + (away ? "gammel" : "ude")
                        + ";under=10;temp=" + round(current, 1));
                released = anchor;
                anchor = 0;
                // Kun et slip, fordi temperaturen gik under graensen,
                // maa give en fortsaettelse. Et anker, der er for gammelt,
                // skal vaek for altid - ellers blev det valgt igen og igen.
                // Fyret skal have braendt for nylig: ellers var der ingen
                // fyring at fortsaette, og et gammelt anker blev genoplivet.
                boolean varm = anyAbove(historyTimes, historyValues, threshold, 120);
                TimerStore.setWoodEndAt(context, away || !varm ? 0L : now);
            }
            if (anchor <= 0 && current > threshold) {
                // 5.77: krydsningen skal vaere fra DENNE fyring. Foer blev den
                // sidste krydsning i doegnet brugt, ogsaa naar den laa for en
                // fyring, der for laengst var slut: 11. dec kl. 10.55 blev
                // kl. 17.32 dagen foer valgt som anker, 1093 minutter inde i
                // den forrige fyring, og uret viste 991 min i stedet for 940.
                // Laa der et punkt paa eller under graensen EFTER krydsningen,
                // er krydsningen ikke starten paa en fyring, der braender nu.
                long belowAt = lastBelowAt(historyTimes, historySmooth, threshold);
                long up = lastUp > 0 && lastUp >= belowAt ? lastUp : belowAt;
                if (up > 0) {
                    // Starten er dalen foer krydsningen, ikke krydsningen selv.
                    long chosen = lowestBefore(historyTimes, historySmooth, up, 120 * 60L);
                    if (chosen <= 0) {
                        chosen = up;
                    }
                    if (chosen > now) {
                        chosen = now;
                    }
                    // 5.84: laa der pilledrift lige foer, var det pillen, der
                    // loeftede kurven. Ankeret flyttes frem til den sidste
                    // maalte pilledrift, saa optaendingen ikke taelles fra en
                    // kold kurve midt i pillefyringen.
                    long pelletAt = TimerStore.woodPelletAt(context);
                    long beforePellet = chosen;
                    if (pelletAt > chosen
                            && now - pelletAt <= (MAKS_MINUTTER + 120) * 60L) {
                        chosen = pelletAt;
                        Diag.log(context, "braende;anker;pille;fra=" + beforePellet
                                + ";til=" + chosen + ";temp=" + round(current, 1));
                    }
                    // Et anker, der er aeldre end det laengste, et kammer kan
                    // braende, kan ikke vaere starten paa en fyring, der er i
                    // gang. Uden kravet blev det samme gamle anker valgt igen
                    // og igen, hver gang laasen blev sluppet.
                    boolean fresh = now - chosen <= (MAKS_MINUTTER + 120) * 60L
                            && chosen > released;
                    if (fresh) {
                        // 5.77: kom temperaturen op igen lige efter et slip,
                        // er det samme fyr, der blev ved med at braende. Uret
                        // fortsaetter fra det gamle anker, saa tallet ikke
                        // springer op. Et nyt fyr taendes senere og begynder
                        // forfra - hvor sent er strammet i 5.87 nedenfor.
                        long ended = TimerStore.woodEndAt(context);
                        long before = TimerStore.woodRiseAnchor(context);
                        // 5.87: en NY fyring skal altid kunne ses. Et dyk maa
                        // kun give en fortsaettelse, naar det er kort og lavt:
                        // inden for en halv time efter slutningen, og uden at
                        // kedlen faldt mere end 5 K under graensen. 13. dec
                        // blev der taendt igen halvanden time efter en fyring,
                        // der var slut, og den gamle regel (to timer) ville
                        // have talt videre paa den gamle fyring: tallet ville
                        // staa timevis for lavt, og den nye fyring ville aldrig
                        // blive maalt. Et rigtigt dyk - som 5.77's atten
                        // minutter - er baade kort og lavt og taeller stadig
                        // som samme fyr.
                        // Dybden maales paa den udjaevnede kurve: et enkelt
                        // stoejpunkt paa 50 K maa ikke goere et rigtigt dyk
                        // til en ny fyring.
                        double lav = ended > 0
                                ? lowestSmooth(historyTimes, historySmooth, ended)
                                : Double.NaN;
                        boolean dyk = ended > 0 && now - ended <= 30 * 60L
                                && before > 0 && before < chosen
                                && now - before <= (MAKS_MINUTTER + 120) * 60L
                                && (Double.isNaN(lav) || lav >= threshold - 5);
                        if (dyk) {
                            Diag.log(context, "braende;anker;fortsaet;fra=" + before
                                    + ";i=stedet=" + chosen + ";sluppet=" + ended);
                            chosen = before;
                        } else if (ended > 0) {
                            // 5.87: baade alderen og dybden skrives, saa graensen
                            // kan justeres efter maalte tilfaelde i stedet for gæt.
                            Diag.log(context, "braende;anker;nyt_fyr;slukket=" + ended
                                    + ";siden=" + Math.round((now - ended) / 60.0) + "min"
                                    + ";dybde=" + (Double.isNaN(lav) ? "?"
                                            : String.valueOf(round(threshold - lav, 1)))
                                    + ";fra=" + before + ";temp=" + round(current, 1));
                        }
                        TimerStore.setWoodEndAt(context, 0L);
                        anchor = chosen;
                        TimerStore.setWoodAnchorBurn(context, chosen);
                        // 6.13: et nyt anker er en ny fyring og skal have et
                        // friskt tal. En fortsaettelse efter et dyk beholder
                        // det gamle, saa tallet ikke springer op.
                        if (!dyk) {
                            TimerStore.setWoodMin(context, chosen, 0);
                        }
                        TimerStore.setWoodRefillAt(context, 0L);
                        // Laeringen bruger samme start som visningen.
                        TimerStore.setWoodRiseAnchor(context, chosen);
                        Diag.log(context, "braende;anker;stigning=" + chosen
                                + ";krydsning=" + lastUp + ";under=" + belowAt
                                + ";valgt=" + chosen + ";vindue=120"
                                + ";temp=" + round(current, 1));
                    } else {
                        Diag.log(context, "braende;anker;nej;valgt=" + chosen
                                + ";krydsning=" + lastUp + ";under=" + belowAt
                                + ";sluppet=" + released + ";temp=" + round(current, 1));
                    }
                }
            }
            if (anchor > 0) {
                out.put("burn_start", anchor);
            }
            if (current <= threshold) {
                // 5.85: se DIP_MINUTES. Har temperaturen kun ligget under
                // graensen i et par minutter, er det stroemmen, pumpen eller
                // et pillefyr - ikke et kammer, der er braendt ud. Saa regnes
                // der videre paa den udjaevnede kurve, og den maalte
                // temperatur staar stadig i «now».
                if (!belowWindow(historyTimes, historyValues, threshold, DIP_MINUTES)) {
                    double curve = historySmooth[historySmooth.length - 1];
                    if (now - dipLoggedAt >= 300) {
                        dipLoggedAt = now;
                        Diag.log(context, "braende;dyk;temp=" + round(current, 1)
                                + ";kurve=" + round(curve, 1)
                                + ";graense=" + threshold);
                    }
                    if (curve > threshold) {
                        current = curve;
                    }
                }
                if (current <= threshold) {
                    return reason(out, "below");
                }
            }
            if (anchor <= 0) {
                // Over graensen uden en krydsning i dognet: der er ingen fyring
                // at maale. Foer blev der regnet paa den gamle laas alligevel.
                return reason(out, "unknown");
            }

            // ---- laengden ----
            List<WoodModel.Burn> burns = WoodModel.load(context);
            out.put("burns", burns.size());
            out.put("complete", WoodModel.completeCount(burns));
            // 5.86: p75 i stedet for p90. Maalt paa 14 rigtige fyringer fra
            // loggens historik (2788 punkter) faldt den middel absolutte fejl
            // fra 168 til 129 min, andelen over 240 min fra 34 til 10 %, og
            // skaevheden fra +137 til +83 min. p70 gav 118 min, men en
            // laengere hale (p90 258 mod 249), saa p75 er det bedste leje.
            // 5.88: den p75 er nu flyttet til det vejr, der er nu, saa raa er
            // grundtallet uden vejr og length er det, der bruges.
            double raa = WoodModel.recentQuantile(burns, 0.75);
            if (Double.isNaN(raa)) {
                return reason(out, "learning");
            }
            // 5.88: vejret flytter laengden, saa et koldt doegn giver et
            // kortere bud. 5.89: vinden er med som vindchill. Uden en maalt
            // udetemperatur er tallet som foer.
            double length = WoodModel.weatherQuantile(burns, 0.75, outdoor, wind);
            if (Double.isNaN(length)) {
                length = raa;
            }
            // 6.14: fyldmaengden. Er fyringen maerket "halv", varer den kortere
            // end historikkens p75 (som mest bestaar af fulde fyr), og buddet
            // skal foele det. Uden maerke er faktoren 1,0 som foer.
            String fyld = TimerStore.woodFillNear(context, anchor);
            double fillFactor = WoodModel.fillFactor(fyld);
            // 5.96: retter sig selv. Loftet er det laengste, anlaegget selv har
            // maalt - ikke regnestykket fra 5.76. Bliver en fyring laengere
            // end det, foelger loftet med op.
            int loft = Math.max(MAKS_MINUTTER, WoodModel.measuredCap(burns));
            // 5.97: skaevheden maales og skrives, men tallet roeres ikke endnu.
            // Paa de 15 rigtige fyringer kunne den ikke maales (ingen af dem
            // har et gemt bud), saa den skal ses i loggen foerst.
            double skaev = WoodModel.bias(burns);
            if (!Double.isNaN(skaev) && Math.abs(skaev) >= length * 0.15
                    && TimerStore.woodSkaevBurn(context) != anchor) {
                TimerStore.setWoodSkaevBurn(context, anchor);
                double forslag = Math.max(60,
                        Math.min(length + skaev * 0.5, raa * 1.8));
                Diag.log(context, "braende;skaevhed;fejl=" + Math.round(skaev)
                        + ";fra=" + Math.round(length) + ";forslag="
                        + Math.round(forslag) + ";n=" + burns.size());
            }
            // 6.14: faktoren ganges foerst her, efter skaevheden er maalt paa
            // den uskalerede laengde.
            length = length * fillFactor;
            int total = (int) Math.round(Math.min(loft, length));
            // Loftet skrives én gang pr. fyring, saa det kan ses, hvad der
            // kappede tallet - og at det er kammeret og ikke historikken.
            if (TimerStore.woodEnergiBurn(context) != anchor) {
                TimerStore.setWoodEnergiBurn(context, anchor);
                Diag.log(context, "braende;loft;til=" + loft
                        + (loft > MAKS_MINUTTER ? ";grund=maalt" : ";grund=kammer"));
            }

            // ---- paafyldning: et nyt kammer, og uret starter forfra ----
            // Paafyldningen skal huskes laengere end de 30 minutter, springet
            // kan maales i. Ellers faldt uret tilbage til ankeret en halv time
            // efter fyldningen, og tallet sprang 300 minutter ned i ét tjek.
            long savedFill = TimerStore.woodRefillAt(context);
            if (savedFill <= anchor) {
                savedFill = 0L;
            }
            long from = Math.max(anchor, savedFill);
            boolean refilled = false;
            long fillAt = fillJumpAt(historyTimes, historyValues, now, anchor,
                    threshold, savedFill);
            if (fillAt > anchor + 60 * 60L && fillAt != savedFill) {
                refilled = true;
                // Én linje pr. paafyldning: springet staar i vinduet ved hvert
                // tjek, saa uden spærren blev samme fyldning skrevet atten gange.
                TimerStore.setWoodRefillAt(context, fillAt);
                from = fillAt;
                Diag.log(context, "braende;paafyldt;for="
                        + Math.round((fillAt - anchor) / 60.0) + "min;temp="
                        + round(current, 1) + ";i=" + Math.round(total));
            }
            double elapsed = Math.max(0, (now - from) / 60.0);
            double margin = current - threshold;
            double rest = total - elapsed;

            // Faldet indgaar ikke i tallet. Den simple regel blev proevet med
            // et faldstal til sidst, men paa en kurve, der svinger omkring
            // graensen, sprang tallet 1 -> 32 -> 438, fordi faldet kun gaelder,
            // mens afstanden er lille. Nu falder tallet altid med uret, og
            // «laengere end maalt» tager over, naar uret lober forbi laengden.
            // Loftet fra kammeret gaelder fra den sidste paafyldning.
            // 5.96: loftet er det maalte, ikke kun konstanten fra 5.76.
            rest = Math.min(rest, Math.max(MAKS_MINUTTER, loft) - elapsed);
            // 5.77: til sidst kan fyrets egen kurve se slutningen. Staar det
            // inden for 12 K af graensen, falder det, og det staar ved det
            // laveste i to timer, saa er tiden til graensen maalbar: afstand
            // divideret med faldet. Loftet maa kun saenke tallet - det er
            // stadig historikken, der baerer det. 11. dec viste appen 702 min
            // tilbage 30 min foer slutningen; loftet giver 41.
            double hale = endGameCap(historyTimes, historyValues, historySmooth,
                    current, threshold, (now - anchor) / 60.0);
            if (!Double.isNaN(hale) && hale < rest) {
                if (rest - hale >= 5) {
                    Diag.log(context, "braende;hale;loft=" + Math.round(hale)
                            + ";fra=" + Math.round(rest) + ";margin="
                            + round(margin, 1) + ";inde=" + Math.round(elapsed) + "min");
                }
                // 5.80: loftet maa hoejst tage halvdelen af den tid, der
                // staar tilbage. 12. dec kl. 17.45 tog det 631 min af 831,
                // 185 min inde i en fyring, der ikke var slut: temperaturen
                // laa paa 67 K og steg igen senere. Halvdelen er maalt bedre
                // end baade 40 % og 60 % (middelfejl 137 mod 139 og 138).
                // 6.05: halvdelen gaelder kun, naar der er tid til et sving.
                // 14. dec kl. 09.33 stod der 32 min, fordi halvdelen af 65 min
                // (32,5) var hoejere end hale (20) - og kedlen var under
                // graensen 2 min efter. Under 3 K til graensen bruges hale som
                // den er, dog aldrig under 10 min.
                double halv = margin > 3.0 ? Math.max(10.0, rest * 0.5) : 10.0;
                rest = Math.min(rest, Math.max(halv, hale));
            }
            // 5.95: taenderne. Bliver hakkenes dybde tre gange i traek
            // stoerre, har tidligere fyringer vist, hvor laenge DE braendte
            // videre fra samme moenster. Svaret er en median og bliver bedre
            // for hver fyring, appen laerer - den er ikke fittet én gang.
            // 5.97: taenderne maales, og forslaget skrives - men tallet roeres
            // ikke. Paa de 15 rigtige fyringer gjorde loftet det vaerre: 126
            // min i middel med det, 115 uden. Moensteret slog til 87-90 min
            // inde med over 700 min tilbage og halverede tallet. Indsamlingen
            // fortsaetter, saa forslaget kan proeves paa flere fyringer.
            String taender = WoodModel.teeth(historyTimes, historyValues, anchor, now,
                    threshold);
            double laert = WoodModel.learnedEnd(burns, taender);
            if (!Double.isNaN(laert) && TimerStore.woodTandBurn(context) != anchor) {
                TimerStore.setWoodTandBurn(context, anchor);
                Diag.log(context, "braende;tand;forslag=" + Math.round(laert)
                        + ";fra=" + Math.round(rest) + ";taender=" + taender
                        + ";inde=" + Math.round(elapsed) + "min");
            }
            // 5.99: toppene maales og skrives, men tallet roeres ikke. Saven paa
            // kurven kommer fra blaeseren, der taender og slukker for at holde
            // temperaturen - den flytter dykket, men ikke toppen. Paa de 15
            // rigtige fyringer faldt toppene 8,8 K mod slutningen, men et fast
            // «4 K under toppen» slog til under opvarmningen (median 671 min
            // tilbage), saa det maa ikke styre tallet endnu.
            // Toppene maales paa en let udjaevning paa 2 minutter — samme som
            // i maalingen (tmp-prove/toppe.py). Baade 5 og 30 minutters
            // udjaevning fladede toppene ud: fyr12 gav 5,3 og 8,5 K i stedet
            // for de 17,7 K, der er maalt paa kurven.
            double[] topSmooth = smooth(historyTimes, historyValues, 2);
            String toppe = WoodModel.tops(historyTimes, topSmooth, anchor, now,
                    threshold);
            if (toppe.isEmpty() && TimerStore.woodTopBurn(context) != anchor) {
                // Et fravalg skal ogsaa kunne laeses, saa «ingen linje» ikke
                // bagefter kan betyde baade «ingen top» og «aldrig maalt».
                // To grunde: for faa maalinger, eller kurven er under graensen.
                String grund = current <= threshold ? "under_graense"
                        : (historyTimes.size() < 5 ? "for_faa_maalinger"
                                : "ingen_top");
                TimerStore.setWoodTop(context, anchor, "nej");
                Diag.log(context, "braende;toppe;nej;grund=" + grund
                        + ";inde=" + Math.round(elapsed) + "min;fra="
                        + Math.round(rest));
            }
            if (!toppe.isEmpty()) {
                String[] dele = toppe.split(";");
                // Der skrives kun, naar faldet aendrer sig med 1 K. Ellers
                // ville hvert lille sving give en linje. Faldet gaar begge
                // veje, saa der kan komme linjer baade op og ned.
                double fald = tal(dele.length > 2 ? dele[2] : "", -1);
                String[] gamle = TimerStore.woodTopText(context).split(";");
                double sidst = TimerStore.woodTopBurn(context) == anchor
                        ? tal(gamle.length > 2 ? gamle[2] : "", -1) : -1;
                // Et fald paa nul siger intet og skrives ikke.
                if (fald >= 1.0 && (sidst < 0 || Math.abs(fald - sidst) >= 1.0)) {
                    TimerStore.setWoodTop(context, anchor, toppe);
                    // 6.01: «top» hed allerede fyringens toptemperatur i
                    // braende;traen, saa felterne her heder hoej/min.
                    Diag.log(context, "braende;toppe;hoej=" + dele[0]
                            + ";sidste=" + (dele.length > 1 ? dele[1] : "-")
                            + ";fald=" + (dele.length > 2 ? dele[2] : "-")
                            + ";hoejmin=" + (dele.length > 3 ? dele[3] : "-")
                            + ";sidstmin=" + (dele.length > 4 ? dele[4] : "-")
                            + ";antal=" + (dele.length > 5 ? dele[5] : "-")
                            + ";temp=" + round(current, 1)
                            + ";margin=" + round(margin, 1)
                            + ";inde=" + Math.round(elapsed)
                            + "min;fra=" + Math.round(rest));
                }
            }
            // 6.05: staar kedlen under graensen, er der ingen tid tilbage at
            // love. Ankeret slippes foerst efter ti minutter, saa et dyk ikke
            // stopper uret - men tallet maa ikke blive staaende paa 32 min,
            // mens temperaturen er under graensen. 14. dec stod tallet stille
            // paa 32 fra kl. 09.33 til 09.44, selv om kedlen var under 60 fra
            // 09.35. Fem minutter under er nok til at slippe tallet, men for
            // lidt til at et kort dyk (13. dec kl. 10.52, eet punkt paa 60)
            // saetter det ned.
            if (margin <= 0
                    && belowWindow(historyTimes, historyValues, threshold, 5)) {
                rest = Math.min(rest, 1.0);
            }
            if (rest < 0) {
                rest = 0;
            }
            int onsket = (int) Math.max(1, Math.round(rest));
            // Tallet maa kun falde midt i en fyring. Et dyk under graensen
            // kunne ellers saette et nyt anker og springe tallet op igen - 11.
            // dec sprang det 18 -> 978 minutter efter et dyk paa atten minutter.
            // Et nyt fyld maa gerne loefte tallet, og en ny fyring maa starte
            // forfra: derfor taelles der kun videre, naar det sidste tal er
            // ungt, og den forrige nedtaelling startede lige foer denne.
            long minBurn = TimerStore.woodMinBurn(context);
            long minAt = TimerStore.woodMinAt(context);
            boolean ung = minAt > 0 && now - minAt <= 60 * 60L;
            boolean near = minBurn > 0 && from >= minBurn
                    && from - minBurn <= 3 * 3600L;
            // 5.78: et gemt nul betyder «ingen vaerdi» - det maa ikke klemme
            // tallet ned paa nul.
            int lastMin = TimerStore.woodMinValue(context);
            boolean hold = !refilled && lastMin > 0 && minAt > 0
                    && (minBurn == from || (ung && near));
            int shown = onsket;
            if (hold) {
                // 6.13: Tallet maa kun falde. Er det raa tal hoejere (vejr,
                // hale-loft der holder op), maa tallet ikke staa stille og
                // vente paa, at det raa tal falder ned igen: det fortsaetter
                // ned med ét minut pr. forloebne minut. Slippet fra 5.78/5.82,
                // der haevede tallet efter 30 minutter, er fjernet.
                long fald = Math.max(0L, (now - minAt) / 60L);
                long fortsat = Math.max(1L, lastMin - Math.min(fald,
                        Math.max(0L, lastMin - 1L)));
                shown = (int) Math.min(onsket, fortsat);
            }
            int over = rest < 1 ? (int) Math.round(elapsed - total) : 0;

            out.put("ok", true);
            out.put("min", shown);
            out.put("over", Math.max(0, over));
            // 5.78: klokkeslaettet hoerer til det tal, der VISES. Foer blev det
            // regnet af det uklemte tal, saa de to dele af samme linje sagde
            // hver sit: «2 t 50 min - kl. 07.30».
            out.put("clock", now + Math.round(shown * 60.0));
            out.put("total", total);
            out.put("burn", Math.round(elapsed));
            // Uret paa skaermen hoerer til fyringen, ikke til paafyldningen.
            out.put("burn_start", anchor);
            if (from != anchor) {
                out.put("fill_at", from);
            }
            out.put("measured", true);
            out.put("learned", burns.size() >= 3);
            out.put("updated", now);
            out.put("conf", "historik");
            // Baandet er p25-p75 af de samme fyringer. Det er bredt, fordi
            // fyringerne er det; det vises derfor kun som tekst.
            // 5.88: baandet bliver ikke flyttet med vejret, saa det klemmer om
            // det viste tal - ellers kunne en kold nat give «14 t 30 min,
            // sandsynligvis 15 t 40 min til 17 t 15 min».
            double[] band = WoodModel.historyBand(burns);
            if (!Double.isNaN(band[0])) {
                // 6.14: baandet foelger samme fyldfaktor som hovedtallet.
                int lav = (int) Math.max(1,
                        Math.round(band[0] * fillFactor - elapsed));
                int hoej = (int) Math.max(1,
                        Math.round(band[1] * fillFactor - elapsed));
                out.put("low", Math.min(lav, shown));
                out.put("high", Math.max(hoej, shown));
            }

            // Hvert skift i det viste tal skal kunne laeses i loggen.
            // 6.13: onsket er det raa tal foer klampen, til det viste. Er de
            // forskellige, kan en undertrykt stigning ses direkte.
            int was = TimerStore.woodMinValue(context);
            if (was != shown) {
                Diag.log(context, "braende;tal;fra=" + was + ";onsket=" + onsket
                        + ";til=" + shown + ";inde=" + Math.round(elapsed) + "min");
            }
            TimerStore.setWoodMin(context, from, shown);
            // Det foerste bud gemmes én gang pr. fyring - det er dét, dommen
            // holder op mod udfaldet.
            if (TimerStore.setWoodBud(context, anchor, shown)) {
                Diag.log(context, "braende;bud;start=" + anchor + ";min=" + shown
                        + ";total=" + total + ";inde=" + Math.round(elapsed) + "min"
                        + ";raa=" + Math.round(raa) + ";ude="
                        + (Double.isNaN(outdoor) ? "?"
                                : String.valueOf(round(outdoor, 1)))
                        + ";vind=" + (Double.isNaN(wind) ? "?"
                                : String.valueOf(round(wind, 1)))
                        + ";fyld=" + (fyld.isEmpty() ? "-" : fyld)
                        + ";faktor=" + round(fillFactor, 2));
            }
            return out;
        } catch (JSONException ignored) {
            // Kan ikke ske med disse typer.
            return reason(out, "nodata");
        }
    }

    /** Bevarer den låste længde og påfyldningen, når et tjek ikke gav et bud. */
    private static void keepState(JSONObject from, JSONObject to) {
        for (String key : new String[]{"burn_start", "total", "fill_at"}) {
            if (to.has(key) || from == null || !from.has(key)) {
                continue;
            }
            try {
                to.put(key, from.opt(key));
            } catch (JSONException ignored) {
                // En enkelt værdi må ikke stoppe tjekket.
            }
        }
    }

    /**
     * Det sted i historikken, hvor temperaturen begyndte at stige drastisk -
     * altså den rigtige optænding. Et brændefyr kan ligge og syde omkring
     * tom-grænsen i lang tid, og før blev optændingen talt fra den krydsning,
     * så både starttemperaturen og stigningen blev målt midt i fyringen.
     * Der ledes efter en stigning på mindst RISE_LIMIT grader pr. minut over
     * fem minutter, og ankeret lægges, hvor stigningen begyndte.
     */
    private static int anchorIndex(List<Long> times, List<Double> values, int up, int threshold) {
        if (up < 1 || values.size() < 4) {
            return -1;
        }
        int trigger = -1;
        for (int i = up; i >= 1; i--) {
            int back = indexBefore(times, i, 5);
            if (back < 0 || times.get(i) - times.get(back) < 4 * 60L) {
                break;
            }
            double rate = (values.get(i) - values.get(back))
                    / ((times.get(i) - times.get(back)) / 60.0);
            if (rate >= RISE_LIMIT) {
                trigger = i;
                break;
            }
        }
        if (trigger < 0) {
            // Et koldt fyr stiger for svagt til at naa RISE_LIMIT: 4/12 gik hele
            // optaendingen fra 26,8 til 67,7 grader med hoejst 0,88 K/min, saa
            // der blev ikke fundet noget spring. Ankeret faldt derfor ved
            // krydsningen kl. 13.59, og den gemte fyring endnu senere - 69 min
            // inde i en fyring, der var taendt kl. 13.07. Uden et spring bruges
            // det koldeste punkt i vinduet foer krydsningen, for det er der,
            // ilden blev taendt.
            return coldStart(times, values, up, threshold);
        }
        // Gå tilbage til det sted, hvor stigningen begyndte.
        int begin = trigger;
        for (int i = trigger; i >= 1 && times.get(trigger) - times.get(i) <= 180 * 60L; i--) {
            int back = indexBefore(times, i, 5);
            if (back < 0) {
                begin = i;
                break;
            }
            double rate = (values.get(i) - values.get(back))
                    / ((times.get(i) - times.get(back)) / 60.0);
            if (rate < RISE_LIMIT / 3.0) {
                begin = i;
                break;
            }
            begin = back;
        }
        // Ankeret skal ligge ved optaendingen, ikke ved den krydsning, hvor
        // temperaturen naaede tom-graensen. 4/12 blev fyret taendt kl. 13.09,
        // men ankeret faldt kl. 13.59 - halvtreds minutter inde i fyringen, og
        // hver maalt fyring blev derfor for kort. Derfor gaaes der tilbage til
        // det koldeste punkt op til halvanden time foer stigningen.
        int cold = begin;
        for (int i = begin; i >= 1 && times.get(begin) - times.get(i) <= 90 * 60L; i--) {
            // Kun saa laenge kedlen var kold. Er den stadig varm, er der fyldt
            // paa et fyr, der braender - og saa maa ankeret ikke flyttes
            // laengere tilbage, for der var ingen optaending at finde.
            if (values.get(i) >= threshold - 10) {
                break;
            }
            if (values.get(i) < values.get(cold)) {
                cold = i;
            }
        }
        // Et spring, der ikke løftede fyret ret langt, er et sving omkring setpunktet og ikke
        // en optænding.
        double low = values.get(cold);
        double high = low;
        for (int i = cold; i <= up; i++) {
            high = Math.max(high, values.get(i));
        }
        if (high - low < 8.0) {
            return -1;
        }
        return cold;
    }

    /**
     * Ankeret, naar der slet ikke er noget spring at maale paa. Findes som det
     * nyeste af de koldeste punkter i vinduet foer krydsningen - der laa fyret
     * koldt, og der blev ilden taendt. Et fyr, der aldrig kom under graensen,
     * har ingen optaending at finde, og saa maa ankeret blive, hvor det var.
     */
    private static int coldStart(List<Long> times, List<Double> values, int up, int threshold) {
        int cold = -1;
        double lowest = Double.POSITIVE_INFINITY;
        long since = times.get(up) - 180 * 60L;
        for (int i = up; i >= 0 && times.get(i) >= since; i--) {
            // Det nyeste af de koldeste punkter: efter en lang pause staar
            // temperaturen stille, og ankeret skal ligge ved optaendingen - ikke
            // tre timer tidligere.
            if (values.get(i) <= lowest) {
                lowest = values.get(i);
                cold = i;
            }
        }
        if (cold < 0 || cold >= up || lowest >= threshold - 10) {
            return -1;
        }
        double high = lowest;
        for (int i = cold; i <= up; i++) {
            high = Math.max(high, values.get(i));
        }
        if (high - lowest < 8.0) {
            return -1;
        }
        return cold;
    }

    /**
     * 5.25: sand naar temperaturen har ligget under tom-graensen i hele
     * vinduet - altsaa naar fyringen er slut. Bruges til at slippe ankerlaasen,
     * saa den naeste optaending maa saette et nyt anker.
     */
    private static boolean belowWindow(List<Long> times, List<Double> values,
            double level, long minutes) {
        if (times.isEmpty()) {
            return false;
        }
        long since = times.get(times.size() - 1) - minutes * 60L;
        for (int j = times.size() - 1; j >= 0 && times.get(j) >= since; j--) {
            if (values.get(j) > level) {
                return false;
            }
        }
        return true;
    }

    /** Indeks for det punkt, der ligger mindst `minutes` minutter før `index`. */
    private static int indexBefore(List<Long> times, int index, int minutes) {
        long want = times.get(index) - minutes * 60L;
        for (int i = index - 1; i >= 0; i--) {
            if (times.get(i) <= want) {
                return i;
            }
        }
        return -1;
    }

    /** Estimatet som det skrives i loggen - uden den interne historik. */
    static JSONObject forLog(Context context) {
        JSONObject estimate = TimerStore.woodEstimateJson(context);
        JSONObject out = new JSONObject();
        Iterator<String> keys = estimate.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if ("hist".equals(key)) {
                continue;
            }
            try {
                out.put(key, estimate.opt(key));
            } catch (JSONException ignored) {
                // En enkelt værdi må ikke stoppe logningen.
            }
        }
        return out;
    }

    private static JSONObject reason(JSONObject out, String reason) {
        try {
            out.put("ok", false);
            out.put("reason", reason);
        } catch (JSONException ignored) {
            // Kan ikke ske med disse typer.
        }
        return out;
    }

    /**
     * 5.76: det laveste punkt i vinduet foer et tidspunkt. Krydsningen op over
     * tom-graensen bekræfter, at der er en ny fyring; dette punkt er hvor
     * optaendingen faktisk begyndte. Maalt paa 11 fyringer: median 6 minutter
     * fra kurvens knaek, p90 15.
     */
    /** Sidste punkt, hvor den udjævnede kurve laa paa eller under graensen. */
    private static long lastBelowAt(List<Long> times, double[] values, int threshold) {
        for (int i = values.length - 1; i >= 0; i--) {
            if (values[i] <= threshold) {
                return times.get(i);
            }
        }
        return 0L;
    }

    /** Sand hvis der er mindst ét punkt over graensen inden for de sidste minutter. */
    private static boolean anyAbove(List<Long> times, List<Double> values,
            double level, long minutes) {
        if (times.isEmpty()) {
            return false;
        }
        long since = times.get(times.size() - 1) - minutes * 60L;
        for (int i = times.size() - 1; i >= 0 && times.get(i) >= since; i--) {
            if (values.get(i) > level) {
                return true;
            }
        }
        return false;
    }

    /** Det laveste udjaevnede punkt efter `from`, eller NaN hvis der ikke er noget. */
    private static double lowestSmooth(List<Long> times, double[] smooth, long from) {
        double low = Double.MAX_VALUE;
        for (int i = times.size() - 1; i >= 0 && times.get(i) >= from; i--) {
            if (!Double.isNaN(smooth[i])) {
                low = Math.min(low, smooth[i]);
            }
        }
        return low == Double.MAX_VALUE ? Double.NaN : low;
    }

    /** Det laveste punkt efter `from`, eller NaN hvis der ikke er noget. */
    private static double lowestValue(List<Long> times, List<Double> values, long from) {
        double low = Double.MAX_VALUE;
        for (int i = times.size() - 1; i >= 0 && times.get(i) >= from; i--) {
            if (!Double.isNaN(values.get(i))) {
                low = Math.min(low, values.get(i));
            }
        }
        return low == Double.MAX_VALUE ? Double.NaN : low;
    }

    /**
     * 5.77: hvor meget fyret selv svinger - p75 af (top - dal) i 60-minutters
     * vinduer, kun over graensen og kun efter optaendingen. Et fyld skal vaere
     * stoerre end fyrets egen boelge, ellers bliver en helt almindelig cyklus
     * laest som paafyldning. 11. dec svingede fyret 6-8 K paa under et minut,
     * og de syv falske fyld havde praecis den stoerrelse.
     */
    private static double ownSwing(List<Long> times, List<Double> values,
            long after, int threshold) {
        List<Double> ranges = new ArrayList<>();
        for (int i = 0; i < times.size(); i++) {
            if (times.get(i) < after || values.get(i) <= threshold) {
                continue;
            }
            double high = values.get(i);
            double low = values.get(i);
            for (int j = i; j >= 0 && times.get(i) - times.get(j) <= 60 * 60L; j--) {
                double value = values.get(j);
                if (times.get(j) < after || value <= threshold) {
                    break;
                }
                high = Math.max(high, value);
                low = Math.min(low, value);
            }
            ranges.add(high - low);
        }
        if (ranges.size() < 3) {
            return 0.0;
        }
        java.util.Collections.sort(ranges);
        return ranges.get((int) Math.round(0.75 * (ranges.size() - 1)));
    }

    /**
     * 5.77: slutningen kan maales, naar fyret er taet paa graensen og paa vej
     * ned. Afstanden til graensen divideret med faldet er tiden tilbage; det
     * er det samme, som naar man ser paa et termometer, der falder.
     *
     * Maalt paa 11 kurver er fejlen median +7 min en halv time foer
     * slutningen. Reglen bruges derfor kun som LOFT, aldrig som tallet selv:
     * hverken niveauet eller faldet kan se, at et fyr staar fladt i timer og
     * foerst falder til sidst.
     */
    private static double endGameCap(List<Long> times, List<Double> values, double[] smooth,
            double current, int threshold, double burnMinutes) {
        double margin = current - threshold;
        if (burnMinutes < 120 || margin <= 0 || margin > 12 || times.size() < 3) {
            return Double.NaN;
        }
        int last = times.size() - 1;
        int before = -1;
        for (int i = last; i >= 0; i--) {
            if (times.get(last) - times.get(i) >= 60 * 60L) {
                before = i;
                break;
            }
        }
        if (before < 0) {
            return Double.NaN;
        }
        double slope = (smooth[last] - smooth[before]) / 60.0;
        if (slope > -0.03) {
            return Double.NaN;
        }
        double low120 = lowestValue(times, values, times.get(last) - 120 * 60L);
        double low30 = lowestValue(times, values, times.get(last) - 30 * 60L);
        if (Double.isNaN(low120) || Double.isNaN(low30)) {
            return Double.NaN;
        }
        // Et nyt lavpunkt er et fald, ikke en varmtvandstapning, der er ved at
        // komme tilbage. Uden kravet laaste et tap loftet for lavt.
        if (current > low120 + 0.5 || current - low30 > 2.0) {
            return Double.NaN;
        }
        // 6.05: den faste buffer paa 15 minutter passede ikke, naar faldet er
        // stejlt: 14. dec kl. 09.33 gav den 20 min, mens der var 2 min til
        // graensen. Bufferen foelger nu afstanden - 15 min fra 12 K og op,
        // 1 min under 2 K - saa den stadig daekker et sving, men ikke en kurve,
        // der allerede er paa vej ud.
        double pad = Math.min(15.0, Math.max(1.0, margin * 1.5 - 2.0));
        return margin / Math.max(-slope, 0.02) + pad;
    }

    private static long lowestBefore(List<Long> times, double[] values, long upto, long window) {
        long from = upto - window;
        double low = Double.MAX_VALUE;
        for (int i = 0; i < times.size(); i++) {
            long at = times.get(i);
            if (at < from) {
                continue;
            }
            if (at > upto) {
                break;
            }
            low = Math.min(low, values[i]);
        }
        if (low == Double.MAX_VALUE) {
            return 0L;
        }
        // Det SIDSTE punkt, der stadig ligger inden for 1 K af bunden. Et fyr,
        // der staar fladt og saa rejser sig, blev taendt i den flade ende - ikke
        // ved det foerste punkt i det flade stykke, som laa mere end en time
        // foer ilden. Et lille sving under bunden taeller ikke med.
        long best = 0L;
        for (int i = 0; i < times.size(); i++) {
            long at = times.get(i);
            if (at < from) {
                continue;
            }
            if (at > upto) {
                break;
            }
            if (values[i] <= low + 1.0) {
                best = at;
            }
        }
        return best;
    }

    /**
     * 5.77: naar et fyldt kammer begyndte - altsaa dalen FOER springet.
     *
     * Et spring alene kan ikke skelne et fyld fra fyrets egen boelge: fyret
     * 11. dec gik 6-8 K op og ned hvert 40. minut, og den gamle regel (8 K
     * over det laveste i 30 min) gav derfor syv falske paafyldninger paa én
     * fyring. Det, der kan skelne dem, er, at et sving falder tilbage til sit
     * eget niveau, mens et fyld BLIVER liggende. Derfor kraeves alle fire:
     *
     *   1. dalen ligger mindst 90 min efter antaendingen,
     *   2. springet er stoerre end fyrets eget sving (dog mindst 8 K),
     *   3. alle punkter 15-45 min efter dalen ligger over halve springet,
     *   4. niveauet er mindst 3 K hoejere end de 15 min foer dalen.
     *
     * Tiden, der returneres, er dalen - ikke den tid, det tog at bekraefte -
     * saa uret ikke mister 20-45 minutter.
     */
    private static long fillJumpAt(List<Long> times, List<Double> values, long now,
            long anchor, int threshold, long lastFill) {
        if (anchor <= 0 || times.size() < 6) {
            return 0L;
        }
        long after = anchor + 90 * 60L;
        double swing = ownSwing(times, values, after, threshold);
        double need = Math.max(8.0, Math.min(14.0, swing));
        long back = Math.max(after, now - 180 * 60L);
        for (int j = times.size() - 2; j >= 0; j--) {
            long at = times.get(j);
            if (at < back) {
                break;
            }
            if (lastFill > 0 && at < lastFill + 60 * 60L) {
                continue;
            }
            double low = values.get(j);
            if (Double.isNaN(low) || low <= threshold) {
                continue;
            }
            int last = j;
            double high = low;
            for (int k = j; k < values.size() && times.get(k) - at <= 45 * 60L; k++) {
                double value = values.get(k);
                if (Double.isNaN(value)) {
                    continue;
                }
                high = Math.max(high, value);
                last = k;
            }
            double jump = high - low;
            if (jump < need || times.get(last) - at < 40 * 60L) {
                continue;
            }
            // 3: niveauet holder hele vejen gennem vinduet.
            boolean holds = true;
            double lateSum = 0;
            int lateCount = 0;
            for (int k = j; k <= last; k++) {
                if (times.get(k) - at < 15 * 60L) {
                    continue;
                }
                double value = values.get(k);
                if (Double.isNaN(value)) {
                    continue;
                }
                if (value < low + 0.5 * jump) {
                    holds = false;
                    break;
                }
                lateSum += value;
                lateCount++;
            }
            if (!holds || lateCount < 2) {
                continue;
            }
            // 4: hele kurven er loeftet, ikke bare et sving.
            double earlySum = 0;
            int earlyCount = 0;
            for (int k = j; k >= 0 && at - times.get(k) <= 15 * 60L; k--) {
                double value = values.get(k);
                if (Double.isNaN(value)) {
                    continue;
                }
                earlySum += value;
                earlyCount++;
            }
            if (earlyCount < 1) {
                continue;
            }
            if (lateSum / lateCount - earlySum / earlyCount < 3.0) {
                continue;
            }
            return at;
        }
        return 0L;
    }

    /**
     * Sidste gang den udjævnede temperatur krydsede op over tom-grænsen — altså
     * den optænding, der er i gang. Den rå kurve bruges ikke: et brændefyr
     * svinger op og ned, mens det brænder, og hver svingning ville ellers blive
     * læst som en ny optænding.
     */
    /** Tilstande hvor pillefyret selv er i gang: optænding, drift og varmt vand. */
    private static boolean isPelletState(String state) {
        if (state == null || state.isEmpty()) {
            return false;
        }
        String code = state.replace("lng_state_", "state_");
        return "state_2".equals(code) || "state_4".equals(code)
                || "state_5".equals(code) || "state_7".equals(code);
    }

    private static long lastUpCross(List<Long> times, double[] values, int threshold) {
        for (int i = values.length - 1; i > 0; i--) {
            if (values[i] > threshold + 1 && values[i - 1] <= threshold + 1) {
                return times.get(i);
            }
        }
        return 0L;
    }

    /**
     * Indeks for det sidste spring op mellem to indeks i historikken - altså
     * det sidste sted, der blev fyldt på. Bruges både til at finde den
     * påfyldning, der er i gang, og til at dele en lang fyring op.
     */
    private static int lastRiseBetween(List<Long> times, List<Double> values,
            int from, int to, double fillRate, double swing, double range) {
        double jump = fillJump(fillRate, swing, range);
        for (int i = Math.min(to, values.size() - 1); i > from; i--) {
            double low = values.get(i);
            for (int j = i - 1; j >= from && times.get(i) - times.get(j) <= 20 * 60L; j--) {
                low = Math.min(low, values.get(j));
            }
            if (values.get(i) - low >= jump && sustained(times, values, i, low, jump)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Holder springet ved? Et sving omkring setpunktet rejser sig og falder igen med det
     * samme, mens en rigtig påfyldning bliver liggende på det nye niveau. Uden
     * dette tjek blev to helt almindelige sving omkring setpunktet 1/12 læst som
     * påfyldninger, og nedtællingen sprang flere timer.
     */
    private static boolean sustained(List<Long> times, List<Double> values, int index,
            double low, double jump) {
        int later = index;
        for (int i = index; i < values.size()
                && times.get(i) - times.get(index) <= 10 * 60L; i++) {
            later = i;
        }
        if (later <= index) {
            // Så nyt at det ikke kan afgøres endnu.
            return true;
        }
        return values.get(later) >= low + 0.6 * jump;
    }

    /**
     * Hvor stort et spring skal være for at tælle som påfyldning. Et brændefyr
     * svinger selv et par grader, når blæseren skifter, og med en grænse på 6 K blev
     * et almindeligt sving midt i en rolig fyring læst som påfyldning - så
     * flyttede nedtællingen sig med flere timer. Grænsen skal derfor ligge
     * klart over fyrets egen bølge.
     */
    private static double fillJump(double fillRate, double swing, double range) {
        double jump = Double.isNaN(fillRate)
                ? 12.0 : Math.max(10.0, Math.min(24.0, fillRate * 12.0));
        if (!Double.isNaN(swing) && swing > 0) {
            jump = Math.max(jump, 3.5 * swing);
        }
        // Fyret svinger selv omkring 10 K paa en time, naar blæseren skifter. Et
        // spring skal vaere tydeligt stoerre end den boelge, ellers bliver en
        // helt almindelig cyklus laest som paafyldning - det skete 30/11, hvor
        // der ikke var fyldt paa.
        if (!Double.isNaN(range) && range > 0) {
            jump = Math.max(jump, 1.3 * range);
        }
        return Math.min(40.0, jump);
    }

    /** Sorterer to lister efter tid, så historikken altid er i rækkefølge. */
    private static void sortPairs(List<Long> times, List<Double> values) {
        for (int i = 1; i < times.size(); i++) {
            long sec = times.get(i);
            double value = values.get(i);
            int j = i - 1;
            while (j >= 0 && times.get(j) > sec) {
                times.set(j + 1, times.get(j));
                values.set(j + 1, values.get(j));
                j--;
            }
            times.set(j + 1, sec);
            values.set(j + 1, value);
        }
    }

    /**
     * Gemmer alle optændinger i historikken, der er brændt ud, og som appen
     * ikke kender. Kaldes både for egne målinger og for grafen fra StokerCloud,
     * så modellen kan lære af flere optændinger på én gang. Returnerer hvor
     * mange der blev gemt.
     */
    /**
     * 5.49: en fyldning talt af kurven. En optaending eller en paafyldning er
     * en fyldning - trykket paa «Fyld» skal ikke huskes. Taellingen skrives ved
     * siden af den, trykket giver, saa de kan holdes op mod hinanden. Den rører
     * hverken anker, estimat, nedtaelling eller dom.
     */
    private static synchronized void rebuildFillAuto(Context context, int threshold) {
        if (TimerStore.woodAutoRebuild(context) >= 616) {
            return;
        }
        List<WoodModel.Burn> burns = WoodModel.load(context);
        // Fra aeldst til nyest, saa det nyeste tidspunkt bliver det sidste.
        Collections.sort(burns, new Comparator<WoodModel.Burn>() {
            @Override
            public int compare(WoodModel.Burn a, WoodModel.Burn b) {
                return a.at == b.at ? 0 : (a.at < b.at ? -1 : 1);
            }
        });
        TimerStore.clearWoodFillAuto(context);
        int antal = 0;
        int halv = 0;
        for (WoodModel.Burn burn : burns) {
            if (!Double.isNaN(burn.start) && burn.start >= threshold + 2) {
                continue;
            }
            // 6.16: fyldmaengden vejer forbruget. Gamle poster, der blev laert
            // foer 6.14, har intet maerke paa posten; findes maerket i wood_fill
            // endnu, saa brug det, saa en halv fyring ikke bliver til et helt
            // kammer i aarstallet.
            String fyld = burn.fyld == null ? "" : burn.fyld;
            if (fyld.isEmpty()) {
                fyld = TimerStore.woodFillNear(context, burn.at);
            }
            TimerStore.addWoodFillAuto(context, burn.at, fyld);
            antal++;
            if ("halv".equalsIgnoreCase(fyld.trim())) {
                halv++;
            }
        }
        TimerStore.setWoodAutoRebuild(context, 616);
        Diag.log(context, "fyld;ombygget;antal=" + antal + ";halv=" + halv
                + ";taerskel=" + threshold);
    }

    /**
     * 6.16: sikrer, at forbrugets taellere er bygget om til halv-enheder, foer
     * de laeses. Kaldes fra status og dagsresumeet, saa ombygningen ikke
     * afhaenger af, at laeringen lige har koert (den springes over, mens
     * pillefyret varmer). Laasen i rebuildFillAuto goer, at to samtidige kald
     * ikke taeller dobbelt.
     */
    static void ensureFillAuto(Context context) {
        try {
            rebuildFillAuto(context, TimerStore.woodEmptyTemp(context));
        } catch (Exception ignored) {
            // En ombygning maa ikke kunne stoppe et statuskald.
        }
    }

    private static void countFillAuto(Context context, long at, String fyld,
            String grund) {
        try {
            if (at <= 0 || System.currentTimeMillis() / 1000L - at > 24 * 3600L) {
                return;
            }
            if (!TimerStore.countWoodFillAuto(context, at, fyld)) {
                return;
            }
            Diag.log(context, "fyld;auto=1;grund=" + grund + ";kl=" + at
                    + ";dag=" + TimerStore.woodAutoFillsDay(context,
                            TimerStore.dayText(at))
                    + ";aar=" + TimerStore.woodAutoFillsYear(context)
                    + ";fyld=" + (fyld == null ? "" : fyld));
        } catch (Exception ignored) {
            // En taelling maa ikke kunne stoppe et tjek.
        }
    }

    private static int learnHistory(Context context, List<Long> times, List<Double> values,
            int threshold, double outdoor, double wind, boolean prediction) {
        rebuildFillAuto(context, threshold);
        int added = 0;
        // En fyring, der bliver maalt igen og erstatter den gamle, er ikke en
        // ny fyring. Den taelles for sig, ellers ser det ud som om historikken
        // voksede, hver gang den samme fyring blev rettet.
        int replaced = 0;
        List<WoodModel.Burn> known = WoodModel.load(context);
        // Optænding og udbrændthed findes på den udjævnede kurve, så en enkelt
        // svingning i et brændefyr ikke bliver lært som en ny optænding.
        double[] smoothed = smooth(times, values, SMOOTH_MINUTES);
        double fillRate = WoodModel.fillRate(known);
        double swingNow = swing(times, values);
        int flat = 0;
        for (int i = 1; i < values.size(); i++) {
            if (!(smoothed[i] > threshold + 1 && smoothed[i - 1] <= threshold + 1)) {
                continue;
            }
            long start = times.get(i);
            // Hver fyring har sin egen slutning: en flad slutning må ikke
            // smitte af på den næste.
            flat = 0;
            // 5.66: en fyring er slut, naar temperaturen gaar under
            // tom-graensen - og det skal findes paa den RAA kurve. Den
            // udjaevnede kurve haler 15-20 minutter bagefter, saa dens
            // krydsning flyttede slutningen frem i tid: natten til 8/12
            // krydsede raa-kurven 60 kl. 07.15, men fyringen blev laert med
            // slut 07.35 og 906 min i stedet for 886.
            int down = rawEnd(times, values, i, threshold);
            // 5.67: den udjaevnede kurve bruges IKKE som slutning. Dens
            // krydsning blev fundet uden hold-krav, saa et sving omkring
            // graensen kunne lukke fyringen midt i (sving_omkring_60 blev
            // laert som 480 min mod 640). Den raa krydsning og den flade
            // regel nedenfor daekker alle kurverne.
            if (down < 0) {
                // Et fyr, der ebber ud, flader ud over tom-graensen og krydser
                // den maaske aldrig. Saa blev en hel nat aldrig laert. Ligger
                // det stille taet paa graensen efter et fald, slutter fyringen
                // der, hvor faldet stoppede.
                down = flatEnd(smoothed, times, values, i, threshold);
                if (down < 0) {
                    continue;
                }
                flat = 1;
            }
            int begin = i;
            // Fyringen regnes fra optaendingen, ikke fra den krydsning, hvor den
            // udjævnede kurve nåede tom-graensen. 4/12 blev fyret tændt 13.07,
            // men krydsningen faldt 14.16, saa den gemte fyring blev 69 minutter
            // for kort - og det var det tal, modellen lærte af.
            int anchor = anchorIndex(times, values, i, threshold);
            if (anchor >= 0 && anchor < begin) {
                begin = anchor;
                start = times.get(begin);
            }
            // 5.42: fyringen skal laeres med den start, appen selv laaste under
            // fyringen - ikke med en start, der udledes forfra af historikken ved
            // hvert tjek. 6/12 blev samme fyring laert kl. 13.20 med start 23.36
            // og igen kl. 13.40 med start 22.21, skoent det laaste anker var
            // 22.31; 75 minutter flyttede den laerte varighed fra 823 til 899.
            long lockedStart = TimerStore.woodRiseAnchor(context);
            if (lockedStart > 0 && start - lockedStart > 0
                    && start - lockedStart <= 90 * 60L) {
                int lockIndex = -1;
                for (int k = 0; k <= i; k++) {
                    if (times.get(k) >= lockedStart) {
                        lockIndex = k;
                        break;
                    }
                }
                if (lockIndex >= 0 && lockIndex < begin) {
                    begin = lockIndex;
                    start = times.get(begin);
                    Diag.log(context, "braende;laert;start;laast=" + lockedStart
                            + ";udledt=" + times.get(i));
                }
            }
            int minutes = (int) Math.round((times.get(down) - start) / 60.0);
            if (minutes > LONG_BURN_MINUTES) {
                // En fyring over 12 timer er som regel fyldt op undervejs, og så
                // siger hele forløbet intet om, hvor længe ét fyld brænder. Den
                // sidste påfyldning gemmes i stedet, så en lang fyring også
                // bliver til noget, appen kan lære af.
                int fill = lastRiseBetween(times, values, i, down, fillRate, swingNow, Double.NaN);
                if (fill > i && times.get(down) - times.get(fill) >= 30 * 60L) {
                    begin = fill;
                    start = times.get(fill);
                    minutes = (int) Math.round((times.get(down) - start) / 60.0);
                }
            }
            // En fyring, der er slettet i hånden, må ikke blive lært igen fra
            // den samme historik ved næste tjek.
            if (TimerStore.ignoredBurn(context, start)) {
                Diag.log(context, "laert;nej;grund=slettet;start=" + start);
                continue;
            }
            if (minutes < 30 || minutes > MAX_LEARN_MINUTES) {
                if (minutes > MAX_LEARN_MINUTES) {
                    // 5.56: samme for lange kandidat blev skrevet, hver gang
                    // grafen blev hentet - 7/12 fire gange i doegnet med samme
                    // min=1484. Nu skrives den én gang pr. kandidat, og med
                    // sin start, saa det kan ses, hvilket spaend der springes
                    // over. Graensen roeres ikke: et spaend paa over et doegn
                    // er som regel to fyringer, der er loebet sammen.
                    // Ligger der to for lange kandidater i grafen, skiftede
                    // noeglen mellem dem og skrev hver gang. Derfor ogsaa en
                    // tid: samme kandidat maa hoejst skrives hver tolvte time.
                    long nowSec = System.currentTimeMillis() / 1000L;
                    long skipAt = TimerStore.woodSkipLongAt(context);
                    if (TimerStore.woodSkipLong(context) != start
                            || nowSec - skipAt >= 12 * 3600L) {
                        TimerStore.setWoodSkipLong(context, start, nowSec);
                        Diag.log(context, "optaending;springes;grund=lang;min="
                                + minutes + ";start=" + start);
                    }
                }
                continue;
            }
            WoodModel.Burn burn = buildBurn(context, times, values, begin, down, threshold,
                    outdoor, wind, prediction, flat == 1);
            if (burn == null) {
                continue;
            }
            // Pillefyret kan kun loefte kedlen til sin egen stoplinje, som er den
            // samme som toem-graensen. En "fyring", der aldrig kom mere end 8 K
            // over den, kan pillefyret forklare - og saa maa den ikke laeres som
            // braende. Ellers blev en pillefyring talt med som en braendefyring.
            // 6.04: tjekket staar nu FOER den gamle fyring fjernes. Foer blev den
            // gamle post slettet foerst, og var den nye maaling en pillefyring,
            // blev den aldrig tilfoejet - saa forsvandt hele fyringen.
            if (burn.peak < threshold + 8) {
                Diag.log(context, "laert;nej;grund=pille;top=" + Math.round(burn.peak)
                        + ";taerskel=" + threshold);
                continue;
            }
            boolean retook = false;
            // Samme fyring må ikke læres to gange. Ligger den der allerede,
            // erstattes den, hvis den nye måling er bedre: en fyring, der blev
            // afsluttet, fordi kurven fladede ud, er ikke låst fast, og en
            // varighed, der er målt helt anderledes, er den rigtige.
            WoodModel.Burn near = WoodModel.findNear(known, start, times.get(down));
            if (near != null) {
                // To maalinger af samme fyring skal ligge taet for at vaere
                // den samme: 18/11 blev 854 min afvist som dublet af 754 min,
                // selv om forskellen var 100 min. Graensen er derfor 5 % + 15
                // min i stedet for 15 % + 20 min.
                // 5.42: en fyring, der er sluttet ved en rigtig krydsning,
                // laeres én gang. Foer maatte en ny maaling overskrive den, blot
                // varigheden var mere end 5 % + 15 min anderledes - og saa
                // flyttede samme fyring sig 20 minutter senere (823 -> 899) og
                // gjorde den vaerste fejl i braende;dom til 278 %.
                boolean better = flat == 0 && near.flat;
                // En fyring bliver maalt igen ved hvert tjek, saa laenge den
                // staar i historikken. Foer skrev hvert tjek en linje - 398 af
                // de 1272 linjer i loggen 4/12 var denne ene. Nu skrives der
                // kun, naar maalingen faktisk erstatter den gamle.
                if (!better) {
                    continue;
                }
                // Start og slut paa begge, saa det kan ses, hvilken fyring der
                // blev erstattet.
                Diag.log(context, "laert;ret;gammel=" + Math.round(near.minutes)
                        + ";ny=" + Math.round(burn.minutes) + ";flad=" + near.flat
                        + ";gammel_start=" + near.at
                        + ";ny_start=" + start + ";ny_slut=" + times.get(down));
                WoodModel.remove(context, near);
                known.remove(near);
                retook = true;
            }
            // Kun et bud, appen faktisk gav, maa rette skaevheden - ellers
            // laerer den af sine egne efterregninger. Nu hvor buddet gemmes pr.
            // fyring, gaelder det ogsaa de fyringer, grafen finder.
            // 5.76: skaevheden er fjernet. Den rettede et historik-tal med
            // +25 %, saa min=1071 og total=903 stod i samme loglinje, og det
            // viste tal passede ikke med den laengde, der blev laert.
            WoodModel.add(context, burn);
            // 6.16: samme fyring kan blive maalt igen med et andet fyldmaerke.
            // Saa skal vaegten i forbruget foelge posten, ikke det gamle maerke.
            if (retook && near != null && near.at == burn.at
                    && (Double.isNaN(burn.start) || burn.start < threshold + 2)
                    && (Double.isNaN(near.start) || near.start < threshold + 2)) {
                int foer = WoodVolume.units(near.fyld);
                int efter = WoodVolume.units(burn.fyld);
                if (foer != efter) {
                    TimerStore.adjustWoodFillAutoUnits(context, burn.at, efter - foer);
                }
            }
            double opstart = startSwing(times, values, burn.at);
            double sving = ownSwing(times, values, burn.at, threshold);
            // 5.79: én linje pr. fyring med alle de tal, en model kan laere
            // af. Foer laa tallene spredt i flere linjer, og udetemperatur og
            // vind blev slet ikke skrevet sammen med fyringen. Linjen er
            // grundlaget for tools/ml/traen.py.
            Diag.log(context, "braende;traen;at=" + burn.at
                    + ";min=" + Math.round(burn.minutes)
                    + ";top=" + Math.round(burn.peak)
                    + ";ude=" + (Double.isNaN(burn.outdoor) ? "?"
                            : String.valueOf(round(burn.outdoor, 1)))
                    + ";vind=" + (Double.isNaN(burn.wind) ? "?"
                            : String.valueOf(round(burn.wind, 1)))
                    + ";starttemp=" + (Double.isNaN(burn.start) ? "?"
                            : String.valueOf(round(burn.start, 1)))
                    + ";stigning=" + (Double.isNaN(burn.rise) ? "?"
                            : String.valueOf(round(burn.rise, 1)))
                    + ";fald1t=" + (Double.isNaN(burn.drift) ? "?"
                            : String.valueOf(round(burn.drift, 1)))
                    + ";aftap=" + burn.draws
                    + ";fyldhast=" + (Double.isNaN(burn.fill) ? "?"
                            : String.valueOf(round(burn.fill, 3)))
                    + ";fyld=" + burn.fyld
                    + ";ro=" + (Double.isNaN(burn.ro) ? "?"
                            : String.valueOf(Math.round(burn.ro)))
                    + ";bud=" + Math.round(burn.predicted)
                    + ";flad=" + (burn.flat ? 1 : 0)
                    // 6.04: kurvens egne tal og de to moenstre gemmes paa samme
                    // linje. Saa kan et nyt spoergsmaal proeves paa loggen uden
                    // at der skal bygges en ny version for at faa et felt mere.
                    + ";" + WoodModel.curveStats(times, values, start,
                            times.get(down), threshold)
                    + ";taender=" + burn.teeth
                    + ";toppe=" + burn.toppe
                    + ";vejr=" + (burn.weatherMean ? "middel" : "nu")
                    + ";vejr_n=" + burn.weatherSamples
                    // 6.14: to maal til at afloese fyldknapperne med. De skrives
                    // kun; tallet og modellen roeres ikke. opstart er svinget i
                    // de foerste 60 minutter, sving er p75 af 60-minutters
                    // boelger over hele fyringen.
                    + ";opstart=" + (opstart < 0 ? "?"
                            : String.valueOf(round(opstart, 1)))
                    + ";sving=" + (sving <= 0 ? "?"
                            : String.valueOf(round(sving, 1))));
            // 5.49: fyringen er en fyldning - den taeles uden et tryk.
            // 5.83: kun en KOLD start er en optaending. 11. dec blev et falsk
            // spring midt i en varm fyring (kl. 23.06) laert som en ny
            // fyring, og saa talte fyldningerne to for én fyring. En rigtig
            // optaending begynder under graensen; en paafyldning varm.
            if (Double.isNaN(burn.start) || burn.start < threshold + 2) {
                countFillAuto(context, burn.at, burn.fyld, "optaending");
            }
            known.add(burn);
            if (retook) {
                replaced++;
            } else {
                added++;
            }
            // Buddet kontra det faktiske udfald er det, modellen laerer af.
            Diag.log(context, "optænding;udfald=" + Math.round(burn.minutes)
                    + ";bud=" + Math.round(burn.predicted)
                    + ";top=" + Math.round(burn.peak)
                    + ";start=" + Math.round(burn.start)
                    + ";stigning=" + Math.round(burn.rise)
                    + ";fald1t=" + Math.round(burn.drift)
                    + ";aftapninger=" + burn.draws
                    + ";flad=" + flat);
            // Hvilken vej fyringen blev laert, og med hvilket bud. Uden linjen
            // kan det ikke ses, om den levende vej laerer fyringen ved udbraendt.
            Diag.log(context, "braende;laert;grund=" + (prediction ? "levende" : "froe")
                    + ";bud=" + Math.round(burn.predicted)
                    + ";min=" + Math.round(burn.minutes)
                    + ";start=" + burn.at
                    + ";fyld=" + burn.fyld
                    + ";ro=" + (Double.isNaN(burn.ro) ? "?"
                            : String.valueOf(Math.round(burn.ro)))
                    + ";anker=" + Math.round((times.get(i) - start) / 60.0)
                    + ";fejl=" + (burn.predicted >= 20
                            ? String.valueOf(Math.round((burn.minutes - burn.predicted)
                                    / burn.predicted * 100))
                            : "?"));
        }
        if (added > 0 || replaced > 0) {
            // Et fast sted i loggen at se, om historikken vokser, saa det ikke
            // skal gaettes ud fra de enkelte linjer. "ret" er en fyring, der
            // blev maalt igen og erstattede den gamle.
            List<WoodModel.Burn> stored = WoodModel.load(context);
            Diag.log(context, "braende;laert;ny=" + added + ";ret=" + replaced
                    + ";komplet=" + WoodModel.completeCount(stored)
                    + ";gemt=" + stored.size());
            // Hele listen, saa det kan ses hvilke fyringer der ligger bag
            // modellen - uden at grave i prefs eller i de enkelte linjer.
            StringBuilder list = new StringBuilder();
            for (WoodModel.Burn one : stored) {
                if (list.length() > 0) {
                    list.append(';');
                }
                list.append(one.at).append('=').append(Math.round(one.minutes));
                // 5.55: buddet skrives med, så hver fyrings fejl kan
                // efterregnes - listen havde før kun varigheden.
                if (one.shownBud) {
                    list.append('/').append(Math.round(one.predicted));
                }
            }
            Diag.log(context, "braende;gemt;antal=" + stored.size() + ";liste=" + list);
            // 5.22: kriteriet (15 %, aftalt 5/12) maales af appen selv, saa det
            // kan ses i loggen uden at nogen regner det ud bagefter. Listen er
            // nyeste foerst, saa de fem nyeste fyringer med et bud taeller.
            List<Double> errors = new ArrayList<>();
            // 5.46: de fem skulle vaere de fem nyeste fyringer, men listen er
            // sorteret efter, hvornaar posten blev gemt, og en rettelse flytter
            // en gammel fyring op forrest. 6/12 bestod dommen af fem poster fra
            // 5/12, hvoraf to var samme fyring. Nu sorteres der paa fyringens
            // eget tidspunkt.
            List<WoodModel.Burn> judged = new ArrayList<>(stored);
            java.util.Collections.sort(judged, new java.util.Comparator<WoodModel.Burn>() {
                @Override
                public int compare(WoodModel.Burn a, WoodModel.Burn b) {
                    return Long.compare(b.at, a.at);
                }
            });
            // 5.55: de fem enkeltfejl skrives også, med fortegn - positiv
            // betyder, at fyringen varede længere end buddet. Medianen alene
            // kunne ikke vise, at alle fem var undervurderinger.
            StringBuilder each = new StringBuilder();
            // 5.59: fejlen paa det rolige bud samles ved siden af, saa dommen
            // viser begge tal - det foerste (gennemsnittet) og det rolige.
            List<Double> roErrors = new ArrayList<>();
            for (WoodModel.Burn one : judged) {
                if (one.predicted >= 20 && one.minutes >= 20) {
                    errors.add(Math.abs(one.minutes - one.predicted) / one.predicted * 100.0);
                    if (one.ro >= 20) {
                        roErrors.add(Math.abs(one.minutes - one.ro) / one.ro * 100.0);
                    }
                    if (each.length() > 0) {
                        each.append(';');
                    }
                    each.append(one.at).append(':').append(Math.round(
                            (one.minutes - one.predicted) / one.predicted * 100.0));
                    if (errors.size() >= 5) {
                        break;
                    }
                }
            }
            if (!errors.isEmpty()) {
                java.util.Collections.sort(errors);
                int last = errors.size() - 1;
                double median = last % 2 == 0
                        ? errors.get(last / 2)
                        : (errors.get(last / 2) + errors.get(last / 2 + 1)) / 2.0;
                // 5.59: det rolige bud maales for sig. Uden det kunne dommen
                // ikke vise, at det foerste bud er et gennemsnit.
                String roText = "";
                if (!roErrors.isEmpty()) {
                    java.util.Collections.sort(roErrors);
                    int roLast = roErrors.size() - 1;
                    double roMedian = roLast % 2 == 0
                            ? roErrors.get(roLast / 2)
                            : (roErrors.get(roLast / 2) + roErrors.get(roLast / 2 + 1)) / 2.0;
                    roText = ";ro_antal=" + roErrors.size()
                            + ";ro_median=" + Math.round(roMedian)
                            + ";ro_vaerst=" + Math.round(roErrors.get(roLast));
                }
                Diag.log(context, "braende;dom;antal=" + errors.size()
                        + ";median=" + Math.round(median)
                        + ";vaerst=" + Math.round(errors.get(last))
                        + ";graense=15"
                        + ";fejl=" + each
                        + roText);
            }
        }
        return added;
    }

    /** Bygger en målt optænding ud fra historikken. */
    private static WoodModel.Burn buildBurn(Context context, List<Long> times,
            List<Double> values, int up, int down, int threshold,
            double outdoor, double wind, boolean prediction, boolean flat) {
        WoodModel.Burn burn = new WoodModel.Burn();
        long start = times.get(up);
        long end = times.get(down);
        burn.at = start;
        burn.minutes = Math.round((end - start) / 60.0);
        double peak = 0;
        double before = Double.NaN;
        int peakAt = -1;
        for (int i = 0; i <= down; i++) {
            long at = times.get(i);
            if (at >= start) {
                if (values.get(i) >= peak) {
                    peak = values.get(i);
                    peakAt = i;
                }
            } else if (at >= start - 45 * 60L) {
                before = Double.isNaN(before) ? values.get(i) : Math.min(before, values.get(i));
            }
        }
        burn.peak = peak;
        burn.rise = peak > 0 && !Double.isNaN(before) ? Math.max(0, peak - before) : Double.NaN;
        burn.start = before;
        burn.flat = flat;
        // 6.14: fyldmaerket gemmes paa fyringen, saa det bliver i historikken.
        burn.fyld = TimerStore.woodFillNear(context, start);
        // 6.11: vejret gemmes som middel over hele fyringen, ikke vejret i det
        // sekund fyringen blev laert. Er der ikke nok gemte svar, bruges det
        // vejr, appen kender nu, som foer.
        Weather.Average vejr = Weather.mean(context, start, end, outdoor, wind);
        burn.outdoor = vejr.outdoor;
        burn.wind = vejr.wind;
        burn.weatherSamples = vejr.samples;
        burn.weatherMean = vejr.fromHistory;
        if (peakAt >= 0) {
            burn.drift = slopeBetween(times, values, times.get(peakAt),
                    Math.min(times.get(peakAt) + 3600L, end));
            double fillMinutes = Math.max(5, (times.get(peakAt) - start) / 60.0);
            burn.fill = !Double.isNaN(burn.rise) && burn.rise > 5
                    ? burn.rise / fillMinutes : Double.NaN;
        }
        // Temperaturniveauet ved 10 ... 90 % af optændingen: 1 ved toppen og 0
        // ved tom-grænsen. Det er forløbskurven, appen lærer af.
        if (peak > threshold + 3) {
            for (int step = 1; step <= 9; step++) {
                long target = start + (long) ((end - start) * (step / 10.0));
                int index = -1;
                for (int i = up; i <= down; i++) {
                    if (times.get(i) <= target) {
                        index = i;
                    }
                }
                if (index >= 0) {
                    burn.progress[step - 1] = Math.max(0, Math.min(1,
                            (values.get(index) - threshold) / (peak - threshold)));
                }
            }
        }
        burn.draws = TimerStore.woodDhwSince(context, start);
        // 5.95: taenderne gemmes med fyringen. Det er dem, modellen laerer af:
        // naar de bliver dybere og dybere, er braendet ved at slippe op.
        burn.teeth = WoodModel.teeth(times, values, start, end, threshold);
        // 6.03: toppene gemmes med fyringen, maalt paa samme lette udjaevning
        // som loglinjen. Det er de sidste tyve, saa slutningen kan laeses.
        burn.toppe = WoodModel.peakSeries(times, smooth(times, values, 2), start,
                end, threshold, 20);
        // 5.76: den linexaere model er fjernet. Et bud, appen ikke selv gav,
        // regnes ikke laengere efter - det blev brugt til at rette skaevheden
        // med sin egen efterregning.
        // Det bud, appen faktisk gav, da fyringen begyndte - det er det, der skal
        // holdes op mod udfaldet. Foer blev der regnet et nyt bud ud fra den
        // faerdige fyring, saa skaevheden blev rettet efter modellens egen
        // efterregning. Fyringer, appen ikke saa fra starten, har intet bud.
        double shown = TimerStore.woodBudNear(context, start);
        if (!Double.isNaN(shown)) {
            burn.predicted = shown;
            burn.shownBud = true;
        }
        // 5.59: det rolige bud hoerer til samme fyring, saa begge kan maales.
        burn.ro = TimerStore.woodBudRoNear(context, start);
        return burn;
    }

    /** Henter grafen så langt tilbage, StokerCloud tillader, og mindst et døgn. */
    static JSONObject chart(String user, String password) {
        JSONObject series = null;
        try {
            // getchartv2.php kender kun 1/3/6/12/24/48 timer; 72 falder tilbage
            // til serverens standard paa tre timer.
            series = Stoker.chartSeries(user, password, 48);
        } catch (Exception ignored) {
            // Prøver det seneste døgn i stedet.
        }
        if (series == null || series.optJSONArray("series") == null
                || series.optJSONArray("series").length() == 0) {
            try {
                series = Stoker.chartSeries(user, password, 24);
            } catch (Exception ignored) {
                return null;
            }
        }
        return series;
    }

    /** Sand naar der endnu ikke er nok egen historik til at regne paa. */
    static boolean needsHistory(Context context) {
        long seeded = TimerStore.woodSeededAt(context);
        long now = System.currentTimeMillis() / 1000L;
        List<WoodModel.Burn> burns = WoodModel.load(context);
        if (burns.isEmpty()) {
            // Uden en målt optænding prøves grafen igen med mellemrum.
            return now - seeded >= 10 * 60L;
        }
        // StokerCloud gemmer op til tre døgn, mens telefonen kun har sine egne
        // 24 timer. Hentes grafen igen med mellemrum, kan appen lære af de
        // optændinger, den ikke selv var med til.
        // Samme optaelling som den laerte model bruger - ellers holder importen
        // op, mens modellen stadig mangler optaendinger.
        if (WoodModel.completeCount(burns) < WoodModel.LEARN_COUNT
                && now - seeded >= 3 * 3600L) {
            return true;
        }
        // Bliver historikken tynd igen, hentes den fra StokerCloud paany - ogsaa selv om
        // der ikke er gaaet timer, saa estimatet ikke staar uden data resten af fyringen.
        return Samples.load(context).at.size() < 8 && now - seeded >= 15 * 60L;
    }

    /**
     * Henter StokerClouds seneste doegn ind som skjult historik, saa estimatet
     * kan regnes med det samme i stedet for at vente paa egne maalinger.
     */
    static boolean seed(Context context, JSONArray series, double boilerTemp) {
        if (series == null) {
            return false;
        }
        JSONArray points = null;
        JSONArray closest = null;
        double closestDistance = 15;
        for (int i = 0; i < series.length(); i++) {
            JSONObject item = series.optJSONObject(i);
            if (item == null) {
                continue;
            }
            JSONArray candidate = item.optJSONArray("points");
            if (candidate == null || candidate.length() < 2) {
                continue;
            }
            String label = item.optString("label", "").toLowerCase(Locale.US);
            if (label.contains("kedel") || label.contains("boiler")) {
                points = candidate;
                break;
            }
            // Ellers bruges den kurve, der lige nu ligger tættest på kedeltemperaturen.
            JSONArray last = candidate.optJSONArray(candidate.length() - 1);
            double lastValue = last == null || last.length() < 2
                    ? Double.NaN : scale(last.optDouble(1, Double.NaN));
            double distance = Math.abs(lastValue - boilerTemp);
            if (!Double.isNaN(distance) && distance < closestDistance) {
                closest = candidate;
                closestDistance = distance;
            }
        }
        if (points == null) {
            points = closest;
        }
        if (points == null) {
            return false;
        }
        // Formatet paa grafens punkter skrives med, saa det kan ses, hvis de bliver laest forkert.
        Diag.log(context, "froe;raa=" + points.optJSONArray(0) + ";"
                + points.optJSONArray(points.length() - 1) + ";antal=" + points.length());
        long now = System.currentTimeMillis() / 1000L;
        // StokerClouds tidsstempler er lokal tid, mens telefonen kan staa paa UTC.
        // Forskydningen findes ud fra grafens nyeste punkt og rundes til hele timer,
        // saa historikken kommer til at ligge rigtigt i forhold til egne maalinger.
        long shift = 0L;
        JSONArray newest = points.optJSONArray(points.length() - 1);
        if (newest != null) {
            long delta = newest.optLong(0, 0L) - now;
            long hours = Math.round(delta / 3600.0);
            if (hours != 0 && Math.abs(delta - hours * 3600L) <= 600L) {
                shift = hours * 3600L;
            }
            // Forskydningen er StokerClouds lokal-tid-som-UTC (+1 t om vinteren,
            // +2 om sommeren), ikke en fejl på fyrets ur. Den skrives hver gang,
            // også når den er 0, så linjen ikke kan forveksles med en fejl.
            Diag.log(context, "froe;offset=" + (shift / 60L) + "min;brugt="
                    + (shift != 0L ? "ja" : "nej") + ";raa=" + delta + "s");
        }
        // Lær af hele grafserien, også det der er ældre end telefonens døgn.
        // Uden det kan en fyring, der varede over et døgn, aldrig læres, og
        // StokerClouds historik bliver aldrig brugt til noget.
        List<Long> chartAt = new ArrayList<>();
        List<Double> chartTemp = new ArrayList<>();
        for (int i = 0; i < points.length(); i++) {
            JSONArray point = points.optJSONArray(i);
            if (point == null || point.length() < 2) {
                continue;
            }
            long sec = point.optLong(0, 0L) - shift;
            double value = scale(point.optDouble(1, Double.NaN));
            if (sec <= 0 || sec > now + 900L || Double.isNaN(value) || value < 5 || value > 110) {
                continue;
            }
            chartAt.add(sec);
            chartTemp.add(value);
        }
        sortPairs(chartAt, chartTemp);
        int taught = learnHistory(context, chartAt, chartTemp,
                TimerStore.woodEmptyTemp(context), Double.NaN, Double.NaN, false);
        // Hvor langt grafen faktisk rakte, saa det kan ses, om kaldet giver det,
        // der blev bedt om.
        Diag.log(context, "froe;laert=" + taught + ";serie=" + chartAt.size()
                + ";fra=" + (chartAt.isEmpty() ? 0 : (now - chartAt.get(0)) / 60L) + "min");

        Samples existing = Samples.load(context);
        List<Long> at = new ArrayList<>(existing.at);
        List<Double> temp = new ArrayList<>(existing.temp);
        int added = 0;
        for (int i = 0; i < points.length(); i++) {
            JSONArray point = points.optJSONArray(i);
            if (point == null || point.length() < 2) {
                continue;
            }
            long sec = point.optLong(0, 0L) - shift;
            double value = scale(point.optDouble(1, Double.NaN));
            if (sec < now - KEEP_SECONDS || sec > now + 900L
                    || Double.isNaN(value) || value < 5 || value > 110) {
                continue;
            }
            at.add(sec);
            temp.add(value);
            added++;
        }
        Diag.log(context, "froe;punkter=" + points.length() + ";tilfoejet=" + added
                + ";ok=" + (added >= 4 ? 1 : 0));
        if (added < 4) {
            return false;
        }
        sortPairs(at, temp);
        Samples merged = new Samples();
        for (int i = 0; i < at.size(); i++) {
            int last = merged.at.size() - 1;
            // 5.96: grafen kommer hvert minut, saa fletningen skal ogsaa give
            // ét punkt i minuttet - ellers halverede den baade grafens og
            // appens egne punkter tilbage til hvert andet minut.
            if (last >= 0 && at.get(i) - merged.at.get(last) < 50) {
                // Kun værdien opdateres. Flyttede man ogsaa tidspunktet, laa det næste
                // punkt fra grafen (60 sekunder senere) igen inden for 120 sekunder,
                // og saa blev hele historikken fra StokerCloud til eet punkt.
                merged.temp.set(last, temp.get(i));
            } else {
                merged.at.add(at.get(i));
                merged.temp.add(temp.get(i));
            }
        }
        merged.prune(now - KEEP_SECONDS);
        if (merged.at.size() <= existing.at.size()) {
            // Grafen gav intet brugbart: saa maa den ikke smide vaek, hvad appen selv har maalt.
            Diag.log(context, "froe;beholdt=" + existing.at.size() + ";ville=" + merged.at.size());
            return false;
        }
        merged.save(context);
        // Skriver og læser med det samme, så det kan ses, om skrivningen holder.
        Diag.log(context, "froe;gemt=" + merged.at.size() + ";laest="
                + Diag.count(TimerStore.woodSamples(context)));
        // Lær også af det merged historik, saa egne maalinger taeller med.
        learnHistory(context, merged.at, merged.temp, TimerStore.woodEmptyTemp(context),
                Double.NaN, Double.NaN, false);
        return true;
    }

    /** Nogle kurver kommer i tiendedele grader. */
    private static double scale(double value) {
        return value > 110 && value <= 1100 ? value / 10 : value;
    }

    /** Glidende gennemsnit over det valgte antal minutter. */
    private static double[] smooth(List<Long> times, List<Double> values, int minutes) {
        double[] out = new double[values.size()];
        long window = minutes * 60L;
        int start = 0;
        double sum = 0;
        int count = 0;
        for (int i = 0; i < out.length; i++) {
            sum += values.get(i);
            count++;
            while (count > 1 && times.get(i) - times.get(start) > window) {
                sum -= values.get(start);
                count--;
                start++;
            }
            out[i] = sum / count;
        }
        return out;
    }

    /** Hældning i °C pr. minut, regnet over de sidste timer. */
    private static double trendPerMinute(List<Long> times, double[] values, long since) {
        int first = 0;
        while (first < times.size() - 2 && times.get(first) < since) {
            first++;
        }
        int count = times.size() - first;
        if (count < 3) {
            return 0;
        }
        double meanX = 0;
        double meanY = 0;
        for (int i = first; i < times.size(); i++) {
            meanX += (times.get(i) - times.get(first)) / 60.0;
            meanY += values[i];
        }
        meanX /= count;
        meanY /= count;
        double sxy = 0;
        double sxx = 0;
        for (int i = first; i < times.size(); i++) {
            double x = (times.get(i) - times.get(first)) / 60.0 - meanX;
            double y = values[i] - meanY;
            sxy += x * y;
            sxx += x * x;
        }
        return sxx > 0 ? sxy / sxx : 0;
    }

    /**
     * Hvor meget temperaturen svinger frem og tilbage omkring en ret linje -
     * altså uden at en jævn opvarmning tæller med. Det er forskellen på et
     * brændefyr og et pillefyr, der varmer jævnt op. Både den sidste halve
     * time og den sidste time ses efter, så skiftet fra pillefyr til
     * brændefyr bliver fanget med det samme. Returnerer -1 uden målinger nok.
     */
    private static double swing(List<Long> times, List<Double> values) {
        double recent = swingWindow(times, values, 30 * 60L, 4);
        double longer = swingWindow(times, values, 60 * 60L, 6);
        return Math.max(recent, longer);
    }

    /**
     * 6.14: svinget i opstartsvinduet - middel afvigelse fra en ret linje
     * gennem de foerste 60 minutter efter optaendingen. Det er samme maal som
     * det gamle `amp`, men maalt paa et fast vindue, saa fyringer kan
     * sammenlignes. Maales kun til loggen; tallet roeres ikke.
     */
    private static double startSwing(List<Long> times, List<Double> values,
            long start) {
        long to = start + 60 * 60L;
        int n = Math.min(times.size(), values.size());
        int first = -1;
        int count = 0;
        double meanX = 0;
        double meanY = 0;
        for (int i = 0; i < n; i++) {
            long at = times.get(i);
            if (at < start) {
                continue;
            }
            if (at > to) {
                break;
            }
            if (first < 0) {
                first = i;
            }
            meanX += (at - start) / 60.0;
            meanY += values.get(i);
            count++;
        }
        if (count < 6 || first < 0) {
            return -1;
        }
        meanX /= count;
        meanY /= count;
        double sxy = 0;
        double sxx = 0;
        for (int i = first; i < n && times.get(i) <= to; i++) {
            double x = (times.get(i) - start) / 60.0 - meanX;
            sxy += x * (values.get(i) - meanY);
            sxx += x * x;
        }
        double slope = sxx > 0 ? sxy / sxx : 0;
        double sum = 0;
        for (int i = first; i < n && times.get(i) <= to; i++) {
            double x = (times.get(i) - start) / 60.0 - meanX;
            sum += Math.abs(values.get(i) - (meanY + slope * x));
        }
        return sum / count;
    }

    private static double swingWindow(List<Long> times, List<Double> values,
                                      long window, int minimum) {
        long since = times.get(times.size() - 1) - window;
        int first = 0;
        while (first < times.size() - minimum && times.get(first) < since) {
            first++;
        }
        int count = times.size() - first;
        if (count < minimum) {
            return -1;
        }
        double meanX = 0;
        double meanY = 0;
        for (int i = first; i < values.size(); i++) {
            meanX += (times.get(i) - times.get(first)) / 60.0;
            meanY += values.get(i);
        }
        meanX /= count;
        meanY /= count;
        double sxy = 0;
        double sxx = 0;
        for (int i = first; i < values.size(); i++) {
            double x = (times.get(i) - times.get(first)) / 60.0 - meanX;
            sxy += x * (values.get(i) - meanY);
            sxx += x * x;
        }
        double slope = sxx > 0 ? sxy / sxx : 0;
        double sum = 0;
        for (int i = first; i < values.size(); i++) {
            double x = (times.get(i) - times.get(first)) / 60.0 - meanX;
            sum += Math.abs(values.get(i) - (meanY + slope * x));
        }
        return sum / count;
    }

    /**
     * 5.66: indekset for den raa maaling, hvor fyringen slutter - altsaa
     * den foerste maaling under tom-graensen, som temperaturen bliver under.
     *
     * Et braende, der svinger omkring graensen, kan vippe under den et par
     * maalinger ad gangen uden at vaere slukket (kurven sving_omkring_60
     * goer det i 160 minutter). Derfor gaelder krydsningen foerst, naar
     * temperaturen holder sig under graensen i END_HOLD_MINUTES. Tidsstemplet
     * er stadig den foerste maaling under graensen - ikke der, hvor vi blev
     * sikre - saa udjaevningens efterslæb ikke flytter slutningen.
     *
     * -1 hvis der ikke er en saadan krydsning i historikken endnu.
     */
    private static int rawEnd(List<Long> times, List<Double> values, int up,
            double threshold) {
        int last = Math.min(values.size(), times.size()) - 1;
        for (int j = up + 1; j < last; j++) {
            // Lige efter optaendingen kan kurven vippe omkring graensen,
            // uden at der er noget braende, der slukker.
            if (times.get(j) - times.get(up) < SMOOTH_MINUTES * 60L) {
                continue;
            }
            if (!(values.get(j) < threshold && values.get(j - 1) >= threshold)) {
                continue;
            }
            // Der skal vaere maalt et stykke efter krydsningen, foer den maa
            // bruges - ellers ville naeste maaling kunne vende tilbage over
            // graensen, og fyringen var allerede laert for kort.
            if (times.get(last) - times.get(j) < END_HOLD_MINUTES * 60L) {
                continue;
            }
            boolean held = true;
            for (int k = j; k <= last; k++) {
                if (times.get(k) - times.get(j) > END_HOLD_MINUTES * 60L) {
                    break;
                }
                if (values.get(k) >= threshold) {
                    held = false;
                    break;
                }
            }
            if (held) {
                return j;
            }
        }
        return -1;
    }

    /**
     * Indeks for det sted, hvor et fald stoppede tæt på tom-grænsen - altså
     * der, hvor brændet slap op, selv om temperaturen aldrig kom under
     * grænsen. -1 hvis det stadig falder, eller stadig er for højt oppe.
     */
    private static int flatEnd(double[] smoothed, List<Long> times,
            List<Double> values, int up, int threshold) {
        int last = smoothed.length - 1;
        if (last <= up || smoothed[last] > threshold + 8) {
            return -1;
        }
        // 5.66: 45 minutter var for kort. En aften, der koelet langsomt ned,
        // ser flad ud paa den udjaevnede kurve, mens den stadig falder mod
        // graensen: natten til 8/12 blev fyringen lukket 05.45 som "flad",
        // 90 minutter foer den raa kurve krydsede 60 kl. 07.15. Tre timer
        // stille over graensen kan et braende ikke holde, saa foerst da maa
        // den flade slutning tage over.
        int back = last;
        while (back > up && times.get(last) - times.get(back) < 180 * 60L) {
            back--;
        }
        if (times.get(last) - times.get(back) < 180 * 60L
                || times.get(back) - times.get(up) < 60 * 60L) {
            return -1;
        }
        double high = Double.NEGATIVE_INFINITY;
        double low = Double.POSITIVE_INFINITY;
        for (int i = back; i <= last; i++) {
            high = Math.max(high, smoothed[i]);
            low = Math.min(low, smoothed[i]);
        }
        // 5.67: den udjaevnede kurve alene kan ikke afgoere, om der er stille.
        // Et sving paa +/-3 K om graensen udligner sig i et 30-minutters
        // gennemsnit, men er ikke stille: sving_omkring_60 blev lukket som
        // "flad" ved 480 min, 160 minutter for tidligt. Den raa kurve skal
        // derfor ogsaa ligge inden for de samme 2 K.
        for (int i = back; i <= last; i++) {
            high = Math.max(high, values.get(i));
            low = Math.min(low, values.get(i));
        }
        if (high - low > 2.0) {
            return -1;
        }
        // ...og der skal have været et fald før det. Ellers er det en pause
        // midt i en fyring, hvor der stadig er brænde tilbage.
        double before = Double.NEGATIVE_INFINITY;
        for (int i = up; i <= back; i++) {
            before = Math.max(before, smoothed[i]);
        }
        return before >= high + 5 ? back : -1;
    }

    /** Hældning i °C pr. time mellem to tidspunkter. */
    private static double slopeBetween(List<Long> times, List<Double> values, long from, long to) {
        int first = -1;
        int last = -1;
        for (int i = 0; i < times.size(); i++) {
            if (times.get(i) >= from && times.get(i) <= to) {
                if (first < 0) {
                    first = i;
                }
                last = i;
            }
        }
        int count = last - first + 1;
        if (first < 0 || count < 4) {
            return Double.NaN;
        }
        double meanX = 0;
        double meanY = 0;
        for (int i = first; i <= last; i++) {
            meanX += (times.get(i) - times.get(first)) / 60.0;
            meanY += values.get(i);
        }
        meanX /= count;
        meanY /= count;
        double sxy = 0;
        double sxx = 0;
        for (int i = first; i <= last; i++) {
            double x = (times.get(i) - times.get(first)) / 60.0 - meanX;
            sxy += x * (values.get(i) - meanY);
            sxx += x * x;
        }
        return sxx > 0 ? (sxy / sxx) * 60.0 : Double.NaN;
    }

    /**
     * Skriver kun i loggen, når billedet ændrer sig - ellers druknede de få
     * vigtige linjer i gentagelser.
     */
    private static void logTransition(Context context, JSONObject previous, JSONObject estimate,
            double boilerTemp, double effectKw, JSONObject weather, String state, double pct,
            double hopper) {
        String was = previous.optString("reason", previous.optBoolean("ok", false) ? "ok" : "tom");
        String now = estimate.optString("reason", estimate.optBoolean("ok", false) ? "ok" : "tom");
        boolean wasProv = previous.optBoolean("prov", false);
        boolean nowProv = estimate.optBoolean("prov", false);
        if (was.equals(now) && wasProv == nowProv) {
            return;
        }
        Diag.log(context, "braende;tilstand=" + now
                + ";min=" + Math.round(estimate.optDouble("min", -1))
                + ";prov=" + (nowProv ? 1 : 0)
                + ";temp=" + Math.round(boilerTemp)
                + ";kw=" + (Double.isNaN(effectKw) ? "?" : Math.round(effectKw))
                + ";state=" + (state == null || state.isEmpty() ? "?" : state)
                + ";pct=" + (Double.isNaN(pct) ? "?" : Math.round(pct))
                + ";hopper=" + (Double.isNaN(hopper) ? "?" : round(hopper, 1))
                + ";vejr=" + (weather != null));
    }

    /** Besked 30 minutter før, én gang pr. optænding. */
    private static void maybeNotify(Context context, JSONObject estimate, double boilerTemp) {
        boolean notified = TimerStore.woodNotified(context);
        boolean ok = estimate.optBoolean("ok", false);
        double minutes = estimate.optDouble("min", Double.NaN);
        if (notified) {
            double at = TimerStore.woodNotifiedTemp(context);
            boolean refilled = boilerTemp >= at + 5;
            boolean recovered = ok && !Double.isNaN(minutes) && minutes > 45;
            if (refilled || recovered) {
                TimerStore.setWoodNotified(context, false, 0);
                TimerStore.setWoodNearSince(context, 0L);
            }
            return;
        }
        // Beskeden kræver en målt optænding, så den ikke kommer på et
        // tilfældigt gæt lige efter, der er fyldt på. Fyret skal også være tæt
        // på tom-grænsen: et bud på 30 minutter, mens kedlen står tyve grader
        // over grænsen, er en regnefejl og ikke en besked værd.
        int threshold = estimate.optInt("threshold", -1);
        boolean nearThreshold = threshold <= 0 || Double.isNaN(boilerTemp)
                || boilerTemp - threshold <= NOTIFY_MARGIN;
        if (!ok || !estimate.optBoolean("measured", false) || !nearThreshold
                || Double.isNaN(minutes) || minutes > 30) {
            TimerStore.setWoodNearSince(context, 0L);
            return;
        }
        // Seks minutter i træk under en halv time, så et enkelt spring i
        // estimatet ikke sender en besked, og højst én besked hver tredje time.
        long nowSeconds = System.currentTimeMillis() / 1000L;
        long near = TimerStore.woodNearSince(context);
        if (near <= 0) {
            TimerStore.setWoodNearSince(context, nowSeconds);
            return;
        }
        if (nowSeconds - near < 6 * 60L) {
            return;
        }
        long lastAt = TimerStore.woodNotifiedAt(context);
        if (lastAt > 0 && nowSeconds - lastAt < 3 * 3600L) {
            return;
        }
        int left = (int) Math.max(1, Math.round(minutes));
        Notify.showWood(context, "Br\u00e6ndet er snart brugt",
                "Efter beregningen er br\u00e6ndet brugt om ca. " + left + " min (kl. "
                        + clock(estimate.optLong("clock", 0L))
                        + "), hvor fyret er nede p\u00e5 " + estimate.optInt("threshold", 0)
                        + " \u00b0C. L\u00e6g mere p\u00e5, hvis fyret skal blive ved.");
        TimerStore.setWoodNotified(context, true, boilerTemp);
        TimerStore.setWoodNotifiedAt(context, nowSeconds);
        TimerStore.addEvent(context, "Br\u00e6ndefyr: ca. " + left + " min tilbage");
    }

    private static String clock(long atSeconds) {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(atSeconds * 1000L));
    }

    static void reschedule(Context context) {
        AlarmScheduler.cancelWood(context);
        if (!TimerStore.woodOn(context) || !TimerStore.configured(context)) {
            return;
        }
        JSONObject estimate = TimerStore.woodEstimateJson(context);
        int minutes;
        if ("pellet".equals(estimate.optString("reason", ""))) {
            // Et pillefyr skal der ikke regnes på, så det tjekkes sjældnere.
            minutes = 10;
        } else if (estimate.optBoolean("ok", false)
                && estimate.optLong("burn_start", 0L) > 0L) {
            // 6.07: så længe en fyring brænder, måles der hvert minut. Før
            // blev midten af fyringen kun målt hvert 5. minut, og så kunne
            // loggen ikke vise, hvad der skete mellem punkterne.
            minutes = 1;
        } else if (estimate.optInt("burn", 9999) < 60
                || (estimate.optBoolean("ok", false) && estimate.optInt("min", 9999) <= 60)) {
            // Den første time efter påfyldning og den sidste time før sluk
            // tjekkes temperaturen hvert minut, så toppen og faldet bliver målt.
            minutes = 1;
        } else if (Samples.load(context).at.size() < 8) {
            // Byg historikken hurtigt op, så estimatet kommer i gang med det samme.
            minutes = 2;
        } else {
            minutes = 5;
        }
        if (SAFETY_TEST) {
            // Ellers ville sikringen bare blive planlagt 5 minutter frem ved
            // hvert normalt tjek og aldrig naa at ringe.
            minutes = 60;
        }
        AlarmScheduler.scheduleWood(context, System.currentTimeMillis() + minutes * 60000L);
        // 5.14: sikringsalarmen ligger ud over den planlagte. Kommer den
        // planlagte aldrig, rejser kaeden sig selv her.
        AlarmScheduler.scheduleSafety(context, System.currentTimeMillis() + SAFETY_MINUTES * 60000L);
        if (minutes != lastPlanned) {
            lastPlanned = minutes;
            Diag.log(context, "braende;naeste;min=" + minutes
                    + ";sikring=" + SAFETY_MINUTES + ";exact=ja");
        }
    }

    /**
     * Hvor langt ude sikringsalarmen ligger, saa den ikke kan doe med kaeden.
     *
     * 5.22 TEST: 5 minutter, og den normale kaede holdes paa 60 minutter
     * (SAFETY_TEST), saa det er sikringen, der vaelter kaeden. Den har aldrig
     * ringet - den bliver planlagt otte gange i doegnet, men det normale tjek kommer altid foerst, saa den er aldrig afproevet.
     *
     * 5.25: testen er bestaaet - sikringen koerte hvert femte minut fra 23.53
     * natten til 6/12 til 03.08 uden et eneste hul. Baade tallet og flaget er
     * derfor sat tilbage til det normale: 30 minutter og ingen test.
     */
    private static final int SAFETY_MINUTES = 30;
    private static final boolean SAFETY_TEST = false;
    private static int lastPlanned = -1;

    /** Tjek med det samme, når funktionen lige er slået til. */
    static void scheduleNow(Context context) {
        AlarmScheduler.cancelWood(context);
        if (TimerStore.woodOn(context) && TimerStore.configured(context)) {
            AlarmScheduler.scheduleWood(context, System.currentTimeMillis() + 5000L);
        }
    }

    static void clearAll(Context context) {
        AlarmScheduler.cancelWood(context);
        // Skrives i loggen, saa en nulstilling af historikken kan ses bagefter.
        Diag.log(context, "braende;nulstillet;maalinger="
                + Diag.count(TimerStore.woodSamples(context)));
        TimerStore.clearWood(context);
    }

    private static double round(double value, int digits) {
        double factor = Math.pow(10, digits);
        return Math.round(value * factor) / factor;
    }

    /** 5.99: et tal fra en tekst, eller fallback naar teksten ikke er et tal. */
    private static double tal(String tekst, double fallback) {
        try {
            return Double.parseDouble(tekst.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    /** Den skjulte historik: tid i sekunder og temperatur i tiendedele. */
    private static final class Samples {
        final List<Long> at = new ArrayList<>();
        final List<Double> temp = new ArrayList<>();

        static Samples load(Context context) {
            Samples samples = new Samples();
            String raw = TimerStore.woodSamples(context);
            if (raw == null || raw.isEmpty()) {
                return samples;
            }
            for (String part : raw.split(";")) {
                int colon = part.indexOf(':');
                if (colon <= 0) {
                    continue;
                }
                try {
                    long sec = Long.parseLong(part.substring(0, colon).trim());
                    double value = Integer.parseInt(part.substring(colon + 1).trim()) / 10.0;
                    samples.at.add(sec);
                    samples.temp.add(value);
                } catch (NumberFormatException ignored) {
                    // Et ødelagt punkt må ikke blokere resten.
                }
            }
            if (samples.at.isEmpty()) {
                // Der stod noget, men intet kunne læses - det skal ses i loggen.
                Diag.log(context, "braende;historik;ulaesbar;tegn=" + raw.length()
                        + ";start=" + raw.substring(0, Math.min(40, raw.length())));
                return samples;
            }
            // Et punkt efter "nu" kan kun komme fra en graf med et andet ur, og
            // saadanne punkter skal hverken flytte "nu" eller hældningen.
            long now = System.currentTimeMillis() / 1000L;
            int future = 0;
            for (int i = samples.at.size() - 1; i >= 0; i--) {
                if (samples.at.get(i) > now + 900L) {
                    samples.at.remove(i);
                    samples.temp.remove(i);
                    future++;
                }
            }
            if (future > 0) {
                Diag.log(context, "braende;historik;fremtid=" + future);
            }
            return samples;
        }

        void add(long sec, double value) {
            int last = at.size() - 1;
            // 5.96: ét punkt i minuttet. Foer var graensen 120 sekunder, saa
            // loggen og historikken fik kun ét punkt hver anden til fjerde
            // minut - og kurvens taender blev slettet, foer modellen saa dem.
            if (last >= 0 && sec - at.get(last) < 50) {
                // Samme tjek to gange: værdien opdateres, men tidspunktet bliver
                // stående. Flyttede man også tidspunktet, blev hvert nyt tjek fra
                // appen (hvert 25. sekund) til en erstatning af det ene punkt, og
                // så blev historikken aldrig længere end ét punkt.
                temp.set(last, value);
                return;
            }
            at.add(sec);
            temp.add(value);
        }

        void prune(long minSec) {
            while (!at.isEmpty() && at.get(0) < minSec) {
                at.remove(0);
                temp.remove(0);
            }
        }

        void save(Context context) {
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < at.size(); i++) {
                if (text.length() > 0) {
                    text.append(';');
                }
                text.append(at.get(i)).append(':').append(Math.round(temp.get(i) * 10.0));
            }
            TimerStore.setWoodSamples(context, text.toString());
        }

        void copyBetween(long since, long until, List<Long> times, List<Double> values) {
            for (int i = 0; i < at.size(); i++) {
                if (at.get(i) >= since && at.get(i) <= until) {
                    times.add(at.get(i));
                    values.add(temp.get(i));
                }
            }
        }
    }
}
