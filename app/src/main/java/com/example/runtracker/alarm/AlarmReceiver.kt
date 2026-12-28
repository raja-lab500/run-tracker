package com.example.runtracker.alarm

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.runtracker.R
import com.example.runtracker.core.decodeDays
import com.example.runtracker.data.Repository
import com.example.runtracker.tracking.Channels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, -1)
        if (id < 0) return
        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                val repo = Repository(context)
                val alarm = repo.alarm(id) ?: return@launch
                when (intent.action) {
                    AlarmScheduler.ACTION_RING_SNOOZED -> {
                        Channels.ensure(context)
                        showRing(context, alarm.label, id)
                    }
                    AlarmScheduler.ACTION_SNOOZE -> {
                        AlarmScheduler.scheduleSnooze(context, alarm)
                        context.getSystemService(NotificationManager::class.java).cancel(notificationId(id))
                    }
                    AlarmScheduler.ACTION_DISMISS -> {
                        context.getSystemService(NotificationManager::class.java).cancel(notificationId(id))
                        if (!alarm.enabled) return@launch
                        AlarmScheduler.schedule(context, alarm)
                    }
                    else -> {
                        if (!alarm.enabled) return@launch
                        Channels.ensure(context)
                        showRing(context, alarm.label, id)
                        // One-time alarms switch off after ringing; repeating ones move to the next day.
                        if (alarm.daysMask == 0) {
                            repo.saveAlarm(alarm.copy(enabled = false))
                        } else {
                            AlarmScheduler.schedule(context, alarm, System.currentTimeMillis() + 60_000L)
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun notificationId(alarmId: Int) = 7000 + alarmId

    private fun showRing(context: Context, label: String, id: Int) {
        val full = Intent(context, AlarmRingActivity::class.java)
            .putExtra(AlarmScheduler.EXTRA_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val fullPi = PendingIntent.getActivity(
            context, id, full, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val snooze = PendingIntent.getBroadcast(
            context, 100_000 + id,
            Intent(context, AlarmReceiver::class.java).setAction(AlarmScheduler.ACTION_SNOOZE).putExtra(AlarmScheduler.EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val dismiss = PendingIntent.getBroadcast(
            context, 200_000 + id,
            Intent(context, AlarmReceiver::class.java).setAction(AlarmScheduler.ACTION_DISMISS).putExtra(AlarmScheduler.EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif: Notification = NotificationCompat.Builder(context, Channels.ALARM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(label.ifBlank { context.getString(R.string.alarm_default_label) })
            .setContentText(context.getString(R.string.alarm_ringing))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setAutoCancel(false)
            .setOngoing(true)
            .setFullScreenIntent(fullPi, true)
            .setContentIntent(fullPi)
            .addAction(R.drawable.ic_notification, context.getString(R.string.alarm_snooze), snooze)
            .addAction(R.drawable.ic_notification, context.getString(R.string.alarm_dismiss), dismiss)
            .build()
        notif.flags = notif.flags or Notification.FLAG_INSISTENT
        context.getSystemService(NotificationManager::class.java).notify(notificationId(id), notif)
        // Starting the activity can be refused from the background; the full-screen notification still works.
        try {
            context.startActivity(full)
        } catch (e: RuntimeException) {
            // ignored on purpose
        }
    }
}
