package com.outerreality.logbookwidget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Android's wake-up for an alarm: starts the ringing. */
public class AlarmReceiver extends BroadcastReceiver {
    static final String RING = "com.outerreality.logbookwidget.RING", OFF = "com.outerreality.logbookwidget.OFF";

    @Override
    public void onReceive(Context c, Intent i) {
        String slot = i.getStringExtra(AlarmSetter.EXTRA);
        if (slot != null && OFF.equals(i.getAction())) { if (!slot.equals(Ringer.slot())) AlarmSetter.stop(c, slot); return; }   // Turn Off on the snoozed notification
        if (slot == null || !RING.equals(i.getAction())) return;
        long at = AlarmLogic.rings(AlarmSetter.load(c, slot)), now = System.currentTimeMillis();
        if (at <= 0 || at > now + 30000 || at < now - AlarmLogic.LATE) { AlarmSetter.arm(c); return; }   // the day-before wake-up, or it changed
        Ringer.hold(c);
        try {
            c.startForegroundService(new Intent(c, RingService.class).putExtra(AlarmSetter.EXTRA, slot));
        } catch (Exception e) {                                       // not allowed to: ring from the screen itself
            Ringer.start(c, slot);
            RingActivity.open(c, slot);
        }
    }
}
