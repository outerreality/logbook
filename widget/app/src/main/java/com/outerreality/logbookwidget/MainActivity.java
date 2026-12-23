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
    private TextView alarmResult;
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

        overlay = Ui.button(this, "Let Gate Codes Open Over The Home Screen", false);
        overlay.setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); }
        });
        col.addView(overlay, spaced());
        // Dec 23: alarm test (will this phone's Clock take an alarm from here?)
        LinearLayout test = Ui.column(this);
        test.setBackground(Ui.box(this, Ui.SURFACE, Ui.LINE, 12));
        test.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 14));
        LinearLayout.LayoutParams tp = Ui.fill();
        tp.topMargin = Ui.dp(this, 16);
        col.addView(test, tp);
        test.addView(Ui.label(this, "Alarm Test"));
        Button now = Ui.button(this, "1. Test With App Open", false);
        now.setOnClickListener(v -> { AlarmSetter.testNow(this); watchAlarm(); });
        test.addView(now, spaced());
        Button locked = Ui.button(this, "2. Test With Phone Locked", false);
        locked.setOnClickListener(v -> { AlarmSetter.testLocked(this); watchAlarm(); });
        test.addView(locked, spaced());
        alarmResult = Ui.text(this, "", 15, Ui.TEXT, false);
        alarmResult.setPadding(0, Ui.dp(this, 12), 0, 0);
        test.addView(alarmResult);
        String ver = "";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { /* not shown */ }
        TextView version = Ui.text(this, "Version " + ver, 13.5f, Ui.MUTED, false);
        version.setPadding(0, Ui.dp(this, 16), 0, 0);
        col.addView(version);
        setContentView(sv);
        handleSetup(getIntent());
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
        FlightWidget.update(this);                              // the overlay permission may just have been given
        show();
        watchAlarm();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(alarmTick);
    }

    private final Runnable alarmTick = this::watchAlarm;

    /** Keeps the alarm test's result line current while this screen is open. */
    private void watchAlarm() {
        ui.removeCallbacks(alarmTick);
        AlarmSetter.check(this);
        String r = AlarmSetter.result(this);
        alarmResult.setText(r);
        alarmResult.setVisibility(r.isEmpty() ? View.GONE : View.VISIBLE);
        alarmResult.setTextColor(r.contains("Alarm Set For") ? Ui.OK : r.contains("Failed") || r.contains("Not Confirmed") || r.contains("Run") ? Ui.WARN : Ui.TEXT);
        if (!r.isEmpty()) ui.postDelayed(alarmTick, 1000);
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
