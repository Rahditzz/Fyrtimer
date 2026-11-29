package dk.fyrtimer.app;

import android.content.Context;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Besked når pillefyret begynder at brænde piller: effekten går fra 0 kW til
 * en målbar værdi. Et brændefyr giver 0 kW, så den skelner selv mellem de to.
 *
 * Der sammenlignes med effekten ved det forrige tjek, så beskeden kommer én
 * gang pr. opstart - også når appen er lukket og tjekket kører i baggrunden.
 */
final class PelletWatch {

    /** Effekt over denne værdi regnes som pillefyr, der brænder. */
    private static final double RUNNING_KW = 0.1;

    private PelletWatch() {
    }

    /**
     * Kaldes hver gang fyrets status er hentet. Synkroniseret, saa appen og
     * baggrundstjekket ikke begge ser det samme skift og giver to beskeder.
     */
    static synchronized void check(Context context, JSONObject controller) {
        if (controller == null || !controller.has("output_kw") || controller.isNull("output_kw")) {
            return;
        }
        double kw = controller.optDouble("output_kw", Double.NaN);
        if (Double.isNaN(kw)) {
            return;
        }
        double previous = TimerStore.lastOutputKw(context);
        TimerStore.setLastOutputKw(context, kw);
        // Den første måling siger intet om, hvornår fyret startede.
        if (previous < 0) {
            return;
        }
        if (previous <= RUNNING_KW && kw > RUNNING_KW) {
            String effect = String.format(Locale.getDefault(), "%.1f", kw);
            Notify.show(context, "Pillefyret er tændt",
                    "Fyret brænder nu piller - effekten er " + effect + " kW.");
            TimerStore.addEvent(context, "Pillefyret begyndte at brænde (" + effect + " kW)");
        }
    }
}
