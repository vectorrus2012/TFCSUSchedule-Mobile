package com.vectorrus2012.tf_chelgu_schedule;

import android.app.job.JobParameters;
import android.app.job.JobService;

public class NotificationRefreshJobService extends JobService {
    @Override public boolean onStartJob(JobParameters params) {
        NotificationScheduler.refresh(this, () -> jobFinished(params, false));
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        return true;
    }
}
