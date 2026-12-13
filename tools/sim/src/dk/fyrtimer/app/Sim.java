package dk.fyrtimer.app;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Afspiller en syntetisk temperaturkurve gennem appens EGEN kode.
 *
 * Kurven er en CSV med "minutter;temperatur" pr. linje (semikolon), og linjer
 * der starter med # springes over. For hvert punkt saettes uret til
 * basis + minutter*60, og WoodFire.sample kaldes - praecis den vej appen selv
 * maaler. Dermed koerer anker, klamp, slip, bud og laering i den rigtige kode.
 *
 * Historikken kan seedes med de 13 fyringer, telefonen har, saa modellen staar
 * i samme tilstand som i drift. Uden seed er historikken tom, og estimatet er
 * "provisional" i over to timer - det giver absurde fejl og kan ikke
 * sammenlignes med telefonen.
 *
 * Brug:
 *   java -cp build/classes:lib/json.jar dk.fyrtimer.app.Sim <kurve.csv> [basis-epoch] [--no-seed]
 */
public final class Sim {

    /**
     * De 13 fyringer appen har lært, som start=varighed fra loggens
     * braende;gemt-linje 7/12. Ældste først, saa WoodModel.add giver samme
     * rækkefølge som på telefonen (nyeste først).
     */
    private static final long[] SEED_AT = {
            1795887907L, 1795940827L, 1796017324L, 1796070663L, 1796073965L,
            1796147465L, 1796229309L, 1796284804L, 1796308698L, 1796386265L,
            1796458806L, 1796505668L, 1796566386L
    };
    private static final int[] SEED_MINUTES = {
            315, 581, 822, 840, 677, 490, 847, 357, 966, 763, 698, 899, 1005
    };

    /**
     * Syntetiske, aeldere fyringer. 5.76 fjernede den lineaere model, saa de
     * bruges ikke laengere; de staar kun tilbage, fordi simuleringen kan seede
     * med dem (--seed-extra). Vaerdierne er typiske for loggens fyringer, men
     * de er IKKE maalte.
     */
    private static final int[] EXTRA_MINUTES = {780, 640, 850};

    private Sim() {
    }

