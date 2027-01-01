package io.github.klmguy.resolutiontracker

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Shows the daily reminder, and sets the next alarm after each run, reboot or clock change. */
class Reminder : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REMIND) notifyIfUnfinished(context)
        schedule(context)
    }

    private fun notifyIfUnfinished(context: Context) {
        val state = Store.get(context).state
        val today = LocalDate.now()
        val left = Habit.entries.filterNot { state.isDone(today, it) }
        if (left.isEmpty()) return

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.reminder_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(
            1,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_check)
                .setContentTitle(context.getString(R.string.reminder_title))
                .setContentText(
                    context.getString(R.string.reminder_text, left.joinToString { it.label })
                )
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
    }

    companion object {
        const val ACTION_REMIND = "io.github.klmguy.resolutiontracker.REMIND"
        private const val CHANNEL = "reminder"

        fun schedule(context: Context) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            val pending = PendingIntent.getBroadcast(
                context, 0,
                Intent(context, Reminder::class.java).setAction(ACTION_REMIND),
                PendingIntent.FLAG_IMMUTABLE,
            )
            val store = Store.get(context)
            if (!store.reminderOn) {
                alarms.cancel(pending)
                return
            }
            val now = ZonedDateTime.now()
            val time = LocalTime.ofSecondOfDay(store.reminderTime * 60L)
            var next = now.with(time)
            if (!next.isAfter(now)) next = now.plusDays(1).with(time)
            // Inexact on purpose: it needs no special permission and runs within minutes.
            alarms.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), pending
            )
        }
    }
}
