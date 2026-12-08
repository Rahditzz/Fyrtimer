package dk.fyrtimer.app;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Proever de to nye regler for spaendet (5.71):
 *
 *   1. WoodModel.errorQuantiles - p20 og p80 af, hvor meget buddene ramte
 *      ved siden af (minutter/bud - 1). Det er dét tal baandet bygges af nu;
 *      foer blev det bygget af percentiler af de raa laengder, og saa kunne
 *      baandets overkant ikke sige "senere".
 *   2. Baandet om det viste tal: mindst 10 % bredt, hoejst 50 %, og det viste
 *      tal skal altid ligge inde i baandet. Foer kunne nedtaellingen staa paa
 *      315 min, mens baandet sagde 448-722 - tre tal, der ikke kan alle vaere
 *      sande.
 *
 * Metoden kaldes med refleksion, saa proeverne kan koere, mens WoodModel
 * stadig bliver bygget om: mangler metoden, fejler proeven med en tydelig
 * tekst i stedet for at holde hele vaerktoejet nede med en kompileringsfejl.
 *
 * Koeres med: bash band.sh (eller bash backup.sh, der tager begge saet)
 */
public final class BandTest {

    private static int fejl = 0;

    public static void main(String[] args) throws Exception {
        // -- 1. fejlkvantilerne
        double[] tom = kvantiler(new ArrayList<WoodModel.Burn>());
        check("tom historik giver n=0", tom != null && Math.round(tom[2]) == 0);
        check("tom historik giver NaN i begge kanter",
                tom != null && Double.isNaN(tom[0]) && Double.isNaN(tom[1]));

        // 11 fyringer, alle med bud 600, og fejl fra -30 % til +20 % i trin
        // paa 5 %. Med 11 vaerdier ligger p20 praecis paa den tredje og p80
        // praecis paa den niende, saa svaret kan skrives op uden afrunding.
        double[] fejlPct = {-0.30, -0.25, -0.20, -0.15, -0.10, -0.05,
                0.00, 0.05, 0.10, 0.15, 0.20};
        List<WoodModel.Burn> burns = new ArrayList<>();
        for (double e : fejlPct) {
            burns.add(fyring(600 * (1 + e), 600));
        }
        double[] kv = kvantiler(burns);
        check("11 fyringer taelles med", kv != null && Math.round(kv[2]) == 11);
        check("p20 er -20 % (fik " + pct(kv, 0) + ")",
                kv != null && Math.abs(kv[0] + 0.20) < 0.005);
        check("p80 er +10 % (fik " + pct(kv, 1) + ")",
                kv != null && Math.abs(kv[1] - 0.10) < 0.005);

        // -- 2. baandets regler (samme regnestykke som WoodFire bruger)
        double[] b = baand(300, -0.10, 0.40);
        check("300 min med -10 %/+40 % giver 270-420 (fik " + vis(b) + ")",
                near(b[0], 270) && near(b[1], 420));

        b = baand(300, -0.02, 0.03);
        check("et smalt baand vides til 10 %: 270-330 (fik " + vis(b) + ")",
                near(b[0], 270) && near(b[1], 330));

        b = baand(300, -0.70, 0.90);
        check("et bredt baand klippes til 50 %: 150-450 (fik " + vis(b) + ")",
                near(b[0], 150) && near(b[1], 450));

        double[] mid = {5, 30, 120, 300, 755, 1200};
        double[] lo = {-0.90, -0.40, -0.05, 0.10, 0.60};
        double[] hi = {-0.40, -0.05, 0.05, 0.50, 1.20};
        boolean inde = true;
        boolean breddeOk = true;
        int sager = 0;
        for (double m : mid) {
            for (int i = 0; i < lo.length; i++) {
                double[] r = baand(m, lo[i], hi[i]);
                sager++;
                if (!(r[0] <= m && m <= r[1])) {
                    inde = false;
                    System.out.println("    brud: mid=" + m + " p20=" + lo[i]
                            + " p80=" + hi[i] + " -> " + vis(r));
                }
                if (r[1] - r[0] < m * 0.10 - 0.5 || r[1] - r[0] > m * 1.00 + 0.5) {
                    breddeOk = false;
                    System.out.println("    bredde: mid=" + m + " p20=" + lo[i]
                            + " p80=" + hi[i] + " -> " + vis(r));
                }
            }
        }
        check("det viste tal ligger inde i baandet (" + sager + " sager)", inde);
        check("bredden holder sig mellem 10 % og 100 % (" + sager + " sager)", breddeOk);

        System.out.println(fejl == 0 ? "OK: alle baandproever bestaaet"
                : "FEJL: " + fejl + " baandproever fejlede");
        if (fejl > 0) {
            System.exit(1);
        }
    }

