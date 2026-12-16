package com.example.sipintar.notify

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.ZonedDateTime

/** Runs [ReminderWorker] once at the next local reminder hour; the worker schedules the following day. */
object ReminderScheduler {
    private const val WORK = "reminders"
    private const val HOUR = "hour"

    fun delayUntil(now: ZonedDateTime, hour: Int): Duration {
        var next = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }

    /** The worker passes APPEND_OR_REPLACE, since REPLACE would cancel the worker that is calling this. */
    fun schedule(context: Context, hour: Int, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
        prefs(context).edit().putInt(HOUR, hour).apply()
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayUntil(ZonedDateTime.now(), hour))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofMinutes(10))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, policy, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        prefs(context).edit().remove(HOUR).apply()
    }

    fun lastHour(context: Context): Int? = prefs(context).takeIf { it.contains(HOUR) }?.getInt(HOUR, 0)

    private fun prefs(context: Context) = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
}
