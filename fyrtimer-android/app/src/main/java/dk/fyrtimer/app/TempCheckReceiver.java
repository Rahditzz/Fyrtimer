package dk.fyrtimer.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

/**
 * Henter temperaturen i baggrunden og advarer, hvis den er under grænsen.
 * Kaldes af alarmen med den valgte interval og virker også når appen er lukket.
 * Samme modtager bruges til at vække den snoozede alarm igen.
 */
public class TempCheckReceiver extends BroadcastReceiver {

    /** Snoozen er udløbet - alarmen skal til at ringe igen. */
    static final String ACTION_SNOOZE = "dk.fyrtimer.app.TEMP_SNOOZE";
    /** Stille-tiden begynder - en alarm der ringer nu, skal tie stille. */
    static final String ACTION_QUIET = "dk.fyrtimer.app.TEMP_QUIET";

    @Override
    public void onReceive(Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final Context appContext = context.getApplicationContext();
        final boolean snoozeExpired = intent != null && ACTION_SNOOZE.equals(intent.getAction());
        final boolean quietStart = intent != null && ACTION_QUIET.equals(intent.getAction());
        new Thread(() -> {
            try {
                if (snoozeExpired) {
                    // Snoozen henter selv temperaturen og ringer, hvis den er for lav.
                    TempAlarm.snoozeExpired(appContext);
                } else if (quietStart) {
                    // Stille-tiden begyndte: en alarm der ringer, skal ikke vaekke nogen.
                    TempAlarm.quietStart(appContext);
                } else if (TimerStore.tempAlarm(appContext) && TimerStore.configured(appContext)) {
                    String raw = Stoker.controllerData(
                            TimerStore.user(appContext), TimerStore.password(appContext));
                    TempAlarm.check(appContext, number(Controller.parse(raw), "boiler_temp"));
                }
            } catch (Exception exc) {
                // Et tjek der ikke kunne hentes, kan være en manglende alarm -
                // det skal stå i loggen, ikke ties ihjel.
                String text = exc.getMessage();
                Diag.log(appContext, "alarm;tjek=fejl;"
                        + (text == null || text.isEmpty() ? exc.getClass().getSimpleName() : text));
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
