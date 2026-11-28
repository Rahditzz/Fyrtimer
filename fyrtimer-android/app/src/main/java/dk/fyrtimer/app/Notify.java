package dk.fyrtimer.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

/**
 * Beskeder når fyret tændes eller slukkes, og alarmer ved lav temperatur, fejl
 * fra fyret og start/stop der ikke virkede.
 */
final class Notify {

    private static final String CHANNEL = "fyrtimer";
    private static final String ALARM_CHANNEL = "fyrtimer-alarm";

    /** Fast id til timerens statusbesked, så den kan opdateres og fjernes igen. */
    private static final int STATUS_ID = 4713;

    private Notify() {
    }

    private static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        NotificationChannel normal = new NotificationChannel(
                CHANNEL, "Fyrtimer", NotificationManager.IMPORTANCE_DEFAULT);
        normal.setDescription("Besked når fyret tændes eller slukkes");
        manager.createNotificationChannel(normal);

        NotificationChannel alarm = new NotificationChannel(
                ALARM_CHANNEL, "Fyrtimers alarmer", NotificationManager.IMPORTANCE_HIGH);
        alarm.setDescription("Alarm når temperaturen på fyret er for lav");
        alarm.enableVibration(true);
        manager.createNotificationChannel(alarm);
    }

    static void show(Context context, String title, String text) {
        post(context, CHANNEL, title, text, (int) (System.currentTimeMillis() % 100000L));
    }

    /**
     * Statusbesked om timeren eller tving-tilstanden. Bruger et fast id, så
     * beskeden erstatter den forrige og kan fjernes, når tilstanden slutter.
     */
    static void showStatus(Context context, String title, String text) {
        post(context, CHANNEL, title, text, STATUS_ID);
    }

    /** Fjerner statusbeskeden, fx når tving-tilstanden afsluttes manuelt. */
    static void clearStatus(Context context) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.cancel(STATUS_ID);
        }
    }

    /** Alarm med lyd og vibration - bruges når temperaturen er under grænsen. */
    static void showAlarm(Context context, String title, String text) {
        post(context, ALARM_CHANNEL, title, text, (int) (System.currentTimeMillis() % 100000L));
    }

    private static void post(Context context, String channel, String title, String text, int id) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        ensureChannels(context);
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, channel)
                : new Notification.Builder(context);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setStyle(new Notification.BigTextStyle().bigText(text));
        if (ALARM_CHANNEL.equals(channel)) {
            builder.setCategory(Notification.CATEGORY_ALARM);
        }
        manager.notify(id, builder.build());
    }
}
