package com.deskhub;
import android.app.admin.DevicePolicyManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

/** Handles: charger plugged/unplugged, boot, scheduled sleep, scheduled wake, timed-off wake. */
public class WakeReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (Scheduler.SLEEP.equals(a)) { lock(c); Scheduler.apply(c); return; }
        if (Scheduler.WAKE.equals(a)) {
            Scheduler.apply(c);
            if (Scheduler.held(c)) return;           // manual "off for days" is still active
        } else {                                      // timed wake, charger, or boot: always wake
            Scheduler.clearHold(c);
            Scheduler.apply(c);
        }
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock w = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "deskhub:wake");
        w.acquire(8000);
        Intent s = new Intent(c, MainActivity.class);
        s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        c.startActivity(s);
    }
    static void lock(Context c) {
        DevicePolicyManager d = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (d.isAdminActive(new ComponentName(c, AdminReceiver.class))) d.lockNow();
    }
}
