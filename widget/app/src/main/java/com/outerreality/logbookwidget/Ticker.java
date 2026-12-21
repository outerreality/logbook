package com.outerreality.logbookwidget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Redraws the widget on its own alarm, and starts things up again after a restart, an app update or a clock change. */
public class Ticker extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction() == null ? "" : i.getAction();
        FlightWidget.update(c);
        if (!FlightWidget.ACTION_TICK.equals(a)) FetchJob.schedule(c, 0);
    }
}
