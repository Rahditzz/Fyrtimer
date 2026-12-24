package dk.fyrtimer.app;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.RingtoneManager;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Viser appens UI i en WebView og udfører alle netværkskald i Java,
 * så StokerCloud kan kontaktes uden CORS-bøvl. Auto-slukningen ligger
 * hos AlarmManager + StopReceiver, ikke i WebView'en.
 */
public class MainActivity extends Activity {

    private WebView webView;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    // Egne traade til indstillingerne, saa de ikke blokerer status-opdateringerne.
    private final ExecutorService settingsWorker = Executors.newSingleThreadExecutor();
    // Opdatering af appen tager tid og skal ikke dele traad med de andre kald.
    private final ExecutorService updateWorker = Executors.newSingleThreadExecutor();

    /**
     * Den udgivne APK ligger offentligt i repoet. API-linket bruges foerst,
     * fordi det altid giver den nyeste fil - det direkte link kan komme fra en
     * cache og vaere et par minutter bagud lige efter en udgivelse.
     */
    private static final String APK_URL_API =
            "https://api.github.com/repos/Rahditzz/Fyrtimer/contents/releases/Fyrtimer.apk?ref=main";
    private static final String APK_URL =
            "https://raw.githubusercontent.com/Rahditzz/Fyrtimer/main/releases/Fyrtimer.apk";
    // Sidste raa controllerdata, saa indstillingerne kan laeses ud af dem.
    private volatile String lastControllerBody;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Foerst af alt: en fejl skal kunne læses i Status, efter appen er crashet.
        CrashLog.install(this);
        // Foerste linje i loggen: hvilken version der koerer paa hvilken Android.
        Diag.log(this, "start;version=" + versionName(this) + ";android=" + Build.VERSION.SDK_INT);

        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDefaultTextEncodingName("utf-8");
        // WebView'en ignorerer telefonens skriftstoerrelse, saa den overfoeres her.
        float fontScale = getResources().getConfiguration().fontScale;
        settings.setTextZoom(Math.round(Math.max(0.85f, Math.min(1.6f, fontScale)) * 100f));
        // Siden ligger i appens egne assets og maa hverken hente eller aabne noget udefra,
        // saa broen til Java ikke kan naas af fremmed indhold.
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setAllowContentAccess(false);
        settings.setSaveFormData(false);
        settings.setGeolocationEnabled(false);
        settings.setSupportMultipleWindows(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        // Ingen skal kunne inspicere WebView'en over adb - ogsaa selv om APK'en er debug-signeret.
        WebView.setWebContentsDebuggingEnabled(false);
        webView.setBackgroundColor(0xFF0F1216);
        webView.setWebViewClient(new WebViewClient() {
            // Appen har ingen links ud; alt der proever at navigere væk afvises.
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return true;
            }
        });
        // Uden en WebChromeClient svarer confirm() altid nej i en WebView.
        webView.setWebChromeClient(new WebChromeClient());
        webView.addJavascriptInterface(new Bridge(), "Native");
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");

