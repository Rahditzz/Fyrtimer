package dk.fyrtimer.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Viser fyrets kedeltemperatur som en almindelig, stille besked i
 * notifikationslisten. Beskeden har et fast id og erstatter sig selv ved hver
 * opdatering, saa der aldrig hobes beskeder op. Kan slaaes fra i appen.
 */
final class TempNotice {

    private static final String CHANNEL = "fyrtimer-kedeltemperatur";
    private static final int ID = 4715;

    private TempNotice() {
    }

    private static void ensureChannel(Context context) {
        NotificationManager manager = manager(context);
        if (manager == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        // Standard-prioritet, men uden lyd og vibration: beskeden skal kunne
        // laeses i listen uden at give lyd fra sig ved hver opdatering.
        NotificationChannel channel = new NotificationChannel(
                CHANNEL, "Kedeltemperatur", NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Fyrets kedeltemperatur som besked");
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    /** Opdaterer beskeden med den nyeste temperatur fra fyret. */
    static void publish(Context context, JSONObject controller) {
        if (!TimerStore.tempNoticeOn(context)) {
            return;
        }
        post(context, controller, false);
    }

    /** Viser beskeden med det samme, ogsaa selv om den er slaaet fra - til test. */
    static void postNow(Context context, JSONObject controller) {
        post(context, controller, true);
    }

    private static void post(Context context, JSONObject controller, boolean test) {
        if (!allowed(context)) {
            return;
        }
        ensureChannel(context);
        NotificationManager manager = manager(context);
        if (manager == null) {
            return;
        }

        String temp = controller == null ? null : tempText(controller.opt("boiler_temp"));
        String state = controller == null ? "" : controller.optString("state", "").trim();
        // Temperaturen staar foerst, saa den kan laeses med et blik i listen.
        String title = temp == null ? "Kedeltemperatur" : temp + " \u00b0C";
        String line = temp == null ? "Ingen v\u00e6rdi fra fyret endnu" : "Kedeltemperatur";
        if (!state.isEmpty()) {
            line = line + " \u00b7 " + state;
        }
        String when = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        String stamp = test ? "Testbesked" : "Opdateret " + when;
        // Brændefyr-estimatet får sin egen linje, når det findes, så det kan ses
        // sammen med temperaturen uden at åbne appen.
        String wood = test ? null : woodText(context);
        String pellet = test ? null : pelletText(context);
        String full = (temp == null ? "Kedeltemperatur" : "Kedeltemperatur " + temp + " \u00b0C")
                + (state.isEmpty() ? "" : " \u00b7 " + state)
                + (wood == null ? "" : "\n" + wood)
                + (pellet == null ? "" : "\n" + pellet)
                + "\n" + stamp;
        if (wood != null) {
            line = wood;
        } else if (pellet != null) {
            line = pellet;
        }

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, CHANNEL)
                : new Notification.Builder(context);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(line)
                .setSubText(stamp)
                .setStyle(new Notification.BigTextStyle().bigText(full))
                .setContentIntent(openApp(context))
                .setCategory(Notification.CATEGORY_STATUS)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setOngoing(false);
        // Kanalen er stille - ingen lyd og ingen vibration. Foer Android 8
        // findes kanaler ikke, saa prioriteten saettes direkte paa beskeden.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setPriority(Notification.PRIORITY_DEFAULT);
        }
        manager.notify(ID, builder.build());
    }

    /** "Brændet er brugt om ca. 2 t 45 min (kl. 17.06)", hvis estimatet findes. */
    private static String woodText(Context context) {
        if (!TimerStore.woodOn(context)) {
            return null;
        }
        JSONObject estimate = TimerStore.woodEstimateJson(context);
        if (!estimate.optBoolean("ok", false)) {
            return null;
        }
        // 5.76: er uret loebet forbi det maalte, er der intet tal at give.
        long over = Math.max(0, estimate.optInt("over", 0));
        if (over > 0) {
            return "Br\u00e6ndet br\u00e6nder l\u00e6ngere end m\u00e5lt - " + over
                    + " min over de 8 nyeste fyringer, appen har m\u00e5lt.";
        }
        long minutes = Math.max(1, Math.round(estimate.optDouble("min", 0)));
        long clock = estimate.optLong("clock", 0L);
        String span = span(minutes);
        String at = clock > 0
                ? new SimpleDateFormat("HH:mm", Locale.getDefault())
                        .format(new Date(clock * 1000L))
                : "";
        return "Br\u00e6ndet er brugt om ca. " + span
                + (at.isEmpty() ? "" : " (kl. " + at + ")");
    }

    /** "Pillefyret starter om ca. 35 min (kl. 14.22)", hvis estimatet findes. */
    private static String pelletText(Context context) {
        JSONObject estimate = TimerStore.pelletEstimateJson(context);
        if (!estimate.optBoolean("ok", false)) {
            return null;
        }
        long made = estimate.optLong("time", 0L);
        long now = System.currentTimeMillis() / 1000L;
        if (made <= 0 || now - made > 45 * 60L) {
            // For gamle tal giver et klokkeslaet i fortiden.
            return null;
        }
        long minutes = Math.max(0, Math.round(estimate.optDouble("min", 0)));
        long clock = estimate.optLong("clock", 0L);
        String at = clock > 0
                ? new SimpleDateFormat("HH:mm", Locale.getDefault())
                        .format(new Date(clock * 1000L))
                : "";
        String when = at.isEmpty() ? "" : " (kl. " + at + ")";
        String provisional = estimate.optBoolean("provisional", false)
                ? " - forel\u00f8bigt bud" : "";
        return minutes < 1
                ? "Pillefyret starter nu" + when
                : "Pillefyret starter om ca. " + span(minutes) + when + provisional;
    }

    private static String span(long minutes) {
        if (minutes < 60) {
            return minutes + " min";
        }
        long hours = minutes / 60;
        long rest = minutes % 60;
        return rest == 0 ? hours + " t" : hours + " t " + rest + " min";
    }

    /** Fjerner beskeden, fx naar funktionen slaaes fra eller der logges ud. */
    static void clear(Context context) {
        NotificationManager manager = manager(context);
        if (manager != null) {
            manager.cancel(ID);
        }
    }

    /**
     * Forklarer i klart sprog, hvorfor beskeden eventuelt ikke kan vises, saa
     * det kan ses direkte i appen i stedet for at gætte.
     */
    static String statusText(Context context) {
        if (!TimerStore.tempNoticeOn(context)) {
            return "Sl\u00e5et fra - der vises ingen temperatur som besked.";
        }
        if (!allowed(context)) {
            return "Android giver endnu ikke Fyrtimer lov til at sende beskeder. "
                    + "Sl\u00e5 funktionen til igen og godkend sp\u00f8rgsm\u00e5let fra Android.";
        }
        NotificationManager manager = manager(context);
        if (manager != null && !manager.areNotificationsEnabled()) {
            return "Beskeder er sl\u00e5et fra for Fyrtimer i Android. "
                    + "Indstillinger \u2192 Apps \u2192 Fyrtimer \u2192 Beskeder.";
        }
        if (manager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
            if (channel != null
                    && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) {
                return "Kanalen \u201cKedeltemperatur\u201d er slukket i Androids "
                        + "beskedindstillinger for Fyrtimer.";
            }
        }
        return "Sl\u00e5et til - beskeden opdateres, n\u00e5r appen henter nye tal.";
    }

    private static boolean allowed(Context context) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private static NotificationManager manager(Context context) {
        return (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    private static String tempText(Object raw) {
        if (raw instanceof Number) {
            return String.format(Locale.getDefault(), "%.1f",
                    ((Number) raw).doubleValue());
        }
        if (raw == null || raw == JSONObject.NULL) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        return text.isEmpty() ? null : text;
    }

    private static PendingIntent openApp(Context context) {
        Intent intent = new Intent(context, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
