package com.deskhub;
import android.app.KeyguardManager;
import android.app.admin.DevicePolicyManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

/** Handles: charger plugged/unplugged, boot, scheduled sleep, scheduled wake, timed-off wake. */
public class WakeReceiver extends BroadcastReceiver {
    private static KeyguardManager.KeyguardLock keyguard;

    @Override public void onReceive(final Context c, Intent i) {
        String a = i.getAction();
        Scheduler.log(c, "event " + (a == null ? "?" : a.replace("com.deskhub.", "").replace("android.intent.action.", "")));
        if (Scheduler.SLEEP.equals(a)) { boolean ok = lock(c); Scheduler.apply(c); Scheduler.log(c, ok ? "screen turned off" : "could not turn off: permission missing"); return; }
        if (Scheduler.WAKE.equals(a)) {
            Scheduler.apply(c);
            if (Scheduler.held(c)) { Scheduler.log(c, "wake skipped: manual off is active"); return; }
        } else {                                      // timed wake, charger, or boot: always wake
            Scheduler.clearHold(c);
            Scheduler.apply(c);
        }
        wake(c);
    }

    /** Turns the screen on, removes the lock screen and brings the app to the front (with one retry). */
    static void wake(final Context c) {
        try {
            if (keyguard == null) keyguard = ((KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE)).newKeyguardLock("deskhub");
            keyguard.disableKeyguard();
        } catch (Exception e) { Scheduler.log(c, "keyguard: " + e.getClass().getSimpleName()); }
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            PowerManager.WakeLock w = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "deskhub:wake");
            w.acquire(30000);
        } catch (Exception e) { Scheduler.log(c, "wakelock: " + e.getClass().getSimpleName()); }
        start(c);
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() { public void run() { start(c); } }, 2500);
        Scheduler.log(c, "screen turned on");
    }
    static void start(Context c) {
        Intent s = new Intent(c, MainActivity.class);
        s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        c.startActivity(s);
    }
    static boolean lock(Context c) {
        DevicePolicyManager d = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (d.isAdminActive(new ComponentName(c, AdminReceiver.class))) { d.lockNow(); return true; }
        return false;
    }
}