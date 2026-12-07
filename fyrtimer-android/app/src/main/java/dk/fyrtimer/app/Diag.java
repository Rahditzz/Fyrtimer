package dk.fyrtimer.app;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Kort log over de beslutninger appen tager, så et skævt estimat kan forklares
 * bagefter i stedet for at gætte.
 *
 * Loggen ligger i appens eget område, har et loft, og forlader aldrig telefonen
 * af sig selv - den bliver kun sendt, når man selv kopierer, deler eller trykker
 * "Send log til GitHub". Adgangskoden skrives aldrig i loggen.
 *
 * Når loftet nås, flyttes filen til fyrtimer-log.1.txt og en ny startes. Der
 * slettes altså intet: den ældste halvdel forsvandt før, og det var altid
 * optændingen, der lå der.
 */
final class Diag {

    private static final String FILE_NAME = "fyrtimer-log.txt";
    /** Den forrige fil efter en rotation. Der findes aldrig mere end to. */
    private static final String OLD_NAME = "fyrtimer-log.1.txt";
    /** Loft for den aktuelle fil; når det nås, roteres der i stedet for at slette. */
    private static final long MAX_BYTES = 1024L * 1024L;
    private static final Object LOCK = new Object();
    /** Sidste linje, så gentagne statuskald i samme sekund ikke skrives flere gange. */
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

    /**
     * 5.61: skriver en helt ny log i stedet for at tilføje til den. Bruges når
     * en backup fra en anden telefon lægges ind, så historikken fortsætter i
     * stedet for at starte forfra midt i en fil. Skrives til en midlertidig
     * fil og flyttes på plads, så en afbrudt skrivning ikke ødelægger loggen.
     */
    static void replace(Context context, String text) {
        synchronized (LOCK) {
            File file = file(context);
            File tmp = new File(context.getFilesDir(), FILE_NAME + ".ny");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write((text == null ? "" : text).getBytes("UTF-8"));
            } catch (Exception ignored) {
                tmp.delete();
                return;
            }
            if (!tmp.renameTo(file)) {
                tmp.delete();
            }
            lastLine = null;
        }
    }

    private static File oldFile(Context context) {
        return new File(context.getFilesDir(), OLD_NAME);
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
            // Kun status og tryk gentages i samme sekund. En begivenhed må ikke
            // forsvinde, fordi den tilfældigvis ligner den foregående linje.
            if (repeated(line) && line.equals(lastLine) && now - lastAt < REPEAT_MS) {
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
                rotate(context, file);
            }
            lastLine = line;
            lastAt = now;
        }
    }

    /** De linjer, der godt må afdubles, fordi de er tilstande og ikke hændelser. */
    private static boolean repeated(String line) {
        return line.startsWith("status;") || line.startsWith("tryk;");
    }

    /**
     * Flytter den fulde log til .1 og starter en ny fil med en linje om, hvad
     * der blev flyttet. Lykkes flytningen ikke, bliver filen liggende og der
     * prøves igen ved næste linje - intet går tabt af den grund.
     */
    private static void rotate(Context context, File file) {
        long size = file.length();
        String started = firstStamp(file);
        File old = oldFile(context);
        //noinspection ResultOfMethodCallIgnored
        old.delete();
        if (!file.renameTo(old)) {
            return;
        }
        lastLine = null;
        log(context, "log;roteret;fil=" + OLD_NAME + ";til=" + (size / 1024L) + "kB"
                + (started.isEmpty() ? "" : ";startet=" + started));
        log(context, "log;start;fil=2;fra=" + nowStamp());
    }

    /** Tidsstempelet på filens første linje, eller tom tekst. */
    private static String firstStamp(File file) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            String line = in.readLine();
            if (line != null && line.length() >= 19) {
                return line.substring(0, 19);
            }
        } catch (IOException | RuntimeException ignored) {
            // Uden tidsstempel skrives rotationen bare uden.
        }
        return "";
    }

    private static String nowStamp() {
        synchronized (STAMP) {
            return STAMP.format(new Date());
        }
    }

    /** Sammenhængende tekst: den roterede fil først, så den aktuelle. */
    static String read(Context context) {
        synchronized (LOCK) {
            return text(oldFile(context)) + text(file(context));
        }
    }

    /**
     * Uddraget til "Kopiér log": kun de sidste timer, og med en linje der
     * fortæller, hvor mange linjer der blev udeladt. Linjen skrives ikke i
     * filen, så den ikke ligger og gentager sig selv.
     */
    static String readLast(Context context, long hours) {
        String all = read(context);
        long since = System.currentTimeMillis() - hours * 3600000L;
        StringBuilder kept = new StringBuilder();
        int omitted = 0;
        int count = 0;
        for (String line : all.split("\n")) {
            if (line.isEmpty()) {
                continue;
            }
            long at = stamp(line);
            if (at > 0 && at < since) {
                omitted++;
                continue;
            }
            kept.append(line).append('\n');
            count++;
        }
        kept.append(nowStamp()).append(";log;vist=").append(hours).append("t;linjer=")
                .append(count).append(";udeladt=").append(omitted).append('\n');
        return kept.toString();
    }

    /** Tidsstempelet i starten af en linje, i millisekunder. */
    private static long stamp(String line) {
        if (line.length() < 19) {
            return 0L;
        }
        try {
            synchronized (STAMP) {
                return STAMP.parse(line.substring(0, 19)).getTime();
            }
        } catch (ParseException ignored) {
            return 0L;
        }
    }

    private static String text(File file) {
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

    static void clear(Context context) {
        synchronized (LOCK) {
            //noinspection ResultOfMethodCallIgnored
            file(context).delete();
            //noinspection ResultOfMethodCallIgnored
            oldFile(context).delete();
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

    /** Begge filer lagt sammen, saa tallet foelger det, der faktisk ligger. */
    static long size(Context context) {
        File file = file(context);
        File old = oldFile(context);
        return (file.exists() ? file.length() : 0L)
                + (old.exists() ? old.length() : 0L);
    }

    /**
     * Skriver versionen én gang pr. installation - og hvor mange fyringer og
     * fyldmaerkede maalinger appen har at regne med.
     *
     * Uden den kan et enkelt tjek i loggen ikke vise, om den nye version
     * faktisk kom paa telefonen, og saa maa man gætte ud fra en manuel
     * afsendelse.
     */
    static boolean logVersionOnce(Context context) {
        try {
            if (BuildConfig.APP_VERSION.equals(TimerStore.loggedVersion(context))) {
                return false;
            }
            TimerStore.setLoggedVersion(context, BuildConfig.APP_VERSION);
            List<WoodModel.Burn> burns = WoodModel.load(context);
            int fill = 0;
            for (WoodModel.Burn burn : burns) {
                if (!Double.isNaN(burn.fill)) {
                    fill++;
                }
            }
            log(context, "app;version=" + BuildConfig.APP_VERSION
                    + ";kode=" + BuildConfig.VERSION_CODE
                    + ";burns=" + burns.size() + ";fyld=" + fill);
            return true;
        } catch (Exception ignored) {
            // En versionslinje maa ikke kunne stoppe et tjek.
            return false;
        }
    }
}
