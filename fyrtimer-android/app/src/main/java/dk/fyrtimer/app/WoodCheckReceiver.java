package dk.fyrtimer.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;

import org.json.JSONObject;

/**
 * Henter kedeltemperaturen til brændefyr-estimatet - hvert minut, så længe
 * en fyring brænder, ellers hvert 5. Kaldes af alarmen og virker også, når
 * appen er lukket.
 */
public class WoodCheckReceiver extends BroadcastReceiver {

    /** Sat paa sikringsalarmen, saa tjekket ved, at det er den, der vakte det. */
    static final String EXTRA_SAFETY = "sikring";

    @Override
    public void onReceive(Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final Context appContext = context.getApplicationContext();
        final boolean safety = intent != null
                && intent.getBooleanExtra(EXTRA_SAFETY, false);
        new Thread(() -> {
            try {
                // 5.14: naeste alarm planlaegges FOER netvaerkskaldet, saa et
                // kald der hanger eller fejler ikke kan tage kaeden med sig.
                // Den planlaegges igen i finally, saa den ogsaa foelger dagens
                // maaling.
                WoodFire.reschedule(appContext);
                if (safety) {
                    Diag.log(appContext, "tjek;sikring=1");
                }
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
                        // Hopper og pillefyrets egen tilstand med ved hvert
                        // tjek, saa et forbrug kan ses uden appen aabnet.
                        Double hopper = number(controller, "hopper");
                        // 6.07: vejret med hvert minut, saa det kan ses, om
                        // buddet regnes med friske tal - og hvor gamle de er.
                        Diag.log(appContext, "baggrund;temp=" + Math.round(temp)
                                + ";kw=" + (kw == null ? "?" : Math.round(kw))
                                + ";hopper=" + (hopper == null ? "?" : hopper)
                                + ";" + Weather.forLog(appContext)
                                + ";braende=" + WoodFire.forLog(appContext));
                        logPlantOnce(appContext, controller);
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
                    logBatteryOnce(appContext);
                    // Aendringer i appens og fyrets indstillinger skal kunne ses
                    // i loggen, ogsaa naar de sker uden appen aabnet.
                    SettingsLog.check(appContext);
                    DayLog.check(appContext);
                    LogReminder.announceVersion(appContext);
                    LogReminder.check(appContext, safety);
                } catch (Exception ignored) {
                    // Et tjek er vigtigere end en paamindelse.
                }
                pending.finish();
            }
        }, "fyrtimer-wood").start();
    }

    /**
     * Fyrets feltnavne og anlaeggets indstillinger - én gang pr. version.
     * Kun telefonen kan hente dem, saa de skal staa i loggen og ikke i en besked.
     */
    private static void logPlantOnce(Context context, JSONObject controller) {
        if (BuildConfig.APP_VERSION.equals(TimerStore.plantLoggedVersion(context))) {
            return;
        }
        StringBuilder keys = new StringBuilder();
        java.util.Iterator<String> names = controller.keys();
        while (names.hasNext()) {
            if (keys.length() > 0) {
                keys.append(',');
            }
            keys.append(names.next());
        }
        Diag.log(context, "pille;noegler=" + keys);
        String user = TimerStore.user(context);
        String password = TimerStore.password(context);
        try {
            String under = Stoker.settingValue("boiler", "boiler.diff_under", user, password);
            String over = Stoker.settingValue("boiler", "boiler.diff_over", user, password);
            Diag.log(context, "pille;anlaeg;diff_under=" + text(under)
                    + ";diff_over=" + text(over)
                    + ";navne=boiler.diff_under,boiler.diff_over");
        } catch (Exception exc) {
            // Naeste tjek proever igen, til linjen staar der.
            Diag.log(context, "pille;anlaeg;nej;fejl=" + exc);
            return;
        }
        TimerStore.setPlantLoggedVersion(context, BuildConfig.APP_VERSION);
    }

    /**
     * Telefonens batteritilstand - én gang pr. version. Uden linjen kan det
     * ikke ses af loggen, om Android har undtaget appen, eller om et taet
     * tjek-interval bliver spist af producentens egen batteristyring.
     */
    private static void logBatteryOnce(Context context) {
        if (BuildConfig.APP_VERSION.equals(TimerStore.batteryLoggedVersion(context))) {
            return;
        }
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        boolean exempt = power != null
                && power.isIgnoringBatteryOptimizations(context.getPackageName());
        Diag.log(context, "batteri;undtaget=" + (exempt ? "ja" : "nej")
                + ";fabrikant=" + Build.MANUFACTURER
                + ";model=" + Build.MODEL
                + ";sdk=" + Build.VERSION.SDK_INT
                + ";stromspare=" + (power != null && power.isPowerSaveMode() ? "ja" : "nej")
                + ";alarmer=" + (AlarmScheduler.canScheduleExact(context)
                ? "praecise" : "uproecise"));
        TimerStore.setBatteryLoggedVersion(context, BuildConfig.APP_VERSION);
    }

    private static String text(String value) {
        return value == null || value.isEmpty() ? "-" : value.trim();
    }

    private static Double number(JSONObject json, String key) {
        if (json == null || !json.has(key) || json.isNull(key)) {
            return null;
        }
        double value = json.optDouble(key, Double.NaN);
        return Double.isNaN(value) ? null : value;
    }
}
