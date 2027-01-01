package com.naua_security_mirage.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Kept as a no-op so any previously scheduled WorkManager job completes cleanly
 * without firing false-positive node-down notifications.
 */
class NodeStatusWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = Result.success()
}
