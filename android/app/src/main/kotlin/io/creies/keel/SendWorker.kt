package io.creies.keel

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Also with the app closed, as soon as there is a network. */
fun sendLater(context: Context) {
    val work = OneTimeWorkRequestBuilder<SendWorker>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
        .setInitialDelay(30, TimeUnit.SECONDS)
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork("outbox", ExistingWorkPolicy.REPLACE, work)
}

class SendWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val session = (applicationContext as KeelApp).session
        // Without a session it waits until its owner gets in again.
        if (!session.isIn) return Result.success()
        session.outbox.flush()
        session.files.flush()
        return if (session.hasToSend) Result.retry() else Result.success()
    }
}
