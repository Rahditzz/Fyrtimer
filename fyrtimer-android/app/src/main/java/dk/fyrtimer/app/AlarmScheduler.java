package dk.fyrtimer.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Sætter den alarm der slukker fyret, også når telefonen sover. */
final class AlarmScheduler {

    private static final int REQUEST_CODE = 4711;

    private AlarmScheduler() {
    }

    private static PendingIntent pending(Context context) {
        Intent intent = new Intent(context, StopReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags);
    }

    static boolean canScheduleExact(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true;
        }
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return manager != null && manager.canScheduleExactAlarms();
    }

    @SuppressWarnings("MissingPermission")
    static void schedule(Context context, long atMillis) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) {
            return;
        }
        PendingIntent intent = pending(context);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, intent);
            } else {
                manager.setExact(AlarmManager.RTC_WAKEUP, atMillis, intent);
            }
        } catch (SecurityException exc) {
            // Præcise alarmer er ikke tilladt - en upræcis alarm er bedre end ingen.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, intent);
            } else {
                manager.set(AlarmManager.RTC_WAKEUP, atMillis, intent);
            }
        }
    }

    static void cancel(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) {
            manager.cancel(pending(context));
        }
    }
}