        askForNotificationPermission();
        restoreAlarm();
        // En ny version skal melde sig med det samme, naar appen aabnes - ikke
        // foerst ved naeste baggrundstjek.
        announceVersion();
    }

    /**
     * Sender loggen, naar appen aabnes efter en ny version, saa en opdatering
     * kan ses fra GitHub med det samme. Der sendes kun én gang pr. version
     * (noeglen huskes), og netvaerket maa ikke ligge paa hovedtraaden.
     */
    private void announceVersion() {
        new Thread(() -> {
            try {
                Diag.logVersionOnce(this);
                LogReminder.announceVersion(this);
            } catch (Exception ignored) {
                // Naeste aabning eller naeste tjek proever igen.
            }
        }, "fyrtimer-version").start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 5.14: kaeden skal rejse sig selv, naar appen aabnes. En alarm, der
        // blev spist i baggrunden, bliver ellers ikke planlagt igen.
        try {
            WoodFire.reschedule(this);
        } catch (Exception ignored) {
            // Et tjek maa ikke kunne forhindre appen i at aabne.
        }
        if (webView != null) {
            // Timere og JavaScript genoptages, naar appen kommer frem igen.
            webView.onResume();
            webView.evaluateJavascript("window.onResume && window.onResume()", null);
        }
    }

    @Override
    protected void onPause() {
        // Uden dette bliver WebView'ens 25-sekunders-interval ved med at hente
        // status fra StokerCloud, mens appen ligger i baggrunden.
        if (webView != null) {
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        settingsWorker.shutdownNow();
        updateWorker.shutdownNow();
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    private void askForNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 100) {
            // Foerst nu kan beskeden vises, saa den hentes med friske tal.
            worker.execute(() -> status());
        } else if (requestCode == REQ_LOCATION) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                deliverLocation();
            } else {
                failLocation("Appen m\u00e5 ikke bruge telefonens position - sl\u00e5 det til i Android");
            }
        }
    }

    /** Saetter alarmen igen, hvis der stadig løber en timer (fx efter en genstart). */
    private void restoreAlarm() {
        // Baade slukkealarmen og baggrundsovervaagningen skal genoprettes.
        WatchReceiver.reschedule(this);
        long stopAt = TimerStore.stopAt(this);
        if (stopAt <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        AlarmScheduler.schedule(this, stopAt <= now ? now + 1000L : stopAt);
    }

    // -- bro til JavaScript ------------------------------------------------- //

    private interface Job {
        JSONObject call() throws Exception;
    }

    private final class Bridge {

        @JavascriptInterface
        public void status(int id) {
            background(id, MainActivity.this::status);
        }

        /**
         * Hvad der blev trykket på i appen. Skrives i loggen, så et skævt
         * estimat kan forklares uden at gætte på, hvad der blev trykket først.
         */
        @JavascriptInterface
        public void note(String what) {
            if (what == null || what.isEmpty()) {
                return;
            }
            StringBuilder clean = new StringBuilder(what.length());
            for (int i = 0; i < what.length() && clean.length() < 90; i++) {
                char c = what.charAt(i);
                // Semikolon skiller loggens felter, og et tryk må ikke kunne
                // skrive en linje, der ser ud som noget andet.
                clean.append(c == ';' || c == '\n' || c == '\r' || c < ' ' ? ' ' : c);
            }
            String line = clean.toString().trim();
            if (!line.isEmpty()) {
                Diag.log(MainActivity.this, line);
            }
        }

        @JavascriptInterface
        public void start(int id, int minutes) {
            background(id, () -> startTimer(minutes));
        }

        @JavascriptInterface
        public void startManual(int id) {
            background(id, MainActivity.this::startManualFire);
        }

        @JavascriptInterface
        public void stop(int id) {
            background(id, MainActivity.this::stopNow);
        }

        @JavascriptInterface
        public void cancel(int id) {
            background(id, MainActivity.this::cancelTimer);
        }

        @JavascriptInterface
        public void force(int id, int minutes) {
            background(id, () -> startForce(minutes));
        }

        @JavascriptInterface
        public void endForce(int id, boolean alsoStop) {
            background(id, () -> finishForce(alsoStop, alsoStop ? "stop" : "annuller"));
        }

        @JavascriptInterface
        public void save(int id, String user, String password) {
            background(id, () -> saveConfig(user, password));
        }

        @JavascriptInterface
        public void logout(int id) {
            background(id, MainActivity.this::logout);
        }

        @JavascriptInterface
        public void backup(int id) {
            // Filvælgeren skal aabnes fra UI-traaden.
            runOnUiThread(() -> startBackup(id));
        }

        @JavascriptInterface
        public void restore(int id) {
            runOnUiThread(() -> startRestore(id));
        }

        @JavascriptInterface
        public void applyBackup(int id, String json) {
            backgroundOn(settingsWorker, id, () -> applyBackupValues(json));
        }

        @JavascriptInterface
        public void backupAll(int id, String local, String passphrase) {
            // WebView'ets egne lister (kalibrering, blæserlog) ligger i
            // localStorage og ikke i indstillingerne, så de kommer med her.
            pendingLocalJson = local;
            pendingPassphrase = passphrase;
            // Filvælgeren skal aabnes fra UI-traaden.
            runOnUiThread(() -> startBackupAll(id));
        }

        @JavascriptInterface
        public void restoreAll(int id) {
            runOnUiThread(() -> startRestoreAll(id));
        }

        @JavascriptInterface
        public void applyBackupAll(int id, String passphrase) {
            backgroundOn(settingsWorker, id, () -> applyAllBackup(passphrase));
        }

        @JavascriptInterface
        public void augerRun(int id, int seconds) {
            background(id, () -> runAuger(seconds));
        }

        /** 6.18: Manuel styring - tvangskør den eksterne snegl i x minutter. */
        @JavascriptInterface
        public void startAugerForce(int id, int minutes) {
            background(id, () -> MainActivity.this.startAugerForce(minutes));
        }

        /** 6.18: Manuel styring - stop tvangskørslen af den eksterne snegl. */
        @JavascriptInterface
        public void stopAugerForce(int id) {
            background(id, MainActivity.this::stopAugerForce);
        }

        @JavascriptInterface
        public void augerValue(int id) {
            backgroundOn(settingsWorker, id, MainActivity.this::augerValue);
        }

        @JavascriptInterface
        public void saveAuger(int id, int grams) {
            backgroundOn(settingsWorker, id, () -> saveAugerValue(grams));
        }

        @JavascriptInterface
        public void raw(int id) {
            background(id, MainActivity.this::rawData);
        }

        @JavascriptInterface
        public void saveTempAlarm(int id, boolean enabled, int threshold, int minutes,
                                  boolean quiet, String quietFrom, String quietTo,
                                  String sound) {
            background(id, () -> saveTempAlarmSettings(enabled, threshold, minutes,
                    quiet, quietFrom, quietTo, sound));
        }

        @JavascriptInterface
        public void dismissTempAlarm(int id) {
            background(id, () -> {
                TempAlarm.dismiss(MainActivity.this);
                return MainActivity.this.status();
            });
        }

        @JavascriptInterface
        public void snoozeTempAlarm(int id, int minutes) {
            background(id, () -> {
                TempAlarm.snooze(MainActivity.this, minutes);
                return MainActivity.this.status();
            });
        }

        /** Braendkammerets tre indvendige maal i cm. */
        @JavascriptInterface
        public void saveWoodChamber(int id, String height, String width, String length) {
            background(id, () -> saveWoodChamberValues(height, width, length));
        }

        @JavascriptInterface
        public void saveWood(int id, boolean enabled, String lat, String lon, boolean notify,
                            int empty) {
            background(id, () -> saveWoodSettings(enabled, lat, lon, notify, empty));
        }

        @JavascriptInterface
        public void deleteLastBurn(int id) {
            background(id, MainActivity.this::deleteLastBurn);
        }

        /**
         * Flytter starten paa den fyring, der er i gang, med et antal minutter.
         * Negativ er tidligere. Rettelsen gemmes, saa de naeste ankere bliver
         * sat samme sted.
         */
        @JavascriptInterface
        public void setWoodStart(int id, String time) {
            background(id, () -> applyWoodStart(time));
        }

        /**
         * Hvor meget der blev fyldt paa i den fyring, der er i gang. Et maerke
         * paa den ene fyring - ikke en indstilling - og uden et tryk sker der
         * ingenting.
         */
        @JavascriptInterface
        public void setWoodFill(int id, String size) {
            background(id, () -> {
                JSONObject out = new JSONObject();
                try {
                    JSONObject est = TimerStore.woodEstimateJson(MainActivity.this);
                    String clean = size == null ? "" : size.trim();
                    if (clean.isEmpty()) {
                        out.put("ok", false);
                        out.put("error", "Ingen fyldmængde valgt.");
                        return out;
                    }
                    // 6.17: kun en fyring, der faktisk braender, maa vaere
                    // anker (woodAnchorBurn). Staar estimatet paa "below", er
                    // burn_start fra den forrige fyring og maa ikke bruges.
                    // Er fyringen ikke fundet endnu, gemmes maerket paa nu -
                    // woodFillNear finder den inden for halvanden time.
                    long nowSeconds = System.currentTimeMillis() / 1000L;
                    long start = liveFillStart(MainActivity.this, est, nowSeconds);
                    boolean live = start > 0;
                    long anchor = live ? start : nowSeconds;
                    // Et tryk paa den knap, der allerede staar, fjerner maerket.
                    // Saa kan et forkert tryk fortrydes uden at aendre andet.
                    String existing = TimerStore.woodFillAt(MainActivity.this, anchor);
                    long existingTap = TimerStore.woodFillTapAt(MainActivity.this, anchor);
                    // 5.57: er fyringen ikke fundet endnu, ligger maerket paa
                    // tryktidspunktet. Foer blev fortrydelsen kun fundet, hvis
                    // det andet tryk faldt i samme sekund; ellers blev der sat
                    // et nyt maerke, og én paafyldning blev talt to gange (7/12
                    // 16.11.48 og 16.11.49). Nu findes det nyeste maerke inden
                    // for to minutter i stedet.
                    if (!live) {
                        long recent = TimerStore.woodFillTapAnchor(MainActivity.this,
                                nowSeconds, 120L);
                        if (recent > 0L) {
                            anchor = recent;
                            existing = TimerStore.woodFillAt(MainActivity.this, anchor);
                            existingTap = TimerStore.woodFillTapAt(MainActivity.this, anchor);
                        }
                    }
                    // Kun et tryk lige efter det forrige maa fjerne maerket. Et
                    // fornyet tryk ti minutter senere er ikke en fortrydelse -
                    // det er et nyt forsøg efter at have glemt sit tryk.
                    if (!existing.isEmpty() && existing.equalsIgnoreCase(clean)
                            && Math.abs(nowSeconds - existingTap) <= 120) {
                        TimerStore.clearWoodFill(MainActivity.this, anchor);
                        // 5.57: taellingen skal ned igen, naar maerket fjernes.
                        // Ellers gav «fyldt, fjernet, fyldt» to fyldninger for
                        // én paafyldning.
                        TimerStore.dropWoodFill(MainActivity.this, anchor);
                        Diag.log(MainActivity.this, "braende;fyld=fjernet"
                                + ";burn_start=" + (live ? String.valueOf(start) : "-")
                                + ";kl=" + anchor + ";levende=" + (live ? 1 : 0)
                                + ";aar=" + TimerStore.woodFillsInYear(MainActivity.this, anchor));
                        out.put("ok", true);
                        out.put("cleared", true);
                        out.put("message", "Fyldmærket er fjernet.");
                        return out;
                    }
                    // 5.57: et nyt tryk inden for to minutter paa samme fyring
                    // retter maengden - det er ikke en ekstra paafyldning.
                    boolean correction = !existing.isEmpty()
                            && Math.abs(nowSeconds - existingTap) <= 120;
                    TimerStore.setWoodFill(MainActivity.this, anchor, clean, nowSeconds);
                    // Fyldningen taelles paa aaret, saa forbruget kan vises aar
                    // for aar - ogsaa naar maerket senere fjernes igen.
                    if (!correction) {
                        TimerStore.addWoodFill(MainActivity.this, anchor);
                    }
                    // 5.57: staar fyringen ikke endnu, er burn_start fra den
                    // forrige fyring og maa ikke skrives som maerkets ejer.
                    Diag.log(MainActivity.this, "braende;fyld=" + clean
                            + ";burn_start=" + (live ? String.valueOf(start) : "-")
                            + ";kl=" + anchor + ";levende=" + (live ? 1 : 0)
                            + ";aar=" + TimerStore.woodFillsInYear(MainActivity.this, anchor));
                    out.put("ok", true);
                    out.put("message", live
                            ? "Fyldmængde gemt: " + clean
                            : "Fyldmængde gemt — den hører til fyringen, der starter nu.");
                } catch (JSONException ignored) {
                    // Kan ikke ske med disse typer.
                }
                return out;
            });
        }

        /**
         * 6.06: hvor meget der blev fyldt i den fyring, der braender. Et
         * maerke paa fyringen - ikke en taelling og ikke en indstilling.
         * Maerket gaar med i loggen paa fyringen (braende;traen;fyld=), saa
         * fyldning og braendetid kan maales op mod hinanden. Siden 6.14 bruges
         * maerket i buddet (HALV_FAKTOR), og siden 6.17 virker knappen hele
         * fyringen igennem.
         */
        @JavascriptInterface
        public void setWoodFillLevel(int id, String level, String active) {
            background(id, () -> {
                JSONObject out = new JSONObject();
                try {
                    JSONObject est = TimerStore.woodEstimateJson(MainActivity.this);
                    String clean = level == null ? "" : level.trim();
                    if (clean.isEmpty()) {
                        out.put("ok", false);
                        out.put("error", "Ingen fyldning valgt.");
                        return out;
                    }
                    // Samme anker som setWoodFill: den fyring, der braender
                    // lige nu, eller nu naar fyringen endnu ikke er fundet.
                    long nowSeconds = System.currentTimeMillis() / 1000L;
                    long start = liveFillStart(MainActivity.this, est, nowSeconds);
                    boolean live = start > 0;
                    long anchor = live ? start : nowSeconds;
                    String existing = TimerStore.woodFillAt(MainActivity.this, anchor);
                    long existingTap = TimerStore.woodFillTapAt(MainActivity.this, anchor);
                    if (!live) {
                        long recent = TimerStore.woodFillTapAnchor(MainActivity.this,
                                nowSeconds, 120L);
                        if (recent > 0L) {
                            anchor = recent;
                            existing = TimerStore.woodFillAt(MainActivity.this, anchor);
                            existingTap = TimerStore.woodFillTapAt(MainActivity.this, anchor);
                        }
                    }
                    // Samme maerke igen inden for to minutter fjerner det, saa
                    // et forkert tryk kan fortrydes - men kun naar knappen
                    // allerede blev vist aktiv (6.17). Uden det slettede to
                    // hurtige tryk et maerke, man ikke naaede at se.
                    if ("1".equals(active) && !existing.isEmpty()
                            && existing.equalsIgnoreCase(clean)
                            && Math.abs(nowSeconds - existingTap) <= 120) {
                        TimerStore.clearWoodFill(MainActivity.this, anchor);
                        adjustFillUnits(anchor, existing, "");
                        Diag.log(MainActivity.this, "braende;fyldning=fjernet"
                                + ";burn_start=" + (live ? String.valueOf(start) : "-")
                                + ";kl=" + anchor + ";levende=" + (live ? 1 : 0));
                        out.put("ok", true);
                        out.put("cleared", true);
                        out.put("message", "Fyldmærket er fjernet.");
                        return out;
                    }
                    TimerStore.setWoodFill(MainActivity.this, anchor, clean, nowSeconds);
                    adjustFillUnits(anchor, existing, clean);
                    // Ingen taelling af fyldningen: forbruget taelles af kurven
                    // selv (5.83), og maerket vejer rummeterne (6.16), saa et
                    // tryk her maa ikke laegge en fyldning til aaret.
                    Diag.log(MainActivity.this, "braende;fyldning=" + clean
                            + ";burn_start=" + (live ? String.valueOf(start) : "-")
                            + ";kl=" + anchor + ";levende=" + (live ? 1 : 0));
                    out.put("ok", true);
                    out.put("fyld", clean);
                    // 6.08: knappen hedder «Fyldt», men loggen beholder
                    // ordet «fuld», saa maerket kan laeses sammen med 6.06.
                    String vist = "fuld".equalsIgnoreCase(clean) ? "fyldt" : clean;
                    out.put("message", live
                            ? "Fyldning gemt: " + vist
                            : "Fyldning gemt — den hører til fyringen, der starter nu.");
                } catch (JSONException ignored) {
                    // Kan ikke ske med disse typer.
                }
                return out;
            });
        }

        /**
         * 6.16: er fyringen allerede talt med i forbruget, skal et nyt, rettet
         * eller fjernet maerke rette vaegten med det samme. En fyring, der
         * braender, er normalt ikke talt endnu - den faar vaegten, naar den
         * laeres.
         */
        private void adjustFillUnits(long anchor, String before, String after) {
            long newest = TimerStore.woodAutoAt(MainActivity.this);
            long nowSeconds = System.currentTimeMillis() / 1000L;
            if (anchor <= 0 || newest <= 0 || anchor > newest
                    || nowSeconds - anchor > 24 * 3600L) {
                return;
            }
            int delta = WoodVolume.units(after) - WoodVolume.units(before);
            if (delta != 0) {
                TimerStore.adjustWoodFillAutoUnits(MainActivity.this, anchor, delta);
            }
        }

        @JavascriptInterface
        public void pickAlarmTone(int id) {
            // Vaelgeren er en almindelig Android-skærm og aabnes fra UI-traaden.
            runOnUiThread(() -> startTonePicker(id));
        }

        @JavascriptInterface
        public void testAlarmTone(int id) {
            runOnUiThread(() -> {
                JSONObject out = new JSONObject();
                try {
                    out.put("ok", true);
                    out.put("message", AlarmTone.preview(MainActivity.this));
                } catch (JSONException ignored) {
                    // Kan ikke ske med disse typer.
                }
                emit(id, out);
            });
        }

        @JavascriptInterface
        public void useMyLocation(int id) {
            runOnUiThread(() -> requestWoodLocation(id));
        }

        @JavascriptInterface
        public void setMenu(int id, String menu, String name, String value) {
            background(id, () -> writeMenuValue(menu, name, value));
        }

        @JavascriptInterface
        public void settings(int id) {
            backgroundOn(settingsWorker, id, MainActivity.this::settingsValues);
        }

        @JavascriptInterface
        public void charts(int id, int hours) {
            // Graferne hentes fra StokerCloud selv; egne traade saa status ikke venter.
            backgroundOn(settingsWorker, id, () -> shiftChartTimes(Stoker.chartSeries(
                    TimerStore.user(MainActivity.this), TimerStore.password(MainActivity.this),
                    Math.max(1, Math.min(48, hours)))));
        }

        @JavascriptInterface
        public void saveWatch(int id, boolean enabled, int minutes) {
            background(id, () -> saveWatchSettings(enabled, minutes));
        }

        @JavascriptInterface
        public void tempNotice(int id, boolean enabled) {
            // Android spoerger kun om lov fra UI-traaden; svaret kommer i
            // onRequestPermissionsResult, som henter beskeden igen.
            if (enabled) {
                runOnUiThread(MainActivity.this::askForNotificationPermission);
            }
            background(id, () -> setTempNotice(enabled));
        }

        @JavascriptInterface
        public void controllerType(int id, String type) {
            background(id, () -> setControllerType(type));
        }

        @JavascriptInterface
        public void tempNoticeTest(int id) {
            background(id, MainActivity.this::testTempNotice);
        }

        @JavascriptInterface
        public void updateApp(int id) {
            backgroundOn(updateWorker, id, MainActivity.this::updateApp);
        }

        @JavascriptInterface
        public void checkUpdate(int id) {
            backgroundOn(updateWorker, id, MainActivity.this::checkUpdate);
        }

        @JavascriptInterface
        public void settingsDebug(int id) {
            background(id, () -> {
                JSONObject out = new JSONObject();
                out.put("ok", true);
                out.put("raw", Stoker.menuDump(TimerStore.user(MainActivity.this),
                        TimerStore.password(MainActivity.this)));
                return out;
            });
        }

        @JavascriptInterface
        public void openExactAlarmSettings() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    try {
                        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception ignored) {
                        // Indstillingen findes ikke på alle enheder.
                    }
                }
            });
        }

        @JavascriptInterface
        public void openBatterySettings() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception ignored) {
                    // Dialogen findes ikke på alle enheder - saa aabnes appens indstillinger.
                    try {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception alsoIgnored) {
                        // Der er intet at aabne.
                    }
                }
            });
        }

        @JavascriptInterface
        public void clearLastError(int id) {
            background(id, () -> {
                CrashLog.clear(MainActivity.this);
                return MainActivity.this.status();
            });
        }

        /** Lægger hele loggen i udklipsholderen, saa den kan sættes ind i en besked. */
        @JavascriptInterface
        public void copyLog(int id) {
            background(id, () -> {
                // Kun de sidste 24 timer, med en linje om hvor meget der blev
                // udeladt - et uddrag maa ikke ligne hele loggen.
                final String text = Diag.readLast(MainActivity.this, 24);
                if (text.isEmpty()) {
                    return failure("Loggen er tom endnu");
                }
                runOnUiThread(() -> {
                    ClipboardManager clipboard =
                            (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("Fyrtimer-log", text));
                    }
                });
                return logSummary();
            });
        }

        /** Aabner Androids delingsmenu med loggen som tekst. */
        @JavascriptInterface
        public void shareLog(int id) {
            background(id, () -> {
                String text = Diag.read(MainActivity.this);
                if (text.isEmpty()) {
                    return failure("Loggen er tom endnu");
                }
                // Holder sig under den graense, Android maa sende med en Intent.
                if (text.length() > 120000) {
                    text = text.substring(text.length() - 120000);
                }
                Intent send = new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "Fyrtimer-log")
                        .putExtra(Intent.EXTRA_TEXT, text);
                runOnUiThread(() -> startActivity(Intent.createChooser(send, "Del log")));
                return logSummary();
            });
        }

        @JavascriptInterface
        public void clearLog(int id) {
            background(id, () -> {
                Diag.clear(MainActivity.this);
                return logSummary();
            });
        }

        /**
         * Sender de sidste 24 timer af loggen til GitHub, saa den kan læses
         * der uden at skulle kopieres ind i en besked. Der sendes kun herfra -
         * intet går af sig selv.
         */
        @JavascriptInterface
        public void sendLogToGitHub(int id) {
            background(id, () -> {
                try {
                    JSONObject out = GitHubLog.send(MainActivity.this,
                            TimerStore.githubToken(MainActivity.this),
                            versionName(MainActivity.this));
                    TimerStore.setLogSent(MainActivity.this,
                            out.optLong("at"), out.optInt("lines"));
                    return out;
                } catch (Exception exc) {
                    String text = message(exc);
                    Diag.log(MainActivity.this, "log;github;fejl=" + text);
                    return failure(text);
                }
            });
        }

        /** Gemmer tokenet krypteret på telefonen - det forlader den ikke. */
        @JavascriptInterface
        public void saveGitHubToken(int id, String token) {
            background(id, () -> {
                String clean = token == null ? "" : token.trim();
                if (clean.isEmpty()) {
                    return failure("Tokenet er tomt");
                }
                // Et GitHub-token er langt og uden mellemrum; en tastefejl skal
                // ikke gemmes som et token, der aldrig kan virke.
                if (clean.length() < 20 || clean.indexOf(' ') >= 0) {
                    return failure("Det ligner ikke et GitHub-token");
                }
                if (!TimerStore.setGitHubToken(MainActivity.this, clean)) {
                    return failure("Kunne ikke gemme tokenet på telefonen");
                }
                Diag.log(MainActivity.this, "log;github;token=gemt");
                JSONObject out = logSummary();
                out.put("token_set", true);
                return out;
            });
        }
    }

    private void background(int id, Job job) {
        backgroundOn(worker, id, job);
    }

    private void backgroundOn(ExecutorService pool, int id, Job job) {
        pool.execute(() -> {
            JSONObject payload;
            try {
                payload = job.call();
            } catch (Exception exc) {
                payload = failure(message(exc));
            }
            emit(id, payload);
        });
    }

    private void emit(int id, JSONObject payload) {
        final String script = "window.onNative(" + id + "," + payload + ")";
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript(script, null);
            }
        });
    }

    // -- handlinger --------------------------------------------------------- //

    private JSONObject status() {
        long stopAt = TimerStore.stopAt(this);
        if (stopAt > 0 && System.currentTimeMillis() >= stopAt) {
            // Timeren er udløbet - sørg for at der bliver slukket, uanset alarmen.
            StopReceiver.stopFire(this);
        }

        JSONObject out = new JSONObject();
        JSONObject controller = null;
        String error = null;
        String user = TimerStore.user(this);
        boolean configured = TimerStore.configured(this);
        if (!configured) {
            error = "StokerCloud-brugernavn er ikke sat op endnu";
            // Uden login er der ingen temperatur at vise i beskeden.
            TempNotice.clear(this);
        } else {
            try {
                String body = Stoker.controllerData(user, TimerStore.password(this));
                lastControllerBody = body;
                controller = Controller.parse(body);
                // Tjek temperaturen med det samme, naar data alligevel er hentet.
                TempAlarm.check(this, number(controller, "boiler_temp"));
                PelletWatch.check(this, controller);
                // Differens over står ikke i driftsdataene (der stod over=null),
                // så den hentes fra fyrets indstillinger og huskes.
                useDiffOver(controller);
                // Samme friske tal giver tiden til pillefyret starter.
                PelletEstimate.sample(this, controller);
                // Braendefyr-estimatet bruger den samme friske temperatur.
                if (TimerStore.woodOn(this)) {
                    Double boilerTemp = number(controller, "boiler_temp");
                    Double effectKw = number(controller, "output_kw");
                    Double dhwTemp = number(controller, "dhw_temp");
                    if (boilerTemp != null) {
                        if (WoodFire.needsHistory(this)) {
                            // Hent døgnet med det samme, så estimatet ikke venter
                            // på det næste baggrundstjek.
                            try {
                                JSONObject chart = WoodFire.chart(user,
                                        TimerStore.password(this));
                                if (chart != null) {
                                    WoodFire.seed(this, chart.optJSONArray("series"), boilerTemp);
                                }
                            } catch (Exception ignored) {
                                // Uden grafen regnes der på egne målinger.
                            }
                            // Også et mislykket forsøg tæller, så grafen ikke
                            // hentes ved hvert eneste statuskald.
                            TimerStore.setWoodSeededAt(this,
                                    System.currentTimeMillis() / 1000L);
                        }
                        WoodFire.sample(this, boilerTemp, false,
                                effectKw == null ? Double.NaN : effectKw,
                                dhwTemp == null ? Double.NaN : dhwTemp,
                                controller.optString("state_code", ""),
                                number(controller, "output_pct"),
                                number(controller, "hopper"),
                                number(controller, "hopper_consumption_24h"));
                    }
                }
                // Beskeden med kedeltemperaturen faar samme friske vaerdi.
                TempNotice.publish(this, controller);
            } catch (Exception exc) {
                error = message(exc);
            }
        }
        logStatus(controller, error);
        // 6.18: den eksterne snegl standser af sig selv, naar tiden er gaaet.
        // Ryd tilstanden én gang, saa knappen i Manuel styring gaar tilbage,
        // og skriv slutningen i loggen. Tjekket ligger efter opslaget, saa
        // tiden ogsaa er rigtig, hvis den udloed undervejs.
        long augerAt = System.currentTimeMillis();
        long augerUntil = TimerStore.augerForceUntil(this);
        if (augerUntil > 0 && augerAt >= augerUntil) {
            int wasSeconds = TimerStore.augerForceSeconds(this);
            TimerStore.clearAugerForce(this);
            logAugerExpired(augerUntil, wasSeconds);
            augerUntil = 0;
        }
        try {
            out.put("ok", error == null);
            out.put("error", error == null ? JSONObject.NULL : error);
            out.put("controller", controller == null ? JSONObject.NULL : controller);
            out.put("timer", TimerStore.timerJson(this));
            // 6.18: om den eksterne snegl tvangskoerer lige nu, og hvornaar
            // den standser af sig selv. Knappen i Manuel styring viser Stop,
            // saa laenge den er aktiv - ogsaa efter en genstart af appen.
            JSONObject auger = new JSONObject();
            boolean augerActive = augerUntil > augerAt;
            auger.put("active", augerActive);
            auger.put("until", augerActive ? augerUntil / 1000L : JSONObject.NULL);
            out.put("auger", auger);
            JSONObject config = new JSONObject();
            config.put("configured", configured);
            config.put("user", user);
            // 6.19: antal minutter, knappen sidst tvangskoerte den eksterne
            // snegl i, saa feltet staar med samme tal efter en genstart.
            config.put("auger_minutes", TimerStore.augerMinutes(this));
            config.put("temp_alarm", TimerStore.tempAlarm(this));
            config.put("temp_threshold", TimerStore.tempThreshold(this));
            config.put("temp_check_minutes", TimerStore.tempCheckMinutes(this));
            config.put("temp_ringing", TimerStore.tempRinging(this));
            config.put("temp_snooze_until", TimerStore.snoozeUntil(this) / 1000L);
            config.put("temp_quiet", TimerStore.tempQuiet(this));
            config.put("temp_quiet_from", TimerStore.tempQuietFrom(this));
            config.put("temp_quiet_to", TimerStore.tempQuietTo(this));
            config.put("temp_sound", TimerStore.tempSound(this));
            config.put("alarm_tone", AlarmTone.name(this));
            // Staar telefonens alarmstyrke paa nul, kan alarmen ikke hoeres.
            AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            config.put("alarm_volume", audio == null
                    ? -1 : audio.getStreamVolume(AudioManager.STREAM_ALARM));
            config.put("version", versionName(this));
            config.put("watch_on", TimerStore.watchEnabled(this));
            config.put("watch_minutes", TimerStore.watchMinutes(this));
            config.put("notice_on", TimerStore.tempNoticeOn(this));
            config.put("notice_state", TempNotice.statusText(this));
            config.put("controller_type", TimerStore.controllerType(this));
            config.put("wood_on", TimerStore.woodOn(this));
            config.put("wood_lat", TimerStore.woodLatitudeText(this));
            config.put("wood_lon", TimerStore.woodLongitudeText(this));
            config.put("wood_notify", TimerStore.woodNotifyOn(this));
            config.put("wood_empty", TimerStore.woodEmptyTemp(this));
            config.put("wood_estimate", TimerStore.woodEstimateJson(this));
            // Hvilket fyldmaerke der staar paa fyringen lige nu, saa knappen kan
            // vise det efter en genindlaesning. Uden det skal man huske sit
            // tryk - og saa trykker man igen og fjerner maerket ved en fejl.
            // 6.17: maerket hoerer til den fyring, der braender lige nu, hele
            // fyringen igennem - samme anker som knapperne bruger.
            JSONObject woodEst = TimerStore.woodEstimateJson(this);
            long nowFill = System.currentTimeMillis() / 1000L;
            long fillAnchor = liveFillStart(this, woodEst, nowFill);
            config.put("wood_fill_live", fillAnchor > 0);
            config.put("wood_fill", TimerStore.woodFillNear(this,
                    fillAnchor > 0 ? fillAnchor : nowFill));
            // Braendkammeret og forbruget pr. aar. Maalene er tomme, til de er
            // tastet ind - kortet viser saa en streg i stedet for et gaet.
            config.put("wood_chamber_h", TimerStore.woodChamber(this, "h"));
            config.put("wood_chamber_b", TimerStore.woodChamber(this, "b"));
            config.put("wood_chamber_l", TimerStore.woodChamber(this, "l"));
            config.put("wood_chamber_liters", WoodVolume.liters(this));
            config.put("wood_rm_fill", WoodVolume.perFill(this));
            config.put("wood_fills_year", TimerStore.woodFillsYear(this));
            // 5.24: forbruget skal kunne ses for i dag og for ugen, ikke kun aar
            // for aar. Taellerne pr. dag findes allerede (5.13) - her summeres
            // de blot, saa regnestykket bliver det samme som for aaret.
            long nowSec = System.currentTimeMillis() / 1000L;
            config.put("wood_fills_today",
                    TimerStore.woodFillsDay(this, TimerStore.dayText(nowSec)));
            int weekFills = 0;
            for (int back = 0; back < 7; back++) {
                weekFills += TimerStore.woodFillsDay(this,
                        TimerStore.dayText(nowSec - back * 86400L));
            }
            config.put("wood_fills_week", weekFills);
            // 5.53: den samme maaling for de fyldninger, kurven selv talte, saa
            // forbruget staar to gange i kortet og kan sammenlignes.
            config.put("wood_auto_fills_today",
                    TimerStore.woodAutoFillsDay(this, TimerStore.dayText(nowSec)));
            int autoWeekFills = 0;
            for (int back = 0; back < 7; back++) {
                autoWeekFills += TimerStore.woodAutoFillsDay(this,
                        TimerStore.dayText(nowSec - back * 86400L));
            }
            config.put("wood_auto_fills_week", autoWeekFills);
            config.put("wood_auto_fills_year", TimerStore.woodAutoFillsYear(this));
            // 6.16: byg forbrugets taellere om, foer de laeses, saa rummeterne
            // er vejede ogsaa foer naeste laering (fx mens pillefyret koerer).
            WoodFire.ensureFillAuto(this);
            // 6.16: samme taelling i halv-enheder, saa rummeterne kan skelne
            // halv fra fuld. 2 enheder = ét fuldt kammer, 1 = en halv fyring.
            config.put("wood_auto_units_today",
                    TimerStore.woodAutoUnitsDay(this, TimerStore.dayText(nowSec)));
            int autoWeekUnits = 0;
            for (int back = 0; back < 7; back++) {
                autoWeekUnits += TimerStore.woodAutoUnitsDay(this,
                        TimerStore.dayText(nowSec - back * 86400L));
            }
            config.put("wood_auto_units_week", autoWeekUnits);
            config.put("wood_auto_units_year", TimerStore.woodAutoUnitsYear(this));
            config.put("pellet_estimate", TimerStore.pelletEstimateJson(this));
            // Om loggen kan sendes til GitHub, og hvornaar den sidst blev det.
            config.put("log_token_set", !TimerStore.githubToken(this).isEmpty());
            config.put("log_sent_at", TimerStore.logSentAt(this));
            config.put("log_sent_lines", TimerStore.logSentLines(this));
            out.put("config", config);
            out.put("exact_alarm", AlarmScheduler.canScheduleExact(this));
            // Uden undtagelse kan Android holde appen tilbage, saa alarmer kommer for sent.
            PowerManager power = (PowerManager) getSystemService(Context.POWER_SERVICE);
            boolean exempt = power != null
                    && power.isIgnoringBatteryOptimizations(getPackageName());
            out.put("battery_ok", exempt);
            // 5.14: statusfeltet siger ikke bare ja/nej, men hvem der kan
            // holde appen tilbage - producentens egen styring er ikke daekket
            // af Androids undtagelse.
            out.put("battery_exempt", exempt);
            out.put("battery_manufacturer", Build.MANUFACTURER);
            out.put("battery_model", Build.MODEL);
            out.put("battery_sdk", Build.VERSION.SDK_INT);
            out.put("battery_power_save", power != null && power.isPowerSaveMode());
            out.put("last_error", CrashLog.last(this));
            out.put("log_lines", Diag.lines(this));
            out.put("log_bytes", Diag.size(this));
        } catch (JSONException ignored) {
            // Kan ikke ske med disse typer.
        }
        return out;
    }

    /** Hvor meget loggen fylder, uden at hente noget fra nettet. */
    private JSONObject logSummary() {
        JSONObject out = new JSONObject();
        try {
            out.put("ok", true);
            out.put("log_lines", Diag.lines(this));
            out.put("log_bytes", Diag.size(this));
        } catch (JSONException ignored) {
            // Kan ikke ske med disse typer.
        }
        return out;
    }

    /**
     * StokerCloud skriver grafens tider i lokal dansk tid, som om de var UTC.
     * Uden denne rettelse viste grafen en time for meget om vinteren og to om
     * sommeren. Forskydningen rundes til hele timer, som braendefyr-estimatet
     * goer det, og skrives i loggen, saa den kan ses.
     */
    private JSONObject shiftChartTimes(JSONObject report) {
        JSONArray series = report == null ? null : report.optJSONArray("series");
        if (series == null || series.length() == 0) {
            return report;
        }
        long newest = 0L;
        for (int i = 0; i < series.length(); i++) {
            JSONObject item = series.optJSONObject(i);
            JSONArray points = item == null ? null : item.optJSONArray("points");
            if (points == null || points.length() == 0) {
                continue;
            }
            JSONArray last = points.optJSONArray(points.length() - 1);
            if (last != null) {
                newest = Math.max(newest, last.optLong(0, 0L));
            }
        }
        if (newest <= 0L) {
            return report;
        }
        long now = System.currentTimeMillis() / 1000L;
        long delta = newest - now;
        long hours = Math.round(delta / 3600.0);
        long shift = hours != 0 && Math.abs(delta - hours * 3600L) <= 600L
                ? hours * 3600L : 0L;
        if (shift != 0L) {
            for (int i = 0; i < series.length(); i++) {
                JSONObject item = series.optJSONObject(i);
                JSONArray points = item == null ? null : item.optJSONArray("points");
                if (points == null) {
                    continue;
                }
                for (int p = 0; p < points.length(); p++) {
                    JSONArray point = points.optJSONArray(p);
                    if (point == null) {
                        continue;
                    }
                    try {
                        point.put(0, point.optLong(0, 0L) - shift);
                    } catch (JSONException ignored) {
                        // Punktet bliver bare staaende.
                    }
                }
            }
        }
        Diag.log(this, "graf;offset=" + (shift / 60L) + "min;brugt="
                + (shift != 0L ? "ja" : "nej") + ";raa=" + delta + "s");
        return report;
    }

    /**
     * Én linje pr. statuskald: hvad fyret meldte, og hvad appen regnede ud af
     * det. Adgangskoden kommer aldrig med.
     */
    private void logStatus(JSONObject controller, String error) {
        StringBuilder line = new StringBuilder("status");
        if (error != null) {
            line.append(";fejl=").append(error);
        }
        if (controller != null) {
            line.append(";temp=").append(controller.opt("boiler_temp"));
            line.append(";oensket=").append(controller.opt("boiler_temp_wanted"));
            line.append(";kw=").append(controller.opt("output_kw"));
            line.append(";pct=").append(controller.opt("output_pct"));
            line.append(";vand=").append(controller.opt("dhw_temp"));
            // Pillefyrets tilstand baade som kode og som tekst, saa de to altid
            // kan laeses sammen, og forbrug og differencer med det samme.
            line.append(";tilstand=").append(controller.opt("state_code"));
            line.append(";tekst=").append(controller.opt("state"));
            line.append(";hopper=").append(controller.opt("hopper"));
            line.append(";hopper24=").append(controller.opt("hopper_consumption_24h"));
            // Diff under kommer ikke altid med i driftsdataene; den kendte vaerdi
            // fra menuen skrives i stedet, saa den ikke staar som null.
            String diffUnder = controller.optString("diff_under", "");
            if (diffUnder.isEmpty() || "null".equals(diffUnder)) {
                diffUnder = TimerStore.knownDiff(this);
            }
            line.append(";diff=").append(diffUnder.isEmpty() ? "?" : diffUnder);
            // Differens over kommer ikke altid med i driftsdataene. Den kendte
            // værdi fra menuen skrives i stedet, så den ikke står som null.
            String over = controller.optString("diff_over", "");
            if (over == null || over.isEmpty() || "null".equals(over)) {
                over = TimerStore.knownDiffOver(this);
            }
            line.append(";over=").append(over.isEmpty() ? "?" : over);
        }
        String samples = TimerStore.woodSamples(this);
        line.append(";maalinger=").append(Diag.count(samples));
        // Alderen paa den aeldste maaling viser, om historikken bliver ved med at blive nulstillet.
        int colon = samples == null ? -1 : samples.indexOf(':');
        if (colon > 0) {
            try {
                long now = System.currentTimeMillis() / 1000L;
                long first = Long.parseLong(samples.substring(0, colon));
                line.append(";aaldste=").append(Math.max(0, now - first) / 60L).append("min");
            } catch (NumberFormatException ignored) {
                // Saa udelades alderen bare.
            }
        }
        line.append(";braende=").append(WoodFire.forLog(this));
        Diag.log(this, line.toString());
    }

    private JSONObject startTimer(int minutes) throws Exception {
        int selected = Math.min(1440, Math.max(1, minutes));
        if (!TimerStore.configured(this)) {
            return failure("Sæt StokerCloud-brugernavn op først");
        }
        if (TimerStore.stopAt(this) > 0) {
            return failure("Der kører allerede en timer");
        }
        Stoker.start(TimerStore.user(this), TimerStore.password(this));
        long now = System.currentTimeMillis();
        long stopAt = now + selected * 60000L;
        TimerStore.saveTimer(this, now, stopAt, selected);
        AlarmScheduler.schedule(this, stopAt);
        VerifyReceiver.scheduleStart(this);
        TimerStore.addEvent(this, "Fyret er tændt - slukker automatisk om " + selected + " min.");
        Notify.showStatus(this, "Fyret er tændt", "Slukker automatisk om " + selected + " minutter.");
        return timerResult();
    }

    /** Tænder fyret uden timer - det kører, indtil det bliver slukket manuelt. */
    private JSONObject startManualFire() throws Exception {
        if (!TimerStore.configured(this)) {
            return failure("Sæt StokerCloud-brugernavn op først");
        }
        if (TimerStore.stopAt(this) > 0) {
            return failure("Der kører allerede en timer");
        }
        Stoker.start(TimerStore.user(this), TimerStore.password(this));
        TimerStore.clearTimer(this);
        TimerStore.setManual(this, true);
        VerifyReceiver.scheduleStart(this);
        TimerStore.addEvent(this, "Fyret er tændt manuelt - kører uden tidsbegrænsning");
        Notify.showStatus(this, "Fyret er tændt",
                "Kører uden timer - sluk det selv i appen, når du vil.");
        return status();
    }

    private JSONObject stopNow() throws Exception {
        if (!TimerStore.configured(this)) {
            return failure("Sæt StokerCloud-brugernavn op først");
        }
        if (TimerStore.forceMode(this)) {
            // Manuel stop under en tving-tilstand: sæt differensen tilbage først.
            return finishForce(true, "stop");
        }
        boolean hadTimer = TimerStore.stopAt(this) > 0;
        boolean wasManual = TimerStore.manual(this);
        Stoker.stop(TimerStore.user(this), TimerStore.password(this));
        TimerStore.clearTimer(this);
        AlarmScheduler.cancel(this);
        Notify.clearStatus(this);
        VerifyReceiver.scheduleStop(this);
        Diag.log(this, "stop;grund=tryk;timer=" + (hadTimer ? "ja" : "nej")
                + ";manuel=" + (wasManual ? "ja" : "nej"));
        TimerStore.addEvent(this, hadTimer
                ? "Stoppet manuelt"
                : (wasManual ? "Fyret er slukket manuelt" : "Stoppet manuelt (ingen aktiv timer)"));
        return timerResult();
    }

    private JSONObject cancelTimer() {
        if (TimerStore.forceMode(this)) {
            // Ellers ville den forhøjede differens blive stående på fyret.
            try {
                return finishForce(false, "annuller");
            } catch (Exception exc) {
                return failure(message(exc));
            }
        }
        TimerStore.clearTimer(this);
        AlarmScheduler.cancel(this);
        Notify.clearStatus(this);
        TimerStore.addEvent(this, "Timeren er annulleret - fyret kører videre");
        return timerResult();
    }

    /**
     * Tving fyret i gang: differens under sættes op, så fyret starter under
     * setpunktet, og fyret tændes hvis det står stille. Den oprindelige værdi
     * gemmes og sættes tilbage af alarmen, når tiden er gået.
     */
    private JSONObject startForce(int minutes) throws Exception {
        int selected = Math.min(1440, Math.max(1, minutes));
        // Differensen sættes altid til 0, så fyret går i gang uanset setpunkt.
        String forced = "0";
        if (!TimerStore.configured(this)) {
            return failure("Sæt StokerCloud-brugernavn op først");
        }
        if (TimerStore.stopAt(this) > 0) {
            return failure("Der kører allerede en timer");
        }

        String user = TimerStore.user(this);
        String password = TimerStore.password(this);
        String original = Stoker.settingValue("boiler", "boiler.diff_under", user, password);
        if (isZero(original)) {
            // Staar den paa 0, er den sandsynligvis efterladt af en tidligere
            // tving-tilstand - brug den sidst kendte gyldige vaerdi i stedet.
            original = TimerStore.knownDiff(this);
        }
        if (original.isEmpty() || isZero(original)) {
            return failure("Kunne ikke læse fyrets nuværende differens under");
        }
        TimerStore.setKnownDiff(this, original);
        Stoker.setMenuValue("boiler.diff_under", forced, user, password);

        boolean started = false;
        try {
            JSONObject controller = Controller.parse(Stoker.controllerData(user, password));
            if (!controller.optBoolean("running", false)) {
                Stoker.start(user, password);
                started = true;
            }
        } catch (Exception ignored) {
            // Fyret er allerede tvunget i gang - en statusfejl må ikke blokere.
        }

        long now = System.currentTimeMillis();
        long stopAt = now + selected * 60000L;
        TimerStore.saveForce(this, now, stopAt, selected, original, forced);
        // Hele indgrebet skrives i loggen: hvad differensen blev sat fra og til,
        // og om fyret selv blev taendt. Uden den linje kunne et manuelt indgreb
        // kun ses som et tryk, ikke som det, det gjorde ved fyret.
        Diag.log(this, "tving;start;min=" + selected + ";diff=" + original + "\u2192"
                + forced + ";taendt=" + (started ? "ja" : "nej"));
        AlarmScheduler.schedule(this, stopAt);
        VerifyReceiver.scheduleStart(this);
        TimerStore.addEvent(this, "Tvang fyret i gang i " + selected + " min"
                + (started ? " - fyret blev tændt" : ""));
        Notify.showStatus(this, "Tving-tilstand startet", "Fyret kører i " + selected + " min.");
        return status();
    }

    /** Afslutter tving-tilstanden med det samme og sætter differensen tilbage. */
    private JSONObject finishForce(boolean alsoStop, String grund) throws Exception {
        String original = TimerStore.forceOriginal(this);
        String user = TimerStore.user(this);
        String password = TimerStore.password(this);
        // Skrivningen skal lykkes; ellers bevarer vi tving-tilstanden, saa alarmen proever igen.
        boolean confirmed = Stoker.restoreDiffUnder(user, password, original);
        if (alsoStop) {
            Stoker.stop(user, password);
        }
        TimerStore.clearTimer(this);
        AlarmScheduler.cancel(this);
        // Statusbeskeden om tving-tilstanden skal ikke blive liggende.
        Notify.clearStatus(this);
        if (alsoStop) {
            VerifyReceiver.scheduleStop(this);
        }
        String base = alsoStop ? "Tving-tilstand afsluttet - fyret stoppet"
                : "Tving-tilstand afsluttet";
        TimerStore.addEvent(this, confirmed ? base : base + " (vaerdien kunne ikke bekraeftes)");
        // Slutningen skal staa i loggen lige saa tydeligt som starten: hvem der
        // afsluttede den, om fyret blev stoppet, og om differensen kom tilbage.
        Diag.log(this, "tving;slut;grund=" + grund + ";stop=" + (alsoStop ? "ja" : "nej")
                + ";diff=0\u2192" + original + ";bekraeftet=" + (confirmed ? "ja" : "nej"));
        return status();
    }

    private JSONObject logout() {
        if (TimerStore.stopAt(this) > 0L || TimerStore.forceMode(this) || TimerStore.manual(this)) {
            return failure("Stop timeren eller tving-tilstanden, før du logger ud");
        }
        if (TimerStore.augerForceUntil(this) > System.currentTimeMillis()) {
            return failure("Stop tvangskøringen af sneglen, før du logger ud");
        }
        TimerStore.clearCredentials(this);
        // 6.18: en udloebet tvangskoersel maa ikke blive liggende til naeste login.
        TimerStore.clearAugerForce(this);
        Stoker.forgetToken();
        TempNotice.clear(this);
        TempAlarm.clearAll(this);
        WoodFire.clearAll(this);
        TimerStore.addEvent(this, "Logget ud - loginoplysningerne er slettet");
        return status();
    }

    // -- alarmtone ---------------------------------------------------------- //

    private static final int REQ_TONE = 7103;
    private int toneRequestId = -1;

    /** Aabner Androids egen vaelger, saa tonen kan vaelges blandt alle telefonens. */
    private void startTonePicker(int id) {
        toneRequestId = id;
        Intent intent = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Vælg alarmtone");
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, AlarmTone.uri(this));
        try {
            startActivityForResult(intent, REQ_TONE);
        } catch (Exception exc) {
            toneRequestId = -1;
            emit(id, failure("Telefonen har ingen vaelger til alarmtoner"));
        }
    }

    // -- backup af indstillingerne ------------------------------------------ //

    private static final int REQ_BACKUP = 7101;
    private static final int REQ_RESTORE = 7102;
    private int backupRequestId = -1;
    private int restoreRequestId = -1;
    private static final int REQ_BACKUP_ALL = 7105;
    private static final int REQ_RESTORE_ALL = 7106;
    private int backupAllRequestId = -1;
    private int restoreAllRequestId = -1;
    /** Filen der er læst, men endnu ikke skrevet ind. */
    private JSONObject pendingAllBackup;
    /** WebView'ets egne lister, som skal med i og tilbage fra filen. */
    private String pendingLocalJson;
    /** Kodeordet der pakker login-oplysningerne ind i filen. */
    private String pendingPassphrase;

    /** Aabner telefonens filvaelger, saa backup-filen kan laegges hvor man vil. */
    private void startBackup(int id) {
        if (!TimerStore.configured(this)) {
            emit(id, failure("Sæt StokerCloud-brugernavn op først"));
            return;
        }
        backupRequestId = id;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE,
                "fyrtimer-indstillinger-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + ".json");
        try {
            startActivityForResult(intent, REQ_BACKUP);
        } catch (Exception exc) {
            backupRequestId = -1;
            emit(id, failure("Telefonen har ingen filvælger"));
        }
    }

    private void startRestore(int id) {
        if (!TimerStore.configured(this)) {
            emit(id, failure("Sæt StokerCloud-brugernavn op først"));
            return;
        }
        restoreRequestId = id;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_RESTORE);
        } catch (Exception exc) {
            restoreRequestId = -1;
            emit(id, failure("Telefonen har ingen filvælger"));
        }
    }

    /**
     * 5.61: fuld backup af appens egen tilstand. Der spørges ikke om login, for
     * pointen er netop, at en ny telefon uden konto skal kunne lægge filen ind.
     * Filvælgeren kan pege på Google Drive, så filen ikke forsvinder sammen med
     * den gamle telefon.
     */
    private void startBackupAll(int id) {
        backupAllRequestId = id;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE,
                "fyrtimer-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + ".json");
        try {
            startActivityForResult(intent, REQ_BACKUP_ALL);
        } catch (Exception exc) {
            backupAllRequestId = -1;
            pendingPassphrase = null;
            pendingLocalJson = null;
            emit(id, failure("Telefonen har ingen filvælger"));
        }
    }

    /**
     * 5.61: findes på den nye telefon. Der ledes bredt, fordi Google Drive nogle
     * gange omskriver typen på en fil, der er lagt derop; indholdet afgøres ved
     * at læse det som JSON i stedet for at tro på filnavnet.
     */
    private void startRestoreAll(int id) {
        restoreAllRequestId = id;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/json", "text/plain", "application/octet-stream"});
        try {
            startActivityForResult(intent, REQ_RESTORE_ALL);
        } catch (Exception exc) {
            restoreAllRequestId = -1;
            emit(id, failure("Telefonen har ingen filvælger"));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Uri uri = data == null || resultCode != RESULT_OK ? null : data.getData();
        if (requestCode == REQ_TONE) {
            int id = toneRequestId;
            toneRequestId = -1;
            if (id < 0) {
                return;
            }
            if (resultCode != RESULT_OK || data == null) {
                // Afbrudt valg er ikke en fejl - appen bliver som den var.
                JSONObject out = new JSONObject();
                try {
                    out.put("ok", true);
                    out.put("cancelled", true);
                } catch (JSONException ignored) {
                    // Kan ikke ske med disse typer.
                }
                emit(id, out);
                return;
            }
            Uri picked = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            // "Standard" gemmes som tom, saa tonen foelger telefonens indstilling.
            String value = picked == null
                    || picked.equals(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                    ? "" : picked.toString();
            TimerStore.setAlarmToneUri(this, value);
            TimerStore.setAlarmToneName(this, value.isEmpty() ? "" : AlarmTone.title(this, picked));
            TimerStore.addEvent(this, "Alarmtone valgt: " + AlarmTone.name(this));
            background(id, MainActivity.this::status);
        } else if (requestCode == REQ_BACKUP) {
            int id = backupRequestId;
            backupRequestId = -1;
            if (id < 0) {
                return;
            }
            if (uri == null) {
                emit(id, failure("Backup blev ikke gemt"));
            } else {
                backgroundOn(settingsWorker, id, () -> saveBackup(uri));
            }
        } else if (requestCode == REQ_RESTORE) {
            int id = restoreRequestId;
            restoreRequestId = -1;
            if (id < 0) {
                return;
            }
            if (uri == null) {
                emit(id, failure("Der blev ikke valgt en fil"));
            } else {
                backgroundOn(settingsWorker, id, () -> readBackup(uri));
            }
        } else if (requestCode == REQ_BACKUP_ALL) {
            int id = backupAllRequestId;
            backupAllRequestId = -1;
            if (id < 0) {
                return;
            }
            if (uri == null) {
                // Afbrudt: kodeordet skal ikke blive liggende i hukommelsen.
                pendingPassphrase = null;
                pendingLocalJson = null;
                emit(id, failure("Backup blev ikke gemt"));
            } else {
                backgroundOn(settingsWorker, id, () -> saveAllBackup(uri));
            }
        } else if (requestCode == REQ_RESTORE_ALL) {
            int id = restoreAllRequestId;
            restoreAllRequestId = -1;
            if (id < 0) {
                return;
            }
            if (uri == null) {
                emit(id, failure("Der blev ikke valgt en fil"));
            } else {
                backgroundOn(settingsWorker, id, () -> readAllBackup(uri));
            }
        }
    }

    /**
     * 5.62: pakker brugernavn, adgangskode og GitHub-nøgle ind med kodeordet.
     * Returnerer null, hvis der ikke er noget at pakke, eller kodeordet mangler.
     */
    private String sealSecrets(String passphrase) {
        String user = TimerStore.user(this);
        String password = TimerStore.password(this);
        String token = TimerStore.githubToken(this);
        if (user.isEmpty() && password.isEmpty() && token.isEmpty()) {
            return null;
        }
        if (passphrase == null || passphrase.trim().isEmpty()) {
            return null;
        }
        JSONObject secrets = new JSONObject();
        try {
            secrets.put("user", user);
            secrets.put("password", password);
            secrets.put("token", token);
        } catch (JSONException ignored) {
            return null;
        }
        return Sealed.seal(passphrase, secrets.toString());
    }

    /** Skriver hele appens tilstand: læring, indstillinger, historik og log. */
    private JSONObject saveAllBackup(Uri uri) throws Exception {
        JSONObject prefs = TimerStore.exportPrefs(this);
        int burns = countBurns(prefs);
        String samples = TimerStore.woodSamples(this);
        String log = Diag.read(this);
        // Loggen kan være op til en megabyte. Den nyeste del er nok til at se,
        // hvad der skete op til flytningen, og holder filen lille nok til, at
        // Google Drive og filvælgeren ikke giver problemer.
        if (log.length() > 400000) {
            log = log.substring(log.length() - 400000);
        }
        JSONObject backup = new JSONObject();
        backup.put("app", "Fyrtimer");
        backup.put("format", 2);
        backup.put("created", new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date()));
        backup.put("version", BuildConfig.APP_VERSION);
        backup.put("code", BuildConfig.VERSION_CODE);
        backup.put("burns", burns);
        backup.put("prefs", prefs);
        backup.put("samples", samples);
        backup.put("log", log);
        backup.put("local", pendingLocalJson == null ? "" : pendingLocalJson);
        // 5.62: login-oplysningerne kan ikke flyttes med telefonens nøgle, så
        // de pakkes med et kodeord, brugeren selv vælger. Uden kodeord kommer
        // de ikke med - resten af backuppen virker som før.
        String sealed = sealSecrets(pendingPassphrase);
        if (sealed != null) {
            backup.put("secrets", sealed);
        }
        OutputStream stream = getContentResolver().openOutputStream(uri);
        if (stream == null) {
            return failure("Kunne ikke skrive filen");
        }
        try {
            stream.write(backup.toString(2).getBytes("UTF-8"));
        } finally {
            stream.close();
        }
        pendingLocalJson = null;
        pendingPassphrase = null;
        TimerStore.addEvent(this, "Fuld backup gemt: " + burns + " fyringer");
        // 5.63: flytningen skal kunne foelges i loggen bagefter, ogsaa naar
        // filen ligger paa Google Drive og telefonen er skiftet ud.
        Diag.log(this, "flytning;backup_skrevet;vaerdier=" + prefs.length()
                + ";fyringer=" + burns
                + ";hemmeligheder=" + (sealed != null ? "ja" : "nej"));
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("prefs", prefs.length());
        out.put("burns", burns);
        out.put("secrets", sealed != null);
        out.put("secrets_uden_kodeord", sealed == null && hasSecrets());
        return out;
    }

    /** Om der overhovedet er login-oplysninger at pakke. */
    private boolean hasSecrets() {
        return !TimerStore.user(this).isEmpty() || !TimerStore.password(this).isEmpty()
                || !TimerStore.githubToken(this).isEmpty();
    }

    /**
     * Antal fyringer i en eksporteret `wood_burns`, til visning og kontrol.
     *
     * 5.64: fyringerne ligger som `;`-adskilte poster med kommafelter, ikke som
     * JSON. 5.61 laeste dem som et JSON-array og viste derfor «0 fyringer» i en
     * backup med 13. Tolkningen ligger nu ét sted: `WoodModel.parse`.
     */
    private static int countBurns(JSONObject prefs) {
        JSONObject item = prefs == null ? null : prefs.optJSONObject("wood_burns");
        if (item == null || !"s".equals(item.optString("t", ""))) {
            return 0;
        }
        return WoodModel.parse(item.optString("v", "")).size();
    }

    /**
     * Læser filen og holder den klar. Der skrives først, når brugeren har set,
     * hvad filen indeholder, og bekræftet - en gendannelse overskriver alt.
     */
    private JSONObject readAllBackup(Uri uri) throws Exception {
        InputStream stream = getContentResolver().openInputStream(uri);
        if (stream == null) {
            return failure("Kunne ikke åbne filen");
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            byte[] chunk = new byte[8192];
            int read = stream.read(chunk);
            while (read > 0) {
                buffer.write(chunk, 0, read);
                if (buffer.size() > 4 * 1024 * 1024) {
                    return failure("Filen er for stor til at være en backup");
                }
                read = stream.read(chunk);
            }
        } finally {
            stream.close();
        }
        JSONObject backup;
        try {
            backup = new JSONObject(new String(buffer.toByteArray(), "UTF-8"));
        } catch (JSONException exc) {
            return failure("Filen kunne ikke læses som JSON");
        }
        if (!"Fyrtimer".equals(backup.optString("app", ""))) {
            return failure("Filen er ikke en Fyrtimer-backup");
        }
        int format = backup.optInt("format", 0);
        if (format != 2) {
            return failure(format == 1
                    ? "Det er en backup af fyrindstillingerne, ikke af appen"
                    : "Ukendt backup-format: " + format);
        }
        JSONObject prefs = backup.optJSONObject("prefs");
        if (prefs == null || prefs.length() == 0) {
            return failure("Backup-filen indeholder ingen data");
        }
        // Hver værdi skal have en type, og mindst én kendt nøgle skal findes.
        // Ellers ville gendannelsen rydde alt og bagefter melde succes.
        boolean kendt = false;
        java.util.Iterator<String> keys = prefs.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            JSONObject item = prefs.optJSONObject(key);
            String type = item == null ? "" : item.optString("t", "");
            if (!"s".equals(type) && !"b".equals(type) && !"i".equals(type)
                    && !"l".equals(type) && !"f".equals(type) && !"ss".equals(type)) {
                return failure("Backup-filen har en værdi uden type: " + key);
            }
            if ("wood_burns".equals(key) || "temp_threshold".equals(key)) {
                kendt = true;
            }
        }
        if (!kendt) {
            return failure("Backup-filen ser ikke ud som en Fyrtimer-backup");
        }
        // 5.63: herfra og til "gendan_fuldfort" kan flytningen foelges. Linjen
        // skrives kun, naar filen er godkendt - en afvist fil er ingen start.
        int burns = countBurns(prefs);
        pendingAllBackup = backup;
        Diag.log(this, "flytning;gendan_startet;fra_version=" + backup.optString("version", "")
                + ";vaerdier=" + prefs.length() + ";fyringer=" + burns
                + ";hemmeligheder="
                + (backup.optString("secrets", "").isEmpty() ? "nej" : "ja"));
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("created", backup.optString("created", ""));
        out.put("version", backup.optString("version", ""));
        out.put("prefs", prefs.length());
        out.put("burns", burns);
        out.put("samples", backup.optString("samples", "").length());
        out.put("log", backup.optString("log", "").length());
        out.put("secrets", !backup.optString("secrets", "").isEmpty());
        return out;
    }

    /**
     * 5.61: lægger den læste fil ind. Rækkefølgen er vigtig: indstillingerne
     * skrives først, med commit, så de er på plads før noget andet læser dem;
     * derefter historikken og loggen; og til sidst sættes alarmerne igen, for
     * de ligger ikke i indstillingerne og følger derfor ikke med filen.
     */
    private JSONObject applyAllBackup(String passphrase) throws Exception {
        if (pendingAllBackup == null) {
            return failure("Der er ikke læst en backup ind endnu");
        }
        // Pakken aabnes FØR noget som helst ryddes: et forkert kodeord må ikke
        // efterlade telefonen tom.
        String sealed = pendingAllBackup.optString("secrets", "");
        JSONObject secrets = null;
        if (!sealed.isEmpty()) {
            if (passphrase == null || passphrase.trim().isEmpty()) {
                return failure("Filen indeholder login-oplysninger. Skriv kodeordet først.");
            }
            try {
                secrets = new JSONObject(Sealed.open(passphrase, sealed));
            } catch (Exception exc) {
                return failure("Forkert kodeord til backup-filen");
            }
        }
        JSONObject prefs = pendingAllBackup.optJSONObject("prefs");
        int count = TimerStore.importPrefs(this, prefs);
        if (count < 0) {
            return failure("Kunne ikke skrive indstillingerne på telefonen");
        }
        // 6.18: en gammel tvangskoersel i backuppen maa ikke faa knappen til
        // at vise Stop, eller skrive et falsk slut-tidspunkt i loggen.
        TimerStore.clearAugerForce(this);
        TimerStore.setWoodSamples(this, pendingAllBackup.optString("samples", ""));
        String log = pendingAllBackup.optString("log", "");
        if (!log.isEmpty()) {
            Diag.replace(this, log);
        }
        int burns = countBurns(prefs);
        String local = pendingAllBackup.optString("local", "");
        // 5.65: hvilken fil der blev lagt ind. Det kan ikke ses bagefter, fordi
        // loggen erstattes af filens egen log, og filens "created" er det
        // eneste, der binder gendannelsen til den backup, den kom fra.
        // Et tidsstempel fra en fremmed fil maa ikke kunne dele linjen: Diag
        // undslipper ikke ';', saa vaerdien renses og afkortes her.
        String created = pendingAllBackup.optString("created", "").replace(';', ' ').trim();
        if (created.length() > 40) {
            created = created.substring(0, 40);
        }
        pendingAllBackup = null;
        if (secrets != null) {
            // Kodeordet passede. Oplysningerne lægges ind og krypteres med den
            // NYE telefons nøgle med det samme, så de virker fra nu af.
            TimerStore.setCredentials(this, secrets.optString("user", ""),
                    secrets.optString("password", ""));
            String token = secrets.optString("token", "");
            if (!token.isEmpty() && !TimerStore.setGitHubToken(this, token)) {
                Diag.log(this, "flytning;token_kunne_ikke_gemmes");
            }
            Diag.log(this, "flytning;login_gendannet");
        }
        // Gælder begge veje, også når pakken var med: står brugernavnet der
        // uden en adgangskode, der kan læses, ser appen opsat ud, mens Stoker
        // afviser login med tom adgangskode - en besked, der ikke forklarer
        // noget. Så ryddes login, og kortet vises i stedet.
        if (!TimerStore.user(this).isEmpty() && TimerStore.password(this).isEmpty()) {
            TimerStore.clearCredentials(this);
            Diag.log(this, "flytning;login_skal_tastes_igen");
        }
        TempAlarm.reschedule(this);
        WatchReceiver.reschedule(this);
        WoodFire.reschedule(this);
        Diag.log(this, "flytning;gendan_fuldfort;version=" + BuildConfig.APP_VERSION
                + ";vaerdier=" + count + ";fyringer=" + burns
                + ";hemmeligheder=" + (secrets != null ? "ja" : "nej")
                + ";fil_tid=" + created);
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("prefs", count);
        out.put("burns", burns);
        out.put("local", local);
        return out;
    }

    /** Skriver fyrets nuværende indstillinger til den fil, brugeren valgte. */
    private JSONObject saveBackup(Uri uri) throws Exception {
        JSONObject report = settingsValues();
        if (!report.optBoolean("ok", false)) {
            return report;
        }
        JSONObject values = report.optJSONObject("values");
        if (values == null) {
            values = new JSONObject();
        }
        JSONObject backup = new JSONObject();
        backup.put("app", "Fyrtimer");
        backup.put("format", 1);
        backup.put("created", new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date()));
        // Brugernavnet gemmes ikke i filen, saa den kan deles uden at afsloere kontoen.
        backup.put("values", values);
        OutputStream stream = getContentResolver().openOutputStream(uri);
        if (stream == null) {
            return failure("Kunne ikke skrive filen");
        }
        try {
            stream.write(backup.toString(2).getBytes("UTF-8"));
        } finally {
            stream.close();
        }
        TimerStore.addEvent(this, "Backup gemt med " + values.length() + " indstillinger");
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("count", values.length());
        return out;
    }

    /** Laeser en backup-fil og giver indholdet til UI'et, som viser forskellene. */
    private JSONObject readBackup(Uri uri) throws Exception {
        InputStream stream = getContentResolver().openInputStream(uri);
        if (stream == null) {
            return failure("Kunne ikke åbne filen");
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            byte[] chunk = new byte[8192];
            int read = stream.read(chunk);
            while (read > 0) {
                buffer.write(chunk, 0, read);
                if (buffer.size() > 512 * 1024) {
                    return failure("Filen er for stor til at være en backup");
                }
                read = stream.read(chunk);
            }
        } finally {
            stream.close();
        }
        JSONObject backup;
        try {
            backup = new JSONObject(new String(buffer.toByteArray(), "UTF-8"));
        } catch (JSONException exc) {
            return failure("Filen er ikke en Fyrtimer-backup");
        }
        if (backup.optJSONObject("values") == null) {
            return failure("Filen indeholder ingen indstillinger");
        }
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("backup", backup);
        return out;
    }

    /** Skriver de værdier fra backup-filen, som fyret stadig har, tilbage. */
    private JSONObject applyBackupValues(String json) throws Exception {
        JSONObject backup = new JSONObject(json == null ? "{}" : json);
        JSONObject wanted = backup.optJSONObject("values");
        if (wanted == null) {
            return failure("Backup indeholder ingen indstillinger");
        }
        JSONObject report = settingsValues();
        JSONObject now = report.optJSONObject("values");
        if (!report.optBoolean("ok", false) || now == null) {
            return failure("Kunne ikke hente fyrets nuværende indstillinger");
        }
        String user = TimerStore.user(this);
        String password = TimerStore.password(this);
        int changed = 0;
        JSONArray failed = new JSONArray();
        java.util.Iterator<String> keys = wanted.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            // Felter, som dette fyr ikke har, springes over.
            if (!now.has(key)) {
                continue;
            }
            String value = String.valueOf(wanted.opt(key));
            if (value.equals(String.valueOf(now.opt(key)))) {
                continue;
            }
            int dot = key.indexOf('.');
            String menu = dot > 0 ? key.substring(0, dot) : key;
            String name = dot > 0 ? key.substring(dot + 1) : key;
            try {
                Stoker.setMenuValue(menu, name, value, user, password);
                changed++;
            } catch (Exception exc) {
                failed.put(key + ": " + message(exc));
            }
        }
        TimerStore.addEvent(this, "Backup indlæst - " + changed + " indstillinger skrevet");
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("changed", changed);
        out.put("failed", failed);
        return out;
    }

    // -- snegl: tvangskoersel og kalibrering --------------------------------- //

    /** HoEjeste antal sekunder pr. tvangskoersel (15 min, som NBE anbefaler). */
    private static final int MAX_AUGER_SECONDS = 900;

    /** 6.18: slutningen, naar den eksterne snegl har koert sin tid ud. */
    private void logAugerExpired(long until, int seconds) {
        Diag.log(this, "snegl;tvang;slut;grund=tid;sek=" + seconds
                + ";til=" + (until / 1000L));
        TimerStore.addEvent(this, "Tvangskøringen af sneglen sluttede efter "
                + Math.max(1, seconds / 60) + " min");
    }

    /**
     * 6.18: tvangskoerer den eksterne snegl i et antal sekunder (0 = stop).
     * Felterne er NBE's "Tvangskør Ekstern Snegl" (auger.forced_run), som
     * fylder sneglen efter tom koersel. Tilstanden gemmes, saa knappen i
     * Manuel styring bliver staaende som "Stop tvangskøring", ogsaa hvis
     * appen genstartes, mens sneglen koerer. Feltet standser selv, naar tiden
     * er gaaet; status() rydder tilstanden og skriver slutningen i loggen.
     * Kilde er "manuel" (knappen) eller "kalibrering" (guiden).
     */
    private JSONObject driveAuger(int seconds, String source) throws Exception {
        if (!TimerStore.configured(this)) {
            return failure("Sæt StokerCloud-brugernavn op først");
        }
        int run = Math.max(0, Math.min(MAX_AUGER_SECONDS, seconds));
        long now = System.currentTimeMillis();
        try {
            Stoker.forceAuger(TimerStore.user(this), TimerStore.password(this), run);
        } catch (Exception exc) {
            String fail = message(exc).replace(';', ' ').replace('\n', ' ').replace('\r', ' ');
            Diag.log(this, "snegl;" + (run == 0 ? "stop" : "tvang") + ";nej;kilde=" + source
                    + ";sek=" + run + ";fejl=" + fail);
            throw exc;
        }
        if (run == 0) {
            long until = TimerStore.augerForceUntil(this);
            boolean wasActive = until > now;
            if (until > 0 && !wasActive) {
                // Tiden var gaaet, men status havde ikke ryddet tilstanden
                // endnu: skriv slutningen, saa den ikke mangler i loggen.
                logAugerExpired(until, TimerStore.augerForceSeconds(this));
            }
            TimerStore.clearAugerForce(this);
            Diag.log(this, "snegl;stop;kilde=" + source
                    + (wasActive ? ";var_til=" + ((until - now) / 1000L) + "s" : ""));
            if (wasActive) {
                TimerStore.addEvent(this, "Tvangskøringen af sneglen er stoppet");
            }
        } else {
            long until = now + run * 1000L;
            TimerStore.saveAugerForce(this, until, run);
            Diag.log(this, "snegl;tvang;kilde=" + source + ";sek=" + run
                    + ";til=" + (until / 1000L));
            TimerStore.addEvent(this, "Ekstern snegl tvangskører i " + (run / 60) + " min");
        }
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("seconds", run);
        return out;
    }

    /** Kalibreringsguidens kald: samme felt, men et lille svar til guiden. */
    private JSONObject runAuger(int seconds) throws Exception {
        return driveAuger(seconds, "kalibrering");
    }

    /** Knappen i Manuel styring: starter den eksterne snegl i x minutter. */
    private JSONObject startAugerForce(int minutes) throws Exception {
        int selected = Math.max(1, Math.min(MAX_AUGER_SECONDS / 60, minutes));
        // 6.19: husk valget til naeste gang, ogsaa naar appen har vaeret
        // lukket. Det gemmes, foer StokerCloud kaldes, saa valget ikke gaar
        // tabt, hvis kaldet bliver afvist.
        int wasMinutes = TimerStore.augerMinutes(this);
        TimerStore.saveAugerMinutes(this, selected);
        if (wasMinutes != selected) {
            Diag.log(this, "snegl;minutter;fra=" + wasMinutes + ";til=" + selected);
        }
        JSONObject result = driveAuger(selected * 60, "manuel");
        if (!result.optBoolean("ok", false)) {
            return result;
        }
        return status();
    }

    /** Knappen Stop tvangskøring i Manuel styring. */
    private JSONObject stopAugerForce() throws Exception {
        JSONObject result = driveAuger(0, "manuel");
        if (!result.optBoolean("ok", false)) {
            return result;
        }
        return status();
    }

    /** Fyrets nuværende "snegl ydelse pr. 6 minutter", hvis feltet findes. */
    private JSONObject augerValue() throws Exception {
        if (!TimerStore.configured(this)) {
            return failure("Sæt StokerCloud-brugernavn op først");
        }
        String[] found = Stoker.augerCapacity(TimerStore.user(this), TimerStore.password(this));
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("found", found != null);
        out.put("value", found == null ? "" : found[2]);
        return out;
    }

    private JSONObject saveAugerValue(int grams) throws Exception {
        if (!TimerStore.configured(this)) {
            return failure("Sæt StokerCloud-brugernavn op først");
        }
        String value = String.valueOf(Math.max(1, Math.min(5000, grams)));
        boolean saved = Stoker.setAugerCapacity(TimerStore.user(this),
                TimerStore.password(this), value);
        if (!saved) {
            return failure("Fyret melder ikke feltet for sneglens ydelse. Skriv " + value
                    + " i styringen under Menu 10 - Snegle.");
        }
        TimerStore.addEvent(this, "Sneglens ydelse sat til " + value + " g/6 min");
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("value", value);
        return out;
    }

    private JSONObject saveConfig(String user, String password) {
        String name = user == null ? "" : user.trim();
        if (name.isEmpty()) {
            return failure("Brugernavn må ikke være tomt");
        }
        TimerStore.setCredentials(this, name, password);
        // Et gammelt token hoerer til de gamle oplysninger.
        Stoker.forgetToken();
        return status();
    }

    private JSONObject saveWatchSettings(boolean enabled, int minutes) {
        int interval = Math.max(5, Math.min(120, minutes));
        TimerStore.setWatchSettings(this, enabled, interval);
        WatchReceiver.reschedule(this);
        TimerStore.addEvent(this, enabled
                ? "Overvaagning slaaet til - tjek hvert " + interval + ". minut"
                : "Overvaagning slaaet fra");
        return status();
    }

    /** Styrer hvilke menunumre appen henviser til i teksterne. */
    private JSONObject setControllerType(String type) {
        String value = "v10".equals(type) ? "v10" : "v7";
        TimerStore.setControllerType(this, value);
        TimerStore.addEvent(this, "Styring sat til " + ("v10".equals(value) ? "V10" : "V7"));
        return status();
    }

    private JSONObject setTempNotice(boolean enabled) {
        TimerStore.setTempNoticeOn(this, enabled);
        if (enabled) {
            TimerStore.addEvent(this, "Kedeltemperatur slaaet til som besked");
        } else {
            TempNotice.clear(this);
            TimerStore.addEvent(this, "Kedeltemperatur slaaet fra som besked");
        }
        return status();
    }

    /** De sidste kendte tal, saa beskeden kan skrives om uden et netvaerkskald. */
    private JSONObject lastController() {
        String body = lastControllerBody;
        if (body == null || body.isEmpty()) {
            return null;
        }
        try {
            return Controller.parse(body);
        } catch (Exception ignored) {
            return null;
        }
    }

    /** Viser beskeden med det samme, saa det kan ses om Android tillader den. */
    private JSONObject testTempNotice() {
        JSONObject out = new JSONObject();
        JSONObject controller = null;
        String body = lastControllerBody;
        if (body != null) {
            try {
                controller = Controller.parse(body);
            } catch (Exception ignored) {
                // Beskeden vises saa uden tal.
            }
        }
        TempNotice.postNow(this, controller);
        try {
            out.put("ok", true);
            out.put("message", TempNotice.statusText(this));
        } catch (JSONException ignored) {
            // Tomt svar er fint.
        }
        return out;
    }

    private JSONObject rawData() throws Exception {
        JSONObject out = new JSONObject();
        String body = Stoker.controllerData(TimerStore.user(this), TimerStore.password(this));
        Object parsed = body.isEmpty() ? JSONObject.NULL : new JSONObject(body);
        out.put("ok", true);
        out.put("raw", parsed);
        return out;
    }

    private JSONObject saveTempAlarmSettings(boolean enabled, int threshold, int minutes,
                                             boolean quiet, String quietFrom, String quietTo,
                                             String sound) {
        int limit = Math.max(20, Math.min(95, threshold));
        int interval = Math.max(5, Math.min(120, minutes));
        int from = clockMinutes(quietFrom, 22 * 60);
        int to = clockMinutes(quietTo, 7 * 60);
        TimerStore.setTempAlarmSettings(this, enabled, limit, interval);
        TimerStore.setTempQuietSettings(this, quiet, from, to);
        // 5.81: lyd eller lydloes med vibration.
        TimerStore.setTempSound(this, sound);
        if (!enabled) {
            // Slås alarmen fra, skal en alarm der ringer lige nu, stoppe med det samme.
            TempAlarm.clearAll(this);
        }
        TempAlarm.reschedule(this);
        if (enabled && quiet) {
            // Slaas stille-tiden til, mens alarmen ringer, skal den tie med det samme.
            TempAlarm.quietStart(this);
        }
        StringBuilder text = new StringBuilder(enabled
                ? "Temp-alarm sat til " + limit + " \u00b0C (tjek hver " + interval + ". min)"
                : "Temp-alarm slaaet fra");
        if (enabled && quiet) {
            text.append(" - lydloes ").append(hhmm(from)).append("-").append(hhmm(to));
        }
        if (enabled && "vibration".equals(TimerStore.tempSound(this))) {
            text.append(" - kun vibration");
        }
        TimerStore.addEvent(this, text.toString());
        return status();
    }

    /** "07:30" fra tidsfeltet som minutter efter midnat. */
    private static int clockMinutes(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        String text = value.trim();
        int colon = text.indexOf(':');
        if (colon <= 0) {
            return fallback;
        }
        try {
            int hour = Integer.parseInt(text.substring(0, colon).trim());
            int minute = Integer.parseInt(text.substring(colon + 1).trim());
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                return fallback;
            }
            return hour * 60 + minute;
        } catch (NumberFormatException exc) {
            return fallback;
        }
    }

    private static String hhmm(int minutes) {
        int value = ((minutes % 1440) + 1440) % 1440;
        return String.format(Locale.US, "%02d:%02d", value / 60, value % 60);
    }

    /**
     * Læser differens over fra fyrets indstillinger, hvis driftsdataene ikke
     * har den. Det gøres højst hvert sjette time, så et statuskald ikke giver
     * et ekstra netværkskald hele tiden.
     */
    private void useDiffOver(JSONObject controller) {
        String over = controller.optString("diff_over", "");
        if (over != null && !over.isEmpty() && !"null".equals(over)) {
            TimerStore.setKnownDiffOver(this, over);
            return;
        }
        long at = TimerStore.knownDiffOverAt(this);
        long now = System.currentTimeMillis() / 1000L;
        if (at > 0 && now - at < 6 * 3600L) {
            return;
        }
        TimerStore.markDiffOverRead(this);
        try {
            String read = Stoker.settingValue("boiler", "boiler.diff_over",
                    TimerStore.user(this), TimerStore.password(this));
            if (read != null && !read.trim().isEmpty() && !isZero(read)) {
                String before = TimerStore.knownDiffOver(this);
                TimerStore.setKnownDiffOver(this, read);
                if (!read.trim().equals(before)) {
                    Diag.log(this, "fyr;diff_over=" + read.trim()
                            + ";diff_under=" + TimerStore.knownDiff(this));
                }
            }
        } catch (Exception ignored) {
            // Uden svaret bliver den kendte værdi stående.
        }
    }

    /**
     * Gemmer braendkammerets tre indvendige maal. Tallene skrives i loggen med
     * det samme, saa et forkert tryk kan ses og rettes.
     */
    private JSONObject saveWoodChamberValues(String height, String width, String length) {
        double h = number(height);
        double b = number(width);
        double l = number(length);
        if (h <= 0 || b <= 0 || l <= 0) {
            return failure("Alle tre mål skal være større end nul (cm).");
        }
        TimerStore.setWoodChamber(this, "h", h);
        TimerStore.setWoodChamber(this, "b", b);
        TimerStore.setWoodChamber(this, "l", l);
        Diag.log(this, "braende;kammer;h=" + h + ";b=" + b + ";l=" + l
                + ";liter=" + Math.round(h * b * l / 1000.0)
                + ";rm_fyld=" + String.format(java.util.Locale.US, "%.3f",
                WoodVolume.perFill(this)));
        return status();
    }

    /**
     * 6.17: starten paa den fyring, der braender lige nu - eller 0, naar
     * ingen fyring er i gang. Foer skulle ankeret vaere under tre timer
     * gammelt; en fyring braender i 7-15 timer, saa et tryk senere blev gemt
     * til den naeste fyring og naaede aldrig den, der brandte. Ankeret holdes
     * af kurven (woodAnchorBurn) og slippes, naar fyringen er slut. Staar
     * pillefyret for varmen, er der ingen braendefyring at maerke.
     */
    private static long liveFillStart(Context context, JSONObject est, long nowSeconds) {
        if (est != null && !"pellet".equals(est.optString("reason", ""))) {
            long burning = TimerStore.woodAnchorBurn(context);
            if (burning > 0 && burning <= nowSeconds
                    && nowSeconds - burning <= 18 * 3600L) {
                return burning;
            }
            if (est.optBoolean("ok", false)) {
                long start = est.optLong("burn_start", 0L);
                if (start > 0 && start <= nowSeconds && nowSeconds - start <= 18 * 3600L) {
                    return start;
                }
            }
        }
        return 0L;
    }

    private static double number(String text) {
        if (text == null) {
            return 0;
        }
        try {
            return Double.parseDouble(text.trim().replace(',', '.'));
        } catch (NumberFormatException exc) {
            return 0;
        }
    }

    /** Sletter den nyeste målte optænding, så en forkert måling kan fjernes. */
    private JSONObject deleteLastBurn() {
        WoodModel.Burn burn = WoodModel.removeLast(this);
        if (burn == null) {
            return failure("Der er ingen gemte optændinger at slette");
        }
        // Historikken må ikke lære den samme fyring igen ved næste tjek.
        TimerStore.addIgnoredBurn(this, burn.at);
        Diag.log(this, "braende;slettet;min=" + Math.round(burn.minutes)
                + ";start=" + burn.at + ";gemt=" + WoodModel.load(this).size());
        TimerStore.addEvent(this, "Slettede en målt optænding på "
                + Math.round(burn.minutes) + " min");
        return status();
    }

    /**
     * Retter starten paa den fyring, der er i gang, til det klokkeslaet, der
     * er skrevet i kortet. Se WoodStart.
     */
    private JSONObject applyWoodStart(String time) {
        String text = time == null ? "" : time.trim().replace('.', ':');
        // «2230» uden skilletegn maa ogsaa kunne skrives.
        if (text.indexOf(':') < 0 && text.length() >= 3) {
            text = text.substring(0, text.length() - 2) + ":" + text.substring(text.length() - 2);
        }
        String[] parts = text.split(":");
        int hour;
        int minute;
        try {
            hour = Integer.parseInt(parts[0].trim());
            minute = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 0;
        } catch (RuntimeException exc) {
            return failure("Skriv et klokkeslæt som 22.30");
        }
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            return failure("Skriv et klokkeslæt som 22.30");
        }
        long start = TimerStore.woodEstimateJson(this).optLong("burn_start", 0L);
        if (start <= 0) {
            return failure("Der er ingen fyring at rette starten på");
        }
        if (!WoodStart.set(this, atOnDay(start, hour, minute))) {
            return failure("Starten kunne ikke rettes");
        }
        TimerStore.addEvent(this, String.format(Locale.US,
                "Rettede starten til kl. %02d.%02d", hour, minute));
        return status();
    }

    /**
     * Klokkeslaettet paa den dag, fyringen startede. Ligger det mere end tolv
     * timer vaek, hoerer det til dagen foer eller efter - en fyring kan gaa over
     * midnat.
     */
    private static long atOnDay(long start, int hour, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(start * 1000L);
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, minute);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long target = cal.getTimeInMillis() / 1000L;
        long diff = target - start;
        if (diff > 12 * 3600L) {
            target -= 24 * 3600L;
        } else if (diff < -12 * 3600L) {
            target += 24 * 3600L;
        }
        return target;
    }

    private JSONObject saveWoodSettings(boolean enabled, String lat, String lon, boolean notify,
                                        int empty) {
        double latitude = coordinate(lat);
        double longitude = coordinate(lon);
        boolean valid = !Double.isNaN(latitude) && !Double.isNaN(longitude)
                && latitude >= -90 && latitude <= 90
                && longitude >= -180 && longitude <= 180;
        if (enabled && !valid) {
            return failure("Tryk p\u00e5 Brug telefonens position, s\u00e5 appen ved hvor vejret skal hentes");
        }
        TimerStore.setWoodOn(this, enabled);
        TimerStore.setWoodNotifyOn(this, notify);
        TimerStore.setWoodEmptyTemp(this, empty);
        if (valid) {
            TimerStore.setWoodPosition(this,
                    String.format(Locale.US, "%.5f", latitude),
                    String.format(Locale.US, "%.5f", longitude));
        }
        if (enabled) {
            // Historikken skal i gang med det samme, saa estimatet kommer hurtigt.
            WoodFire.scheduleNow(this);
        } else {
            WoodFire.clearAll(this);
        }
        // Beskeden maa ikke blive staaende med en tid, naar estimatet slaaes fra.
        JSONObject controller = lastController();
        if (controller != null) {
            TempNotice.publish(this, controller);
        }
        TimerStore.addEvent(this, enabled
                ? "Braendefyr-estimat slaaet til"
                : "Braendefyr-estimat slaaet fra");
        return status();
    }

    private static double coordinate(String text) {
        if (text == null || text.trim().isEmpty()) {
            return Double.NaN;
        }
        try {
            return Double.parseDouble(text.trim().replace(",", "."));
        } catch (NumberFormatException exc) {
            return Double.NaN;
        }
    }

    private static final int REQ_LOCATION = 102;
    private int locationRequestId = -1;

    /** Sp\u00f8rger Android om lov til at bruge telefonens (groveste) position. */
    private void requestWoodLocation(int id) {
        locationRequestId = id;
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
            return;
        }
        deliverLocation();
    }

    private void deliverLocation() {
        final int id = locationRequestId;
        if (id < 0) {
            return;
        }
        final LocationManager manager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (manager == null) {
            failLocation("Telefonen har ingen placeringsservice");
            return;
        }
        Location best = null;
        try {
            for (String provider : new String[]{LocationManager.NETWORK_PROVIDER,
                    LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
                Location found = manager.getLastKnownLocation(provider);
                if (found != null && (best == null || found.getTime() > best.getTime())) {
                    best = found;
                }
            }
        } catch (SecurityException ignored) {
            // Uden tilladelse kan den sidst kendte position ikke l\u00e6ses.
        }
        if (best != null) {
            deliverLocation(id, best);
            return;
        }

        // Ingen kendt position: sp\u00f8rg telefonen \u00e9n gang og vent h\u00f8jst 30 sekunder.
        final LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                if (locationRequestId != id) {
                    return;
                }
                try {
                    manager.removeUpdates(this);
                } catch (Exception ignored) {
                    // Allerede stoppet.
                }
                deliverLocation(id, location);
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
            }
        };
        boolean asked = false;
        try {
            manager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 0L, 0f,
                    listener, Looper.getMainLooper());
            asked = true;
        } catch (Exception ignored) {
            // Netvaerksposition er ikke altid tilgaengelig.
        }
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f,
                    listener, Looper.getMainLooper());
            asked = true;
        } catch (Exception ignored) {
            // GPS kraever fin position og er ikke altid tilladt.
        }
        if (!asked) {
            failLocation("Kunne ikke hente positionen - pr\u00f8v igen om lidt");
            return;
        }
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (locationRequestId != id) {
                return;
            }
            try {
                manager.removeUpdates(listener);
            } catch (Exception ignored) {
                // Allerede stoppet.
            }
            failLocation("Kunne ikke hente positionen - pr\u00f8v igen uden for eller om lidt");
        }, 30000L);
    }

    private void deliverLocation(int id, Location location) {
        locationRequestId = -1;
        try {
            JSONObject out = new JSONObject();
            out.put("ok", true);
            out.put("lat", String.format(Locale.US, "%.5f", location.getLatitude()));
            out.put("lon", String.format(Locale.US, "%.5f", location.getLongitude()));
            out.put("accuracy", Math.round(location.getAccuracy()));
            emit(id, out);
        } catch (JSONException ignored) {
            // Kan ikke ske med disse typer.
        }
    }

    private void failLocation(String message) {
        int id = locationRequestId;
        locationRequestId = -1;
        if (id >= 0) {
            emit(id, failure(message));
        }
    }

    /** Skriver en menu-indstilling, fx menu=boiler.temp name=boiler.temp. */
    private JSONObject writeMenuValue(String menu, String name, String value) throws Exception {
        String menuName = menu == null ? "" : menu.trim();
        String field = name == null || name.trim().isEmpty() ? menuName : name.trim();
        if (menuName.isEmpty()) {
            return failure("Skriv et menunavn");
        }
        if (!TimerStore.configured(this)) {
            return failure("S\u00e6t StokerCloud-brugernavn op f\u00f8rst");
        }
        String text = value == null ? "" : value.trim();
        Stoker.setMenuValue(menuName, field, text,
                TimerStore.user(this), TimerStore.password(this));
        TimerStore.addEvent(this, "Sendte " + menuName + " = " + text);
        return status();
    }

    /** Fyrets egne menuvaerdier, saa indstillingerne viser det fyrets staar paa nu. */
    private JSONObject settingsValues() throws Exception {
        if (!TimerStore.configured(this)) {
            return failure("S\u00e6t StokerCloud-brugernavn op f\u00f8rst");
        }
        JSONObject report = Stoker.menuReport(TimerStore.user(this), TimerStore.password(this));
        JSONObject values = report.optJSONObject("values");
        if (values == null) {
            values = new JSONObject();
        }
        // Driftsdataene indeholder ogsaa indstillinger, saa de bruges som fallback.
        String body = lastControllerBody;
        if (body != null && !body.isEmpty()) {
            try {
                Stoker.addControllerSettings(new JSONObject(body), values);
            } catch (JSONException ignored) {
                // Ugyldigt svar - menuevaerdierne bruges stadig.
            }
        }
        // Husk den sidste gyldige differens, saa en afbrudt tving-tilstand ikke
        // goer 0 til den nye "oprindelige" vaerdi.
        String diff = values.optString("boiler.diff_under", "");
        if (diff.isEmpty()) {
            diff = values.optString("diff_under", "");
        }
        if (!isZero(diff)) {
            TimerStore.setKnownDiff(this, diff);
        }
        String over = values.optString("boiler.diff_over", "");
        if (over.isEmpty()) {
            over = values.optString("diff_over", "");
        }
        if (!isZero(over)) {
            TimerStore.setKnownDiffOver(this, over);
        }
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("values", values);
        out.put("debug", report.optJSONObject("debug"));
        // Felterne fyret selv melder om, saa listen ikke kun er de kendte.
        out.put("fields", report.optJSONArray("fields"));
        return out;
    }

    static String versionName(Activity activity) {
        try {
            return activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0).versionName;
        } catch (Exception exc) {
            return "";
        }
    }

    /**
     * Henter den nyeste APK fra GitHub og sender den til systemets
     * installationsvindue. Android kraever altid, at brugeren bekraefter
     * installationen - det kan en almindelig app ikke omgaa.
     */
    /**
     * Tjekker om der ligger en nyere version klar. APK'en hentes kun, hvis der
     * ikke allerede ligger en gyldig fil i cachen, saa et nyt tryk ikke
     * behoever at hente den igen.
     */
    private JSONObject checkUpdate() {
        try {
            long installed = installedVersionCode();
            File dir = new File(getCacheDir(), "updates");
            if (!dir.exists() && !dir.mkdirs()) {
                return failure("Kunne ikke oprette plads til opdateringen");
            }
            File apk = ApkProvider.file(this);

            PackageInfo info = readArchive(apk);
            boolean ready = info != null && versionCode(info) > installed;
            if (!ready) {
                downloadLatest(apk);
                info = readArchive(apk);
                ready = info != null && versionCode(info) > installed;
            }

            JSONObject out = new JSONObject();
            out.put("ok", true);
            if (!ready) {
                apk.delete();
                out.put("available", false);
                out.put("message", "Du har den nyeste version ("
                        + versionName(this) + ").");
                return out;
            }
            if (!signatureMatches(apk)) {
                apk.delete();
                return failure("Filen er ikke en aegte Fyrtimer-opdatering (forkert signatur)");
            }
            out.put("available", true);
            out.put("version", info.versionName);
            out.put("message", "Version " + info.versionName + " er klar til installation.");
            return out;
        } catch (Exception exc) {
            return failure(message(exc));
        }
    }

    /** Henter den nyeste version og aabner installationen i ét tryk. */
    private JSONObject updateApp() {
        try {
            JSONObject check = checkUpdate();
            if (check.has("error") || !check.optBoolean("available", false)) {
                return check;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    && !getPackageManager().canRequestPackageInstalls()) {
                runOnUiThread(() -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception ignored) {
                        // Indstillingen findes ikke paa alle enheder.
                    }
                });
                JSONObject out = new JSONObject();
                out.put("ok", true);
                out.put("available", true);
                out.put("message", "Tillad \u201cInstaller ukendte apps\u201d for Fyrtimer, og tryk igen.");
                return out;
            }

            installApk(ApkProvider.file(this));
            JSONObject out = new JSONObject();
            out.put("ok", true);
            out.put("available", true);
            out.put("message", "Version " + check.optString("version", "")
                    + " er klar. Androids installationsvindue aabnes nu - tryk Opdater.");
            return out;
        } catch (Exception exc) {
            return failure(message(exc));
        }
    }

    /** Henter APK'en fra GitHub. Repoet er offentligt, saa der skal ikke token til. */
    private void downloadLatest(File apk) throws IOException {
        try {
            download(APK_URL_API, apk, true);
        } catch (IOException exc) {
            // API'et kan afvise for mange kald (403) - saa bruges det direkte link.
            download(APK_URL, apk, false);
        }
    }

    private PackageInfo readArchive(File apk) {
        if (apk == null || !apk.isFile()) {
            return null;
        }
        return getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
    }

    private static long versionCode(PackageInfo info) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? info.getLongVersionCode() : info.versionCode;
    }

    /** En opdatering skal vaere signeret med samme noegle som den installerede app. */
    @SuppressWarnings("deprecation")
    private boolean signatureMatches(File apk) {
        try {
            PackageManager manager = getPackageManager();
            PackageInfo archive = manager.getPackageArchiveInfo(
                    apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
            PackageInfo installed = manager.getPackageInfo(getPackageName(), PackageManager.GET_SIGNATURES);
            if (archive == null || installed == null
                    || archive.signatures == null || installed.signatures == null
                    || archive.signatures.length == 0 || installed.signatures.length == 0) {
                return false;
            }
            return java.util.Arrays.equals(
                    archive.signatures[0].toByteArray(), installed.signatures[0].toByteArray());
        } catch (Exception exc) {
            return false;
        }
    }

    private long installedVersionCode() throws Exception {
        PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? info.getLongVersionCode() : info.versionCode;
    }

    private static void download(String address, File target, boolean viaApi) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setRequestProperty("User-Agent", "Fyrtimer/Android");
            if (viaApi) {
                connection.setRequestProperty("Accept", "application/vnd.github.raw");
                connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            }
            int code = connection.getResponseCode();
            if (code == 404) {
                throw new IOException("Filen blev ikke fundet (404) - tjek at "
                        + "releases/Fyrtimer.apk ligger i GitHub-repoet.");
            }
            if (code == 401 || code == 403) {
                throw new IOException("GitHub afviste adgangen (" + code
                        + "). Repoet skal vaere offentligt.");
            }
            if (code >= 400) {
                throw new IOException("GitHub svarede HTTP " + code);
            }
            try (InputStream in = connection.getInputStream();
                 OutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[16384];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
            }
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * Aabner systemets installationsvindue direkte med den hentede APK. Det er
     * den vej Android selv anbefaler, og den viser bekræftelsen med det samme.
     */
    private void installApk(final File apk) {
        runOnUiThread(() -> {
            Intent intent = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(ApkProvider.uri(), "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(intent);
            } catch (Exception exc) {
                // Enkelte enheder vil kun installere gennem en session.
                try {
                    installWithSession(apk);
                } catch (Exception inner) {
                    Notify.show(this, "Kunne ikke aabne installationen",
                            "Hent den nyeste APK fra GitHub i stedet.");
                }
            }
        });
    }

    /** Skriver APK'en ind i en installationssession, saa systemet kan installere den. */
    private void installWithSession(File apk) throws IOException {
        PackageInstaller installer = getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        int sessionId = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(sessionId)) {
            try (OutputStream out = session.openWrite("Fyrtimer.apk", 0, apk.length());
                 InputStream in = new FileInputStream(apk)) {
                byte[] buffer = new byte[16384];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                session.fsync(out);
            }
            Intent result = new Intent(this, InstallReceiver.class);
            // Skal vaere MUTABLE, ellers kan systemet ikke sende bekræftelsen
            // og sin installationsvindue tilbage til appen.
            PendingIntent pending = PendingIntent.getBroadcast(this, sessionId, result,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            session.commit(pending.getIntentSender());
        }
    }

    private static boolean isZero(String value) {
        if (value == null || value.trim().isEmpty()) {
            return true;
        }
        try {
            return Math.abs(Double.parseDouble(value.trim().replace(',', '.'))) < 0.001;
        } catch (NumberFormatException exc) {
            return false;
        }
    }

    private static Double number(JSONObject json, String key) {
        if (json == null || !json.has(key) || json.isNull(key)) {
            return null;
        }
        double value = json.optDouble(key, Double.NaN);
        return Double.isNaN(value) ? null : value;
    }

    private JSONObject timerResult() {
        JSONObject out = new JSONObject();
        try {
            out.put("ok", true);
            out.put("timer", TimerStore.timerJson(this));
        } catch (JSONException ignored) {
            // Kan ikke ske med disse typer.
        }
        return out;
    }

    private static JSONObject failure(String message) {
        JSONObject out = new JSONObject();
        try {
            out.put("ok", false);
            out.put("error", message);
        } catch (JSONException ignored) {
            // Kan ikke ske med disse typer.
        }
        return out;
    }

    private static String message(Exception exc) {
        String text = exc.getMessage();
        return text == null || text.isEmpty() ? exc.getClass().getSimpleName() : text;
    }
}
