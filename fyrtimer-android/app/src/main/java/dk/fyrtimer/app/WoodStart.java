package dk.fyrtimer.app;

import android.content.Context;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * «Ret start»: flytter starten paa den fyring, der er i gang - og laerer af det.
 *
 * Ankeret bliver sat, naar temperaturen krydser graensen og begynder at stige.
 * Det sker pr. definition senere end optaendingen: natten til 6/12 blev fyret
 * taendt 22.30, men ankeret faldt 23.26 - 56 minutter for sent. Et tryk her
 * flytter starten til det tidspunkt, fyret faktisk blev taendt, og rettelsen
 * gemmes som en laerdom, saa de naeste ankere bliver sat samme sted.
 */
final class WoodStart {

    /** Mere end tre timer kan en rettelse ikke flytte ankeret. */
    static final int MAX_SHIFT = 180;

    private WoodStart() {
    }

    /**
     * Flytter starten med et antal minutter; negativ er tidligere.
     *
     * @return false, hvis der ikke er en fyring at rette.
     */
    static boolean shift(Context context, int minutes) {
        if (minutes == 0) {
            return false;
        }
        long start = TimerStore.woodEstimateJson(context).optLong("burn_start", 0L);
        return start > 0 && set(context, start + minutes * 60L);
    }

    /**
     * Saetter starten paa den fyring, der er i gang, til et bestemt
     * tidspunkt (sekunder). Det er den vej, kortet bruger.
     */
    static boolean set(Context context, long target) {
        JSONObject estimate = TimerStore.woodEstimateJson(context);
        long start = estimate.optLong("burn_start", 0L);
        if (start <= 0) {
            return false;
        }
        long now = System.currentTimeMillis() / 1000L;
        // Starten kan ikke ligge i fremtiden eller mere end atten timer tilbage.
        if (target > now) {
            target = now;
        }
        if (target < now - 18 * 3600L) {
            target = now - 18 * 3600L;
        }
        // Hvor mange minutter appen var for sen. Det er den vaerdi, der laeres.
        int moved = (int) Math.round((start - target) / 60.0);
        if (moved == 0) {
            return false;
        }
        // 5.36: laerdommen maales fra fyringens FOERSTE anker, ikke fra det
        // forrige tryk - ellers bliver frem-og-tilbage-tryk laert som smaating.
        long last = TimerStore.woodFixLast(context);
        long origin = start == last ? TimerStore.woodFixOrigin(context) : start;
        if (origin <= 0) {
            origin = start;
        }
        try {
            estimate.put("burn_start", target);
            // Resten af estimatet flytter med, saa kortet viser den nye tid med
            // det samme i stedet for foerst ved naeste tjek.
            if (estimate.has("total")) {
                estimate.put("total", Math.max(1, estimate.optDouble("total", 0) + moved));
            }
            if (estimate.has("min")) {
                long left = Math.round(Math.max(1, estimate.optDouble("min", 0) - moved));
                estimate.put("min", left);
                estimate.put("clock", now + left * 60L);
            }
            TimerStore.setWoodEstimate(context, estimate.toString());
        } catch (JSONException exc) {
            return false;
        }
        // Laasen og stigningsankeret hoerer til samme tidspunkt som starten.
        TimerStore.setWoodAnchorBurn(context, target);
        if (TimerStore.woodRiseAnchor(context) == start) {
            TimerStore.setWoodRiseAnchor(context, target);
        }
        // Et nyt udgangspunkt for reglen om, at tallet ikke maa stige.
        TimerStore.setWoodMin(context, target, 0);
        TimerStore.addWoodStartFix(context, origin,
                (int) Math.round((origin - target) / 60.0));
        TimerStore.setWoodFixLast(context, target);
        TimerStore.setWoodFixOrigin(context, origin);
        Diag.log(context, "braende;start;ret;fra=" + start + ";til=" + target
                + ";min=" + moved + ";net=" + Math.round((origin - target) / 60.0)
                + ";laert=" + TimerStore.woodStartShift(context));
        return true;
    }
}