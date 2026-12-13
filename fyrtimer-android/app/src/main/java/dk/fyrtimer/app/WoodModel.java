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

    /**
     * Så mange optændinger huskes. 5.79: hævet fra 40 til 200, så der kan
     * samles nok fyringer til at træne en model på. En fyring fylder ca. 120
     * tegn, så 200 er ca. 24 kB.
     */
    private static final int KEEP = 200;
    /** Så mange komplette optændinger kræver den lærte model. */
    static final int LEARN_COUNT = 15;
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

    /**
     * 5.76: de 8 nyeste maalte fyringer og en fraktil af dem. Estimatet
     * viser p75 af de 8 nyeste (5.86; p90 til og med 5.85), og siden 5.88
     * flyttet til det vejr, der er nu - se weatherQuantile.
     *
     * Maalt paa 14 rigtige fyringer fra loggens historik giver p75 129
     * minutters middel fejl og 10 % over 240 min, hvor p90 giver 168 og
     * 34 %. Retningen er stadig med vilje: en fyring, der braender laengere
     * end talt, er den fejl, brugeren ser.
     */
    static double recentQuantile(List<Burn> burns, double share) {
        List<Burn> newest = newest(burns, 8);
        if (newest.isEmpty()) {
            return Double.NaN;
        }
        double[] values = new double[newest.size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = newest.get(i).minutes;
        }
        Arrays.sort(values);
        return percentile(values, share);
    }

    /**
     * De nyeste maalte fyringer. Der er hoejst 200 at vaelge imellem, saa en
     * simpel udvaelgelse er nok - og baade recentQuantile og weatherQuantile
     * skal vaelge de samme.
     */
    private static List<Burn> newest(List<Burn> burns, int keep) {
        List<Burn> usable = new ArrayList<>(complete(burns));
        int antal = Math.min(keep, usable.size());
        List<Burn> ud = new ArrayList<>(antal);
        boolean[] used = new boolean[usable.size()];
        for (int i = 0; i < antal; i++) {
            int nyest = -1;
            for (int j = 0; j < usable.size(); j++) {
                if (used[j]) {
                    continue;
                }
                if (nyest < 0 || usable.get(j).at > usable.get(nyest).at) {
                    nyest = j;
                }
            }
            used[nyest] = true;
            ud.add(usable.get(nyest));
        }
        return ud;
    }

    /**
     * 5.88: p75 af de 8 nyeste fyringer, flyttet til det vejr, der er nu.
     *
     * Hver fyring gemmes med den udetemperatur, den blev fyret i. To fyringer
     * med samme maengde braende varer ikke lige laenge i stille frost og i plus
     * grader, saa laengden flyttes fra fyringens vejr til det vejr, der gaelder
     * nu, foer fraktilen tages. Fyringens tal er et gennemsnit for hele
     * fyringen, mens «nu» er en oejebliksvaerdi, saa et kort kuldetstoej midt i
     * en fyring bliver udjaevet.
     *
     * Haeldningen er maalt paa 15 rigtige fyringer (tools/sim/vejr.py), men
     * fortegnet er den fysiske vej: koldere udenfor giver kortere fyring.
     * Proevet paa de 7 fyringer, hvor de 8 forrige er kendt, faldt middelfejlen
     * fra 122 til 108 minutter og skaevheden fra +116 til +97. Den raa maalte
     * linje havde omvendt fortegn (koldere gav laengere) og gjorde fejlen
     * stoerre, 122 til 140.
     *
     * 5.89: vinden er med som vindchill. Otte kombinerede regler blev proevet
     * af en agent. 1 m/s som en halv grad koldere gav 106 minutter - bedst af
     * alle - og er et fast led i stedet for et fit, for et frit vindled vendte
     * temperaturens fortegn, naar det blev fittet paa de 8 foerste fyringer.
     *
     * 5.92: den rette linje er erstattet af husets varmetab. En lige linje
     * med 15 % loft kunne kun goere buddet 130 minutter kortere i streng frost;
     * maalt paa DMI's koldeste maaned for station 06065 (januar 1982, -25 C)
     * ramte loftet i 6 af 139 timer. Nu gaar faktoren som 1/tab, og 50 % loft
     * giver middel 101 min mod 106 for linjen, og 5.93 fjernede loftet helt
     * (0,25-1,5), saa streng frost bliver ved med at forkorte buddet.
     */
    static double weatherQuantile(List<Burn> burns, double share, double outdoor,
            double wind) {
        if (Double.isNaN(outdoor)) {
            return recentQuantile(burns, share);
        }
        List<Burn> newest = newest(burns, 8);
        if (newest.isEmpty()) {
            return Double.NaN;
        }
        double[] values = new double[newest.size()];
        for (int i = 0; i < values.length; i++) {
            Burn burn = newest.get(i);
            values[i] = burn.minutes
                    * weatherFactor(burn.outdoor, burn.wind, outdoor, wind);
        }
        Arrays.sort(values);
        return percentile(values, share);
    }

    /**
     * 5.92: huset holdes paa denne temperatur i regnestykket. Det er ikke
     * stuen, men den vaerdi der passer bedst med de maalte fyringer: med 16 C
     * bliver fejlen mindst (middel 101 min mod 106 for den rette linje, og
     * 90 min hvis loftet var 25 % i stedet for 50 %).
     * Vaerdien er den samme hele aaret; der er ingen rumfoeler.
     */
    private static final double VEJR_INDE = 16.0;
    /** 5.89: hvor meget en meter vind vejer i grader. Maalt: 1 m/s = 0,5 K
     * koldere. Vind og udetemperatur kan ikke skilles i 13 doegn (r = 0,61),
     * og to frie koefficienter vendte temperaturens fortegn, naar de blev
     * fittet paa de 8 foerste fyringer. Derfor et fast led, ikke et fit. */
    private static final double VEJR_VIND = 0.5;
    /**
     * 5.93: graenserne for, hvor meget vejret maa flytte buddet. 5.92 klippede
     * ved 50 %, men saa stod tallet stille under -15 grader, hvor varmetabet
     * ellers bliver ved med at vokse. Nu maa regnestykket gaa til en fjerdedel,
     * saa streng frost giver et kortere bud hele vejen. Loftet paa 1,5 rammes
     * kun i mildt vejr og kappes alligevel af kammerets 1050 minutter.
     */
    private static final double VEJR_MIN = 0.25;
    private static final double VEJR_MAKS = 1.5;

    /** Vejret som én temperatur: udetemperatur, minus lidt for vinden. En
     * negativ vind fra DMI maa ikke virke som varme, saa den taeles som nul. */
    private static double foelt(double ude, double vind) {
        if (Double.isNaN(ude)) {
            return Double.NaN;
        }
        return ude - VEJR_VIND * (Double.isNaN(vind) ? 0.0 : Math.max(0.0, vind));
    }

    private static double weatherFactor(double fraUde, double fraVind,
            double nuUde, double nuVind) {
        // 5.92: bliver den foelte temperatur hoejere end husets, bliver
        // taelleren negativ, og saa ville buddet blive halveret midt i juli.
        // Begge tal klippes derfor ved inde-temperaturen minus fire grader, hvor
        // regnestykket giver faktor 1,0.
        double fra = Math.min(foelt(fraUde, fraVind), VEJR_INDE - 4.0);
        double nu = Math.min(foelt(nuUde, nuVind), VEJR_INDE - 4.0);
        if (Double.isNaN(fra) || Double.isNaN(nu)) {
            return 1.0;
        }
        // Husets varmetab vokser med forskellen mellem inde og ude, saa den
        // samme maengde braende varer kortere tid, naar det er koldt: 1/tab.
        double naevner = VEJR_INDE - nu;
        if (naevner < 4.0) {
            naevner = 4.0;
        }
        double faktor = (VEJR_INDE - fra) / naevner;
        return Math.max(VEJR_MIN, Math.min(VEJR_MAKS, faktor));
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

}
