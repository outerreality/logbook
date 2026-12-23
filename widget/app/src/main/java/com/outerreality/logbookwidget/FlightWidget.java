package com.outerreality.logbookwidget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.util.List;

/**
 * The Home Screen widget. Blank (fully see-through) except from 4 hours before your next flight until it blocks out, and
 * around an arrival (not at a maintenance base) with that airport's gate and code. The airport the gate and code are for is
 * light blue in the route.
 * Everything it shows comes from the kept summary, so redrawing never needs the network.
 */
public class FlightWidget extends AppWidgetProvider {
    static final String ACTION_TICK = "com.outerreality.logbookwidget.TICK", ACTION_SWAP = "com.outerreality.logbookwidget.SWAP",
        ACTION_PANEL = "com.outerreality.logbookwidget.PANEL";
    static final int WHITE = 0xFFE8EBF0, MUTED = 0xFFB4BCC8, AMBER = 0xFFF2B636, MAGENTA = 0xFFE070CC, BLUE = 0xFF7FB2FF;

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        update(c);
        if (System.currentTimeMillis() - Api.prefs(c).getLong(Api.K_AT, 0) > 10 * Logic.MIN) FetchJob.schedule(c, 0);
    }

    @Override
    public void onEnabled(Context c) { FetchJob.schedule(c, 0); }

    /** Redraws every copy of the widget and sets the next redraw. */
    static void update(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, FlightWidget.class));
        long now = System.currentTimeMillis();
        List<Logic.Leg> legs = Api.legs(c);
        if (ids != null && ids.length > 0) m.updateAppWidget(ids, views(c, now, width(c, m, ids[0])));
        scheduleRedraw(c, Logic.nextRedraw(legs, now, Api.prefs(c).getLong(Api.K_AT, 0)));
        FetchJob.ensure(c);
    }

    static RemoteViews views(Context c, long now, float width) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        if (!Api.connected(c)) {
            v.setViewVisibility(R.id.content, View.GONE);
            v.setViewVisibility(R.id.setup, View.VISIBLE);
            v.setTextViewText(R.id.setup, Api.key(c).isEmpty() ? "Tap To Connect The Widget" : "Widget Key Changed: Tap To Reconnect");
            v.setOnClickPendingIntent(R.id.root, activity(c, 10, new Intent(c, MainActivity.class)));
            return v;
        }
        v.setViewVisibility(R.id.setup, View.GONE);
        List<Logic.Item> items = Api.items(c, now);
        if (items.isEmpty()) {                                   // nothing to show: the widget is invisible
            v.setViewVisibility(R.id.content, View.GONE);
            return v;
        }
        v.setViewVisibility(R.id.content, View.VISIBLE);
        Logic.Item it = items.get(0);
        Logic.Leg s = it.leg;
        Logic.Code pick = Api.pick(c, it), code = pick != null ? pick : it.auto();
        boolean many = it.codes().size() > 1;
        v.setTextViewText(R.id.flt, s.flt);
        v.setTextColor(R.id.from, it.arr ? MUTED : BLUE);
        v.setTextColor(R.id.to, it.arr ? BLUE : MUTED);
        v.setTextViewText(R.id.from, s.from);
        v.setTextViewText(R.id.to, s.to);
        v.setViewVisibility(R.id.to, s.to.isEmpty() ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.plane, s.to.isEmpty() ? View.GONE : View.VISIBLE);
        v.setTextViewText(R.id.countdown, it.arr ? Logic.arrStatus(s, now) : Logic.countdown(s, now));
        String gate = Logic.gateLabel(it, pick);
        if (gate.isEmpty()) {
            v.setViewVisibility(R.id.gate, View.GONE);
        } else {
            v.setViewVisibility(R.id.gate, View.VISIBLE);
            v.setTextViewText(R.id.gate, gate);
            v.setInt(R.id.gate, "setBackgroundResource", it.gchg() ? R.drawable.gate_box_amber : R.drawable.gate_box);
            v.setTextColor(R.id.gate, it.gchg() ? AMBER : WHITE);
            v.setTextViewCompoundDrawablesRelative(R.id.gate, 0, 0, many ? R.drawable.chevron_down : 0, 0);
        }
        String t = it.arr ? "" : Logic.shownTime(s);
        v.setViewVisibility(R.id.time, t.isEmpty() ? View.GONE : View.VISIBLE);
        v.setTextViewText(R.id.time, t);
        v.setTextColor(R.id.time, s.late > 0 ? AMBER : WHITE);
        v.setViewVisibility(R.id.codeBox, it.codeRow() ? View.VISIBLE : View.GONE);   // airport not on the list (Kona): no Code
        v.setTextViewText(R.id.code, code.code.isEmpty() ? "\u2014" : code.code);
        v.setTextColor(R.id.code, code.code.isEmpty() ? MUTED : WHITE);
        v.setViewVisibility(R.id.altBox, it.arr ? View.GONE : View.VISIBLE);   // already landed: no altimeter
        // the code is never cut off: when the line is too long, the "Code" label goes, then the altimeter, then the time
        int drop = fit(c, width, gate, many, t, code.code, it.codeRow(), it.arr ? "" : s.alt.isEmpty() ? "\u2014" : s.alt, items.size() > 1);
        if (drop >= 1) v.setViewVisibility(R.id.codeLabel, View.GONE); else v.setViewVisibility(R.id.codeLabel, View.VISIBLE);
        if (drop >= 2) v.setViewVisibility(R.id.altBox, View.GONE);
        if (drop >= 3) v.setViewVisibility(R.id.time, View.GONE);
        v.setTextViewTextSize(R.id.code, TypedValue.COMPLEX_UNIT_SP, drop >= 4 ? 13 : 15);
        v.setTextViewText(R.id.alt, s.alt.isEmpty() ? "\u2014" : s.alt);
        v.setTextColor(R.id.alt, s.alt.isEmpty() ? MUTED : WHITE);

        // tap the widget: the logbook app opens on this flight; tap the code: Gate Codes, this airport ready to change
        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(Api.APP_URL + "#leg=" + Uri.encode(s.key)));
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        v.setOnClickPendingIntent(R.id.root, activity(c, 11, open));
        Intent codes = new Intent(c, CodesActivity.class)
            .putExtra(CodesActivity.EXTRA_AP, it.airport())
            .putExtra(CodesActivity.EXTRA_TERM, code.term)
            .putExtra(CodesActivity.EXTRA_GATES, code.gates)
            .putExtra(CodesActivity.EXTRA_GATE, it.gate())
            .putExtra(CodesActivity.EXTRA_FA_TERM, it.term())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        v.setOnClickPendingIntent(R.id.codeBox, activity(c, 12, codes));

        // tap the gate box: every code at this airport, in a small panel under it (only when there's more than one)
        Intent panel = new Intent(c, GatePanel.class).putExtra(GatePanel.EXTRA_ID, it.id())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        // mutable, so the Home Screen can add where the box is (its source bounds); it only ever opens this app's own panel
        int flags = PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        Intent over = new Intent(c, Ticker.class).setAction(ACTION_PANEL).putExtra(GatePanel.EXTRA_ID, it.id()).addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        v.setOnClickPendingIntent(R.id.gate, !many ? activity(c, 11, open)
            : GateOverlay.allowed(c) ? PendingIntent.getBroadcast(c, 15, over, flags) : PendingIntent.getActivity(c, 13, panel, flags));

        // another flight is waiting: the button swaps to it
        v.setViewVisibility(R.id.swap, items.size() > 1 ? View.VISIBLE : View.GONE);
        v.setTextViewText(R.id.swapText, Logic.place(Logic.items(Api.legs(c), now, Api.prefs(c).getLong(Api.K_AT, 0)), it));
        v.setOnClickPendingIntent(R.id.swap, PendingIntent.getBroadcast(c, 14, new Intent(c, Ticker.class).setAction(ACTION_SWAP).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        return v;
    }

    /** The widget's lines as they are now, for the panel's own screen (GatePanel). */
    static View copy(Context c, android.view.ViewGroup parent) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, FlightWidget.class));
            float w = ids.length > 0 ? width(c, m, ids[0]) : Ui.dp(c, 340);
            View v = views(c, System.currentTimeMillis(), w).apply(c, parent);
            v.setLayoutParams(new android.widget.FrameLayout.LayoutParams(Math.round(w) + Ui.dp(c, 16), android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
            for (int id : new int[] { R.id.root, R.id.gate, R.id.codeBox, R.id.swap }) {
                View x = v.findViewById(id);
                if (x != null) { x.setOnClickListener(null); x.setClickable(false); }
            }
            return v;
        } catch (Exception e) { return null; }
    }

    /** The widget's own width on the Home Screen (px, inside its padding). */
    private static float width(Context c, AppWidgetManager m, int id) {
        int dp = m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        return Ui.dp(c, (dp > 0 ? dp : 340) - 16);
    }

    /** How much of the second line has to go so it fits: 0 nothing, 1 the Code label, 2 the altimeter too, 3 the time too, 4 smaller code. */
    private static int fit(Context c, float width, String gate, boolean many, String time, String code, boolean codeRow, String alt, boolean swap) {
        float room = width - Ui.dp(c, 4) - (swap ? Ui.dp(c, 38) + text(c, "2/2", 12.5f, 0, false) : 0);
        float g = gate.isEmpty() ? 0 : Math.max(Ui.dp(c, 22), text(c, gate, 13, 0, true) + Ui.dp(c, many ? 23 : 8));
        g = (gate.isEmpty() ? 0 : Math.min(g, Ui.dp(c, 84))) + Ui.dp(c, 6);
        float tm = time.isEmpty() ? 0 : text(c, time, 15, 0, true);
        float cd = codeRow ? Ui.dp(c, 16) + text(c, code.isEmpty() ? "\u2014" : code, 15, 0.06f, true) : 0;
        float cl = codeRow ? Ui.dp(c, 4) + text(c, "Code", 11, 0.05f, false) : 0;
        float al = alt.isEmpty() ? 0 : Ui.dp(c, 20) + text(c, "Alt", 11, 0.05f, false) + text(c, alt, 15, 0, true);
        if (g + tm + cd + cl + al <= room) return 0;
        if (g + tm + cd + al <= room) return 1;
        if (g + tm + cd <= room) return 2;
        return g + cd <= room ? 3 : 4;
    }

    private static float text(Context c, String s, float sp, float spacing, boolean bold) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.create("sans-serif-medium", bold ? Typeface.BOLD : Typeface.NORMAL));
        p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, c.getResources().getDisplayMetrics()));
        p.setLetterSpacing(spacing);
        p.setFontFeatureSettings("tnum");
        return p.measureText(s);
    }

    /** The widget was resized: fit the line again. */
    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, android.os.Bundle o) { update(c); }

    static PendingIntent activity(Context c, int req, Intent i) {
        return PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** One alarm at a time: the next countdown change, the flight leaving, or the next flight appearing. */
    static void scheduleRedraw(Context c, long at) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        Intent i = new Intent(c, Ticker.class).setAction(ACTION_TICK);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        if (at <= 0) return;
        long now = System.currentTimeMillis();
        if (at < now + 1000) at = now + 1000;
        if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC, at, pi);
        else am.setWindow(AlarmManager.RTC, at, 60000, pi);
    }
}
