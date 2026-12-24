package dk.fyrtimer.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Calendar;
import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;


/** Al appens tilstand gemmes i SharedPreferences, så den overlever genstart. */
final class TimerStore {

    private static final String FILE = "fyrtimer";
    /** Nøgler der aldrig må med i en backup, eller skrives fra en. */
    private static final java.util.Set<String> BACKUP_HEMMELIGHEDER =
            new java.util.HashSet<>(java.util.Arrays.asList("user", "password", "github_token"));

    private static final int MAX_EVENTS = 20;

    private TimerStore() {
    }

    /**
     * Skriver med det samme i stedet for i baggrunden. De tjek, der kører uden
     * appen åben, lever kun i nogle sekunder - når processen lukkes, kan en
     * asynkron skrivning gå tabt, og så forsvinder historikken for estimatet.
     */
    private static void saveNow(SharedPreferences.Editor editor) {
        //noinspection ResultOfMethodCallIgnored
        editor.commit();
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

    /**
     * Glemmer loginoplysningerne, fx naar telefonen skal bruges af en anden.
     * GitHub-tokenet til log-upload glemmes med, saa der ikke bliver en
     * skriveadgang tilbage i appen.
     */
    static void clearCredentials(Context context) {
        prefs(context).edit().remove("user").remove("password")
                .remove("github_token").apply();
    }

    /** GitHub-token til log-upload. Tomt, hvis der ikke er sat noget op. */
    static String githubToken(Context context) {
        String stored = prefs(context).getString("github_token", "");
        if (stored == null || stored.isEmpty()) {
            return "";
        }
        String plain = Secret.decrypt(stored);
        return plain == null ? "" : plain;
    }

    /** Gemmer tokenet krypteret. Returnerer false, hvis telefonen ikke kan. */
    static boolean setGitHubToken(Context context, String token) {
        String encrypted = Secret.encrypt(token);
        if (encrypted == null || encrypted.isEmpty()) {
            return false;
        }
        prefs(context).edit().putString("github_token", encrypted).apply();
        return true;
    }

    static long logSentAt(Context context) {
        return prefs(context).getLong("log_sent_at", 0L);
    }

    static int logSentLines(Context context) {
        return prefs(context).getInt("log_sent_lines", 0);
    }

    static void setLogSent(Context context, long at, int lines) {
        prefs(context).edit().putLong("log_sent_at", at)
                .putInt("log_sent_lines", lines).apply();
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

    /**
     * 6.18: tidspunktet, hvor tvangskoerslen af den eksterne snegl standser af
     * sig selv (millisekunder). 0 = ingen tvangskoersel. Felterne er undtaget i
     * SettingsLog med forstavelsen "auger_force_".
     */
    static long augerForceUntil(Context context) {
        return prefs(context).getLong("auger_force_until", 0L);
    }

    /** Antal sekunder, den koerende tvangskoersel blev sat til. */
    static int augerForceSeconds(Context context) {
        return prefs(context).getInt("auger_force_seconds", 0);
    }

    static void saveAugerForce(Context context, long until, int seconds) {
        prefs(context).edit()
                .putLong("auger_force_until", until)
                .putInt("auger_force_seconds", seconds)
                .apply();
    }

    static void clearAugerForce(Context context) {
        prefs(context).edit()
                .remove("auger_force_until")
                .remove("auger_force_seconds")
                .apply();
    }

    /**
     * 6.19: antal minutter, som knappen i Manuel styring sidst satte
     * tvangskoerslen af den eksterne snegl til. 1-15, standard 15 (samme
     * graense som NBE anbefaler). Noeglen er undtaget i SettingsLog med
     * forstavelsen "auger_force_"; aendringen skrives i stedet i loggen som
     * "snegl;minutter", naar den gemmes.
     */
    static int augerMinutes(Context context) {
        int minutes = prefs(context).getInt("auger_force_minutes", 15);
        return minutes >= 1 && minutes <= 15 ? minutes : 15;
    }

    static void saveAugerMinutes(Context context, int minutes) {
        int value = Math.max(1, Math.min(15, minutes));
        prefs(context).edit().putInt("auger_force_minutes", value).apply();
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

    /**
     * Differens over setpunkt, som den står i fyrets indstillinger. Den kom
     * ikke med i driftsdataene (der stod `over=null`), så den læses fra menuen
     * og huskes her.
     */
    static String knownDiffOver(Context context) {
        String value = prefs(context).getString("known_diff_over", "");
        return value == null ? "" : value;
    }

    static void setKnownDiffOver(Context context, String value) {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        prefs(context).edit()
                .putString("known_diff_over", value.trim())
                .putLong("known_diff_over_at", System.currentTimeMillis() / 1000L)
                .apply();
    }

    /** Hvornår differens over sidst blev læst, i sekunder. */
    static long knownDiffOverAt(Context context) {
        return prefs(context).getLong("known_diff_over_at", 0L);
    }

    /** Marker, at der er forsøgt læst, også når svaret udebliver. */
    static void markDiffOverRead(Context context) {
        prefs(context).edit()
                .putLong("known_diff_over_at", System.currentTimeMillis() / 1000L)
                .apply();
    }

    /**
     * Optændinger, der er slettet i hånden. Uden dem ville historikken lære
     * den samme fyring igen ved næste tjek.
     */
    static boolean ignoredBurn(Context context, long at) {
        String raw = prefs(context).getString("wood_ignored", "");
        if (raw == null || raw.isEmpty() || at <= 0) {
            return false;
        }
        for (String part : raw.split(";")) {
            try {
                if (Long.parseLong(part.trim()) == at) {
                    return true;
                }
            } catch (NumberFormatException ignored) {
                // Spring et ødelagt tal over.
            }
        }
        return false;
    }

    static void addIgnoredBurn(Context context, long at) {
        if (at <= 0 || ignoredBurn(context, at)) {
            return;
        }
        String raw = prefs(context).getString("wood_ignored", "");
        String next = at + (raw == null || raw.isEmpty() ? "" : ";" + raw);
        if (next.length() > 400) {
            next = next.substring(0, next.lastIndexOf(';'));
        }
        prefs(context).edit().putString("wood_ignored", next).apply();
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

    /** Stille-tid: alarmen ringer ikke mellem to klokkeslæt (minutter efter midnat). */
    static boolean tempQuiet(Context context) {
        return prefs(context).getBoolean("temp_quiet", false);
    }

    static int tempQuietFrom(Context context) {
        return prefs(context).getInt("temp_quiet_from", 22 * 60);
    }

    static int tempQuietTo(Context context) {
        return prefs(context).getInt("temp_quiet_to", 7 * 60);
    }

    static void setTempQuietSettings(Context context, boolean on, int from, int to) {
        prefs(context).edit()
                .putBoolean("temp_quiet", on)
                .putInt("temp_quiet_from", from)
                .putInt("temp_quiet_to", to)
                .apply();
    }

    /**
     * 5.81: hvordan alarmen skal hoeres. «lyd» er lyd og vibration som foer;
     * «vibration» er lydloes, hvor telefonen vibrerer i stedet.
     */
    static String tempSound(Context context) {
        String mode = prefs(context).getString("temp_sound", "lyd");
        return "vibration".equals(mode) ? "vibration" : "lyd";
    }

    static void setTempSound(Context context, String mode) {
        prefs(context).edit()
                .putString("temp_sound", "vibration".equals(mode) ? "vibration" : "lyd")
                .apply();
    }

    /** Om der allerede er skrevet om dette dyk i stille-tiden. */
    static boolean tempQuietLogged(Context context) {
        return prefs(context).getBoolean("temp_quiet_logged", false);
    }

    static void setTempQuietLogged(Context context, boolean logged) {
        prefs(context).edit().putBoolean("temp_quiet_logged", logged).apply();
    }

    /** Temperaturen i den sidste stille besked, saa den ikke sendes hvert tjek. */
    static int tempQuietTemp(Context context) {
        return prefs(context).getInt("temp_quiet_temp", Integer.MIN_VALUE);
    }

    static long tempQuietAt(Context context) {
        return prefs(context).getLong("temp_quiet_at", 0L);
    }

    static void setTempQuietPosted(Context context, int temp) {
        prefs(context).edit()
                .putInt("temp_quiet_temp", temp)
                .putLong("temp_quiet_at", System.currentTimeMillis())
                .apply();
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

    // -- pillefyr: tid til naeste start ------------------------------------- //

    static String pelletSamples(Context context) {
        String value = prefs(context).getString("pellet_samples", "");
        return value == null ? "" : value;
    }

    static void setPelletSamples(Context context, String samples) {
        saveNow(prefs(context).edit().putString("pellet_samples", samples == null ? "" : samples));
    }

    static String pelletEstimate(Context context) {
        String value = prefs(context).getString("pellet_estimate", "");
        return value == null ? "" : value;
    }

    static void setPelletEstimate(Context context, String estimate) {
        saveNow(prefs(context).edit().putString("pellet_estimate", estimate == null ? "" : estimate));
    }

    static JSONObject pelletEstimateJson(Context context) {
        try {
            return new JSONObject(pelletEstimate(context));
        } catch (JSONException exc) {
            return new JSONObject();
        }
    }

    /** Effekten ved det forrige statuskald; -1 betyder at der ikke er målt endnu. */
    static double lastOutputKw(Context context) {
        return prefs(context).getFloat("last_output_kw", -1f);
    }

    static void setLastOutputKw(Context context, double kw) {
        prefs(context).edit().putFloat("last_output_kw", (float) kw).apply();
    }

    /** Pillefyrets tilstand ved forrige statuskald, saa skift kan skrives i loggen. */
    static String lastStateCode(Context context) {
        String value = prefs(context).getString("last_state_code", "");
        return value == null ? "" : value;
    }

    static void setLastStateCode(Context context, String code) {
        prefs(context).edit().putString("last_state_code", code == null ? "" : code).apply();
    }

    /** Tidspunkt (sekunder) da pillefyret gik i drift, eller 0. */
    static long driftAt(Context context) {
        return prefs(context).getLong("pellet_drift_at", 0L);
    }

    static void setDriftAt(Context context, long at) {
        prefs(context).edit().putLong("pellet_drift_at", at).apply();
    }

    /** Tidspunkt (sekunder) da pillefyret sidst blev bekræftet tændt, eller 0. */
    static long pelletRunAt(Context context) {
        return prefs(context).getLong("pellet_run_at", 0L);
    }

    static void setPelletRunAt(Context context, long at) {
        prefs(context).edit().putLong("pellet_run_at", at).apply();
    }

    /**
     * Foerste maaling hvor effekten var over graensen, eller 0. En start meldes
     * foerst, naar den holder ved den naeste maaling ogsaa.
     */
    static long pelletPendingAt(Context context) {
        return prefs(context).getLong("pellet_pending_at", 0L);
    }

    static void setPelletPendingAt(Context context, long at) {
        prefs(context).edit().putLong("pellet_pending_at", at).apply();
    }

    /** Pillebeholdningen da driften startede; -1 betyder ikke maalt. */
    static double driftLevel(Context context) {
        return prefs(context).getFloat("pellet_drift_level", -1f);
    }

    static void setDriftLevel(Context context, double level) {
        prefs(context).edit().putFloat("pellet_drift_level", (float) level).apply();
    }

    /** Forbruget sidste doegn da driften startede; -1 betyder ikke maalt. */
    static double driftUsed(Context context) {
        return prefs(context).getFloat("pellet_drift_used", -1f);
    }

    static void setDriftUsed(Context context, double used) {
        prefs(context).edit().putFloat("pellet_drift_used", (float) used).apply();
    }

    /** Sand naar der er skrevet en fejl om manglende forbrug i denne drift. */
    static boolean driftWarned(Context context) {
        return prefs(context).getBoolean("pellet_drift_warned", false);
    }

    static void setDriftWarned(Context context, boolean warned) {
        prefs(context).edit().putBoolean("pellet_drift_warned", warned).apply();
    }

    /** Den valgte alarmtone som URI; tom betyder systemets egen alarm. */
    static String alarmToneUri(Context context) {
        String value = prefs(context).getString("alarm_tone", "");
        return value == null ? "" : value;
    }

    static void setAlarmToneUri(Context context, String uri) {
        prefs(context).edit().putString("alarm_tone", uri == null ? "" : uri).apply();
    }

    /** Navnet paa den valgte alarmtone, saa det kan vises uden at aabne lyden. */
    static String alarmToneName(Context context) {
        String value = prefs(context).getString("alarm_tone_name", "");
        return value == null ? "" : value;
    }

    static void setAlarmToneName(Context context, String name) {
        prefs(context).edit().putString("alarm_tone_name", name == null ? "" : name).apply();
    }

    static boolean tempAlarmArmed(Context context) {
        return prefs(context).getBoolean("temp_alarm_armed", true);
    }

    static void setTempAlarmArmed(Context context, boolean armed) {
        prefs(context).edit().putBoolean("temp_alarm_armed", armed).apply();
    }

    /**
     * 5.85: foerste gang temperaturen blev set under graensen. Alarmen og
     * braendefyret venter, til den har ligget der i ti minutter, saa et
     * stroemsvigt paa fem minutter ikke bliver til en kold kedel.
     */
    static long tempBelowAt(Context context) {
        return prefs(context).getLong("temp_below_at", 0L);
    }

    static void setTempBelowAt(Context context, long atMillis) {
        prefs(context).edit().putLong("temp_below_at", atMillis).apply();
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

    /** Sidst loggen fik en linje om et brændefyr, der venter på pillefyret. */
    static long woodWaitAt(Context context) {
        return prefs(context).getLong("wood_wait_at", 0L);
    }

    static void setWoodWaitAt(Context context, long at) {
        prefs(context).edit().putLong("wood_wait_at", at).apply();
    }

    /**
     * 5.20: ankeret, naar det blev sat af stigningen alene - altsaa foer
     * temperaturen naaede tom-graensen. Bruges til at holde det fast, saa det
     * ikke vandrer med, naar det koldeste punkt glider ud af vinduet.
     */
    static long woodRiseAnchor(Context context) {
        return prefs(context).getLong("wood_rise_anchor", 0L);
    }

    static void setWoodRiseAnchor(Context context, long at) {
        prefs(context).edit().putLong("wood_rise_anchor", at).apply();
    }

    /**
     * 5.25: det anker, der er laast for den fyring, der er i gang. Ankeret
     * saettes ÉN gang pr. fyring, og det er i starten - 0 betyder, at der
     * ikke er noget anker at holde fast, og at den naeste optaending maa
     * saette et nyt.
     */
    static long woodAnchorBurn(Context context) {
        return prefs(context).getLong("wood_anchor_burn", 0L);
    }

    static void setWoodAnchorBurn(Context context, long at) {
        saveNow(prefs(context).edit().putLong("wood_anchor_burn", at));
    }

    /**
     * 5.71: hvilken fyring der allerede har faaet rettet et anker, der laa i
     * et fladt stykke. Rettelsen maa kun ske én gang pr. fyring.
     */
    static long woodFlatFix(Context context) {
        return prefs(context).getLong("wood_flat_fix", 0L);
    }

    static void setWoodFlatFix(Context context, long at) {
        saveNow(prefs(context).edit().putLong("wood_flat_fix", at));
    }

    /**
     * 5.27: det tal, der sidst blev vist som "braendet er brugt om", og den
     * fyring det hoerte til. Det bruges til at holde nedtaellingen monoton:
     * den maa falde, men ikke stige, saa laenge den samme fyring varer.
     */
    static long woodMinBurn(Context context) {
        return prefs(context).getLong("wood_min_burn", 0L);
    }

    static int woodMinValue(Context context) {
        return prefs(context).getInt("wood_min_value", 0);
    }

    /** 5.77: hvornaar tallet sidst blev vist. Et gammelt tal hoerer til en
     * fyring, der er slut, og maa ikke holde den naeste nede. */
    static long woodMinAt(Context context) {
        return prefs(context).getLong("wood_min_at", 0L);
    }

    /** 5.77: hvornaar laasen sidst blev sluppet. Kommer temperaturen op igen
     * lige efter, er det samme fyr og ikke en ny fyring. */
    static long woodEndAt(Context context) {
        return prefs(context).getLong("wood_end_at", 0L);
    }

    static void setWoodEndAt(Context context, long at) {
        saveNow(prefs(context).edit().putLong("wood_end_at", at));
    }

    static void setWoodMin(Context context, long burn, int minutes) {
        // 6.13: Tiden hoerer til det tidspunkt, tallet sidst blev aendret - ikke
        // til hvert tjek. Ellers ville «hele minutter siden» blive nul, naar
        // tjekkene kommer taettere end et minut, og klampen ville staa stille.
        int value = Math.max(0, minutes);
        SharedPreferences p = prefs(context);
        if (p.getLong("wood_min_burn", 0L) == burn
                && p.getInt("wood_min_value", 0) == value) {
            return;
        }
        saveNow(p.edit()
                .putLong("wood_min_burn", burn)
                .putInt("wood_min_value", value)
                .putLong("wood_min_at", System.currentTimeMillis() / 1000L));
    }

    /**
     * 5.84: sidste gang pillefyret drev kedlen. Mens pillen varmer, siger
     * temperaturen intet om braendet, saa optaendingen kan ikke ligge foer.
     */
    static long woodPelletAt(Context context) {
        return prefs(context).getLong("wood_pellet_at", 0L);
    }

    static void setWoodPelletAt(Context context, long at) {
        prefs(context).edit().putLong("wood_pellet_at", at).apply();
    }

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

    /**
     * Den usynlige historik bag estimatet, som "tid:temperatur" i tiendedele.
     *
     * Den ligger i sin egen fil og ikke i indstillingerne: historikken skrives
     * fra både appen og baggrundstjekket, og i indstillingerne kunne en skrivning
     * blive overskrevet af en ældre kopi, så målingerne forsvandt igen.
     */
    /**
     * 5.61: hele appens tilstand som JSON, så den kan flyttes til en ny telefon.
     *
     * Hemmelighederne bliver ikke med: de er krypteret med telefonens egen
     * nøgle og kan alligevel ikke læses på en anden telefon.
     * Hver værdi skrives med sin type ("s", "i", "l", "f", "b", "ss"), fordi
     * SharedPreferences læser med den type, der blev skrevet: et tal, der kom
     * tilbage som tekst, ville give en crash i en getLong langt fra fejlen.
     */
    static JSONObject exportPrefs(Context context) {
        JSONObject out = new JSONObject();
        for (java.util.Map.Entry<String, ?> entry : prefs(context).getAll().entrySet()) {
            String key = entry.getKey();
            if (BACKUP_HEMMELIGHEDER.contains(key)) {
                continue;
            }
            Object value = entry.getValue();
            try {
                JSONObject item = new JSONObject();
                if (value instanceof String) {
                    item.put("t", "s");
                    item.put("v", value);
                } else if (value instanceof Boolean) {
                    item.put("t", "b");
                    item.put("v", value);
                } else if (value instanceof Integer) {
                    item.put("t", "i");
                    item.put("v", value);
                } else if (value instanceof Long) {
                    item.put("t", "l");
                    item.put("v", value);
                } else if (value instanceof Float) {
                    item.put("t", "f");
                    item.put("v", value);
                } else if (value instanceof java.util.Set) {
                    JSONArray array = new JSONArray();
                    for (Object one : (java.util.Set<?>) value) {
                        array.put(String.valueOf(one));
                    }
                    item.put("t", "ss");
                    item.put("v", array);
                } else {
                    continue;
                }
                out.put(key, item);
            } catch (JSONException ignored) {
                // En enkelt nøgle, der ikke kan skrives, må ikke stoppe resten.
            }
        }
        return out;
    }

    /**
     * 5.61: skriver en fuld backup ind.
     *
     * Alt ryddes først - undtagen hemmelighederne - så en frisk installation
     * ikke blander sine egne tal ind i en gammel læring. commit() og ikke
     * apply(): værdierne skal være på plads, før appen regner videre i samme
     * sekund, og en baggrundstråd må ikke se halve data.
     */
    static int importPrefs(Context context, JSONObject data) {
        SharedPreferences store = prefs(context);
        SharedPreferences.Editor editor = store.edit();
        for (String key : new java.util.ArrayList<>(store.getAll().keySet())) {
            if (!BACKUP_HEMMELIGHEDER.contains(key)) {
                editor.remove(key);
            }
        }
        int count = 0;
        java.util.Iterator<String> keys = data == null
                ? java.util.Collections.<String>emptyIterator() : data.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (BACKUP_HEMMELIGHEDER.contains(key)) {
                // En fil, der alligevel indeholder dem, må ikke kunne skrive dem.
                continue;
            }
            JSONObject item = data.optJSONObject(key);
            if (item == null) {
                continue;
            }
            String type = item.optString("t", "");
            if ("s".equals(type)) {
                editor.putString(key, item.optString("v", ""));
            } else if ("b".equals(type)) {
                editor.putBoolean(key, item.optBoolean("v", false));
            } else if ("i".equals(type)) {
                editor.putInt(key, item.optInt("v", 0));
            } else if ("l".equals(type)) {
                editor.putLong(key, item.optLong("v", 0L));
            } else if ("f".equals(type)) {
                editor.putFloat(key, (float) item.optDouble("v", 0));
            } else if ("ss".equals(type)) {
                JSONArray array = item.optJSONArray("v");
                java.util.Set<String> set = new java.util.HashSet<>();
                if (array != null) {
                    for (int i = 0; i < array.length(); i++) {
                        set.add(array.optString(i, ""));
                    }
                }
                editor.putStringSet(key, set);
            } else {
                continue;
            }
            count++;
        }
        if (!editor.commit()) {
            return -1;
        }
        return count;
    }

    static String woodSamples(Context context) {
        File file = woodSamplesFile(context);
        if (file.exists()) {
            return readText(file);
        }
        // Historik fra en ældre version ligger stadig i indstillingerne.
        String value = prefs(context).getString("wood_samples", "");
        return value == null ? "" : value;
    }

    static void setWoodSamples(Context context, String samples) {
        writeText(woodSamplesFile(context), samples == null ? "" : samples);
    }

    private static File woodSamplesFile(Context context) {
        return new File(context.getFilesDir(), "wood-samples.txt");
    }

    private static final Object WOOD_FILE_LOCK = new Object();

    private static String readText(File file) {
        synchronized (WOOD_FILE_LOCK) {
            try (FileInputStream in = new FileInputStream(file)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                }
                return new String(out.toByteArray(), "UTF-8");
            } catch (Exception ignored) {
                return "";
            }
        }
    }

    /** Skrives til en midlertidig fil og flyttes på plads, så en halv fil ikke kan læses. */
    private static void writeText(File file, String text) {
        synchronized (WOOD_FILE_LOCK) {
            File temporary = new File(file.getParentFile(), file.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temporary)) {
                out.write(text.getBytes("UTF-8"));
                out.getFD().sync();
            } catch (Exception ignored) {
                return;
            }
            if (!temporary.renameTo(file)) {
                //noinspection ResultOfMethodCallIgnored
                temporary.delete();
            }
        }
    }

    static String woodWeather(Context context) {
        String value = prefs(context).getString("wood_weather", "");
        return value == null ? "" : value;
    }

    static void setWoodWeather(Context context, String weather) {
        saveNow(prefs(context).edit().putString("wood_weather", weather == null ? "" : weather));
    }

    /** 6.11: de gemte vejr-svar bag middel-vejret over en fyring. */
    static String woodWeatherHistory(Context context) {
        String value = prefs(context).getString("wood_weather_hist", "");
        return value == null ? "" : value;
    }

    static void setWoodWeatherHistory(Context context, String history) {
        saveNow(prefs(context).edit()
                .putString("wood_weather_hist", history == null ? "" : history));
    }

    static String woodEstimate(Context context) {
        String value = prefs(context).getString("wood_estimate", "");
        return value == null ? "" : value;
    }

    static void setWoodEstimate(Context context, String estimate) {
        saveNow(prefs(context).edit().putString("wood_estimate", estimate == null ? "" : estimate));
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
        saveNow(prefs(context).edit()
                .putBoolean("wood_notified", notified)
                .putFloat("wood_notified_temp", (float) boilerTemp));
    }

    /** Hvorn\u00e5r estimatet begyndte at ligge under en halv time, i sekunder. */
    static long woodNearSince(Context context) {
        return prefs(context).getLong("wood_near_since", 0L);
    }

    static void setWoodNearSince(Context context, long at) {
        saveNow(prefs(context).edit().putLong("wood_near_since", at));
    }

    /** Hvorn\u00e5r der sidst blev sendt en besked om br\u00e6ndet, i sekunder. */
    static long woodNotifiedAt(Context context) {
        return prefs(context).getLong("wood_notified_at", 0L);
    }

    static void setWoodNotifiedAt(Context context, long at) {
        saveNow(prefs(context).edit().putLong("wood_notified_at", at));
    }

    /**
     * Hvorn\u00e5r fyrets udsving begyndte at ligne et pillefyr, selv om effekten
     * st\u00e5r p\u00e5 0 kW. Et br\u00e6ndefyr, der er ved at ebbe ud, svinger kun lidt og
     * kan derfor se ud som et pillefyr.
     */
    static long woodPelletSince(Context context) {
        return prefs(context).getLong("wood_pellet_since", 0L);
    }

    static void setWoodPelletSince(Context context, long at) {
        saveNow(prefs(context).edit().putLong("wood_pellet_since", at));
    }

    /**
     * Hvor lang tid de seneste optændinger varede, i minutter. Tiden måles fra
     * temperaturen krydser op over tom-temperaturen, til den er under den igen.
     */
    /** De målte optændinger. Format og tolkning ligger i WoodModel. */
    static String woodBurns(Context context) {
        String value = prefs(context).getString("wood_burns", "");
        return value == null ? "" : value;
    }

    static void setWoodBurns(Context context, String burns) {
        saveNow(prefs(context).edit().putString("wood_burns", burns == null ? "" : burns));
    }

    /** Varmtvandsaftapninger, der kan forkorte en optænding. */
    static void addWoodDhw(Context context, long at) {
        StringBuilder text = new StringBuilder();
        text.append(at);
        int kept = 1;
        String raw = prefs(context).getString("wood_dhw", "");
        if (raw != null && !raw.isEmpty()) {
            for (String part : raw.split(";")) {
                if (kept >= 50) {
                    break;
                }
                try {
                    long value = Long.parseLong(part.trim());
                    if (value < at - 24 * 3600L) {
                        continue;
                    }
                    text.append(';').append(value);
                    kept++;
                } catch (NumberFormatException ignored) {
                    // Spring et ødelagt tal over.
                }
            }
        }
        saveNow(prefs(context).edit().putString("wood_dhw", text.toString()));
    }

    static int woodDhwSince(Context context, long since) {
        String raw = prefs(context).getString("wood_dhw", "");
        if (raw == null || raw.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (String part : raw.split(";")) {
            try {
                if (Long.parseLong(part.trim()) >= since) {
                    count++;
                }
            } catch (NumberFormatException ignored) {
                // Spring et ødelagt tal over.
            }
        }
        return count;
    }

    /** Sidste kendte varmtvandstemperatur, så et fald kan ses. */
    static double woodDhwLast(Context context) {
        return prefs(context).getFloat("wood_dhw_last", Float.NaN);
    }

    static void setWoodDhwLast(Context context, double value) {
        saveNow(prefs(context).edit().putFloat("wood_dhw_last", (float) value));
    }

    /**
     * Det bud, appen gav, da en fyring begyndte. Gemmes pr. optænding, så det
     * kan holdes op mod det faktiske udfald bagefter - også når fyringen bliver
     * lært, efter at den er brændt ud. Det første bud gemmes, ikke nedtællingen
     * midt i fyringen: den siger intet om, hvor godt appen ramte fra starten.
     * Returnerer true, når buddet blev gemt - der gemmes kun ét pr. fyring.
     */
    static boolean setWoodBud(Context context, long start, long minutes) {
        if (start <= 0 || minutes < 5) {
            return false;
        }
        String raw = prefs(context).getString("wood_buds", "");
        if (raw != null && raw.contains(start + ":")) {
            // Fyringen har allerede sit bud - det første er det rigtige.
            return false;
        }
        StringBuilder text = new StringBuilder(start + ":" + minutes);
        int kept = 1;
        if (raw != null && !raw.isEmpty()) {
            for (String part : raw.split(";")) {
                String item = part.trim();
                if (item.isEmpty() || kept >= 12) {
                    continue;
                }
                text.append(';').append(item);
                kept++;
            }
        }
        saveNow(prefs(context).edit().putString("wood_buds", text.toString()));
        // 5.55: kalderen skriver buddet i loggen, når det faktisk gemmes.
        // Ellers ville linjen komme ved hvert tjek uden at noget blev gemt.
        return true;
    }

    /** Buddet for den fyring, der begyndte nærmest dette tidspunkt - eller NaN. */
    static double woodBudNear(Context context, long start) {
        String raw = prefs(context).getString("wood_buds", "");
        if (raw == null || raw.isEmpty() || start <= 0) {
            return Double.NaN;
        }
        long best = 0;
        long bestDiff = Long.MAX_VALUE;
        for (String part : raw.split(";")) {
            String[] pair = part.trim().split(":");
            if (pair.length != 2) {
                continue;
            }
            try {
                long at = Long.parseLong(pair[0]);
                long diff = Math.abs(at - start);
                if (diff < bestDiff) {
                    bestDiff = diff;
                    best = Long.parseLong(pair[1]);
                }
            } catch (NumberFormatException ignored) {
                // Spring et ødelagt par over.
            }
        }
        // Mere end halvanden time ved siden af er en anden fyring: appens
        // optænding og den krydsning, fyringen læres på, kan ligge et stykke fra
        // hinanden, men ikke timer.
        if (best <= 0 || bestDiff > 90 * 60L) {
            return Double.NaN;
        }
        return best;
    }

    /**
     * 5.59: det rolige bud - det bud, fyringen gav, da den havde en form
     * (mindst 180 min inde). Det gemmes ved siden af det foerste, saa begge
     * kan maales bagefter. Der skrives én gang pr. fyring - ellers ender
     * tallet med at vaere sluttallet, og saa siger det ingenting.
     */
    static boolean setWoodBudRo(Context context, long start, long minutes) {
        if (start <= 0 || minutes < 5) {
            return false;
        }
        String raw = prefs(context).getString("wood_buds_ro", "");
        long before = 0L;
        if (raw != null && !raw.isEmpty()) {
            for (String part : raw.split(";")) {
                String item = part.trim();
                if (!item.startsWith(start + ":")) {
                    continue;
                }
                int colon = item.indexOf(':');
                try {
                    before = Long.parseLong(item.substring(colon + 1).trim());
                } catch (NumberFormatException ignored) {
                    before = 0L;
                }
            }
        }
        // Én skrivning pr. fyring. Blev tallet skrevet igen hvert tiende
        // minut, endte det med at vaere sluttallet (simulering 7/12: ro=5 min
        // efter en fyring paa 1060), og saa kan det ikke maales.
        if (before > 0) {
            return false;
        }
        StringBuilder text = new StringBuilder(start + ":" + minutes);
        int kept = 1;
        if (raw != null && !raw.isEmpty()) {
            for (String part : raw.split(";")) {
                String item = part.trim();
                if (item.isEmpty() || item.startsWith(start + ":") || kept >= 12) {
                    continue;
                }
                text.append(';').append(item);
                kept++;
            }
        }
        saveNow(prefs(context).edit().putString("wood_buds_ro", text.toString()));
        return true;
    }

    /** Det rolige bud for den fyring, der begyndte nærmest dette tidspunkt - eller NaN. */
    static double woodBudRoNear(Context context, long start) {
        String raw = prefs(context).getString("wood_buds_ro", "");
        if (raw == null || raw.isEmpty() || start <= 0) {
            return Double.NaN;
        }
        long best = 0;
        long bestDiff = Long.MAX_VALUE;
        for (String part : raw.split(";")) {
            String[] pair = part.trim().split(":");
            if (pair.length != 2) {
                continue;
            }
            try {
                long at = Long.parseLong(pair[0]);
                long diff = Math.abs(at - start);
                if (diff < bestDiff) {
                    bestDiff = diff;
                    best = Long.parseLong(pair[1]);
                }
            } catch (NumberFormatException ignored) {
                // Spring et oedelagt par over.
            }
        }
        if (best <= 0 || bestDiff > 90 * 60L) {
            return Double.NaN;
        }
        return best;
    }

    /** Løbende korrektion af buddene: 0,05 betyder 5 % længere end modellen siger. */
    static double woodBias(Context context) {
        return prefs(context).getFloat("wood_bias", 0f);
    }

    static void learnWoodBias(Context context, double ratio) {
        double next = 0.7 * woodBias(context) + 0.3 * (ratio - 1.0);
        next = Math.max(-0.25, Math.min(0.25, next));
        saveNow(prefs(context).edit().putFloat("wood_bias", (float) next));
    }

    /**
     * Skaevheden nulstilles én gang efter 4.99. Den var laert, mens
     * optaendingens start laa for sent, saa den rettede et bud op, der var
     * for kort - og det tal ville goere buddet for langt, nu hvor starten er
     * rigtig. Flaget goer, at det kun sker én gang.
     */
    static void resetWoodBiasOnce(Context context) {
        if (prefs(context).getBoolean("wood_bias_v499", false)) {
            return;
        }
        saveNow(prefs(context).edit().putFloat("wood_bias", 0f)
                .putBoolean("wood_bias_v499", true));
    }

    /**
     * Hvor meget der blev fyldt paa i en fyring: "halv" eller "fuld" (6.08).
     * Det gaelder kun den ene fyring - der gemmes ikke en indstilling, og uden
     * et tryk staar fyringen som ukendt. Gamle maerker fra 6.06 og 6.07
     * ("lille", "normal") laeses som de staar.
     */
    static void setWoodFill(Context context, long start, String size, long tapTime) {
        if (start <= 0 || size == null || size.isEmpty()) {
            return;
        }
        StringBuilder text = new StringBuilder(start + ":" + size + ":" + tapTime);
        int kept = 1;
        String raw = prefs(context).getString("wood_fill", "");
        if (raw != null && !raw.isEmpty()) {
            for (String part : raw.split(";")) {
                String item = part.trim();
                if (item.isEmpty() || item.startsWith(start + ":") || kept >= 8) {
                    continue;
                }
                text.append(';').append(item);
                kept++;
            }
        }
        saveNow(prefs(context).edit().putString("wood_fill", text.toString()));
    }

    /**
     * Fyldninger pr. aar og pr. dag, fx "2026:4". Taelles paa trykket paa
     * fyldknappen - det er den eneste maaling af, hvor meget der er fyldt i.
     * Hoejst ti aar gemmes, saa braendeforbruget kan vises aar for aar.
     */
    static String woodFillsYear(Context context) {
        String raw = prefs(context).getString("wood_fills_year", "");
        return raw == null ? "" : raw;
    }

    static void addWoodFill(Context context, long at) {
        saveNow(prefs(context).edit()
                .putString("wood_fills_year",
                        trimYears(bump(woodFillsYear(context), yearText(at))))
                .putString("wood_fills_day",
                        bump(woodFillsDayRaw(context), dayText(at))));
    }

    /**
     * 5.57: traekker én fyldning fra igen, naar maerket fjernes. Uden den blev
     * et fortryd - "fyldt, fjernet, fyldt" - talt som to fyldninger for én
     * paafyldning (7/12 16.11).
     */
    static void dropWoodFill(Context context, long at) {
        saveNow(prefs(context).edit()
                .putString("wood_fills_year",
                        unbump(woodFillsYear(context), yearText(at)))
                .putString("wood_fills_day",
                        unbump(woodFillsDayRaw(context), dayText(at))));
    }

    /** Saenker den ene taeller i en liste som "2026:4" - men ikke under nul. */
    private static String unbump(String raw, String key) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (String part : raw.split(";")) {
            int colon = part.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String name = part.trim().substring(0, colon);
            int count;
            try {
                count = Integer.parseInt(part.substring(colon + 1).trim());
            } catch (NumberFormatException exc) {
                continue;
            }
            if (name.equals(key) && count > 0) {
                count--;
            }
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(name).append(':').append(count);
        }
        return text.toString();
    }

    /** 5.57: hvor mange fyldninger der er talt i aaret for et tidspunkt. */
    static int woodFillsInYear(Context context, long at) {
        String raw = woodFillsYear(context);
        String key = yearText(at);
        if (raw != null) {
            for (String part : raw.split(";")) {
                int colon = part.indexOf(':');
                if (colon > 0 && part.substring(0, colon).trim().equals(key)) {
                    try {
                        return Integer.parseInt(part.substring(colon + 1).trim());
                    } catch (NumberFormatException ignored) {
                        return 0;
                    }
                }
            }
        }
        return 0;
    }

    /** Oeger den ene taeller i en liste som "2026:4;2025:22". */
    private static String bump(String raw, String key) {
        return bumpBy(raw, key, 1);
    }

    /**
     * 6.16: aendrer én taeller i en liste med delta. En ny noegle kommer kun
     * ind, naar delta er positiv; en halv fyring laegger 1 til og en fuld 2.
     */
    private static String bumpBy(String raw, String key, int delta) {
        StringBuilder text = new StringBuilder();
        boolean found = false;
        if (raw != null && !raw.isEmpty()) {
            for (String part : raw.split(";")) {
                int colon = part.indexOf(':');
                if (colon <= 0) {
                    continue;
                }
                String name = part.trim().substring(0, colon);
                int count;
                try {
                    count = Integer.parseInt(part.substring(colon + 1).trim());
                } catch (NumberFormatException exc) {
                    continue;
                }
                if (name.equals(key)) {
                    count = Math.max(0, count + delta);
                    found = true;
                }
                if (text.length() > 0) {
                    text.append(';');
                }
                text.append(name).append(':').append(count);
            }
        }
        if (!found && delta > 0) {
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(key).append(':').append(delta);
        }
        return text.toString();
    }

    /** Beholder de ti nyeste aar, saa listen ikke vokser ud af prefs. */
    private static String trimYears(String raw) {
        String[] parts = raw.split(";");
        if (parts.length <= 10) {
            return raw;
        }
        java.util.List<String> kept = new java.util.ArrayList<>();
        for (String part : parts) {
            if (part.trim().isEmpty()) {
                continue;
            }
            kept.add(part.trim());
        }
        kept.sort((left, right) ->
                right.substring(0, right.indexOf(':')).compareTo(left.substring(0, left.indexOf(':'))));
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < kept.size() && i < 10; i++) {
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(kept.get(i));
        }
        return text.toString();
    }

    static int woodFillsDay(Context context, String day) {
        String raw = woodFillsDayRaw(context);
        if (raw != null) {
            for (String part : raw.split(";")) {
                int colon = part.indexOf(':');
                if (colon > 0 && part.substring(0, colon).trim().equals(day)) {
                    try {
                        return Integer.parseInt(part.substring(colon + 1).trim());
                    } catch (NumberFormatException ignored) {
                        return 0;
                    }
                }
            }
        }
        return 0;
    }

    private static String woodFillsDayRaw(Context context) {
        String raw = prefs(context).getString("wood_fills_day", "");
        return raw == null ? "" : raw;
    }

    /**
     * 5.50: er engangs-rettelsen af 5.48's anker proevet? Den maa kun ske én
     * gang, saa et anker, der er sat senere, aldrig bliver flyttet af den.
     */
    static boolean anchor550Done(Context context) {
        return prefs(context).getBoolean("wood_anchor_550", false);
    }

    static void setAnchor550Done(Context context) {
        if (!anchor550Done(context)) {
            saveNow(prefs(context).edit().putBoolean("wood_anchor_550", true));
        }
    }

    /**
     * 5.49: én fyldning talt af kurven i stedet for af et tryk. Samme
     * taelling som trykket - dag og aar - men i sine egne noegler, saa de to
     * kan holdes op mod hinanden, indtil den automatiske kan staa alene.
     * Der taeles kun fremad: en fyring, der bliver laert igen med samme eller
     * en tidligere start, maa ikke taeles som en ny fyldning.
     * 6.16: fyldmaengden foelger med, saa forbruget kan veje halv og fuld
     * hver for sig.
     */
    static boolean countWoodFillAuto(Context context, long at, String fyld) {
        if (at <= 0) {
            return false;
        }
        long newest = prefs(context).getLong("wood_auto_at", 0L);
        if (at <= newest) {
            return false;
        }
        addWoodFillAuto(context, at, fyld);
        return true;
    }

    /** 5.83: taelleren bygges om én gang efter den nye regel. */
    static int woodAutoRebuild(Context context) {
        return prefs(context).getInt("wood_auto_rebuild", 0);
    }

    static void setWoodAutoRebuild(Context context, int version) {
        saveNow(prefs(context).edit().putInt("wood_auto_rebuild", version));
    }

    static void clearWoodFillAuto(Context context) {
        saveNow(prefs(context).edit()
                .remove("wood_auto_year")
                .remove("wood_auto_day")
                .remove("wood_auto_units_year")
                .remove("wood_auto_units_day")
                .remove("wood_auto_at"));
    }

    /** 6.16: nyeste tidspunkt, kurven har talt med i forbruget - eller 0. */
    static long woodAutoAt(Context context) {
        return prefs(context).getLong("wood_auto_at", 0L);
    }

    /**
     * 6.16: retter vaegten for en fyring, der allerede er talt, naar maerket
     * saettes, aendres eller fjernes, eller fyringen maales igen med et andet
     * maerke. delta er i halv-enheder og kan vaere negativ; taelleren kommer
     * ikke under nul.
     */
    static void adjustWoodFillAutoUnits(Context context, long at, int delta) {
        String raw = prefs(context).getString("wood_auto_units_year", "");
        if (at <= 0 || delta == 0 || raw == null || raw.isEmpty()
                || woodAutoRebuild(context) < 616) {
            // Taellerne er ikke bygget om endnu; ombygningen giver vaegten.
            return;
        }
        String unitYears = bumpBy(raw, yearText(at), delta);
        String unitDays = bumpBy(prefs(context).getString("wood_auto_units_day", ""),
                dayText(at), delta);
        saveNow(prefs(context).edit()
                .putString("wood_auto_units_year", unitYears)
                .putString("wood_auto_units_day", unitDays));
    }

    /**
     * Taeller en fyldning, der allerede er godkendt af reglen.
     * 6.16: fyldningen taelles baade som antal og i halv-enheder, saa
     * rummeterne kan skelne halv fra fuld.
     */
    static void addWoodFillAuto(Context context, long at, String fyld) {
        if (at <= 0) {
            return;
        }
        int units = WoodVolume.units(fyld);
        String years = trimYears(bumpBy(prefs(context).getString("wood_auto_year", ""),
                yearText(at), 1));
        String days = bumpBy(prefs(context).getString("wood_auto_day", ""),
                dayText(at), 1);
        String unitYears = trimYears(bumpBy(
                prefs(context).getString("wood_auto_units_year", ""),
                yearText(at), units));
        String unitDays = bumpBy(prefs(context).getString("wood_auto_units_day", ""),
                dayText(at), units);
        saveNow(prefs(context).edit()
                .putLong("wood_auto_at", at)
                .putString("wood_auto_year", years)
                .putString("wood_auto_day", days)
                .putString("wood_auto_units_year", unitYears)
                .putString("wood_auto_units_day", unitDays));
    }

    static int woodAutoFillsDay(Context context, String day) {
        return listValue(prefs(context).getString("wood_auto_day", ""), day);
    }

    static String woodAutoFillsYear(Context context) {
        String raw = prefs(context).getString("wood_auto_year", "");
        return raw == null ? "" : raw;
    }

    /**
     * 6.16: forbruget vejet efter fyldmaengden. Taellerne staar i halv-enheder:
     * 1 for en halv fyring og 2 for en fuld (eller en fyring uden maerke), saa
     * 2 enheder er ét fuldt kammer. En halv fyring traekker altsaa forbruget
     * ned med et halvt kammer.
     */
    static int woodAutoUnitsDay(Context context, String day) {
        return listValue(prefs(context).getString("wood_auto_units_day", ""), day);
    }

    static String woodAutoUnitsYear(Context context) {
        String raw = prefs(context).getString("wood_auto_units_year", "");
        return raw == null ? "" : raw;
    }

    static int woodAutoUnitsInYear(Context context, String year) {
        return listValue(woodAutoUnitsYear(context), year);
    }

    /** Finder tallet for én noegle i en liste som "2026:4;2025:22". */
    private static int listValue(String raw, String key) {
        if (raw != null && key != null) {
            for (String part : raw.split(";")) {
                int colon = part.indexOf(':');
                if (colon > 0 && part.substring(0, colon).trim().equals(key)) {
                    try {
                        return Integer.parseInt(part.substring(colon + 1).trim());
                    } catch (NumberFormatException ignored) {
                        return 0;
                    }
                }
            }
        }
        return 0;
    }

    /** Aaret for et tidspunkt som tekst, saa taellerne kan noegles. */
    static String yearText(long at) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(at * 1000L);
        return String.format(Locale.US, "%04d", cal.get(Calendar.YEAR));
    }

    static String dayText(long at) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(at * 1000L);
        return String.format(Locale.US, "%04d-%02d-%02d", cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH));
    }

    /** Tidspunktet for pillefyrets stoerste effekt, eller 0. */
    static long pelletTopAt(Context context) {
        return prefs(context).getLong("pellet_top_at", 0L);
    }

    static void setPelletTopAt(Context context, long at) {
        prefs(context).edit().putLong("pellet_top_at", at).apply();
    }

    /**
     * 5.43: Hvor braendet begyndte at varme, mens pillefyret stadig koerte.
     * Pillefyret alene loefter kedlen ca. 0,15 K/min, saa en hurtigere stigning
     * er braendet - og det er den rigtige start, ogsaa naar pillefyret foerst
     * slipper ved 60. 0 betyder, at der ikke er maalt nogen.
     */
    static long woodPelletStart(Context context) {
        return prefs(context).getLong("wood_pellet_start", 0L);
    }

    static void setWoodPelletStart(Context context, long at) {
        prefs(context).edit().putLong("wood_pellet_start", at).apply();
    }

    /** Den stoerste effekt, der er maalt i den koersel, der er i gang. */
    static double pelletTopKw(Context context) {
        return prefs(context).getFloat("pellet_top_kw", 0f);
    }

    static void setPelletTopKw(Context context, double kw) {
        prefs(context).edit().putFloat("pellet_top_kw", (float) kw).apply();
    }

    /** Den version, telefonens batteritilstand sidst blev skrevet i loggen for. */
    static String batteryLoggedVersion(Context context) {
        String value = prefs(context).getString("battery_logged_version", "");
        return value == null ? "" : value;
    }

    static void setBatteryLoggedVersion(Context context, String version) {
        saveNow(prefs(context).edit()
                .putString("battery_logged_version", version == null ? "" : version));
    }

    /** Indvendige maal paa braendkammeret i cm. 0 betyder ikke maalt endnu. */
    static double woodChamber(Context context, String side) {
        return prefs(context).getFloat("wood_chamber_" + side, 0f);
    }

    static void setWoodChamber(Context context, String side, double cm) {
        saveNow(prefs(context).edit().putFloat("wood_chamber_" + side, (float) cm));
    }

    /** Den version, fyrets indstillinger sidst blev skrevet i loggen for. */
    static String plantLoggedVersion(Context context) {
        String value = prefs(context).getString("plant_logged_version", "");
        return value == null ? "" : value;
    }

    static void setPlantLoggedVersion(Context context, String version) {
        saveNow(prefs(context).edit()
                .putString("plant_logged_version", version == null ? "" : version));
    }

    /**
     * Id paa den seneste temperaturbesked. Den har sin egen plads, saa den
     * hverken overskriver paamindelsen om fyringens udfald eller tavsheds-
     * advarslen.
     */
    static String reminderTempShown(Context context) {
        String value = prefs(context).getString("log_reminder_temp", "");
        return value == null ? "" : value;
    }

    static void setReminderTempShown(Context context, String id) {
        saveNow(prefs(context).edit().putString("log_reminder_temp", id == null ? "" : id));
    }

    /** 5.58: hvornaar der sidst blev sendt en temperaturlog. */
    static long reminderTempSentAt(Context context) {
        return prefs(context).getLong("log_reminder_temp_at", 0L);
    }

    static void setReminderTempSentAt(Context context, long at) {
        saveNow(prefs(context).edit().putLong("log_reminder_temp_at", at));
    }

    /** Datoen for den seneste dagsresume, saa den kun skrives én gang i doegnet. */
    static String daySummaryDate(Context context) {
        String value = prefs(context).getString("day_summary_date", "");
        return value == null ? "" : value;
    }

    static void setDaySummaryDate(Context context, String day) {
        saveNow(prefs(context).edit().putString("day_summary_date", day == null ? "" : day));
    }

    /**
     * Id paa den seneste paamindelse om at sende en log, appen har vist. Et nyt
     * id i logs/paamindelse.json giver en ny besked - det samme id vises kun
     * én gang.
     */
    static String reminderShown(Context context) {
        return prefs(context).getString("log_reminder_shown", "");
    }

    static void setReminderShown(Context context, String id) {
        saveNow(prefs(context).edit().putString("log_reminder_shown", id == null ? "" : id));
    }

    /** Id paa den seneste paamindelse, appen har hentet - uanset om den blev vist. */
    static String reminderSeen(Context context) {
        return prefs(context).getString("log_reminder_seen", "");
    }

    static void setReminderSeen(Context context, String id) {
        saveNow(prefs(context).edit().putString("log_reminder_seen", id == null ? "" : id));
    }

    /**
     * Id paa den seneste tavshedsbesked - altsaa at der ikke er maalt i flere
     * timer. Den har sin egen plads, saa den ikke overskriver paamindelsen om
     * fyringens udfald.
     */
    static String reminderWarnShown(Context context) {
        return prefs(context).getString("log_reminder_warn", "");
    }

    static void setReminderWarnShown(Context context, String id) {
        saveNow(prefs(context).edit().putString("log_reminder_warn", id == null ? "" : id));
    }

    /**
     * Den version, der sidst blev skrevet i loggen ved opstart. Den goer, at
     * spoergsmaalet "kom den nye version paa telefonen?" kan besvares ud fra
     * loggen i stedet for at gaettes.
     */
    static String loggedVersion(Context context) {
        return prefs(context).getString("app_version_logged", "");
    }

    static void setLoggedVersion(Context context, String version) {
        saveNow(prefs(context).edit().putString("app_version_logged",
                version == null ? "" : version));
    }

    /**
     * Den version, loggen er sendt for ved opstart - tom indtil det lykkes.
     * Den er sin egen noegle, saa et forsoeg uden net proeves igen ved naeste
     * tjek i stedet for at gaa tabt.
     */
    static String announcedVersion(Context context) {
        return prefs(context).getString("app_version_announced", "");
    }

    static void setAnnouncedVersion(Context context, String version) {
        saveNow(prefs(context).edit().putString("app_version_announced",
                version == null ? "" : version));
    }

    /** Hvornaar der sidst blev skrevet en fejl om paamindelsen - 0 hvis aldrig. */
    static long reminderErrorAt(Context context) {
        return prefs(context).getLong("log_reminder_error_at", 0L);
    }

    static void setReminderErrorAt(Context context, long at) {
        saveNow(prefs(context).edit().putLong("log_reminder_error_at", at));
    }

    /** 5.75: hvilket fyldtryk der sidst har sluppet en laas - eller 0. */
    static long woodFillTapUsed(Context context) {
        return prefs(context).getLong("wood_fill_tap_used", 0L);
    }

    static void setWoodFillTapUsed(Context context, long tap) {
        saveNow(prefs(context).edit().putLong("wood_fill_tap_used", tap));
    }

    /** 5.75: fyringen, hvor baandet sidst blev skrevet i loggen - eller 0. */
    static long woodBandBurn(Context context) {
        return prefs(context).getLong("wood_band_burn", 0L);
    }

    static void setWoodBandBurn(Context context, long at) {
        saveNow(prefs(context).edit().putLong("wood_band_burn", at));
    }

    /** 5.75: fyringen, hvor energilinjen sidst blev skrevet - eller 0. */
    static long woodEnergiBurn(Context context) {
        return prefs(context).getLong("wood_energi_burn", 0L);
    }

    static void setWoodEnergiBurn(Context context, long at) {
        saveNow(prefs(context).edit().putLong("wood_energi_burn", at));
    }

    /** Fyldmaengden praecist for denne start - eller tom. */
    static String woodFillAt(Context context, long start) {
        String raw = prefs(context).getString("wood_fill", "");
        if (raw == null || raw.isEmpty() || start <= 0) {
            return "";
        }
        for (String part : raw.split(";")) {
            String item = part.trim();
            if (!item.startsWith(start + ":")) {
                continue;
            }
            String[] pair = item.split(":");
            if (pair.length >= 2) {
                return pair[1];
            }
        }
        return "";
    }

    /** Hvornaar maerket for denne start blev sat - eller 0. */
    static long woodFillTapAt(Context context, long start) {
        String raw = prefs(context).getString("wood_fill", "");
        if (raw == null || raw.isEmpty() || start <= 0) {
            return 0L;
        }
        for (String part : raw.split(";")) {
            String item = part.trim();
            if (!item.startsWith(start + ":")) {
                continue;
            }
            String[] pair = item.split(":");
            try {
                return pair.length >= 3 ? Long.parseLong(pair[2]) : 0L;
            } catch (NumberFormatException ignored) {
                return 0L;
            }
        }
        return 0L;
    }

    /**
     * 5.57: ankeret paa det fyldmaerke, der blev sat for hoejst `within`
     * sekunder siden - eller 0. Er fyringen ikke fundet endnu, ligger maerket
     * paa tryktidspunktet, og et fortryd to sekunder senere faldt foer paa den
     * anden side af et sekundskifte og blev ikke fundet (7/12 16.11.48/49).
     */
    static long woodFillTapAnchor(Context context, long now, long within) {
        String raw = prefs(context).getString("wood_fill", "");
        if (raw == null || raw.isEmpty() || now <= 0) {
            return 0L;
        }
        long best = 0L;
        long bestTap = -1L;
        for (String part : raw.split(";")) {
            String[] pair = part.trim().split(":");
            if (pair.length < 2) {
                continue;
            }
            try {
                long at = Long.parseLong(pair[0]);
                long tap = pair.length >= 3 ? Long.parseLong(pair[2]) : at;
                if (Math.abs(now - tap) > within) {
                    continue;
                }
                if (tap > bestTap) {
                    bestTap = tap;
                    best = at;
                }
            } catch (NumberFormatException ignored) {
                // Spring et oedelagt maerke over.
            }
        }
        return best;
    }

    /** Fjerner maerket for en fyring - fx naar der blev trykket forkert. */
    static void clearWoodFill(Context context, long start) {
        if (start <= 0) {
            return;
        }
        String raw = prefs(context).getString("wood_fill", "");
        if (raw == null || raw.isEmpty()) {
            return;
        }
        StringBuilder text = new StringBuilder();
        int kept = 0;
        for (String part : raw.split(";")) {
            String item = part.trim();
            if (item.isEmpty() || item.startsWith(start + ":")) {
                continue;
            }
            if (kept > 0) {
                text.append(';');
            }
            text.append(item);
            kept++;
        }
        saveNow(prefs(context).edit().putString("wood_fill", text.toString()));
    }

    /**
     * Fyldmaengden for den fyring, der begyndte naermest dette tidspunkt.
     * Blandt de maerker, der ligger inden for halvanden time, vaelges det
     * SENEST satte - ikke det naermeste. Trykker man forkert og retter det,
     * skal rettelsen vinde, ogsaa naar det forkerte maerke laa taettere paa
     * fyringens start.
     */
    static String woodFillNear(Context context, long start) {
        String raw = prefs(context).getString("wood_fill", "");
        if (raw == null || raw.isEmpty() || start <= 0) {
            return "";
        }
        long bestTap = -1;
        String size = "";
        for (String part : raw.split(";")) {
            String[] pair = part.trim().split(":");
            if (pair.length < 2) {
                continue;
            }
            try {
                long at = Long.parseLong(pair[0]);
                // Mere end halvanden time ved siden af er en anden fyring.
                if (Math.abs(at - start) > 90 * 60L) {
                    continue;
                }
                // Gamle maerker har ikke noget tryktidspunkt; deres egen tid
                // er det bedste bud paa, hvornaar de blev sat.
                long tap = pair.length >= 3 ? Long.parseLong(pair[2]) : at;
                if (tap > bestTap) {
                    bestTap = tap;
                    size = pair[1];
                }
            } catch (NumberFormatException ignored) {
                // Spring et oedelagt maerke over.
            }
        }
        return size;
    }

    /** Løbende varmetabskoefficient fra alle optændinger. */
    static double woodCooling(Context context) {
        float value = prefs(context).getFloat("wood_cooling", 0f);
        return value > 0.0002 ? value : Double.NaN;
    }

    static void learnWoodCooling(Context context, double coefficient) {
        double before = woodCooling(context);
        double next = Double.isNaN(before) ? coefficient : 0.7 * before + 0.3 * coefficient;
        saveNow(prefs(context).edit().putFloat("wood_cooling", (float) next));
    }

    /**
     * Grænsen for, hvor meget temperaturen skal svinge, før det regnes for et
     * brændefyr. Den læres af pillefyrets effekt, som er et sikkert svar.
     */
    static double woodSwingLimit(Context context) {
        float pellet = prefs(context).getFloat("wood_swing_pellet2", -1f);
        float wood = prefs(context).getFloat("wood_swing_wood2", -1f);
        if (pellet < 0 || wood < 0 || wood < pellet + 0.25) {
            // Uden tydelig forskel bruges standardgrænsen.
            return 1.0;
        }
        return Math.max(0.8, Math.min(1.6, (pellet + wood) / 2.0));
    }

    static void learnWoodSwing(Context context, double amplitude, boolean pellet) {
        if (Double.isNaN(amplitude) || amplitude < 0) {
            return;
        }
        String key = pellet ? "wood_swing_pellet2" : "wood_swing_wood2";
        float before = prefs(context).getFloat(key, -1f);
        double value = before < 0 ? amplitude : 0.98 * before + 0.02 * amplitude;
        prefs(context).edit().putFloat(key, (float) value).apply();
    }

    /** Hvornår StokerClouds døgn sidst blev hentet som historik. */
    static long woodSeededAt(Context context) {
        return prefs(context).getLong("wood_seeded", 0L);
    }

    static void setWoodSeededAt(Context context, long at) {
        saveNow(prefs(context).edit().putLong("wood_seeded", at));
    }

    /** 5.96: fyringen, hvor skævheden sidst rettede grundtallet. */
    static long woodSkaevBurn(Context context) {
        return prefs(context).getLong("wood_skaev_burn", 0L);
    }

    static void setWoodSkaevBurn(Context context, long start) {
        saveNow(prefs(context).edit().putLong("wood_skaev_burn", start));
    }

    /** 5.95: fyringen, hvor tænderne sidst satte et loft på tallet. */
    static long woodTandBurn(Context context) {
        return prefs(context).getLong("wood_tand_burn", 0L);
    }

    static void setWoodTandBurn(Context context, long start) {
        saveNow(prefs(context).edit().putLong("wood_tand_burn", start));
    }

    /** 5.99: de top-tal der sidst blev skrevet i loggen, saa de ikke gentages. */
    static String woodTopText(Context context) {
        String raw = prefs(context).getString("wood_top_text", "");
        return raw == null ? "" : raw;
    }

    /** 5.99: fyringen, som de gemte top-tal hører til. */
    static long woodTopBurn(Context context) {
        return prefs(context).getLong("wood_top_burn", 0L);
    }

    static void setWoodTop(Context context, long start, String text) {
        saveNow(prefs(context).edit()
                .putLong("wood_top_burn", start)
                .putString("wood_top_text", text));
    }

    /** 5.56: starten på den sidste for lange optænding, der blev sprunget over. */
    static long woodSkipLong(Context context) {
        return prefs(context).getLong("wood_skip_long", 0L);
    }

    /** 5.56: hvornår den linje sidst blev skrevet. */
    static long woodSkipLongAt(Context context) {
        return prefs(context).getLong("wood_skip_long_at", 0L);
    }

    static void setWoodSkipLong(Context context, long start, long at) {
        saveNow(prefs(context).edit()
                .putLong("wood_skip_long", start)
                .putLong("wood_skip_long_at", at));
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
        // Historikken har sin egen fil nu.
        //noinspection ResultOfMethodCallIgnored
        woodSamplesFile(context).delete();
        prefs(context).edit()
                .putBoolean("wood_on", false)
                .remove("wood_samples")
                .remove("wood_estimate")
                .remove("wood_weather")
                .remove("wood_weather_hist")
                .remove("wood_notified")
                .remove("wood_burns")
                // 5.59: det rolige bud hoerer til historikken.
                .remove("wood_buds_ro")
                .remove("wood_ignored")
                .remove("wood_dhw")
                .remove("wood_dhw_last")
                .remove("wood_bias")
                .remove("wood_cooling")
                // 5.56: den over-sprunget-linje hoerer til historikken.
                .remove("wood_skip_long")
                .remove("wood_skip_long_at")
                // Uden dette ville historikken først blive hentet igen om seks timer.
                .remove("wood_seeded")
                .remove("wood_swing_pellet2")
                .remove("wood_swing_wood2")
                .remove("wood_notified_temp")
                .remove("wood_notified_at")
                .remove("wood_near_since")
                .remove("wood_pellet_since")
                // 6.17: et gammelt anker maa ikke overleve historikken og
                // blive brugt som anker for fyldmaerker i op til atten timer.
                .remove("wood_anchor_burn")
                .remove("wood_rise_anchor")
                .apply();
    }

    /** Mere end tre timer kan en rettelse ikke flytte ankeret. */
    private static final int WOOD_START_MAX = 180;

    /**
     * 5.33: hvornaar en paafyldning blev opdaget. I tyve minutter derefter maa
     * nedtaellingen stige - der er kommet mere braende i - og derefter kun falde,
     * indtil den naeste paafyldning.
     */
    static long woodRefillAt(Context context) {
        return prefs(context).getLong("wood_refill_at", 0L);
    }

    static void setWoodRefillAt(Context context, long at) {
        saveNow(prefs(context).edit().putLong("wood_refill_at", at));
    }

    /**
     * Fyringen, som paafyldningen hoerer til. Et tidsstempel alene kan vaere
     * arvet fra en tidligere fyring eller fra en aeldre version, og saa maa det
     * ikke give en stigning i nedtaellingen.
     */
    static long woodRefillBurn(Context context) {
        return prefs(context).getLong("wood_refill_burn", 0L);
    }

    static void setWoodRefillBurn(Context context, long burnStart) {
        saveNow(prefs(context).edit().putLong("wood_refill_burn", burnStart));
    }

    /**
     * 5.36: en rettelse gemmes pr. FYRING, ikke pr. tryk. Rettede man frem og
     * tilbage, blev medianen af trykkene meningsloes: 6/12 gav ni tryk et facit
     * paa 55 minutter, men medianen sagde 15. Nu gemmes «foerste anker minus den
     * start, man endte med», og de ti nyeste fyringer bruges.
     *
     * Format: "anker:minutter,anker:minutter".
     */
    static void addWoodStartFix(Context context, long origin, int minutes) {
        String key = origin + ":";
        StringBuilder all = new StringBuilder();
        String raw = prefs(context).getString("wood_start_fixes", "");
        if (!raw.isEmpty()) {
            for (String part : raw.split(",")) {
                String trimmed = part.trim();
                // Samme fyring overskrives, og gamle linjer uden anker springes over.
                if (trimmed.isEmpty() || trimmed.startsWith(key) || !trimmed.contains(":")) {
                    continue;
                }
                all.append(trimmed).append(',');
            }
        }
        all.append(origin).append(':').append(minutes);
        String[] parts = all.toString().split(",");
        StringBuilder next = new StringBuilder();
        for (int i = Math.max(0, parts.length - 10); i < parts.length; i++) {
            next.append(parts[i]).append(',');
        }
        saveNow(prefs(context).edit().putString("wood_start_fixes", next.toString()));
    }

    /** Hvor starten sidst blev sat af en rettelse. */
    static long woodFixLast(Context context) {
        return prefs(context).getLong("wood_fix_last", 0L);
    }

    static void setWoodFixLast(Context context, long at) {
        saveNow(prefs(context).edit().putLong("wood_fix_last", at));
    }

    /** Foerste anker i den fyring, der bliver rettet. */
    static long woodFixOrigin(Context context) {
        return prefs(context).getLong("wood_fix_origin", 0L);
    }

    static void setWoodFixOrigin(Context context, long at) {
        saveNow(prefs(context).edit().putLong("wood_fix_origin", at));
    }

    /**
     * Medianen af rettelserne pr. fyring: saa meget for sent saettes ankeret
     * typisk. Positiv betyder, at starten skal flyttes tilbage.
     */
    /**
     * 5.37: foer 5.36 blev hver rettelse gemt som et enkelttryk. Summen af dem er
     * facit for fyringen - frem og tilbage ophaever hinanden - saa de laegges
     * sammen til eet tal. Ellers gik 6/12's 55 minutter tabt i det gamle format.
     */
    private static String woodStartFixes(Context context) {
        String raw = prefs(context).getString("wood_start_fixes", "");
        if (raw.isEmpty() || raw.contains(":")) {
            return raw;
        }
        int sum = 0;
        for (String part : raw.split(",")) {
            try {
                sum += Integer.parseInt(part.trim());
            } catch (NumberFormatException ignored) {
                // Spring over.
            }
        }
        String value = "0:" + sum;
        saveNow(prefs(context).edit().putString("wood_start_fixes", value));
        return value;
    }

    static int woodStartShift(Context context) {
        String raw = woodStartFixes(context);
        if (raw.isEmpty()) {
            return 0;
        }
        String[] parts = raw.split(",");
        int[] values = new int[parts.length];
        int n = 0;
        for (String part : parts) {
            int colon = part.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            try {
                values[n++] = Integer.parseInt(part.substring(colon + 1).trim());
            } catch (NumberFormatException ignored) {
                // Spring over.
            }
        }
        if (n == 0) {
            return 0;
        }
        java.util.Arrays.sort(values, 0, n);
        int median = n % 2 == 1 ? values[n / 2] : (values[n / 2 - 1] + values[n / 2]) / 2;
        return Math.max(-WOOD_START_MAX, Math.min(WOOD_START_MAX, median));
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
