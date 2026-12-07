package dk.fyrtimer.app;

/**
 * Stub af Secret til simuleringen. Paa telefonen krypteres vaerdierne med en
 * noegle i keystore; her gemmes de som klartekst, fordi simuleringen kun regner
 * paa temperaturer og ikke har nogen hemmeligheder.
 */
final class Secret {

    private Secret() {
    }

    static boolean isEncrypted(String value) {
        return false;
    }

    static String encrypt(String plain) {
        return plain;
    }

    static String decrypt(String stored) {
        return stored;
    }
}