    public static void main(String[] args) throws Exception {
        boolean seed = true;
        boolean seedReal = false;
        int seedExtra = 0;
        String curvePath = null;
        long base = 1796600000L;
        boolean baseSet = false;
        for (String arg : args) {
            if ("--no-seed".equals(arg)) {
                seed = false;
            } else if ("--seed".equals(arg)) {
                seed = true;
            } else if (arg.startsWith("--seed-extra=")) {
                seedExtra = Integer.parseInt(arg.substring("--seed-extra=".length()).trim());
            } else if ("--seed-real".equals(arg)) {
                seedReal = true;
            } else if (curvePath == null) {
                curvePath = arg;
            } else if (!baseSet) {
                base = Long.parseLong(arg);
                baseSet = true;
            }
        }
        if (curvePath == null) {
            System.out.println("Brug: java -cp build/classes:lib/json.jar "
                    + "dk.fyrtimer.app.Sim <kurve.csv> [basis-epoch] [--no-seed]");
            return;
        }
        File curve = new File(curvePath);
        if (!curve.exists()) {
            System.out.println("Kurven findes ikke: " + curve.getAbsolutePath());
            return;
        }

        List<Integer> mins = new ArrayList<>();
        List<Double> temps = new ArrayList<>();
        // Pillefyret er som udgangspunkt slukket: en kurve beskriver braendet.
        // Vil man simulere, mens pillerne koerer, skrives det i en kommentar:
        //   # state: state_5     (pillefyret koerer)
        //   # kw: 11            (dets effekt)
        String state = "state_9";
        double kw = 0.0;
        // 5.84: "# pille: 0-50 14" lader pillefyret koere fra minut 0 til 50
        // med 14 kW og slukker det derefter. Uden linjen koerer det som foer.
        int pilleFra = -1;
        int pilleTil = -1;
        double pilleKw = 14.0;
        int facitMin = -1;
        // 5.72: "# anker: 5" laaser et anker 5 minutter inde i kurven, som en
        // aeldre version kunne have gjort det. Bruges af flatfix.py.
        int presetAnchorMin = -1;
        boolean presetAnchorSet = false;
        // 5.75: "# fyld: 20" saetter et fyldmaerke 20 minutter inde i kurven,
        // som MainActivity goer det, naar fyringen ikke er fundet endnu.
        int presetFillMin = -1;
        // 5.74: "# kammer: h;b;l" saetter braendkammeret i cm, saa loftet fra
        // energibudgettet kan proeves. Uden linjen er kammeret ikke maalt, og
        // loftet er 0 - praecis som paa en telefon uden maalte maal.
        double[] kammer = null;
        List<String> lines = Files.readAllLines(curve.toPath(), StandardCharsets.UTF_8);
        for (String raw : lines) {
            String line = raw.trim();
            if (line.startsWith("#")) {
                String body = line.substring(1).trim();
                String lower = body.toLowerCase(java.util.Locale.US);
                if (lower.startsWith("state:")) {
                    state = body.substring(6).trim();
                } else if (lower.startsWith("kw:")) {
                    try {
                        kw = Double.parseDouble(body.substring(3).trim().replace(',', '.'));
                    } catch (NumberFormatException ignored) {
                        // Behold standarden.
                    }
                } else if (lower.startsWith("pille:")) {
                    String[] dele = body.substring(6).trim().split("[ -]");
                    if (dele.length >= 2) {
                        try {
                            pilleFra = Integer.parseInt(dele[0].trim());
                            pilleTil = Integer.parseInt(dele[1].trim());
                            if (dele.length >= 3) {
                                pilleKw = Double.parseDouble(
                                        dele[2].trim().replace(',', '.'));
                            }
                        } catch (NumberFormatException ignored) {
                            pilleFra = -1;
                            pilleTil = -1;
                        }
                    }
                } else if (lower.startsWith("anker:")) {
                    try {
                        presetAnchorMin = (int) Math.round(Double.parseDouble(
                                body.substring(6).trim().replace(',', '.')));
                        presetAnchorSet = true;
                    } catch (NumberFormatException ignored) {
                        // Uden et tal laases intet anker.
                    }
                } else if (lower.startsWith("fyld:")) {
                    try {
                        presetFillMin = (int) Math.round(Double.parseDouble(
                                body.substring(5).trim().replace(',', '.')));
                    } catch (NumberFormatException ignored) {
                        presetFillMin = -1;
                    }
                } else if (lower.startsWith("kammer:")) {
                    String[] side = body.substring(7).trim().split("[;x,]");
                    if (side.length >= 3) {
                        try {
                            kammer = new double[]{
                                    Double.parseDouble(side[0].trim()),
                                    Double.parseDouble(side[1].trim()),
                                    Double.parseDouble(side[2].trim())};
                        } catch (NumberFormatException ignored) {
                            kammer = null;
                        }
                    }
                } else if (lower.startsWith("varighed_minutter:")) {
                    try {
                        facitMin = (int) Math.round(Double.parseDouble(
                                body.substring(18).trim().replace(',', '.')));
                    } catch (NumberFormatException ignored) {
                        // Facit kan ogsaa regnes ud af kurven.
                    }
                }
                continue;
            }
            if (line.isEmpty()) {
                continue;
            }
            String[] pair = line.split(";");
            if (pair.length < 2) {
                continue;
            }
            try {
                mins.add((int) Math.round(Double.parseDouble(pair[0].trim())));
                temps.add(Double.parseDouble(pair[1].trim()));
            } catch (NumberFormatException ignored) {
                // En oedelagt linje maa ikke stoppe simuleringen.
            }
        }
        if (mins.isEmpty()) {
            System.out.println("Kurven har ingen punkter.");
            return;
        }

        File dir = new File("build/tmp");
        Context context = new Context(dir);
        File logFile = new File(dir, "fyrtimer-log.txt");
        if (logFile.exists() && !logFile.delete()) {
            System.out.println("Advarsel: den gamle log kunne ikke slettes.");
        }
        TimerStore.clearWood(context);
        if (kammer != null) {
            TimerStore.setWoodChamber(context, "h", kammer[0]);
            TimerStore.setWoodChamber(context, "b", kammer[1]);
            TimerStore.setWoodChamber(context, "l", kammer[2]);
            System.out.println("# kammer: " + kammer[0] + "x" + kammer[1]
                    + "x" + kammer[2] + " cm");
        }
        int seeded = 0;
        if (seed) {
            seeded = seedReal ? seedReal(context) : seed(context, seedExtra);
        }
        if (presetAnchorSet) {
            long at = base + presetAnchorMin * 60L;
            TimerStore.setWoodAnchorBurn(context, at);
            TimerStore.setWoodRiseAnchor(context, at);
            JSONObject preset = new JSONObject();
            preset.put("burn_start", at);
            preset.put("ok", false);
            TimerStore.setWoodEstimate(context, preset.toString());
            // 5.50-rettelsen er brugt op paa telefonen (sat 6/12), saa
            // proeven rammer den vej, der er tilbage: flad-rettelsen.
            TimerStore.setAnchor550Done(context);
            System.out.println("# laast anker forud: min=" + presetAnchorMin
                    + " (" + at + ")");
        }
        if (presetFillMin >= 0) {
            long tap = base + presetFillMin * 60L;
            TimerStore.setWoodFill(context, tap, "fyldt", tap);
            System.out.println("# fyldmaerke forud: min=" + presetFillMin
                    + " (" + tap + ")");
        }
        List<WoodModel.Burn> before = WoodModel.load(context);

        System.out.println("# kurve=" + curve.getName() + " punkter=" + mins.size()
                + " basis=" + base + " state=" + state + " kw=" + kw
                + (pilleFra >= 0 ? " pille=" + pilleFra + "-" + pilleTil
                        + "," + pilleKw + "kW" : "")
                + " seed=" + (seed ? "ja" : "nej")
                + " fyringer=" + before.size() + " komplet=" + WoodModel.completeCount(before)
                + " skaevhed=" + String.format(java.util.Locale.US, "%.2f",
                        TimerStore.woodBias(context)));
        System.out.println("min\ttemp\tok\treason\t  min\ttotal\t   inde\tstart\tprov");

        int threshold = 60;
        int anchorMin = -1;
        int budAtAnchor = -1;
        int elapsedAtAnchor = -1;
        int endMin = -1;
        boolean above = false;
        double peak = 0;
        int lastBud = -1;
        int lastBudInde = -1;
        int lastBudMin = -1;

        for (int i = 0; i < mins.size(); i++) {
            int minute = mins.get(i);
            double temp = temps.get(i);
            Clock.set(base + minute * 60L);
            double kwNu = kw;
            String stateNu = state;
            if (pilleFra >= 0 && minute >= pilleFra && minute <= pilleTil) {
                kwNu = pilleKw;
                stateNu = "state_5";
            }
            JSONObject out = WoodFire.sample(context, temp, false, kwNu, Double.NaN, stateNu,
                    null, null, null);
            threshold = out.optInt("threshold", threshold);
            long start = out.optLong("burn_start", 0L);
            int bud = out.has("min") ? (int) Math.round(out.optDouble("min", 0)) : -1;
            int inde = out.has("burn") ? (int) Math.round(out.optDouble("burn", 0)) : -1;
            double total = out.optDouble("total", Double.NaN);
            if (start > 0 && anchorMin < 0 && bud > 0) {
                anchorMin = minute;
                budAtAnchor = bud;
                elapsedAtAnchor = inde;
            }
            if (temp > peak) {
                peak = temp;
            }
            // Det sidste rolige bud: det er det tal, appen stod paa, da
            // fyringen sluttede - ikke det foerste foreloebige gaet.
            if (bud > 0 && !out.optBoolean("prov", false)) {
                lastBud = bud;
                lastBudInde = inde;
                lastBudMin = minute;
            }
            if (temp >= threshold) {
                above = true;
            } else if (above && endMin < 0) {
                endMin = minute;
            }
            System.out.println(minute + "\t" + String.format(java.util.Locale.US, "%.1f", temp)
                    + "\t" + (out.optBoolean("ok", false) ? "ja" : "nej")
                    + "\t" + out.optString("reason", "-")
                    + "\t" + (bud < 0 ? "-" : String.valueOf(bud))
                    + "\t" + (Double.isNaN(total) ? "-" : String.valueOf(Math.round(total)))
                    + "\t" + (inde < 0 ? "-" : String.valueOf(inde))
                    + "\t" + (start > 0 ? String.valueOf(start) : "-")
                    + "\t" + (out.optBoolean("prov", false) ? "1" : "0"));
        }

        List<WoodModel.Burn> burns = WoodModel.load(context);
        System.out.println("--- laert: " + burns.size() + " fyringer, komplet="
                + WoodModel.completeCount(burns) + " ---");
        for (WoodModel.Burn burn : burns) {
            System.out.println("  start=" + burn.at
                    + " varighed=" + Math.round(burn.minutes)
                    + " bud=" + (Double.isNaN(burn.predicted) ? "-"
                            : String.valueOf(Math.round(burn.predicted)))
                    + " top=" + Math.round(burn.peak)
                    + " ro=" + (Double.isNaN(burn.ro) ? "-"
                            : String.valueOf(Math.round(burn.ro)))
                    + " flad=" + (burn.flat ? "ja" : "nej"));
        }

        // Det foerste bud, appen faktisk gemte - det er det, fejlen maales paa.
        int storedBud = -1;
        int storedInde = -1;
        String storedTotal = "-";
        if (logFile.exists()) {
            for (String line : Files.readAllLines(logFile.toPath(), StandardCharsets.UTF_8)) {
                if (line.contains(";braende;bud;")) {
                    storedBud = numberAfter(line, ";min=", -1);
                    storedInde = numberAfter(line, ";inde=", -1);
                    String rest = line.substring(line.indexOf(";total=") + 7);
                    storedTotal = rest.split(";")[0];
                    break;
                }
            }
        }

        // 5.59: det rolige bud, appen gemte undervejs (braende;bud;igen).
        int roBud = -1;
        int roInde = -1;
        if (logFile.exists()) {
            for (String line : Files.readAllLines(logFile.toPath(), StandardCharsets.UTF_8)) {
                if (line.contains(";braende;bud;igen;")) {
                    // 5.59: forventet er den samlede laengde fra ankeret og
                    // kan sammenlignes direkte med kurvens facit.
                    roBud = numberAfter(line, ";forventet=", -1);
                    roInde = numberAfter(line, ";inde=", -1);
                    break;
                }
            }
        }

        if (endMin < 0) {
            endMin = mins.get(mins.size() - 1);
        }
        int fact = facitMin > 0 ? facitMin : endMin;
        System.out.println("--- facit ---");
        System.out.println("  kurvens facit (filen)=" + (facitMin > 0 ? String.valueOf(facitMin) : "-")
                + "  krydsning under " + threshold + "=" + endMin);
        System.out.println("  top=" + Math.round(peak) + "  skaevhed="
                + String.format(java.util.Locale.US, "%.2f", TimerStore.woodBias(context))
                + "  fyringer=" + WoodModel.completeCount(burns));
        if (storedBud > 0) {
            int predictedTotal = storedBud + Math.max(0, storedInde);
            System.out.println("  foerste gemte bud: " + storedBud + " min ved inde=" + storedInde
                    + " (total=" + storedTotal + ") -> forudsagt " + predictedTotal
                    + " min fra anker, fejl=" + Math.round(
                    (predictedTotal - fact) * 100.0 / fact) + " %");
        } else {
            System.out.println("  intet bud blev gemt i kurven");
        }
        if (roBud > 0) {
            System.out.println("  roligt gemte bud: " + roBud + " min fra anker ved inde="
                    + roInde + ", fejl="
                    + Math.round((roBud - fact) * 100.0 / fact) + " %");
        } else {
            System.out.println("  intet roligt bud blev gemt i kurven");
        }
        if (lastBud > 0) {
            int predictedTotal = lastBud + Math.max(0, lastBudInde);
            System.out.println("  sidste rolige bud: " + lastBud + " min ved min="
                    + lastBudMin + " (inde=" + lastBudInde + ") -> forudsagt "
                    + predictedTotal + " min fra anker, fejl=" + Math.round(
                    (predictedTotal - fact) * 100.0 / fact) + " %");
        }
        if (anchorMin >= 0 && budAtAnchor > 0) {
            System.out.println("  anker ved min=" + anchorMin + "  inde=" + elapsedAtAnchor
                    + " min  foerste viste bud=" + budAtAnchor);
        } else {
            System.out.println("  intet anker blev sat i kurven");
        }

        if (logFile.exists()) {
            System.out.println("--- log (braende/optaending) ---");
            for (String line : Files.readAllLines(logFile.toPath(), StandardCharsets.UTF_8)) {
                if (line.contains(";braende;") || line.contains(";optaending;")
                        || line.contains(";laert;")) {
                    System.out.println("  " + line);
                }
            }
        }
        Clock.reset();
    }

