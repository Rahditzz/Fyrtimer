package dk.fyrtimer.app;

import android.content.Context;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Estimat for, hvornår pillefyret starter med at brænde piller.
 *
 * Styringen starter, når kedeltemperaturen er faldet til setpunktet minus
 * "differens under". Appen kender begge tal fra fyrets egne data, følger
 * nedkølingen og regner ud, hvornår grænsen nås. Brænder pillefyret allerede,
 * er der ingen ventetid at vise.
 *
 * Målingerne gemmes usynligt som "tid:temperatur" i tiendedele, op til seks
 * timer tilbage - længere tid er nedkølingen ikke sammenlignelig over.
 */
final class PelletEstimate {

    /** Effekt over denne værdi betyder, at pillefyret allerede brænder. */
    private static final double RUNNING_KW = 0.1;
    /** Så langt tilbage fittes nedkølingen. */
    private static final int FIT_MINUTES = 60;
    /** Mindste fald før der regnes på det, i grader pr. time. */
    private static final double MIN_COOLING = 0.05;
    /** Så langt tilbage målingerne gemmes. */
    private static final long KEEP_SECONDS = 6L * 3600L;
    private static final int MAX_MINUTES = 24 * 60;
    /** Mindste tidsrum mellem første og sidste måling i fittet. */
    private static final long MIN_SPAN_SECONDS = 10 * 60L;
    /**
     * Hvor meget temperaturen skal stige pr. minut over de sidste tyve, foer
     * der slet ikke regnes paa en start. Et sving fra cirkulationspumpen er
     * ca. 0,3 K over tyve minutter (0,015 K/min), mens et fyr, der lige er
     * taendt, stiger 0,5 K/min - saa graensen kan skelne de to.
     */
    private static final double MIN_RISE = 0.15;
    /**
     * Varmetab pr. minut pr. grad over udeluften, til det første bud før
     * brændefyr-estimatet har målt, hvor hurtigt netop dette fyr køler af.
     */
    private static final double DEFAULT_COOLING = 0.002;

    private PelletEstimate() {
    }