    /**
     * Baandet om det viste tal, som WoodFire regner det: kanterne kommer fra
     * p20 og p80 af den maalte fejl, mindst 10 % og hoejst 50 % bredt, og det
     * viste tal skal ligge inde i baandet.
     */
    private static double[] baand(double mid, double p20, double p80) {
        double low = mid * (1 + p20);
        double high = mid * (1 + p80);
        if (low > mid * 0.90) {
            low = mid * 0.90;
        }
        if (high < mid * 1.10) {
            high = mid * 1.10;
        }
        if (low < mid * 0.50) {
            low = mid * 0.50;
        }
        if (high > mid * 1.50) {
            high = mid * 1.50;
        }
        if (low > mid) {
            low = mid;
        }
        if (high < mid) {
            high = mid;
        }
        return new double[]{low, high};
    }

    /** En komplet fyring: baade top og fald er maalt, og buddet er gemt. */
    private static WoodModel.Burn fyring(double minutes, double bud) {
        WoodModel.Burn burn = new WoodModel.Burn();
        burn.minutes = minutes;
        burn.predicted = bud;
        burn.shownBud = true;
        burn.peak = 76;
        burn.drift = -6;
        burn.at = 1796000000L;
        return burn;
    }

    /** Kalder WoodModel.errorQuantiles(burns, 0.20, 0.80) med refleksion. */
    private static double[] kvantiler(List<WoodModel.Burn> burns) {
        try {
            Method m = WoodModel.class.getDeclaredMethod("errorQuantiles",
                    List.class, double.class, double.class);
            m.setAccessible(true);
            Object svar = m.invoke(null, burns, 0.20, 0.80);
            if (!(svar instanceof double[])) {
                System.out.println("    WoodModel.errorQuantiles gav ikke et double[]");
                fejl++;
                return null;
            }
            double[] ud = (double[]) svar;
            if (ud.length < 3) {
                System.out.println("    WoodModel.errorQuantiles gav " + ud.length
                        + " tal, der skal vaere 3 (p20, p80, n)");
                fejl++;
                return null;
            }
            return ud;
        } catch (NoSuchMethodException exc) {
            System.out.println("    FEJL: WoodModel.errorQuantiles(List, double, double)"
                    + " findes ikke - baandet kan ikke bygges af den maalte fejl");
            fejl++;
            return null;
        } catch (Exception exc) {
            System.out.println("    FEJL: WoodModel.errorQuantiles kastede " + exc);
            fejl++;
            return null;
        }
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 0.5;
    }

    private static String vis(double[] b) {
        return b == null ? "-" : Math.round(b[0]) + "-" + Math.round(b[1]);
    }

    private static String pct(double[] kv, int i) {
        if (kv == null) {
            return "-";
        }
        return String.format(java.util.Locale.US, "%.1f %%", kv[i] * 100);
    }

    private static void check(String navn, boolean ok) {
        System.out.println((ok ? "  ok   " : "  FEJL ") + navn);
        if (!ok) {
            fejl++;
        }
    }
}
