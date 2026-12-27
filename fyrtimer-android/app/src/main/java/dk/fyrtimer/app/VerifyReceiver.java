package dk.fyrtimer.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

/**
 * Tjekker om en taend/sluk-kommando faktisk virkede.
 *
 * Naar appen har sendt "taend", kontrolleres det efter halvandet minut, at
 * fyret virkelig koerer - og omvendt ved stop. Fejler det, kommer der en
 * alarm, saa man ikke tror fyret koerer, naar det ikke goer.
 */
public class VerifyReceiver extends BroadcastReceiver {

    private static final long START_DELAY = 90_000L;
    private static final long STOP_DELAY = 120_000L;
    private static final long MAX_RETRY = 10 * 60 * 1000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                check(appContext);
            } finally {
                pending.finish();
            }
        }, "fyrtimer-verify").start();
    }

    static void scheduleStart(Context context) {
        schedule(context, "start", START_DELAY);
    }

    static void scheduleStop(Context context) {
        schedule(context, "stop", STOP_DELAY);
    }

    private static void schedule(Context context, String kind, long delay) {
        long at = System.currentTimeMillis() + delay;
        TimerStore.setPendingCheck(context, kind, at);
        AlarmScheduler.scheduleVerify(context, at);
    }

    static void cancel(Context context) {
        TimerStore.clearPendingCheck(context);
        AlarmScheduler.cancelVerify(context);
    }

    static void check(Context context) {
        String kind = TimerStore.pendingCheckKind(context);
        if (kind.isEmpty()) {
            return;
        }
        if (!TimerStore.configured(context)) {
            cancel(context);
            return;
        }
        try {
            JSONObject controller = Controller.parse(
                    Stoker.controllerData(TimerStore.user(context), TimerStore.password(context)));
            String label = controller.optString("state", "");
            String shown = label.isEmpty() ? "ukendt status" : label;
            String code = controller.optString("state_code", "").replace("lng_state_", "state_");
            // 6.21: on/off foelger fyrets tilstand, ikke "running". Fyret er
            // taendt i state_9 (temperaturen er opnaaet), og kun state_14 er
            // slukket (off). Mangler tilstanden, bruges running som foer.
            boolean idleState = "state_9".equals(code) || "state_23".equals(code)
                    || "state_24".equals(code);
            boolean active = controller.has("active")
                    ? controller.optBoolean("active", false)
                    : controller.optBoolean("running", false) && !idleState
                            && !"state_14".equals(code);

            cancel(context);

            if ("start".equals(kind)) {
                // Ogsaa naar fyret staar taendt men ikke aktivt (temperaturen er
                // opnaaet), virkede starten - der skal ikke lyde en alarm.
                if (active) {
                    TimerStore.addEvent(context, "Start bekr\u00e6ftet: " + shown);
                } else {
                    TimerStore.addEvent(context, "Start kunne ikke bekr\u00e6ftes: " + shown);
                    Notify.showAlarm(context, "Fyret startede ikke",
                            "Fyret k\u00f8rer ikke, selv om start blev sendt (" + shown
                                    + "). Tjek fyret i appen.");
                }
            } else {
                if (active) {
                    TimerStore.addEvent(context, "Stop kunne ikke bekr\u00e6ftes: " + shown);
                    Notify.showAlarm(context, "Fyret stoppede ikke",
                            "Fyret k\u00f8rer stadig (" + shown + "). Pr\u00f8v at slukke igen i appen.");
                } else {
                    TimerStore.addEvent(context, "Stop bekr\u00e6ftet: " + shown);
                }
            }
        } catch (Exception exc) {
            // Netvaerksfejl: proev en gang mere, men giv ikke op i det uendelige.
            long scheduled = TimerStore.pendingCheckAt(context);
            if (System.currentTimeMillis() - scheduled < MAX_RETRY) {
                AlarmScheduler.scheduleVerify(context, System.currentTimeMillis() + 120_000L);
            } else {
                TimerStore.clearPendingCheck(context);
                TimerStore.addEvent(context, "Kunne ikke bekr\u00e6fte start/stop: " + exc.getMessage());
            }
        }
    }
}
