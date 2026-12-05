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

/**
 * Beskeder når fyret tændes eller slukkes, og alarmer ved lav temperatur, fejl
 * fra fyret og start/stop der ikke virkede.
 */
final class Notify {

    private static final String CHANNEL = "fyrtimer";
    private static final String ALARM_CHANNEL = "fyrtimer-alarm";
    /** Kanal til alarmen der ringer - lyden spilles af AlarmSoundService. */
    private static final String RING_CHANNEL = "fyrtimer-alarm-ring";
    /** Kanal til den stille besked om at alarmen er snoozet. */
    private static final String SNOOZE_CHANNEL = "fyrtimer-alarm-snooze";
    /** Kanal til beskeden om at brændet i brændefyret er ved at være brugt. */
    private static final String WOOD_CHANNEL = "fyrtimer-braende";
    /** Kanal til beskeden i stille-tiden: ingen lyd, ingen vibration. */
    private static final String QUIET_CHANNEL = "fyrtimer-stille";

    /** Fast id til timerens statusbesked, så den kan opdateres og fjernes igen. */
    private static final int STATUS_ID = 4713;

    /** Id til alarmen der ringer, og til beskeden om snoozen. */
    static final int RING_ID = 4720;
    static final int SNOOZE_ID = 4721;
    static final int WOOD_ID = 4722;
    static final int QUIET_ID = 4723;
    /** Eget id til paamindelsen om at sende en log. */
    static final int REMINDER_ID = 4724;

    private Notify() {
    }

    private static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = manager(context);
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

        NotificationChannel ring = new NotificationChannel(
                RING_CHANNEL, "Temperaturalarm der ringer", NotificationManager.IMPORTANCE_HIGH);
        ring.setDescription("Ringer, indtil alarmen afvises eller snoozes");
        // Lyden kommer fra AlarmSoundService, så kanalen skal ikke selv sige noget.
        ring.setSound(null, null);
        ring.enableVibration(false);
        manager.createNotificationChannel(ring);

        NotificationChannel snooze = new NotificationChannel(
                SNOOZE_CHANNEL, "Snoozet temperaturalarm", NotificationManager.IMPORTANCE_DEFAULT);
        snooze.setDescription("Stille besked om at temperaturalarmen er snoozet");
        snooze.setSound(null, null);
        snooze.enableVibration(false);
        manager.createNotificationChannel(snooze);

        NotificationChannel wood = new NotificationChannel(
                WOOD_CHANNEL, "Br\u00e6ndefyr", NotificationManager.IMPORTANCE_DEFAULT);
        wood.setDescription("Besked n\u00e5r br\u00e6ndet i br\u00e6ndefyret er ved at v\u00e6re brugt");
        manager.createNotificationChannel(wood);

