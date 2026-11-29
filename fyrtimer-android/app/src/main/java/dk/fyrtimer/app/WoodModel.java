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
 * påfyldningen, vejr, fald i den første time, antal varmtvandsaftapninger og
 * det bud, appen gav, da optændingen begyndte. Med få optændinger vægtes de
 * tidligere efter, hvor meget de ligner den aktuelle; med mange nok tilpasses
 * en lille lineær model, som også bruger faldet i den første time.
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
        /** Det bud appen gav, da optændingen begyndte, i minutter. */
        double predicted = Double.NaN;
    }

    /** Så mange optændinger huskes. */
    private static final int KEEP = 20;
    /** Så mange komplette optændinger kræver den lærte model. */
    private static final int LEARNED = 15;
    /** En optænding regnes for ramt, hvis buddet er inden for dette. */
    private static final int HIT_MINUTES = 20;
    private static final double HIT_SHARE = 0.2;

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
            parts = fields.length >= 7 ? new String[]{raw} : fields;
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
                    if (fields.length >= 8) {
                        burn.predicted = Double.parseDouble(fields[7]);
                    }
                } else if (text.contains(":")) {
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
        return String.format(Locale.US, "%.0f,%.1f,%.1f,%.1f,%.1f,%.1f,%d,%.0f",
                burn.minutes, burn.peak, burn.rise, burn.outdoor, burn.wind,
                burn.drift, burn.draws, burn.predicted);
    }

    /** Er der målt nok til, at den lærte model kan bruges? */
    static boolean learned(List<Burn> burns) {
        int count = 0;
        for (Burn burn : burns) {
            if (!Double.isNaN(burn.drift) && !Double.isNaN(burn.outdoor)
                    && !Double.isNaN(burn.wind) && !Double.isNaN(burn.peak)) {
                count++;
            }
        }
        return count >= LEARNED;
    }

    /** Sandsynlig varighed for en optænding med disse egenskaber. */
    static double predict(List<Burn> burns, double peak, double rise, double outdoor,
            double wind, double drift, int draws) {
        if (learned(burns)) {
            double[] means = means(burns);
            double[] coef = fit(burns, means);
            if (coef != null) {
                double[] x = features(peak, rise, outdoor, wind, drift, draws, means);
                double log = 0;
                for (int i = 0; i < coef.length; i++) {
                    log += coef[i] * x[i];
                }
                double minutes = Math.exp(log);
                if (minutes >= 20 && minutes <= 24 * 60) {
                    return minutes;
                }
            }
        }
        return weighted(burns, peak, rise, outdoor, wind);
    }

    /** Vægtet gennemsnit af de tidligere optændinger, der ligner mest. */
    private static double weighted(List<Burn> burns, double peak, double rise,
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

    private static double[] means(List<Burn> burns) {
        double[] means = new double[6];
        int count = 0;
        for (Burn burn : burns) {
            if (Double.isNaN(burn.peak) || Double.isNaN(burn.outdoor)
                    || Double.isNaN(burn.wind) || Double.isNaN(burn.drift)) {
                continue;
            }
            means[0] += burn.peak;
            means[1] += Double.isNaN(burn.rise) ? 0 : burn.rise;
            means[2] += burn.outdoor;
            means[3] += burn.wind;
            means[4] += burn.drift;
            means[5] += burn.draws;
            count++;
        }
        if (count == 0) {
            return means;
        }
        for (int i = 0; i < means.length; i++) {
            means[i] /= count;
        }
        return means;
    }

    private static double[] features(double peak, double rise, double outdoor,
            double wind, double drift, int draws, double[] means) {
        double p = Double.isNaN(peak) || peak <= 0 ? means[0] : peak;
        double r = Double.isNaN(rise) || rise <= 0 ? means[1] : rise;
        double o = Double.isNaN(outdoor) ? means[2] : outdoor;
        double w = Double.isNaN(wind) ? means[3] : wind;
        double d = Double.isNaN(drift) ? means[4] : drift;
        return new double[]{1,
                (p - means[0]) / 10.0,
                (r - means[1]) / 10.0,
                (o - means[2]) / 10.0,
                (w - means[3]) / 5.0,
                (d - means[4]) / 10.0,
                (draws - means[5]) / 2.0};
    }

    /** Mindste kvadraters tilpasning af log-varigheden med en let regularisering. */
    private static double[] fit(List<Burn> burns, double[] means) {
        int p = 7;
        double[][] a = new double[p][p];
        double[] y = new double[p];
        int count = 0;
        for (Burn burn : burns) {
            if (Double.isNaN(burn.peak) || Double.isNaN(burn.outdoor)
                    || Double.isNaN(burn.wind) || Double.isNaN(burn.drift)) {
                continue;
            }
            double[] x = features(burn.peak, burn.rise, burn.outdoor, burn.wind,
                    burn.drift, burn.draws, means);
            double target = Math.log(Math.max(20, burn.minutes));
            for (int i = 0; i < p; i++) {
                for (int j = 0; j < p; j++) {
                    a[i][j] += x[i] * x[j];
                }
                y[i] += x[i] * target;
            }
            count++;
        }
        if (count < LEARNED) {
            return null;
        }
        for (int i = 1; i < p; i++) {
            a[i][i] += 0.5;
        }
        return solve(a, y);
    }

    /** Løser et ligningssystem med gauss-elimination. Null hvis det ikke kan løses. */
    private static double[] solve(double[][] matrix, double[] right) {
        int n = right.length;
        double[][] a = new double[n][n + 1];
        for (int i = 0; i < n; i++) {
            System.arraycopy(matrix[i], 0, a[i], 0, n);
            a[i][n] = right[i];
        }
        for (int col = 0; col < n; col++) {
            int pivot = col;
            for (int row = col + 1; row < n; row++) {
                if (Math.abs(a[row][col]) > Math.abs(a[pivot][col])) {
                    pivot = row;
                }
            }
            if (Math.abs(a[pivot][col]) < 1e-9) {
                return null;
            }
            double[] swap = a[col];
            a[col] = a[pivot];
            a[pivot] = swap;
            for (int row = 0; row < n; row++) {
                if (row == col) {
                    continue;
                }
                double ratio = a[row][col] / a[col][col];
                for (int k = col; k <= n; k++) {
                    a[row][k] -= ratio * a[col][k];
                }
            }
        }
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            out[i] = a[i][n] / a[i][i];
        }
        return out;
    }

    /** Medianen af de målte varigheder. */
    static double median(List<Burn> burns) {
        double[] values = durations(burns);
        return values.length == 0 ? Double.NaN : percentile(values, 0.5);
    }

    /** Spændet i de målte varigheder: 10 % og 90 %-fraktilen. */
    static double[] spread(List<Burn> burns) {
        double[] values = durations(burns);
        if (values.length < 3) {
            return null;
        }
        return new double[]{percentile(values, 0.1), percentile(values, 0.9)};
    }

    /**
     * Hvor meget buddene plejer at ramme ved siden af, som 10 % og 90 %
     * fraktiler af den relative fejl. Null indtil der er mindst tre bud at
     * måle på.
     */
    static double[] errorBand(List<Burn> burns) {
        List<Double> errors = new ArrayList<>();
        for (Burn burn : burns) {
            if (!Double.isNaN(burn.predicted) && burn.predicted >= 20) {
                errors.add(burn.minutes / burn.predicted - 1.0);
            }
        }
        if (errors.size() < 3) {
            return null;
        }
        double[] values = new double[errors.size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = errors.get(i);
        }
        Arrays.sort(values);
        return new double[]{percentile(values, 0.1), percentile(values, 0.9)};
    }

    /** Hvor mange af de seneste bud der ramte inden for tolerancen. */
    static int[] hits(List<Burn> burns) {
        int total = 0;
        int hits = 0;
        for (Burn burn : burns) {
            if (Double.isNaN(burn.predicted) || burn.predicted < 20) {
                continue;
            }
            total++;
            double allowed = Math.max(HIT_MINUTES, burn.predicted * HIT_SHARE);
            if (Math.abs(burn.minutes - burn.predicted) <= allowed) {
                hits++;
            }
            if (total >= 10) {
                break;
            }
        }
        return new int[]{hits, total};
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
     * de tidligere optændinger gjorde. Bruges kun, indtil den lærte model kan
     * tage faldet med som en egenskab.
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
