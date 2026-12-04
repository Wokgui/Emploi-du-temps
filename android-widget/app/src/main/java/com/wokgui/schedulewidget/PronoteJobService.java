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
            boolean retry = false;
            try { retry = !PronoteSync.sync(getApplicationContext()); }
            finally { if (running.remove(p.getJobId()) != null) jobFinished(p, retry); }
            return null;
        });
        running.put(p.getJobId(),task);
        PronoteSync.EXEC.execute(task);
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) {
        Future<?> task=running.remove(p.getJobId());
        if(task!=null)task.cancel(true);
        return true;
    }
}
