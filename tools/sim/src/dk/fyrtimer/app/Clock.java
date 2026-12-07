package dk.fyrtimer.app;

/**
 * Det styrbare ur. Appens kode kalder Clock.now() i stedet for
 * System.currentTimeMillis() / 1000, naar kilderne er kopieret ind i
 * simuleringsbygget (se build.sh). Default er den rigtige tid, saa forskellen
 * kun findes i kopien.
 */
final class Clock {

    /** -1 betyder "brug den rigtige tid". */
    private static long fixed = -1L;

    private Clock() {
    }

    static void set(long seconds) {
        fixed = seconds;
    }

    static void reset() {
        fixed = -1L;
    }

    static long now() {
        return fixed >= 0 ? fixed : System.currentTimeMillis() / 1000L;
    }
}
