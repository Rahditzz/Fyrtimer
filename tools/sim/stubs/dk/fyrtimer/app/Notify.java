package dk.fyrtimer.app;

import android.content.Context;

/**
 * Stub af Notify til simuleringen. Simuleringen har ingen notifikationer - den
 * skriver sit resultat til terminalen i stedet.
 */
final class Notify {

    private Notify() {
    }

    static void showWood(Context context, String title, String text) {
        // Ingen notifikation i en simulering.
    }
}
