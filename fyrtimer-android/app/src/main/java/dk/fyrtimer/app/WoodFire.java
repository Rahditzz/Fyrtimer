package dk.fyrtimer.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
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
    /** Hældningen til visning regnes over de sidste par timer. */
    private static final int TREND_MINUTES = 120;
    private static final long KEEP_SECONDS = 24L * 3600L;
    private static final int MAX_MINUTES = 24 * 60;
    /**
     * Et brændefyr svinger typisk flere grader frem og tilbage, mens et
     * pillefyr holder temperaturen jævnt. Grænsen er det gennemsnitlige
     * udsving omkring en ret linje gennem den sidste time; under den regnes
     * der slet ikke på fyrets tid. Linjen er vigtig, fordi et koldt pillefyr
     * kan stige mange grader i timen uden at svinge synderligt.
     */
    private static final double SWING_LIMIT = 1.0;

    private WoodFire() {
    }

    /** Gemmer en måling og regner et nyt estimat. */
    static JSONObject sample(Context context, double boilerTemp, double wanted,
                             boolean allowNetwork) {
        if (!Double.isNaN(wanted)) {
            TimerStore.setWoodWanted(context, wanted);
        }
        long now = System.currentTimeMillis() / 1000L;
        Samples samples = Samples.load(context);
        samples.add(now, boilerTemp);
        samples.prune(now - KEEP_SECONDS);
        samples.save(context);

        JSONObject weather = null;
        try {
            weather = Weather.get(context, allowNetwork);
        } catch (Exception ignored) {
            // Uden vejr regnes der på den målte hældning alene.
        }

        JSONObject estimate = estimate(context, samples, weather);
        try {
            estimate.put("updated", now);
        } catch (JSONException ignored) {
            // Kan ikke ske med disse typer.
        }
        TimerStore.setWoodEstimate(context, estimate.toString());
        if (TimerStore.woodNotifyOn(context)) {
            maybeNotify(context, estimate, boilerTemp);
        }
        return estimate;
    }

    private static JSONObject estimate(Context context, Samples samples, JSONObject weather) {
        JSONObject out = new JSONObject();
        int threshold = target(context);
        boolean pelletTarget = threshold != TimerStore.tempThreshold(context);
        long now = System.currentTimeMillis() / 1000L;
        try {
            out.put("threshold", threshold);
            out.put("pellet", pelletTarget);
            List<Long> times = new ArrayList<>();
            List<Double> values = new ArrayList<>();
            samples.copySince(now - FIT_MINUTES * 60L, times, values);
            if (times.size() < 6
                    || times.get(times.size() - 1) - times.get(0) < 40 * 60L) {
                return reason(out, "nodata");
            }

            double[] smooth = smooth(times, values, SMOOTH_MINUTES);
            double current = smooth[smooth.length - 1];
            double trend = trendPerMinute(times, smooth, now - TREND_MINUTES * 60L);
            double amplitude = swing(times, values);

            out.put("now", round(current, 1));
            out.put("trend", round(trend * 60.0, 1));
            out.put("amp", round(Math.max(0, amplitude), 1));
            out.put("samples", times.size());

            if (amplitude >= 0 && amplitude < SWING_LIMIT) {
                // Et pillefyr eller et køligt fyr svinger kun lidt - så er der
                // ikke noget brændefyr at regne tiden på.
                return reason(out, "pellet");
            }
            if (current <= threshold) {
                return reason(out, "below");
            }

            double outdoor = weather == null ? Double.NaN : weather.optDouble("out", Double.NaN);
            double wind = weather == null ? Double.NaN : weather.optDouble("wind", Double.NaN);
            if (!Double.isNaN(outdoor)) {
                out.put("out", round(outdoor, 1));
            }
            if (!Double.isNaN(wind)) {
                out.put("wind", round(wind, 1));
            }
            JSONArray forecast = weather == null ? null : weather.optJSONArray("fc");

            // Haeldningen fittes paa de raa maalinger fra den nyeste top og frem,
            // saa svingningerne ikke traekker den, og varmetabet korrigeres for
            // hvor meget kedlen er varmere end udeluften og for vinden.
            double[] raw = rawTrend(times, values);
            double factor = windFactor(wind);
            boolean hasWeather = !Double.isNaN(outdoor) && !Double.isNaN(wind);
            out.put("measured", raw != null);

            // En frisk hældning fra denne optænding er bedst. Er den ikke
            // færdig endnu, bruges den koefficient appen lærte ved den
            // forrige optænding - så der også er et estimat, lige når der
            // er fyldt på, og temperaturen igen er på vej mod de 80 grader.
            double fresh = raw == null || !hasWeather
                    ? Double.NaN : -raw[0] / ((raw[1] - outdoor) * factor);
            if (!Double.isNaN(fresh) && fresh > 0.0002 && fresh < 0.05 && raw[0] < -0.02) {
                TimerStore.setWoodLearning(context, fresh, raw[0]);
            } else {
                fresh = Double.NaN;
            }
            double coefficient = !Double.isNaN(fresh)
                    ? fresh : (hasWeather ? TimerStore.woodCoefficient(context) : Double.NaN);
            // Lige efter påfyldning stiger temperaturen igen, og sa halter det
            // glidende gennemsnit bagefter. Derfor bruges den nyeste måling, sa
            // estimatet tæller fra den temperatur, fyret faktisk står på.
            boolean rising = trendPerMinute(times, smooth, now - 25 * 60L) > 0;
            double minutes;
            if (!Double.isNaN(coefficient) && coefficient > 0.0002 && coefficient < 0.05) {
                double start = rising
                        ? Math.max(current, values.get(values.size() - 1)) : current;
                if (!rising && trend < -0.02) {
                    // Det glidende gennemsnit halter et kvarters tid; det indhentes,
                    // saa fremskrivningen starter paa det rigtige niveau.
                    start = outdoor + (current - outdoor)
                            * Math.exp(-coefficient * factor * (SMOOTH_MINUTES / 2.0));
                }
                minutes = project(now, start, threshold, coefficient, outdoor, wind, forecast);
            } else {
                // Uden vejr bruges den målte hældning, fra denne optænding eller
                // den foregående, så estimatet også findes ved optænding.
                double drop = raw != null ? -raw[0] : -TimerStore.woodSlope(context);
                if (Double.isNaN(drop) || drop <= 0.02) {
                    drop = -trend;
                }
                if (Double.isNaN(drop) || drop <= 0.02) {
                    return reason(out, "learning");
                }
                double start = rising
                        ? Math.max(current, values.get(values.size() - 1)) : current;
                minutes = (start - threshold) / drop;
            }
            if (Double.isNaN(minutes) || minutes <= 0) {
                return reason(out, "learning");
            }
            if (minutes > MAX_MINUTES) {
                return reason(out, "far");
            }

            long span = times.get(times.size() - 1) - times.get(0);
            out.put("ok", true);
            out.put("min", Math.round(minutes));
            out.put("clock", now + Math.round(minutes) * 60L);
            out.put("conf", span >= 120 * 60L && amplitude < 4 ? "sikkert"
                    : span >= 70 * 60L ? "forel\u00f8bigt" : "meget forel\u00f8bigt");
            return out;
        } catch (JSONException exc) {
            return reason(out, "nodata");
        }
    }

    /**
     * Temperaturen hvor pillefyret overtager: fyrets setpunkt minus differens
     * under. Pillefyret er backup og starter først, når brændefyret er brændt
     * ud, så det er den reelle deadline for at lægge mere brænde på. Kan
     * tallene ikke læses, bruges temperaturalarmens grænse.
     */
    private static int target(Context context) {
        int diff = TimerStore.woodDiffUnder(context);
        double wanted = TimerStore.woodWanted(context);
        if (diff > 0 && !Double.isNaN(wanted)) {
            int value = (int) Math.round(wanted - diff);
            if (value >= 20 && value <= 90) {
                return value;
            }
        }
        return TimerStore.tempThreshold(context);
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
     * Hvor meget temperaturen svinger frem og tilbage omkring en ret linje
     * gennem den sidste time - altså uden at en jævn opvarmning tæller med.
     * Det er forskellen på et brændefyr og et pillefyr, der varmer jævnt op.
     * Returnerer -1, hvis der ikke er målinger nok.
     */
    private static double swing(List<Long> times, List<Double> values) {
        long since = times.get(times.size() - 1) - 60 * 60L;
        int first = 0;
        while (first < times.size() - 6 && times.get(first) < since) {
            first++;
        }
        int count = times.size() - first;
        if (count < 6) {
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
     * Hældning (°C pr. minut) og middeltemperatur ud fra de rå målinger, fra
     * den nyeste top og frem. Så tæller en optænding midt i historikken ikke
     * med i faldet, og svingningerne udligner hinanden over hele forløbet.
     * Returnerer null, hvis der ikke er mindst en halv time efter toppen.
     */
    private static double[] rawTrend(List<Long> times, List<Double> values) {
        int peak = 0;
        for (int i = 1; i < values.size(); i++) {
            if (values.get(i) >= values.get(peak)) {
                peak = i;
            }
        }
        int count = values.size() - peak;
        if (count < 4 || times.get(times.size() - 1) - times.get(peak) < 30 * 60L) {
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
            }
            return;
        }
        // Beskeden kræver en målt optænding, så den ikke kommer på et
        // tilfældigt gæt lige efter, der er fyldt på.
        if (!ok || !estimate.optBoolean("measured", false)
                || Double.isNaN(minutes) || minutes > 30) {
            return;
        }
        int left = (int) Math.max(1, Math.round(minutes));
        String tail = estimate.optBoolean("pellet", false)
                ? " S\u00e5 overtager pillefyret ved " + estimate.optInt("threshold", 0) + " \u00b0C."
                : "";
        Notify.showWood(context, "Br\u00e6ndet er snart brugt",
                "Efter beregningen er br\u00e6ndet brugt om ca. " + left + " min (kl. "
                        + clock(estimate.optLong("clock", 0L))
                        + "). L\u00e6g mere p\u00e5, hvis fyret skal blive ved." + tail);
        TimerStore.setWoodNotified(context, true, boilerTemp);
        TimerStore.addEvent(context, "Br\u00e6ndefyr: ca. " + left + " min tilbage");
    }

    private static String clock(long atSeconds) {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(atSeconds * 1000L));
    }

    /**
     * Skal der tjekkes hvert 5. minut? Det gør der, så længe brændefyret
     * brænder (og mens historikken lige skal bygges op). Et pillefyr tjekkes
     * sjældnere, fordi der ikke regnes på det.
     */
    static boolean falling(Context context) {
        JSONObject estimate = TimerStore.woodEstimateJson(context);
        if (estimate.optBoolean("ok", false)) {
            return true;
        }
        return !"pellet".equals(estimate.optString("reason", ""));
    }

    static void reschedule(Context context) {
        AlarmScheduler.cancelWood(context);
        if (!TimerStore.woodOn(context) || !TimerStore.configured(context)) {
            return;
        }
        long minutes = falling(context) ? 5 : 10;
        AlarmScheduler.scheduleWood(context, System.currentTimeMillis() + minutes * 60000L);
    }

    /** Tjek med det samme, når funktionen lige er slået til. */
    static void scheduleNow(Context context) {
        AlarmScheduler.cancelWood(context);
        if (TimerStore.woodOn(context) && TimerStore.configured(context)) {
            AlarmScheduler.scheduleWood(context, System.currentTimeMillis() + 5000L);
        }
    }

    static void clearAll(Context context) {
        AlarmScheduler.cancelWood(context);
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
            TimerStore.setWoodSamples(context, text.toString());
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
