package com.wokgui.schedulewidget;
import android.app.job.JobParameters;
import android.app.job.JobService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
public final class PronoteJobService extends JobService {
    private final ConcurrentHashMap<Integer,Future<?>> running = new ConcurrentHashMap<>();
    @Override public boolean onStartJob(JobParameters p) {
        FutureTask<Void> task = new FutureTask<>(() -> {
            // Failures are handled on the next periodic run, not by a fast retry loop.
            try { PronoteSync.sync(getApplicationContext(),false); }
            finally { if (running.remove(p.getJobId()) != null) jobFinished(p, false); }
            return null;
        });
        running.put(p.getJobId(),task);
        PronoteSync.EXEC.execute(task);
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) {
        Future<?> task=running.remove(p.getJobId());
        if(task!=null)task.cancel(true);
        return false;
    }
}