        NotificationChannel quiet = new NotificationChannel(
                QUIET_CHANNEL, "Stille-tid", NotificationManager.IMPORTANCE_LOW);
        quiet.setDescription("Stille besked i stille-tiden - ingen lyd eller vibration");
        quiet.setSound(null, null);
        quiet.enableVibration(false);
        manager.createNotificationChannel(quiet);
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
        NotificationManager manager = manager(context);
        if (manager != null) {
            manager.cancel(STATUS_ID);
        }
    }

    /** Alarm med lyd og vibration - bruges når fyret melder fejl eller går ud. */
    static void showAlarm(Context context, String title, String text) {
        post(context, ALARM_CHANNEL, title, text, (int) (System.currentTimeMillis() % 100000L));
    }

    /**
     * Beskeden der hører til temperaturalarmen: den bliver liggende, til den
     * afvises, og har knapper til afvisning og snooze 15, 30 og 60 minutter.
     */
    static Notification ringing(Context context, String title, String text) {
        ensureChannels(context);
        Notification.Builder builder = builder(context, RING_CHANNEL);
        builder.setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_ALARM)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setContentIntent(openApp(context))
                .addAction(action(context, 0, "Afvis", AlarmActionReceiver.ACTION_DISMISS, 0))
                .addAction(action(context, 1, "Snooze 15 min", AlarmActionReceiver.ACTION_SNOOZE, 15))
                .addAction(action(context, 2, "Snooze 30 min", AlarmActionReceiver.ACTION_SNOOZE, 30))
                .addAction(action(context, 3, "Snooze 60 min", AlarmActionReceiver.ACTION_SNOOZE, 60));
        wakeScreen(context, builder);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setPriority(Notification.PRIORITY_HIGH);
        }
        return builder.build();
    }

    /**
     * Alarmbeskeder maa gerne taende skaermen og vise sig over laaseskaermen, saa
     * de ikke overses om natten. Fra Android 14 skal brugeren have tilladt det;
     * ellers vises beskeden som en almindelig alarm i stedet.
     */
    private static void wakeScreen(Context context, Notification.Builder builder) {
        builder.setVisibility(Notification.VISIBILITY_PUBLIC);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            NotificationManager manager = manager(context);
            if (manager == null || !manager.canUseFullScreenIntent()) {
                return;
            }
        }
        Intent intent = new Intent(context, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, RING_ID + 10, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        builder.setFullScreenIntent(pending, true);
    }

    /** Viser alarmbeskeden uden lyd - bruges hvis servicen ikke må starte. */
    static void showRinging(Context context, String title, String text) {
        NotificationManager manager = manager(context);
        if (manager != null) {
            manager.notify(RING_ID, ringing(context, title, text));
            Diag.log(context, "alarm;" + title + ";" + text);
        }
    }

    static void clearRinging(Context context) {
        NotificationManager manager = manager(context);
        if (manager != null) {
            manager.cancel(RING_ID);
        }
    }

    /** Stille besked om hvornår alarmen ringer igen. */
    static void snoozed(Context context, String title, String text) {
        ensureChannels(context);
        NotificationManager manager = manager(context);
        if (manager == null) {
            return;
        }
        Notification.Builder builder = builder(context, SNOOZE_CHANNEL);
        builder.setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(openApp(context));
        manager.notify(SNOOZE_ID, builder.build());
    }

    static void clearSnooze(Context context) {
        NotificationManager manager = manager(context);
        if (manager != null) {
            manager.cancel(SNOOZE_ID);
        }
    }

    /**
     * Besked i stille-tiden. Den m\u00e5 ikke v\u00e6kke nogen: ingen lyd, ingen
     * vibration og ingen t\u00e6ndt sk\u00e6rm - kun en linje i notifikationslisten.
     */
    static void quiet(Context context, String title, String text) {
        ensureChannels(context);
        NotificationManager manager = manager(context);
        if (manager == null) {
            return;
        }
        Notification.Builder builder = builder(context, QUIET_CHANNEL);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(openApp(context));
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setPriority(Notification.PRIORITY_LOW);
            builder.setDefaults(0);
            builder.setSound(null);
        }
        try {
            manager.notify(QUIET_ID, builder.build());
            // Kun naar beskeden faktisk blev vist, ellers lyver loggen.
            Diag.log(context, "besked;" + QUIET_CHANNEL + ";" + title);
        } catch (RuntimeException ignored) {
            // Uden tilladelse til beskeder er der intet at vise.
        }
    }

    static void clearQuiet(Context context) {
        NotificationManager manager = manager(context);
        if (manager != null) {
            manager.cancel(QUIET_ID);
        }
    }

    /** Besked 30 minutter før brændet efter beregningen er brugt. */
    static void showWood(Context context, String title, String text) {
        post(context, WOOD_CHANNEL, title, text, WOOD_ID);
    }

    /**
     * Paamindelse om at sende en log. Eget id, saa den ikke erstatter beskeden
     * om at braendet er ved at vaere brugt.
     */
    static void showLogReminder(Context context, String title, String text) {
        post(context, WOOD_CHANNEL, title, text, REMINDER_ID);
    }

    private static void post(Context context, String channel, String title, String text, int id) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            // Uden tilladelse forsvandt beskeden sporloest. Det skal kunne ses,
            // naar "der kom ingen besked" skal forklares.
            Diag.log(context, "besked;nej;grund=tilladelse;" + title);
            return;
        }
        ensureChannels(context);
        NotificationManager manager = manager(context);
        if (manager == null) {
            return;
        }
        // Stille-tiden gælder alle appens beskeder, ikke kun temperaturalarmen:
        // om natten må ingen af dem sige noget eller tænde skærmen.
        boolean quiet = TempAlarm.quietNow(context);
        String used = quiet ? QUIET_CHANNEL : channel;
        Notification.Builder builder = builder(context, used);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setStyle(new Notification.BigTextStyle().bigText(text));
        if (!quiet && ALARM_CHANNEL.equals(channel)) {
            builder.setCategory(Notification.CATEGORY_ALARM);
            wakeScreen(context, builder);
        }
        if (quiet && Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setPriority(Notification.PRIORITY_LOW);
            builder.setDefaults(0);
            builder.setSound(null);
        }
        manager.notify(id, builder.build());
        // Hvilke beskeder der faktisk blev sendt, og hvornaar.
        Diag.log(context, "besked;" + used + ";" + title + (quiet ? ";stille=ja" : ""));
    }

    private static Notification.Builder builder(Context context, String channel) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, channel)
                : new Notification.Builder(context);
    }

    /** Knap i alarmbeskeden: afvis, eller snooze det antal minutter der følger med. */
    private static Notification.Action action(Context context, int index, String title,
                                              String action, int minutes) {
        Intent intent = new Intent(context, AlarmActionReceiver.class).setAction(action);
        if (minutes > 0) {
            intent.putExtra(AlarmActionReceiver.EXTRA_MINUTES, minutes);
        }
        PendingIntent pending = PendingIntent.getBroadcast(context, RING_ID + index, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(0, title, pending).build();
    }

    private static PendingIntent openApp(Context context) {
        Intent intent = new Intent(context, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static NotificationManager manager(Context context) {
        return (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
    }
}
