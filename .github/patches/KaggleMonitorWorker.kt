package com.leafai.leafdeck.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.gson.JsonParser
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

object KaggleBackgroundMonitor {
    fun start(context: Context, ref: String) {
        val request = OneTimeWorkRequestBuilder<KaggleMonitorWorker>()
            .setInputData(workDataOf("kernel_ref" to ref))
            .setInitialDelay(1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "leafdeck-monitor-$ref",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }
}

class KaggleMonitorWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ref = inputData.getString("kernel_ref") ?: return Result.failure()
        val statusResult = KaggleRepository(SecureStorage(applicationContext)).kernelStatus(ref)
        val status = statusResult.getOrElse { return Result.retry() }
        val state = runCatching {
            JsonParser.parseString(status).asJsonObject.get("status")?.asString ?: status
        }.getOrDefault(status).uppercase()
        val finished = state in setOf("COMPLETE", "COMPLETED", "ERROR", "ERRORED", "FAILED", "CANCELLED")

        if (finished) {
            showNotification(ref, state)
        } else {
            val next = OneTimeWorkRequestBuilder<KaggleMonitorWorker>()
                .setInputData(workDataOf("kernel_ref" to ref))
                .setInitialDelay(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(applicationContext).enqueueUniqueWork(
                "leafdeck-monitor-$ref",
                ExistingWorkPolicy.APPEND,
                next
            )
        }
        return Result.success()
    }

    private fun showNotification(ref: String, status: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel("leafdeck_runs", "Kaggle training", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val notification = NotificationCompat.Builder(applicationContext, "leafdeck_runs")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Kaggle run finished")
            .setContentText("$ref · $status")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$ref\n$status"))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(applicationContext).notify(ref.hashCode(), notification)
    }
}
