package com.kindhour.dongji

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.Calendar

/**
 * Daily local notifications:
 *  - 20:50 preparation reminder
 *  - 21:00 night-snack defense reminder
 *
 * Exact-alarm policy: this intentionally uses inexact alarms
 * (AlarmManager.setAndAllowWhileIdle) and does NOT request
 * SCHEDULE_EXACT_ALARM / USE_EXACT_ALARM. Play policy restricts exact
 * alarms to apps whose core function is an alarm clock or calendar.
 * A reminder that can arrive a few minutes late in Doze is acceptable
 * for Dongji and avoids a policy rejection. Each firing re-registers
 * the next day, and BootReceiver re-registers both after a reboot.
 */
object NotificationScheduler {

    const val CHANNEL_ID = "dongji_reminders"
    const val EXTRA_KIND = "kind"
    const val KIND_PREP = 2050
    const val KIND_DEFENSE = 2100

    fun scheduleAll(context: Context) {
        createChannel(context)
        scheduleNext(context, KIND_PREP, forceTomorrow = false)
        scheduleNext(context, KIND_DEFENSE, forceTomorrow = false)
    }

    fun scheduleNext(context: Context, kind: Int, forceTomorrow: Boolean) {
        val (hour, minute) = when (kind) {
            KIND_PREP -> 20 to 50
            else -> 21 to 0
        }
        val now = Calendar.getInstance()
        val trigger = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (forceTomorrow || trigger.timeInMillis <= now.timeInMillis) {
            trigger.add(Calendar.DAY_OF_YEAR, 1)
        }

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_KIND, kind)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            kind,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // Inexact on purpose (see class doc): no exact-alarm permission needed,
        // still wakes the device from Doze, may be deferred a few minutes.
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            trigger.timeInMillis,
            pendingIntent
        )
    }

    fun showNotification(context: Context, kind: Int) {
        createChannel(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            // Permission not granted yet: skip silently. The alarm itself
            // is still re-registered by ReminderReceiver, so notifications
            // start working as soon as the user grants permission.
            return
        }

        val (title, text) = when (kind) {
            KIND_PREP -> "동지 준비 알림" to "밤 9시까지 10분 남았어요. 게임 3분 준비해요 🌙"
            else -> "야식 방어 시간이에요" to "참지 말고 게임 3분으로 넘겨요. 동지가 함께해요."
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            kind,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_moon)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(kind, notification)
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_description)
        }
        manager.createNotificationChannel(channel)
    }
}
