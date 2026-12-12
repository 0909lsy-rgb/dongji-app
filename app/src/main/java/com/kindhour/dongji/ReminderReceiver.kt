package com.kindhour.dongji

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getIntExtra(
            NotificationScheduler.EXTRA_KIND,
            NotificationScheduler.KIND_DEFENSE
        )
        NotificationScheduler.showNotification(context, kind)
        // Re-register for tomorrow (inexact alarms are one-shot).
        NotificationScheduler.scheduleNext(context, kind, forceTomorrow = true)
    }
}
