package dk.fyrtimer.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Map;
import java.util.TreeMap;

/**
 * Logger enhver aendring i indstillingerne - baade appens egne og de
 * indstillinger, der hentes fra fyret.
 *
 * Der tages et ojebliksbillede af SharedPreferences og sammenlignes med det
 * forrige. Hver aendret noegle skrives som "indstilling;<noegle>=<fra>→<til>".
 * Standarden er at blive logget: en indstilling skal ikke kunne aendre sig uden
 * at det kan ses. Undtaget er hemmeligheder (de maa ikke skrives) og
 * maskintilstand (estimater, tidspunkter og taellere, der aendrer sig ved hvert
 * tjek) - ellers ville loggen drukne i linjer, der ikke er indstillinger.
 */
final class SettingsLog {

    /** Ojebliksbilledet ligger i sin egen fil, saa det ikke selv bliver logget. */
    private static final String SNAPSHOT = "fyrtimer_snapshot";
    private static final String KEY = "settings";
    /** Hvor mange aendringer der skrives pr. gennemgang. */
    private static final int MAX_LINES = 20;
    /** Laengste vaerdi der skrives: lister og JSON er maskintilstand. */
    private static final int MAX_VALUE = 120;
    /** Noegler, der skrives i deres fulde laengde, selv om de er lange (6.07). */
    private static final java.util.Set<String> FULD =
            new java.util.HashSet<>(java.util.Arrays.asList("wood_weather"));

    /**
     * Undtagelser. Standarden er at blive logget, saa en ny indstilling kommer
     * med af sig selv - det er kun disse forstavelser og navne, der holdes ude.
     */
    private static final String[] SKIP = {
            "user", "password", "github_token",
            "last_", "pellet_", "wood_estimate", "wood_samples", "wood_bud",
            "wood_fill", "wood_seeded", "wood_bias_v499", "wood_dhw",
            "log_", "app_version_logged", "announced_version",
            "plant_logged_version", "day_summary_date", "wood_fills_year",
            "wood_fills_day", "wood_auto_", "wood_anchor_550", "wood_top_",
            "wood_chamber_", "wood_weather_hist", "settings", "temp_ringing",
            "temp_below_at",
            "snooze_until", "ignored_burn", "temp_notice", "watch_",
            "auger_force_",
    };

    private SettingsLog() {
    }

    static void check(Context context) {
        try {
            SharedPreferences prefs = TimerStore.prefs(context);
            Map<String, String> now = new TreeMap<>();
            for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                if (skip(entry.getKey())) {
                    continue;
                }
                String value = text(entry.getValue());
                if (value.length() > MAX_VALUE && !FULD.contains(entry.getKey())) {
                    // 6.07: en for lang vaerdi blev foer udeladt helt, og saa
                    // blev den skrevet som "(fjernet)" - som betyder slettet.
                    // Nu skrives den som "(for lang)", saa de to ting kan
                    // skelnes. Vejret skrives altid helt (FULD).
                    value = "(for lang;" + value.length() + " tegn)";
                }
                now.put(entry.getKey(), value);
            }
            SharedPreferences snapshotPrefs = context.getSharedPreferences(SNAPSHOT,
                    Context.MODE_PRIVATE);
            String stored = snapshotPrefs.getString(KEY, "");
            if (stored == null || stored.isEmpty()) {
                // Forste gang: billedet gemmes, uden at hver noegle skrives.
                save(snapshotPrefs, now);
                Diag.log(context, "indstilling;start;antal=" + now.size());
                return;
            }
            Map<String, String> before = new TreeMap<>();
            for (String line : stored.split("\n")) {
                int eq = line.indexOf('=');
                if (eq > 0) {
                    before.put(line.substring(0, eq), line.substring(eq + 1));
                }
            }
            int written = 0;
            for (Map.Entry<String, String> entry : now.entrySet()) {
                if (written >= MAX_LINES) {
                    break;
                }
                String was = before.get(entry.getKey());
                if (was == null) {
                    written++;
                    Diag.log(context, "indstilling;" + entry.getKey()
                            + "=(ny)→" + entry.getValue());
                } else if (!was.equals(entry.getValue())) {
                    written++;
                    Diag.log(context, "indstilling;" + entry.getKey() + "=" + was
                            + "→" + entry.getValue());
                }
            }
            for (Map.Entry<String, String> entry : before.entrySet()) {
                if (written >= MAX_LINES) {
                    break;
                }
                if (!now.containsKey(entry.getKey())) {
                    written++;
                    Diag.log(context, "indstilling;" + entry.getKey() + "="
                            + entry.getValue() + "→(fjernet)");
                }
            }
            save(snapshotPrefs, now);
        } catch (Exception ignored) {
            // En logning af indstillinger maa ikke kunne stoppe et tjek.
        }
    }

    private static void save(SharedPreferences prefs, Map<String, String> values) {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            text.append(entry.getKey()).append('=').append(entry.getValue()).append('\n');
        }
        //noinspection ResultOfMethodCallIgnored
        prefs.edit().putString(KEY, text.toString()).commit();
    }

    private static boolean skip(String key) {
        if (key == null) {
            return true;
        }
        for (String prefix : SKIP) {
            if (key.equals(prefix) || key.startsWith(prefix)) {
                return true;
            }
        }
        // Et noeglenavn med "token" eller "secret" i sig er en hemmelighed.
        String lower = key.toLowerCase(java.util.Locale.US);
        return lower.contains("token") || lower.contains("secret");
    }

    private static String text(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Float) {
            float number = (Float) value;
            return String.format(java.util.Locale.US, "%.3f", number)
                    .replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return String.valueOf(value);
    }
}
