package dk.fyrtimer.app;

import android.content.Context;

import java.util.Locale;

/**
 * Braendeforbrug i rummeter.
 *
 * Rummeter = braendkammerets volumen i liter divideret med 1000 og ganget med
 * 0,8. De 0,8 er en fast antagelse, ikke en indstilling: Thomas vil ikke kunne
 * dreje paa en knap, og der bliver ikke maalt maengder. Braendet er laengere
 * end normalt og stables, og der bliver ikke pakket helt taet, saa kammeret
 * regnes for fyldt lidt under 100 %. Tallet staar her og ganges paa ved
 * visning, saa en senere rettelse rammer alle aar paa én gang.
 */
final class WoodVolume {

    /**
     * Fyldningsgraden. Fast antagelse - ikke en knap.
     *
     * 0,8 og ikke 0,9: billedet af en fyldt 114-liters kammer 5/12 viste store
     * luftlommer mellem stykkerne og en ujaevn top, saa 0,9 var for optimistisk
     * og gjorde aarstallet for hoejt. Thomas valgte 0,8. Tallet staar her og
     * ganges paa ved visning, saa en senere rettelse rammer alle aar paa én gang.
     */
    static final double FILL_SHARE = 0.8;

    private WoodVolume() {
    }

    /** Braendkammerets volumen i liter, eller 0 naar det ikke er maalt. */
    static double liters(Context context) {
        double height = TimerStore.woodChamber(context, "h");
        double width = TimerStore.woodChamber(context, "b");
        double length = TimerStore.woodChamber(context, "l");
        if (height <= 0 || width <= 0 || length <= 0) {
            return 0;
        }
        return height * width * length / 1000.0;
    }

    /** Rummeter pr. fyldning, eller 0 naar kammeret ikke er maalt. */
    static double perFill(Context context) {
        double liters = liters(context);
        return liters <= 0 ? 0 : liters / 1000.0 * FILL_SHARE;
    }

    /**
     * 6.16: forbruget skal skelne halv fra fuld. En fyring maerket "halv"
     * taeller som et halvt kammer og alle andre - fuld eller uden maerke - som
     * et helt. Taellerne gemmes i halv-enheder: 1 = halv, 2 = fuld.
     */
    static int units(String fyld) {
        return "halv".equalsIgnoreCase(fyld == null ? "" : fyld.trim()) ? 1 : 2;
    }

    /** Rummeter for et antal halv-enheder; 2 enheder er ét fuldt kammer. */
    static double rmOfUnits(int units, double perFill) {
        return units / 2.0 * perFill;
    }

    static String rm(double value) {
        return String.format(Locale.US, "%.2f", value);
    }
}
