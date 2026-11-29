package dk.fyrtimer.app;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * De målte optændinger og den model, der regner tiden ud fra dem.
 *
 * Hver optænding gemmes med varighed, top, stigning fra niveauet før
 * påfyldningen, vejr, fald i den første tid og antal varmtvandsaftapninger.
 * Tiden for en ny optænding vægtes efter, hvor meget den ligner de tidligere -
 * et halvt fyld og en kold, blæsende dag får dermed deres eget bud i stedet for
 * at blive blandet sammen med alle de andre.
 */
final class WoodModel {

    /** Én målt optænding. Felterne kan være NaN, hvis de ikke blev målt. */
    static final class Burn {
        double minutes;
        double peak = Double.NaN;
        double rise = Double.NaN;
        double outdoor = Double.NaN;
        double wind = Double.NaN;
        /** Fald i den første time efter toppen, °C pr. time (negativt). */
        double drift = Double.NaN;
        int draws;
    }

    /** Så mange optændinger huskes. */
    private static final int KEEP = 20;

    private WoodModel() {
    }

    static List<Burn> load(Context context) {
        List<Burn> out = new ArrayList<>();
        String raw = TimerStore.woodBurns(context);
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        String[] parts;
        if (raw.indexOf(';') >= 0) {
            parts = raw.split(";");
        } else if (raw.indexOf(':') >= 0) {
            // Gammelt format: kommasepareret liste af "varighed:top".
            parts = raw.split(",");
        } else {
            String[] fields = raw.split(",");
            parts = fields.length == 7 ? new String[]{raw} : fields;
        }
        for (String part : parts) {
            String text = part.trim();
            if (text.isEmpty()) {
                continue;
            }
            String[] fields = text.split(",");
            try {
                Burn burn = new Burn();
                if (fields.length >= 7) {
                    burn.minutes = Double.parseDouble(fields[0]);
                    burn.peak = Double.parseDouble(fields[1]);
                    burn.rise = Double.parseDouble(fields[2]);
                    burn.outdoor = Double.parseDouble(fields[3]);
                    burn.wind = Double.parseDouble(fields[4]);
                    burn.drift = Double.parseDouble(fields[5]);
                    burn.draws = Integer.parseInt(fields[6]);
                } else if (text.contains(":")) {
                    // Gammelt format: varighed:top
                    String[] old = text.split(":");
                    burn.minutes = Double.parseDouble(old[0]);
                    burn.peak = Double.parseDouble(old[1]);
                } else {
                    burn.minutes = Double.parseDouble(text);
                }
                if (burn.minutes >= 20 && burn.minutes <= 24 * 60) {
                    out.add(burn);
                }
            } catch (NumberFormatException ignored) {
                // Et ødelagt punkt må ikke blokere resten.
            }
        }
        return out;
    }

    static void add(Context context, Burn burn) {
        StringBuilder text = new StringBuilder(record(burn));
        List<Burn> previous = load(context);
        for (int i = 0; i < previous.size() && i < KEEP - 1; i++) {
            text.append(';').append(record(previous.get(i)));
        }
        TimerStore.setWoodBurns(context, text.toString());
    }

    private static String record(Burn burn) {
        return String.format(Locale.US, "%.0f,%.1f,%.1f,%.1f,%.1f,%.1f,%d",
                burn.minutes, burn.peak, burn.rise, burn.outdoor, burn.wind,
                burn.drift, burn.draws);
    }

    /** Sandsynlig varighed for en optænding med disse egenskaber. */
    static double predict(List<Burn> burns, double peak, double rise,
            double outdoor, double wind) {
        double sum = 0;
        double weight = 0;
        for (int i = 0; i < burns.size(); i++) {
            Burn burn = burns.get(i);
            // De nyeste optændinger vejer tungest.
            double w = burns.size() - i;
            w *= similarity(burn, peak, rise, outdoor, wind);
            sum += burn.minutes * w;
            weight += w;
        }
        return weight > 0 ? sum / weight : Double.NaN;
    }

    /** Hvor meget en tidligere optænding ligner den, der er i gang. */
    private static double similarity(Burn burn, double peak, double rise,
            double outdoor, double wind) {
        double score = 1.0;
        if (!Double.isNaN(burn.peak) && burn.peak > 0 && !Double.isNaN(peak)) {
            score *= Math.exp(-Math.abs(burn.peak - peak) / 6.0);
        }
        if (!Double.isNaN(burn.rise) && burn.rise > 0 && !Double.isNaN(rise)) {
            score *= Math.exp(-Math.abs(burn.rise - rise) / 10.0);
        }
        if (!Double.isNaN(burn.outdoor) && !Double.isNaN(outdoor)) {
            score *= Math.exp(-Math.abs(burn.outdoor - outdoor) / 10.0);
        }
        if (!Double.isNaN(burn.wind) && !Double.isNaN(wind)) {
            score *= Math.exp(-Math.abs(burn.wind - wind) / 5.0);
        }
        return Math.max(0.05, score);
    }

    /** Medianen af de målte varigheder. */
    static double median(List<Burn> burns) {
        double[] values = durations(burns);
        return values.length == 0 ? Double.NaN : percentile(values, 0.5);
    }

    /**
     * Spændet, de målte optændinger ligger i: 10 % og 90 %-fraktilen. Bruges
     * til at vise, hvor usikkert buddet er.
     */
    static double[] spread(List<Burn> burns) {
        double[] values = durations(burns);
        if (values.length < 3) {
            return null;
        }
        return new double[]{percentile(values, 0.1), percentile(values, 0.9)};
    }

    private static double[] durations(List<Burn> burns) {
        double[] values = new double[burns.size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = burns.get(i).minutes;
        }
        Arrays.sort(values);
        return values;
    }

    private static double percentile(double[] sorted, double share) {
        if (sorted.length == 0) {
            return Double.NaN;
        }
        if (sorted.length == 1) {
            return sorted[0];
        }
        double position = share * (sorted.length - 1);
        int low = (int) Math.floor(position);
        int high = (int) Math.ceil(position);
        double ratio = position - low;
        return sorted[low] + (sorted[high] - sorted[low]) * ratio;
    }

    /**
     * Rettelse efter, hvor hurtigt temperaturen falder nu i forhold til, hvad
     * de tidligere optændinger gjorde. Hurtigere fald giver kortere tid.
     */
    static double driftFactor(List<Burn> burns, double driftNow) {
        double sum = 0;
        int count = 0;
        for (Burn burn : burns) {
            if (!Double.isNaN(burn.drift) && burn.drift < -0.05) {
                sum += burn.drift;
                count++;
            }
        }
        if (count < 2 || Double.isNaN(driftNow) || driftNow >= -0.05) {
            return 1.0;
        }
        double typical = sum / count;
        double ratio = driftNow / typical;
        double factor = 1.0 + 0.6 * (ratio - 1.0);
        return Math.max(0.7, Math.min(1.3, factor));
    }

    /** Gennemsnitligt antal varmtvandsaftapninger pr. optænding. */
    static double averageDraws(List<Burn> burns) {
        if (burns.isEmpty()) {
            return Double.NaN;
        }
        double sum = 0;
        for (Burn burn : burns) {
            sum += burn.draws;
        }
        return sum / burns.size();
    }
}
