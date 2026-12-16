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
 *
 * Siden 5.07 kan filen undvaere et "id": noeglen laves saa af fyringens
 * slutning, og filen gaelder derfor én gang pr. fyring og kan ligge permanent
 * i repoet. Staar der stadig et id i filen, vinder det, saa en gammel fil
 * opfoerer sig som foer.
 *
 * Filen kan desuden have en "stille"-regel: naar appen ikke har maalt i flere
 * timer, er der noget galt (StokerCloud svarer ikke, eller nettet er væk), og
 * saa skal der lyde en besked i stedet for tavshed.
 */
final class LogReminder {

    private static final String ADDRESS =
            "https://raw.githubusercontent.com/Rahditzz/Fyrtimer/main/logs/paamindelse.json";
    /** En paamindelse maa ikke bygge paa en fyring, der sluttede for dage siden. */
    private static final long MAX_AGE = 72 * 3600L;
    /**
     * Fejl fra versionsafsendelsen skrives hoejst hver sjette time, saa
     * loggen ikke fyldes med dem. Paamindelsesfejl skrives hver gang (6.10).
     */
    private static final long ERROR_EVERY = 6 * 3600L;
    /** Kortere huller end dette er et almindeligt hvil, ikke tavshed. */
    private static final long MIN_QUIET = 30;

    /**
     * Hvilken kvittering en automatisk afsendelse skal skrive (5.52). Foer
     * valgte et boolean-flag mellem to noegler, og temperaturreglen skrev
     * derfor sit id i udfaldsreglens noegle. Saa blev et brugt udfalds-id
     * sendt igen: 7/12 kl. 00.02 og 00.07 med samme id, to logfiler paa fem
     * minutter.
     */
    private static final int MARK_SHOWN = 0;
    private static final int MARK_TEMP = 1;
    private static final int MARK_WARN = 2;

    private LogReminder() {
    }

    static void check(Context context) {
        check(context, false);
    }

    /**
     * @param safety sand naar det er sikringsalarmen, der har vakt appen. Kun
     * den skriver tavshedsadvarslen (5.14): den er den eneste, der beviseligt
     * kommer, naar kaeden er brudt - ellers ville advarslen afhaenge af den
     * kaede, den skal overvaage.
     */
    static void check(Context context, boolean safety) {
        try {
            JSONObject file = fetch(context);
            if (file == null) {
                return;
            }
            long now = System.currentTimeMillis() / 1000L;
            checkBurnEnd(context, file, now);
            // 5.15: en besked naar kedeltemperaturen gaar over en graense.
            // Den ligger ved siden af udfaldsreglen, saa begge kan bruges.
            checkTemp(context, file, now);
            if (safety) {
                checkQuiet(context, file, now);
            }
        } catch (Exception exc) {
            // 6.10: hver fejl skrives. Foer blev den skjult i seks timer, saa
            // loggen ikke kunne vise, hvor tit hentningen fejlede. Et fejlet
            // forsoeg giver hoejst én linje pr. tjek.
            Diag.log(context, "paamindelse;fejl=" + exc);
        }
    }