    /** Et tal efter en markoer i en loglinje, fx ;min=123 -> 123. */
    private static int numberAfter(String line, String marker, int fallback) {
        int at = line.indexOf(marker);
        if (at < 0) {
            return fallback;
        }
        String rest = line.substring(at + marker.length());
        int end = 0;
        while (end < rest.length() && (Character.isDigit(rest.charAt(end))
                || (end == 0 && rest.charAt(end) == '-'))) {
            end++;
        }
        try {
            return Integer.parseInt(rest.substring(0, end));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    /**
     * Seeder historikken med telefonens 13 fyringer, saa modellen staar i
     * samme tilstand som i drift (komplet=13). Skævhed og svinggraense seedes
     * med de værdier, telefonen stod på 7/12, fordi de indgår i buddet.
     *
     * Felter, der ikke findes pr. fyring i 24-timers-loggen (top, stigning,
     * fald, forløb), er sat til typiske værdier fra loggens udfaldslinjer:
     * top 76-80, stigning 31-34 K, fald -6 K/time, start 45,5. De præcise
     * tal findes kun for de nyeste fyringer.
     */
    /**
     * Seeder historikken med de fyringer, appen selv har logget traek for
     * (tools/sim/seed-real.csv). Top, stigning, fald og starttemperatur er
     * her MAALTE, ikke gaettede. Udetemperatur og vind findes ikke pr. fyring
     * i loggen og bruges som typiske vaerdier.
     */
    private static int seedReal(Context context) {
        File file = new File("seed-real.csv");
        if (!file.exists()) {
            file = new File("tools/sim/seed-real.csv");
        }
        int count = 0;
        try {
            for (String raw : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("varighed")) {
                    continue;
                }
                String[] part = line.split(";");
                if (part.length < 9) {
                    continue;
                }
                WoodModel.Burn burn = new WoodModel.Burn();
                burn.minutes = Integer.parseInt(part[0].trim());
                int bud = (int) Math.round(Double.parseDouble(part[1].trim()));
                burn.peak = Double.parseDouble(part[2].trim());
                burn.start = Double.parseDouble(part[3].trim());
                burn.rise = Double.parseDouble(part[4].trim());
                burn.drift = Double.parseDouble(part[5].trim());
                burn.draws = Integer.parseInt(part[6].trim());
                burn.flat = "1".equals(part[7].trim());
                burn.at = Long.parseLong(part[8].trim());
                burn.outdoor = 4.0;
                burn.wind = 2.5;
                burn.fill = 0.5;
                for (int k = 0; k < burn.progress.length; k++) {
                    burn.progress[k] = 0.9 - 0.1 * k;
                }
                if (bud >= 20) {
                    burn.predicted = bud;
                }
                WoodModel.add(context, burn);
                count++;
            }
        } catch (Exception exc) {
            System.out.println("Seed-fejl: " + exc);
        }
        context.getSharedPreferences("fyrtimer", Context.MODE_PRIVATE).edit()
                .putFloat("wood_bias", 0.25f)
                .putFloat("wood_swing_pellet2", 0.497f)
                .putFloat("wood_swing_wood2", 1.817f)
                .apply();
        return count;
    }

    private static int seed(Context context, int extra) {
        for (int i = 0; i < SEED_AT.length; i++) {
            WoodModel.Burn burn = new WoodModel.Burn();
            burn.minutes = SEED_MINUTES[i];
            burn.at = SEED_AT[i];
            burn.peak = 76 + (i % 5);
            burn.rise = 31 + (i % 4);
            burn.start = 45.5;
            burn.outdoor = 4.0;
            burn.wind = 2.5;
            burn.drift = -6.0;
            burn.draws = 0;
            burn.fill = 0.5;
            // Forloebet gemmes ikke pr. fyring i loggen. Et jaevnt fald fra
            // 0,9 til 0,1 er den form, de malede fyringer har.
            for (int k = 0; k < burn.progress.length; k++) {
                burn.progress[k] = 0.9 - 0.1 * k;
            }
            // Kun de bud, loggen kender. Resten er ukendte og maa ikke gaettes -
            // NaN springes over i fejlbaand og traefsikkerhed.
            if (SEED_MINUTES[i] == 1005) {
                burn.predicted = 632;
            } else if (SEED_MINUTES[i] == 899) {
                burn.predicted = 238;
            } else if (SEED_MINUTES[i] == 822) {
                burn.predicted = 340;
            }
            WoodModel.add(context, burn);
        }
        // Skaevhed og svinggraense er en del af tilstanden paa telefonen.
        context.getSharedPreferences("fyrtimer", Context.MODE_PRIVATE).edit()
                .putFloat("wood_bias", 0.25f)
                .putFloat("wood_swing_pellet2", 0.497f)
                .putFloat("wood_swing_wood2", 1.817f)
                .apply();
        for (int i = 0; i < extra && i < EXTRA_MINUTES.length; i++) {
            WoodModel.Burn burn = new WoodModel.Burn();
            burn.minutes = EXTRA_MINUTES[i];
            burn.at = SEED_AT[0] - (i + 1) * 3 * 86400L;
            burn.peak = 77 + (i % 3);
            burn.rise = 32 + (i % 2);
            burn.start = 45.5;
            burn.outdoor = 4.0;
            burn.wind = 2.5;
            burn.drift = -6.0;
            burn.draws = 0;
            burn.fill = 0.5;
            for (int k = 0; k < burn.progress.length; k++) {
                burn.progress[k] = 0.9 - 0.1 * k;
            }
            WoodModel.add(context, burn);
        }
        return SEED_AT.length + Math.min(extra, EXTRA_MINUTES.length);
    }
}