    /** Gemmer en måling og regner et nyt estimat. */
    static JSONObject sample(Context context, JSONObject controller) {
        long now = System.currentTimeMillis() / 1000L;
        double temp = number(controller, "boiler_temp");
        if (Double.isNaN(temp)) {
            return TimerStore.pelletEstimateJson(context);
        }
        double kw = number(controller, "output_kw");

        Samples samples = Samples.load(context);
        if (samples.at.isEmpty()) {
            // Brændefyr-tjekket har måske allerede målt temperaturen i timer, så
            // nedkølingen kan bruges med det samme i stedet for at vente.
            samples.seed(TimerStore.woodSamples(context), now - 2 * 3600L);
        }
        samples.add(now, temp);
        samples.prune(now - KEEP_SECONDS);
        samples.save(context);

        JSONObject out = new JSONObject();
        try {
            out.put("time", now);
            out.put("now", round(temp, 1));
            if (!Double.isNaN(kw)) {
                out.put("kw", round(kw, 1));
            }
            // Kører pillefyret, er svaret pillefyret - ogsaa selv om brændefyret
            // lige har brændt. Tjekket staar bevidst foer brændefyret, saa et
            // gammelt brændefyrssvar ikke kan skjule, at pillefyret er i gang.
            if (pelletRunning(controller)) {
                return store(context, reason(out, "burning"));
            }
            // Brænder brændefyret, er det ikke pillefyret, der er på vej. Så
            // vises ingen pillefyrstid, men i stedet en linje om, at pillefyret
            // ikke starter, indtil brændet er brændt ud og temperaturen igen
            // falder mod grænsen.
            if (woodBurning(context, now)) {
                return store(context, reason(out, "wood"));
            }
            // Stiger temperaturen, er der noget, der varmer kedlen - typisk
            // braendet. Saa giver en nedtaelling til pillefyret ingen mening,
            // heller ikke selv om 60-minutters fittet stadig peger nedad efter
            // et langt fald: 5/12 steg kedlen 37,7 -> 38,8 paa otte minutter,
            // mens appen stadig lovede "starter om 3 t 26 min".
            List<Long> recentTimes = new ArrayList<>();
            List<Double> recentValues = new ArrayList<>();
            samples.copySince(now - 20 * 60L, recentTimes, recentValues);
            double recent = recentTimes.size() >= 3
                    && recentTimes.get(recentTimes.size() - 1) - recentTimes.get(0) >= 8 * 60L
                    ? slopePerMinute(recentTimes, recentValues) : Double.NaN;
            if (!Double.isNaN(recent)) {
                out.put("rise", round(recent * 60.0, 1));
            }
            if (!Double.isNaN(recent) && recent > MIN_RISE) {
                return store(context, reason(out, "rise"));
            }
            double setpoint = number(controller, "boiler_temp_wanted");
            double diff = diffUnder(context, controller);
            if (Double.isNaN(setpoint) || Double.isNaN(diff)) {
                return store(context, reason(out, "threshold"));
            }
            double threshold = setpoint - diff;
            out.put("setpoint", round(setpoint, 1));
            out.put("diff", round(diff, 1));
            out.put("threshold", round(threshold, 1));
            if (temp <= threshold) {
                out.put("ok", true);
                out.put("min", 0);
                out.put("clock", now);
                return store(context, out);
            }
            List<Long> times = new ArrayList<>();
            List<Double> values = new ArrayList<>();
            samples.copySince(now - FIT_MINUTES * 60L, times, values);
            boolean enough = times.size() >= 3
                    && times.get(times.size() - 1) - times.get(0) >= MIN_SPAN_SECONDS;
            double minutes;
            boolean provisional = false;
            double slope = enough ? slopePerMinute(times, values) : Double.NaN;
            if (!Double.isNaN(slope) && slope >= -MIN_COOLING / 60.0) {
                // Temperaturen står stille eller stiger - så kommer der ingen
                // start af sig selv lige nu.
                return store(context, reason(out, "slow"));
            }
            if (!Double.isNaN(slope)) {
                // Kølingen går ikke lige hurtigt hele vejen: jo tættere kedlen
                // kommer på udeluften, jo langsommere falder den. En ret linje
                // gjorde 2/12-natten til 132 minutter, hvor fyret i
                // virkeligheden startede 448 minutter senere. Kurven regnes
                // derfor eksponentielt mod udeluften.
                out.put("cooling", round(-slope * 60.0, 2));
                double outdoor = outdoor(context);
                if (Double.isNaN(outdoor)) {
                    outdoor = 10.0;
                }
                double air = Math.min(outdoor, threshold - 5);
                double coefficient = temp - air > 0.5 ? -slope / (temp - air) : Double.NaN;
                if (!Double.isNaN(coefficient) && coefficient > 0 && threshold > air) {
                    minutes = Math.log((temp - air) / (threshold - air)) / coefficient;
                    out.put("k", round(coefficient, 5));
                } else {
                    minutes = (temp - threshold) / -slope;
                }
            } else {
                // Uden egne målinger bruges det fald, brændefyr-estimatet har
                // regnet ud, og ellers fyret eget varmetab og udeluften. Så står
                // der et bud med det samme, tydeligt markeret som foreløbigt.
                double fallback = woodCoolingPerMinute(context);
                if (!Double.isNaN(fallback) && fallback >= -MIN_COOLING / 60.0) {
                    return store(context, reason(out, "slow"));
                }
                if (!Double.isNaN(fallback)) {
                    minutes = (temp - threshold) / -fallback;
                } else {
                    minutes = coolingMinutes(context, temp, threshold);
                    provisional = true;
                }
            }
            if (Double.isNaN(minutes)) {
                return store(context, reason(out, "nodata"));
            }
            if (minutes > MAX_MINUTES) {
                return store(context, reason(out, "far"));
            }
            out.put("ok", true);
            out.put("min", Math.round(minutes));
            out.put("clock", now + Math.round(minutes) * 60L);
            if (provisional) {
                out.put("provisional", true);
            }
            return store(context, out);
        } catch (JSONException ignored) {
            // Kan ikke ske med disse typer.
            return out;
        }
    }

