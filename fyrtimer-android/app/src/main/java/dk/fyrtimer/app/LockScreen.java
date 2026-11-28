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
 * hver opdatering, saa der aldrig hobes beskeder op.
 */
final class LockScreen {

    private static final String CHANNEL = "fyrtimer-lock";
    private static final int ID = 4715;

    private LockScreen() {
    }

    private static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL, "Kedeltemperatur", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Fyrets kedeltemperatur som stille besked p\u00e5 l\u00e6sesk\u00e6rmen");
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(channel);
    }

    /** Opdaterer beskeden med den nyeste temperatur fra fyret. */
    static void publish(Context context, JSONObject controller) {
        if (controller == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        ensureChannel(context);
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }

        String temp = tempText(controller.opt("boiler_temp"));
        String state = controller.optString("state", "").trim();
        String line = temp == null ? "Ingen v\u00e6rdi fra fyret endnu" : temp + " \u00b0C";
        if (temp != null && !state.isEmpty()) {
            line = line + " \u00b7 " + state;
        }
        String when = new SimpleDateFormat("HH:mm", Locale.getDefault())
                .format(new Date());

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, CHANNEL)
                : new Notification.Builder(context);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Kedeltemperatur")
                .setContentText(line)
                .setSubText("Opdateret " + when)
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
            builder.setPriority(Notification.PRIORITY_LOW);
        }
        manager.notify(ID, builder.build());
    }

    /** Fjerner beskeden, fx naar der logges ud. */
    static void clear(Context context) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.cancel(ID);
        }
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