    /**
     * Reglen for fyringens udfald - eller for et fast klokkeslaet.
     *
     * Id'et i filen er valgfrit: uden det laves noeglen af fyringens slutning,
     * saa hver fyring faar sin egen engangsnoegle, og filen aldrig skal lades
     * igen.
     */
    private static void checkBurnEnd(Context context, JSONObject file, long now) {
        String when = file.optString("naar", "at").trim();
        if (!"udfald".equals(when) && !"at".equals(when)) {
            return;
        }
        String id = file.optString("id", "").trim();
        long at;
        if ("udfald".equals(when)) {
            long end = lastBurnEnd(context);
            // Kun en fyring, der sluttede efter det tidspunkt, filen naevner -
            // ellers ville en gammel fyring udloese beskeden med det samme.
            if (end <= file.optLong("efter", 0L) || now - end > MAX_AGE) {
                return;
            }
            if (id.isEmpty()) {
                id = "udfald-" + end;
            }
            long minutes = Math.max(0L, file.optLong("minutter", 10));
            at = end + minutes * 60L;
        } else {
            at = file.optLong("at", 0L);
            if (id.isEmpty() && at > 0) {
                id = "at-" + at;
            }
        }
        if (id.isEmpty() || at <= 0) {
            return;
        }
        // En kvittering for at filen blev laest. Uden den kan "der kom ingen
        // besked" og "filen blev aldrig hentet" ikke ses fra hinanden.
        if (!id.equals(TimerStore.reminderSeen(context))) {
            TimerStore.setReminderSeen(context, id);
            Diag.log(context, "paamindelse;laest;id=" + id + ";naar=" + when
                    + ";efter=" + file.optLong("efter", 0L)
                    + ";minutter=" + file.optLong("minutter", 10)
                    // "derefter" er et tidligt tidspunkt, filen selv kan saette:
                    // det skrives med, saa en fil der holder igen kan ses.
                    + ";derefter=" + file.optLong("derefter", 0L));
        }
        if (id.equals(TimerStore.reminderShown(context)) || now < at) {
            return;
        }
        // "send": true betyder, at appen selv sender loggen - saa der ikke
        // skal trykkes om natten. Fejler den, vises beskeden som foer.
        if (file.optBoolean("send", false)
                && autoSend(context, id, MARK_SHOWN, "Log sendt",
                "Loggen blev sendt automatisk efter fyringen.")) {
            return;
        }
        Notify.showLogReminder(context, "Send log",
                file.optString("tekst",
                        "Fyringen er ude - send log, naar du har et oejeblik."));
        TimerStore.setReminderShown(context, id);
        Diag.log(context, "paamindelse;vist;id=" + id + ";naar=" + when + ";at=" + at);
    }

    /**
     * Besked naar kedeltemperaturen gaar over en graense - fx 60 grader, naar
     * optaendingen lige er fundet.
     *
     * Reglen staar som sin egen blok i paamindelsesfilen og kan derfor bruges
     * sammen med udfaldsreglen:
     *
     *     "temperatur": {"over": 60, "send": true, "tekst": "..."}
     *
     * 5.58: der mindes én gang pr. fyring, saa baade en morgenfyring og en
     * aftenfyring faar sin besked. En fyring, der ligger og svinger omkring
     * graensen, giver stadig kun én. Temperaturen
     * skal vaere maalt inden for den sidste halve time - ellers kunne et gammelt
     * tal udloese beskeden.
     */
    private static void checkTemp(Context context, JSONObject file, long now) {
        JSONObject block = file.optJSONObject("temperatur");
        if (block == null) {
            return;
        }
        double over = block.optDouble("over", Double.NaN);
        if (Double.isNaN(over)) {
            return;
        }
        JSONObject estimate = TimerStore.woodEstimateJson(context);
        double temp = estimate.optDouble("now", Double.NaN);
        long updated = estimate.optLong("updated", 0L);
        if (Double.isNaN(temp) || updated <= 0L || now - updated > 30 * 60L) {
            return;
        }
        if (temp < over) {
            return;
        }
        // 5.58: én gang pr. fyring i stedet for én gang pr. dag. 7/12 var
        // dagens kvote brugt kl. 00.02, hvor kedlen stadig stod paa 73 grader
        // fra aftenens fyring - og saa kom der ingen automatisk log, da den nye
        // fyring senere krydsede de 60.
        String id = "temperatur-" + Math.round(over) + "-" + tempKey(estimate, updated);
        if (id.equals(TimerStore.reminderTempShown(context))) {
            return;
        }
        // 5.58: er der sendt en temperaturlog inden for den sidste time, er det
        // samme fyring, der krydsede graensen - saa maa den nye noegle (fra dag
        // til fyr) ikke give en log mere. Ellers gav aftenens fyring to: en fra
        // dagsnoeglen, mens estimatet endnu stod paa pillefyr, og en fra
        // fyrnoeglen, da fyringen blev kendt.
        if (now - TimerStore.reminderTempSentAt(context) < 60 * 60L) {
            TimerStore.setReminderTempShown(context, id);
            return;
        }
        if (block.optBoolean("send", false)
                && autoSend(context, id, MARK_TEMP,
                "Temperaturen er " + Math.round(temp) + " grader",
                "Over graensen " + Math.round(over) + " - loggen er sendt.")) {
            TimerStore.setReminderTempShown(context, id);
            TimerStore.setReminderTempSentAt(context, now);
            Diag.log(context, "paamindelse;temperatur;id=" + id
                    + ";temp=" + Math.round(temp) + ";over=" + Math.round(over));
            return;
        }
        Notify.showLogReminder(context, "Temperaturen er over " + Math.round(over) + " grader",
                block.optString("tekst", "Send log, naar du har et oejeblik."));
        TimerStore.setReminderTempShown(context, id);
        Diag.log(context, "paamindelse;temperatur;vist;id=" + id
                + ";temp=" + Math.round(temp) + ";over=" + Math.round(over));
    }

