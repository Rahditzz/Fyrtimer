package dk.fyrtimer.app;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Paamindelse om at sende en log. Hvornaar der skal mindes om det, staar i
 * logs/paamindelse.json i GitHub-repoet - ikke i appen - saa tidspunktet kan
 * rettes uden en ny build.
 *
 * Kaldes fra baggrundstjekket efter maalingen, saa den hverken forsinker eller
 * kan stoppe et tjek.
 */
final class LogReminder {

    private static final String ADDRESS =
            "https://raw.githubusercontent.com/Rahditzz/Fyrtimer/main/logs/paamindelse.json";
    /** En paamindelse maa ikke bygge paa en fyring, der sluttede for dage siden. */
    private static final long MAX_AGE = 72 * 3600L;
    /** Fejl skrives hoejst hver sjette time, saa loggen ikke fyldes med dem. */
    private static final long ERROR_EVERY = 6 * 3600L;

    private LogReminder() {
    }

    static void check(Context context) {
        try {
            JSONObject file = fetch();
            if (file == null) {
                return;
            }
            String id = file.optString("id", "").trim();
            if (id.isEmpty()) {
                return;
            }
            String when = file.optString("naar", "at").trim();
            // En kvittering for at filen blev laest. Uden den kan "der kom ingen
            // besked" og "filen blev aldrig hentet" ikke ses fra hinanden.
            if (!id.equals(TimerStore.reminderSeen(context))) {
                TimerStore.setReminderSeen(context, id);
                Diag.log(context, "paamindelse;laest;id=" + id + ";naar=" + when
                        + ";efter=" + file.optLong("efter", 0L)
                        + ";minutter=" + file.optLong("minutter", 10));
            }
            if (id.equals(TimerStore.reminderShown(context))) {
                return;
            }
            long now = System.currentTimeMillis() / 1000L;
            long at;
            if ("udfald".equals(when)) {
                long end = lastBurnEnd(context);
                // Kun en fyring, der sluttede efter det tidspunkt, filen naevner -
                // ellers ville en gammel fyring udloese beskeden med det samme.
                if (end <= file.optLong("efter", 0L) || now - end > MAX_AGE) {
                    return;
                }
                at = end + Math.max(0L, file.optLong("minutter", 10)) * 60L;
            } else {
                at = file.optLong("at", 0L);
            }
            if (at <= 0 || now < at) {
                return;
            }
            // "send": true betyder, at appen selv sender loggen - saa der ikke
            // skal trykkes om natten. Fejler den, vises beskeden som foer.
            if (file.optBoolean("send", false) && autoSend(context, id)) {
                return;
            }
            Notify.showLogReminder(context, "Send log",
                    file.optString("tekst",
                            "Fyringen er ude - send log, naar du har et oejeblik."));
            TimerStore.setReminderShown(context, id);
            Diag.log(context, "paamindelse;vist;id=" + id + ";naar=" + when + ";at=" + at);
        } catch (Exception exc) {
            long now = System.currentTimeMillis() / 1000L;
            if (now - TimerStore.reminderErrorAt(context) >= ERROR_EVERY) {
                TimerStore.setReminderErrorAt(context, now);
                Diag.log(context, "paamindelse;fejl=" + exc);
            }
        }
    }

    /**
     * Sender loggen med det samme. Findes der ikke noget token, eller svarer
     * GitHub nej, falder vi tilbage til beskeden, saa loggen ikke bare mangler.
     */
    private static boolean autoSend(Context context, String id) {
        String token = TimerStore.githubToken(context);
        if (token.isEmpty()) {
            Diag.log(context, "paamindelse;sendt;nej;grund=token");
            return false;
        }
        try {
            JSONObject out = GitHubLog.send(context, token, BuildConfig.APP_VERSION);
            TimerStore.setLogSent(context, out.optLong("at"), out.optInt("lines"));
            TimerStore.setReminderShown(context, id);
            Notify.showLogReminder(context, "Log sendt",
                    "Loggen blev sendt automatisk efter fyringen.");
            Diag.log(context, "paamindelse;sendt;id=" + id
                    + ";linjer=" + out.optInt("lines"));
            return true;
        } catch (Exception exc) {
            Diag.log(context, "paamindelse;sendt;nej;fejl=" + exc);
            return false;
        }
    }

    /** Hvornaar den seneste fyring, appen selv har maalt faerdig, sluttede. */
    private static long lastBurnEnd(Context context) {
        List<WoodModel.Burn> burns = WoodModel.load(context);
        long start = 0L;
        long end = 0L;
        for (WoodModel.Burn burn : burns) {
            if (burn.at <= start) {
                continue;
            }
            start = burn.at;
            end = burn.at + Math.round(burn.minutes * 60);
        }
        return end;
    }

    private static JSONObject fetch() throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(ADDRESS).openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setRequestProperty("User-Agent", "Fyrtimer/Android");
            // GitHub cacher raw-filer i op til fem minutter.
            connection.setRequestProperty("Cache-Control", "no-cache");
            if (connection.getResponseCode() != 200) {
                return null;
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    if (out.size() > 8192) {
                        break;
                    }
                }
                return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }
}
