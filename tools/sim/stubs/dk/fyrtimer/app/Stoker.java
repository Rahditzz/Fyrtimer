package dk.fyrtimer.app;

import org.json.JSONObject;

/**
 * Stub af Stoker til simuleringen. Grafen bruges kun, naar appen laerer af
 * StokerClouds egne doegn; i en simulering er kurven den eneste historik, saa
 * her hentes der intet.
 */
final class Stoker {

    private Stoker() {
    }

    static final class StokerException extends Exception {
        private static final long serialVersionUID = 1L;

        StokerException(String message) {
            super(message);
        }
    }

    static JSONObject chartSeries(String user, String password, int hours) throws StokerException {
        return null;
    }
}