    /**
     * 5.58: noeglen for temperaturbeskeden. Er fyringen levende, noegles der
     * paa fyringens start, saa hver fyring faar sin egen besked - ogsaa naar
     * der fyres baade morgen og aften. Er der ingen levende fyring, noegles
     * der paa dagen, saa et gammelt tal ikke kan give besked i det uendelige.
     *
     * 6.12: fyrnoeglen gaelder hele fyringen. Foer skiftede den til dagsnoeglen
     * efter tre timer, og saa kom der en log mere midt i samme fyring - og
     * igen ved midnat, fordi dagsnoeglen skiftede dato. 16/12 gav det to
     * bekræftede over-60-logs (15:32 fyr..., 18:23 dag 16/12) og en tredje
     * kl. 00:00 (loggen fd3eb4b), lige da dagsnoeglen skiftede til 17/12.
     */
    private static String tempKey(JSONObject estimate, long updated) {
        long burn = estimate.optLong("burn_start", 0L);
        if (estimate.optBoolean("ok", false) && burn > 0) {
            return "fyr" + burn;
        }
        return "dag" + TimerStore.dayText(updated);
    }

    /**
     * Naar der ikke er maalt i flere timer. Det er den eneste maade, tavshed
     * kan ses paa: en fyring, der aldrig bliver maalt, giver ingen paamindelse,
     * og saa ligner det bare en stille nat.
     */
    private static void checkQuiet(Context context, JSONObject file, long now) {
        JSONObject quiet = file.optJSONObject("stille");
        if (quiet == null) {
            return;
        }
        long minutes = Math.max(MIN_QUIET, quiet.optLong("minutter", 180L));
        long updated = lastMeasure(context);
        if (updated <= 0) {
            return;
        }
        long at = updated + minutes * 60L;
        if (now < at) {
            return;
        }
        // Noeglen er den sidste maaling: et nyt hul faar et nyt id, og det
        // samme hul giver kun én besked.
        String id = "stille-" + updated;
        if (id.equals(TimerStore.reminderWarnShown(context))) {
            return;
        }
        if (quiet.optBoolean("send", false)
                && autoSend(context, id, MARK_WARN, "Ingen maalinger",
                "Der har ikke vaeret maalt i " + (minutes / 60)
                        + " timer - loggen er sendt.")) {
            return;
        }
        Notify.showLogReminder(context, "Ingen maalinger",
                quiet.optString("tekst",
                        "Appen har ikke maalt i flere timer - tjek nettet eller StokerCloud."));
        TimerStore.setReminderWarnShown(context, id);
        Diag.log(context, "paamindelse;stille;id=" + id + ";minutter=" + minutes);
    }

