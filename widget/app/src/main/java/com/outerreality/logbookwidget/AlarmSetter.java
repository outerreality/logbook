package com.outerreality.logbookwidget;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Keeps the two alarms (Trip Start, Van Time; plus a short-lived test one) and hands them to Android. One Android alarm per
 * slot, replaced each time, so nothing piles up. arm() can be called any time: it puts everything back the way the kept
 * slots say (after a restart, an app update, a clock change, each download).
 */
final class AlarmSetter {
    private AlarmSetter() {}

    static final String TRIP = "trip", VAN = "van", TEST = "test";
    static final String[] SLOTS = { TRIP, VAN, TEST };
    static final String EXTRA = "slot", CHANNEL = "alarms", CHANNEL_MISSED = "missed", CHANNEL_SNOOZED = "snoozed";

    static String title(String slot) { return TRIP.equals(slot) ? "Trip Start" : VAN.equals(slot) ? "Van Time" : "Test Alarm"; }

    static synchronized AlarmLogic.Slot load(Context c, String slot) {
        AlarmLogic.Slot s = new AlarmLogic.Slot();
        try {
            JSONObject j = new JSONObject(Api.prefs(c).getString("alarm_" + slot, "{}"));
            s.id = j.optString("id"); s.sub = j.optString("sub");
            s.at = j.optLong("at"); s.dep = j.optLong("dep"); s.snooze = j.optLong("snooze"); s.auto = j.optInt("auto");
            s.off = j.optBoolean("off"); s.done = j.optBoolean("done");
        } catch (Exception e) { /* nothing kept */ }
        return s;
    }

    static synchronized void save(Context c, String slot, AlarmLogic.Slot s) {
        JSONObject j = new JSONObject();
        try {
            j.put("id", s.id).put("sub", s.sub).put("at", s.at).put("dep", s.dep).put("snooze", s.snooze).put("auto", s.auto)
                .put("off", s.off).put("done", s.done);
        } catch (Exception e) { return; }
        Api.prefs(c).edit().putString("alarm_" + slot, j.toString()).commit();
    }

    /** Keeps it and sets it. */
    static synchronized void set(Context c, String slot, AlarmLogic.Slot s) { save(c, slot, s); arm(c); }

    private static PendingIntent fire(Context c, String slot) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(AlarmReceiver.RING).setData(Uri.parse("alarm:" + slot))
            .putExtra(EXTRA, slot).addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        return PendingIntent.getBroadcast(c, 30, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static synchronized void arm(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        long now = System.currentTimeMillis();
        for (String slot : SLOTS) {
            AlarmLogic.Slot s = load(c, slot);
            boolean ringing = slot.equals(Ringer.slot());
            snoozed(c, slot, s, !ringing && snoozing(s, now));
            if (ringing) continue;                                    // it's ringing right now
            long at = AlarmLogic.rings(s);
            PendingIntent p = fire(c, slot);
            if (at <= 0) { am.cancel(p); continue; }
            if (at < now - AlarmLogic.LATE) {                          // the phone was off for it
                am.cancel(p);
                s.done = true; s.snooze = 0; save(c, slot, s);
                missed(c, slot, s);
                continue;
            }
            try {
                if (at > now + AlarmLogic.FAR) {                       // days ahead: wakes a day before and sets it properly then
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at - AlarmLogic.FAR, p);
                } else {
                    PendingIntent show = PendingIntent.getActivity(c, 31, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                    am.setAlarmClock(new AlarmManager.AlarmClockInfo(Math.max(at, now + 500), show), p);
                }
            } catch (SecurityException e) {                            // exact alarms switched off for the app: the closest Android allows
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, Math.max(at, now + 500), p);
            }
        }
    }

    /** The trip part of the kept summary (called after each download, and once an alarm is over). */
    static synchronized void fromData(Context c) {
        try {
            JSONObject o = new JSONObject(Api.prefs(c).getString(Api.K_DATA, "{}"));
            if (!o.has("trip")) return;                                // the logbook didn't say
            JSONObject t = o.optJSONObject("trip");
            AlarmLogic.Slot n = null;
            if (t != null) {
                n = new AlarmLogic.Slot();
                n.id = t.optString("id"); n.at = t.optLong("at"); n.dep = t.optLong("dep"); n.sub = t.optString("sub");
                JSONObject m = customs(c).optJSONObject(n.id);         // my own time for this trip: the same gap before the departure
                if (m != null && m.optInt("b") > 0) n.at = n.dep - m.optInt("b") * AlarmLogic.MIN;
            }
            if (TRIP.equals(Ringer.slot())) return;
            AlarmLogic.Slot k = AlarmLogic.trip(load(c, TRIP), n, System.currentTimeMillis());
            if (n != null && n.id.equals(k.id)) { JSONObject m = customs(c).optJSONObject(n.id); k.off = m != null && m.optBoolean("off"); }
            save(c, TRIP, k);
        } catch (Exception e) { /* keeps what's set */ }
        arm(c);
    }

