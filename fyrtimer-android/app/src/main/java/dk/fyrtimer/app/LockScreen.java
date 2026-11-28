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
 * Viser fyrets kedeltemperatur som en stille besked, saa den kan laeses
 * direkte paa laaseskaermen. Beskeden har et fast id og erstatter sig selv ved
 * hver opdatering, saa der aldrig hobes beskeder op. Kan slaaes fra i appen.
 */
final class LockScreen {

    private static final String CHANNEL = "fyrtimer-kedeltemperatur";
    // Kanalen fra 4.26 havde lav prioritet. Android kan ikke aendre en
    // prioritet bagefter, saa den erstattes af en ny og fjernes her.
    private static final String OLD_CHANNEL = "fyrtimer-lock";
    private static final int ID = 4715;

    private LockScreen() {
    }

    private static void ensureChannel(Context context) {
        NotificationManager manager = manager(context);
        if (manager == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        // Standard-prioritet og ikke "lav": nogle telefoner skjuler stille
        // beskeder paa laaseskaermen. Lyd og vibration er slaaet fra nedenfor.
        NotificationChannel channel = new NotificationChannel(
                CHANNEL, "Kedeltemperatur", NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Fyrets kedeltemperatur som stille besked p\u00e5 l\u00e6sesk\u00e6rmen");
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(channel);
        try {
            manager.deleteNotificationChannel(OLD_CHANNEL);
        } catch (Exception ignored) {
            // Kanalen findes ikke paa alle enheder.
        }
    }

    /** Opdaterer beskeden med den nyeste temperatur fra fyret. */
    static void publish(Context context, JSONObject controller) {
        if (!TimerStore.lockScreenOn(context)) {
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
        // Temperaturen staar foerst og med store bogstaver, saa den kan laeses
        // paa det sammenklappede kort paa laaseskaermen - uden at folde ud.
        String title = temp == null ? "Kedeltemperatur" : temp + " \u00b0C";
        String line = temp == null ? "Ingen v\u00e6rdi fra fyret endnu" : "Kedeltemperatur";
        if (!state.isEmpty()) {
            line = line + " \u00b7 " + state;
        }
        String when = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        String stamp = test ? "Testbesked" : "Opdateret " + when;
        String full = (temp == null ? "Kedeltemperatur" : "Kedeltemperatur " + temp + " \u00b0C")
                + (state.isEmpty() ? "" : " \u00b7 " + state)
                + "\n" + stamp;

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, CHANNEL)
                : new Notification.Builder(context);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(line)
                .setSubText(stamp)
                .setStyle(new Notification.BigTextStyle().bigText(full))
                .setContentIntent(openApp(context))
                // Public betyder at teksten ogsaa vises, naar telefonen er laast.
                .setVisibility(Notification.VISIBILITY_PUBLIC)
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
        if (!TimerStore.lockScreenOn(context)) {
            return "Sl\u00e5et fra - der vises ingen temperatur p\u00e5 l\u00e5sesk\u00e6rmen.";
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
