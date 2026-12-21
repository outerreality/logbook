package com.outerreality.logbookwidget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;

import java.util.List;

/**
 * The Home Screen widget. Blank (fully see-through) except from 4 hours before your next flight until it blocks out.
 * Everything it shows comes from the kept summary, so redrawing never needs the network.
 */
public class FlightWidget extends AppWidgetProvider {
    static final String ACTION_TICK = "com.outerreality.logbookwidget.TICK";
    static final int WHITE = 0xFFE8EBF0, MUTED = 0xFFB4BCC8, AMBER = 0xFFF2B636, MAGENTA = 0xFFE070CC;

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
        if (ids != null && ids.length > 0) m.updateAppWidget(ids, views(c, legs, now));
        scheduleRedraw(c, Logic.nextRedraw(legs, now));
        FetchJob.ensure(c);
    }

    static RemoteViews views(Context c, List<Logic.Leg> legs, long now) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        if (!Api.connected(c)) {
            v.setViewVisibility(R.id.content, View.GONE);
            v.setViewVisibility(R.id.setup, View.VISIBLE);
            v.setTextViewText(R.id.setup, Api.key(c).isEmpty() ? "Tap To Connect The Widget" : "Widget Key Changed: Tap To Reconnect");
            v.setOnClickPendingIntent(R.id.root, activity(c, 10, new Intent(c, MainActivity.class)));
            return v;
        }
        v.setViewVisibility(R.id.setup, View.GONE);
        Logic.Leg s = Logic.showing(legs, now);
        if (s == null) {                                   // nothing to show: the widget is invisible
            v.setViewVisibility(R.id.content, View.GONE);
            return v;
        }
        v.setViewVisibility(R.id.content, View.VISIBLE);
        v.setTextViewText(R.id.flt, s.flt);
        v.setTextViewText(R.id.from, s.from);
        v.setTextViewText(R.id.to, s.to);
        v.setViewVisibility(R.id.to, s.to.isEmpty() ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.plane, s.to.isEmpty() ? View.GONE : View.VISIBLE);
        v.setTextViewText(R.id.countdown, Logic.countdown(s, now));
        if (s.gate.isEmpty()) {
            v.setViewVisibility(R.id.gate, View.GONE);
        } else {
            v.setViewVisibility(R.id.gate, View.VISIBLE);
            v.setTextViewText(R.id.gate, s.gate);
            v.setInt(R.id.gate, "setBackgroundResource", s.gchg ? R.drawable.gate_box_amber : R.drawable.gate_box);
            v.setTextColor(R.id.gate, s.gchg ? AMBER : WHITE);
        }
        String t = Logic.shownTime(s);
        v.setViewVisibility(R.id.time, t.isEmpty() ? View.GONE : View.VISIBLE);
        v.setTextViewText(R.id.time, t);
        v.setTextColor(R.id.time, s.late > 0 ? AMBER : WHITE);
        v.setViewVisibility(R.id.codeBox, s.codeRow ? View.VISIBLE : View.GONE);   // airport not on the list (Kona): no Code
        v.setTextViewText(R.id.code, s.code.isEmpty() ? "\u2014" : s.code);
        v.setTextColor(R.id.code, s.code.isEmpty() ? MUTED : WHITE);
        v.setTextViewText(R.id.alt, s.alt.isEmpty() ? "\u2014" : s.alt);
        v.setTextColor(R.id.alt, s.alt.isEmpty() ? MUTED : WHITE);

        // tap the widget: the logbook app opens on this flight; tap the code: Gate Codes, this airport ready to change
        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(Api.APP_URL + "#leg=" + Uri.encode(s.key)));
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        v.setOnClickPendingIntent(R.id.root, activity(c, 11, open));
        Intent codes = new Intent(c, CodesActivity.class)
            .putExtra(CodesActivity.EXTRA_AP, s.from)
            .putExtra(CodesActivity.EXTRA_TERM, s.codeTerm)
            .putExtra(CodesActivity.EXTRA_GATES, s.codeGates)
            .putExtra(CodesActivity.EXTRA_GATE, s.gate)
            .putExtra(CodesActivity.EXTRA_FA_TERM, s.term)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        v.setOnClickPendingIntent(R.id.codeBox, activity(c, 12, codes));
        return v;
    }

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
