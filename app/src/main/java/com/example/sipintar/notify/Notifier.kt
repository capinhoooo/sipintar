package com.example.sipintar.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.sipintar.MainActivity
import com.example.sipintar.R

object Notifier {
    const val REMINDERS = "reminders"
    const val QUIZ = "quiz"
    private const val BRAND = 0xFFFA530F.toInt()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(REMINDERS, "Pengingat belajar", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Pengingat streak, Mode Libur dan rekap mingguan"
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(QUIZ, "Hasil kuis", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Ringkasan nilai setelah kuis selesai"
            },
        )
    }

    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** The 3D Pintar render, downscaled: notifications show large icons at about 64dp. */
    private fun largeIcon(context: Context, @DrawableRes pose: Int): Bitmap {
        val size = (64 * context.resources.displayMetrics.density).toInt().coerceAtLeast(96)
        val full = BitmapFactory.decodeResource(context.resources, pose)
        return Bitmap.createScaledBitmap(full, size, size, true).also { if (it !== full) full.recycle() }
    }

    fun appInForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
    }

    /** Silently skips when the user has not allowed notifications; email still covers them. */
    @SuppressLint("MissingPermission")
    fun post(context: Context, channel: String, id: Int, title: String, body: String, deepLink: String? = null, @DrawableRes pose: Int? = null) {
        if (!canPost(context)) return
        ensureChannels(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            if (deepLink != null) {
                action = Intent.ACTION_VIEW
                data = Uri.parse(deepLink)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val content = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_streak)
            .setColor(BRAND)
            .apply { pose?.let { setLargeIcon(largeIcon(context, it)) } }
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(content)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}

/** Keys of reminders already shown, so a retried or repeated run never posts the same one twice. */
class ShownKeys(private val load: () -> List<String>, private val store: (List<String>) -> Unit) {
    fun isShown(key: String) = key in load()

    fun markShown(key: String) {
        val keys = load()
        if (key in keys) return
        store((keys + key).takeLast(LIMIT))
    }

    companion object {
        private const val LIMIT = 50

        fun of(context: Context): ShownKeys {
            val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
            return ShownKeys(
                load = { prefs.getString("shown", null)?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList() },
                store = { prefs.edit().putString("shown", it.joinToString("\n")).apply() },
            )
        }
    }
}
