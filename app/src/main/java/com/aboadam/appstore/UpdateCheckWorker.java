package com.aboadam.appstore;

import android.content.Context;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/**
 * Kept as a compatibility no-op so periodic jobs persisted by older app
 * versions cannot create a second update alert beside Firebase push alerts.
 * Release notifications are delivered only by AboAdamMessagingService.
 */
public final class UpdateCheckWorker extends Worker {
    public UpdateCheckWorker(Context context, WorkerParameters params) {
        super(context, params);
    }

    @Override public Result doWork() {
        return Result.success();
    }
}
