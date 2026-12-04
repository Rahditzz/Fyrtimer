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
                    String raw = Stoker.controllerData(
                            TimerStore.user(appContext), TimerStore.password(appContext));
                    JSONObject controller = Controller.parse(raw);
                    Double temp = number(controller, "boiler_temp");
                    Double kw = number(controller, "output_kw");
                    Double dhw = number(controller, "dhw_temp");
                    if (temp != null) {
                        if (WoodFire.needsHistory(appContext)) {
                            try {
                                JSONObject chart = WoodFire.chart(
                                        TimerStore.user(appContext),
                                        TimerStore.password(appContext));
                                if (chart != null) {
                                    WoodFire.seed(appContext,
                                            chart.optJSONArray("series"), temp);
                                }
                            } catch (Exception ignored) {
                                // Uden historik regnes der paa egne maalinger.
                            }
                            // Ogsaa et mislykket forsoeg taeler, saa grafen ikke
                            // hentes ved hvert eneste tjek.
                            TimerStore.setWoodSeededAt(appContext,
                                    System.currentTimeMillis() / 1000L);
                        }
                        WoodFire.sample(appContext, temp, true,
                                kw == null ? Double.NaN : kw,
                                dhw == null ? Double.NaN : dhw,
                                controller.optString("state_code", ""),
                                number(controller, "output_pct"),
                                number(controller, "hopper"),
                                number(controller, "hopper_consumption_24h"));
                        // Opdaterer også den faste besked, så tiden til brændet
                        // er frisk uden at appen skal åbnes.
                        TempNotice.publish(appContext, controller);
                        // Samme friske tal afgør, om pillefyret er begyndt at brænde.
                        PelletWatch.check(appContext, controller);
                        PelletEstimate.sample(appContext, controller);
                        // Loggen daekker ogsaa de tjek, der koerer uden appen aaben.
                        Diag.log(appContext, "baggrund;temp=" + Math.round(temp)
                                + ";kw=" + (kw == null ? "?" : Math.round(kw))
                                + ";braende=" + WoodFire.forLog(appContext));
                    }
                }
            } catch (Exception exc) {
                // Netværksfejl: næste planlagte tjek prøver igen.
                Diag.log(appContext, "baggrund;fejl=" + exc);
            } finally {
                WoodFire.reschedule(appContext);
                // Paamindelsen ligger efter maalingen og i sin egen try/catch,
                // saa den hverken forsinker eller kan stoppe et tjek.
                try {
                    // Det foerste tjek efter en ny version skriver versionen i
                    // loggen, saa et hvilket som helst tjek viser, hvad der koerer.
                    // En ny version melder sig selv, saa en opdatering ikke skal
                    // vente paa nattens afsendelse. Er den allerede meldt, goer
                    // kaldet ingenting.
                    Diag.logVersionOnce(appContext);
                    LogReminder.announceVersion(appContext);
                    LogReminder.check(appContext);
                } catch (Exception ignored) {
                    // Et tjek er vigtigere end en paamindelse.
                }
                pending.finish();
            }
        }, "fyrtimer-wood").start();
    }

    private static Double number(JSONObject json, String key) {
        if (json == null || !json.has(key) || json.isNull(key)) {
            return null;
        }
        double value = json.optDouble(key, Double.NaN);
        return Double.isNaN(value) ? null : value;
    }
}
