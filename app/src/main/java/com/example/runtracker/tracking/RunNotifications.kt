package com.example.runtracker.tracking

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import com.example.runtracker.R
import com.example.runtracker.ui.MainActivity

object Channels {
    const val RUN = "run_tracking"
    const val ALARM = "alarms"
    const val TIMER = "timers"

    fun ensure(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(RUN, context.getString(R.string.channel_run_name), NotificationManager.IMPORTANCE_LOW)
                .apply { description = context.getString(R.string.channel_run_desc); setShowBadge(false) },
        )
        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        nm.createNotificationChannel(
            NotificationChannel(ALARM, context.getString(R.string.channel_alarm_name), NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    description = context.getString(R.string.channel_alarm_desc)
                    setSound(
                        alarmSound,
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    enableVibration(true)
                },
        )
        nm.createNotificationChannel(
            NotificationChannel(TIMER, context.getString(R.string.channel_timer_name), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = context.getString(R.string.channel_timer_desc) },
        )
    }
}

object RunNotifications {
    const val RUN_ID = 4101

    fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun serviceAction(context: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getForegroundService(
            context,
            code,
            Intent(context, RunService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun build(context: Context, title: String, text: String, paused: Boolean): android.app.Notification {
        val toggle = if (paused) {
            NotificationCompat.Action(
                R.drawable.ic_notification, context.getString(R.string.notif_action_resume),
                serviceAction(context, RunService.ACTION_RESUME, 2),
            )
        } else {
            NotificationCompat.Action(
                R.drawable.ic_notification, context.getString(R.string.notif_action_pause),
                serviceAction(context, RunService.ACTION_PAUSE, 1),
            )
        }
        return NotificationCompat.Builder(context, Channels.RUN)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(toggle)
            .addAction(
                R.drawable.ic_notification, context.getString(R.string.notif_action_stop),
                serviceAction(context, RunService.ACTION_STOP, 3),
            )
            .build()
    }
}
