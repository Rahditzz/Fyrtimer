package dk.fyrtimer.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Genopretter alarmen efter en genstart eller en opdatering af appen. */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        TempAlarm.reschedule(context);
        WatchReceiver.reschedule(context);

        long stopAt = TimerStore.stopAt(context);
        if (stopAt <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (stopAt <= now) {
            // Tiden gik mens telefonen var slukket - sluk fyret med det samme.
            AlarmScheduler.schedule(context, now + 5000L);
        } else {
            AlarmScheduler.schedule(context, stopAt);
        }
    }
}
