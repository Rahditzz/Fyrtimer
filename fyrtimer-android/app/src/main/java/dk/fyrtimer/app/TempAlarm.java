package dk.fyrtimer.app;

import android.content.Context;

/**
 * Advarer når kedeltemperaturen falder under den valgte grænse.
 *
 * Der advares kun én gang pr. dyk: alarmen "armeres" igen, når temperaturen er
 * kommet 2 grader over grænsen, så man ikke får beskeder i ét væk.
 */
final class TempAlarm {

    private static final int HYSTERESE = 2;

    private TempAlarm() {
    }

    static void check(Context context, Double boilerTemp) {
        if (boilerTemp == null || !TimerStore.tempAlarm(context)) {
            return;
        }
        int threshold = TimerStore.tempThreshold(context);
        boolean armed = TimerStore.tempAlarmArmed(context);
        if (boilerTemp < threshold && armed) {
            TimerStore.setTempAlarmArmed(context, false);
            String text = "Kedeltemperaturen er " + Math.round(boilerTemp)
                    + " \u00b0C - under din gr\u00e6nse p\u00e5 " + threshold + " \u00b0C.";
            TimerStore.addEvent(context, "Lav temperatur: " + Math.round(boilerTemp) + " \u00b0C");
            Notify.showAlarm(context, "Lav fyr-temperature", text);
        } else if (boilerTemp >= threshold + HYSTERESE && !armed) {
            TimerStore.setTempAlarmArmed(context, true);
        }
    }

    /** Sætter det næste baggrundstjek, eller rydder det hvis alarmen er slået fra. */
    static void reschedule(Context context) {
        AlarmScheduler.cancelTempCheck(context);
        if (TimerStore.tempAlarm(context)) {
            long next = System.currentTimeMillis() + TimerStore.tempCheckMinutes(context) * 60000L;
            AlarmScheduler.scheduleTempCheck(context, next);
        }
    }
}
