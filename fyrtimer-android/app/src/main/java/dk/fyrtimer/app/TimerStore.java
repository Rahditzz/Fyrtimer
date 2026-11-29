package dk.fyrtimer.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Al appens tilstand gemmes i SharedPreferences, så den overlever genstart. */
final class TimerStore {

    private static final String FILE = "fyrtimer";
    private static final int MAX_EVENTS = 20;

    private TimerStore() {
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static String user(Context context) {
        return prefs(context).getString("user", "");
    }

    static String password(Context context) {
        String stored = prefs(context).getString("password", "");
        if (stored == null || stored.isEmpty()) {
            return "";
        }
        if (!Secret.isEncrypted(stored)) {
            // Klartekst fra en tidligere version: gem den krypteret med det samme.
            String encrypted = Secret.encrypt(stored);
            if (encrypted != null && !encrypted.isEmpty()) {
                prefs(context).edit().putString("password", encrypted).apply();
            }
            return stored;
        }
        String plain = Secret.decrypt(stored);
        // Er noeglen vaek (fx efter gendannelse til en ny telefon), maa der logges ind igen.
        return plain == null ? "" : plain;
    }

    static boolean configured(Context context) {
        return !user(context).trim().isEmpty();
    }

    static void setCredentials(Context context, String user, String password) {
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putString("user", user == null ? "" : user.trim());
        if (password != null && !password.isEmpty()) {
            String encrypted = Secret.encrypt(password);
            editor.putString("password", encrypted == null ? password : encrypted);
        }
        editor.apply();
    }

    /** Glemmer loginoplysningerne, fx naar telefonen skal bruges af en anden. */
    static void clearCredentials(Context context) {
        prefs(context).edit().remove("user").remove("password").apply();
    }

    static long stopAt(Context context) {
        return prefs(context).getLong("stop_at", 0L);
    }

    static String lastError(Context context) {
        String value = prefs(context).getString("last_error", "");
        return value == null || value.isEmpty() ? null : value;
    }

    static void saveTimer(Context context, long startedAt, long stopAt, int minutes) {
        prefs(context).edit()
                .putLong("started_at", startedAt)
                .putLong("stop_at", stopAt)
                .putInt("minutes", minutes)
                .putBoolean("force_mode", false)
                .putBoolean("manual", false)
                .putString("last_error", "")
                .apply();
    }

    /** Tændt manuelt: fyret kører, indtil det bliver slukket i hånden. */
    static boolean manual(Context context) {
        return prefs(context).getBoolean("manual", false);
    }

    static void setManual(Context context, boolean manual) {
        prefs(context).edit().putBoolean("manual", manual).apply();
    }

    /** Tving-tilstand: differens under er sat op og skal sættes tilbage bagefter. */
    static void saveForce(Context context, long startedAt, long stopAt, int minutes,
                          String original, String forced) {
        prefs(context).edit()
                .putLong("started_at", startedAt)
                .putLong("stop_at", stopAt)
                .putInt("minutes", minutes)
                .putBoolean("force_mode", true)
                .putBoolean("manual", false)
                .putString("force_original", original == null ? "" : original)
                .putString("force_value", forced == null ? "" : forced)
                .putString("last_error", "")
                .apply();
    }

    /**
     * Sidst sete differens under. Bruges hvis fyret staar paa 0, fordi en
     * afbrudt tving-tilstand efterlod den forkerte vaerdi.
     */
    static String knownDiff(Context context) {
        return prefs(context).getString("known_diff", "");
    }

    static void setKnownDiff(Context context, String value) {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        prefs(context).edit().putString("known_diff", value.trim()).apply();
    }

    static boolean forceMode(Context context) {
        return prefs(context).getBoolean("force_mode", false);
    }

    static String forceOriginal(Context context) {
        return prefs(context).getString("force_original", "");
    }

    static String forceValue(Context context) {
        return prefs(context).getString("force_value", "");
    }

    static void clearTimer(Context context) {
        prefs(context).edit()
                .putLong("started_at", 0L)
                .putLong("stop_at", 0L)
                .putInt("minutes", 0)
                .putBoolean("force_mode", false)
                .putBoolean("manual", false)
                .putString("force_original", "")
                .putString("force_value", "")
                .putString("last_error", "")
                .apply();
    }

    static void setLastError(Context context, String message) {
        prefs(context).edit().putString("last_error", message == null ? "" : message).apply();
    }

    // -- bekraeftelse af taend og sluk -------------------------------------- //

    static void setPendingCheck(Context context, String kind, long atMillis) {
        prefs(context).edit()
                .putString("check_kind", kind == null ? "" : kind)
                .putLong("check_at", atMillis)
                .apply();
    }

    static String pendingCheckKind(Context context) {
        return prefs(context).getString("check_kind", "");
    }

    static long pendingCheckAt(Context context) {
        return prefs(context).getLong("check_at", 0L);
    }

    static void clearPendingCheck(Context context) {
        prefs(context).edit().putString("check_kind", "").putLong("check_at", 0L).apply();
    }

    // -- baggrundsovervaagning --------------------------------------------- //

    static boolean watchEnabled(Context context) {
        return prefs(context).getBoolean("watch_on", true);
    }

    static int watchMinutes(Context context) {
        return prefs(context).getInt("watch_minutes", 10);
    }

    static void setWatchSettings(Context context, boolean enabled, int minutes) {
        prefs(context).edit()
                .putBoolean("watch_on", enabled)
                .putInt("watch_minutes", minutes)
                .apply();
    }

    // -- styringstype ------------------------------------------------------- //

    /** "v7" eller "v10" - afgoer hvilke menunumre appen henviser til. */
    static String controllerType(Context context) {
        return prefs(context).getString("controller_type", "v7");
    }

    static void setControllerType(Context context, String type) {
        prefs(context).edit().putString("controller_type", type == null ? "v7" : type).apply();
    }

    // -- besked med kedeltemperaturen --------------------------------------- //

    static boolean tempNoticeOn(Context context) {
        SharedPreferences prefs = prefs(context);
        // "lock_screen" hed indstillingen, foer beskeden blev en almindelig besked.
        return prefs.contains("temp_notice")
                ? prefs.getBoolean("temp_notice", true)
                : prefs.getBoolean("lock_screen", true);
    }

    static void setTempNoticeOn(Context context, boolean on) {
        prefs(context).edit().putBoolean("temp_notice", on).remove("lock_screen").apply();
    }

    static String lastState(Context context) {
        return prefs(context).getString("last_state", "");
    }

    static boolean lastRunningKnown(Context context) {
        return prefs(context).getBoolean("last_running_known", false);
    }

    static boolean lastRunning(Context context) {
        return prefs(context).getBoolean("last_running", false);
    }

    static void setLastState(Context context, String code, boolean running) {
        prefs(context).edit()
                .putString("last_state", code == null ? "" : code)
                .putBoolean("last_running", running)
                .putBoolean("last_running_known", true)
                .apply();
    }

    static String alertedState(Context context) {
        return prefs(context).getString("alerted_state", "");
    }

    static void setAlertedState(Context context, String code) {
        prefs(context).edit().putString("alerted_state", code == null ? "" : code).apply();
    }

    // -- temperatur-alarm -------------------------------------------------- //

    static boolean tempAlarm(Context context) {
        return prefs(context).getBoolean("temp_alarm", false);
    }

    static int tempThreshold(Context context) {
        return prefs(context).getInt("temp_threshold", 55);
    }

    static int tempCheckMinutes(Context context) {
        return prefs(context).getInt("temp_check_minutes", 15);
    }

    static void setTempAlarmSettings(Context context, boolean enabled, int threshold, int minutes) {
        prefs(context).edit()
                .putBoolean("temp_alarm", enabled)
                .putInt("temp_threshold", threshold)
                .putInt("temp_check_minutes", minutes)
                .putBoolean("temp_alarm_armed", true)
                .remove("temp_ringing")
                .remove("temp_snooze_until")
                .apply();
    }

    static boolean tempAlarmArmed(Context context) {
        return prefs(context).getBoolean("temp_alarm_armed", true);
    }

    static void setTempAlarmArmed(Context context, boolean armed) {
        prefs(context).edit().putBoolean("temp_alarm_armed", armed).apply();
    }

    /** Sand mens alarmen ringer - den bliver ved, til den afvises eller snoozes. */
    static boolean tempRinging(Context context) {
        return prefs(context).getBoolean("temp_ringing", false);
    }

    static void setTempRinging(Context context, boolean ringing) {
        prefs(context).edit().putBoolean("temp_ringing", ringing).apply();
    }

    /** Tidspunkt (ms) hvor en snoozet alarm ringer igen, eller 0. */
    static long snoozeUntil(Context context) {
        return prefs(context).getLong("temp_snooze_until", 0L);
    }

    static void setSnoozeUntil(Context context, long atMillis) {
        prefs(context).edit().putLong("temp_snooze_until", atMillis).apply();
    }

    static void clearSnooze(Context context) {
        prefs(context).edit().remove("temp_snooze_until").apply();
    }

    // -- braendefyr --------------------------------------------------------- //

    static boolean woodOn(Context context) {
        return prefs(context).getBoolean("wood_on", false);
    }

    static void setWoodOn(Context context, boolean on) {
        prefs(context).edit().putBoolean("wood_on", on).apply();
    }

    static boolean woodNotifyOn(Context context) {
        return prefs(context).getBoolean("wood_notify", true);
    }

    static void setWoodNotifyOn(Context context, boolean on) {
        prefs(context).edit().putBoolean("wood_notify", on).apply();
    }

    static String woodLatitudeText(Context context) {
        return prefs(context).getString("wood_lat", "");
    }

    static String woodLongitudeText(Context context) {
        return prefs(context).getString("wood_lon", "");
    }

    static double woodLatitude(Context context) {
        return coordinate(woodLatitudeText(context));
    }

    static double woodLongitude(Context context) {
        return coordinate(woodLongitudeText(context));
    }

    static void setWoodPosition(Context context, String latitude, String longitude) {
        prefs(context).edit()
                .putString("wood_lat", latitude == null ? "" : latitude.trim())
                .putString("wood_lon", longitude == null ? "" : longitude.trim())
                .apply();
    }

    private static double coordinate(String text) {
        if (text == null || text.trim().isEmpty()) {
            return Double.NaN;
        }
        try {
            return Double.parseDouble(text.trim().replace(",", "."));
        } catch (NumberFormatException exc) {
            return Double.NaN;
        }
    }

    /** Den usynlige historik bag estimatet, som "tid:temperatur" i tiendedele. */
    static String woodSamples(Context context) {
        String value = prefs(context).getString("wood_samples", "");
        return value == null ? "" : value;
    }

    static void setWoodSamples(Context context, String samples) {
        prefs(context).edit().putString("wood_samples", samples == null ? "" : samples).apply();
    }

    static String woodWeather(Context context) {
        String value = prefs(context).getString("wood_weather", "");
        return value == null ? "" : value;
    }

    static void setWoodWeather(Context context, String weather) {
        prefs(context).edit().putString("wood_weather", weather == null ? "" : weather).apply();
    }

    static String woodEstimate(Context context) {
        String value = prefs(context).getString("wood_estimate", "");
        return value == null ? "" : value;
    }

    static void setWoodEstimate(Context context, String estimate) {
        prefs(context).edit().putString("wood_estimate", estimate == null ? "" : estimate).apply();
    }

    static JSONObject woodEstimateJson(Context context) {
        try {
            return new JSONObject(woodEstimate(context));
        } catch (JSONException exc) {
            return new JSONObject();
        }
    }

    /** Sand naar der er sendt en besked for den optaending der er i gang. */
    static boolean woodNotified(Context context) {
        return prefs(context).getBoolean("wood_notified", false);
    }

    static double woodNotifiedTemp(Context context) {
        return prefs(context).getFloat("wood_notified_temp", 0f);
    }

    static void setWoodNotified(Context context, boolean notified, double boilerTemp) {
        prefs(context).edit()
                .putBoolean("wood_notified", notified)
                .putFloat("wood_notified_temp", (float) boilerTemp)
                .apply();
    }

    /**
     * Hvor lang tid de seneste optændinger varede, i minutter. Tiden måles fra
     * temperaturen krydser op over tom-temperaturen, til den er under den igen.
     */
    static double woodDuration(Context context) {
        List<double[]> burns = burns(context);
        if (burns.isEmpty()) {
            return Double.NaN;
        }
        double sum = 0;
        double weight = 0;
        for (int i = 0; i < burns.size(); i++) {
            // De nyeste optændinger vejer tungest.
            double w = burns.size() - i;
            sum += burns.get(i)[0] * w;
            weight += w;
        }
        return sum / weight;
    }

    /** Gennemsnittet af de toppe, optændingerne nåede, så et halvt fyld kan ses. */
    static double woodDurationPeak(Context context) {
        List<double[]> burns = burns(context);
        double sum = 0;
        double weight = 0;
        for (int i = 0; i < burns.size(); i++) {
            double peak = burns.get(i)[1];
            if (peak < 30 || peak > 110) {
                continue;
            }
            double w = burns.size() - i;
            sum += peak * w;
            weight += w;
        }
        return weight == 0 ? Double.NaN : sum / weight;
    }

    /** Varighed og top for de seneste optændinger, nyeste først. */
    private static List<double[]> burns(Context context) {
        List<double[]> out = new ArrayList<>();
        String raw = prefs(context).getString("wood_burns", "");
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (String part : raw.split(",")) {
            if (out.size() >= 5) {
                break;
            }
            String text = part.trim();
            if (text.isEmpty()) {
                continue;
            }
            int colon = text.indexOf(':');
            try {
                int minutes = Integer.parseInt(colon > 0
                        ? text.substring(0, colon) : text);
                if (minutes < 20 || minutes > 24 * 60) {
                    continue;
                }
                int peak = colon > 0 ? Integer.parseInt(text.substring(colon + 1)) : 0;
                out.add(new double[]{minutes, peak});
            } catch (NumberFormatException ignored) {
                // Et ødelagt tal må ikke blokere resten.
            }
        }
        return out;
    }

    /** Gemmer varigheden af en optænding og beholder de fem seneste. */
    static void addWoodDuration(Context context, int minutes, int peak) {
        StringBuilder text = new StringBuilder();
        text.append(Math.max(20, Math.min(24 * 60, minutes)));
        if (peak >= 30 && peak <= 110) {
            text.append(':').append(peak);
        }
        int kept = 1;
        for (double[] burn : burns(context)) {
            if (kept >= 5) {
                break;
            }
            text.append(',').append((int) burn[0]);
            if (burn[1] >= 30) {
                text.append(':').append((int) burn[1]);
            }
            kept++;
        }
        prefs(context).edit().putString("wood_burns", text.toString()).apply();
    }

    /** Hvornår StokerClouds døgn sidst blev hentet som historik. */
    static long woodSeededAt(Context context) {
        return prefs(context).getLong("wood_seeded", 0L);
    }

    static void setWoodSeededAt(Context context, long at) {
        prefs(context).edit().putLong("wood_seeded", at).apply();
    }

    /** Den optænding hvis varighed sidst blev gemt, så den ikke tælles to gange. */
    static long woodLastBurn(Context context) {
        return prefs(context).getLong("wood_last_burn", 0L);
    }

    static void setWoodLastBurn(Context context, long at) {
        prefs(context).edit().putLong("wood_last_burn", at).apply();
    }
    /**
     * Temperaturen hvor brændefyret regnes for tomt. Den sætter du selv i
     * appen; 60 grader er udgangspunktet.
     */
    static int woodEmptyTemp(Context context) {
        int value = prefs(context).getInt("wood_empty", 0);
        return value >= 20 && value <= 95 ? value : 60;
    }

    static void setWoodEmptyTemp(Context context, int value) {
        prefs(context).edit()
                .putInt("wood_empty", Math.max(20, Math.min(95, value)))
                .apply();
    }

    /** Slår funktionen fra og smider historikken væk, men beholder positionen. */
    static void clearWood(Context context) {
        prefs(context).edit()
                .putBoolean("wood_on", false)
                .remove("wood_samples")
                .remove("wood_estimate")
                .remove("wood_weather")
                .remove("wood_notified")
                .remove("wood_burns")
                .remove("wood_last_burn")
                .remove("wood_notified_temp")
                .apply();
    }

    static void addEvent(Context context, String message) {
        JSONArray previous = events(context);
        try {
            JSONObject item = new JSONObject();
            item.put("at", System.currentTimeMillis() / 1000L);
            item.put("message", message);
            JSONArray next = new JSONArray();
            next.put(item);
            for (int i = 0; i < previous.length() && next.length() < MAX_EVENTS; i++) {
                next.put(previous.opt(i));
            }
            prefs(context).edit().putString("events", next.toString()).apply();
        } catch (JSONException ignored) {
            // Loggen er kosmetisk - den må ikke blokere handlinger.
        }
    }

    static JSONArray events(Context context) {
        try {
            return new JSONArray(prefs(context).getString("events", "[]"));
        } catch (JSONException exc) {
            return new JSONArray();
        }
    }

    /** Timer-objekt i samme form som web-versionens API. */
    static JSONObject timerJson(Context context) {
        JSONObject out = new JSONObject();
        long stopAt = stopAt(context);
        try {
            out.put("active", stopAt > 0);
            out.put("stop_at", stopAt > 0 ? stopAt / 1000L : JSONObject.NULL);
            out.put("seconds_left", stopAt > 0
                    ? Math.max(0L, (stopAt - System.currentTimeMillis()) / 1000L) : 0);
            out.put("minutes", prefs(context).getInt("minutes", 0));
            out.put("started_at", prefs(context).getLong("started_at", 0L) / 1000L);
            out.put("mode", forceMode(context) ? "force" : "timer");
            out.put("manual", manual(context));
            out.put("diff_value", forceValue(context));
            out.put("diff_original", forceOriginal(context));
            String error = lastError(context);
            out.put("last_error", error == null ? JSONObject.NULL : error);
            out.put("events", events(context));
        } catch (JSONException ignored) {
            // Kan ikke ske med disse typer.
        }
        return out;
    }
}