    /** What I chose for single trips: {id: {b: minutes before the departure (0 = the usual), off, dep}}. */
    private static JSONObject customs(Context c) {
        try { return new JSONObject(Api.prefs(c).getString("trip_mine", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    static synchronized void custom(Context c, String id, int b, boolean off, long dep) {
        JSONObject all = customs(c), keep = new JSONObject();
        try {
            for (java.util.Iterator<String> i = all.keys(); i.hasNext(); ) {
                String k = i.next();
                JSONObject o = all.optJSONObject(k);
                if (o != null && o.optLong("dep") > System.currentTimeMillis() - 2 * AlarmLogic.FAR) keep.put(k, o);
            }
            keep.put(id, new JSONObject().put("b", b).put("off", off).put("dep", dep));
        } catch (Exception e) { return; }
        Api.prefs(c).edit().putString("trip_mine", keep.toString()).commit();
    }

    /** Off / on from the widget app: the time stays. */
    static synchronized void tripOff(Context c, AlarmLogic.Slot s) {
        JSONObject m = customs(c).optJSONObject(s.id);
        custom(c, s.id, m == null ? 0 : m.optInt("b"), s.off, s.dep);
        set(c, TRIP, s);
    }

    /** The logbook app's Alarm row. */
    static synchronized void tripMine(Context c, AlarmLogic.Slot t, int b, boolean off) {
        custom(c, t.id, b, off, t.dep);
        if (TRIP.equals(Ringer.slot())) return;                       // (it's ringing: Snooze or Stop first)
        set(c, TRIP, AlarmLogic.mine(load(c, TRIP), t, off, System.currentTimeMillis()));
    }

    static synchronized void stop(Context c, String slot) {
        AlarmLogic.Slot s = load(c, slot);
        s.done = true; s.snooze = 0; s.auto = 0;
        save(c, slot, s);
        if (Ringer.slot() == null || slot.equals(Ringer.slot())) Ringer.end(c);   // (turning off a snooze doesn't silence the other alarm)
        fromData(c);
        arm(c);
    }

    static synchronized void snooze(Context c, String slot, boolean byItself) {
        AlarmLogic.Slot s = load(c, slot);
        s.auto = byItself ? s.auto + 1 : 0;
        if (s.auto > 3) { missed(c, slot, s); stop(c, slot); return; }   // rang 10 minutes four times and nobody came
        s.snooze = System.currentTimeMillis() + AlarmLogic.SNOOZE;
        save(c, slot, s);
        Ringer.end(c);
        arm(c);
    }

    static boolean snoozing(AlarmLogic.Slot s, long now) { return s.snooze > now && AlarmLogic.rings(s) > 0; }

    /** "Van Time · Snoozed Until 04:25" with Turn Off, silent, for as long as it's snoozed. Swiping it away changes nothing. */
    private static void snoozed(Context c, String slot, AlarmLogic.Slot s, boolean on) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            int id = 60 + java.util.Arrays.asList(SLOTS).indexOf(slot);
            if (!on) { nm.cancel(id); return; }
            channels(c);
            PendingIntent off = PendingIntent.getBroadcast(c, 34, new Intent(c, AlarmReceiver.class).setAction(AlarmReceiver.OFF)
                .setData(Uri.parse("alarm:" + slot)).putExtra(EXTRA, slot).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            nm.notify(id, new android.app.Notification.Builder(c, CHANNEL_SNOOZED)
                .setSmallIcon(R.drawable.plane).setContentTitle(title(slot) + " \u00B7 Snoozed Until " + hm(s.snooze)).setContentText(s.sub)
                .setVisibility(android.app.Notification.VISIBILITY_PUBLIC).setCategory(android.app.Notification.CATEGORY_ALARM)
                .setOnlyAlertOnce(true).setShowWhen(false).setTimeoutAfter(Math.max(1000, s.snooze - System.currentTimeMillis()))
                .setContentIntent(PendingIntent.getActivity(c, 31, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .addAction(new android.app.Notification.Action.Builder(null, "Turn Off", off).build())
                .build());
        } catch (Exception e) { /* notifications off: the app's Alarms card still shows it */ }
    }

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel a = new NotificationChannel(CHANNEL, "Alarms", NotificationManager.IMPORTANCE_HIGH);
        a.setSound(null, null);                                       // the alarm sound is played by the app itself
        a.enableVibration(false);
        a.setLockscreenVisibility(android.app.Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(a);
        NotificationChannel z = new NotificationChannel(CHANNEL_SNOOZED, "Snoozed Alarms", NotificationManager.IMPORTANCE_DEFAULT);
        z.setSound(null, null);                                       // silent, but still on the lock screen
        z.enableVibration(false);
        z.setLockscreenVisibility(android.app.Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(z);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL_MISSED, "Missed Alarms", NotificationManager.IMPORTANCE_HIGH));
    }

    private static void missed(Context c, String slot, AlarmLogic.Slot s) {
        try {
            channels(c);
            c.getSystemService(NotificationManager.class).notify(50, new android.app.Notification.Builder(c, CHANNEL_MISSED)
                .setSmallIcon(R.drawable.plane).setContentTitle("Missed Alarm: " + title(slot) + " " + hm(s.at)).setContentText(s.sub).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 31, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .build());
        } catch (Exception e) { /* notifications off */ }
    }

    static String hm(long ms) { return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(ms)); }
}
