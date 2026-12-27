package dk.fyrtimer.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

/**
 * Baggrundsovervaagning: henter status med fast interval og advarer, hvis fyret
 * melder fejl, gaar ud af sig selv eller skifter til en tilstand der kraever
 * opsyn. Virker ogsaa naar appen er lukket.
 */
public class WatchReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                if (TimerStore.configured(appContext)) {
                    String raw = Stoker.controllerData(
                            TimerStore.user(appContext), TimerStore.password(appContext));
                    check(appContext, Controller.parse(raw));
                }
            } catch (Exception ignored) {
                // Netvaerksfejl: naeste planlagte tjek proever igen.
            } finally {
                reschedule(appContext);
                pending.finish();
            }
        }, "fyrtimer-watch").start();
    }

    /** Sammenligner med sidste tjek og advarer om fejl og uventede stop. */
    static void check(Context context, JSONObject controller) {
        // Beskeden faar samme friske vaerdi som overvaagningen ser.
        TempNotice.publish(context, controller);
        // Pillefyret taelles som startet, naar effekten ikke laengere er 0.
        PelletWatch.check(context, controller);
        PelletEstimate.sample(context, controller);
        // 6.21: "active" er sand, lige saa lenge fyret ikke staar i off
        // (state_14) - ogsaa i state_9, hvor "running" er false.
        boolean active = controller.has("active")
                ? controller.optBoolean("active", false)
                : controller.optBoolean("running", false);
        boolean alarm = controller.optBoolean("alarm", false);
        String code = controller.optString("state_code", "").replace("lng_state_", "state_");
        String label = controller.optString("state", "");
        boolean fault = alarm || "state_13".equals(code) || "state_46".equals(code);
        // Taendt, men ikke aktiv (temperaturen er opnaaet) og rensning er helt
        // normale tilstande og maa ikke udloese "fyret er gaaet ud".
        boolean idleOrService = "state_9".equals(code) || "state_43".equals(code);

        String previousCode = TimerStore.lastState(context);
        boolean known = TimerStore.lastRunningKnown(context);
        boolean wasRunning = TimerStore.lastRunning(context);

        if (!code.equals(previousCode) && !code.isEmpty()) {
            TimerStore.addEvent(context, "Fyret skiftede til: "
                    + (label.isEmpty() ? code : label));
        }

        if (fault) {
            if (!code.equals(TimerStore.alertedState(context))) {
                TimerStore.setAlertedState(context, code);
                Notify.showAlarm(context, "Fyret melder fejl",
                        label.isEmpty() ? "Fyret st\u00e5r i fejl - \u00e5bn appen." : label);
                TimerStore.addEvent(context, "Alarm fra fyret: "
                        + (label.isEmpty() ? code : label));
            }
        } else {
            TimerStore.setAlertedState(context, "");
            if (known && wasRunning && !active && !idleOrService && TimerStore.manual(context)) {
                Notify.showAlarm(context, "Fyret er g\u00e5et ud",
                        "Det stoppede af sig selv (" + label + "), selv om det k\u00f8rte manuelt.");
                TimerStore.addEvent(context, "Fyret stoppede af sig selv: " + label);
            }
        }

        TimerStore.setLastState(context, code, active);
    }

    /** S\u00e6tter det n\u00e6ste tjek, eller rydder det hvis overvaagningen er slaaet fra. */
    static void reschedule(Context context) {
        AlarmScheduler.cancelWatch(context);
        if (TimerStore.watchEnabled(context)) {
            long next = System.currentTimeMillis() + TimerStore.watchMinutes(context) * 60000L;
            AlarmScheduler.scheduleWatch(context, next);
        }
    }
}
