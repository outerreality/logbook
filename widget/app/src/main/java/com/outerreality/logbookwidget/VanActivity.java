package com.outerreality.logbookwidget;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/**
 * The logbook app hands over a flight's van alarm: logbookwidget://vans?id=FLIGHT KEY&at=MS&a=0415&v=0515&f=AS1221&z=America/New_York,
 * with &off=1 to cancel it. Each flight keeps its own. (Host van, without an id: how it was sent before Dec 24, one alarm in all.)
 * And the trip's own alarm: logbookwidget://trip?id=2408|2027-01&dep=MS&b=150 (minutes before it)&a=0445&s=text, &off=1.
 * No screen of its own: sets it, says so, and you're back where you were.
 */
public class VanActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Uri u = getIntent() == null ? null : getIntent().getData();
        String say = "That Time Didn\u2019t Come Through";
        try {
            if (u != null && "trip".equals(u.getHost())) {
                say = trip(u);
            } else if (u != null) {
                String id = u.getQueryParameter("id"), f = u.getQueryParameter("f"), z = u.getQueryParameter("z"), when = u.getQueryParameter("at");
                if (id == null || id.isEmpty() || id.length() > 80) id = "van";
                String flt = f != null && f.matches("[A-Z0-9 ]{2,8}") ? f : "";
                if ("1".equals(u.getQueryParameter("off"))) {
                    AlarmSetter.vanCancel(this, id, flt, when == null ? 0 : Long.parseLong(when));
                    Toast.makeText(getApplicationContext(), "Van Alarm Canceled", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                long at = Long.parseLong(when);
                String a = hm(u.getQueryParameter("a")), v = hm(u.getQueryParameter("v"));
                long now = System.currentTimeMillis();
                if (!AlarmLogic.vanOk(at, now)) say = at <= now ? "That Alarm Time Has Passed" : "Too Far Ahead: Not Set";
                else {
                    AlarmLogic.Slot s = AlarmLogic.van(at, (v.isEmpty() ? "" : "Van " + v) + (flt.isEmpty() ? "" : " \u00B7 " + flt));
                    s.id = id;
                    if (z != null && java.util.Arrays.asList(java.util.TimeZone.getAvailableIDs()).contains(z)) s.tz = z;
                    AlarmSetter.vanSet(this, s, flt);
                    say = "Van Alarm Set For " + AlarmSetter.format(s, at - now < 6 * AlarmLogic.FAR ? "EEE" : "MMM d", at) + " " + (a.isEmpty() ? AlarmSetter.hm(s) : a);
                }
            }
        } catch (Exception e) { /* say it didn't work */ }
        Toast.makeText(getApplicationContext(), say, Toast.LENGTH_LONG).show();
        finish();
    }

    private String trip(Uri u) {
        long dep = Long.parseLong(u.getQueryParameter("dep")), now = System.currentTimeMillis();
        int b = Integer.parseInt(u.getQueryParameter("b"));
        String id = u.getQueryParameter("id"), a = hm(u.getQueryParameter("a")), s = u.getQueryParameter("s");
        boolean off = "1".equals(u.getQueryParameter("off"));
        if (id == null || id.isEmpty() || id.length() > 40 || b < 1 || b > 14 * 60 || dep <= now || dep > now + 90 * AlarmLogic.FAR) return "That Time Didn\u2019t Come Through";
        AlarmLogic.Slot t = new AlarmLogic.Slot();
        t.id = id; t.dep = dep; t.at = dep - b * AlarmLogic.MIN; t.sub = s == null ? "" : s.substring(0, Math.min(80, s.length()));
        if (!off && t.at <= now) return "That Alarm Time Has Passed";
        AlarmSetter.tripMine(this, t, b == 180 ? 0 : b, off);
        return off ? "Trip Alarm Off For This Trip" : "Trip Alarm Set For " + (a.isEmpty() ? AlarmSetter.hm(t.at) : a);
    }

    private static String hm(String t) { return t != null && t.matches("\\d{4}") ? t.substring(0, 2) + ":" + t.substring(2) : ""; }
}
