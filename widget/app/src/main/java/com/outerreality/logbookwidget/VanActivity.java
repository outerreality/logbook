package com.outerreality.logbookwidget;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/**
 * The logbook app hands over the van alarm: logbookwidget://van?at=MS&a=0415&v=0515&f=AS1221, or logbookwidget://van?off=1.
 * No screen of its own: sets it, says so, and you're back where you were.
 */
public class VanActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Uri u = getIntent() == null ? null : getIntent().getData();
        String say = "That Van Time Didn\u2019t Come Through";
        try {
            if (u != null && "1".equals(u.getQueryParameter("off"))) {
                AlarmSetter.set(this, AlarmSetter.VAN, new AlarmLogic.Slot());
                say = "Van Alarm Canceled";
            } else if (u != null) {
                long at = Long.parseLong(u.getQueryParameter("at"));
                String a = hm(u.getQueryParameter("a")), v = hm(u.getQueryParameter("v")), f = u.getQueryParameter("f");
                if (!AlarmLogic.vanOk(at, System.currentTimeMillis())) say = "That Alarm Time Has Passed";
                else {
                    String sub = (v.isEmpty() ? "" : "Van " + v) + (f != null && f.matches("[A-Z0-9 ]{2,8}") ? " \u00B7 " + f : "");
                    AlarmSetter.set(this, AlarmSetter.VAN, AlarmLogic.van(at, sub));
                    say = "Van Alarm Set For " + (a.isEmpty() ? AlarmSetter.hm(at) : a);
                }
            }
        } catch (Exception e) { /* say it didn't work */ }
        Toast.makeText(getApplicationContext(), say, Toast.LENGTH_LONG).show();
        finish();
    }

    private static String hm(String t) { return t != null && t.matches("\\d{4}") ? t.substring(0, 2) + ":" + t.substring(2) : ""; }
}
