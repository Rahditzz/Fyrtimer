package dk.fyrtimer.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Sætter de alarmer appen bruger: slukning af fyret, tjek af temperaturen,
 * bekræftelse af tænd/sluk og baggrundsovervågningen.
 */
final class AlarmScheduler {

    private static final int STOP_REQUEST_CODE = 4711;
    private static final int TEMP_REQUEST_CODE = 4712;
    private static final int VERIFY_REQUEST_CODE = 4714;
    private static final int WATCH_REQUEST_CODE = 4715;
    private static final int SNOOZE_REQUEST_CODE = 4716;
    private static final int WOOD_REQUEST_CODE = 4717;
    /** Sikringsalarmen: sin egen alarm, saa kaeden ikke kan doe med den ene. */
    private static final int SAFETY_REQUEST_CODE = 4719;
    private static final int QUIET_REQUEST_CODE = 4718;

    private AlarmScheduler() {
    }

    private static PendingIntent intent(Context context, Class<?> target, int requestCode) {
        return pending(context, new Intent(context, target), requestCode);
    }

    private static PendingIntent pending(Context context, Intent intent, int requestCode) {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(context, requestCode, intent, flags);
    }

    static boolean canScheduleExact(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true;
        }
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return manager != null && manager.canScheduleExactAlarms();
    }

    static void schedule(Context context, long atMillis) {
        scheduleIntent(context, atMillis, intent(context, StopReceiver.class, STOP_REQUEST_CODE), true);
    }

    static void cancel(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) {
            manager.cancel(intent(context, StopReceiver.class, STOP_REQUEST_CODE));
        }
    }

    static void scheduleVerify(Context context, long atMillis) {
        scheduleIntent(context, atMillis, intent(context, VerifyReceiver.class, VERIFY_REQUEST_CODE), false);
    }

    static void cancelVerify(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) {
            manager.cancel(intent(context, VerifyReceiver.class, VERIFY_REQUEST_CODE));
        }
    }

    static void scheduleWatch(Context context, long atMillis) {
        scheduleIntent(context, atMillis, intent(context, WatchReceiver.class, WATCH_REQUEST_CODE), false);
    }

    static void cancelWatch(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) {
            manager.cancel(intent(context, WatchReceiver.class, WATCH_REQUEST_CODE));
        }
    }

    static void scheduleTempCheck(Context context, long atMillis) {
        scheduleIntent(context, atMillis, intent(context, TempCheckReceiver.class, TEMP_REQUEST_CODE), false);
    }

    static void cancelTempCheck(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) {
            manager.cancel(intent(context, TempCheckReceiver.class, TEMP_REQUEST_CODE));
        }
    }

    /**
     * Tjekket der samler historik til braendefyr-estimatet.
     *
     * Praecist: et tjek, der bliver forskubbet et kvarter, kan hverken se
     * toppen eller faldet, og saa bliver hele nedtaellingen skaev. Uden
     * tilladelse til praecise alarmer falder den tilbage til den upraecise.
     */
    static void scheduleWood(Context context, long atMillis) {
        scheduleIntent(context, atMillis,
                intent(context, WoodCheckReceiver.class, WOOD_REQUEST_CODE), true);
    }

    /**
     * Sikringsalarm: en uafhaengig alarm til det samme tjek. Den ligger ud over
     * den planlagte, saa kaeden kan rejse sig selv, hvis den ene alarm bliver
     * spist af Doze, af en genstart eller af et netvaerkskald, der hanger.
     */
    static void scheduleSafety(Context context, long atMillis) {
        Intent intent = new Intent(context, WoodCheckReceiver.class)
                .putExtra(WoodCheckReceiver.EXTRA_SAFETY, true);
        scheduleIntent(context, atMillis, pending(context, intent, SAFETY_REQUEST_CODE), true);
    }

    static void cancelSafety(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) {
            Intent intent = new Intent(context, WoodCheckReceiver.class);
            manager.cancel(pending(context, intent, SAFETY_REQUEST_CODE));
        }
    }

    static void cancelWood(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) {
            manager.cancel(intent(context, WoodCheckReceiver.class, WOOD_REQUEST_CODE));
        }
    }

    /** Snoozen skal ramme præcist, så alarmen ringer igen på det aftalte tidspunkt. */
    static void scheduleTempSnooze(Context context, long atMillis) {
        scheduleIntent(context, atMillis, snoozeIntent(context), true);
    }

    static void cancelTempSnooze(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) {
            manager.cancel(snoozeIntent(context));
        }
    }

    /**
     * Vækker appen når stille-tiden begynder, så en alarm der ringer på det
     * tidspunkt kan blive lydløs i stedet for at ringe videre.
     */
    static void scheduleQuiet(Context context, long atMillis) {
        scheduleIntent(context, atMillis, quietIntent(context), true);
    }

    static void cancelQuiet(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) {
            manager.cancel(quietIntent(context));
        }
    }

    private static PendingIntent quietIntent(Context context) {
        Intent intent = new Intent(context, TempCheckReceiver.class)
                .setAction(TempCheckReceiver.ACTION_QUIET);
        return pending(context, intent, QUIET_REQUEST_CODE);
    }

    private static PendingIntent snoozeIntent(Context context) {
        Intent intent = new Intent(context, TempCheckReceiver.class)
                .setAction(TempCheckReceiver.ACTION_SNOOZE);
        return pending(context, intent, SNOOZE_REQUEST_CODE);
    }

    /**
     * Slukning skal ramme præcist, mens temperaturtjekket bevidst er upræcist
     * for at skåne batteriet - det må gerne ligge lidt efter planen.
     */
    @SuppressWarnings("MissingPermission")
    private static void scheduleIntent(Context context, long atMillis, PendingIntent pending, boolean exact) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) {
            return;
        }
        try {
            if (exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending);
            } else {
                manager.set(AlarmManager.RTC_WAKEUP, atMillis, pending);
            }
        } catch (SecurityException exc) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending);
            } else {
                manager.set(AlarmManager.RTC_WAKEUP, atMillis, pending);
            }
        }
    }
}
