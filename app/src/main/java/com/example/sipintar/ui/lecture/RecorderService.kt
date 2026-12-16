package com.example.sipintar.ui.lecture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.sipintar.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Microphone foreground service that keeps a lecture recording alive while the app is in the background. */
class RecorderService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val topicId = intent?.getStringExtra(EXTRA_TOPIC)
        if (started || topicId == null) return START_NOT_STICKY
        started = true
        createChannel(this)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(paused = false, elapsedMs = 0), type)
        } catch (e: Exception) {
            // The system refuses a microphone service started from the background.
            LectureRecorder.discard()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!LectureRecorder.begin(this, topicId)) {
            stopSelf()
            return START_NOT_STICKY
        }
        scope.launch {
            var lastStatus = LectureRecorder.Status.Recording
            while (true) {
                LectureRecorder.tick()
                val s = LectureRecorder.state.value
                if (s.status != LectureRecorder.Status.Recording && s.status != LectureRecorder.Status.Paused) break
                if (s.status != lastStatus) {
                    lastStatus = s.status
                    runCatching {
                        NotificationManagerCompat.from(this@RecorderService)
                            .notify(NOTIFICATION_ID, notification(s.status == LectureRecorder.Status.Paused, s.elapsedMs))
                    }
                }
                delay(100)
            }
            stopSelf()
        }
        // Not sticky: a restarted service would have no recorder to resume.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        // The system or user stopped the service mid recording; keep what was captured.
        val status = LectureRecorder.state.value.status
        if (status == LectureRecorder.Status.Recording || status == LectureRecorder.Status.Paused) LectureRecorder.finish()
        super.onDestroy()
    }

    private fun notification(paused: Boolean, elapsedMs: Long): Notification {
        val open = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        val content = open?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle(if (paused) "Rekaman kuliah dijeda" else "Merekam kuliah")
            .setContentText("Ketuk untuk kembali ke Si Pintar")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply {
                if (!paused) {
                    setUsesChronometer(true)
                    setWhen(System.currentTimeMillis() - elapsedMs)
                    setShowWhen(true)
                }
            }
            .setContentIntent(content)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "lecture_recording"
        private const val NOTIFICATION_ID = 41
        private const val EXTRA_TOPIC = "topic_id"

        fun start(context: Context, topicId: String) {
            ContextCompat.startForegroundService(context, Intent(context, RecorderService::class.java).putExtra(EXTRA_TOPIC, topicId))
        }

        private fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL_ID, "Rekaman kuliah", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Tanda saat Si Pintar sedang merekam kuliah"
                setShowBadge(false)
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
