package com.outerreality.logbookwidget;

import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;

/** The sound and vibration: the phone's default alarm sound at its alarm volume, until end(). One at a time. */
final class Ringer {
    private Ringer() {}

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final long RING_MS = 10 * 60000;                 // untouched this long: snoozes by itself
    private static volatile String slot;
    private static MediaPlayer player;
    private static ToneGenerator tone;
    private static Vibrator vib;
    private static PowerManager.WakeLock lock;
    private static AudioFocusRequest focus;
    private static int volWas = -1;
    private static Runnable timeout, beep;
    static Runnable onEnd;                                          // the ringing screen closes with it

    static String slot() { return slot; }

    /** Keeps the phone awake from the wake-up to the end of the ringing. */
    static synchronized void hold(Context c) {
        if (lock == null) {
            lock = c.getApplicationContext().getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LogbookWidget:alarm");
            lock.setReferenceCounted(false);
        }
        lock.acquire(RING_MS + 60000);
    }

    static synchronized void start(Context ctx, String which) {
        final Context c = ctx.getApplicationContext();
        if (which.equals(slot)) return;
        if (slot != null) {                                          // the other alarm is still ringing: this one takes over
            AlarmLogic.Slot o = AlarmSetter.load(c, slot);
            o.done = true; o.snooze = 0;
            AlarmSetter.save(c, slot, o);
            quiet(c);
        }
        slot = which;
        hold(c);
        AudioManager am = c.getSystemService(AudioManager.class);
        try {                                                        // alarm volume at zero would be a silent alarm: half, put back after
            if (am.getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
                volWas = 0;
                am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_ALARM) / 2), 0);
            }
        } catch (Exception e) { volWas = -1; }
        AudioAttributes attrs = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        try {
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).build();
            am.requestAudioFocus(focus);
        } catch (Exception e) { focus = null; }
        Uri[] tries = { Settings.System.DEFAULT_ALARM_ALERT_URI, RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_ALARM),
            RingtoneManager.getValidRingtoneUri(c), Settings.System.DEFAULT_RINGTONE_URI };
        for (Uri u : tries) if (u != null && play(c, u, attrs)) break;
        if (player == null) beeps();
        try {
            vib = c.getSystemService(Vibrator.class);
            if (vib != null) vib.vibrate(VibrationEffect.createWaveform(new long[] { 0, 600, 600 }, 0), attrs);
        } catch (Exception e) { /* no vibration */ }
        timeout = () -> { if (which.equals(slot)) AlarmSetter.snooze(c, which, true); };
        UI.postDelayed(timeout, RING_MS);
    }

    private static boolean play(Context c, Uri u, AudioAttributes attrs) {
        MediaPlayer m = new MediaPlayer();
        try {
            m.setAudioAttributes(attrs);
            m.setDataSource(c, u);
            m.setLooping(true);
            m.setOnErrorListener((p, what, extra) -> { UI.post(() -> { synchronized (Ringer.class) { if (slot != null && player == p) { release(); beeps(); } } }); return true; });
            m.prepare();
            m.start();
            player = m;
            return true;
        } catch (Exception e) {
            m.release();
            return false;
        }
    }

    /** No alarm sound could be played: plain beeps. */
    private static void beeps() {
        try { tone = new ToneGenerator(AudioManager.STREAM_ALARM, 100); } catch (Exception e) { return; }
        beep = new Runnable() {
            @Override public void run() {
                if (tone == null) return;
                tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900);
                UI.postDelayed(this, 1300);
            }
        };
        beep.run();
    }

    private static void release() {
        if (player != null) { try { player.stop(); } catch (Exception e) { /* already */ } player.release(); player = null; }
        if (beep != null) { UI.removeCallbacks(beep); beep = null; }
        if (tone != null) { tone.release(); tone = null; }
    }

    private static void quiet(Context c) {
        release();
        if (timeout != null) { UI.removeCallbacks(timeout); timeout = null; }
        if (vib != null) { vib.cancel(); vib = null; }
        AudioManager am = c.getSystemService(AudioManager.class);
        if (focus != null) { am.abandonAudioFocusRequest(focus); focus = null; }
        if (volWas >= 0) { try { am.setStreamVolume(AudioManager.STREAM_ALARM, volWas, 0); } catch (Exception e) { /* leave it */ } volWas = -1; }
    }

    static synchronized void end(Context c) {
        slot = null;
        quiet(c.getApplicationContext());
        c.stopService(new Intent(c, RingService.class));
        if (onEnd != null) UI.post(onEnd);
        if (lock != null && lock.isHeld()) lock.release();
    }
}
