package dk.fyrtimer.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

/**
 * Henter temperaturen i baggrunden og advarer, hvis den er under grænsen.
 * Kaldes af alarmen med den valgte interval og virker også når appen er lukket.
 */
public class TempCheckReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                if (TimerStore.tempAlarm(appContext) && TimerStore.configured(appContext)) {
                    String raw = Stoker.controllerData(
                            TimerStore.user(appContext), TimerStore.password(appContext));
                    TempAlarm.check(appContext, number(Controller.parse(raw), "boiler_temp"));
                }
            } catch (Exception ignored) {
                // Netværksfejl: næste planlagte tjek prøver igen.
            } finally {
                TempAlarm.reschedule(appContext);
                pending.finish();
            }
        }, "fyrtimer-temp").start();
    }

    private static Double number(JSONObject json, String key) {
        if (json == null || !json.has(key) || json.isNull(key)) {
            return null;
        }
        double value = json.optDouble(key, Double.NaN);
        return Double.isNaN(value) ? null : value;
    }
}