    private static JSONObject store(Context context, JSONObject estimate) {
        TimerStore.setPelletEstimate(context, estimate.toString());
        logEstimate(context, estimate);
        return estimate;
    }

    /** Sidste grund og tidspunkt, saa loggen ikke skrives ved hvert eneste kald. */
    private static String lastReason;
    private static long lastLogged;

    /** Skriver grunden i loggen - naar den skifter, eller hvert tiende minut. */
    private static void logEstimate(Context context, JSONObject estimate) {
        String reason = estimate.optBoolean("ok", false)
                ? "ok" : estimate.optString("reason", "");
        long now = System.currentTimeMillis();
        // Koerer pillefyret, skrives linjen hvert kvarter, ogsaa selv om grunden
        // ikke skifter: en drift paa flere timer maa ikke kunne ses som stilhed.
        long every = TimerStore.pelletRunAt(context) > 0
                ? 15 * 60L * 1000L : 10 * 60L * 1000L;
        synchronized (PelletEstimate.class) {
            if (reason.equals(lastReason) && now - lastLogged < every) {
                return;
            }
            lastReason = reason;
            lastLogged = now;
        }
        Diag.log(context, "pille;min=" + value(estimate, "min")
                + ";taerskel=" + value(estimate, "threshold")
                + ";setpunkt=" + value(estimate, "setpoint")
                + ";diff=" + value(estimate, "diff")
                + ";fald=" + value(estimate, "cooling")
                + ";grund=" + reason);
    }

