package dk.fyrtimer.app;

import android.content.Context;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Advarer når kedeltemperaturen falder under den valgte grænse.
 *
 * Alarmen ringer med lyd og vibration, indtil den bliver afvist eller snoozet
 * 15, 30 eller 60 minutter - ogsaa naar appen er lukket. Der advares kun én
 * gang pr. dyk: alarmen "armeres" igen, når temperaturen er kommet 2 grader
 * over grænsen, så man ikke får beskeder i ét væk.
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
            if (!TimerStore.tempRinging(context)) {
                TimerStore.addEvent(context, "Lav temperatur: " + Math.round(boilerTemp) + " \u00b0C");
                ring(context, "Lav fyr-temperature",
                        "Kedeltemperaturen er " + Math.round(boilerTemp)
                                + " \u00b0C - under din gr\u00e6nse p\u00e5 " + threshold
                                + " \u00b0C. Afvis alarmen, eller snooze den 15, 30 eller 60 minutter.");
            }
        } else if (boilerTemp >= threshold + HYSTERESE && !armed) {
            TimerStore.setTempAlarmArmed(context, true);
        }
    }

    /** Sætter alarmen i gang; den bliver ved, til den afvises eller snoozes. */
    static void ring(Context context, String title, String text) {
        TimerStore.setTempRinging(context, true);
        TimerStore.clearSnooze(context);
        AlarmScheduler.cancelTempSnooze(context);
        Notify.clearSnooze(context);
        AlarmSoundService.start(context, title, text);
    }

    /** Afviser alarmen: lyden stopper, og der advares ikke igen for dette dyk. */
    static void dismiss(Context context) {
        boolean wasRinging = TimerStore.tempRinging(context);
        boolean wasSnoozed = TimerStore.snoozeUntil(context) > 0;
        stop(context);
        if (wasRinging || wasSnoozed) {
            TimerStore.addEvent(context, "Temperaturalarmen blev afvist");
        }
    }

    /** Stopper lyden nu og ringer igen om det valgte antal minutter. */
    static void snooze(Context context, int minutes) {
        int span = Math.max(5, Math.min(180, minutes));
        stop(context);
        long until = System.currentTimeMillis() + span * 60000L;
        TimerStore.setSnoozeUntil(context, until);
        AlarmScheduler.scheduleTempSnooze(context, until);
        Notify.snoozed(context, "Temperaturalarm snoozet",
                "Alarmen ringer igen om " + span + " minutter (" + clock(until)
                        + "), hvis temperaturen stadig er for lav.");
        TimerStore.addEvent(context, "Temp-alarm snoozet i " + span + " min.");
    }

    /** Kaldes når snoozen er udløbet: ringer igen, hvis fyret ikke er kommet i gang. */
    static void snoozeExpired(Context context) {
        if (TimerStore.snoozeUntil(context) <= 0) {
            return;
        }
        TimerStore.clearSnooze(context);
        Notify.clearSnooze(context);
        if (!TimerStore.tempAlarm(context) || TimerStore.tempRinging(context)) {
            return;
        }
        int threshold = TimerStore.tempThreshold(context);
        Double temp = null;
        if (TimerStore.configured(context)) {
            try {
                String raw = Stoker.controllerData(
                        TimerStore.user(context), TimerStore.password(context));
                temp = number(Controller.parse(raw), "boiler_temp");
            } catch (Exception ignored) {
                // Uden svar fra fyret ringes der alligevel - det var aftalen.
            }
        }
        if (temp != null && temp >= threshold) {
            TimerStore.setTempAlarmArmed(context, true);
            TimerStore.addEvent(context, "Snoozen sluttede - temperaturen er "
                    + Math.round(temp) + " \u00b0C");
            return;
        }
        String text = temp == null
                ? "Snoozen er slut, og temperaturen kunne ikke hentes - husk fyret."
                : "Snoozen er slut. Kedeltemperaturen er " + Math.round(temp)
                        + " \u00b0C - stadig under din gr\u00e6nse p\u00e5 " + threshold + " \u00b0C.";
        ring(context, "Lav fyr-temperature", text);
        TimerStore.addEvent(context, "Snooze slut - alarmen ringer igen");
    }

    /** Stopper lyd og beskeder uden at logge det som en afvisning. */
    static void stop(Context context) {
        AlarmSoundService.stop(context);
        Notify.clearRinging(context);
        Notify.clearSnooze(context);
        TimerStore.setTempRinging(context, false);
        TimerStore.clearSnooze(context);
        AlarmScheduler.cancelTempSnooze(context);
    }

    /** Bruges når alarmen slås fra, eller der logges ud. */
    static void clearAll(Context context) {
        stop(context);
        TimerStore.setTempAlarmArmed(context, true);
    }

    /** Sætter det næste baggrundstjek, eller rydder det hvis alarmen er slået fra. */
    static void reschedule(Context context) {
        AlarmScheduler.cancelTempCheck(context);
        if (!TimerStore.tempAlarm(context)) {
            // Slås alarmen fra, må en alarm der ringer nu, ikke blive ved.
            stop(context);
            return;
        }
        long now = System.currentTimeMillis();
        long snoozeUntil = TimerStore.snoozeUntil(context);
        if (snoozeUntil > now) {
            AlarmScheduler.scheduleTempSnooze(context, snoozeUntil);
        } else if (snoozeUntil > 0) {
            TimerStore.clearSnooze(context);
            Notify.clearSnooze(context);
        }
        AlarmScheduler.scheduleTempCheck(context,
                now + TimerStore.tempCheckMinutes(context) * 60000L);
    }

    private static String clock(long atMillis) {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(atMillis));
    }

    private static Double number(JSONObject json, String key) {
        if (json == null || !json.has(key) || json.isNull(key)) {
            return null;
        }
        double value = json.optDouble(key, Double.NaN);
        return Double.isNaN(value) ? null : value;
    }
}
