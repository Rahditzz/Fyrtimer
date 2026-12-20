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
        /**
         * 5.95: kurvens tænder, "minut:dybde" adskilt af |. Et hak er et
         * lokalt minimum mindst 1 K under fyringens top indtil da. Det er det
         * mønster, der viser, at brændet slipper op.
         */
        String teeth = "";
        /**
         * 6.03: kurvens toppe, "minut:vaerdi" adskilt af |. De sidste tyve
         * gemmes med fyringen, saa en senere regel kan afprøves på rigtige
         * fyringer og ikke kun på loggen.
         */
        String toppe = "";
        /**
         * 6.14: fyldmaengden, fyringen blev maerket med ("halv" eller "fuld"),
         * eller tom naar den ikke er maerket. Gemmes som 17. felt, saa maerket
         * foelger fyringen og ikke forsvinder, naar de otte maerker i
         * wood_fill bliver overskrevet.
         */
        String fyld = "";
        /**
         * 6.11: antal vejr-proever bag outdoor/wind, og om tallet er et middel
         * over hele fyringen. Gemmes ikke med fyringen.
         */
        int weatherSamples;
        boolean weatherMean;
    }

    /**
     * Så mange optændinger huskes. 5.79: hævet fra 40 til 200, så der kan
     * samles nok fyringer til at træne en model på. 6.03: med toppe på hver
     * fyring fylder en post ca. 300-400 tegn — 200 er altså ca. 60-80 kB.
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
        } else {
            // 5.95: tænderne gemmes som "minut:dybde" og indeholder altsaa et
            // kolon. En enkelt post med 15 felter blev derfor laest som det
            // gamle "varighed:top"-format og delt i falske fyringer. Komma
            // proeves derfor foer kolon: den gamle liste "100:70,120:75"
            // rammer stadig "varighed:top" i loekken nedenfor, fordi hver
            // del er under syv felter.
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
                    if (fields.length >= 15) {
                        burn.teeth = fields[14];
                    }
                    if (fields.length >= 16) {
                        burn.toppe = fields[15];
                    }
                    if (fields.length >= 17) {
                        burn.fyld = fields[16];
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
                "%.0f,%.1f,%.1f,%.1f,%.1f,%.1f,%d,%.0f,%d,%.1f,%s,%.1f,%d,%.0f,%s,%s,%s",
                burn.minutes, burn.peak, burn.rise, burn.outdoor, burn.wind,
                burn.drift, burn.draws, burn.predicted, burn.at, burn.fill, curve,
                burn.start, burn.flat ? 1 : 0, burn.ro,
                burn.teeth == null ? "" : burn.teeth,
                burn.toppe == null ? "" : burn.toppe,
                burn.fyld == null ? "" : burn.fyld);
    }

    /**
     * 5.95: kurvens tænder mellem to tidspunkter, som "minut:dybde" adskilt af
     * |. Et hak er et lokalt minimum i et vindue paa ti minutter, der ligger
     * mindst 1 K under fyringens top indtil da. De sidste 16 gemmes pr.
     * fyring: det er dem, der viser slutningen. Punkter under tom-grænsen
     * tælles ikke - der brænder ikke længere, og kurven falder bare.
     */
    static String teeth(List<Long> times, List<Double> values, long from, long to,
            double floor) {
        List<String> fund = new ArrayList<>();
        int n = Math.min(times.size(), values.size());
        double peak = 0;
        for (int i = 1; i < n; i++) {
            long at = times.get(i);
            if (at < from || at > to) {
                continue;
            }
            if (values.get(i) < floor) {
                continue;
            }
            if (at - from < 300) {
                // De første fem minutter er optaendingen, ikke et hak.
                peak = Math.max(peak, values.get(i));
                continue;
            }
            peak = Math.max(peak, values.get(i));
            boolean dal = true;
            for (int j = i - 1; j >= 0 && times.get(j) >= at - 300
                    && times.get(j) >= from; j--) {
                if (values.get(j) < values.get(i)) {
                    dal = false;
                    break;
                }
            }
            if (dal) {
                for (int j = i + 1; j < n && times.get(j) <= at + 300
                        && times.get(j) <= to; j++) {
                    if (values.get(j) < values.get(i)) {
                        dal = false;
                        break;
                    }
                }
            }
            if (!dal) {
                continue;
            }
            double dybde = peak - values.get(i);
            if (dybde < 1.0) {
                continue;
            }
            fund.add((at - from) / 60 + ":" + String.format(Locale.US, "%.1f", dybde));
        }
        StringBuilder ud = new StringBuilder();
        int fra = Math.max(0, fund.size() - 16);
        for (int i = fra; i < fund.size(); i++) {
            if (ud.length() > 0) {
                ud.append('|');
            }
            ud.append(fund.get(i));
        }
        return ud.toString();
    }

    /**
     * 5.99/6.02: kurvens toppe mellem to tidspunkter, som
     * "hoej;sidste;fald;hoejmin;sidstmin". Blæseren i brændefyret tænder og
     * slukker for at holde temperaturen, og det flytter dykket men ikke toppen.
     * Derfor måles toppene også. En top er et lokalt maksimum over tom-grænsen,
     * og vinduet følger målingernes afstand (median af de sidste ti mellemrum,
     * mindst fem minutter), så telefonen i lommen også finder toppe. Der skal
     * være mindst én måling på hver side, ellers er et hul nok til at gøre et
     * vilkårligt punkt til en top. Returnerer tom tekst, når der ikke er en top
     * endnu.
     */
    static String tops(List<Long> times, double[] values, long from, long to,
            double floor) {
        List<double[]> fund = peaks(times, values, from, to, floor);
        if (fund.isEmpty()) {
            return "";
        }
        double top = fund.get(0)[1];
        long topAt = (long) fund.get(0)[0];
        for (double[] p : fund) {
            if (p[1] > top) {
                top = p[1];
                topAt = (long) p[0];
            }
        }
        double[] sidste = fund.get(fund.size() - 1);
        return String.format(Locale.US, "%.1f;%.1f;%.1f;%d;%d;%d", top, sidste[1],
                top - sidste[1], Math.round((topAt - from) / 60.0),
                Math.round((sidste[0] - from) / 60.0), fund.size());
    }

    /**
     * 6.03: toppene gemmes med fyringen som "minut:vaerdi" adskilt af |, saa en
     * senere regel kan afprøves på de fyringer, appen allerede har lært. Det er
     * de sidste `keep` toppe, fordi det er dem, der viser slutningen.
     */
    static String peakSeries(List<Long> times, double[] values, long from,
            long to, double floor, int keep) {
        List<double[]> fund = peaks(times, values, from, to, floor);
        int fra = Math.max(0, fund.size() - keep);
        StringBuilder ud = new StringBuilder();
        for (int i = fra; i < fund.size(); i++) {
            if (ud.length() > 0) {
                ud.append('|');
            }
            ud.append(Math.round((fund.get(i)[0] - from) / 60.0)).append(':')
                    .append(String.format(Locale.US, "%.1f", fund.get(i)[1]));
        }
        return ud.toString();
    }

    /**
     * 6.04: et kort maal af kurven, saa én loglinje kan svare paa mere end ét
     * spoergsmaal: antal maalinger, typisk afstand i sekunder, spredning paa
     * kurven og hvor mange maalinger og minutter der laa over tom-graensen.
     * Spredningen er det, der viser, om fyringen stod roligt.
     */
    static String curveStats(List<Long> times, List<Double> values, long from,
            long to, double floor) {
        int n = Math.min(times.size(), values.size());
        int antal = 0;
        int over = 0;
        long forrige = -1;
        double sum = 0;
        double sum2 = 0;
        java.util.List<Double> mellemrum = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            long at = times.get(i);
            if (at < from || at > to) {
                continue;
            }
            double v = values.get(i);
            antal++;
            if (v >= floor) {
                over++;
            }
            if (forrige > 0) {
                mellemrum.add((double) (at - forrige));
            }
            forrige = at;
            sum += v;
            sum2 += v * v;
        }
        if (antal == 0) {
            return "maal=0";
        }
        double afst = 0;
        if (!mellemrum.isEmpty()) {
            java.util.Collections.sort(mellemrum);
            afst = mellemrum.get(mellemrum.size() / 2);
        }
        double mid = sum / antal;
        double sd = Math.sqrt(Math.max(0, sum2 / antal - mid * mid));
        return String.format(Locale.US,
                "maal=%d;afst=%d;sd=%.1f;middel=%.1f;overmaal=%d;overmin=%d",
                antal, Math.round(afst), sd, mid, over,
                Math.round(over * afst / 60.0));
    }

    /**
     * Toppene som {tid, værdi}. Samme algoritme bruges af {@link #tops} og
     * {@link #peakSeries}, saa det, der logges, og det, der gemmes, er målt ens.
     */    private static List<double[]> peaks(List<Long> times, double[] values,
            long from, long to, double floor) {
        List<double[]> ud = new ArrayList<>();
        int n = Math.min(times.size(), values.length);
        long foerste = -1;
        long nyeste = -1;
        int antal = 0;
        for (int i = 0; i < n; i++) {
            long at = times.get(i);
            if (at < from || at > to) {
                continue;
            }
            if (foerste < 0) {
                foerste = at;
            }
            nyeste = at;
            antal++;
        }
        if (antal < 5 || nyeste <= foerste) {
            return ud;
        }
        // Vinduet foelger maalingernes afstand: medianen af de sidste ti
        // mellemrum. Telefonen i lommen maaler maaske kun hvert femte minut,
        // og saa er et fast vindue kun to punkter - og hver top blev afvist.
        // Medianen goer, at en enkelt pause ikke aendrer vinduet.
        java.util.List<Double> mellemrum = new java.util.ArrayList<>();
        long forrige = -1;
        for (int i = n - 1; i >= 0 && mellemrum.size() < 10; i--) {
            long at = times.get(i);
            if (at < from || at > to) {
                continue;
            }
            if (forrige > 0) {
                mellemrum.add((double) (forrige - at));
            }
            forrige = at;
        }
        double afstand = 60.0;
        if (!mellemrum.isEmpty()) {
            java.util.Collections.sort(mellemrum);
            afstand = mellemrum.get(mellemrum.size() / 2);
        }
        long vindue = (long) Math.max(300.0, afstand * 2.5);
        for (int i = 1; i < n - 1; i++) {
            long at = times.get(i);
            if (at < from || at > to) {
                continue;
            }
            double v = values[i];
            if (v < floor) {
                continue;
            }
            boolean erTop = true;
            int foer = 0;
            int efter = 0;
            for (int j = i - 1; j >= 0 && times.get(j) >= at - vindue; j--) {
                foer++;
                if (values[j] > v) {
                    erTop = false;
                    break;
                }
            }
            if (erTop) {
                for (int j = i + 1; j < n && times.get(j) <= at + vindue; j++) {
                    efter++;
                    if (values[j] > v) {
                        erTop = false;
                        break;
                    }
                }
            }
            if (!erTop || foer < 1 || efter < 1) {
                continue;
            }
            ud.add(new double[]{at, v});
        }
        return ud;
    }

    /** Minuttet for den tredje tand i den første række af tre dybere tænder. */
    private static long deepening(String teeth) {
        if (teeth == null || teeth.isEmpty()) {
            return -1L;
        }
        String[] dele = teeth.split("\\|");
        long[] min = new long[dele.length];
        double[] dybde = new double[dele.length];
        for (int i = 0; i < dele.length; i++) {
            String[] par = dele[i].split(":");
            if (par.length < 2) {
                return -1L;
            }
            try {
                min[i] = Long.parseLong(par[0]);
                dybde[i] = Double.parseDouble(par[1]);
            } catch (NumberFormatException ignored) {
                return -1L;
            }
        }
        for (int i = 2; i < dele.length; i++) {
            if (dybde[i] >= dybde[i - 1] + 1.0 && dybde[i - 1] >= dybde[i - 2] + 1.0) {
                return min[i];
            }
        }
        return -1L;
    }

    /**
     * 5.95: modellen, der lærer løbende. Når de sidste tre tænder i den fyring,
     * der brænder nu, er dybere end den forrige, slås mønstret op i alle
     * tidligere fyringer: hvor længe brændte de videre, efter de havde samme
     * mønster? Svaret er medianen af deres resterende tid. Hver gang en fyring
     * bliver lært, får modellen et nyt svar mere - den fittes ikke én gang.
     *
     * Returnerer NaN, indtil mindst tre tidligere fyringer har tænder nok.
     */
    static double learnedEnd(List<Burn> burns, String nu) {
        if (nu == null || nu.isEmpty()) {
            return Double.NaN;
        }
        String[] dele = nu.split("\\|");
        if (dele.length < 3) {
            return Double.NaN;
        }
        String[] a = dele[dele.length - 3].split(":");
        String[] b = dele[dele.length - 2].split(":");
        String[] c = dele[dele.length - 1].split(":");
        if (a.length < 2 || b.length < 2 || c.length < 2) {
            return Double.NaN;
        }
        try {
            double da = Double.parseDouble(a[1]);
            double db = Double.parseDouble(b[1]);
            double dc = Double.parseDouble(c[1]);
            if (!(db >= da + 1.0 && dc >= db + 1.0)) {
                return Double.NaN;
            }
        } catch (NumberFormatException ignored) {
            return Double.NaN;
        }
        List<Double> rest = new ArrayList<>();
        for (Burn burn : burns) {
            long tre = deepening(burn.teeth);
            if (tre <= 0) {
                continue;
            }
            double tilbage = burn.minutes - tre;
            if (tilbage >= 10) {
                rest.add(tilbage);
            }
        }
        if (rest.size() < 3) {
            return Double.NaN;
        }
        java.util.Collections.sort(rest);
        return rest.get(rest.size() / 2);
    }

    /**
     * 5.96: det længste, anlægget selv har målt, rundet op til nærmeste ti.
     * Loftet over en fyring skal følge målingerne og ikke et regnestykke fra
     * 5.76, der aldrig er blevet efterprøvet.
     */
    static int measuredCap(List<Burn> burns) {
        if (burns.isEmpty()) {
            return 0;
        }
        List<Double> vaerdi = new ArrayList<>();
        for (Burn burn : burns) {
            if (burn.minutes >= 20) {
                vaerdi.add(burn.minutes);
            }
        }
        if (vaerdi.isEmpty()) {
            return 0;
        }
        java.util.Collections.sort(vaerdi);
        // 5.96: p95, ikke den laengste. Ellers haevede én sammenloebet eller
        // fejlmaalt fyring loftet for altid.
        int i = Math.max(0, (int) Math.floor((vaerdi.size() - 1) * 0.95));
        return (int) Math.round(vaerdi.get(i) / 10.0) * 10;
    }

    /**
     * 5.96: hvor mange minutter appen typisk rammer ved siden af. Kun bud,
     * appen selv viste, tæller: {@code predicted} gemmes kun, naar der var et
     * bud ved optændingen. {@code shownBud} kan ikke bruges her - det gemmes
     * ikke med fyringen og er derfor altid falsk efter en genindlæsning.
     * Medianen af de sidste tyve fyringer, eller NaN hvis der er under fem.
     */
    static double bias(List<Burn> burns) {
        List<Double> fejl = new ArrayList<>();
        for (int i = 0; i < burns.size() && i < 20; i++) {
            Burn burn = burns.get(i);
            if (!Double.isNaN(burn.predicted) && burn.predicted > 0) {
                fejl.add(burn.minutes - burn.predicted);
            }
        }
        if (fejl.size() < 5) {
            return Double.NaN;
        }
        java.util.Collections.sort(fejl);
        return fejl.get(fejl.size() / 2);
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

    /**
     * 6.15: en halv fyldning giver kortere fyring end en fuld. Forholdet er
     * maalt paa de markede fyringer i loggens historik: halv 431, 491 og 507
     * min (median 491), fuld 649, 754, 782, 853, 866 og 906 min (median
     * 817,5). 491 / 817,5 = 0,600, rundet til 0,60. (6.14 havde 0,56, maalt
     * paa to halve og fire fulde.) Tallet staar ét sted; ret det, naar der er
     * mindst tre maalte fyringer i hver klasse.
     */
    private static final double HALV_FAKTOR = 0.60;

    /**
     * 6.14: hvor meget fyldmaengden skal gange laengden med. Kun "halv" har
     * en maalt faktor. "fuld", et tomt maerke og gamle maerker (lille, normal,
     * fyldt) er grunden 1,0, saa tallet er uaendret for dem.
     */
    static double fillFactor(String fyld) {
        return "halv".equals(fyld) ? HALV_FAKTOR : 1.0;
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
     * giver middel 101 min mod 106 for linjen. 5.93 fjernede loftet, og 5.94
     * fjernede ogsaa den nederste graense, saa streng frost bliver ved med at
     * forkorte buddet.
     *
     * 6.11: fyringens vejr er nu et middel over hele fyringen (Weather.mean),
     * ikke vejret i det sekund, den blev laert. Paa de 25 maalte fyringer er
     * VEJR_REF maalt paa ny: 60 C giver 130 min i middel (18,5 %) og 0 af 12
     * rammer loftet, mod 152 min ved 16 C og 136 min for raa p75. Kurven er
     * flad fra 30 til 80 C. Formlen er den samme: koldere eller mere vind
     * forkorter fyringen.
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
     * 6.11: referencen i varmetabs-forholdet
     * (VEJR_REF - foelt_fra) / (VEJR_REF - foelt_nu). 5.92 kaldte den husets
     * temperatur og valgte 16 C efter 15 fyringer. Paa de 25 maalte fyringer
     * (12 rullende proever med middel-vejr) passer 60 C bedst: 130 min i middel
     * mod 152 ved 16 C og 136 for raa p75. Fra 30 til 80 C ligger fejlen mellem
     * 130 og 131 min, saa valget er ikke foelsomt. Formlen er uaendret:
     * koldere eller mere vind giver kortere fyring.
     */
    private static final double VEJR_REF = 60.0;
    /** 5.89: hvor meget en meter vind vejer i grader. Maalt: 1 m/s = 0,5 K
     * koldere. Vind og udetemperatur kan ikke skilles i 13 doegn (r = 0,61),
     * og to frie koefficienter vendte temperaturens fortegn, naar de blev
     * fittet paa de 8 foerste fyringer. Derfor et fast led, ikke et fit. */
    private static final double VEJR_VIND = 0.5;
    /**
     * 5.94: vejrfaktoren har ingen graense. 5.92 klippede ved 50 % og 5.93 ved
     * 25 %, men begge steder blev tallet staaende, naar frosten blev haardere.
     * Et estimat skal foelge sine data, saa faktoren er nu ren varmetab. Det
     * eneste, der kapper tallet, er kammerets 1050 minutter - det er en fysisk
     * graense, ikke en politik. Maalt paa de 15 fyringer giver det 104 min,
     * samme som med graenserne, fordi ingen af dem blev ramt i de data.
     */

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
        // 6.11: bliver den foelte temperatur hoejere end referencen, bliver
        // taelleren negativ. Begge tal klippes derfor ved referencen minus fire
        // grader, hvor regnestykket giver faktor 1,0.
        double fra = Math.min(foelt(fraUde, fraVind), VEJR_REF - 4.0);
        double nu = Math.min(foelt(nuUde, nuVind), VEJR_REF - 4.0);
        if (Double.isNaN(fra) || Double.isNaN(nu)) {
            return 1.0;
        }
        // Varmetabet vokser med forskellen mellem referencen og ude, saa den
        // samme maengde braende varer kortere tid, naar det er koldt: 1/tab.
        double naevner = VEJR_REF - nu;
        if (naevner < 4.0) {
            naevner = 4.0;
        }
        return (VEJR_REF - fra) / naevner;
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
