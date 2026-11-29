package dk.fyrtimer.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Gemmer den sidste ubehandlede fejl, saa den kan ses i Status bagefter.
 *
 * Naar en exception ikke fanges, lukker Android appen med det samme, og der er
 * ingen mulighed for at vise noget i selve appen. Fejlen skrives derfor til
 * SharedPreferences, foer den gives videre til Androids egen behandling - og
 * vises saa naeste gang appen aabnes.
 */
final class CrashLog {

    private static final String FILE = "fyrtimer-crash";
    private static final String KEY = "last_error";
    private static final int MAX_CHARS = 900;
    private static final Locale DANISH = new Locale("da", "DK");

    private CrashLog() {
    }

    /** Sætter en handler, der gemmer fejlen og derefter lader Android crashe som den plejer. */
    static void install(Context context) {
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                save(app, thread, throwable);
            } catch (Throwable ignored) {
                // En fejl her maa ikke skjule den oprindelige fejl.
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable);
            }
        });
    }

    private static void save(Context context, Thread thread, Throwable throwable) {
        StringWriter buffer = new StringWriter();
        throwable.printStackTrace(new PrintWriter(buffer));
        String trace = buffer.toString();
        if (trace.length() > MAX_CHARS) {
            trace = trace.substring(0, MAX_CHARS) + " …";
        }
        String when = new SimpleDateFormat("d/M HH:mm", DANISH).format(new Date());
        String text = "· " + when + " · " + thread.getName() + "\n" + trace;
        prefs(context).edit().putString(KEY, text).apply();
        // Ogsaa i loggen, saa fejlen kan ses sammen med det, der skete foer den.
        Diag.log(context, "crash;" + thread.getName() + ";" + trace);
    }

    /** Fejlen som tekst, eller tom hvis der ikke er nogen. */
    static String last(Context context) {
        return prefs(context).getString(KEY, "");
    }

    static void clear(Context context) {
        prefs(context).edit().remove(KEY).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
