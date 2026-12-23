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
        if (AlarmSetter.ACTION_TEST.equals(a)) {                    // the locked alarm test: ask the Clock, then see whether it took it
            final PendingResult r = goAsync();
            AlarmSetter.send(c, "Test: Phone Locked");
            new Thread(() -> {
                for (int n = 0; n < 8; n++) { try { Thread.sleep(1000); } catch (InterruptedException e) { break; } AlarmSetter.check(c); }
                r.finish();
            }).start();
            return;
        }
        FlightWidget.update(c);
        if (!FlightWidget.ACTION_TICK.equals(a)) FetchJob.schedule(c, 0);
    }
}
