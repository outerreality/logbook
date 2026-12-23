package com.outerreality.logbookwidget;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.IBinder;

/** Keeps the alarm ringing, with a notification that has Snooze and Stop, and opens the ringing screen. */
public class RingService extends Service {
    private static final String STOP = "stop", SNOOZE = "snooze";
    static final int NOTE = 51;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        String slot = i == null ? null : i.getStringExtra(AlarmSetter.EXTRA), a = i == null ? null : i.getAction();
        if (STOP.equals(a) && slot != null) { AlarmSetter.stop(this, slot); stopSelf(); return START_NOT_STICKY; }
        if (SNOOZE.equals(a) && slot != null) { AlarmSetter.snooze(this, slot, false); stopSelf(); return START_NOT_STICKY; }
        if (slot == null) slot = AlarmSetter.TEST;
        AlarmSetter.channels(this);
        AlarmLogic.Slot s = AlarmSetter.load(this, slot);
        PendingIntent screen = PendingIntent.getActivity(this, 32, RingActivity.intent(this, slot), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, AlarmSetter.CHANNEL)
            .setSmallIcon(R.drawable.plane)
            .setContentTitle(AlarmSetter.title(slot))
            .setContentText(s.sub)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(screen)
            .setFullScreenIntent(screen, true)
            .addAction(new Notification.Action.Builder(null, "Snooze", act(slot, SNOOZE)).build())
            .addAction(new Notification.Action.Builder(null, "Stop", act(slot, STOP)).build())
            .build();
        try { startForeground(NOTE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); } catch (Exception e) { /* it still rings from here */ }
        Ringer.start(this, slot);
        RingActivity.open(this, slot);
        return START_REDELIVER_INTENT;
    }

    private PendingIntent act(String slot, String what) {
        return PendingIntent.getService(this, 33, new Intent(this, RingService.class).setAction(what).setData(Uri.parse("alarm:" + slot)).putExtra(AlarmSetter.EXTRA, slot),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
