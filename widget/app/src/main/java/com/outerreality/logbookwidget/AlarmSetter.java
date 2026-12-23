package com.outerreality.logbookwidget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.AlarmClock;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Asks the phone's Clock app to set an alarm, without opening it. TEST VERSION (Dec 23): two buttons in the app find out
 * whether this phone allows it with the app open, and by itself with the phone locked ("Display Over Other Apps" is what
 * lets it run then). Whether the Clock really took it is read back from the phone's own "next alarm".
 */
final class AlarmSetter {
    private AlarmSetter() {}

    static final String ACTION_TEST = "com.outerreality.logbookwidget.ALARM_TEST";
    static final long WAIT = 60000, AHEAD = 3 * 60000;          // locked test: asks 1 min after the tap, for 3 min after that
    private static final String K_MODE = "alMode", K_DUE = "alDue", K_SENT = "alSent", K_FOR = "alFor", K_ERR = "alErr", K_OK = "alOk";

    /** Whole minutes only: an alarm has no seconds. */
    static long minute(long ms) { return ms / 60000 * 60000; }

    /** Hands the alarm to the Clock app. "" = handed over (not yet known whether it was taken), else what went wrong. */
    static String set(Context c, long at, String label) {
        Calendar k = Calendar.getInstance();                       // the phone's own time zone, like the Clock app
        k.setTimeInMillis(at);
        Intent i = new Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, k.get(Calendar.HOUR_OF_DAY))
            .putExtra(AlarmClock.EXTRA_MINUTES, k.get(Calendar.MINUTE))
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try { c.startActivity(i); return ""; }
        catch (Exception e) { return e.getClass().getSimpleName(); }
    }

    /** Is the phone's next alarm the one asked for? */
    static boolean taken(Context c, long at) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        AlarmManager.AlarmClockInfo n = am == null ? null : am.getNextAlarmClock();
        return n != null && minute(n.getTriggerTime()) == minute(at);
    }

    static void testNow(Context c) {
        clear(c, "open", 0);
        send(c, "Test: App Open");
    }

    static void testLocked(Context c) {
        long due = System.currentTimeMillis() + WAIT;
        clear(c, "locked", due);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, PendingIntent.getBroadcast(c, 21,
            new Intent(c, Ticker.class).setAction(ACTION_TEST).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    }

    private static void clear(Context c, String mode, long due) {
        Api.prefs(c).edit().putString(K_MODE, mode).putLong(K_DUE, due).putLong(K_SENT, 0).putLong(K_FOR, 0).putString(K_ERR, "").putBoolean(K_OK, false).commit();
    }

    /** From the button, or from the locked test's own timer. */
    static void send(Context c, String label) {
        long now = System.currentTimeMillis(), at = minute(now + AHEAD);
        String err = set(c, at, label);
        Api.prefs(c).edit().putLong(K_SENT, now).putLong(K_FOR, at).putString(K_ERR, err).commit();
    }

    /** Looks whether the Clock took it, and keeps the answer (the alarm is gone from "next" once it has rung). */
    static void check(Context c) {
        SharedPreferences p = Api.prefs(c);
        long at = p.getLong(K_FOR, 0);
        if (at != 0 && !p.getBoolean(K_OK, false) && taken(c, at)) p.edit().putBoolean(K_OK, true).commit();
    }

    /** The result line under the buttons; "" = nothing tried yet. */
    static String result(Context c) {
        SharedPreferences p = Api.prefs(c);
        String mode = p.getString(K_MODE, "");
        if (mode.isEmpty()) return "";
        String name = mode.equals("open") ? "App Open" : "Phone Locked";
        long sent = p.getLong(K_SENT, 0), due = p.getLong(K_DUE, 0), now = System.currentTimeMillis();
        if (sent == 0) return name + (now < due + 30000 ? ": Lock The Phone Now, Alarm Due " + hm(minute(due + AHEAD)) : ": Didn\u2019t Run");
        String err = p.getString(K_ERR, ""), at = hm(p.getLong(K_FOR, 0));
        if (!err.isEmpty()) return name + ": Failed (" + err + ")";
        if (p.getBoolean(K_OK, false)) return name + ": Alarm Set For " + at;
        return name + (now < sent + 15000 ? ": Checking\u2026" : ": Asked For " + at + ", Not Confirmed");
    }

    private static String hm(long ms) { return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(ms)); }
}
