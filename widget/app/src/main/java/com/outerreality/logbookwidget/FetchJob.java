package com.outerreality.logbookwidget;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * Downloads the summary in the background: every 10 minutes while a flight is showing (or about to), else hourly and
 * right when the next one is due to show. Each run sets up the next one.
 */
public class FetchJob extends JobService {
    static final int JOB_ID = 41;

    @Override
    public boolean onStartJob(JobParameters params) {
        final Context c = getApplicationContext();
        new Thread(() -> {
            boolean ok = Api.connected(c) && Api.refresh(c);
            FlightWidget.update(c);
            if (Api.connected(c)) schedule(c, Logic.nextFetchDelay(Api.legs(c), System.currentTimeMillis(), Api.prefs(c).getLong(Api.K_AT, 0), !ok));
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) { return true; }

    /** The next download, delayMs from now (0 = as soon as there's a connection). Replaces any planned one. */
    static void schedule(Context c, long delayMs) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        if (!Api.connected(c)) { js.cancel(JOB_ID); return; }   // not connected (or the key was replaced): nothing to download
        JobInfo.Builder b = new JobInfo.Builder(JOB_ID, new ComponentName(c, FetchJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true);
        if (delayMs > 0) b.setMinimumLatency(delayMs);
        js.schedule(b.build());
    }

    /** Makes sure a download is planned (the chain can break if the phone stops a run). */
    static void ensure(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null || !Api.connected(c)) return;
        if (js.getPendingJob(JOB_ID) == null) {
            schedule(c, Logic.nextFetchDelay(Api.legs(c), System.currentTimeMillis(), Api.prefs(c).getLong(Api.K_AT, 0), Api.prefs(c).getBoolean(Api.K_FAILED, false)));
        }
    }
}
