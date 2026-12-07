package dk.fyrtimer.app;

import android.content.Context;

/**
 * Stub af AlarmScheduler til simuleringen. Simuleringen driver tiden selv, saa
 * der skal ikke saettes alarmer - de ville ogsaa kraeve Androids AlarmManager.
 */
final class AlarmScheduler {

    private AlarmScheduler() {
    }

    static void scheduleWood(Context context, long atMillis) {
        // Ingen alarm i en simulering.
    }

    static void cancelWood(Context context) {
        // Ingen alarm i en simulering.
    }

    static void scheduleSafety(Context context, long atMillis) {
        // Ingen alarm i en simulering.
    }
}
