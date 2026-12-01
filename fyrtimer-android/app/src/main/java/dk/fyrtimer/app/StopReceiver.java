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
        if (TimerStore.forceMode(context)) {
            // Tving-tilstand: differens under sættes tilbage, fyret må selv stoppe.
            String original = TimerStore.forceOriginal(context);
            try {
                boolean confirmed = Stoker.restoreDiffUnder(TimerStore.user(context),
                        TimerStore.password(context), original);
                TimerStore.clearTimer(context);
                Diag.log(context, "tving;slut;grund=tid;stop=nej;diff=0\u2192" + original
                        + ";bekraeftet=" + (confirmed ? "ja" : "nej"));
                TimerStore.addEvent(context, confirmed
                        ? "Tiden er gået - tving-tilstanden er slut"
                        : "Tiden er gået - tving-tilstanden er slut (vaerdien kunne ikke bekraeftes)");
                Notify.showStatus(context, "Tving-tilstand slut", "Fyret kører videre på normal drift.");
            } catch (Stoker.StokerException exc) {
                TimerStore.setLastError(context, "Afslutning mislykkedes: " + exc.getMessage());
                TimerStore.addEvent(context, "Afslutning af tving-tilstand mislykkedes ("
                        + exc.getMessage() + ") - prøver igen om 15 s");
                Notify.show(context, "Kunne ikke afslutte tving-tilstanden",
                        exc.getMessage() + " - prøver igen om 15 sekunder.");
                AlarmScheduler.schedule(context, System.currentTimeMillis() + 15000L);
            }
            return;
        }
        try {
            Stoker.stop(TimerStore.user(context), TimerStore.password(context));
            TimerStore.clearTimer(context);
            Diag.log(context, "stop;grund=tid");
            TimerStore.addEvent(context, "Tiden er gået - fyret er slukket");
            Notify.showStatus(context, "Fyret er slukket", "Fyrtimeren stoppede fyret efter planen.");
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
