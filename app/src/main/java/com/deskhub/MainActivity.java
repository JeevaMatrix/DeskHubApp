package com.deskhub;
import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private WebView web;
    private final Handler handler = new Handler();
    private boolean usingOta = false, alive = false;
    private int curVer = 0;
    private PhoneServer server;
    private static final String ASSET_URL = "file:///android_asset/index.html";
    private static final Pattern VER = Pattern.compile("name=\"hub-version\"\\s+content=\"(\\d+)\"");
    private static final int WAKE = WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WAKE);
        applyBrightness(Scheduler.prefs(this).getInt("bright", 60));
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setBackgroundColor(0xFF000000);
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        loadApp();
        final View dv = getWindow().getDecorView();
        dv.setOnSystemUiVisibilityChangeListener(new View.OnSystemUiVisibilityChangeListener() {
            @Override public void onSystemUiVisibilityChange(int v) { dv.postDelayed(new Runnable() { public void run() { hideBars(); } }, 1500); }
        });
    }

    /* ---------- OTA: use a downloaded newer index.html if present, else the one inside the APK ---------- */
    private File otaFile() { return new File(getFilesDir(), "ota.html"); }
    private static int ver(String t) {
        if (t == null) return 0;
        Matcher m = VER.matcher(t);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }
    private static String readAll(InputStream in, int max) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) > 0) { o.write(buf, 0, n); if (o.size() > max) throw new Exception("too big"); }
        in.close();
        return o.toString("UTF-8");
    }
    private void loadApp() {
        alive = false; usingOta = false;
        int assetVer = 0;
        try { assetVer = ver(readAll(getAssets().open("index.html"), 3000000)); } catch (Exception e) { }
        curVer = assetVer;
        File f = otaFile();
        if (f.exists()) {
            try {
                int v = ver(readAll(new FileInputStream(f), 3000000));
                if (v > assetVer) { usingOta = true; curVer = v; } else f.delete();
            } catch (Exception e) { f.delete(); }
        }
        if (usingOta) {
            web.loadUrl("file://" + f.getAbsolutePath());
            handler.postDelayed(new Runnable() { public void run() {
                if (usingOta && !alive) { otaFile().delete(); loadApp(); }   // broken update: fall back automatically
            } }, 15000);
        } else web.loadUrl(ASSET_URL);
    }
    private void js(final String code) {
        runOnUiThread(new Runnable() { public void run() { web.evaluateJavascript(code, null); } });
    }
    private void checkUpdate() {
        final String u = Scheduler.prefs(this).getString("uurl", "");
        if (!u.startsWith("https://")) { js("window.hubUpdate&&hubUpdate('err','Set an https update link first')"); return; }
        Scheduler.prefs(this).edit().putLong("lastCheck", System.currentTimeMillis()).apply();
        new Thread(new Runnable() { public void run() {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(u + (u.indexOf('?') < 0 ? "?t=" : "&t=") + System.currentTimeMillis()).openConnection();
                c.setConnectTimeout(10000); c.setReadTimeout(20000);
                if (c.getResponseCode() != 200) throw new Exception("http");
                String t = readAll(c.getInputStream(), 3000000);
                int v = ver(t);
                if (t.indexOf("<html") >= 0 && v > curVer) {
                    File tmp = new File(getFilesDir(), "ota.tmp");
                    FileOutputStream o = new FileOutputStream(tmp);
                    o.write(t.getBytes("UTF-8")); o.close();
                    tmp.renameTo(otaFile());
                    js("window.hubUpdate&&hubUpdate('ready','" + v + "')");
                } else js("window.hubUpdate&&hubUpdate('none','" + curVer + "')");
            } catch (Exception e) { js("window.hubUpdate&&hubUpdate('err','Could not reach the link')"); }
        } }).start();
    }

    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }
    private void applyBrightness(int pct) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = Math.max(0.05f, pct / 100f);
        getWindow().setAttributes(lp);
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        getWindow().addFlags(WAKE);
    }
    @Override protected void onResume() {
        super.onResume(); web.onResume(); Scheduler.apply(this);   // re-arm the daily alarms every time the app comes up
        long last = Scheduler.prefs(this).getLong("lastCheck", 0);
        if (System.currentTimeMillis() - last > 6 * 3600000L) handler.postDelayed(new Runnable() { public void run() { checkUpdate(); } }, 20000);
    }
    @Override protected void onPause() { web.onPause(); super.onPause(); }
    @Override protected void onDestroy() { if (server != null) server.shutdown(); super.onDestroy(); }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) hideBars(); }
    @Override public void onBackPressed() { /* kiosk: ignore back */ }

    /** Functions the web page can call as window.Android.xxx() */
    public class Bridge {
        @JavascriptInterface public boolean isAdmin() {
            return ((DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE)).isAdminActive(new ComponentName(MainActivity.this, AdminReceiver.class));
        }
        @JavascriptInterface public void enableAdmin() {
            runOnUiThread(new Runnable() { public void run() {
                Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, new ComponentName(MainActivity.this, AdminReceiver.class));
                i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Lets Desk Hub turn the screen off at night.");
                startActivity(i);
            } });
        }
        @JavascriptInterface public void sleep() { WakeReceiver.lock(MainActivity.this); }
        @JavascriptInterface public void sleepFor(int mins) { Scheduler.holdFor(MainActivity.this, mins); WakeReceiver.lock(MainActivity.this); }
        @JavascriptInterface public void sleepHold() { Scheduler.holdForever(MainActivity.this); WakeReceiver.lock(MainActivity.this); }
        /** Returns "percent,charging" e.g. "73,1" */
        @JavascriptInterface public String getBattery() {
            Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b == null) return "100,0";
            int l = b.getIntExtra(BatteryManager.EXTRA_LEVEL, 100), sc = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100), st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            boolean ch = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
            return (l * 100 / sc) + "," + (ch ? 1 : 0);
        }
        @JavascriptInterface public void setSchedule(boolean on, int off, int wake) {
            Scheduler.prefs(MainActivity.this).edit().putBoolean("on", on).putInt("off", off).putInt("wake", wake).apply();
            Scheduler.apply(MainActivity.this);
        }
        @JavascriptInterface public void setBrightness(final int pct) {
            Scheduler.prefs(MainActivity.this).edit().putInt("bright", pct).apply();
            runOnUiThread(new Runnable() { public void run() { applyBrightness(pct); } });
        }
        @JavascriptInterface public void tabletSettings() {
            runOnUiThread(new Runnable() { public void run() { startActivity(new Intent(Settings.ACTION_SETTINGS)); } });
        }
        @JavascriptInterface public void exitApp() { runOnUiThread(new Runnable() { public void run() { finish(); } }); }
        /* ---- night schedule diagnostics ---- */
        @JavascriptInterface public String getLog() { return Scheduler.prefs(MainActivity.this).getString("log", ""); }
        /** "nextSleepMillis,nextWakeMillis" or "0,0" when the schedule is off */
        @JavascriptInterface public String getSchedInfo() {
            return Scheduler.prefs(MainActivity.this).getLong("nextSleep", 0) + "," + Scheduler.prefs(MainActivity.this).getLong("nextWake", 0);
        }
        /* ---- OTA ---- */
        @JavascriptInterface public void alive() { alive = true; }
        @JavascriptInterface public String getUpdateUrl() { return Scheduler.prefs(MainActivity.this).getString("uurl", ""); }
        @JavascriptInterface public void setUpdateUrl(String u) { Scheduler.prefs(MainActivity.this).edit().putString("uurl", u == null ? "" : u.trim()).apply(); }
        @JavascriptInterface public void checkUpdate() { MainActivity.this.checkUpdate(); }
        @JavascriptInterface public void applyUpdate() { runOnUiThread(new Runnable() { public void run() { loadApp(); } }); }
        /* ---- phone link: returns "ip:8080" (or "" if no Wi-Fi) ---- */
        @JavascriptInterface public String phoneLink(boolean on) {
            if (!on) { if (server != null) { server.shutdown(); server = null; } return ""; }
            if (server == null) {
                server = new PhoneServer(new PhoneServer.Sink() {
                    @Override public void add(String type, String enc) { js("window.hubAdd&&hubAdd('" + type + "','" + enc + "')"); }
                });
                server.start();
            }
            int ip = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).getConnectionInfo().getIpAddress();
            if (ip == 0) return "";
            return (ip & 255) + "." + ((ip >> 8) & 255) + "." + ((ip >> 16) & 255) + "." + ((ip >> 24) & 255) + ":8080";
        }
    }
}