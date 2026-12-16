package com.example.sipintar.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkerParameters
import com.example.sipintar.SiPintarApp
import com.example.sipintar.data.AppException

/** At the reminder hour: posts today's reminders from the backend, then schedules tomorrow's run. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as SiPintarApp).container
        if (container.session.load() == null) return Result.success()
        val repo = container.repository

        // First, so the server's timezone is current before it decides what "today" is.
        val me = repo.me().getOrNull()
        if (container.session.token == null) return Result.success() // 401: signed out, nothing to schedule
        val hour = nextHour(me?.reminderHour, ReminderScheduler.lastHour(applicationContext))

        val items = repo.notifications().getOrElse { e ->
            val offline = (e as? AppException)?.status == null
            return if (offline && runAttemptCount < MAX_ATTEMPTS) Result.retry() else reschedule(hour)
        }
        val shown = ShownKeys.of(applicationContext)
        items.filterNot { shown.isShown(it.key) }.forEach {
            Notifier.post(applicationContext, Notifier.REMINDERS, it.key.hashCode(), it.title, it.body, it.deepLink, Poses.forKind(it.kind))
            shown.markShown(it.key)
        }
        return reschedule(hour)
    }

    private fun reschedule(hour: Int?): Result {
        // Stopped means a logout or hour change already replaced this chain.
        if (hour != null && !isStopped) ReminderScheduler.schedule(applicationContext, hour, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    companion object {
        private const val MAX_ATTEMPTS = 5

        /** A failed fetch must not end the daily chain, so fall back to the last scheduled hour. */
        fun nextHour(fresh: Int?, saved: Int?): Int? = fresh ?: saved
    }
}
