package dk.fyrtimer.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Kaldes af alarmen når tiden er gået. Slukker fyret i en baggrundstråd,
 * så det også sker når appen ikke er åben. Fejler kaldet, prøves der igen om 15 sekunder.
 */
public class StopReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                stopFire(appContext);
            } finally {
                pending.finish();
            }
        }, "fyrtimer-stop").start();
    }

    static void stopFire(Context context) {
        if (TimerStore.stopAt(context) <= 0) {
            return;
        }
        if (!TimerStore.configured(context)) {
            TimerStore.setLastError(context, "Kan ikke slukke: StokerCloud er ikke sat op");
            return;
        }
        try {
            Stoker.stop(TimerStore.user(context), TimerStore.password(context));
            TimerStore.clearTimer(context);
            TimerStore.addEvent(context, "Tiden er gået - fyret er slukket");
            Notify.show(context, "Fyret er slukket", "Fyrtimeren stoppede fyret efter planen.");
        } catch (Stoker.StokerException exc) {
            TimerStore.setLastError(context, "Stop mislykkedes: " + exc.getMessage());
            TimerStore.addEvent(context,
                    "Stop mislykkedes (" + exc.getMessage() + ") - prøver igen om 15 s");
            Notify.show(context, "Kunne ikke slukke fyret",
                    exc.getMessage() + " - prøver igen om 15 sekunder.");
            AlarmScheduler.schedule(context, System.currentTimeMillis() + 15000L);
        }
    }
}
