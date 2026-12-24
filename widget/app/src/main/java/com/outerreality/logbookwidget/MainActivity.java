package com.outerreality.logbookwidget;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The widget's app: connects it (the setup link's Connect button opens this with the key), shows how it's doing, and
 * leads to Gate Codes.
 */
public class MainActivity extends Activity {
    private TextView status, statusHelp, updated, next;
    private TextView tripSub, tripAt, testSub, testAt;
    private LinearLayout testRow, vanRows;
    private Button notes, test;
    private Button addWidget, background, refresh, overlay;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFitsSystemWindows(true);
        LinearLayout col = Ui.column(this);
        int p = Ui.dp(this, 20);
        col.setPadding(p, p, p, p);
        sv.addView(col);

        col.addView(Ui.text(this, "Logbook Widget", 24, Ui.TEXT, true));

        LinearLayout card = Ui.column(this);
        card.setBackground(Ui.box(this, Ui.SURFACE, Ui.LINE, 12));
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 14));
        LinearLayout.LayoutParams lp = Ui.fill();
        lp.topMargin = Ui.dp(this, 16);
        col.addView(card, lp);
        card.addView(Ui.label(this, "Status"));
        status = Ui.text(this, "", 17, Ui.TEXT, true);
        card.addView(status);
        statusHelp = Ui.text(this, "", 13.5f, Ui.MUTED, false);
        statusHelp.setPadding(0, Ui.dp(this, 4), 0, 0);
        card.addView(statusHelp);
        card.addView(Ui.label(this, "Last Update"));
        updated = Ui.text(this, "", 17, Ui.TEXT, false);
        card.addView(updated);
        card.addView(Ui.label(this, "Next Flight"));
        next = Ui.text(this, "", 17, Ui.TEXT, false);
        card.addView(next);

        // Dec 23: the alarms: Trip Start, then every van time entered in the logbook app (tap one = off / on)
        LinearLayout al = Ui.column(this);
        al.setBackground(Ui.box(this, Ui.SURFACE, Ui.LINE, 12));
        al.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 6));
        LinearLayout.LayoutParams ap = Ui.fill();
        ap.topMargin = Ui.dp(this, 10);
        col.addView(al, ap);
        al.addView(Ui.label(this, "Alarms"));
        tripSub = Ui.text(this, "", 13.5f, Ui.MUTED, false); tripAt = Ui.text(this, "", 21, Ui.TEXT, true);
        LinearLayout tripRow = alarmRow(AlarmSetter.TRIP, tripSub, tripAt);
        al.addView(tripRow, Ui.fill());
        vanRows = Ui.column(this);
        al.addView(vanRows, Ui.fill());
        testSub = Ui.text(this, "", 13.5f, Ui.MUTED, false); testAt = Ui.text(this, "", 21, Ui.TEXT, true);
        testRow = alarmRow(AlarmSetter.TEST, testSub, testAt);     // only while one is waiting or snoozed
        al.addView(testRow, Ui.fill());
        testRow.setOnClickListener(v -> { AlarmSetter.stop(this, AlarmSetter.TEST); showAlarms(); });
        tripRow.setOnClickListener(v -> {
            if (endSnooze(AlarmSetter.TRIP)) return;
            AlarmLogic.Slot s = AlarmSetter.load(this, AlarmSetter.TRIP);
            if (s.at <= System.currentTimeMillis() || s.done) return;
            s.off = !s.off;
            AlarmSetter.tripOff(this, s);
            showAlarms();
        });
        notes = Ui.button(this, "Let Alarms Show On The Screen", false);
        notes.setOnClickListener(v -> askNotes());
        col.addView(notes, spaced());
        test = Ui.button(this, "Test Alarm", false);
        test.setOnClickListener(v -> {
            long at = System.currentTimeMillis() + 60000;
            AlarmSetter.set(this, AlarmSetter.TEST, AlarmLogic.van(at, "This Is Only A Test"));
            showAlarms();
            test.setText("Rings In 1 Minute \u00B7 Turn The Screen Off");
            ui.postDelayed(() -> test.setText("Test Alarm"), 60000);
        });
        col.addView(test, spaced());

        addWidget = Ui.button(this, "Add The Widget To Your Home Screen", true);
        addWidget.setOnClickListener(v -> pinWidget());
        col.addView(addWidget, spaced());
        Button codes = Ui.button(this, "Gate Codes", false);
        codes.setOnClickListener(v -> startActivity(new Intent(this, CodesActivity.class)));
        col.addView(codes, spaced());
        refresh = Ui.button(this, "Refresh Now", false);
        refresh.setOnClickListener(v -> refreshNow());
        col.addView(refresh, spaced());
        background = Ui.button(this, "Let It Refresh In The Background", false);
        background.setOnClickListener(v -> askBackground());
        col.addView(background, spaced());

        overlay = Ui.button(this, "Let Alarms And Gate Codes Open Over The Home Screen", false);
        overlay.setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); }
        });
        col.addView(overlay, spaced());
        String ver = "";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { /* not shown */ }
        TextView version = Ui.text(this, "Version " + ver, 13.5f, Ui.MUTED, false);
        version.setPadding(0, Ui.dp(this, 16), 0, 0);
        col.addView(version);
        setContentView(sv);
        handleSetup(getIntent());
    }

    private LinearLayout alarmRow(String slot, TextView sub, TextView at) {
        LinearLayout r = Ui.row(this), l = Ui.column(this);
        r.setPadding(0, Ui.dp(this, 11), 0, Ui.dp(this, 11));
        l.addView(Ui.text(this, AlarmSetter.title(slot), 17, Ui.TEXT, true));
        sub.setPadding(0, Ui.dp(this, 2), 0, 0);
        l.addView(sub);
        r.addView(l, Ui.weight());
        r.addView(at, Ui.wrap());
        return r;
    }

    /** One row per van alarm, the next one first; a single "None Set" row when there are none. */
    private void showVans() {
        vanRows.removeAllViews();
        AlarmLogic.Slot cur = AlarmSetter.load(this, AlarmSetter.VAN);
        boolean live = AlarmSetter.snoozing(cur, System.currentTimeMillis());
        java.util.ArrayList<AlarmLogic.Slot> rows = new java.util.ArrayList<>();
        if (live) rows.add(cur);
        for (AlarmLogic.Slot s : AlarmSetter.vans(this)) if (!s.gone && !(live && s.id.equals(cur.id) && s.at == cur.at)) rows.add(s);
        if (rows.isEmpty()) rows.add(new AlarmLogic.Slot());
        for (AlarmLogic.Slot s : rows) {
            View line = new View(this);
            line.setBackgroundColor(Ui.LINE);
            vanRows.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
            TextView sub = Ui.text(this, "", 13.5f, Ui.MUTED, false), at = Ui.text(this, "", 21, Ui.TEXT, true);
            LinearLayout r = alarmRow(AlarmSetter.VAN, sub, at);
            showAlarm(s, sub, at);
            r.setOnClickListener(v -> {
                if (s.snooze > 0) { endSnooze(AlarmSetter.VAN); return; }
                if (s.at <= System.currentTimeMillis()) return;
                AlarmSetter.vanToggle(this, s.id);
                showAlarms();
            });
            vanRows.addView(r, Ui.fill());
        }
    }

    /** A snoozed alarm: a tap turns it off for good. */
    private boolean endSnooze(String slot) {
        if (!AlarmSetter.snoozing(AlarmSetter.load(this, slot), System.currentTimeMillis())) return false;
        AlarmSetter.stop(this, slot);
        showAlarms();
        return true;
    }

    private void showAlarms() {
        AlarmLogic.Slot t = AlarmSetter.load(this, AlarmSetter.TRIP);
        showAlarm(t, tripSub, tripAt);
        showVans();
        AlarmLogic.Slot x = AlarmSetter.load(this, AlarmSetter.TEST);
        testRow.setVisibility(AlarmLogic.rings(x) > System.currentTimeMillis() ? View.VISIBLE : View.GONE);
        showAlarm(x, testSub, testAt);
        boolean can = getSystemService(android.app.NotificationManager.class).areNotificationsEnabled();
        notes.setVisibility(can ? View.GONE : View.VISIBLE);
    }

    private void showAlarm(AlarmLogic.Slot s, TextView sub, TextView at) {
        long now = System.currentTimeMillis(), r = s.off ? s.at : AlarmLogic.rings(s);
        if (r <= now) { sub.setText("None Set"); at.setText("\u2014"); at.setTextColor(Ui.MUTED); return; }
        sub.setText(s.sub + (s.off ? " \u00B7 Off" : s.snooze > now ? " \u00B7 Snoozed, Tap To Turn Off" : ""));
        boolean today = AlarmSetter.format(s, "yyyyMMdd", r).equals(AlarmSetter.format(s, "yyyyMMdd", now));   // (a van's: in the hotel's time)
        at.setText(AlarmSetter.format(s, today ? "HH:mm" : r - now < 6 * 86400000L ? "EEE HH:mm" : "MMM d HH:mm", r));
        at.setTextColor(s.off ? Ui.MUTED : Ui.TEXT);
    }

    /** Android 13+: notifications are asked for once; after a no, only the phone's settings can turn them on. */
    private void askNotes() {
        SharedPreferences p = Api.prefs(this);
        if (android.os.Build.VERSION.SDK_INT >= 33 && !p.getBoolean("askedNotes", false)) {
            p.edit().putBoolean("askedNotes", true).apply();
            requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 1);
        } else {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }

    private LinearLayout.LayoutParams spaced() {
        LinearLayout.LayoutParams lp = Ui.fill();
        lp.topMargin = Ui.dp(this, 10);
        return lp;
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleSetup(i);
    }

    @Override
    protected void onResume() {
        super.onResume();
        AlarmSetter.arm(this);
        FlightWidget.update(this);                              // the overlay permission may just have been given
        show();
    }

    /** logbookwidget://setup?w=KEY (from the setup page's Connect button). */
    private void handleSetup(Intent i) {
        Uri u = i == null ? null : i.getData();
        if (u == null || !"logbookwidget".equals(u.getScheme())) return;
        String w = u.getQueryParameter("w");
        if (w == null || !w.matches("[0-9a-fA-F]{20,}")) {
            Toast.makeText(this, "That Setup Link Isn\u2019t Complete", Toast.LENGTH_LONG).show();
            return;
        }
        Api.prefs(this).edit().putString(Api.K_KEY, w).putBoolean(Api.K_AUTH, false).putBoolean(Api.K_FAILED, false)
            .putString(Api.K_ERR, "").apply();
        setIntent(new Intent(this, MainActivity.class));
        Toast.makeText(this, "Widget Connected", Toast.LENGTH_SHORT).show();
        refreshNow();
    }

    private void refreshNow() {
        refresh.setEnabled(false);
        refresh.setText("Refreshing\u2026");
        new Thread(() -> {
            Api.refresh(this);
            FlightWidget.update(this);
            FetchJob.schedule(this, Logic.nextFetchDelay(Api.legs(this), System.currentTimeMillis(), Api.prefs(this).getLong(Api.K_AT, 0),
                Api.prefs(this).getBoolean(Api.K_FAILED, false)));
            ui.post(() -> { refresh.setEnabled(true); refresh.setText("Refresh Now"); show(); });
        }).start();
    }

    private void show() {
        showAlarms();
        SharedPreferences p = Api.prefs(this);
        boolean connected = Api.connected(this);
        if (connected) {
            status.setText("Connected");
            status.setTextColor(Ui.OK);
            statusHelp.setVisibility(View.GONE);
        } else {
            status.setText(Api.key(this).isEmpty() ? "Not Connected" : "Widget Key Changed");
            status.setTextColor(Ui.WARN);
            statusHelp.setText("On This Phone, Open The Widget Setup Link (Logbook > Set Up Widget Key) And Tap Connect.");
            statusHelp.setVisibility(View.VISIBLE);
        }
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.US), dhm = new SimpleDateFormat("EEE HH:mm", Locale.US);
        long at = p.getLong(Api.K_AT, 0);
        String err = p.getBoolean(Api.K_FAILED, false) ? p.getString(Api.K_ERR, "") : "";
        updated.setText(at == 0 ? "\u2014" : (isToday(at) ? hm : dhm).format(new Date(at)) + (err.isEmpty() ? "" : " \u00B7 Last Try Failed"));

        long now = System.currentTimeMillis();
        List<Logic.Leg> legs = Api.legs(this);
        Logic.Leg n = Logic.next(legs, now);
        if (n == null) next.setText(connected ? "None In The Next 36 Hours" : "\u2014");
        else if (now >= n.showAt) next.setText(n.flt + " " + n.from + " \u00B7 Showing Now");
        else next.setText(n.flt + " " + n.from + " \u00B7 Shows " + (isToday(n.showAt) ? "At " + hm.format(new Date(n.showAt))
                                                                                    : dhm.format(new Date(n.showAt))));

        int[] ids = AppWidgetManager.getInstance(this).getAppWidgetIds(new ComponentName(this, FlightWidget.class));
        addWidget.setVisibility(ids != null && ids.length > 0 ? View.GONE : View.VISIBLE);
        PowerManager pm = getSystemService(PowerManager.class);
        background.setVisibility(pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName()) ? View.VISIBLE : View.GONE);
        overlay.setVisibility(GateOverlay.allowed(this) ? View.GONE : View.VISIBLE);
        refresh.setVisibility(connected ? View.VISIBLE : View.GONE);
    }

    private static boolean isToday(long ms) {
        SimpleDateFormat d = new SimpleDateFormat("yyyyMMdd", Locale.US);
        return d.format(new Date(ms)).equals(d.format(new Date()));
    }

    private void pinWidget() {
        AppWidgetManager m = getSystemService(AppWidgetManager.class);
        if (m != null && m.isRequestPinAppWidgetSupported()) {
            m.requestPinAppWidget(new ComponentName(this, FlightWidget.class), null, null);
        } else {
            Toast.makeText(this, "Long-Press Your Home Screen, Tap Widgets, Then Logbook Widget", Toast.LENGTH_LONG).show();
        }
    }

    private void askBackground() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
    }
}
