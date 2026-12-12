package com.deskhub;
import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;

public class MainActivity extends Activity {
    private WebView web;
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
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setBackgroundColor(0xFF000000);
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
        final View dv = getWindow().getDecorView();
        dv.setOnSystemUiVisibilityChangeListener(new View.OnSystemUiVisibilityChangeListener() {
            @Override public void onSystemUiVisibilityChange(int v) { dv.postDelayed(new Runnable() { public void run() { hideBars(); } }, 1500); }
        });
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
    @Override protected void onResume() { super.onResume(); web.onResume(); }
    @Override protected void onPause() { web.onPause(); super.onPause(); }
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
    }
}
