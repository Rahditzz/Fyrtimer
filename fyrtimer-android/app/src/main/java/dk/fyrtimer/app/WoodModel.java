package dk.fyrtimer.app;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * De målte optændinger og den model, der regner tiden ud fra dem.
 *
 * Hver optænding gemmes med varighed, top, stigning, vejr, fald i den første
 * time, varmtvandsaftapninger, det bud appen gav, hvornår den blev målt,
 * stigningens hastighed og temperaturforløbet gennem optændingen. Forløbet
 * gør det muligt at lære, hvor langt en optænding typisk er nået, når
 * temperaturen er faldet til et bestemt niveau - altså at lære gennem hele
 * optændingen og ikke kun af dens slutning.
 *
 * Er der få optændinger, vægtes de tidligere efter lighed og alder. Er der
 * mange nok, tilpasses en lille lineær model, men kun hvis den er bedre end
 * vægtningen på de optændinger, den ikke selv har set.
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
        /**
         * Sand når {@link #predicted} er det bud, appen faktisk viste. Et bud,
         * der er regnet ud fra den færdige fyring, må ikke rette skævheden.
         * Gemmes ikke med fyringen.
         */
        boolean shownBud;
        /** Hvornår optændingen begyndte. */
        long at;
        /** Hvor hurtigt temperaturen steg ved påfyldningen, °C pr. minut. */
        double fill = Double.NaN;
        /** Temperaturen lige før optændingen - altså hvor koldt fyret stod. */
        double start = Double.NaN;
        /** Slutningen blev fundet, fordi kurven fladede ud - ikke ved et fald. */
        boolean flat;
        /**
         * 5.59: det rolige bud, fyringen gav, da den havde en form (mindst
         * 180 min inde). Det foerste bud er et gennemsnit og kan ikke skelne
         * en kort fra en lang fyring; det rolige kan. NaN = findes ikke.
         */
        double ro = Double.NaN;
        /** Temperaturen ved 10, 20 ... 90 % af optændingen, 0-1 af faldet. */
        final double[] progress = new double[9];
    }

    /** Så mange optændinger huskes. */
    private static final int KEEP = 40;
    /** Så mange komplette optændinger kræver den lærte model. */
    static final int LEARN_COUNT = 15;
    /** En optænding regnes for ramt, hvis buddet er inden for dette. */
    private static final int HIT_MINUTES = 20;
    private static final double HIT_SHARE = 0.2;
    /** Gamle optændinger vejer mindre: halveringstid i dage. */
    private static final double HALF_LIFE_DAYS = 45;

    private WoodModel() {
    }

    static List<Burn> load(Context context) {
        return parse(TimerStore.woodBurns(context));
    }

    /**
     * 5.64: samme tolkning, men fra en raa tekst. Baade indstillingerne og en
     * backup-fil har fyringerne som en streng, saa antallet kan taelles uden at
     * gaa omkring telefonen - og der er kun ét sted, formatet kendes.
     */
    static List<Burn> parse(String raw) {
        List<Burn> out = new ArrayList<>();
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
                    if (fields.length >= 9) {
                        burn.at = Long.parseLong(fields[8]);
                    }
                    if (fields.length >= 10) {
                        burn.fill = Double.parseDouble(fields[9]);
                    }
                    if (fields.length >= 11) {
                        String[] curve = fields[10].split("\\|");
                        for (int i = 0; i < burn.progress.length && i < curve.length; i++) {
                            burn.progress[i] = Double.parseDouble(curve[i]);
                        }
                    }
                    if (fields.length >= 12) {
                        burn.start = Double.parseDouble(fields[11]);
                    }
                    if (fields.length >= 13) {
                        burn.flat = Integer.parseInt(fields[12]) != 0;
                    }
                    if (fields.length >= 14) {
                        burn.ro = Double.parseDouble(fields[13]);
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

    /** Sand naar der allerede er en optænding, der begyndte senere. */
    static boolean known(List<Burn> burns, long start) {
        for (Burn burn : burns) {
            if (burn.at == start) {
                return true;
            }
        }
        return false;
    }

    private static String record(Burn burn) {
        StringBuilder curve = new StringBuilder();
        for (int i = 0; i < burn.progress.length; i++) {
            if (i > 0) {
                curve.append('|');
            }
            curve.append(String.format(Locale.US, "%.2f", burn.progress[i]));
        }
        return String.format(Locale.US,
                "%.0f,%.1f,%.1f,%.1f,%.1f,%.1f,%d,%.0f,%d,%.1f,%s,%.1f,%d,%.0f",
                burn.minutes, burn.peak, burn.rise, burn.outdoor, burn.wind,
                burn.drift, burn.draws, burn.predicted, burn.at, burn.fill, curve,
                burn.start, burn.flat ? 1 : 0, burn.ro);
    }

    /**
     * Den gemte optænding, der dækker samme fyring - eller null. Baade start
     * og slutning sammenlignes, saa en delt fyring ikke bliver gemt som to.
     */
    static Burn findNear(List<Burn> burns, long start, long end) {
        for (Burn burn : burns) {
            long burnEnd = burn.at + Math.round(burn.minutes * 60.0);
            if (Math.abs(burn.at - start) <= 30 * 60L
                    || Math.abs(burnEnd - end) <= 15 * 60L) {
                return burn;
            }
        }
        return null;
    }

    /** Fjerner en målt optænding, fx når den er målt forkert. */
    static boolean remove(Context context, Burn burn) {
        List<Burn> burns = load(context);
        for (int i = 0; i < burns.size(); i++) {
            if (burns.get(i).at == burn.at && burns.get(i).minutes == burn.minutes) {
                burns.remove(i);
                StringBuilder text = new StringBuilder();
                for (Burn kept : burns) {
                    if (text.length() > 0) {
                        text.append(';');
                    }
                    text.append(record(kept));
                }
                TimerStore.setWoodBurns(context, text.toString());
                return true;
            }
        }
        return false;
    }

    /** Fjerner den nyeste målte optænding og returnerer den, eller null. */
    static Burn removeLast(Context context) {
        List<Burn> burns = load(context);
        if (burns.isEmpty()) {
            return null;
        }
        Burn newest = burns.get(0);
        for (Burn burn : burns) {
            if (burn.at > newest.at) {
                newest = burn;
            }
        }
        return remove(context, newest) ? newest : null;
    }

    /** Er der målt nok til, at den lærte model kan bruges? */
    static boolean learned(List<Burn> burns) {
        return complete(burns).size() >= LEARN_COUNT && linearWins(burns);
    }

    /**
     * Optændinger, der er målt nok til at indgå i modellen. Vejret kræves ikke:
     * grafen fra StokerCloud har ingen vejrdata, og et manglende vejr bliver
     * erstattet af gennemsnittet i {@link #features}. Før blev de kasseret, så
     * en fyring, der blev lært fra grafen, aldrig kunne tælle med.
     */
    private static List<Burn> complete(List<Burn> burns) {
        List<Burn> out = new ArrayList<>();
        for (Burn burn : burns) {
            if (!Double.isNaN(burn.drift) && !Double.isNaN(burn.peak)) {
                out.add(burn);
            }
        }
        return out;
    }

    /** Hvor mange optændinger modellen reelt har at regne på. */
    static int completeCount(List<Burn> burns) {
        return complete(burns).size();
    }

    /**
     * Den laengste fyring, appen har maalt, eller NaN hvis der ikke er maalt
     * nogen. Bruges som loft over, hvor langt en fremskrivning maa straekke
     * fyringen: en naesten vandret kurve giver ellers sytten timer.
     */
    static double longest(List<Burn> burns) {
        double best = Double.NaN;
        for (Burn burn : complete(burns)) {
            if (Double.isNaN(best) || burn.minutes > best) {
                best = burn.minutes;
            }
        }
        return best;
    }

    /** Sandsynlig varighed for en optænding med disse egenskaber. */
    static double predict(List<Burn> burns, double peak, double rise, double start,
            double outdoor, double wind, double drift, int draws) {
        // 5.69: en glemt kaldesti må ikke give det lave tal, så den gamle
        // signatur regner som en fyring uden målt kurve.
        return predict(burns, peak, rise, start, outdoor, wind, drift, draws, false);
    }

    /**
     * 5.69: samme bud, men med visheden om, hvorvidt fyringen har en målt
     * kurve. Den lineære model gav 219 min for en fyring, der lige havde
     * passeret 60 K, og i går gav samme fit 634 min for samme slags fyring.
     * Fittet er ustabilt, før kurven findes, så det må først sætte tallet, når
     * fyringen har en faktisk form. Uden en målt kurve er svaret vægtningen af
     * de tidligere fyringer, som altid ligger inden for det målte område.
     */
    static double predict(List<Burn> burns, double peak, double rise, double start,
            double outdoor, double wind, double drift, int draws, boolean measured) {
        double weighted = weighted(burns, peak, rise, start, outdoor, wind);
        List<Burn> usable = complete(burns);
        if (!measured) {
            return weighted;
        }
        // 5.68: den linexaere model maa kun bruges, naar den faktisk
        // vinder over vaegtningen i leave-one-out. Med 15 fyringer og 7
        // koefficienter er fittet degenereret: den gav 233-251 min for
        // baade en 350- og en 1010-minutters fyring, altsaa 66 % median
        // fejl mod 21 % for vaegtningen. linearWins() blev allerede regnet
        // hvert tjek (via learned()), saa gaten koster intet ekstra.
        if (usable.size() >= LEARN_COUNT && linearWins(burns)) {
            double[] means = means(usable);
            double[] coef = fit(usable, means);
            if (coef != null) {
                double[] x = features(peak, rise, start, outdoor, wind, drift, draws, means);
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
        return weighted;
    }

    /** Vægtet gennemsnit af de tidligere optændinger, der ligner mest. */
    private static double weighted(List<Burn> burns, double peak, double rise,
            double start, double outdoor, double wind) {
        long now = System.currentTimeMillis() / 1000L;
        double sum = 0;
        double weight = 0;
        for (Burn burn : burns) {
            double w = recency(burn, now)
                    * similarity(burn, peak, rise, start, outdoor, wind);
            sum += burn.minutes * w;
            weight += w;
        }
        return weight > 0 ? sum / weight : Double.NaN;
    }

    /** Gamle optændinger vejer mindre end de nye. */
    private static double recency(Burn burn, long now) {
        if (burn.at <= 0) {
            return 1.0;
        }
        double days = Math.max(0, (now - burn.at) / 86400.0);
        return Math.max(0.15, Math.pow(0.5, days / HALF_LIFE_DAYS));
    }

    /** Hvor meget en tidligere optænding ligner den, der er i gang. */
    private static double similarity(Burn burn, double peak, double rise, double start,
            double outdoor, double wind) {
        double score = 1.0;
        if (!Double.isNaN(burn.peak) && burn.peak > 0 && !Double.isNaN(peak)) {
            score *= Math.exp(-Math.abs(burn.peak - peak) / 6.0);
        }
        if (!Double.isNaN(burn.rise) && burn.rise > 0 && !Double.isNaN(rise)) {
            score *= Math.exp(-Math.abs(burn.rise - rise) / 10.0);
        }
        // Hvor varmt fyret stod ved optændingen. Et koldt fyr skal varme hele
        // huset op og brænder derfor kortere end et, der kun vedligeholder.
        if (!Double.isNaN(burn.start) && !Double.isNaN(start)) {
            score *= Math.exp(-Math.abs(burn.start - start) / 10.0);
        }
        if (!Double.isNaN(burn.outdoor) && !Double.isNaN(outdoor)) {
            score *= Math.exp(-Math.abs(burn.outdoor - outdoor) / 10.0);
        }
        if (!Double.isNaN(burn.wind) && !Double.isNaN(wind)) {
            score *= Math.exp(-Math.abs(burn.wind - wind) / 5.0);
        }
        return Math.max(0.05, score);
    }

    /**
     * Er den lærte model bedre end vægtningen? Det afgøres ved at holde hver
     * optænding ude af tilpasningen og se, hvem der rammer den bedst.
     */
    private static boolean linearWins(List<Burn> burns) {
        List<Burn> usable = complete(burns);
        if (usable.size() < LEARN_COUNT) {
            return false;
        }
        double linearError = 0;
        double weightedError = 0;
        int count = 0;
        for (int i = 0; i < usable.size(); i++) {
            List<Burn> others = new ArrayList<>(usable);
            others.remove(i);
            Burn test = usable.get(i);
            double[] means = means(others);
            double[] coef = fit(others, means);
            if (coef == null) {
                return false;
            }
            double[] x = features(test.peak, test.rise, test.start, test.outdoor,
                    test.wind, test.drift, test.draws, means);
            double log = 0;
            for (int k = 0; k < coef.length; k++) {
                log += coef[k] * x[k];
            }
            double linear = Math.exp(log);
            double simple = weighted(others, test.peak, test.rise, test.start,
                    test.outdoor, test.wind);
            if (!(linear >= 20) || Double.isNaN(simple)) {
                return false;
            }
            linearError += Math.abs(linear - test.minutes) / test.minutes;
            weightedError += Math.abs(simple - test.minutes) / test.minutes;
            count++;
        }
        return count >= LEARN_COUNT && linearError < weightedError;
    }

    private static double[] means(List<Burn> burns) {
        double[] means = new double[7];
        int[] counts = new int[7];
        for (Burn burn : burns) {
            if (Double.isNaN(burn.peak) || Double.isNaN(burn.drift)) {
                continue;
            }
            means[0] += burn.peak;
            counts[0]++;
            if (!Double.isNaN(burn.rise)) {
                means[1] += burn.rise;
                counts[1]++;
            }
            if (!Double.isNaN(burn.outdoor)) {
                means[2] += burn.outdoor;
                counts[2]++;
            }
            if (!Double.isNaN(burn.wind)) {
                means[3] += burn.wind;
                counts[3]++;
            }
            means[4] += burn.drift;
            counts[4]++;
            means[5] += burn.draws;
            counts[5]++;
            if (!Double.isNaN(burn.start)) {
                means[6] += burn.start;
                counts[6]++;
            }
        }
        // Hvert felt deles med det antal, der faktisk havde en værdi, så et
        // manglende vejr ikke trækker gennemsnittet mod nul.
        for (int i = 0; i < means.length; i++) {
            if (counts[i] > 0) {
                means[i] /= counts[i];
            }
        }
        return means;
    }

    private static double[] features(double peak, double rise, double start, double outdoor,
            double wind, double drift, int draws, double[] means) {
        double p = Double.isNaN(peak) || peak <= 0 ? means[0] : peak;
        double r = Double.isNaN(rise) || rise <= 0 ? means[1] : rise;
        double s = Double.isNaN(start) ? means[6] : start;
        double o = Double.isNaN(outdoor) ? means[2] : outdoor;
        double w = Double.isNaN(wind) ? means[3] : wind;
        double d = Double.isNaN(drift) ? means[4] : drift;
        return new double[]{1,
                (p - means[0]) / 10.0,
                (r - means[1]) / 10.0,
                (s - means[6]) / 10.0,
                (o - means[2]) / 10.0,
                (w - means[3]) / 5.0,
                (d - means[4]) / 10.0,
                (draws - means[5]) / 2.0};
    }

    /** Mindste kvadraters tilpasning af log-varigheden med en let regularisering. */
    private static double[] fit(List<Burn> burns, double[] means) {
        int p = 8;
        double[][] a = new double[p][p];
        double[] y = new double[p];
        int count = 0;
        for (Burn burn : burns) {
            if (Double.isNaN(burn.peak) || Double.isNaN(burn.drift)) {
                continue;
            }
            double[] x = features(burn.peak, burn.rise, burn.start, burn.outdoor,
                    burn.wind, burn.drift, burn.draws, means);
            double target = Math.log(Math.max(20, burn.minutes));
            for (int i = 0; i < p; i++) {
                for (int j = 0; j < p; j++) {
                    a[i][j] += x[i] * x[j];
                }
                y[i] += x[i] * target;
            }
            count++;
        }
        if (count < 4) {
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

    /**
     * Hvor langt en optænding typisk er nået, når temperaturen er faldet til
     * det niveau. Niveauet er 1 ved toppen og 0 ved tom-grænsen. Returnerer
     * den typiske andel af tiden, der er gået - eller NaN.
     */
    static double progressAt(List<Burn> burns, double level) {
        if (burns.isEmpty() || level <= 0 || level >= 1.05) {
            return Double.NaN;
        }
        double[] average = new double[9];
        int[] count = new int[9];
        for (Burn burn : burns) {
            if (burn.progress[0] <= 0) {
                continue;
            }
            for (int i = 0; i < 9; i++) {
                if (burn.progress[i] > 0) {
                    average[i] += burn.progress[i];
                    count[i]++;
                }
            }
        }
        for (int i = 0; i < 9; i++) {
            if (count[i] == 0) {
                return Double.NaN;
            }
            average[i] /= count[i];
        }
        // Det niveau, der svarer til niveauet nu, ligger mellem to punkter.
        for (int i = 0; i < 8; i++) {
            double high = average[i];
            double low = average[i + 1];
            if (high >= level && level >= low) {
                double span = high - low;
                double within = span <= 0.0001 ? 0 : (high - level) / span;
                return (i + 1 + within) / 10.0;
            }
        }
        if (level > average[0]) {
            return 0.1;
        }
        return 0.95;
    }

    /** Hvor hurtigt temperaturen typisk stiger ved en påfyldning, °C pr. minut. */
    static double fillRate(List<Burn> burns) {
        double[] values = new double[burns.size()];
        int count = 0;
        for (Burn burn : burns) {
            if (!Double.isNaN(burn.fill) && burn.fill > 0.05 && burn.fill < 4) {
                values[count++] = burn.fill;
            }
        }
        if (count < 3) {
            return Double.NaN;
        }
        Arrays.sort(values, 0, count);
        return values[count / 2];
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
     * 5.70: medianen af de 8 nyeste målte fyringer. Det er det første bud.
     * Målt bedst af de regler, der blev prøvet: 9,3-10,4 % median fejl mod
     * vægtningens 23,9-26,8 %, og bias -0,4 % mod -15,5 %. Lighedskernen
     * (top, rejsning, start) kan ikke skelne en fyring på 315 fra en på 1026
     * minutter, så den gjorde buddet systematisk for lavt, og den lineære
     * model kunne give 219 min midt i en optænding. Medianen er robust mod
     * enkeltfyringer og holder sig inden for det målte område.
     */
    static double recentMedian(List<Burn> burns) {
        List<Burn> usable = new ArrayList<>(complete(burns));
        int keep = Math.min(8, usable.size());
        if (keep == 0) {
            return Double.NaN;
        }
        // De nyeste findes med en simpel udvælgelse: der er højst 40 at
        // vælge imellem, så en sortering er ikke værd at indføre.
        double[] values = new double[keep];
        boolean[] used = new boolean[usable.size()];
        for (int i = 0; i < keep; i++) {
            int newest = -1;
            for (int j = 0; j < usable.size(); j++) {
                if (used[j]) {
                    continue;
                }
                if (newest < 0 || usable.get(j).at > usable.get(newest).at) {
                    newest = j;
                }
            }
            used[newest] = true;
            values[i] = usable.get(newest).minutes;
        }
        Arrays.sort(values);
        return percentile(values, 0.5);
    }

    /**
     * 5.70: båndet om buddet, regnet af historikken og ikke af buddet selv.
     * Returnerer {25 %, 75 %, korteste, længste} målte varighed. Et bånd, der
     * udledes af det viste tal, kan ikke sige, at fyringen bliver senere, og
     * det er netop det, der skal kunne ses, når fyringen er lille. Er der
     * under tre komplette fyringer, er alle fire NaN.
     */
    static double[] historyBand(List<Burn> burns) {
        double[] values = durations(complete(burns));
        if (values.length < 3) {
            return new double[]{Double.NaN, Double.NaN, Double.NaN, Double.NaN};
        }
        return new double[]{percentile(values, 0.25), percentile(values, 0.75),
                values[0], values[values.length - 1]};
    }

    /** Hvor meget buddene plejer at ramme ved siden af (relativ fejl). */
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

    /**
     * 5.71: baandet om det viste tal, regnet af hvor galt appens egne bud ramte.
     * Returnerer {p_lo, p_hi, n} af den relative fejl (minutter/bud - 1) for de
     * komplette fyringer, der har et gemt bud. Baandet bygges altsaa ikke af
     * laengde-percentiler: 8/12 blev baandets oeverste kant medianen selv, saa
     * det ikke kunne sige "senere", netop naar buddet var for lavt. Er der
     * intet brugbart bud, er alle tre tal NaN, og kalderen falder tilbage til
     * historyBand.
     */
    static double[] errorQuantiles(List<Burn> burns, double lo, double hi) {
        List<Double> errors = new ArrayList<>();
        for (Burn burn : complete(burns)) {
            if (!Double.isNaN(burn.predicted) && burn.predicted >= 20) {
                errors.add(burn.minutes / burn.predicted - 1.0);
            }
        }
        if (errors.isEmpty()) {
            return new double[]{Double.NaN, Double.NaN, 0};
        }
        double[] values = new double[errors.size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = errors.get(i);
        }
        Arrays.sort(values);
        return new double[]{percentile(values, lo), percentile(values, hi), values.length};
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
     * de tidligere optændinger gjorde.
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
