package com.outerreality.logbookwidget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Redraws the widget on its own alarm, and starts things up again after a restart, an app update or a clock change. */
public class Ticker extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction() == null ? "" : i.getAction();
        if (FlightWidget.ACTION_PANEL.equals(a)) { GateOverlay.show(c, i.getStringExtra(GatePanel.EXTRA_ID), i.getSourceBounds()); return; }
        if (FlightWidget.ACTION_SWAP.equals(a)) { Api.swap(c); FlightWidget.update(c); return; }
        FlightWidget.update(c);
        AlarmSetter.arm(c);                                      // Dec 23: the alarms too (after a restart, an update, a clock change)
        if (!FlightWidget.ACTION_TICK.equals(a)) FetchJob.schedule(c, 0);
    }
}
