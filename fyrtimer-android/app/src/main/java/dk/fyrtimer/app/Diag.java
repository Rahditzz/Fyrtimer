package dk.fyrtimer.app;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Kort log over de beslutninger appen tager, så et skævt estimat kan forklares
 * bagefter i stedet for at gætte.
 *
 * Loggen ligger i appens eget område, har et loft, og forlader aldrig telefonen
 * af sig selv - den bliver kun sendt, når man selv kopierer eller deler den.
 * Adgangskoden skrives aldrig i loggen.
 */
final class Diag {

    private static final String FILE_NAME = "fyrtimer-log.txt";
    /** Loft for filen; den ældste halvdel smides væk, når det nås. */
    private static final long MAX_BYTES = 200L * 1024L;
    private static final long KEEP_BYTES = 100L * 1024L;
    private static final Object LOCK = new Object();
    /** Sidste linje, så gentagne kald i samme sekund ikke skrives flere gange. */
    private static String lastLine;
    private static long lastAt;
    private static final long REPEAT_MS = 30000L;
    private static final SimpleDateFormat STAMP =
            new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);

    private Diag() {
    }

    static File file(Context context) {
        return new File(context.getFilesDir(), FILE_NAME);
    }

    /** Skriver én linje: tidsstempel og så det, der blev besluttet. */
    static void log(Context context, String line) {
        if (context == null || line == null || line.isEmpty()) {
            return;
        }
        String stamp;
        synchronized (STAMP) {
            stamp = STAMP.format(new Date());
        }
        byte[] data = (stamp + ";" + line.replace('\n', ' ').replace('\r', ' ') + "\n")
                .getBytes(StandardCharsets.UTF_8);
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            // Status hentes baade fra intervallet og naar appen kommer frem; naar
            // svaret er det samme, skal loggen ikke have fire ens linjer.
            if (line.equals(lastLine) && now - lastAt < REPEAT_MS) {
                return;
            }
            File file = file(context);
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write(data);
            } catch (IOException | RuntimeException ignored) {
                // En log der ikke kan skrives, må ikke vælte appen.
                return;
            }
            if (file.length() > MAX_BYTES) {
                trim(file);
            }
            lastLine = line;
            lastAt = now;
        }
    }

    /** Beholder den nyeste del af filen, startende ved en hel linje. */
    private static void trim(File file) {
        byte[] kept;
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long start = Math.max(0, in.length() - KEEP_BYTES);
            in.seek(start);
            if (start > 0) {
                in.readLine();
            }
            int size = (int) (in.length() - in.getFilePointer());
            kept = new byte[Math.max(0, size)];
            in.readFully(kept);
        } catch (IOException | RuntimeException ignored) {
            return;
        }
        try (FileOutputStream out = new FileOutputStream(file, false)) {
            out.write(kept);
        } catch (IOException | RuntimeException ignored) {
            // Så bliver filen bare trimmet næste gang.
        }
    }

    /** Hele loggen som tekst, eller tom hvis der ikke er noget endnu. */
    static String read(Context context) {
        synchronized (LOCK) {
            File file = file(context);
            if (!file.exists() || file.length() == 0) {
                return "";
            }
            try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
                byte[] data = new byte[(int) in.length()];
                in.readFully(data);
                return new String(data, StandardCharsets.UTF_8);
            } catch (IOException | RuntimeException ignored) {
                return "";
            }
        }
    }

    static void clear(Context context) {
        synchronized (LOCK) {
            //noinspection ResultOfMethodCallIgnored
            file(context).delete();
        }
    }

    static int lines(Context context) {
        String text = read(context);
        if (text.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                count++;
            }
        }
        return text.endsWith("\n") ? count : count + 1;
    }

    /** Antal maalinger i en semikolonsepareret liste. */
    static int count(String list) {
        if (list == null || list.isEmpty()) {
            return 0;
        }
        int count = 1;
        for (int i = 0; i < list.length(); i++) {
            if (list.charAt(i) == ';') {
                count++;
            }
        }
        return count;
    }

    static long size(Context context) {
        File file = file(context);
        return file.exists() ? file.length() : 0L;
    }
}
