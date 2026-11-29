package dk.fyrtimer.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

/**
 * Henter kedeltemperaturen til brændefyr-estimatet - hvert 5. minut, mens
 * temperaturen falder, ellers hvert 10. Kaldes af alarmen og virker også, når
 * appen er lukket.
 */
public class WoodCheckReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                if (TimerStore.woodOn(appContext) && TimerStore.configured(appContext)) {
                    String user = TimerStore.user(appContext);
                    String password = TimerStore.password(appContext);
                    String raw = Stoker.controllerData(user, password);
                    JSONObject controller = Controller.parse(raw);
                    refreshDiffUnder(appContext, user, password);
                    Double temp = number(controller, "boiler_temp");
                    Double wanted = number(controller, "boiler_temp_wanted");
                    if (temp != null) {
                        WoodFire.sample(appContext, temp,
                                wanted == null ? Double.NaN : wanted, true);
                    }
                }
            } catch (Exception ignored) {
                // Netværksfejl: næste planlagte tjek prøver igen.
            } finally {
                WoodFire.reschedule(appContext);
                pending.finish();
            }
        }, "fyrtimer-wood").start();
    }

    /**
     * Pillefyret starter ved setpunkt minus differens under. Den læses én gang
     * i døgnet, så estimatet kan regne frem til det punkt, hvor det overtager.
     */
    private static void refreshDiffUnder(Context context, String user, String password) {
        if (System.currentTimeMillis() - TimerStore.woodDiffAt(context) < 24 * 3600 * 1000L) {
            return;
        }
        try {
            String value = Stoker.settingValue("boiler", "boiler.diff_under", user, password);
            int diff = (int) Math.round(Double.parseDouble(value.trim().replace(",", ".")));
            if (diff > 0 && diff < 60) {
                TimerStore.setWoodDiffUnder(context, diff);
            }
        } catch (Exception ignored) {
            // Uden svar prøves der igen ved næste tjek.
        }
    }

    private static Double number(JSONObject json, String key) {
        if (json == null || !json.has(key) || json.isNull(key)) {
            return null;
        }
        double value = json.optDouble(key, Double.NaN);
        return Double.isNaN(value) ? null : value;
    }
}
