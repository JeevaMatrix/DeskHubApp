package com.deskhub;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import java.util.Calendar;

/** Daily screen-off / screen-on alarms plus "off for N hours/days" holds. Alarms cost no battery between firings. */
public class Scheduler {
    static final String SLEEP = "com.deskhub.SLEEP", WAKE = "com.deskhub.WAKE", WAKE_HOLD = "com.deskhub.WAKE_HOLD";
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("hub", 0); }
    static long next(int minOfDay) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, minOfDay / 60); c.set(Calendar.MINUTE, minOfDay % 60);
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis() + 1000) c.add(Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }
    static PendingIntent pi(Context c, String action, int code) {
        return PendingIntent.getBroadcast(c, code, new Intent(c, WakeReceiver.class).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT);
    }
    static void set(Context c, long t, PendingIntent p) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p);
        else am.setExact(AlarmManager.RTC_WAKEUP, t, p);
    }
    /** (Re)creates the next daily alarms from saved settings. */
    static void apply(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        SharedPreferences s = prefs(c);
        am.cancel(pi(c, SLEEP, 1)); am.cancel(pi(c, WAKE, 2));
        if (!s.getBoolean("on", false)) return;
        set(c, next(s.getInt("off", 1380)), pi(c, SLEEP, 1));
        set(c, next(s.getInt("wake", 420)), pi(c, WAKE, 2));
    }
    /** True while a manual "off for ..." or "off until I turn it on" is active. */
    static boolean held(Context c) { return prefs(c).getLong("hold", 0) > System.currentTimeMillis(); }
    static void clearHold(Context c) { prefs(c).edit().putLong("hold", 0).apply(); }
    /** Stay off for N minutes, then wake automatically (daily schedule is ignored meanwhile). */
    static void holdFor(Context c, int mins) {
        long t = System.currentTimeMillis() + mins * 60000L;
        prefs(c).edit().putLong("hold", t).apply();
        set(c, t, pi(c, WAKE_HOLD, 3));
    }
    /** Stay off until the charger is plugged in or unplugged. */
    static void holdForever(Context c) {
        prefs(c).edit().putLong("hold", Long.MAX_VALUE).apply();
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c, WAKE_HOLD, 3));
    }
}
