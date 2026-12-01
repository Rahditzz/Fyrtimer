package dk.fyrtimer.app;

import android.content.Context;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Følger pillefyret fra statuskald til statuskald: tilstandsskift, effekt og
 * forbrug. Alt skrives i loggen, så et skævt estimat kan forklares bagefter i
 * stedet for at gætte.
 *
 * Effekten sammenlignes med det forrige statuskald, så beskeden kommer én gang
 * pr. opstart - også når appen er lukket og tjekket kører i baggrunden.
 */
final class PelletWatch {

    /** Effekt over denne værdi regnes som pillefyr, der brænder. */
    private static final double RUNNING_KW = 0.1;
    /** Så længe i drift før et forbrug, der ikke stiger, er en fejl. */
    private static final long CONSUMPTION_WAIT = 15 * 60L;

    private PelletWatch() {
    }

    /**
     * Kaldes hver gang fyrets status er hentet. Synkroniseret, saa appen og
     * baggrundstjekket ikke begge ser det samme skift og giver to beskeder.
     */
    static synchronized void check(Context context, JSONObject controller) {
        if (controller == null) {
            return;
        }
        String code = stateCode(controller);
        state(context, code);
        effect(context, controller);
        consumption(context, controller, code);
    }

    /** Tilstandsskiftet skrives med begge koder, saa rækkefølgen kan følges. */
    private static void state(Context context, String code) {
        if (code.isEmpty()) {
            return;
        }
        String previous = TimerStore.lastStateCode(context);
        if (code.equals(previous)) {
            return;
        }
        TimerStore.setLastStateCode(context, code);
        Diag.log(context, "pille;tilstand=" + (previous.isEmpty() ? "?" : previous)
                + "\u2192" + code);
    }

    /** Effekten: start og stop skrives i loggen, start giver ogsaa en besked. */
    private static void effect(Context context, JSONObject controller) {
        double kw = number(controller, "output_kw");
        if (Double.isNaN(kw)) {
            return;
        }
        double previous = TimerStore.lastOutputKw(context);
        TimerStore.setLastOutputKw(context, kw);
        // Den første måling siger intet om, hvornår fyret startede.
        if (previous < 0) {
            return;
        }
        String value = String.format(Locale.getDefault(), "%.1f", kw);
        if (previous <= RUNNING_KW && kw > RUNNING_KW) {
            Diag.log(context, "pille;start;kw=" + value);
            Notify.show(context, "Pillefyret er tændt",
                    "Fyret brænder nu piller - effekten er " + value + " kW.");
            TimerStore.addEvent(context, "Pillefyret begyndte at brænde (" + value + " kW)");
        } else if (previous > RUNNING_KW && kw <= RUNNING_KW) {
            Diag.log(context, "pille;stop;");
        }
    }

    /**
     * Forbruget følges gennem en driftsperiode: hvad der blev brugt, og hvordan
     * beholdningen flyttede sig. Stiger forbruget ikke, mens fyret kører, er
     * det en fejl der skal staa i loggen - ikke noget der skal ties ihjel.
     */
    private static void consumption(Context context, JSONObject controller, String code) {
        double level = number(controller, "hopper");
        double used = number(controller, "hopper_consumption_24h");
        boolean drift = "state_5".equals(code) || "state_7".equals(code);
        long now = System.currentTimeMillis() / 1000L;
        if (drift) {
            if (TimerStore.driftAt(context) == 0L) {
                TimerStore.setDriftAt(context, now);
                TimerStore.setDriftLevel(context, level);
                TimerStore.setDriftUsed(context, used);
                TimerStore.setDriftWarned(context, false);
                Diag.log(context, "pille;drift;niveau=" + text(level)
                        + ";forbrug=" + text(used));
                return;
            }
            if (TimerStore.driftWarned(context)
                    || now - TimerStore.driftAt(context) < CONSUMPTION_WAIT) {
                return;
            }
            double start = TimerStore.driftUsed(context);
            TimerStore.setDriftWarned(context, true);
            if (!Double.isNaN(used) && !Double.isNaN(start) && used <= start) {
                Diag.log(context, "pille;fejl=forbrug;staar=" + text(used)
                        + ";efter=" + ((now - TimerStore.driftAt(context)) / 60L) + "min");
            }
            return;
        }
        if (TimerStore.driftAt(context) == 0L) {
            return;
        }
        double startLevel = TimerStore.driftLevel(context);
        double startUsed = TimerStore.driftUsed(context);
        StringBuilder line = new StringBuilder("pille;forbrug");
        if (!Double.isNaN(used) && !Double.isNaN(startUsed)) {
            line.append("=+").append(text(used - startUsed));
        }
        if (!Double.isNaN(level) && !Double.isNaN(startLevel)) {
            line.append(";niveau=").append(text(startLevel)).append("\u2192").append(text(level));
        }
        line.append(";min=").append((now - TimerStore.driftAt(context)) / 60L);
        Diag.log(context, line.toString());
        TimerStore.setDriftAt(context, 0L);
    }

    private static double number(JSONObject json, String key) {
        if (json == null || !json.has(key) || json.isNull(key)) {
            return Double.NaN;
        }
        return json.optDouble(key, Double.NaN);
    }

    private static String text(double value) {
        return Double.isNaN(value) ? "-" : String.format(Locale.US, "%.1f", value);
    }

    /** Tilstanden som "state_5", uanset om fyret skriver "lng_state_5". */
    private static String stateCode(JSONObject controller) {
        String code = controller.optString("state_code", "");
        return code == null ? "" : code.replace("lng_state_", "state_");
    }
}
