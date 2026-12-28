package com.example.runtracker.timer

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.runtracker.R
import com.example.runtracker.tracking.Channels

/** Shows a timer alert when a countdown or interval phase ends. */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val index = intent.getIntExtra(TimerScheduler.EXTRA_INDEX, 0)
        val title = intent.getStringExtra(TimerScheduler.EXTRA_TITLE) ?: context.getString(R.string.timer_done)
        val text = intent.getStringExtra(TimerScheduler.EXTRA_TEXT) ?: ""
        Channels.ensure(context)
        val notif = NotificationCompat.Builder(context, Channels.TIMER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(6000 + index, notif)
    }
}
