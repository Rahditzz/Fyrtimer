package dk.fyrtimer.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Estimat for, hvornår brændefyret er brændt ud.
 *
 * Temperaturen på et brændefyr svinger meget, mens der er ild i det, og
 * udsvingene bliver mindre, efterhånden som der bliver tomt. Derfor bygges
 * estimatet på et 30-minutters glidende gennemsnit og en hældning fittet over
 * de sidste timer - ikke på de sidste par målinger. Varmetabet sættes i
 * forhold til forskellen mellem kedeltemperaturen og udetemperaturen samt
 * vinden, så et vejrskifte slår igennem på fremskrivningen.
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
    /** Hældningen til visning regnes over de sidste par timer. */
    private static final int TREND_MINUTES = 120;
    private static final long KEEP_SECONDS = 24L * 3600L;
    private static final int MAX_MINUTES = 24 * 60;
    /**
     * 5.72: hvor mange minutter svaret fra det maalte fald i naerheden af
     * tom-graensen hoejst maa vaere. Det er et loft, ikke et bud.
     */
    private static final int BY_FALL_MINUTES = 120;

    /**
     * 5.73: hvor meget det viste tal maa flytte sig pr. tjek, som andel.
     *
     * 9/12 hoppede nedtaellingen mellem 822 og 1054 min seks gange i
     * fyringens foerste kvarter, fordi daempningen trak 12 % ned og klampen
     * trak 25 % op. Nu er der ét trin, som gaar begge veje.
     */
    private static final double TAL_SHARE = 0.05;

    /** 5.73: det mindste trin i minutter, saa smaa tal ogsaa kan naa nul. */
    private static final int TAL_TRIN = 5;

    /**
     * 5.73: hvor meget et nyt raat tal maa flytte det glatte tal (0-1).
     *
     * Det raa tal er en blanding af laengden, fremskrivningen og skaevheden
     * og kan skifte flere hundrede minutter fra tjek til tjek. Et glat tal
     * paa 0,3 tager kanten af springet, saa klampen ikke skal slaas med det
     * hvert minut.
     */
    private static final double TAL_GLAT = 0.3;

    /**
     * 5.74: energibudgettet fra braendkammeret.
     *
     * Et fyldt kammer kan ikke give mere varme, end der er braende i det.
     * 114 liter med 0,8 fyldt er 91 liter stablet braende. Ved 300 kg pr.
     * kubikmeter er det ca. 27 kg, og ved 4,0 kWh pr. kg ca. 109 kWh i
     * braendet. 0,8 af det naar huset: ca. 87 kWh.
     *
     * Ved 5,0 kW bliver det ca. 1050 minutter. Det ligger over medianen for de
     * 16 maalte fyringer (ca. 900 min) og under det loft paa 1129 min, som
     * fremskrivningen i 5.70 selv bruger (laengste maalte fyring x 1,1), saa
     * loftet ikke kapper en normal fyring. Loftet foelger kammeret: bliver
     * kammeret maalt om, flytter loftet sig med.
     */
    private static final double ENERGI_KG_M3 = 300.0;
    private static final double ENERGI_KWH_KG = 4.0;
    private static final double ENERGI_ETA = 0.8;
    private static final double ENERGI_KW = 5.0;

    /** 5.74: hvor mange kg braende der er i et fyldt kammer, eller 0. */
    private static double energiKg(Context context) {
        double liters = WoodVolume.liters(context);
        return liters <= 0 ? 0
                : liters / 1000.0 * WoodVolume.FILL_SHARE * ENERGI_KG_M3;
    }

    /** 5.74: hvor meget varme et fyldt kammer kan give, i kWh. */
    private static double energiKwh(Context context) {
        return energiKg(context) * ENERGI_KWH_KG * ENERGI_ETA;
    }

    /** 5.74: loftet i minutter, eller 0 naar kammeret ikke er maalt. */
    private static int energiMinutter(Context context) {
        double kwh = energiKwh(context);
        return kwh <= 0 ? 0 : (int) Math.round(kwh / ENERGI_KW * 60.0);
    }

    /**
     * 5.74: hvor mange minutter der er tilbage af energibudgettet.
     *
     * Loftet gaelder fra fyringens start, men fra den sidste paafyldning, naar
     * der er fyldt paa: en paafyldning giver et nyt kammer braende. Der taelles
     * ikke byrder, saa samme fyldning ikke kan komme med to gange. NaN betyder,
     * at kammeret ikke er maalt, eller at der ikke er en fyring.
     */
    private static double energiRest(Context context, long burnStart, long lastFillAt,
                                     long now) {
        int loft = energiMinutter(context);
        if (loft <= 0 || burnStart <= 0) {
            return Double.NaN;
        }
        long from = Math.max(burnStart, lastFillAt);
        double brugt = Math.max(0, (now - from) / 60.0);
        return loft - brugt;
    }
    /**
     * Pillefyret melder 0 kW, når det ikke kører. Grænsen er sat et stykke over
     * nul, så en lille resting i målingen ikke får brændefyret til at ligne et
     * kørende pillefyr.
     */
    private static final double EFFECT_LIMIT = 1.0;
    /** Et brændefyr varmer hurtigere op end pillefyret (°C pr. minut). */
    private static final double RISE_LIMIT = 0.9;
    /**
     * 5.19: Saa meget skal temperaturen stige pr. minut, foer det regnes som
     * en ny fyring, NAAR pillefyret ikke koerer. Graensen er lav med vilje:
     * braendefyret varmer langsomt op (5/12: 0,33 K/min), og en cirkulations-
     * pumpe kan ikke loefte temperaturen - den flytter kun varme. Pumpens eget
     * sving er ca. 0,015 K/min, saa 0,05 kan skelne stoj fra en optaending.
     */
    private static final double WOOD_RISE = 0.05;
    /**
     * 5.43: Saa hurtigt loefter pillefyret alene kedlen. 6/12 kl. 14.00-14.20
     * loeftede 7 kW kedlen 0,15 K/min. Gaar stigningen hurtigere end dette,
     * er der ogsaa taendt i braendet, og saa skal starten ligge der - ikke
     * ved 60, hvor pillefyret slipper, for der er braendet allerede i gang.
     */
    private static final double PELLET_RISE = 0.4;
    /**
     * Foreløbig længde på en optænding. Den bruges kun, til appen har målt den
     * første optænding fra påfyldning til udbrændt.
     */
    private static final int FIRST_BURN_MINUTES = 180;
    /** Saa laenge de seneste bud huskes, og hvor ofte de skrives. */
    private static final int HISTORY_KEEP_MINUTES = 60;
    private static final long HISTORY_STEP_SECONDS = 240L;
    /** Et bud er kun sikkert, hvis det har ligget stille i dette vindue. */
    private static final int STEADY_WINDOW_MINUTES = 30;
    private static final int STEADY_TOLERANCE_MINUTES = 15;
    /**
     * 5.54: hvor meget hoejere kurvens tal skal vaere, og hvor laenge det
     * skal holde, foer den viste nedtaelling maa stige. Klampen holdt tallet
     * fast gennem en hel fyring 6/12 (86 min vist, kurven ville 135-255 i
     * timer), saa nedtaellingen blev ubrugelig. Margin og holdetid er valgt,
     * saa et enkelt udsving ikke flytter tallet, men et vedvarende hoejere
     * tal goer.
     */
    private static final int SLIP_MARGIN_MINUTES = 30;
    private static final long SLIP_HOLD_SECONDS = 20 * 60L;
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
    /**
     * 5.59: hvor langt inde i fyringen et roligt bud tidligst maa gemmes.
     * Det foerste bud er et gennemsnit af de tidligere fyringer og er derfor
     * næsten ens for en kort og en lang fyring (simulering 7/12: 233-251 min
     * til alle otte kurver). Efter tre timer findes faldet, der kan skelne.
     */
    private static final int BUD_RO_MINUTES = 180;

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
            // Punkter efter "nu" kan kun komme fra grafen, hvis uret ikke stemmer,
            // og de maa ikke vaere det, der bestemmer, hvor fyret staar.
            samples.copyBetween(now - FIT_MINUTES * 60L, now, times, values);
            if (times.size() < 4
                    || times.get(times.size() - 1) - times.get(0) < 10 * 60L) {
                // Er temperaturen allerede under tom-graensen, kan det siges uden
                // historik: braendet er brændt ud, og der skal fyldes paa.
                if (boilerTemp <= threshold) {
                    out.put("now", round(boilerTemp, 1));
                    return reason(out, "below");
                }
                return reason(out, "nodata");
            }

            double[] smooth = smooth(times, values, SMOOTH_MINUTES);
            double current = smooth[smooth.length - 1];
            double trend = trendPerMinute(times, smooth, now - TREND_MINUTES * 60L);
            // Er faldet i gang, bruges en kortere udjævning, så tallet ikke halter.
            if (trend * 60.0 < -3.0) {
                current = smooth(times, values, 10)[values.size() - 1];
            }
            // Føleren er, hvor fyret staar nu. Historikken kan vaere et par
            // minutter bagud og maa ikke flytte "nu".
            if (!Double.isNaN(boilerTemp)) {
                current = boilerTemp;
            }
            double amplitude = swing(times, values);
            double recentRise = trendPerMinute(times, smooth, now - 25 * 60L);

            List<Long> historyTimes = new ArrayList<>();
            List<Double> historyValues = new ArrayList<>();
            samples.copyBetween(now - KEEP_SECONDS, now, historyTimes, historyValues);
            // Optændingen findes på den udjævnede historik. Et brændefyr svinger
            // op og ned, mens der er ild i det, og på den rå kurve ville hver
            // svingning se ud som en ny optænding.
            double[] historySmooth = smooth(historyTimes, historyValues, SMOOTH_MINUTES);
            long lastUp = lastUpCross(historyTimes, historySmooth, threshold);
            // Er ilden ved at gå ud, falder temperaturen, og udsvingene bliver
            // små. Det må ikke ligne et pillefyr, der har overtaget, så længe
            // der er en optænding, der er ved at ebbe ud. Loftet skal være
            // lige så langt som den længste fyring, appen kan lære: med 12 timer
            // blev en fyring på 22 timer kaldt "pellet", netop mens den ebbede
            // ud, og estimatet forsvandt. Tæt på tom-grænsen tælles den også
            // som ebende ud, uanset hvor fladt temperaturen ligger.
            boolean burningOut = lastUp > 0 && now - lastUp < MAX_MINUTES * 60L
                    && (trend * 60.0 < -0.5 || current - threshold < 8);

            double outdoor = weather == null ? Double.NaN : weather.optDouble("out", Double.NaN);
            double wind = weather == null ? Double.NaN : weather.optDouble("wind", Double.NaN);

            out.put("now", round(current, 1));
            out.put("trend", round(trend * 60.0, 1));
            // Afstanden til tom-graensen skrives med, saa det kan ses, om et bud
            // bygger paa et lille spring eller paa naesten hele skalaen.
            out.put("margin", round(current - threshold, 1));
            // Den korte haeldning ved siden af den lange: "trend" er 120
            // minutter og hanger efter et fald, saa et fyr, der lige er taendt,
            // kan stige, mens trend stadig er staerkt negativ (5/12). Uden det
            // tal blev en stigning laest som fortsat fald.
            out.put("stigning25", round(recentRise * 60.0, 1));
            out.put("amp", round(Math.max(0, amplitude), 1));
            out.put("samples", times.size());
            if (!Double.isNaN(effectKw)) {
                out.put("kw", round(effectKw, 1));
            }
            // Pillefyrets egen tilstand og forbrug. De afgør endnu ikke noget,
            // men uden dem kan et bud ikke forklares ud fra, hvem der varmede.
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

            // Pillefyrets egen tilstand er det sikreste svar, derefter effekten.
            // Står tilstanden på optænding eller drift, kører pillefyret, uanset
            // hvad effekten viser - og saa er det ikke braendet, der varmer.
            boolean pelletState = isPelletState(state);
            boolean pelletEffect = pelletState
                    || (!Double.isNaN(effectKw) && effectKw > EFFECT_LIMIT);
            boolean woodRise = !Double.isNaN(effectKw) && effectKw <= EFFECT_LIMIT
                    && recentRise > RISE_LIMIT;
            double swingLimit = TimerStore.woodSwingLimit(context);
            // 5.19: koerer pillefyret ikke, er der kun braendet tilbage. Saa er
            // en stigning braende - ogsaa selv om den er langsom (5/12: 0,33
            // K/min mod RISE_LIMIT paa 0,9). Det afgoer baade, om det maa kaldes
            // et braendefyr, og hvor ankeret ligger.
            boolean woodRiseOnly = !pelletEffect && recentRise > WOOD_RISE;
            // Graensen og alderen paa "ligner pillefyr" skrives med, saa et
            // forkert svar kan forklares ud fra tallene i stedet for at gaettes.
            out.put("swing", round(swingLimit, 3));
            long pelletSince = TimerStore.woodPelletSince(context);
            if (pelletSince > 0) {
                out.put("pellet_since", Math.round((now - pelletSince) / 60.0));
            }
            if (state != null && !state.isEmpty()) {
                out.put("state", state);
            }
            if (!Double.isNaN(effectKw) && amplitude >= 0) {
                // Effekten er et sikkert svar, så grænsen kan læres af den.
                if (pelletEffect) {
                    TimerStore.learnWoodSwing(context, amplitude, true);
                } else if (woodRise || amplitude >= 1.2) {
                    TimerStore.learnWoodSwing(context, amplitude, false);
                }
            }
            if (pelletEffect) {
                // Brændefyret kan sagtens være ved at tage over, mens pillefyret
                // stadig har effekt. Uden en linje ser det ud som om intet skete,
                // indtil pillefyret stopper - 2/12 gik der 18 minutter sådan.
                if (recentRise > RISE_LIMIT) {
                    long waitAt = TimerStore.woodWaitAt(context);
                    if (waitAt <= 0L || now - waitAt >= 30 * 60L) {
                        TimerStore.setWoodWaitAt(context, now);
                        Diag.log(context, "braende;venter;grund=pille;stigning="
                                + round(recentRise, 2)
                                + ";kw=" + (Double.isNaN(effectKw) ? "?" : round(effectKw, 1))
                                + ";temp=" + round(boilerTemp, 1));
                    }
                }
                // 5.43: pillefyret alene kan ikke loefte kedlen saa hurtigt.
                // Sker det alligevel, er braendet taendt, og starten gemmes -
                // ogsaa selv om pillefyret stadig koerer og tallet ikke vises.
                // 5.46: recentRise er haeldningen paa den udjaevnde kurve, og den
                // hanger 12-15 min efter. 6/12 naaede den 0,35 K/min, mens den
                // raa stigning var 0,54-1,36 - altsaa aldrig over 0,4, og grenen
                // blev aldrig brugt. Derfor maales der nu ogsaa paa de raa tal.
                double rawRiseNow = rawRise(historyTimes, historyValues, 15);
                if (recentRise > PELLET_RISE || rawRiseNow > PELLET_RISE) {
                    double[] rawValues = new double[historyValues.size()];
                    for (int i = 0; i < rawValues.length; i++) {
                        rawValues[i] = historyValues.get(i);
                    }
                    long fast = fastRiseAt(historyTimes, rawValues, PELLET_RISE);
                    if (fast <= 0) {
                        fast = fastRiseAt(historyTimes, historySmooth, PELLET_RISE);
                    }
                    if (fast > 0 && fast > TimerStore.woodPelletStart(context)) {
                        TimerStore.setWoodPelletStart(context, fast);
                        Diag.log(context, "braende;pille;hurtig="
                                + round(Math.max(recentRise, rawRiseNow), 2)
                                + ";start=" + fast + ";temp=" + round(boilerTemp, 1)
                                + ";kw=" + (Double.isNaN(effectKw) ? "?" : round(effectKw, 1)));
                    }
                }
                TimerStore.setWoodPelletSince(context, 0L);
                return reason(out, "pellet");
            }
            // Grænsen må ikke vokse sig så høj, at et rigtigt brændefyr bliver
            // kaldt pillefyr.
            boolean looksLikePellet = !burningOut && amplitude >= 0
                    && amplitude < Math.min(swingLimit, 1.2) && !woodRise
                    && !woodRiseOnly;
            if (looksLikePellet) {
                // Et pillefyr eller et køligt fyr svinger kun lidt - så er der
                // ikke noget brændefyr at regne tiden på. Men et brændefyr, der
                // er ved at ebbe ud, svinger også kun lidt, så det skal se
                // forkert ud i et kvarter, før estimatet opgives.
                long since = TimerStore.woodPelletSince(context);
                if (since <= 0) {
                    since = now;
                    TimerStore.setWoodPelletSince(context, since);
                }
                if (now - since >= 15 * 60L) {
                    return reason(out, "pellet");
                }
            } else {
                TimerStore.setWoodPelletSince(context, 0L);
            }
            // Fyringen skal læres, også når den er brændt ud. Før blev der
            // returneret med "below" her, inden læringen blev kaldt, så en fyring,
            // der brændte ud, aldrig blev lært af den levende vej - kun af grafen,
            // som ikke kender det bud, appen gav. Derfor stod der bud=0 i udfaldet,
            // og skævheden kunne ikke rettes (2/12: fyringen 21.16-02.36 blev
            // lært af froe kl. 04.12 med bud=0).
            learnHistory(context, historyTimes, historyValues, threshold, outdoor, wind, true);
            // 5.20: ankeret skal ikke vente paa krydsningen af tom-graensen.
            // Hele ankerblokken nedenfor ligger efter returen her, saa 5.19's
            // regel kunne aldrig komme til at koere, mens temperaturen var under
            // graensen - og det var praecis hele pointen (5/12: temperaturen
            // vendte 22.25, men ankeret faldt foerst ved krydsningen 23.1x).
            // Gaar pillefyret ikke, og stiger temperaturen, saettes ankeret nu.
            // 5.25: er der allerede sat et anker for den fyring, der er i gang, maa
            // det ikke flytte sig. 0 betyder "ingen fyring i gang" - og det bliver
            // kun 0 igen, naar fyringen er slut (se nedenfor).
            long anchorLock = TimerStore.woodAnchorBurn(context);
            // 5.47: en laas, der er sat af en tidligere fyring, skal slippes,
            // ogsaa mens temperaturen staar over tom-graensen. 5.46 holdt op med
            // at saette en forkert laas, men den laas, 5.45 havde gemt (5/12 kl.
            // 22.31), blev aldrig sluppet: slippet laa kun i grenen under graensen,
            // og der kom temperaturen aldrig ned igen i den fyring, der blev
            // taendt 6/12 kl. 16.19. Ankeret stod derfor atten timer forkert hele
            // fyringen igennem, og fyringen kunne ikke maales.
            // En braendefyring varer ikke atten timer, og har temperaturen ligget
            // en time under graensen efter laasen, er det en udbraending - ikke
            // optaendingens egen opvarmning, som varer tyve minutter.
            long outAt = current > threshold
                    ? outStart(historyTimes, historyValues, threshold, 60) : 0L;
            // 5.50: hvor begyndte optaendingen? Den findes som det punkt, hvor
            // den raa 15-minutters stigning overstiger det, pillefyret alene kan
            // (PELLET_RISE = 0,4 K/min; pillefyret gav 6/12 0,09), og derefter
            // et halvt liv tilbage til det koldeste punkt og frem til det sidste
            // punkt, der stadig ligger inden for 1 K af det.
            // 5.48's knæk-tilpasning er forkastet: den landede 15.48.30 paa
            // fyringen 6/12, hvor optaendingen var 16.19.30 - 31 min for tidligt.
            long fastAt = 0;
            if (current > threshold) {
                long until = lastUp > 0 ? lastUp : now;
                long from = Math.max(outAt > 0 ? outAt : now - 12 * 3600L,
                        until - 6 * 3600L);
                fastAt = riseFromFast(historyTimes, historyValues, from, until);
            }
            // 5.75: et tryk paa «Fyld Fyldt», der blev sat som «hører til
            // fyringen, der starter nu», er bevis paa, at den gamle fyring er
            // slut. 9/12 stod ankeret paa 06:25-fyringen kl. 20.24 - over tolv
            // timer efter - fordi temperaturen kun var under graensen i tolv
            // minutter, og slippet nedenfor kraever tres. Trykket bliver ikke
            // ankeret (5.48); det slipper kun den gamle laas, saa stigningen
            // kan saette det nye.
            // Alder alene er ikke nok: en braendefyring varer i median 900 min,
            // saa et tryk midt i en levende fyring maa ikke flytte ankeret.
            // Slippet kraever derfor, at estimatet har meldt «below» - altsaa at
            // temperaturen var under tom-graensen - og at trykket er brugt én
            // gang.
            long tapNew = TimerStore.woodFillTapAnchor(context, now, 6 * 3600L);
            boolean wasBelow = "below".equals(
                    TimerStore.woodEstimateJson(context).optString("reason", ""));
            boolean pressedNew = anchorLock > 0 && tapNew > anchorLock
                    && wasBelow
                    && now - anchorLock > 30 * 60L
                    && TimerStore.woodFillTapUsed(context) != tapNew;
            if (pressedNew) {
                TimerStore.setWoodFillTapUsed(context, tapNew);
            }
            boolean staleAnchor = anchorLock > 0
                    && (now - anchorLock > 18 * 3600L || outAt > anchorLock
                    || pressedNew);
            if (staleAnchor) {
                TimerStore.setWoodAnchorBurn(context, 0L);
                if (!pressedNew) {
                    // 5.75: en maalt pille-start er det sikreste tidspunkt, der
                    // findes. Den maa ikke smides vaek, naar det er et tryk -
                    // ikke en udbraending - der slipper laasen.
                    TimerStore.setWoodPelletStart(context, 0L);
                }
                Diag.log(context, "braende;anker;slip;grund="
                        + (pressedNew ? "nyt_fyr"
                        : outAt > anchorLock ? "udbraendt" : "gammel")
                        + ";fra=" + anchorLock + ";ude=" + outAt
                        + ";hurtig=" + fastAt
                        + ";temp=" + round(current, 1));
                anchorLock = 0;
            }
            if (anchorLock <= 0 && current > threshold) {
                // 5.25: en fyring, der allerede er i gang, har sit anker fra den version,
                // der koerte - fx naar appen opdateres midt i en fyring. Saa laases det
                // anker, der staar, i stedet for at regne et nyt ud midt i fyringen.
                long running = TimerStore.woodEstimateJson(context).optLong("burn_start", 0L);
                if (running > 0 && now - running > 2 * 3600L
                        // 5.26: keepState bevarer burn_start efter en afsluttet
                        // fyring, saa alene alderen kunne laase den GAMLE fyrings
                        // start ved en ny optaending. Har temperaturen vaeret
                        // under graensen i mindst 10 minutter efter den, er det
                        // ikke en fyring, der er i gang, men en ny.
                        // 5.45: 5.26 spurgte, om HELE den sidste halve time havde
                        // ligget under graensen. Det goer den aldrig ved krydsningen,
                        // hvor den netop er kommet over - saa den gamle fyrings start
                        // blev laast hver gang. 6/12 kl. 16.43 blev ankeret laast til
                        // 5/12 kl. 22.31, atten timer for tidligt, paa en fyring der
                        // blev taendt 16.22. Nu spoerges der, om temperaturen har
                        // ligget under graensen i mindst 10 minutter efter starten
                        // (dipSince). Er fyringen virkelig i gang, er svaret nej, og
                        // kun saa maa ankeret laases.
                        && !pressedNew
                        && !dipSince(historyTimes, historyValues, running, threshold, 10)) {
                    TimerStore.setWoodAnchorBurn(context, running);
                    anchorLock = running;
                    Diag.log(context, "braende;anker;laast;fra=" + running);
                }
            }
            long riseAt = woodRiseOnly
                    ? riseStart(historyTimes, historySmooth, historyValues) : 0L;
            // 5.46: 5.43 har maalt, hvor stigningen blev hurtigere end pillefyret
            // alene - ogsaa mens pillefyret stadig koerte. Det tidspunkt ligger
            // senere end det koldeste punkt i den sidste time, som riseStart
            // finder. 6/12 blev den kolde top i pillefyrets langsomme opvarmning
            // valgt (ca. 16.00) i stedet for de 16.30, hvor baalet tog over.
            long fastAnchorAt = TimerStore.woodPelletStart(context);
            // 5.69: punktet fra pille-hurtig-reglen er en maalt tid, ikke et
            // gaet. 8/12 kl. 16.26.15 blev det sat rigtigt (temp 55,3), men
            // den laerte startrettelse trak 55 minutter fra og lagde ankeret
            // 15.31.15 - midt i pille-drift paa 48 K, 55 min foer optaendingen.
            // Rettelsen hoerer kun til riseStart-stien og maa ikke roere den
            // maalte tid.
            // 5.71: den maalte tid maa ikke tabe til kurvens punkt. 8/12 laa
            // kurvens punkt senere end den maalte 16.26.15, saa reglen faldt
            // tilbage til riseStart-stien, og den laerte rettelse blev trukket
            // fra: ankeret blev 15.31.15 - 36 min foer optaendingen og midt i
            // et fladt stykke paa 48,9-49,2 K. Er tiden maalt, vinder den.
            boolean fromPelletFast = fastAnchorAt > 0
                    && now - fastAnchorAt <= 120 * 60L;
            if (fromPelletFast) {
                riseAt = fastAnchorAt;
            }
            // 5.48/5.50: trykket paa «Fyld» er ikke ankeret - knapperne skal
            // kunne fjernes - og kurven finder optaendingen, ogsaa naar fyringen
            // er timer gammel, hvor riseStart kun ser den sidste time.
            // Maalt: 6/12 16.23.47 mod optaendingen 16.19.30 (+4,3 min),
            // nattefyringen 5/12 +8,7 min - lidt sent, aldrig for tidligt.
            String anchorWhy = fastAt > 0 ? "hurtig"
                    : fromPelletFast ? "pille_hurtig" : "stigning";
            long anchorAt = fastAt > 0 ? fastAt : riseAt;
            // 5.50: engangs-rettelse af det anker, 5.48 satte 31 min for tidligt
            // paa fyringen 6/12 (15.48.30 i stedet for 16.19.30). Den maa kun
            // ske én gang, kun paa en laas der er under seks timer gammel, og
            // kun naar det nye anker ligger 10-60 min senere - saa en laas, der
            // er sat af 5.50 selv, aldrig bliver roert.
            boolean repair = current > threshold && !TimerStore.anchor550Done(context)
                    && anchorLock > 0 && fastAt > anchorLock
                    && fastAt - anchorLock >= 10 * 60L
                    && fastAt - anchorLock <= 60 * 60L
                    && now - anchorLock <= 6 * 3600L;
            if (current > threshold && !TimerStore.anchor550Done(context)) {
                TimerStore.setAnchor550Done(context);
            }
            long freshAnchor = 0;
            if (anchorAt > 0) {
                JSONObject earlier = TimerStore.woodEstimateJson(context);
                long earlierStart = earlier.optLong("burn_start", 0L);
                // Ankeret maa kun flyttes, naar den fyring, der staar i estimatet,
                // er forbi: enten er den ikke sat af denne regel, eller ogsaa er
                // den krydset og slukket siden. Ellers ville en paafyldning midt i
                // en fyring flytte starten, og det var netop fejlen 2/12.
                // 5.47: er laasen lige sluppet som gammel, er fyringen beviseligt
                // en anden, og saa maa ankeret flyttes med det samme.
                boolean armed = repair || staleAnchor || earlierStart <= 0
                        || TimerStore.woodRiseAnchor(context) != earlierStart
                        || lastUp > earlierStart;
                boolean dippedSince = earlierStart <= 0
                        || dipSince(historyTimes, historyValues, earlierStart, threshold, 10);
                if ((anchorLock <= 0 || repair) && armed && dippedSince
                        && anchorAt > earlierStart) {
                    if (repair) {
                        Diag.log(context, "braende;anker;ret550;fra=" + anchorLock
                                + ";til=" + anchorAt);
                    }
                    // 5.32: ankeret saettes, naar temperaturen begynder at stige - pr.
                    // definition senere end optaendingen. Natten til 6/12 blev fyret taendt
                    // 22.30, men ankeret faldt 23.26. Rettelser af starten gemmes, og deres
                    // median flytter de naeste ankere samme sted hen uden et tryk.
                    // 5.69: kom tiden fra pille-hurtig-punktet, er den allerede
                    // maalt - saa maa den laerte rettelse ikke traekkes fra.
                    int ret = fastAt > 0 || fromPelletFast
                            ? 0 : TimerStore.woodStartShift(context);
                    // 5.71: rettelsen var 55 minutter - en sum af gamle tryk,
                    // ikke en maalt forsinkelse. Maalt i 5.48 var den 4-9
                    // minutter, saa den maa ikke flytte et anker mere end en
                    // halv time.
                    ret = Math.max(-30, Math.min(30, ret));
                    long chosen = fastAt > 0 ? fastAt : riseAt - ret * 60L;
                    if (chosen > now) {
                        chosen = now;
                    }
                    // Det hurtige anker kan ligge timer tilbage og maa ikke skubbes
                    // frem af den laerte rettelse; klampen hoerer til den korte kurve.
                    if (fastAt <= 0 && chosen < riseAt - WoodStart.MAX_SHIFT * 60L) {
                        chosen = riseAt - WoodStart.MAX_SHIFT * 60L;
                    }
                    // 5.71: et anker maa ikke ligge i et fladt stykke. 8/12
                    // stod temperaturen stille paa 48,9-49,2 K i 40 minutter,
                    // og ankeret blev lagt midt i det, 36 min foer ilden.
                    // Kurven skal have rejst sig mindst 2 K inden for 15
                    // minutter; sker det foerst senere, flyttes ankeret frem
                    // til det punkt, hvor rejsningen faktisk begyndte.
                    // En maalt pille-tid kan vaere foraeldet, naar pillefyret
                    // stoppede uden at slippe laasen, saa gulvet gaelder begge
                    // veje.
                    if (fastAt <= 0) {
                        long confirmed = riseConfirmed(historyTimes, historyValues,
                                chosen, 15 * 60L, 2.0);
                        if (confirmed > 0 && confirmed - chosen > 20 * 60L) {
                            chosen = confirmed;
                        }
                    }
                    out.put("burn_start", chosen);
                    TimerStore.setWoodRiseAnchor(context, chosen);
                    TimerStore.setWoodAnchorBurn(context, chosen);
                    anchorLock = chosen;
                    freshAnchor = chosen;
                    Diag.log(context, "braende;anker;stigning=" + chosen
                            + ";krydsning=" + lastUp + ";valgt=" + chosen
                            + ";grund=" + anchorWhy + ";hurtig=" + fastAt
                            + ";temp=" + round(current, 1)
                            + ";pille_top=" + TimerStore.pelletTopAt(context)
                            + ";foer=" + earlierStart + ";laast=1"
                            + (ret != 0 || fromPelletFast
                                ? ";ret=" + ret : ""));
                }
            }
            // 5.71: et anker, der allerede var laast, blev foer staaende hele
            // fyringen, ogsaa naar kurven senere viste, at der ikke var ild i
            // fyret paa det tidspunkt. 8/12 blev fyringen derfor laert 36
            // minutter for lang. Rettelsen maa kun ske én gang pr. fyring,
            // kun naar en rejsning er maalt senere, og kun naar kurven - ikke
            // et tryk - satte ankeret.
            long flatFix = TimerStore.woodFlatFix(context);
            // 5.72: spoergsmaalet var, om der fandtes en hurtig stigning - ikke
            // om ankeret kom fra kurven. Efter en optaending findes den altid
            // (ilden rejser sig hurtigere, end pillefyret kan), saa svaret var
            // nej fra foerste tjek efter krydsningen, og rettelsen kunne
            // aldrig koere. 9/12 stod ankeret derfor paa 15.31.15 hele natten,
            // selv om 5.71 havde rettelsen - og fyringen blev laert 30 min for
            // lang. Nu springes kun et anker over, der er en MAALT pille-tid.
            if (anchorLock > 0 && flatFix != anchorLock
                    && anchorLock != TimerStore.woodPelletStart(context)
                    && anchorLock != TimerStore.woodFixLast(context)
                    && current > threshold && now - anchorLock <= 12 * 3600L) {
                long confirmed = riseConfirmed(historyTimes, historyValues,
                        anchorLock, 15 * 60L, 2.0);
                if (confirmed > 0 && confirmed - anchorLock > 20 * 60L) {
                    Diag.log(context, "braende;anker;ret;fra=" + anchorLock
                            + ";til=" + confirmed + ";grund=flad");
                    TimerStore.setWoodAnchorBurn(context, confirmed);
                    TimerStore.setWoodRiseAnchor(context, confirmed);
                    TimerStore.setWoodFlatFix(context, confirmed);
                    // 5.71: rejsningen skal gaelde i det samme tjek. Uden
                    // freshAnchor blev forloeb og baand regnet paa det gamle
                    // anker, mens det gemte var det nye.
                    freshAnchor = confirmed;
                    anchorLock = confirmed;
                    out.put("burn_start", confirmed);
                }
            }
            if (current <= threshold) {
                // 5.25: fyringen er slut, naar temperaturen har vaeret over graensen efter
                // ankeret og derefter har ligget under den i en halv time. Saa maa den
                // naeste optaending saette et nyt anker. Laasen maa ikke slippes i det
                // oejeblik, den blev sat foer optaendingen - der ligger temperaturen jo
                // netop under graensen endnu, og det var netop den fejl, der lod ankeret
                // vandre ni gange natten til 6/12. Atten timer har ingen braendefyring
                // varet, saa den slipper ogsaa en laas, der blev efterladt.
                if (anchorLock > 0 && (now - anchorLock > 18 * 3600L
                        || (lastUp > anchorLock
                        && belowWindow(historyTimes, historyValues, threshold, 30)))) {
                    TimerStore.setWoodAnchorBurn(context, 0L);
                    TimerStore.setWoodPelletStart(context, 0L);
                    Diag.log(context, "braende;anker;slip;efter=" + anchorLock);
                }
                return reason(out, "below");
            }

            if (!Double.isNaN(outdoor)) {
                out.put("out", round(outdoor, 1));
            }
            if (!Double.isNaN(wind)) {
                out.put("wind", round(wind, 1));
            }
            JSONArray forecast = weather == null ? null : weather.optJSONArray("fc");

            // Hvor lang tid siden er det, der blev fyldt på? Det er sidste
            // gang, temperaturen krydsede op over tom-temperaturen, og det er
            // det bedste holdepunkt: et brændefyr holder temperaturen oppe,
            // mens det brænder, og falder først, når brændet slipper op.
            List<WoodModel.Burn> burns = WoodModel.load(context);
            // Brændet regnes fra optændingen, ikke fra hver påfyldning: en top,
            // der bliver mindre, er ikke en ny optænding, men netop tegnet på,
            // at brændet er ved at slippe op. Kun når der slet ikke er nogen
            // krydsning i historikken, bruges en påfyldning som holdepunkt.
            // Paafyldninger undervejs findes som et spring op i temperaturen -
            // ikke som en ny top. Springet skal vaere stoerre end svingningerne,
            // saa en almindelig pausefyringscyklus ikke bliver laest som braende.
            double fillRateNow = WoodModel.fillRate(burns);
            double swingFill = swing(times, values);
            // Fyrets egen bølge over den sidste time. Den skal et spring slå,
            // ellers bliver en almindelig pausefyringscyklus laest som paafyldning.
            double fillRange = range(historyTimes, historyValues, 60 * 60L);
            long fillAt = lastFill(historyTimes, historyValues, fillRateNow, swingFill,
                    fillRange);
            // Hvor stort springet var ved den fundne påfyldning, og hvor stort
            // det skulle være. Står de to tal i loggen, kan en rigtig påfyldning
            // kendes fra et almindeligt sving i fyret.
            double fillRise = Double.NaN;
            if (fillAt > 0) {
                for (int i = 0; i < historyTimes.size(); i++) {
                    if (historyTimes.get(i) == fillAt) {
                        double fillLow = historyValues.get(i);
                        for (int j = i - 1; j >= 0
                                && historyTimes.get(i) - historyTimes.get(j) <= 20 * 60L; j--) {
                            fillLow = Math.min(fillLow, historyValues.get(j));
                        }
                        fillRise = historyValues.get(i) - fillLow;
                        break;
                    }
                }
            }
            // Optændingen tælles fra det spring, hvor temperaturen pludselig
            // stiger - ikke fra den krydsning af tom-grænsen, der kan ligge
            // midt i en fyring. Et brændefyr kan stå og syde omkring grænsen
            // længe, og så blev både starttemperaturen og stigningen målt
            // midt i optændingen (1/12: ankeret lå ~17 min for sent, og et
            // spring på 53 K blev målt til 40).
            long jumpAt = jumpStart(historyTimes, historyValues, threshold);
            long candidate = jumpAt > 0 ? jumpAt : lastUp;
            // 5.14: pillefyret kan have lavet den top, braendet har overtaget.
            // Ligger dets effekttop lige foer krydsningen, er det det bedste
            // anker - stigningen kan vaere for svag til at blive kaldt et
            // spring (4/12: 0,88 mod graensen 0,9, og ankeret faldt 53 min for
            // sent). Kun naar der ikke blev fundet et spring, og kun hvis
            // toppen ligger efter en eventuel paafyldning.
            // 5.43: blev braendet taendt, mens pillefyret koerte, ligger starten
            // der, hvor det begyndte at gaa hurtigt. Det tidspunkt er maalt, mens
            // pillefyret koerte, og det gaar forud for pillefyrets effekttop, som
            // foerst kan findes ved krydsningen.
            long fastStart = TimerStore.woodPelletStart(context);
            boolean fastAnchor = false;
            if (jumpAt <= 0 && fastStart > 0 && fastStart < lastUp
                    && lastUp - fastStart <= 120 * 60L
                    && (fillAt <= 0 || fastStart >= fillAt)
                    // 5.44: tiden maa kun bruges, naar pillefyret var med. Har
                    // kedlen vaeret under tom-graensen minus 10 efter den, er
                    // det et brandefyr, der er taendt paa en kold kedel - og
                    // saa skal ankeret saettes, som det altid er blevet.
                    // 5.46: niveauet var fast (tom-graensen minus 10). En kold
                    // kedel, hvor pillefyret varmer fra 45 grader, ligger altid
                    // derunder, saa en aegte maalt start blev afvist. Nu maales
                    // der relativt: er kedlen faldet 5 K under temperaturen ved
                    // starten, var det en anden og koldere fyring.
                    && (Double.isNaN(tempAt(historyTimes, historyValues, fastStart))
                    || !droppedBelow(historyTimes, historyValues, fastStart,
                            tempAt(historyTimes, historyValues, fastStart) - 5))) {
                candidate = fastStart;
                fastAnchor = true;
            }
            long pelletTop = TimerStore.pelletTopAt(context);
            boolean pelletAnchor = false;
            if (jumpAt <= 0 && !fastAnchor && pelletTop > 0 && pelletTop < lastUp
                    && lastUp - pelletTop <= 180 * 60L
                    && (fillAt <= 0 || pelletTop >= fillAt)) {
                candidate = pelletTop;
                pelletAnchor = true;
            }
            if (candidate <= 0) {
                candidate = fillAt;
            }
            // 5.19: koerer pillefyret ikke, er der kun braendet tilbage. Saa er
            // en stigning en ny fyring, ogsaa selv om kurven endnu ikke er over
            // tom-graensen - og stigningen selv er ankeret. Foer blev et fyr,
            // der steg 0,33 K/min, kaldt "pillefyr", indtil det krydsede 60,
            // og ankeret faldt derfor ved krydsningen i stedet for ved
            // optaendingen. Pillefyrets effekt og tilstand er det sikre svar:
            // det er den eneste anden varmekilde paa den maalte kedel.
            boolean riseAnchor = false;
            if (woodRiseOnly) {
                if (riseAt > candidate) {
                    candidate = riseAt;
                    pelletAnchor = false;
                    fastAnchor = false;
                    riseAnchor = true;
                }
            }
            JSONObject previousEstimate = TimerStore.woodEstimateJson(context);
            // Skaevheden blev laert, mens optaendingen blev talt fra et spring,
            // der laa for sent. Den nulstilles én gang, saa den kan laeres
            // rigtigt igen ud fra de rettede fyringer.
            TimerStore.resetWoodBiasOnce(context);
            long previousStart = previousEstimate.optLong("burn_start", 0L);
            // Et nyt spring er kun en ny optaending, hvis fyret var nede ved
            // tom-graensen imellem. Ellers er det en paafyldning eller et
            // sving omkring setpunktet, og nedtaellingen maa ikke starte forfra: 2/12 blev
            // samme fyring (start 16.54) talt som seks optaendinger, og
            // burn_start endte 3 timer 39 min for sent. Baade laasen og den
            // laerte varighed blev derfor 29 % for kort.
            // 5.75: et tryk paa «Fyld Fyldt» efter en gammel fyring tæller som
            // det fald, der beviser, at den er slut - ogsaa naar temperaturen
            // kun var under graensen i faa minutter.
            boolean dipped = pressedNew || (previousStart > 0
                    && dipSince(historyTimes, historyValues, previousStart, threshold, 10));
            // Starten maa kun flytte sig, naar det er bevist, at fyret var nede
            // under tom-graensen imellem. Ellers bliver den staaende - ogsaa
            // selv om den udjævnede kurve peger et andet sted hen.
            //
            // 3/12 skiftede burn_start mellem i gaar kl. 20.33 og i dag kl.
            // 09.19 ved HVERT tjek, fordi den udjævnede kurve halter en halv
            // time og pegede paa den gamle krydsning. Vaernet daekkede kun at
            // flytte starten frem, ikke tilbage.
            long burnStart;
            if (freshAnchor > 0) {
                // 5.46: ankeret blev sat for denne fyring et par linjer ovenfor.
                // Foer blev det overskrevet af den forrige fyrings start, fordi
                // laasen nu var sat - og saa stod estimatet paa den gamle start
                // hele fyringen igennem (6/12: 5/12 kl. 22.31).
                burnStart = freshAnchor;
            } else if (previousStart <= 0) {
                burnStart = candidate;
                // 5.25: den foerste start paa en fyring laases med det samme, saa den
                // ikke kan flyttes bagefter.
                if (burnStart > 0) {
                    TimerStore.setWoodAnchorBurn(context, burnStart);
                    anchorLock = burnStart;
                }
            } else if (!dipped || anchorLock > 0) {
                burnStart = previousStart;
            } else {
                // Ny fyring efter et fald. Den raa krydsning er nok, naar
                // faldet er bevist: en kold kedel stiger for svagt til at blive
                // kaldt et spring (41,8 grader gav 0,77 K/min mod graensen
                // 0,9). Tag den nyeste af de to, men aldrig noget aeldre end
                // den start, der allerede stod.
                double[] rawHistory = new double[historyValues.size()];
                for (int i = 0; i < rawHistory.length; i++) {
                    rawHistory[i] = historyValues.get(i);
                }
                long rawUp = lastUpCross(historyTimes, rawHistory, threshold);
                // Stigningen begynder, foer graensen krydses. Foer blev den sene
                // af de to valgt, og saa laa ankeret midt i optaendingen: 4/12
                // kl. 13.59 i stedet for 13.42, hvor stigningen begyndte.
                long next = candidate > 0 && rawUp > candidate
                        && rawUp - candidate <= 120 * 60L
                        ? candidate : Math.max(candidate, rawUp);
                burnStart = next > previousStart ? next : previousStart;
                if (burnStart > 0) {
                    TimerStore.setWoodAnchorBurn(context, burnStart);
                    anchorLock = burnStart;
                }
                // Ankeret er det, hele maalingen hviler paa. Derfor skrives alle
                // tre tidspunkter: hvor stigningen begyndte, hvor graensen blev
                // krydset, og hvad der blev valgt.
                // 5.22: linjen blev skrevet ved HVERT tjek, saa længe
                // temperaturen laa inden for 2 K af graensen (5/12 kl. 23.11,
                // 23.23, 23.26, 23.28 - samme vaerdi hver gang). Nu skrives den
                // kun, naar ankeret flytter sig.
                if (burnStart != previousStart) {
                    Diag.log(context, "braende;anker;stigning=" + candidate
                            + ";krydsning=" + rawUp + ";valgt=" + burnStart
                            + ";grund=" + (fastAnchor ? "pille_hurtig"
                            : pelletAnchor ? "pille_top"
                            : riseAnchor ? "stigning" : "spring")
                            + ";pille_top=" + pelletTop);
                }
            }
            boolean newBurn = false;
            if (burnStart > 0 && burnStart != previousStart) {
                newBurn = true;
                int newest = historyTimes.size() - 1;
                int back = newest > 0 ? indexBefore(historyTimes, newest, 5) : -1;
                double jumpRate = back >= 0 && historyTimes.get(newest) > historyTimes.get(back)
                        ? (historyValues.get(newest) - historyValues.get(back))
                        / ((historyTimes.get(newest) - historyTimes.get(back)) / 60.0)
                        : 0;
                Diag.log(context, "braende;start;temp=" + round(boilerTemp, 1)
                        + ";stigning=" + round(jumpRate, 2)
                        + ";pellet=" + (state == null || state.isEmpty() ? "nej" : state));
            }
            // Toppen findes paa den udjævnede kurve, men kun inden for den fyring,
            // der er i gang. Foer blev der ledt i hele historikken, og saa var
            // "den nyeste top" den foregaaende fyrings top, som kunne vaere
            // flere timer gammel: et fald paa faa minutter blev regnet som
            // mange timers fald, fremskrivningen fik al vaegten med det samme,
            // og et fyr, der lige var taendt, fik et bud paa 25 minutter, mens
            // det var ved at varme op (log 30/11 kl. 20:45: proj=25, by=927).
            int topIndex = peakIndex(smooth, times, burnStart);
            // Hvor længe temperaturen har været på vej ned fra den nyeste top.
            double decline = (now - times.get(topIndex)) / 60.0;
            // Haeldningen fittes paa de raa maalinger fra den nyeste top og frem,
            // saa svingningerne ikke trækker den, og varmetabet korrigeres for
            // hvor meget kedlen er varmere end udeluften og for vinden.
            double[] raw = rawTrend(times, values, topIndex);
            double factor = windFactor(wind);
            boolean hasWeather = !Double.isNaN(outdoor) && !Double.isNaN(wind);
            double peakNow = 0;
            double beforeFill = Double.NaN;
            if (burnStart > 0) {
                for (int i = 0; i < historyTimes.size(); i++) {
                    long at = historyTimes.get(i);
                    if (at >= burnStart) {
                        peakNow = Math.max(peakNow, historyValues.get(i));
                    } else if (at >= burnStart - 45 * 60L) {
                        // Niveauet lige før påfyldningen.
                        beforeFill = Double.isNaN(beforeFill)
                                ? historyValues.get(i) : Math.min(beforeFill, historyValues.get(i));
                    }
                }
            }
            // Hvor stort et spring temperaturen tog ved påfyldningen. Et halvt
            // fyld og en påfyldning på et varmt fyr springer mindre op.
            double rise = peakNow > 0 && !Double.isNaN(beforeFill)
                    ? Math.max(0, peakNow - beforeFill) : Double.NaN;
            int draws = burnStart > 0 ? TimerStore.woodDhwSince(context, burnStart) : 0;
            double driftNow = trendPerMinute(times, smooth, now - 60 * 60L) * 60.0;
            boolean learned = WoodModel.learned(burns);
            // Temperaturen lige før springet - altså hvor koldt fyret stod, da
            // der blev fyldt på. Et koldt fyr skal varme huset op og brænder
            // kortere end et, der kun vedligeholder.
            double startTemp = beforeFill;
            // 5.69: den lineære model må først sætte tallet, når fyringen har
            // sin egen kurve. 8/12 gav fittet 219 min ti minutter efter
            // krydsningen, midt i optændingen, hvor kurven stadig steg - og i
            // går gav samme fit 634 min for samme slags fyring. Kurven er målt,
            // når toppen er sat og temperaturen har været på vej ned i en halv
            // time, og fyringen har brændt i en time. Før det er svaret
            // vægtningen af de tidligere fyringer.
            boolean curveMeasured = burnStart > 0 && decline >= 30
                    && (now - burnStart) / 60.0 >= 60;
            // 5.70: det foerste bud er medianen af de sidste otte maalte
            // fyringer. Maalt i simulatoren: 9,3-10,4 % median fejl og -0,4 %
            // skaevhed mod vaegtningens 23,9-26,8 % og -15,5 %. Vaegtningen
            // laegger vaegt paa top, rejsning og start, og de traek kan ikke
            // skelne en fyring paa 315 fra en paa 1026 minutter: den naermeste
            // nabo rammer 22,6 % for lavt. Den linexaere model maa ikke saette
            // tallet - den gav 24,5 % i leave-one-out og 54 % ti minutter inde,
            // og 4 af 11 bud laa under den korteste fyring, der er maalt.
            double historyMinutes = WoodModel.recentMedian(burns);
            double burnMinutes = !Double.isNaN(historyMinutes)
                    ? historyMinutes
                    : WoodModel.predict(burns, peakNow, rise, startTemp,
                            outdoor, wind, driftNow, draws, false);
            // 5.70: baandet og fremskrivningens graenser kommer fra historikken,
            // ikke fra buddet selv.
            double[] histBand = WoodModel.historyBand(burns);
            // 5.70: laengden maa ikke vokse forbi den laengste fyring, der er
            // maalt. Braender fyret laengere end det, falder `byDuration` til
            // NaN, og fremskrivningen overtager - saa nedtaellingen kan stadig
            // naa nul. Loftet er det samme, som maalingen af forslaget brugte
            // (1,1 x den laengste maalte fyring).
            double totalLoft = histBand != null && histBand.length > 3
                    && !Double.isNaN(histBand[3]) ? histBand[3] * 1.1
                    : Double.NaN;
            // Den forventede længde af optændingen låses, når den er begyndt, og
            // låses kun op når der faktisk fyldes på. Før blev den regnet forfra
            // ved hvert tjek, så tiden voksede, hver gang toppen blev højere -
            // buddet gik fra 20 minutter til flere timer i samme fyring.
            boolean sameBurn = burnStart > 0
                    && previousEstimate.optLong("burn_start", -1L) == burnStart
                    && previousEstimate.optInt("threshold", -1)
                    == TimerStore.woodEmptyTemp(context);
            long fillSeen = sameBurn ? previousEstimate.optLong("fill_at", 0L) : 0L;
            long lastFillAt = Math.max(fillSeen, fillAt);
            double wasTotal = previousEstimate.optDouble("total", Double.NaN);
            double wasElapsed = previousEstimate.optDouble("burn", Double.NaN);
            double total = Double.NaN;
            boolean refilledNow = false;
            if (burnStart > 0 && !Double.isNaN(burnMinutes)) {
                boolean settled = sameBurn && !Double.isNaN(wasTotal)
                        && !Double.isNaN(wasElapsed) && wasElapsed >= 45;
                // Paafyldningen skal vaere set efter fyringen begyndte, og der
                // skal vaere gaaet lidt tid, foer den maa forlaenge laasen.
                // Et spring paa under 8 K er et sving omkring setpunktet, ikke braende: samme
                // regel som ved optaendingen. 2/12 blev et spring kl. 19.09
                // laest som paafyldning, selv om der ikke var fyldt paa siden
                // 17.09, og det forlaengede laasen med 121 min.
                // 4/12 blev optaendingen selv laest som paafyldning: et spring
                // paa 10,2 K kl. 14.12, tretten minutter inde. Det, der afgoer
                // sagen, er tiden - en paafyldning kommer paa et fyr, der har
                // braendt i halvanden time. Graensen paa 8 K roeres ikke: efter
                // én falsk maaling ved vi ikke, hvor lille et rigtigt spring kan
                // vaere paa et varmt fyr, og et for hoejt krav ville kaste
                // rigtige paafyldninger væk.
                boolean refilled = settled && fillAt > 0 && fillAt > fillSeen
                        && fillAt > burnStart + 90 * 60L
                        && now - fillAt >= 20 * 60L
                        && !Double.isNaN(fillRise) && fillRise >= 8;
                refilledNow = refilled;
                if (!settled) {
                    // Den foerste time efter optaendingen er toppen ikke sat
                    // endnu, saa laengden regnes ud fra de aeldre fyringer. Den
                    // maa ikke springe: 4/12 gik buddet fra 775 til 650 minutter
                    // paa en time, fordi laengden blev regnet forfra ved hvert
                    // tjek. Naar der er maalt i tyve minutter, laegges den fast.
                    // 5.70: maalet er den fulde laengde, ikke "forloeb +
                    // laengde". `burnMinutes` er en hel fyrings varighed, og
                    // `total` er ogsaa en hel laengde (`byDuration = total -
                    // elapsed`). Blev maalet skrevet som forloeb + laengde,
                    // voksede det med tiden, og nedtaellingen kunne aldrig naa
                    // nul: 8/12-fejlen i ny udgave.
                    double fresh = burnMinutes;
                    if (sameBurn && !Double.isNaN(wasTotal) && wasTotal > 0
                            && (now - burnStart) / 60.0 >= 10) {
                        // Det foerste bud, der bygger paa fyringen selv, bliver
                        // staaende som udgangspunkt - men det maa kunne rette
                        // sig. Foer blev laengden laast efter ti minutter og stod
                        // fast resten af fyringen (8/12: 284 min, mens baandet
                        // var 180-466). Nu flytter den sig en fjerdedel af vejen
                        // mod medianen ved hvert tjek, saa et skaevt foerste bud
                        // kan rettes i stedet for at staa fast. Hvor meget det
                        // vinder, er ikke maalt: simuleringens historik er
                        // stationaer, saa der er intet at flytte hen imod.
                        fresh = 0.75 * wasTotal + 0.25 * fresh;
                    }
                    total = fresh;
                    if (!Double.isNaN(totalLoft) && total > totalLoft) {
                        total = totalLoft;
                    }
                } else if (refilled) {
                    // Der er fyldt på: brændet brænder en optænding frem fra
                    // påfyldningen - ikke fra nu, hvis påfyldningen er sket,
                    // mens appen var lukket. Det gælder hver påfyldning, også
                    // når toppen ikke slår dagens højeste punkt.
                    total = (fillAt - burnStart) / 60.0 + burnMinutes;
                    // 5.33/5.38: vinduet regnes fra, naar paafyldningen opdages -
                    // ikke fra maerket, som kan vaere sat et halvt doeg foer. Kaldet
                    // maa kun ske her: stod det uden for grenen, var vinduet altid
                    // aabent, og saa kunne tallet stige ved hvert eneste tjek.
                    TimerStore.setWoodRefillAt(context, now);
                    TimerStore.setWoodRefillBurn(context, burnStart);
                    Diag.log(context, "braende;paafyldt;for="
                            + Math.round((now - fillAt) / 60.0) + "min;top="
                            + Math.round(peakNow) + ";i=" + Math.round(burnMinutes));
                    // 5.49: en paafyldning er ogsaa en fyldning.
                    countFillAuto(context, fillAt, "paafyldt");
                } else {
                    // 5.70: laengden maa ogsaa flytte sig efter de foerste 45
                    // minutter. Foer stod den stille her resten af fyringen
                    // (8/12: 284 min mod et baand paa 180-466), og
                    // nedtaellingen loeb ud 210 min for tidligt i 8 af 9 maalte
                    // forloeb. Blandingen er den samme som ovenfor, fordi den
                    // blev maalt over hele fyringen; en fjerdedel pr. tjek er
                    // valgt paa simulation, hvor helt fri laas gav 11,4 % mod
                    // 7,0 % median fejl.
                    // Maalet er den fulde laengde. Er der fyldt paa undervejs,
                    // regnes den fra paafyldningen - ellers ville blandingen
                    // traekke den fyring tilbage mod den gamle laengde. Aldrig
                    // som forloeb + laengde: det maal vokser med tiden, og saa
                    // naar nedtaellingen aldrig nul (fundet i gennemgangen af
                    // 5.70: vist rest 239 min, da fyret slukkede).
                    double target = lastFillAt > burnStart
                            ? (lastFillAt - burnStart) / 60.0 + burnMinutes
                            : burnMinutes;
                    total = 0.75 * wasTotal + 0.25 * target;
                    // Laengden maa kunne ses at flytte sig, men ikke fylde
                    // loggen: der skrives kun ved mindst 15 minutters aendring.
                    if (!Double.isNaN(wasTotal)
                            && Math.abs(total - wasTotal) >= 15) {
                        Diag.log(context, "braende;total;fra="
                                + Math.round(wasTotal) + ";til="
                                + Math.round(total) + ";grund=median;forloeb="
                                + Math.round((now - burnStart) / 60.0) + "min");
                    }
                    if (!Double.isNaN(totalLoft) && total > totalLoft) {
                        total = totalLoft;
                    }
                }
            }
            // Krydsningen må ikke smides væk, fordi den foreløbige længde er sat
            // for lavt — et brændefyr kan brænde mange timer længere end det tal.
            // Først når der er målte optændinger, kan en for gammel krydsning kendes.
            if (burnStart > 0 && learned && !Double.isNaN(total)
                    && (now - burnStart) / 60.0 > total * 1.5 + 60) {
                burnStart = 0L;
                TimerStore.setWoodAnchorBurn(context, 0L);
                TimerStore.setWoodPelletStart(context, 0L);
                total = Double.NaN;
            }
            // 5.74: energibudgettet er ogsaa et loft over, hvor lang fyringen kan
            // blive. Det er resten af tiden, der er loftet - ikke den samlede
            // fyring - saa en fyring, der har braendt laenge, ikke faar lov at
            // love timer igen. Loftet kapper kun: fyret maa braende videre, men
            // nedtaellingen lover ikke mere, end der er braende i kammeret til.
            double energirest = energiRest(context, burnStart, lastFillAt, now);
            if (!Double.isNaN(energirest) && !Double.isNaN(total)) {
                double brugt = (now - burnStart) / 60.0;
                double maal = brugt + Math.max(5, energirest);
                if (total > maal) {
                    total = maal;
                }
            }
            double elapsed = burnStart > 0 ? (now - burnStart) / 60.0 : Double.NaN;
            double byDuration = !Double.isNaN(total) && !Double.isNaN(elapsed)
                    ? Math.max(1, total - elapsed) : Double.NaN;
            // Er der fyldt på undervejs, brænder fyret længere end den låste
            // længde — så er den brugt op, og der kan ikke tælles ned fra den.
            // Så må fremskrivningen svare, og ellers står den sædvanlige længde
            // som foreløbigt bud i stedet for "1 min".
            if (!Double.isNaN(elapsed) && !Double.isNaN(total) && elapsed > total) {
                byDuration = Double.NaN;
            }
            if (!Double.isNaN(byDuration) && !learned) {
                // Indtil den lærte model selv tager faldet med som en egenskab,
                // rettes der efter det: hurtigere fald, hurtigere brugt brænde.
                byDuration *= WoodModel.driftFactor(burns, driftNow);
            }
            if (!Double.isNaN(byDuration)) {
                // Den løbende korrektion retter en skævhed, fx et nyt brændeparti.
                byDuration *= 1 + TimerStore.woodBias(context);
                // Forløbskurven: hvor langt er en optænding typisk nået, når
                // temperaturen står her? Den læres gennem hele optændingen.
                if (burnStart > 0 && peakNow > threshold + 3) {
                    // 5.70: niveauet læses som det højeste af den udjævnede kurve
                    // over den sidste time, ikke som den nyeste værdi. Det er
                    // toppene, der bliver mindre, der viser, hvor meget brænde der
                    // er tilbage, og et enkelt dyk gjorde foer niveauet for lavt,
                    // saa forloebet blev laest for langt fremme (rigtig fyring:
                    // -44 % i stedet for -20 %, 61 min inde).
                    double levelTop = smooth[smooth.length - 1];
                    for (int i = smooth.length - 1; i >= 0
                            && now - times.get(i) <= 60 * 60L; i--) {
                        levelTop = Math.max(levelTop, smooth[i]);
                    }
                    double level = (levelTop - threshold)
                            / (peakNow - threshold);
                    double progress = WoodModel.progressAt(burns, level);
                    // 5.69: blandingens andet led bruger den laaste laengde,
                    // ikke et frisk fit. Ellers kunne et lavt fit halvere
                    // nedtaellingen midt i fyringen, naar kurven blev maalt.
                    double length = !Double.isNaN(total) ? total : burnMinutes;
                    if (!Double.isNaN(progress) && progress > 0.35 && progress < 0.95) {
                        byDuration = (byDuration
                                + Math.max(1, length * (1 - progress))) / 2;
                    }
                }
            }
            if (burnStart > 0) {
                out.put("burn", Math.round(elapsed));
                if (!Double.isNaN(burnMinutes)) {
                    out.put("burn_avg", Math.round(burnMinutes));
                }
            }

            // Lige efter påfyldning stiger temperaturen igen, og sa halter det
            // glidende gennemsnit bagefter. Derfor bruges den nyeste måling, sa
            // estimatet tæller fra den temperatur, fyret faktisk står på.
            boolean rising = recentRise > 0;
            // Små udsving er ikke et tegn på, at brændet er brugt: et fyr, der
            // lige er fyldt op, brænder også jævnt. Derfor sættes der intet loft
            // ud fra udsvingene — tiden kommer fra fremskrivningen og fra
            // forløbskurven, som er lært af målte optændinger.
            // Et fyr, der stadig brænder, holder temperaturen oppe og svinger
            // omkring et jævnt niveau. Fremskrivningen må derfor først bruges,
            // når den udjævnede kurve faktisk falder: ellers bliver et almindeligt
            // sving omkring setpunktet læst som et fald, og både buddet og den lærte
            // varmetabskoefficient bliver alt for store.
            // Et svagt fald er ogsaa et fald: holder fyret temperaturen og kun
            // synker en halv grad i timen, kan fremskrivningen stadig sige noget.
            boolean falling = trend * 60.0 <= -0.3;
            double measured = Double.NaN;
            if (raw != null && falling) {
                double coefficient = hasWeather
                        ? -raw[0] / ((raw[1] - outdoor) * factor) : Double.NaN;
                if (!Double.isNaN(coefficient) && coefficient > 0.0002 && coefficient < 0.05) {
                    double stored = TimerStore.woodCooling(context);
                    TimerStore.learnWoodCooling(context, coefficient);
                    if (!Double.isNaN(stored)) {
                        // Den løbende koefficient tager toppen af støjen.
                        coefficient = 0.7 * coefficient + 0.3 * stored;
                    }
                    double start = rising
                            ? Math.max(current, values.get(values.size() - 1)) : current;
                    if (!rising && trend < -0.02) {
                        // Det glidende gennemsnit halter et kvarters tid; det
                        // indhentes, saa fremskrivningen starter rigtigt.
                        start = outdoor + (current - outdoor)
                                * Math.exp(-coefficient * factor * (SMOOTH_MINUTES / 2.0));
                    }
                    measured = project(now, start, threshold, coefficient, outdoor, wind, forecast);
                } else if (-raw[0] > 0.02) {
                    // Uden vejr bruges den målte hældning.
                    double start = rising
                            ? Math.max(current, values.get(values.size() - 1)) : current;
                    measured = (start - threshold) / (-raw[0]);
                }
            }
            // "measured" betyder nu, at fremskrivningen gav et tal — ikke bare at
            // der var en hældning at regne på.
            // 5.70: feltet maa ikke slaas til og fra ved hvert tjek. Foer
            // skiftede hovedlinjen mellem interval og et enkelt tal, hver gang
            // fremskrivningen et oejeblik gav NaN. Nu taelles der fra den foerste
            // maalte kurve i denne fyring, og skiftet sker foerst efter ti minutter -
            // derefter bliver det staaende fyringen ud.
            long measuredSince = previousEstimate.optLong("measured_since", 0L);
            if (previousEstimate.optLong("burn_start", -1L) != burnStart
                    // 5.70: `woodAnchorBurn` bevares efter en afsluttet fyring,
                    // saa et gammelt maerke kunne overleve ind i den naeste og
                    // vise et enkelt tal fra starten i stedet for et baand.
                    || "below".equals(previousEstimate.optString("reason", ""))) {
                measuredSince = 0L;
            }
            if (measuredSince <= 0 && !Double.isNaN(measured)) {
                measuredSince = now;
            }
            if (measuredSince > 0) {
                out.put("measured_since", measuredSince);
            }
            boolean curveSettled = measuredSince > 0
                    && now - measuredSince >= 10 * 60L;
            out.put("measured", curveSettled);
            // 5.41: laasen maa ikke vokse paa en fremskrivning af en naesten vandret
            // kurve. Ved 71 grader og halvanden grad i timen siger
            // (temperatur - 60) / fald omkring syv timer, og ved en fladere kurve
            // sytten. Laasen voksede derfor 60 minutter ved hvert tjek, og tallet stod
            // stille i timer, fordi klampen skulle holde igen hver gang (6/12: tallet
            // stod stille paa 310 fra 09.16, mens fremskrivningen vilde 430).
            // Nu kraeves et rigtigt fald, og fremskrivningen kappes ved det laengste,
            // appen har maalt - den maa ikke straekke fyringen ud over alt maalt.
            double longest = WoodModel.longest(burns);
            boolean dropping = trend * 60.0 <= -1.0;
            if (dropping && !Double.isNaN(measured) && !Double.isNaN(elapsed)
                    && !Double.isNaN(total) && total > 0) {
                double projected = elapsed + measured;
                // 5.70: en fremskrivning maa ikke lande uden for det, appen
                // faktisk har maalt: fra det halve af den korteste til det
                // dobbelte af den laengste fyring.
                if (histBand != null && !Double.isNaN(histBand[3]) && histBand[3] > 0) {
                    double lowEdge = 0.5 * (Double.isNaN(histBand[2])
                            ? histBand[3] : histBand[2]);
                    double highEdge = 2.0 * histBand[3];
                    if (projected < lowEdge) {
                        Diag.log(context, "braende;gulv;fra=" + Math.round(projected)
                                + ";til=" + Math.round(lowEdge));
                        projected = lowEdge;
                    } else if (projected > highEdge) {
                        Diag.log(context, "braende;loft;fra=" + Math.round(projected)
                                + ";til=" + Math.round(highEdge));
                        projected = highEdge;
                    }
                }
                if (!Double.isNaN(longest) && projected > longest * 1.1) {
                    Diag.log(context, "braende;loft;fra=" + Math.round(projected)
                            + ";til=" + Math.round(longest * 1.1));
                    projected = longest * 1.1;
                }
                if (projected > total + 5) {
                    double before = total;
                    total = Math.min(projected, total + 60);
                    byDuration = Math.max(1, total - elapsed);
                    // 5.32: vaeksten var den ene aendring af tallet, der ikke
                    // stod i loggen. Nu goer den.
                    Diag.log(context, "braende;total;fra=" + Math.round(before)
                            + ";til=" + Math.round(total) + ";maal=" + Math.round(projected));
                }
            }
            // Er temperaturen allerede pa vej ned, er fremskrivningen sikrest.
            // Ellers tælles der ned fra, hvor længe de seneste optændinger
            // varede - det er den tid, der faktisk er brænde til.
            double minutes;
            boolean provisional = false;
            if (!Double.isNaN(measured) && !Double.isNaN(byDuration)) {
                // Lige efter toppen tælles der ned fra varigheden; jo længere
                // faldet har varet, jo mere vægter fremskrivningen. Vægten må
                // kun flytte sig lidt ad gangen: skiftede den fra tjek til tjek,
                // sprang buddet ca. 70 minutter, hver gang blæseren startede igen
                // lille top.
                // 5.70: fremskrivningen maa foerst faa vaegt, naar faldet er
                // aegte: mindst 90 min under toppen OG mindst 5 K under den.
                // Maalt kan et fald-fit ti minutter inde give 28 minutter paa en
                // fyring paa 830, og paa et plateau give 16.000 minutter. Derfor
                // trappen foerst fra 90 min, og vaegten naar 1,0 efter 150 min.
                double belowTop = peakNow - current;
                double target = decline >= 90 && belowTop >= 5
                        ? Math.max(0, Math.min(1, (decline - 90) / 60.0)) : 0;
                double share = target;
                if (refilledNow) {
                    // 5.51: en paafyldning starter en ny ladning. Den laerte
                    // forloebskurve beskriver den gamle ladning, saa den maa
                    // ikke eje tallet bagefter. 6/12 19.45 blev loftet laast
                    // til 210 minutter, fordi share stod paa 1,0 og kurven
                    // svingede 305 -> 105 minutter paa under en time.
                    share = 0;
                    Diag.log(context, "braende;vaegt;share=0;grund=paafyldt");
                } else {
                    double before = previousEstimate.optDouble("share", Double.NaN);
                    if (!Double.isNaN(before)
                            && previousEstimate.optLong("burn_start", -1L) == burnStart) {
                        share = before + Math.max(-0.2, Math.min(0.2, target - before));
                    }
                }
                // Gemmes med, saa vægten kan fortsætte fra den ved næste tjek.
                out.put("share", round(share, 2));
                out.put("burn_start", burnStart);
                minutes = byDuration * (1 - share) + measured * share;
            } else if (!Double.isNaN(measured)) {
                minutes = measured;
            } else if (!Double.isNaN(byDuration)) {
                minutes = byDuration;
                // 5.51: lige efter en fyldning stiger temperaturen, saa er
                // maalt NaN og denne gren bruges. Uden de to linjer arvede
                // naeste tjek share=1,0, og kurven tog tallet tilbage.
                if (refilledNow) {
                    out.put("share", 0);
                    out.put("burn_start", burnStart);
                }
            } else {
                // Der tælles ned fra, hvor længe en optænding plejer at vare.
                // Indtil den første er målt, bruges det foreløbige tal.
                double typical = WoodModel.median(burns);
                if (Double.isNaN(typical) || typical < 30) {
                    typical = FIRST_BURN_MINUTES;
                }
                if (!Double.isNaN(elapsed) && elapsed < typical) {
                    minutes = typical - elapsed;
                } else if (trend * 60.0 < -0.6 && current - threshold <= 12) {
                    // Fyret har brændt længere end nogen målt optænding, men
                    // temperaturen er begyndt at falde, så faldet må svare. Et
                    // svagt fald over en stor afstand gav alt for lange tal (op
                    // til 15 timer), så det bruges kun tæt på grænsen og højst
                    // det dobbelte af en sædvanlig optænding.
                    minutes = Math.min(2.0 * typical, (current - threshold) / -trend);
                } else if (!Double.isNaN(elapsed)) {
                    // Fyret har brændt længere, end nogen målt optænding varede,
                    // og temperaturen holder sig oppe. Der er ingen målt varighed
                    // at tælle fra, så der gives et foreløbigt bud i stedet for
                    // at lade svaret stå tomt: faldet må svare, og ellers et
                    // forsigtigt halvt optænding mere, tydeligt markeret.
                    minutes = coolingProjection(TimerStore.woodCooling(context),
                            current, threshold, outdoor);
                    if (Double.isNaN(minutes)) {
                        minutes = Math.max(10, 1.5 * typical - elapsed);
                    }
                } else {
                    minutes = typical;
                }
                minutes = Math.max(5, Math.min(MAX_MINUTES, minutes));
                provisional = true;
            }
            // 5.72: tæt på tom-grænsen må fremskrivningen ikke love timer.
            // 9/12 kl. 03.58 stod temperaturen 0,8 K over grænsen, faldet havde
            // varet 176 min, og nedtællingen viste 179 min. Ilden slukkede
            // 6 min senere. Er der under 5 K til grænsen og et målt fald, svarer
            // faldet - og tallet må i det tilfælde falde i et spring, for
            // springet er netop den besked, brugeren skal have.
            boolean byFall = false;
            if (!Double.isNaN(minutes) && burnStart > 0 && decline >= 90
                    && peakNow - current >= 8 && current - threshold <= 5
                    && trend * 60.0 <= -0.3) {
                double fall = (current - threshold) / (-trend);
                if (fall > 0 && fall < minutes) {
                    // Mindst 5 min: et sving paa 0,1 K maa ikke blive til
                    // "2 min tilbage" midt i en fyring.
                    minutes = Math.max(5, Math.min(BY_FALL_MINUTES, fall));
                    byFall = true;
                    if (previousEstimate.optInt("taet", 0) == 0) {
                        // 5.75: «foer» er det viste tal. Foer stod der 0, naar
                        // estimatet ikke havde feltet `min` (9/12 kl. 20.20:
                        // foer=0, mens det viste tal var 57).
                        int foerVist = TimerStore.woodMinBurn(context) == burnStart
                                ? TimerStore.woodMinValue(context)
                                : (int) Math.round(previousEstimate.optDouble("min", 0));
                        Diag.log(context, "braende;taet;til=" + Math.round(minutes)
                                + ";foer=" + foerVist
                                + ";afstand=" + round(current - threshold, 1)
                                + ";fald=" + round(trend * 60.0, 1));
                    }
                }
            }
            out.put("taet", byFall ? 1 : 0);
            // Låsen fra reglen må ikke stå i timer, når faldet er vendt: er
            // temperaturen 8 K over grænsen igen, skal det ærlige tal vises -
            // også selv om det er større end det, der stod.
            if (burnStart > 0 && !byFall && previousEstimate.optInt("taet", 0) == 1
                    && current - threshold > 8) {
                // 5.73: laasen slippes, men tallet maa ikke springe. Det
                // ene tjek efter slippet maa stige frit, og springet
                // skrives som `braende;tal_op;...;grund=slip`.
                out.put("slip", 1);
                Diag.log(context, "braende;taet;slip;min=" + Math.round(minutes));
            }
            // 5.73: det raa tal kan skifte flere hundrede minutter fra tjek til
            // tjek. 9/12 sprang nedtaellingen mellem 822 og 1054 min seks gange i
            // fyringens foerste kvarter, fordi daempningen trak ned og klampen
            // trak op. Nu er der én regel: det raa tal glaettes, og det viste tal
            // maa derefter kun flytte sig et lille trin ad gangen (klampen).
            // Et spring (taet) og en paafyldning skal ikke glaettes.
            if (burnStart > 0 && !Double.isNaN(minutes)) {
                double glat = previousStart == burnStart
                        ? previousEstimate.optDouble("jaevn", Double.NaN) : Double.NaN;
                if (byFall || refilledNow || Double.isNaN(glat) || glat <= 0) {
                    out.put("jaevn", round(minutes, 1));
                } else {
                    minutes = (1 - TAL_GLAT) * glat + TAL_GLAT * minutes;
                    out.put("jaevn", round(minutes, 1));
                }
            }
            if (Double.isNaN(minutes) || minutes <= 0) {
                return reason(out, "learning");
            }
            // Uden en maalt optaending at taelle ned fra, er et kort bud let et
            // sving omkring setpunktet, der allerede er ved at rejse sig igen - og saa holder
            // braendet i timer endnu. Et kort bud skal derfor foerst staa, naar
            // faldet har holdt ved i en halv time.
            if (!learned && minutes < 45 && decline < 30) {
                return reason(out, "unstable");
            }
            // Flere varmtvandsaftapninger end sædvanligt forkorter optændingen,
            // så længe den lærte model ikke selv tager dem med.
            if (!learned && burnStart > 0) {
                double averageDraws = WoodModel.averageDraws(burns);
                if (!Double.isNaN(averageDraws) && draws > averageDraws) {
                    minutes = Math.max(5, minutes - 4 * (draws - averageDraws));
                }
            }
            if (provisional) {
                out.put("prov", true);
            }
            if (minutes > MAX_MINUTES) {
                return reason(out, "far");
            }

            int[] hits = WoodModel.hits(burns);
            if (hits[1] > 0) {
                out.put("hits", hits[0]);
                out.put("tries", hits[1]);
            }

            long span = times.get(times.size() - 1) - times.get(0);
            out.put("ok", true);
            // Et lige så vigtigt tal som buddet: hvor længe faldet har varet.
            // Et langt, ens fald er det bedste bevis for, at brændet slipper op.
            out.put("decline", Math.round(decline));
            // "Tomt" betyder, at appen selv forventer, at brændet er brugt:
            // både at faldet har varet ved, at fyret er tæt på grænsen, og at
            // nedtællingen faktisk er løbet ud. Før blev et hvil som helst tæt
            // på grænsen kaldt tomt, også midt i en fyring.
            // "Tomt" skal foelge det ur, der vises. Foer blev det afgjort ud fra
            // total, mens nedtaellingen var rettet af skaevhed og fald - to ure,
            // der 4/12 var 45 minutter fra hinanden.
            // 5.31: kun det ur, der vises. Klampen kan holde tallet hoejt, mens
            // laasen loeber ud - og saa ville «braendet er brugt» staa ved siden af
            // «brugt om 400 min».
            boolean usedUp = !Double.isNaN(minutes) && minutes <= 15;
            if (burningOut && decline >= 45 && current - threshold <= 12 && usedUp) {
                out.put("empty", 1);
            }
            // Et tal under et minut blev rundet til 0, og saa var der ingen
            // bund at holde igen med.
            if (minutes < 1) {
                minutes = 1;
            }
            // 5.29: bliver tallet holdt nede, er det ikke et roligt bud - den
            // underliggende kurve vil op. Det maa ikke goere konfidensen falsk.
            boolean held = false;
            // 5.60: kurvens eget tal, foer klampen nedenfor. Klampen skriver
            // minutes tilbage til det viste tal, saa bagefter er "kurvens tal"
            // og "det viste tal" det samme - og et roligt bud kunne ikke maales
            // paa noget selvstaendigt. 7/12 stod kurven paa 644-653 minutter,
            // mens displayet blev holdt paa 634.
            double rawMin = minutes;
            // 5.27/5.28: tallet maa ikke stige. Braendet maa gerne braende laengere
            // end buddet, men nedtaellingen skal kun gaa ned, saa den kan bruges som et
            // live svar paa, hvor taet det er paa at slippe op. Klampen ligger her, hvor
            // tallet skrives, saa hverken laasens vaekst, share-blandingen eller et
            // foreloebigt bud kan haeve det. Loftet og op-daempningen er slettet i 5.30;
            // tilbage er paafyldningen, den ene stigning der maa ske.
            // 5.74: energibudgettet kapper det viste tal mod resten af tiden.
            // Klampen nedenfor sørger derefter for, at tallet kun flytter sig
            // et lille trin, saa loftet ikke kan faa nedtaellingen til at
            // springe. Et loft er ikke en haard graense: fyret maa braende
            // videre, men nedtaellingen lover ikke mere, end der er braende til.
            if (!Double.isNaN(energirest) && !Double.isNaN(minutes)) {
                boolean foer = TimerStore.woodEnergiBurn(context) == burnStart;
                if (minutes > energirest) {
                    if (!foer) {
                        long from = Math.max(burnStart, lastFillAt);
                        Diag.log(context, "braende;energi;kg="
                                + round(energiKg(context), 1)
                                + ";kwh=" + round(energiKwh(context), 1)
                                + ";brugt=" + Math.round((now - from) / 60.0)
                                + ";rest=" + Math.max(0, Math.round(energirest))
                                + ";loft=" + energiMinutter(context));
                    }
                    minutes = Math.max(5, energirest);
                    TimerStore.setWoodEnergiBurn(context, burnStart);
                }
            }
            if (burnStart > 0) {
                long shownFor = TimerStore.woodMinBurn(context);
                int wasShown = TimerStore.woodMinValue(context);
                int shown = (int) Math.round(minutes);
                // Ogsaa 1-4 min skal holdes: ellers kunne fyret vende lige ved nul og
                // naeste tjek vise 300 igen.
                boolean same = shownFor == burnStart && wasShown > 0;
                // 5.33: lige efter en paafyldning maa tallet stige - der ER
                // kommet mere braende i. Vinduet er tyve minutter, saa det ogsaa
                // gaelder, hvis det nye tal foerst falder et tjek senere; derefter
                // er der lukket igen, indtil den naeste paafyldning.
                // 5.40: vinduet hoerer til EN fyring. Et tidsstempel alene kan vaere
                // arvet - fra en tidligere fyring eller fra en aeldre version, der satte
                // det ved hvert tjek - og saa maa det ikke give en stigning. Baade
                // klokkeslaettet (tyve minutter) og fyringen skal passe.
                long refillAt = TimerStore.woodRefillAt(context);
                // 5.51: den koersel, hvor paafyldningen opdages, er undtaget
                // uanset vinduet. 6/12 19.45 faldt opdagelsen sammen med den
                // koersel, hvor loftet skulle ske, og tallet blev derfor holdt
                // nede (205 -> 210 i stedet for 205 -> 424).
                boolean justFilled = refilledNow || (now - refillAt < 20 * 60L
                        && TimerStore.woodRefillBurn(context) == burnStart);
                if (same && shown != wasShown) {
                    int wanted = shown;
                    // 5.73: samme trin op og ned, saa tallet ikke kan hoppe.
                    int trin = Math.max(TAL_TRIN,
                            (int) Math.round(TAL_SHARE * wasShown));
                    boolean slipped = !justFilled
                            && previousEstimate.optInt("slip", 0) == 1;
                    if ((justFilled || slipped) && shown > wasShown) {
                        // Den ene stigning, der er tilbage: der ER kommet mere braende
                        // i. Den skrives med baade foer og efter, saa den kan ses.
                        Diag.log(context, "braende;tal_op;fra=" + wasShown
                                + ";til=" + shown + ";grund="
                                + (justFilled ? "paafyldt" : "slip")
                                + ";alder=" + Math.round(justFilled
                                        ? (now - refillAt) / 60.0 : 0) + "min");
                        // 5.54: paafyldningen er den hurtige vej op, saa
                        // slip-tiden skal ikke laegge oveni.
                        TimerStore.setWoodSlip(context, burnStart, 0L);
                        held = true;
                    } else {
                        // 5.73: samme trin op og ned. Foer trak daempningen
                        // 12 % ned og klampen 25 % op, og de to regler gav
                        // hinanden modspil hvert minut.
                        if (shown > wasShown + trin) {
                            shown = wasShown + trin;
                        }
                        boolean talSkrevet = false;
                        if (shown < wasShown - trin) {
                            if (byFall) {
                                // Et spring mod graensen maa falde frit,
                                // men det skal kunne ses i loggen.
                                Diag.log(context, "braende;tal;fra=" + wasShown
                                        + ";onsket=" + wanted + ";til=" + shown
                                        + ";vej=ned;trin=" + trin + ";grund=taet");
                                talSkrevet = true;
                            } else {
                                shown = wasShown - trin;
                            }
                        }
                        held = shown < wanted;
                        minutes = shown;
                        // 5.75: ogsaa et skridt, der ligger inden for trinnet,
                        // skal kunne ses. Foer manglede der linjer for dem, og
                        // saa kunne loggen ikke bevise hvert trin i tallet.
                        if (!talSkrevet && (shown != wanted || shown != wasShown)) {
                            Diag.log(context, "braende;tal;fra=" + wasShown
                                    + ";onsket=" + wanted + ";til=" + shown
                                    + ";vej=" + (shown > wasShown ? "op" : "ned")
                                    + ";trin=" + trin);
                        }
                    }
                }
                // Der skrives kun, naar tallet aendrer sig.
                if (shownFor != burnStart || shown != wasShown) {
                    TimerStore.setWoodMin(context, burnStart, shown);
                }
            }
            // 5.71: baandet regnes her, efter klampen, saa det ligger om det
            // tal, brugeren ser. Foer blev det regnet paa tallet foer klampen,
            // og saa kunne baandet og nedtaellingen pege paa hver sin fyr
            // (8/12: nedtaelling 315, baand 448-722).
            // Spændet mellem de tidligere optændinger vises som et interval,
            // så usikkerheden kan ses.
            double low = Double.NaN;
            double high = Double.NaN;
            double wideLow = Double.NaN;
            double wideHigh = Double.NaN;
            // 5.70: baandet regnes fra historikken - p25 og p75 af de maalte
            // fyringer minus det, der er gaaet - i stedet for som en procent om
            // buddet. Det gamle baand havde sin nedre kant klemt til at ligge
            // under buddet og kunne derfor ikke sige "senere", netop naar buddet
            // var for lavt (8/12: 186 vist, baand 180-466).
            // 5.71: baandet regnes af appens egne fejl i stedet for af
            // laengdernes percentiler. 8/12 faldt baandets oeverste kant sammen
            // med medianen (p75 = 903, median = 902,5), saa det kunne ikke
            // sige "senere", netop naar buddet var for lavt, og det viste tal
            // stod uden for baandet: 315 mod 448-722. Nu ligger baandet om det
            // viste tal, og det bliver smalt af sig selv, naar buddene bliver
            // gode. Er der under seks fyringer med gemt bud, bruges
            // historikken som foer.
            double[] errBand = WoodModel.errorQuantiles(burns, 0.20, 0.80);
            boolean bandFromError = errBand != null && errBand[2] >= 6
                    && !Double.isNaN(errBand[0]) && !Double.isNaN(errBand[1])
                    && !Double.isNaN(minutes);
            boolean bandFromHistory = !bandFromError && histBand != null
                    && !Double.isNaN(histBand[0]) && !Double.isNaN(histBand[1])
                    && !Double.isNaN(elapsed);
            // 5.70: et baand, der er loebet toer for tid, er vaerre end intet
            // baand. Er fyringen allerede laengere end p75 (eller end den
            // laengste maalte fyring), kollapsede baandet til 5-9 minutter, og
            // hovedlinjen ville sige "brugt mellem 21.05 og 21.14", mens fyret
            // brandte videre. Baandet sendes derfor kun, naar der er mindst 45
            // minutter tilbage af det.
            boolean narrowRoom = bandFromHistory && histBand[1] - elapsed >= 45;
            boolean wideRoom = bandFromHistory && !Double.isNaN(histBand[3])
                    && histBand[3] - elapsed >= 45;
            if (narrowRoom) {
                low = Math.max(5, histBand[0] - elapsed);
                high = Math.max(low + 4, histBand[1] - elapsed);
            }
            if (wideRoom) {
                wideLow = Math.max(1, histBand[2] - elapsed);
                wideHigh = Math.max(wideLow + 4, histBand[3] - elapsed);
            }
            if (bandFromError) {
                double mid = minutes;
                double loEdge = mid * (1 + errBand[0]);
                double hiEdge = mid * (1 + errBand[1]);
                // Mindst 10 % og hoejst 50 % bredde: et baand paa under ti
                // minutter siger intet, og et paa over det dobbelte er et
                // loefte, appen ikke kan holde.
                if (loEdge > mid * 0.90) {
                    loEdge = mid * 0.90;
                }
                if (hiEdge < mid * 1.10) {
                    hiEdge = mid * 1.10;
                }
                if (loEdge < mid * 0.50) {
                    loEdge = mid * 0.50;
                }
                if (hiEdge > mid * 1.50) {
                    hiEdge = mid * 1.50;
                }
                // Aldrig ud over det maalte omraade minus det, der er gaaet.
                if (histBand != null && !Double.isNaN(elapsed)) {
                    loEdge = Math.max(loEdge, histBand[2] - elapsed);
                    hiEdge = Math.min(hiEdge, histBand[3] - elapsed);
                }
                // Det viste tal skal ligge inde i baandet.
                loEdge = Math.min(loEdge, mid);
                hiEdge = Math.max(hiEdge, mid);
                low = Math.max(1, loEdge);
                high = Math.max(low + 4, hiEdge);
                // 5.75: maerket ligger nu i indstillingerne, ikke i estimatet.
                // Estimatet bliver skrevet igen ved hvert tjek, ogsaa naar et
                // tjek slutter tidligt, og saa forsvandt maerket: 9/12 blev
                // linjen skrevet 39 gange i samme fyring.
                if (burnStart > 0
                        && TimerStore.woodBandBurn(context) != burnStart) {
                    TimerStore.setWoodBandBurn(context, burnStart);
                    Diag.log(context, "braende;baand;grund=fejl;n=" + (int) errBand[2]
                            + ";p20=" + round(errBand[0], 2)
                            + ";p80=" + round(errBand[1], 2)
                            + ";mid=" + Math.round(minutes)
                            + ";lav=" + Math.round(low)
                            + ";hoej=" + Math.round(high));
                    out.put("band_err", burnStart);
                }
            }
            // Naar kurven har vaeret maalt i ti minutter, skal baandet ikke
            // sendes mere: saa viser hovedlinjen det ene tal og bliver der.
            if (curveSettled) {
                low = Double.NaN;
                high = Double.NaN;
                wideLow = Double.NaN;
                wideHigh = Double.NaN;
            }
            // Skrives én gang pr. fyring, saa et manglende baand kan forklares
            // ud fra loggen i stedet for at blive gaettet.
            if (bandFromHistory && !narrowRoom) {
                long gone = previousEstimate.optLong("band_gone", 0L);
                if (gone != burnStart) {
                    Diag.log(context, "braende;baand;vaek=1;grund=forloeb;forloeb="
                            + Math.round(elapsed) + ";p75="
                            + Math.round(histBand[1]));
                    out.put("band_gone", burnStart);
                }
            }
            double[] band = (bandFromError || bandFromHistory)
                    ? null : WoodModel.errorBand(burns);
            if (band != null) {
                // Spændet følger, hvor meget de tidligere bud ramte ved siden af.
                // Jo længere tid der er tilbage, jo bredere er spændet.
                double widen = Math.max(1.0,
                        Math.min(2.0, Math.sqrt(Math.max(0.5, minutes / 120.0))));
                low = minutes * (1 + band[0] * widen);
                high = minutes * (1 + band[1] * widen);
            } else if (!bandFromError && !bandFromHistory) {
                double[] spread = WoodModel.spread(burns);
                double median = WoodModel.median(burns);
                if (spread != null && median > 0) {
                    low = minutes * spread[0] / median;
                    high = minutes * spread[1] / median;
                }
            }
            // Baandet maa ikke blive bredere, end historikken kan baere. 4/12
            // fik et bud paa 650 minutter en oevre graense paa 1622 minutter (27
            // timer), og det siger ingenting om, hvornaar braendet slipper op.
            // Den oevre kant bindes derfor til den laengste fyring, der faktisk
            // er maalt, og den nedre maa ikke ligge over buddet selv.
            if (!bandFromError && !bandFromHistory
                    && !Double.isNaN(low) && !Double.isNaN(high)) {
                double[] seen = WoodModel.spread(burns);
                if (seen != null && seen[1] > 0) {
                    high = Math.min(high, Math.max(minutes * 1.05, 1.3 * seen[1]));
                }
                low = Math.max(5, Math.min(low, minutes));
                high = Math.max(high, minutes);
            }
            if (!Double.isNaN(low) && !Double.isNaN(high)) {
                long lowMinutes = Math.max(1, Math.round(low));
                long highMinutes = Math.round(high);
                if (highMinutes > lowMinutes + 4) {
                    out.put("low", lowMinutes);
                    out.put("high", highMinutes);
                }
            }
            // 5.70: hele det maalte omraade, til hjaelpeteksten. Det smalle
            // baand daekker omkring halvdelen af fyringerne, det brede naesten
            // alle, og forskellen kan ses i stedet for at blive gaettet.
            if (!Double.isNaN(wideLow) && !Double.isNaN(wideHigh)) {
                long wideLowMinutes = Math.max(1, Math.round(wideLow));
                long wideHighMinutes = Math.round(wideHigh);
                if (wideHighMinutes > wideLowMinutes + 4) {
                    out.put("wide_low", wideLowMinutes);
                    out.put("wide_high", wideHighMinutes);
                }
            }
            out.put("min", Math.round(minutes));
            out.put("clock", now + Math.round(minutes) * 60L);
            // Det første bud på fyringen gemmes, så det kan holdes op mod
            // udfaldet bagefter. Et foreløbigt bud er et gæt, der skifter, og
            // gemmes ikke.
            // 5.55: buddet skrives i loggen, når det gemmes, med både den
            // samlede længde og hvor langt inde i fyringen det blev sat. Uden de
            // to tal kan et skævt bud ikke forklares: 6/12 blev 632 min gemt,
            // mens fyringen varede 1005 min, fordi ankeret blev flyttet ind i
            // fyringen. Nu kan det ses på linjen i stedet for at gættes.
            if (burnStart > 0 && !provisional) {
                int bud = (int) Math.round(minutes);
                if (TimerStore.setWoodBud(context, burnStart, bud)) {
                    Diag.log(context, "braende;bud;start=" + burnStart
                            + ";min=" + bud
                            + ";total=" + (Double.isNaN(total)
                                    ? "?" : String.valueOf(Math.round(total)))
                            + ";maalt=" + (curveMeasured ? 1 : 0)
                            + ";lav=" + (Double.isNaN(low) ? "?"
                                    : String.valueOf(Math.round(low)))
                            + ";hoej=" + (Double.isNaN(high) ? "?"
                                    : String.valueOf(Math.round(high)))
                            + ";inde=" + Math.round(elapsed) + "min");
                }
            }
            // 5.59: det rolige bud. Det foerste bud gemmes stadig som det
            // foerste gæt, men det er strukturelt et gennemsnit og kan ikke
            // ramme baade en fyring paa 350 og en paa 1010 minutter. Naar
            // fyringen har en form, skrives et nyt bud ved siden af, saa det
            // kan maales for sig. Er tallet holdt af klampen, skrives der
            // ikke - saa er det ikke kurvens eget tal.
            // 5.60: klampen er ikke undtagelsen, den er normalen i en fyrings
            // anden halvdel. 5.59 sprang derfor buddet over i praksis: 7/12 holdt
            // klampen hvert minut fra 17:41, saa der blev aldrig skrevet et
            // roligt bud. Nu bruges kurvens eget tal foer klampen, og det skrives
            // med, om klampen holdt i det sekund buddet blev sat.
            if (burnStart > 0 && !provisional && rawMin > 0
                    && elapsed >= BUD_RO_MINUTES) {
                int ro = (int) Math.round(rawMin);
                // Gemmes som den samlede laengde fra ankeret, ikke som tid
                // tilbage: ellers kan det ikke holdes op mod fyringens
                // varighed (simulering 7/12: 127 % fejl i stedet for 30 %).
                int roTotal = ro + (int) Math.round(elapsed);
                if (TimerStore.setWoodBudRo(context, burnStart, roTotal)) {
                    Diag.log(context, "braende;bud;igen;start=" + burnStart
                            + ";min=" + ro
                            + ";total=" + (Double.isNaN(total)
                                    ? "?" : String.valueOf(Math.round(total)))
                            + ";inde=" + Math.round(elapsed) + "min"
                            + ";holdt=" + (held ? "ja" : "nej")
                            + ";forventet=" + roTotal);
                }
            }
            // Tallene bag buddet skrives med, så et skævt estimat kan forklares
            // bagefter i stedet for at gætte.
            out.put("burns", burns.size());
            out.put("complete", WoodModel.completeCount(burns));
            out.put("learned", learned ? 1 : 0);
            out.put("peak", round(peakNow, 1));
            out.put("draws", draws);
            out.put("burn_start", burnStart);
            out.put("fill_at", lastFillAt);
            // De to tal, der ellers kun kan gaettes: hvor meget skaevheden
            // flytter buddet, og hvor hurtigt fyret koles. Uden dem kan et
            // skaevt bud ikke forklares ud fra loggen alene.
            out.put("bias", round(TimerStore.woodBias(context), 2));
            double cooling = TimerStore.woodCooling(context);
            if (!Double.isNaN(cooling)) {
                out.put("cooling", cooling);
            }
            // Hvad fremskrivningen regner med af vejr hen over natten. Et bud,
            // der flytter sig uden at fyret gor det, skyldes ofte prognosen.
            if (forecast != null) {
                double fcLow = Double.NaN;
                double fcHigh = Double.NaN;
                for (int i = 0; i < forecast.length(); i++) {
                    JSONArray point = forecast.optJSONArray(i);
                    if (point == null || point.length() < 3) {
                        continue;
                    }
                    double temp = point.optDouble(1, Double.NaN);
                    if (Double.isNaN(temp)) {
                        continue;
                    }
                    fcLow = Double.isNaN(fcLow) ? temp : Math.min(fcLow, temp);
                    fcHigh = Double.isNaN(fcHigh) ? temp : Math.max(fcHigh, temp);
                }
                if (!Double.isNaN(fcLow)) {
                    out.put("fc_low", round(fcLow, 1));
                    out.put("fc_high", round(fcHigh, 1));
                }
            }
            if (!Double.isNaN(fillRise)) {
                out.put("fill_rise", round(fillRise, 1));
                out.put("fill_jump", round(fillJump(fillRateNow, swingFill, fillRange), 1));
                if (!Double.isNaN(fillRange)) {
                    out.put("fill_range", round(fillRange, 1));
                }
            }
            if (!Double.isNaN(rise)) {
                out.put("rise", round(rise, 1));
            }
            if (!Double.isNaN(startTemp)) {
                out.put("start", round(startTemp, 1));
            }
            if (newBurn) {
                // Starttemperaturen beregnes først her. Den skrives som sin egen
                // linje, så braende;start-linjen, vi kender, er uændret.
                Diag.log(context, "braende;spring;start="
                        + (Double.isNaN(startTemp) ? "?" : round(startTemp, 1))
                        + ";burn_start=" + burnStart
                        + ";temp=" + round(boilerTemp, 1)
                        // Var det et spring, eller en raa krydsning efter et
                        // fald under tom-graensen? Ellers maa det gaettes.
                        + ";dip=" + (dipped ? 1 : 0)
                        + ";fra=" + previousStart);
            }
            if (!Double.isNaN(driftNow)) {
                out.put("drift", round(driftNow, 1));
            }
            if (!Double.isNaN(total)) {
                out.put("total", Math.round(total));
            }
            if (!Double.isNaN(byDuration)) {
                out.put("by", Math.round(byDuration));
            }
            if (!Double.isNaN(measured)) {
                out.put("proj", Math.round(measured));
            }
            String conf = span >= 120 * 60L && amplitude < 4 ? "sikkert"
                    : span >= 70 * 60L ? "forel\u00f8bigt" : "meget forel\u00f8bigt";
            // Et forel\u00f8bigt bud bygger p\u00e5 en antagelse og kan ikke v\u00e6re sikkert.
            if (provisional && "sikkert".equals(conf)) {
                conf = "forel\u00f8bigt";
            }
            // Et bud, der har flyttet sig inden for den sidste halve time, er
            // ikke sikkert. Før slap et langsomt, forkert bud igennem, fordi
            // hvert enkelt spring var mindre end grænsen.
            JSONArray history = pushHistory(previousEstimate, now, minutes);
            boolean steady = !held && isSteady(history, now, minutes);
            out.put("hist", history);
            out.put("steady", steady ? 1 : 0);
            if (!steady && "sikkert".equals(conf)) {
                conf = "forel\u00f8bigt";
            }
            // Springer tallet i forhold til for en halv time siden, er det ikke
            // sikkert, uanset hvor lang historikken er.
            double older = oldestMinute(history, now, 20 * 60L);
            if (!Double.isNaN(older) && older > 0
                    && Math.abs(minutes - older) > Math.max(15, 0.2 * older)) {
                if ("sikkert".equals(conf)) {
                    conf = "forel\u00f8bigt";
                }
                out.put("jump", Math.round(older));
            }
            out.put("conf", conf);
            return out;
        } catch (JSONException exc) {
            return reason(out, "nodata");
        }
    }

    /** De seneste bud, så det kan ses, om tallet står stille. */
    private static JSONArray pushHistory(JSONObject previous, long now, double minutes) {
        JSONArray history = new JSONArray();
        JSONArray was = previous == null ? null : previous.optJSONArray("hist");
        long newest = 0L;
        if (was != null) {
            for (int i = 0; i < was.length(); i++) {
                JSONArray pair = was.optJSONArray(i);
                if (pair == null || pair.length() < 2) {
                    continue;
                }
                long at = pair.optLong(0, 0L);
                if (at <= 0 || now - at > HISTORY_KEEP_MINUTES * 60L) {
                    continue;
                }
                history.put(pair);
                newest = Math.max(newest, at);
            }
        }
        if (now - newest >= HISTORY_STEP_SECONDS) {
            JSONArray pair = new JSONArray();
            pair.put(now);
            pair.put(Math.round(minutes));
            history.put(pair);
        }
        return history;
    }

    /**
     * Har buddet ligget stille det sidste stykke tid? Et tal, der har flyttet
     * sig, er ikke sikkert - uanset hvor lang historikken er.
     */
    private static boolean isSteady(JSONArray history, long now, double minutes) {
        if (history == null) {
            return false;
        }
        int seen = 0;
        for (int i = 0; i < history.length(); i++) {
            JSONArray pair = history.optJSONArray(i);
            if (pair == null || pair.length() < 2
                    || now - pair.optLong(0, 0L) > STEADY_WINDOW_MINUTES * 60L) {
                continue;
            }
            double value = pair.optDouble(1, Double.NaN);
            if (Double.isNaN(value)) {
                continue;
            }
            seen++;
            if (Math.abs(value - minutes) > Math.max(STEADY_TOLERANCE_MINUTES, 0.2 * minutes)) {
                return false;
            }
        }
        return seen >= 3;
    }

    /** Det ældste bud i vinduet - det, et spring skal måles imod. */
    private static double oldestMinute(JSONArray history, long now, long within) {
        double value = Double.NaN;
        long oldest = Long.MAX_VALUE;
        if (history == null) {
            return value;
        }
        for (int i = 0; i < history.length(); i++) {
            JSONArray pair = history.optJSONArray(i);
            if (pair == null || pair.length() < 2) {
                continue;
            }
            long at = pair.optLong(0, 0L);
            if (now - at > within || at >= oldest) {
                continue;
            }
            oldest = at;
            value = pair.optDouble(1, Double.NaN);
        }
        return value;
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

    /** Ankeret som tidspunkt - bruges af estimatet. */
    private static long jumpStart(List<Long> times, List<Double> values, double threshold) {
        int at = anchorIndex(times, values, values.size() - 1, (int) Math.round(threshold));
        return at < 0 ? 0L : times.get(at);
    }

    /**
     * Har temperaturen ligget under tom-graensen i mindst `minutes` minutter
     * efter dette tidspunkt? Det afgoer, om et spring er en ny optaending eller
     * blot en paafyldning paa et fyr, der stadig braender.
     *
     * Et almindeligt sving omkring setpunktet gaar ikke under tom-graensen, men et enkelt
     * maalepunkt kan godt. Derfor taelles den samlede tid under graensen - ikke
     * om den har vaeret der et ojeblik - saa et sving ikke bliver en ny fyring.
     */
    /**
     * Hvor den stigning, der er i gang, begyndte: det koldeste punkt i den
     * sidste time. Returnerer 0, hvis temperaturen ikke er steget mindst 1 K
     * siden - saa er der ikke tale om en optaending, men om stoj.
     */
    /**
     * Det sted i historikken, hvor stigningen blev saa hurtig, at pillefyret
     * ikke kan vaere den alene. Der ledes fem minutter tilbage fra den nyeste
     * maaling, saa laenge stigningen holder sig over graensen; det giver det
     * foerste tidspunkt, hvor det gik hurtigt, altsaa optaendingen.
     */
    private static long fastRiseAt(List<Long> times, double[] smooth, double limit) {
        if (times.isEmpty() || smooth == null || smooth.length != times.size()) {
            return 0L;
        }
        int newest = times.size() - 1;
        int at = -1;
        for (int i = newest; i >= 1; i--) {
            int back = indexBefore(times, i, 5);
            if (back < 0 || times.get(i) - times.get(back) < 4 * 60L) {
                break;
            }
            double rate = (smooth[i] - smooth[back])
                    / ((times.get(i) - times.get(back)) / 60.0);
            if (rate < limit) {
                break;
            }
            at = i;
        }
        return at >= 0 ? times.get(at) : 0L;
    }

    /** Har temperaturen vaeret under niveauet efter tidspunktet? */
    private static boolean droppedBelow(List<Long> times, List<Double> values,
            long from, double level) {
        for (int i = times.size() - 1; i >= 0; i--) {
            if (times.get(i) <= from) {
                break;
            }
            if (!Double.isNaN(values.get(i)) && values.get(i) < level) {
                return true;
            }
        }
        return false;
    }

    /**
     * 5.46: den raa stigning i K/min over de sidste `minutes` minutter.
     * Den udjaevnde kurve hanger 12-15 min efter og halverer haeldningen,
     * saa en raa stigning er det eneste, der kan afgoere, om pillefyret
     * alene kan have loftet kedlen saa hurtigt.
     */
    private static double rawRise(List<Long> times, List<Double> values, int minutes) {
        if (times.size() < 2) {
            return 0.0;
        }
        int newest = times.size() - 1;
        int back = indexBefore(times, newest, minutes);
        if (back < 0) {
            return 0.0;
        }
        long span = times.get(newest) - times.get(back);
        if (span < minutes * 30L) {
            return 0.0;
        }
        if (Double.isNaN(values.get(newest)) || Double.isNaN(values.get(back))) {
            return 0.0;
        }
        return (values.get(newest) - values.get(back)) / (span / 60.0);
    }

    /** Temperaturen ved det punkt, der ligger taettest paa tidspunktet. */
    private static double tempAt(List<Long> times, List<Double> values, long at) {
        for (int i = times.size() - 1; i >= 0; i--) {
            if (times.get(i) <= at && !Double.isNaN(values.get(i))) {
                return values.get(i);
            }
        }
        return Double.NaN;
    }

    /**
     * 5.71: det foerste tidspunkt fra `from`, hvor kurven er steget mindst
     * `rise` K inden for `within` millisekunder. 0, naar den aldrig rejser
     * sig. Bruges til at holde ankeret ude af et fladt stykke.
     */
    private static long riseConfirmed(List<Long> times, List<Double> values,
            long from, long within, double rise) {
        for (int i = 0; i < times.size(); i++) {
            long at = times.get(i);
            if (at < from) {
                continue;
            }
            double base = values.get(i);
            for (int j = i + 1; j < times.size(); j++) {
                if (times.get(j) - at > within) {
                    break;
                }
                if (values.get(j) - base >= rise) {
                    // Rejsningen er bevist ved `at`. Ankeret skal ikke ligge
                    // dér, men paa det seneste punkt foer den, hvor
                    // temperaturen laa paa sit laveste - ellers blev et
                    // fladt stykke talt med som fyring.
                    return lowestBefore(times, values, from, at);
                }
            }
        }
        return 0L;
    }

    /**
     * 5.71: det seneste punkt i [from, to], hvor temperaturen laa paa sit
     * laveste (hoejst 0,3 K over). Det er dér, kurven stod stille, foer den
     * rejste sig.
     */
    private static long lowestBefore(List<Long> times, List<Double> values,
            long from, long to) {
        double low = Double.MAX_VALUE;
        long at = 0L;
        for (int i = 0; i < times.size(); i++) {
            long t = times.get(i);
            if (t < from || t > to) {
                continue;
            }
            double v = values.get(i);
            if (v <= low + 0.3) {
                if (v < low) {
                    low = v;
                }
                at = t;
            }
        }
        return at;
    }

    private static long riseStart(List<Long> times, double[] smooth, List<Double> raw) {
        if (times.isEmpty() || smooth == null || smooth.length != times.size()) {
            return 0L;
        }
        int newest = times.size() - 1;
        int low = newest;
        for (int i = newest; i >= 0 && times.get(newest) - times.get(i) <= 3600L; i--) {
            if (smooth[i] < smooth[low]) {
                low = i;
            }
        }
        if (smooth[newest] - smooth[low] < 1.0) {
            return 0L;
        }
        // 5.22: den udjaevnde kurve hanger ca. ti minutter efter - 5/12 landede
        // ankeret 22.36, mens det raa vendepunkt var 22.25. Det koldeste raa
        // punkt inden for tyve minutter af det udjaevnde minimum er vendepunktet;
        // vinduet holder pumpens sving vaek fra resten af timen.
        int best = low;
        for (int i = 0; i < times.size(); i++) {
            if (Math.abs(times.get(i) - times.get(low)) <= 20 * 60L
                    && raw.get(i) < raw.get(best)) {
                best = i;
            }
        }
        return times.get(best);
    }

    private static boolean dipSince(List<Long> times, List<Double> values, long since,
            double level, long minutes) {
        double under = 0;
        for (int i = 1; i < times.size(); i++) {
            if (times.get(i) < since) {
                continue;
            }
            if (values.get(i) <= level && values.get(i - 1) <= level) {
                under += (times.get(i) - times.get(i - 1)) / 60.0;
            }
        }
        return under >= minutes;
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

    /**
     * 5.47: starten af det nyeste sammenhaengende straek under niveauet, naar
     * det har varet mindst `minutes`. Bruges til at se, om ankerlaasen hoerer
     * til en fyring, der siden er braendt ud: har temperaturen ligget under
     * tom-graensen i en time efter laasen, er det en udbraending og ikke
     * optaendingens opvarmning, som kun varer tyve minutter.
     */
    private static long outStart(List<Long> times, List<Double> values,
            double level, long minutes) {
        if (times.size() < 2) {
            return 0L;
        }
        int end = -1;
        for (int i = times.size() - 1; i >= 0; i--) {
            if (!Double.isNaN(values.get(i)) && values.get(i) <= level) {
                end = i;
                break;
            }
        }
        if (end < 0) {
            return 0L;
        }
        int start = end;
        while (start > 0 && !Double.isNaN(values.get(start - 1))
                && values.get(start - 1) <= level) {
            start--;
        }
        return times.get(end) - times.get(start) >= minutes * 60L
                ? times.get(start) : 0L;
    }

    /**
     * 5.50: hvor begyndte optaendingen? Den tid, hvor den raa 15-minutters
     * stigning naar det, pillefyret alene ikke kan (PELLET_RISE), er det
     * tidspunkt, hvor baalet tog over - pillefyret gav 6/12 0,09 K/min mod
     * grænsen 0,4. Ankeret er det koldeste punkt et halvt liv foer og derefter
     * det sidste punkt, der stadig ligger inden for 1 K af det: en kold kedel
     * staar stille i et stykke tid, foer den begynder at stige, og det er den
     * stund, ankeret skal ramme. Returnerer 0, naar stigningen ikke er set.
     */
    private static long riseFromFast(List<Long> times, List<Double> values,
            long from, long until) {
        if (times.size() < 4 || until <= from) {
            return 0L;
        }
        long fast = 0L;
        for (int i = 0; i < times.size(); i++) {
            long at = times.get(i);
            if (at < from || at > until) {
                continue;
            }
            int back = indexBefore(times, i, 15);
            if (back < 0 || times.get(back) < from) {
                continue;
            }
            long span = at - times.get(back);
            if (span < 8 * 60L) {
                continue;
            }
            if (Double.isNaN(values.get(i)) || Double.isNaN(values.get(back))) {
                continue;
            }
            double rate = (values.get(i) - values.get(back)) / (span / 60.0);
            if (rate >= PELLET_RISE) {
                fast = at;
                break;
            }
        }
        if (fast <= 0) {
            return 0L;
        }
        double low = Double.MAX_VALUE;
        int lowIndex = -1;
        for (int i = 0; i < times.size(); i++) {
            long at = times.get(i);
            if (at < fast - 30 * 60L || at > fast || at < from) {
                continue;
            }
            if (Double.isNaN(values.get(i))) {
                continue;
            }
            if (values.get(i) < low) {
                low = values.get(i);
                lowIndex = i;
            }
        }
        if (lowIndex < 0) {
            return 0L;
        }
        int pick = lowIndex;
        for (int i = lowIndex; i < times.size(); i++) {
            if (times.get(i) > fast) {
                break;
            }
            if (Double.isNaN(values.get(i))) {
                continue;
            }
            if (values.get(i) <= low + 1.0) {
                pick = i;
            } else {
                break;
            }
        }
        return times.get(pick);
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

    /**
     * Foreløbig fremskrivning med fyrets eget varmetab: kølingen går som en
     * eksponentiel kurve mod udeluften. Returnerer NaN, hvis varmetabet ikke
     * er målt endnu.
     */
    private static double coolingProjection(double coefficient, double temp, int threshold,
            double outdoor) {
        if (Double.isNaN(coefficient) || Double.isNaN(outdoor)) {
            return Double.NaN;
        }
        double air = Math.min(outdoor, threshold - 5);
        if (temp <= air || threshold <= air) {
            return Double.NaN;
        }
        return Math.log((temp - air) / (threshold - air)) / coefficient;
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
     * Sidste gang temperaturen steg hurtigt - det er der, der blev fyldt på.
     * Et brændefyr svinger selv op igen, når blæseren har haft pause, så springet
     * skal være større end svingningerne for at tælle som en påfyldning.
     */
    private static long lastFill(List<Long> times, List<Double> values, double fillRate,
            double swing, double range) {
        int index = lastRiseBetween(times, values, 0, values.size() - 1, fillRate, swing, range);
        return index < 0 ? 0L : times.get(index);
    }

    /** Største forskel mellem højeste og laveste værdi i det seneste vindue. */
    private static double range(List<Long> times, List<Double> values, long window) {
        if (times.isEmpty()) {
            return Double.NaN;
        }
        long since = times.get(times.size() - 1) - window;
        double high = Double.NEGATIVE_INFINITY;
        double low = Double.POSITIVE_INFINITY;
        int seen = 0;
        for (int i = times.size() - 1; i >= 0 && times.get(i) >= since; i--) {
            high = Math.max(high, values.get(i));
            low = Math.min(low, values.get(i));
            seen++;
        }
        return seen < 3 ? Double.NaN : high - low;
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
    private static void countFillAuto(Context context, long at, String grund) {
        try {
            if (at <= 0 || System.currentTimeMillis() / 1000L - at > 24 * 3600L) {
                return;
            }
            if (!TimerStore.countWoodFillAuto(context, at)) {
                return;
            }
            Diag.log(context, "fyld;auto=1;grund=" + grund + ";kl=" + at
                    + ";dag=" + TimerStore.woodAutoFillsDay(context,
                            TimerStore.dayText(at))
                    + ";aar=" + TimerStore.woodAutoFillsYear(context));
        } catch (Exception ignored) {
            // En taelling maa ikke kunne stoppe et tjek.
        }
    }

    private static int learnHistory(Context context, List<Long> times, List<Double> values,
            int threshold, double outdoor, double wind, boolean prediction) {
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
            // Pillefyret kan kun loefte kedlen til sin egen stoplinje, som er den
            // samme som toem-graensen. En "fyring", der aldrig kom mere end 8 K
            // over den, kan pillefyret forklare - og saa maa den ikke laeres som
            // braende. Ellers blev en pillefyring talt med som en brændefyring.
            if (burn.peak < threshold + 8) {
                Diag.log(context, "laert;nej;grund=pille;top=" + Math.round(burn.peak)
                        + ";taerskel=" + threshold);
                continue;
            }
            // Kun et bud, appen faktisk gav, maa rette skaevheden - ellers
            // laerer den af sine egne efterregninger. Nu hvor buddet gemmes pr.
            // fyring, gaelder det ogsaa de fyringer, grafen finder.
            if (burn.shownBud && !Double.isNaN(burn.predicted) && burn.predicted >= 20) {
                TimerStore.learnWoodBias(context, burn.minutes / burn.predicted);
            }
            WoodModel.add(context, burn);
            // 5.49: fyringen er en fyldning - den taeles uden et tryk.
            countFillAuto(context, burn.at, "optaending");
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
                    + ";fyld=" + TimerStore.woodFillNear(context, burn.at)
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
        burn.outdoor = outdoor;
        burn.wind = wind;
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
        if (prediction) {
            burn.predicted = WoodModel.predict(WoodModel.load(context), burn.peak, burn.rise,
                    burn.start, burn.outdoor, burn.wind, burn.drift, burn.draws);
        }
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
            if (last >= 0 && at.get(i) - merged.at.get(last) < 120) {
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
     * Toppen inden for den fyring, der er i gang - altså den højeste måling
     * efter et givet tidspunkt. Er der ingen målinger efter det, bruges hele
     * serien.
     */
    private static int peakIndex(double[] values, List<Long> times, long from) {
        int count = Math.min(values.length, times.size());
        if (count == 0) {
            return 0;
        }
        int first = 0;
        if (from > 0) {
            for (int i = 0; i < count; i++) {
                if (times.get(i) >= from) {
                    first = i;
                    break;
                }
            }
        }
        int peak = first;
        for (int i = first + 1; i < count; i++) {
            if (values[i] >= values[peak]) {
                peak = i;
            }
        }
        return peak;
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
     * Hældning (°C pr. minut) og middeltemperatur ud fra de rå målinger, fra
     * den nyeste top og frem. Så tæller en optænding midt i historikken ikke
     * med i faldet, og svingningerne udligner hinanden over hele forløbet.
     * Toppen er den udjævnede kurves, så et sving omkring setpunktet ikke flytter fittet.
     * Returnerer null, hvis der ikke er mindst et kvarter efter toppen.
     */
    private static double[] rawTrend(List<Long> times, List<Double> values, int peak) {
        int count = values.size() - peak;
        if (count < 4 || times.get(times.size() - 1) - times.get(peak) < 12 * 60L) {
            return null;
        }
        double meanX = 0;
        double meanY = 0;
        for (int i = peak; i < values.size(); i++) {
            meanX += (times.get(i) - times.get(peak)) / 60.0;
            meanY += values.get(i);
        }
        meanX /= count;
        meanY /= count;
        double sxy = 0;
        double sxx = 0;
        for (int i = peak; i < values.size(); i++) {
            double x = (times.get(i) - times.get(peak)) / 60.0 - meanX;
            double y = values.get(i) - meanY;
            sxy += x * y;
            sxx += x * x;
        }
        return sxx > 0 ? new double[]{sxy / sxx, meanY} : null;
    }

    /** Fremskrivning i 5-minutters-skridt med DMI's prognose for vejr og vind. */
    private static double project(long now, double start, int threshold, double coefficient,
                                  double outdoor, double wind, JSONArray forecast) {
        double value = start;
        double minutes = 0;
        for (int step = 0; step <= MAX_MINUTES; step += 5) {
            double[] air = airAt(forecast, now + (long) minutes * 60L, outdoor, wind);
            value -= coefficient * (value - air[0]) * windFactor(air[1]) * 5;
            minutes += 5;
            if (value <= threshold) {
                return minutes;
            }
        }
        return minutes;
    }

    /** Ude-temperatur og vind på et tidspunkt, lineært mellem prognosens timer. */
    private static double[] airAt(JSONArray forecast, long at, double outdoor, double wind) {
        if (forecast == null || forecast.length() == 0) {
            return new double[]{outdoor, wind};
        }
        JSONArray previous = null;
        for (int i = 0; i < forecast.length(); i++) {
            JSONArray point = forecast.optJSONArray(i);
            if (point == null || point.length() < 3) {
                continue;
            }
            long when = point.optLong(0, 0L);
            if (when >= at) {
                if (previous == null || when == at) {
                    return new double[]{point.optDouble(1, outdoor), point.optDouble(2, wind)};
                }
                long from = previous.optLong(0, when);
                double ratio = when == from ? 0 : (double) (at - from) / (when - from);
                return new double[]{
                        previous.optDouble(1, outdoor)
                                + (point.optDouble(1, outdoor) - previous.optDouble(1, outdoor)) * ratio,
                        previous.optDouble(2, wind)
                                + (point.optDouble(2, wind) - previous.optDouble(2, wind)) * ratio};
            }
            previous = point;
        }
        JSONArray last = forecast.optJSONArray(forecast.length() - 1);
        return last == null
                ? new double[]{outdoor, wind}
                : new double[]{last.optDouble(1, outdoor), last.optDouble(2, wind)};
    }

    /**
     * Hvor meget mere kedlen køles af, når det blæser: 0 m/s giver 1,0, og
     * hver m/s lægger knap 7 % til.
     */
    private static double windFactor(double wind) {
        double speed = Double.isNaN(wind) ? 0 : Math.max(0, Math.min(20, wind));
        return Math.max(1.0, Math.min(2.2, 1.0 + 0.068 * speed));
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
            if (last >= 0 && sec - at.get(last) < 120) {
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