    private static String value(JSONObject json, String key) {
        if (json == null || !json.has(key) || json.isNull(key)) {
            return "-";
        }
        double number = json.optDouble(key, Double.NaN);
        return Double.isNaN(number)
                ? json.optString(key, "-") : String.format(Locale.US, "%.1f", number);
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
     * Brænder brændefyret lige nu? Brændefyr-estimatet skriver "burn", når det
     * har fundet en optænding, og gør det kun, mens det regner på et brændefyr.
     * Et gammelt svar må ikke skjule pillefyrstiden, så det skal være friskt.
     */
    private static boolean woodBurning(Context context, long now) {
        if (!TimerStore.woodOn(context)) {
            return false;
        }
        JSONObject wood = TimerStore.woodEstimateJson(context);
        long updated = wood.optLong("updated", 0L);
        if (updated <= 0 || now - updated > 30 * 60L) {
            return false;
        }
        return wood.has("burn") && !wood.isNull("burn");
    }

    /**
     * Kører pillefyret? Der kræves kun ét af tegnene, fordi de ikke altid
     * rapporteres samtidig: tilstanden under optænding og drift, en effekt over
     * nul, eller en fyldningsgrad over nul.
     */
    static boolean pelletRunning(JSONObject controller) {
        if (controller == null) {
            return false;
        }
        String code = controller.optString("state_code", "")
                .replace("lng_state_", "state_");
        if ("state_2".equals(code) || "state_4".equals(code)
                || "state_5".equals(code) || "state_7".equals(code)) {
            return true;
        }
        double pct = number(controller, "output_pct");
        if (!Double.isNaN(pct) && pct > 0) {
            return true;
        }
        double kw = number(controller, "output_kw");
        return !Double.isNaN(kw) && kw > RUNNING_KW;
    }

    /** Styringens "differens under", som den står lige nu. */
    private static double diffUnder(Context context, JSONObject controller) {
        double diff = number(controller, "diff_under");
        if (!Double.isNaN(diff) && diff > 0) {
            return diff;
        }
        // Dataene indeholder ikke altid indstillingen, så den sidst læste bruges.
        return number(TimerStore.knownDiff(context));
    }

    /**
     * Fremskrivning med fyrets eget varmetab: kølingen går som en eksponentiel
     * kurve mod udeluften. Brændefyr-estimatet måler varmetabet for hver
     * optænding, så tallene bliver bedre, jo mere appen har kørt.
     */
    private static double coolingMinutes(Context context, double temp, double threshold) {
        double coefficient = TimerStore.woodCooling(context);
        if (Double.isNaN(coefficient)) {
            coefficient = DEFAULT_COOLING;
        }
        double outdoor = outdoor(context);
        if (Double.isNaN(outdoor)) {
            // Uden en målt udeluft bruges et typisk dansk niveau, så der stadig
            // kan vises et foreløbigt bud.
            outdoor = 10.0;
        }
        if (outdoor > threshold - 5) {
            outdoor = threshold - 5;
        }
        if (temp <= outdoor || threshold <= outdoor) {
            return Double.NaN;
        }
        return Math.log((temp - outdoor) / (threshold - outdoor)) / coefficient;
    }

    /** Udetemperaturen fra brændefyr-estimatet eller det gemte vejr. */
    private static double outdoor(Context context) {
        JSONObject wood = TimerStore.woodEstimateJson(context);
        double out = wood.optDouble("out", Double.NaN);
        if (!Double.isNaN(out)) {
            return out;
        }
        JSONObject weather = Weather.get(context, false);
        return weather == null ? Double.NaN : weather.optDouble("out", Double.NaN);
    }

    /** Faldet pr. minut, som brændefyr-estimatet har regnet ud, hvis det er frisk. */
    private static double woodCoolingPerMinute(Context context) {
        JSONObject wood = TimerStore.woodEstimateJson(context);
        long updated = wood.optLong("updated", 0L);
        long now = System.currentTimeMillis() / 1000L;
        if (updated <= 0 || now - updated > 30 * 60L) {
            return Double.NaN;
        }
        // Brændefyr-estimatet regner sin hældning i grader pr. time.
        double trend = wood.optDouble("trend", Double.NaN);
        return Double.isNaN(trend) ? Double.NaN : trend / 60.0;
    }

    /** Hældning i grader pr. minut, fittet over målingerne. */
    private static double slopePerMinute(List<Long> times, List<Double> values) {
        int count = times.size();
        if (count < 3) {
            return Double.NaN;
        }
        double meanTime = 0;
        double meanValue = 0;
        for (int i = 0; i < count; i++) {
            meanTime += times.get(i);
            meanValue += values.get(i);
        }
        meanTime /= count;
        meanValue /= count;
        double numerator = 0;
        double denominator = 0;
        for (int i = 0; i < count; i++) {
            double delta = times.get(i) - meanTime;
            numerator += delta * (values.get(i) - meanValue);
            denominator += delta * delta;
        }
        return denominator == 0 ? Double.NaN : numerator / denominator * 60.0;
    }

    private static double number(JSONObject json, String key) {
        if (json == null || !json.has(key) || json.isNull(key)) {
            return Double.NaN;
        }
        return json.optDouble(key, Double.NaN);
    }

    private static double number(String text) {
        if (text == null || text.trim().isEmpty()) {
            return Double.NaN;
        }
        try {
            return Double.parseDouble(text.trim().replace(",", "."));
        } catch (NumberFormatException ignored) {
            return Double.NaN;
        }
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
            String raw = TimerStore.pelletSamples(context);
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
            return samples;
        }

        void add(long sec, double value) {
            int last = at.size() - 1;
            if (last >= 0 && sec - at.get(last) < 120) {
                // Samme tjek to gange: flyt punktet i stedet for at lave dubletter.
                at.set(last, sec);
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
            TimerStore.setPelletSamples(context, text.toString());
        }

        /** Tager imod brændefyr-tjekkets målinger: samme format, tid:tiendedele. */
        void seed(String raw, long since) {
            if (raw == null || raw.isEmpty()) {
                return;
            }
            for (String part : raw.split(";")) {
                int colon = part.indexOf(':');
                if (colon <= 0) {
                    continue;
                }
                try {
                    long sec = Long.parseLong(part.substring(0, colon).trim());
                    if (sec < since) {
                        continue;
                    }
                    at.add(sec);
                    temp.add(Integer.parseInt(part.substring(colon + 1).trim()) / 10.0);
                } catch (NumberFormatException ignored) {
                    // Et ødelagt punkt må ikke blokere resten.
                }
            }
        }

        void copySince(long since, List<Long> times, List<Double> values) {
            for (int i = 0; i < at.size(); i++) {
                if (at.get(i) >= since) {
                    times.add(at.get(i));
                    values.add(temp.get(i));
                }
            }
        }
    }
}
