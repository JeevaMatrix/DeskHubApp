package com.deskhub;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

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
    /** Uses an "alarm clock" alarm: the most reliable kind, never deferred by Doze or battery saving. */
    static void set(Context c, long t, PendingIntent p) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (Build.VERSION.SDK_INT >= 21) {
            PendingIntent show = PendingIntent.getActivity(c, 9, new Intent(c, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT);
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(t, show), p);
        } else am.setExact(AlarmManager.RTC_WAKEUP, t, p);
    }
    /** Keeps the last 8 events so the app can show what really happened overnight. */
    static void log(Context c, String m) {
        SharedPreferences s = prefs(c);
        String old = s.getString("log", "");
        String[] a = old.length() == 0 ? new String[0] : old.split("\n");
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, a.length - 7); i < a.length; i++) b.append(a[i]).append("\n");
        b.append(new SimpleDateFormat("d MMM HH:mm:ss", Locale.US).format(new Date())).append("  ").append(m);
        s.edit().putString("log", b.toString()).apply();
    }
    /** (Re)creates the next daily alarms from saved settings. */
    static void apply(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        SharedPreferences s = prefs(c);
        am.cancel(pi(c, SLEEP, 1)); am.cancel(pi(c, WAKE, 2));
        if (!s.getBoolean("on", false)) { s.edit().putLong("nextSleep", 0).putLong("nextWake", 0).apply(); return; }
        long ts = next(s.getInt("off", 1380)), tw = next(s.getInt("wake", 420));
        set(c, ts, pi(c, SLEEP, 1));
        set(c, tw, pi(c, WAKE, 2));
        s.edit().putLong("nextSleep", ts).putLong("nextWake", tw).apply();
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