    /**
     * Sender loggen med det samme. Findes der ikke noget token, eller svarer
     * GitHub nej, falder vi tilbage til beskeden, saa loggen ikke bare mangler.
     */
    /**
     * 5.21: titlen er med, saa beskeden siger, hvad den handler om. Foer stod
     * der "Log sendt" i titlen paa ALLE automatiske afsendelser - ogsaa naar det
     * var temperaturreglen, der slog til, og saa lignede det en logfil-besked i
     * stedet for en advarsel om kedlen (5/12 kl. 23.27, temp=62).
     */
    private static boolean autoSend(Context context, String id, int mark,
            String title, String note) {
        String token = TimerStore.githubToken(context);
        if (token.isEmpty()) {
            Diag.log(context, "paamindelse;sendt;nej;grund=token");
            return false;
        }
        try {
            JSONObject out = GitHubLog.send(context, token, BuildConfig.APP_VERSION);
            TimerStore.setLogSent(context, out.optLong("at"), out.optInt("lines"));
            if (mark == MARK_WARN) {
                TimerStore.setReminderWarnShown(context, id);
            } else if (mark == MARK_TEMP) {
                TimerStore.setReminderTempShown(context, id);
            } else {
                TimerStore.setReminderShown(context, id);
            }
            Notify.showLogReminder(context, title, note);
            Diag.log(context, "paamindelse;sendt;id=" + id
                    + ";linjer=" + out.optInt("lines")
                    + ";mark=" + markText(mark));
            return true;
        } catch (Exception exc) {
            Diag.log(context, "paamindelse;sendt;nej;fejl=" + exc);
            return false;
        }
    }

    /** Navnet paa den noegle, afsendelsen kvitterede i - kun til loggen. */
    private static String markText(int mark) {
        if (mark == MARK_WARN) {
            return "stille";
        }
        return mark == MARK_TEMP ? "temperatur" : "udfald";
    }

    /**
     * Sender loggen én gang efter en ny version, saa en opdatering melder sig
     * selv. Uden den skal man vente paa nattens afsendelse - eller trykke selv
     * - for at se fra loggen, hvad der koerer.
     *
     * Fejler den (intet net, doedt token), proeves der igen ved naeste tjek;
     * fejlen skrives hoejst hver sjette time.
     */
    static void announceVersion(Context context) {
        String version = BuildConfig.APP_VERSION;
        if (version.equals(TimerStore.announcedVersion(context))) {
            return;
        }
        String token = TimerStore.githubToken(context);
        if (token.isEmpty()) {
            return;
        }
        try {
            JSONObject out = GitHubLog.send(context, token, version);
            TimerStore.setLogSent(context, out.optLong("at"), out.optInt("lines"));
            TimerStore.setAnnouncedVersion(context, version);
            Diag.log(context, "app;sendt;version=" + version
                    + ";linjer=" + out.optInt("lines"));
        } catch (Exception exc) {
            long now = System.currentTimeMillis() / 1000L;
            if (now - TimerStore.reminderErrorAt(context) >= ERROR_EVERY) {
                TimerStore.setReminderErrorAt(context, now);
                Diag.log(context, "app;sendt;nej;fejl=" + exc);
            }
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

    /** Hvornaar appen sidst skrev et bud - altsaa sidste livstegn fra data. */
    private static long lastMeasure(Context context) {
        JSONObject estimate = TimerStore.woodEstimateJson(context);
        return estimate == null ? 0L : estimate.optLong("updated", 0L);
    }

    private static JSONObject fetch(Context context) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(ADDRESS).openConnection();
            // 6.10: samme tidsgraenser som StokerCloud og DMI (7 s + 10 s).
            // Fem sekunder gav to timeouts 15/12, begge lige efter et
            // vellykket StokerCloud-tjek; svaret kan komme sent.
            connection.setConnectTimeout(7000);
            connection.setReadTimeout(10000);
            connection.setRequestProperty("User-Agent", "Fyrtimer/Android");
            // GitHub cacher raw-filer i op til fem minutter.
            connection.setRequestProperty("Cache-Control", "no-cache");
            int code = connection.getResponseCode();
            if (code != 200) {
                // 6.10: et andet svar end 200 er ogsaa en fejl, der skal ses.
                Diag.log(context, "paamindelse;http=" + code);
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
