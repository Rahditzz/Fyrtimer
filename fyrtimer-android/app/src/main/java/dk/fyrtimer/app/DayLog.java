package dk.fyrtimer.app;

import android.content.Context;

import java.util.List;

/**
 * Dagsresume: én linje pr. doegn, saa dagen kan laeses uden at grave i
 * statuslinjerne. Den skrives ved det foerste tjek efter midnat og daekker
 * dagen, der lige er gaaet - ellers ville den altid vise nul.
 */
final class DayLog {

    private DayLog() {
    }

    static void check(Context context) {
        try {
            long now = System.currentTimeMillis() / 1000L;
            String today = TimerStore.dayText(now);
            if (today.equals(TimerStore.daySummaryDate(context))) {
                return;
            }
            TimerStore.setDaySummaryDate(context, today);
            String yesterday = TimerStore.dayText(now - 24 * 3600L);
            int measured = 0;
            List<WoodModel.Burn> burns = WoodModel.load(context);
            for (WoodModel.Burn burn : burns) {
                if (burn.at > 0 && TimerStore.dayText(burn.at).equals(yesterday)) {
                    measured++;
                }
            }
            int fillsDay = TimerStore.woodFillsDay(context, yesterday);
            int fillsYear = 0;
            String year = TimerStore.yearText(now);
            String raw = TimerStore.woodFillsYear(context);
            if (raw != null && !raw.isEmpty()) {
                for (String part : raw.split(";")) {
                    int colon = part.indexOf(':');
                    if (colon <= 0 || !part.substring(0, colon).trim().equals(year)) {
                        continue;
                    }
                    try {
                        fillsYear = Integer.parseInt(part.substring(colon + 1).trim());
                    } catch (NumberFormatException ignored) {
                        // Taelleren bliver staaende paa nul.
                    }
                }
            }
            // 5.49: den automatiske taelling ved siden af den trykkede, saa de
            // kan holdes op mod hinanden, indtil knapperne kan undvaeres.
            int autoDay = TimerStore.woodAutoFillsDay(context, yesterday);
            int autoYear = 0;
            String autoRaw = TimerStore.woodAutoFillsYear(context);
            if (autoRaw != null && !autoRaw.isEmpty()) {
                for (String part : autoRaw.split(";")) {
                    int colon = part.indexOf(':');
                    if (colon <= 0 || !part.substring(0, colon).trim().equals(year)) {
                        continue;
                    }
                    try {
                        autoYear = Integer.parseInt(part.substring(colon + 1).trim());
                    } catch (NumberFormatException ignored) {
                        // Taelleren bliver staaende paa nul.
                    }
                }
            }
            // 6.16: forbruget vejes efter fyldmaengden. Halv-enhederne bruges,
            // naar de findes; ellers regnes som foer med et helt kammer pr.
            // fyring.
            WoodFire.ensureFillAuto(context);
            boolean vejet = !TimerStore.woodAutoUnitsYear(context).isEmpty();
            int autoUnitsDay = vejet
                    ? TimerStore.woodAutoUnitsDay(context, yesterday) : autoDay * 2;
            int autoUnitsYear = vejet
                    ? TimerStore.woodAutoUnitsInYear(context, year) : autoYear * 2;
            // Hvor mange af de seneste ti fyringer der faktisk har et
            // fyldmaerke. Det er tallet, der afgoer, om fyldknapperne kan
            // undvaeres - og om et tryk bliver tabt.
            int marked = 0;
            int counted = 0;
            for (WoodModel.Burn burn : burns) {
                if (counted >= 10) {
                    break;
                }
                counted++;
                if (!TimerStore.woodFillNear(context, burn.at).isEmpty()) {
                    marked++;
                }
            }
            double perFill = WoodVolume.perFill(context);
            Diag.log(context, "dag;resume;dato=" + yesterday
                    + ";maalte_i_dag=" + measured
                    + ";fyld_i_dag=" + fillsDay
                    + ";fyld_i_aar=" + fillsYear
                    + ";auto_i_dag=" + autoDay
                    + ";auto_i_aar=" + autoYear
                    + ";rm_i_aar=" + (perFill > 0
                    ? WoodVolume.rm(fillsYear * perFill) : "-")
                    // 5.53: forbruget staar to gange - af trykkene (rm_i_aar,
                    // rm_dag) og af kurven (rm_auto_*). Knaptaellingen er frossen
                    // siden 5.83 og vejes ikke. 6.16: kurvens rummeter vejes
                    // efter fyldmaengden, og antallet af halve fyringer skrives
                    // med, saa det kan ses, hvorfor tallet er lavere end
                    // antal x et helt kammer.
                    + ";rm_dag=" + (perFill > 0
                    ? WoodVolume.rm(fillsDay * perFill) : "-")
                    + ";rm_auto_dag=" + (perFill > 0
                    ? WoodVolume.rm(WoodVolume.rmOfUnits(autoUnitsDay, perFill)) : "-")
                    + ";rm_auto_aar=" + (perFill > 0
                    ? WoodVolume.rm(WoodVolume.rmOfUnits(autoUnitsYear, perFill)) : "-")
                    + ";kammer=" + (perFill > 0 ? "ja" : "nej")
                    + ";fyld_daekning=" + marked + "/" + counted
                    + ";auto_halv_dag=" + Math.max(0, 2 * autoDay - autoUnitsDay)
                    + ";auto_halv_aar=" + Math.max(0, 2 * autoYear - autoUnitsYear));
        } catch (Exception ignored) {
            // Et resume maa ikke kunne stoppe et tjek.
        }
    }
}
