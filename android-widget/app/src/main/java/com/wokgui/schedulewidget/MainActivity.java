package com.wokgui.schedulewidget;

import android.Manifest;
import android.app.Activity;
import android.app.job.JobScheduler;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebChromeClient;
import android.webkit.WebViewClient;
import android.widget.ImageView;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private static final int PICK_TIMETABLE_PHOTO = 5201;
    private static final int PICK_BACKUP = 5202;
    private static final int NOTIFICATION_PERMISSION = 5203;
    private static final int CREATE_SETTINGS_EXPORT = 5204;
    private WebView webView;
    private View startupOverlay;
    private ImageView resumeSnapshotView;
    private Bitmap resumeSnapshot;
    private boolean forceWeekOpening = false;
    private boolean pageLoaded = false;
    private boolean uiInjected = false;
    private boolean uiInjectionInFlight = false;
    private boolean skipNextResumeRefresh = false;
    private boolean heavyPanelBenchmarkStarted = false;
    private android.window.OnBackInvokedCallback exitBackCallback;
    private final TextRecognizer textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pronoteReceiver = new android.content.BroadcastReceiver() {
            @Override public void onReceive(android.content.Context c, Intent i) { refreshScheduleAndUi(); }
        };
        android.content.IntentFilter filter = new android.content.IntentFilter(PronoteSync.CHANGED);
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(pronoteReceiver, filter, android.content.Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(pronoteReceiver, filter);
        forceWeekOpening = isWidgetWeekIntent(getIntent());
        clearLegacySyncData();
        ScheduleStore.ensureInitialized(this);
        ProfileStore.ensure(this);
        setContentView(R.layout.activity_main);
        webView = findViewById(R.id.webView);
        startupOverlay = findViewById(R.id.startupOverlay);
        resumeSnapshotView = findViewById(R.id.resumeSnapshot);
        webView.setBackgroundColor(0xFFF6F8FB);
        hideWebViewUntilWeekIsReady();

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage message) {
                String text = message == null ? null : message.message();
                if (text != null && text.startsWith("EDT_HEAVY_")) {
                    Log.i("EDT_HEAVY", text);
                    return true;
                }
                return super.onConsoleMessage(message);
            }
        });

        webView.addJavascriptInterface(new ScheduleBridge(), "AndroidSchedule");
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                pageLoaded = true;
                uiInjected = false;
                uiInjectionInFlight = false;
                if (!forceWeekOpening) {
                    primeWeekBadge();
                    applyOpenMode();
                }
                ensureUiReady();
            }
        });
        if (Build.VERSION.SDK_INT >= 33) {
            exitBackCallback = this::requestExitConfirmation;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, exitBackCallback);
        }
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        skipNextResumeRefresh = true;
        forceWeekOpening = isWidgetWeekIntent(intent);
        if (webView == null || !pageLoaded) return;

        if (forceWeekOpening) {
            webView.evaluateJavascript(
                    "(function(){var w=document.getElementById('viewWeek');return !!(w&&w.classList.contains('active'));})()",
                    active -> {
                        if (!"true".equals(active)) hideWebViewUntilWeekIsReady();
                        refreshScheduleAndUi();
                    }
            );
        } else {
            refreshScheduleAndUi();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        PronoteSync.clearChangeNotification(this);
        PronoteSync.schedule(this);
        PronoteSync.refreshSoon(this);
        ScheduleWidgetProvider.refreshAll(this);
        showResumeSnapshot();
        if (skipNextResumeRefresh) {
            skipNextResumeRefresh = false;
            if (pageLoaded && uiInjected) revealWebViewStable();
            return;
        }
        if (webView == null || !pageLoaded) return;
        refreshScheduleAndUi();
    }

    @Override
    protected void onPause() {
        captureResumeSnapshot();
        super.onPause();
    }

    private android.content.BroadcastReceiver pronoteReceiver;

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        requestExitConfirmation();
    }

    private void requestExitConfirmation() {
        if (isFinishing()) return;
        if (webView != null && pageLoaded) {
            webView.evaluateJavascript("window.showExitConfirmation782 ? window.showExitConfirmation782() : false",
                result -> { if (!"true".equals(result) && !isFinishing()) showNativeExitConfirmation(); });
        } else showNativeExitConfirmation();
    }

    private void showNativeExitConfirmation() {
        new android.app.AlertDialog.Builder(this)
            .setMessage("Quitter l’application ?")
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Confirmer", (dialog, which) -> finish())
            .show();
    }

    @Override
    protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= 33 && exitBackCallback != null)
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(exitBackCallback);
        if (pronoteReceiver != null) unregisterReceiver(pronoteReceiver);
        textRecognizer.close();
        if (resumeSnapshotView != null) resumeSnapshotView.setImageDrawable(null);
        if (resumeSnapshot != null && !resumeSnapshot.isRecycled()) resumeSnapshot.recycle();
        resumeSnapshot = null;
        super.onDestroy();
    }

    private boolean isWidgetWeekIntent(Intent intent) {
        return intent != null && "week".equals(intent.getStringExtra("open_mode"));
    }

    private void hideWebViewUntilWeekIsReady() {
        if (webView == null) return;
        if (startupOverlay != null) {
            startupOverlay.animate().cancel();
            startupOverlay.setAlpha(1f);
            startupOverlay.setVisibility(View.VISIBLE);
        }
        webView.setAlpha(0f);
        webView.setVisibility(View.INVISIBLE);
    }

    private void revealWebViewNow() {
        if (webView == null || !pageLoaded) return;
        webView.setAlpha(1f);
        webView.setVisibility(View.VISIBLE);
        hideResumeSnapshotAfterStableFrame();
        if (startupOverlay == null || startupOverlay.getVisibility() != View.VISIBLE) return;
        startupOverlay.animate().cancel();
        startupOverlay.animate()
                .alpha(0f)
                .setDuration(140L)
                .withEndAction(() -> {
                    if (startupOverlay == null) return;
                    startupOverlay.setVisibility(View.GONE);
                    startupOverlay.setAlpha(1f);
                })
                .start();
    }

    private void captureResumeSnapshot() {
        if (webView == null || !pageLoaded || webView.getWidth() <= 0 || webView.getHeight() <= 0) return;
        try {
            Bitmap next = Bitmap.createBitmap(webView.getWidth(), webView.getHeight(), Bitmap.Config.RGB_565);
            webView.draw(new Canvas(next));
            if (resumeSnapshotView != null) {
                resumeSnapshotView.animate().cancel();
                resumeSnapshotView.setImageDrawable(null);
                resumeSnapshotView.setVisibility(View.GONE);
            }
            if (resumeSnapshot != null && resumeSnapshot != next && !resumeSnapshot.isRecycled()) resumeSnapshot.recycle();
            resumeSnapshot = next;
        } catch (Throwable ignored) {}
    }

    private void showResumeSnapshot() {
        if (resumeSnapshotView == null || resumeSnapshot == null || resumeSnapshot.isRecycled()) return;
        resumeSnapshotView.animate().cancel();
        resumeSnapshotView.setAlpha(1f);
        resumeSnapshotView.setImageBitmap(resumeSnapshot);
        resumeSnapshotView.setVisibility(View.VISIBLE);
    }

    private void hideResumeSnapshotAfterStableFrame() {
        if (resumeSnapshotView == null || resumeSnapshotView.getVisibility() != View.VISIBLE || webView == null) return;
        final Bitmap shownSnapshot = resumeSnapshot;
        webView.postOnAnimation(() -> webView.postOnAnimation(() -> {
            if (resumeSnapshotView == null) return;
            resumeSnapshotView.animate().cancel();
            resumeSnapshotView.animate().alpha(0f).setDuration(90L).withEndAction(() -> {
                if (resumeSnapshotView == null) return;
                resumeSnapshotView.setVisibility(View.GONE);
                resumeSnapshotView.setImageDrawable(null);
                resumeSnapshotView.setAlpha(1f);
                if (shownSnapshot != null && !shownSnapshot.isRecycled()) shownSnapshot.recycle();
                if (resumeSnapshot == shownSnapshot) resumeSnapshot = null;
            }).start();
        }));
    }

    private void revealWebViewStable() {
        if (webView == null || !pageLoaded) return;
        webView.post(this::revealWebViewNow);
    }

    private void reloadForLanguageUi() {
        if (webView == null) return;
        pageLoaded = false;
        uiInjected = false;
        uiInjectionInFlight = false;
        hideWebViewUntilWeekIsReady();
        webView.post(webView::reload);
    }

    /**
     * The widget always opens the week view. The WebView is hidden only when a real
     * mode transition is necessary. Repeated taps while Week is already visible keep
     * the existing frame on screen, avoiding the previous hide/re-render flash.
     */
    private void settleWeekAndReveal() {
        if (webView == null || !pageLoaded) return;
        final String script = """
                (function(){
                  try{
                    var week=document.getElementById('viewWeek');
                    var already=!!(week&&week.classList.contains('active'));
                    if(!already){
                      if(typeof setModeFromAndroid==='function')setModeFromAndroid('week');
                      else{
                        if(typeof mode!=='undefined')mode='week';
                        document.querySelectorAll('.view').forEach(function(v){v.classList.remove('active')});
                        if(week)week.classList.add('active');
                        document.querySelectorAll('.nav').forEach(function(n){n.classList.toggle('active',n.dataset.mode==='week')});
                        if(typeof render==='function')render();
                      }
                    }
                    if(window.refreshWeekViewStability)window.refreshWeekViewStability();
                    if(window.refreshFineTuneUi)window.refreshFineTuneUi();
                    week=document.getElementById('viewWeek');
                    return !!(week&&week.classList.contains('active'));
                  }catch(e){return false}
                })();
                """;
        webView.evaluateJavascript(script, value -> webView.postDelayed(() ->
                webView.evaluateJavascript(script, second -> {
                    primeWeekBadge();
                    if (getIntent() != null) getIntent().removeExtra("open_mode");
                    revealWebViewNow();
                    forceWeekOpening = false;
                }), 45));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_BACKUP) {
            handleBackupResult(resultCode, data);
            return;
        }
        if (requestCode == CREATE_SETTINGS_EXPORT) {
            handleSettingsExportResult(resultCode, data);
            return;
        }
        if (requestCode != PICK_TIMETABLE_PHOTO) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            resetPhotoImportButton("Import annulé.");
            return;
        }

        Uri uri = data.getData();
        try {
            final int takeFlags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if (takeFlags != 0) {
                try { getContentResolver().takePersistableUriPermission(uri, takeFlags); }
                catch (Exception ignored) {}
            }
            InputImage image = InputImage.fromFilePath(this, uri);
            textRecognizer.process(image)
                    .addOnSuccessListener(this::sendRecognizedSchedule)
                    .addOnFailureListener(error -> sendOcrError("Impossible de lire cette photo. Essaie une image plus nette et prise bien de face."));
        } catch (Exception e) {
            sendOcrError("Impossible d’ouvrir cette photo.");
        }
    }

    private void pickTimetablePhoto() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_TIMETABLE_PHOTO);
    }

    private void sendRecognizedSchedule(Text result) {
        try {
            JSONObject payload = new JSONObject();
            JSONArray lines = new JSONArray();
            for (Text.TextBlock block : result.getTextBlocks()) {
                for (Text.Line line : block.getLines()) {
                    Rect box = line.getBoundingBox();
                    if (box == null) continue;
                    JSONObject item = new JSONObject();
                    item.put("text", line.getText());
                    item.put("l", box.left);
                    item.put("t", box.top);
                    item.put("r", box.right);
                    item.put("b", box.bottom);
                    lines.put(item);
                }
            }
            payload.put("lines", lines);
            payload.put("fullText", result.getText());
            if (lines.length() == 0) {
                sendOcrError("Aucun texte exploitable n’a été détecté sur cette photo.");
                return;
            }
            if (webView != null) {
                String quoted = JSONObject.quote(payload.toString());
                webView.evaluateJavascript("if(window.applyOcrSchedule){window.applyOcrSchedule(" + quoted + ");}", null);
            }
        } catch (Exception e) {
            sendOcrError("Le texte a été reconnu, mais la conversion a échoué.");
        }
    }

    private void sendOcrError(String message) {
        if (webView == null) return;
        String quoted = JSONObject.quote(message);
        webView.evaluateJavascript("if(window.applyOcrError){window.applyOcrError(" + quoted + ");}", null);
    }

    private void resetPhotoImportButton(String message) {
        if (webView == null) return;
        String quoted = JSONObject.quote(message);
        webView.evaluateJavascript(
                "(function(){var b=document.getElementById('importPhoto');if(b){b.disabled=false;b.textContent='Importer une photo d’emploi du temps';}var s=document.getElementById('importStatus');if(s){s.textContent=" + quoted + ";}})();", null);
    }

    private void clearLegacySyncData() {
        getSharedPreferences("pronote_import_v1", MODE_PRIVATE).edit().clear().apply();
        try {
            JobScheduler scheduler = (JobScheduler) getSystemService(JOB_SCHEDULER_SERVICE);
            scheduler.cancel(4101); scheduler.cancel(4102);
        } catch (Exception ignored) {}
        try {
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {}
    }

    private void primeWeekBadge() {
        if (webView == null || !pageLoaded || !AdvancedSettingsStore.json(this).optBoolean("singleWeek", false)) return;
        String language = UiSettingsStore.language(this);
        String label = LanguagePackStore.widgetText(this, language, "singleWeek");
        if (label == null) label = "de".equals(language) ? "Einzelwoche" : ("en".equals(language) ? "Single week" : "Semaine unique");
        String quoted = JSONObject.quote(label);
        webView.evaluateJavascript(
                "(function(){try{if(typeof currentWeek!=='undefined')currentWeek='A';if(typeof activeWeek!=='undefined')activeWeek='A';var b=document.getElementById('currentWeekBtn');if(b){b.textContent=" + quoted + ";b.setAttribute('aria-label'," + quoted + ");}var s=document.getElementById('weekTitleLetter');if(s)s.textContent='A';}catch(e){}})();",
                null
        );
    }

    private void applyOpenMode() {
        if (webView == null || !pageLoaded || getIntent() == null) return;
        String mode = getIntent().getStringExtra("open_mode");
        if ("today".equals(mode) || "week".equals(mode) || "edit".equals(mode)) {
            if ("week".equals(mode)) primeWeekBadge();
            webView.evaluateJavascript("if(window.setModeFromAndroid){setModeFromAndroid('" + mode + "');}", null);
            getIntent().removeExtra("open_mode");
        }
    }

    private void refreshScheduleAndUi() {
        if (webView == null || !pageLoaded) return;
        webView.evaluateJavascript(
                "if(window.reloadSchedule){reloadSchedule();}if(window.refreshCourseWidgetLabelCache648){refreshCourseWidgetLabelCache648();}if(window.refreshPronoteDisplay){refreshPronoteDisplay();}",
                value -> {
                    if (webView == null || !pageLoaded) return;
                    if (!forceWeekOpening) {
                        primeWeekBadge();
                        applyOpenMode();
                    }
                    ensureUiReady();
                }
        );
    }

    private void ensureUiReady() {
        if (webView == null || !pageLoaded) return;
        if (uiInjected) {
            finishUiReady();
            return;
        }
        if (uiInjectionInFlight) return;
        uiInjectionInFlight = true;
        webView.evaluateJavascript(
                "(function(){if(window.__settingsV3&&!document.getElementById('settingsBtn')){var m=document.getElementById('settingsModal');if(m)m.remove();window.__settingsV3=false;}})();",
                ignored -> webView.evaluateJavascript(UiRuntimeBundle.script(), value -> {
                    uiInjectionInFlight = false;
                    uiInjected = true;
                    finishUiReady();
                })
        );
    }

    private void finishUiReady() {
        if (webView == null || !pageLoaded) return;
        applyTemporalStateFixes(() -> {
            if (webView == null || !pageLoaded) return;
            if (forceWeekOpening) settleWeekAndReveal();
            else {
                primeWeekBadge();
                revealWebViewStable();
                runHeavyPanelBenchmarkIfRequested();
            }
        });
    }

    /** Starts the deterministic WebView soak only for explicit debug-test launches. */
    private void runHeavyPanelBenchmarkIfRequested() {
        if (!BuildConfig.DEBUG || heavyPanelBenchmarkStarted || webView == null || getIntent() == null) return;
        String scenario = getIntent().getStringExtra("heavy_panel_benchmark");
        if (!("settings".equals(scenario) || "course".equals(scenario) || "mixed".equals(scenario))) return;
        int cycles = Math.max(1, Math.min(300, getIntent().getIntExtra("heavy_panel_cycles", 300)));
        heavyPanelBenchmarkStarted = true;
        String script = "window.runHeavyPanelBenchmark648&&window.runHeavyPanelBenchmark648("
                + JSONObject.quote(scenario) + "," + cycles + ");";
        webView.post(() -> {
            if (webView != null && pageLoaded) webView.evaluateJavascript(script, null);
        });
    }

    /**
     * Keeps the Today view tied to clock time rather than to accumulated teaching minutes.
     * It also marks an active lunch/gap as the current state. A debug-only frozen clock
     * makes the five temporal states reproducible in the Android emulator.
     */
    private void applyTemporalStateFixes(Runnable done) {
        if (webView == null || !pageLoaded) return;
        String fixedNow = null;
        if (BuildConfig.DEBUG && getIntent() != null) fixedNow = getIntent().getStringExtra("test_now");
        String fixedArg = fixedNow == null || fixedNow.trim().isEmpty() ? "null" : JSONObject.quote(fixedNow.trim());
        String currentLabel = UiSettingsStore.t(this, "current").replace("●", "").trim();
        String script = """
                (function(){
                  try{
                    var fixedNow=%s;
                    if(fixedNow){
                      if(!window.__edtRealDate)window.__edtRealDate=Date;
                      var RealDate=window.__edtRealDate;
                      var fixedStamp=new RealDate(fixedNow).getTime();
                      window.Date=class extends RealDate{
                        constructor(...args){super(...(args.length?args:[fixedStamp]));}
                        static now(){return fixedStamp;}
                        static parse(v){return RealDate.parse(v);}
                        static UTC(...args){return RealDate.UTC(...args);}
                      };
                    }else if(window.__edtRealDate){
                      window.Date=window.__edtRealDate;
                      window.__edtRealDate=null;
                    }

                    window.progressPercent=function(){
                      var jsDay=new Date().getDay();
                      var d=jsDay>=1&&jsDay<=5?jsDay+1:null;
                      if(d===null||typeof weeks==='undefined'||!weeks[currentWeek]||!weeks[currentWeek][d])return 0;
                      var list=weeks[currentWeek][d].courses||[];
                      if(!list.length)return 0;
                      var now=new Date(),nowM=now.getHours()*60+now.getMinutes();
                      var first=min(list[0].start),last=min(list[list.length-1].end);
                      if(last<=first||nowM<=first)return 0;
                      if(nowM>=last)return 100;
                      return Math.max(0,Math.min(100,(nowM-first)*100/(last-first)));
                    };

                    if(!window.__edtTemporalWrapped&&typeof renderToday==='function'){
                      window.__edtTemporalWrapped=true;
                      window.__edtBaseRenderToday=renderToday;
                      renderToday=function(){
                        window.__edtBaseRenderToday();
                        var p=Math.round(progressPercent());
                        var bar=document.getElementById('todayProgress');
                        if(bar)bar.setAttribute('aria-label','Avancement '+p+' %%');
                        var now=new Date(),nowM=now.getHours()*60+now.getMinutes();
                        document.querySelectorAll('#todayList .todayCourse.gap,#todayList .todayCourse.lunch').forEach(function(row){
                          var time=row.querySelector('.time');
                          if(!time)return;
                          var values=(time.textContent||'').match(/\\d{1,2}:\\d{2}/g)||[];
                          if(values.length<2)return;
                          var start=min(values[0]),end=min(values[1]);
                          if(nowM>=start&&nowM<end){
                            row.classList.add('current');
                            var badge=row.querySelector('.badge');
                            if(!badge){badge=document.createElement('div');badge.className='badge';row.appendChild(badge);}
                            badge.textContent=%s;
                          }
                        });
                      };
                    }
                    if(typeof mode!=='undefined'&&mode==='today'&&typeof renderToday==='function')renderToday();
                  }catch(e){}
                })();
                """.formatted(fixedArg, JSONObject.quote(currentLabel));
        webView.evaluateJavascript(script, ignored -> {
            if (done != null) done.run();
        });
    }

    private void maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_PERMISSION);
        }
    }

    private void shareBackup() {
        String backup = BackupStore.exportJson(this);
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("application/json");
        share.putExtra(Intent.EXTRA_SUBJECT, "Sauvegarde emploi du temps");
        share.putExtra(Intent.EXTRA_TEXT, backup);
        startActivity(Intent.createChooser(share, "Partager la sauvegarde"));
    }

    private void pickBackup() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(intent, PICK_BACKUP);
    }

    private void exportAllSettings() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        String date = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
        intent.putExtra(Intent.EXTRA_TITLE, "emploi-du-temps-reglages-" + date + ".json");
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        startActivityForResult(intent, CREATE_SETTINGS_EXPORT);
    }

    private void handleSettingsExportResult(int resultCode, Intent data) {
        boolean success = false;
        if (resultCode == RESULT_OK && data != null && data.getData() != null) {
            try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                if (out != null) {
                    out.write(BackupStore.exportJson(this).getBytes(StandardCharsets.UTF_8));
                    out.flush();
                    success = true;
                }
            } catch (Exception ignored) {}
        }
        if (webView != null) webView.evaluateJavascript("if(window.applyAllSettingsExported){window.applyAllSettingsExported(" + (success ? "true" : "false") + ");}", null);
    }

    private void handleBackupResult(int resultCode, Intent data) {
        boolean success = false;
        if (resultCode == RESULT_OK && data != null && data.getData() != null) {
            try { success = BackupStore.importJson(this, readAll(data.getData())); }
            catch (Exception ignored) {}
        }
        if (webView != null) webView.evaluateJavascript("if(window.applyBackupImported){window.applyBackupImported(" + (success ? "true" : "false") + ");}", null);
    }

    private String readAll(Uri uri) throws Exception {
        StringBuilder out = new StringBuilder();
        try (InputStream in = getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) out.append(line).append('\n');
        }
        return out.toString();
    }

    private final class ScheduleBridge {
        @JavascriptInterface public String loadSchedule() { return ScheduleStore.exportJson(MainActivity.this); }
        @JavascriptInterface public void saveSchedule(String json) { ScheduleStore.importJson(MainActivity.this, json); ProfileStore.saveCurrent(MainActivity.this); }
        @JavascriptInterface public void pickTimetablePhoto() { runOnUiThread(MainActivity.this::pickTimetablePhoto); }
        @JavascriptInterface public String loadUiSettings() { return UiSettingsStore.exportJson(MainActivity.this); }
        @JavascriptInterface public void saveUiSettings(String json) {
            UiSettingsStore.importJson(MainActivity.this, json);
            runOnUiThread(() -> ScheduleWidgetProvider.refreshAll(MainActivity.this));
        }
        @JavascriptInterface public String loadLanguagePacks() { return LanguagePackStore.listJson(MainActivity.this); }
        @JavascriptInterface public String loadLanguagePack(String code) { return LanguagePackStore.get(MainActivity.this, code); }
        @JavascriptInterface public boolean saveLanguagePack(String json) { return LanguagePackStore.save(MainActivity.this, json); }
        @JavascriptInterface public String downloadLanguageCatalog() { return NativeLanguageDownloader.catalog(); }
        @JavascriptInterface public String downloadLanguagePack(String url) { return NativeLanguageDownloader.downloadAndSave(MainActivity.this, url); }
        @JavascriptInterface public String supportedTranslationLanguages() { return MlLanguagePackGenerator.supportedLanguagesJson(); }
        @JavascriptInterface public void generateLanguagePack(String code, String name) {
            runOnUiThread(() -> MlLanguagePackGenerator.generate(MainActivity.this, code, name, new MlLanguagePackGenerator.Callback() {
                @Override public void onSuccess(String raw) {
                    runOnUiThread(() -> {
                        if (webView == null) return;
                        String quoted = JSONObject.quote(raw);
                        webView.evaluateJavascript("if(window.onGeneratedLanguagePack80){window.onGeneratedLanguagePack80(" + quoted + ");}", null);
                    });
                }
                @Override public void onFailure(String message) {
                    runOnUiThread(() -> {
                        if (webView == null) return;
                        String quoted = JSONObject.quote(message == null ? "Téléchargement impossible" : message);
                        webView.evaluateJavascript("if(window.onGeneratedLanguagePackError80){window.onGeneratedLanguagePackError80(" + quoted + ");}", null);
                    });
                }
            }));
        }
        @JavascriptInterface public void reloadForLanguage() { runOnUiThread(MainActivity.this::reloadForLanguageUi); }
        @JavascriptInterface public String loadWidgetPalette() { return WidgetPaletteStore.getPalette(MainActivity.this); }
        @JavascriptInterface public void saveWidgetPalette(String id) {
            WidgetPaletteStore.setPalette(MainActivity.this, id);
            runOnUiThread(() -> ScheduleWidgetProvider.refreshAll(MainActivity.this));
        }
        @JavascriptInterface public String loadSpecialColors() { return WidgetPaletteStore.specialColorsJson(MainActivity.this); }
        @JavascriptInterface public void saveSpecialColors(String json) {
            WidgetPaletteStore.saveSpecialColorsJson(MainActivity.this, json);
            runOnUiThread(() -> ScheduleWidgetProvider.refreshAll(MainActivity.this));
        }

        @JavascriptInterface public String loadAdvancedSettings() { return AdvancedSettingsStore.exportJson(MainActivity.this); }
        @JavascriptInterface public void saveAdvancedSettings(String json) {
            AdvancedSettingsStore.importJson(MainActivity.this, json);
            runOnUiThread(() -> ScheduleWidgetProvider.refreshAll(MainActivity.this));
            if (AdvancedSettingsStore.remindersEnabled(MainActivity.this)) runOnUiThread(MainActivity.this::maybeRequestNotificationPermission);
        }
        @JavascriptInterface public void resetAllSettings() {
            UiSettingsStore.reset(MainActivity.this);
            AdvancedSettingsStore.reset(MainActivity.this);
            WidgetPaletteStore.reset(MainActivity.this);
            ScheduleStore.resetSettings(MainActivity.this);
            runOnUiThread(() -> {
                ScheduleWidgetProvider.refreshAll(MainActivity.this);
                reloadForLanguageUi();
            });
        }
        @JavascriptInterface public void setCurrentWeek(String letter) { ScheduleStore.setCurrentWeekLetter(MainActivity.this, letter); }

        @JavascriptInterface public void confirmExit() { runOnUiThread(MainActivity.this::finish); }
        @JavascriptInterface public boolean isPronoteSelected() { return PronoteSync.selected(MainActivity.this); }
        @JavascriptInterface public String pronoteStatus() { return PronoteSync.status(MainActivity.this); }
        @JavascriptInterface public void configurePronote() { runOnUiThread(() -> PronoteSync.showDialog(MainActivity.this, MainActivity.this::refreshScheduleAndUi)); }
        @JavascriptInterface public String loadEffectiveCourses(String yyyyMmDd) {
            JSONObject root = new JSONObject();
            JSONArray arr = new JSONArray();
            try {
                java.util.Calendar date = java.util.Calendar.getInstance();
                java.util.Date parsed = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(yyyyMmDd == null ? "" : yyyyMmDd);
                if (parsed != null) date.setTime(parsed);
                root.put("dayOff", !PronoteSync.selected(MainActivity.this) && AdvancedSettingsStore.isDayOff(MainActivity.this, date));
                for (ScheduleData.Course c : ScheduleStore.getCourses(MainActivity.this, date)) {
                    JSONObject o = new JSONObject();
                    o.put("start", c.start); o.put("end", c.end); o.put("label", c.label); o.put("room", c.room); o.put("slot", c.slot); o.put("uncertain", c.uncertain); o.put("color", c.color); o.put("badge", c.badge);
                    arr.put(o);
                }
                root.put("courses", arr);
            } catch (Exception ignored) {}
            return root.toString();
        }

        @JavascriptInterface public String listProfiles() { return ProfileStore.listJson(MainActivity.this); }
        @JavascriptInterface public String createProfile(String name, boolean duplicateCurrent) { return ProfileStore.create(MainActivity.this, name, duplicateCurrent); }
        @JavascriptInterface public String activateProfile(String id) { String result = ProfileStore.activate(MainActivity.this, id); PronoteSync.schedule(MainActivity.this); PronoteSync.refreshSoon(MainActivity.this); return result; }
        @JavascriptInterface public void renameProfile(String id, String name) { ProfileStore.rename(MainActivity.this, id, name); }
        @JavascriptInterface public String deleteProfile(String id) { return ProfileStore.delete(MainActivity.this, id); }

        @JavascriptInterface public void shareBackup() { runOnUiThread(MainActivity.this::shareBackup); }
        @JavascriptInterface public void pickBackup() { runOnUiThread(MainActivity.this::pickBackup); }
        @JavascriptInterface public void exportAllSettings() { runOnUiThread(MainActivity.this::exportAllSettings); }
    }
}

