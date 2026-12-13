package dk.fyrtimer.app;

import android.content.Context;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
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
    /**
     * 5.85: hvor laenge temperaturen skal ligge under graensen, foer alarmen
     * maa ringe. 13. dec kl. 10.52 stod kedlen paa 59,7 K, fordi stroemmen var
     * vaek - fem minutter senere var den 66 K igen, og alarmen havde ringet
     * til ingen nytte. Et aegte koldt fyr ringer derfor ti minutter senere end
     * foer; et stroemsvigt ringer slet ikke.
     */
    private static final int DWELL_MINUTES = 10;

    private TempAlarm() {
    }

    static void check(Context context, Double boilerTemp) {
        if (boilerTemp == null || !TimerStore.tempAlarm(context)) {
            return;
        }
        int threshold = TimerStore.tempThreshold(context);
        boolean armed = TimerStore.tempAlarmArmed(context);
        boolean quiet = quietNow(context);
        if (quiet && TimerStore.tempRinging(context)) {
            // Stille-tiden begyndte, mens alarmen ringede. Lyden stopper nu, og
            // alarmen bliver sat til at ringe igen, naar vinduet er slut.
            silence(context);
            armed = TimerStore.tempAlarmArmed(context);
        }
        if (boilerTemp < threshold) {
            // 5.85: klokken startes ved den foerste maaling under graensen, og
            // alarmen venter, til den har holdt i DWELL_MINUTES.
            long now = System.currentTimeMillis();
            long since = TimerStore.tempBelowAt(context);
            if (since <= 0 || since > now) {
                TimerStore.setTempBelowAt(context, now);
                Diag.log(context, "alarm;dyk;temp=" + Math.round(boilerTemp)
                        + ";graense=" + threshold + ";venter=" + DWELL_MINUTES + "min");
                return;
            }
            if (now - since < DWELL_MINUTES * 60000L) {
                return;
            }
        } else if (TimerStore.tempBelowAt(context) != 0) {
            // Temperaturen er over graensen igen: dykket var ikke en kold kedel.
            TimerStore.setTempBelowAt(context, 0L);
            Diag.log(context, "alarm;dyk;slut;temp=" + Math.round(boilerTemp)
                    + ";graense=" + threshold);
        }
        if (boilerTemp < threshold && armed) {
            if (quiet) {
                hold(context, boilerTemp, threshold);
                return;
            }
            TimerStore.setTempAlarmArmed(context, false);
            if (!TimerStore.tempRinging(context)) {
                // Alarmen skal kunne findes i loggen bagefter, ogsaa naar den ringer om natten.
                Diag.log(context, "alarm;ring;grund=lav;temp=" + Math.round(boilerTemp)
                        + ";graense=" + threshold
                        + ";lyd=" + TimerStore.tempSound(context));
                TimerStore.addEvent(context, "Lav temperatur: " + Math.round(boilerTemp) + " \u00b0C");
                ring(context, "Lav fyr-temperature",
                        "Kedeltemperaturen er " + Math.round(boilerTemp)
                                + " \u00b0C - under din gr\u00e6nse p\u00e5 " + threshold
                                + " \u00b0C. Afvis alarmen, eller snooze den 15, 30 eller 60 minutter.");
            }
        } else if (boilerTemp >= threshold + HYSTERESE && !armed) {
            TimerStore.setTempAlarmArmed(context, true);
            // Et nyt dyk skal kunne skrives i loggen, ogsaa hvis det kommer i stille-tiden.
            TimerStore.setTempQuietLogged(context, false);
        }
    }

    /** Sætter alarmen i gang; den bliver ved, til den afvises eller snoozes. */
    static void ring(Context context, String title, String text) {
        TimerStore.setTempRinging(context, true);
        TimerStore.clearSnooze(context);
        TimerStore.setTempQuietLogged(context, false);
        AlarmScheduler.cancelTempSnooze(context);
        Notify.clearSnooze(context);
        Notify.clearQuiet(context);
        AlarmSoundService.start(context, title, text);
    }

    /** Afviser alarmen: lyden stopper, og der advares ikke igen for dette dyk. */
    static void dismiss(Context context) {
        boolean wasRinging = TimerStore.tempRinging(context);
        boolean wasSnoozed = TimerStore.snoozeUntil(context) > 0;
        stop(context);
        TimerStore.setTempQuietLogged(context, false);
        if (wasRinging || wasSnoozed) {
            Diag.log(context, "alarm;afvist;ringede=" + (wasRinging ? "ja" : "nej")
                    + ";snoozet=" + (wasSnoozed ? "ja" : "nej"));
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
        Diag.log(context, "alarm;snooze=" + span + "min;til=" + clock(until));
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
        if (quietNow(context)) {
            // En snooze, der loeber ud i stille-tiden, maa ikke vaekke nogen.
            TimerStore.setTempAlarmArmed(context, true);
            hold(context, temp, threshold);
            TimerStore.addEvent(context, "Snooze slut - stille-tid, alarmen venter");
            return;
        }
        String text = temp == null
                ? "Snoozen er slut, og temperaturen kunne ikke hentes - husk fyret."
                : "Snoozen er slut. Kedeltemperaturen er " + Math.round(temp)
                        + " \u00b0C - stadig under din gr\u00e6nse p\u00e5 " + threshold + " \u00b0C.";
        Diag.log(context, "alarm;ring;grund=snooze;temp="
                + (temp == null ? "?" : String.valueOf(Math.round(temp)))
                + ";graense=" + threshold);
        ring(context, "Lav fyr-temperature", text);
        TimerStore.addEvent(context, "Snooze slut - alarmen ringer igen");
    }

    /** Stopper lyd og beskeder uden at logge det som en afvisning. */
    static void stop(Context context) {
        AlarmSoundService.stop(context);
        Notify.clearRinging(context);
        Notify.clearSnooze(context);
        Notify.clearQuiet(context);
        TimerStore.setTempRinging(context, false);
        TimerStore.clearSnooze(context);
        AlarmScheduler.cancelTempSnooze(context);
    }

    /** Bruges når alarmen slås fra, eller der logges ud. */
    static void clearAll(Context context) {
        stop(context);
        TimerStore.setTempAlarmArmed(context, true);
        TimerStore.setTempQuietLogged(context, false);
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
        // Begynder stille-tiden, mens alarmen ringer, skal lyden stoppe der.
        AlarmScheduler.cancelQuiet(context);
        long quietAt = nextQuietStart(context);
        if (quietAt > 0L) {
            AlarmScheduler.scheduleQuiet(context, quietAt);
        }
    }

    /**
     * Om alarmen skal vaere lydloes lige nu. Vinduet maa gerne gaa over midnat;
     * staar de to klokkeslaet ens, er der ingen stille-tid.
     */
    static boolean quietNow(Context context) {
        if (!TimerStore.tempQuiet(context)) {
            return false;
        }
        int from = TimerStore.tempQuietFrom(context);
        int to = TimerStore.tempQuietTo(context);
        if (from == to) {
            return false;
        }
        Calendar calendar = Calendar.getInstance();
        int now = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE);
        return from < to ? (now >= from && now < to) : (now >= from || now < to);
    }

    /** Stille-tiden begyndte: en alarm der ringer nu, skal ikke vaekke nogen. */
    static void quietStart(Context context) {
        if (!TimerStore.tempAlarm(context) || !quietNow(context)) {
            return;
        }
        if (TimerStore.tempRinging(context)) {
            silence(context);
        }
    }

    /** Stopper lyden uden at afvise alarmen: den ringer igen efter stille-tiden. */
    private static void silence(Context context) {
        AlarmSoundService.stop(context);
        Notify.clearRinging(context);
        TimerStore.setTempRinging(context, false);
        // Armeret igen, saa den ringer, naar vinduet slutter, hvis det er koldt endnu.
        TimerStore.setTempAlarmArmed(context, true);
        Diag.log(context, "alarm;stille;lyd=stop;grund=stille-tid");
        TimerStore.addEvent(context, "Alarmen blev lydl\u00f8s - stille-tid");
    }

    /**
     * Temperaturalarm i stille-tiden: ingen lyd, ingen vibration og ingen taendt
     * skaerm - kun en stille besked. Alarmen forbliver armeret, saa den ringer,
     * naar vinduet slutter, hvis temperaturen stadig er for lav.
     */
    private static void hold(Context context, Double temp, int threshold) {
        String reading = temp == null
                ? "Temperaturen kunne ikke hentes"
                : "Kedeltemperaturen er " + Math.round(temp) + " \u00b0C";
        String text = reading + " - under din gr\u00e6nse p\u00e5 " + threshold
                + " \u00b0C. Alarmen er lydl\u00f8s til kl. "
                + hhmm(TimerStore.tempQuietTo(context))
                + ", og ringer igen hvis den stadig er for lav.";
        // 5.82: beskeden blev sendt ved HVERT tjek. 13. dec gav det fire
        // linjer i loggen paa to minutter. Nu sendes den, naar et nyt dyk
        // begynder, naar temperaturen har flyttet sig 2 K, eller naar der er
        // gaaet en time - saa teksten ikke bliver gammel.
        int nu = temp == null ? Integer.MIN_VALUE : (int) Math.round(temp);
        int sidst = TimerStore.tempQuietTemp(context);
        long sidstAt = TimerStore.tempQuietAt(context);
        boolean nytDyk = !TimerStore.tempQuietLogged(context);
        boolean flyttet = nu != Integer.MIN_VALUE && sidst != Integer.MIN_VALUE
                && Math.abs(nu - sidst) >= 2;
        boolean foraeldet = System.currentTimeMillis() - sidstAt >= 60 * 60 * 1000L;
        if (nytDyk || flyttet || foraeldet) {
            Notify.quiet(context, "Stille-tid: lav temperatur", text);
            TimerStore.setTempQuietPosted(context, nu);
        }
        if (nytDyk) {
            TimerStore.setTempQuietLogged(context, true);
            Diag.log(context, "alarm;stille;temp="
                    + (temp == null ? "?" : String.valueOf(Math.round(temp)))
                    + ";graense=" + threshold
                    + ";fra=" + hhmm(TimerStore.tempQuietFrom(context))
                    + ";til=" + hhmm(TimerStore.tempQuietTo(context)));
            TimerStore.addEvent(context, (temp == null
                    ? "Temperatur mangler"
                    : "Lav temperatur: " + Math.round(temp) + " \u00b0C") + " (lydl\u00f8s)");
        }
    }

    /** Naeste gang stille-tiden begynder, eller 0 hvis den er slaaet fra. */
    private static long nextQuietStart(Context context) {
        if (!TimerStore.tempQuiet(context)) {
            return 0L;
        }
        int from = TimerStore.tempQuietFrom(context);
        int to = TimerStore.tempQuietTo(context);
        if (from == to) {
            return 0L;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, from / 60);
        calendar.set(Calendar.MINUTE, from % 60);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        if (calendar.getTimeInMillis() <= System.currentTimeMillis()) {
            calendar.add(Calendar.DAY_OF_YEAR, 1);
        }
        return calendar.getTimeInMillis();
    }

    /** Minutter efter midnat som "07:30". */
    private static String hhmm(int minutes) {
        int value = ((minutes % 1440) + 1440) % 1440;
        return String.format(Locale.US, "%02d:%02d", value / 60, value % 60);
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
