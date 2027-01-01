package io.github.klmguy.resolutiontracker

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.time.LocalDate

/** Home-screen widget: tap a habit to mark it done or not done for today. */
class TrackerWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        val habit = Habit.entries.find { it.id == intent.getStringExtra(EXTRA_HABIT) }
        if (intent.action != ACTION_TOGGLE || habit == null) {
            super.onReceive(context, intent)
            return
        }
        val store = Store.get(context)
        val today = LocalDate.now()
        val undone = if (habit == Habit.SLEEP) null else 0.0
        store.set(today, habit, if (store.state.isDone(today, habit)) undone else habit.goal)
        SyncJob.soon(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, build(context))
    }

    companion object {
        const val ACTION_TOGGLE = "io.github.klmguy.resolutiontracker.TOGGLE"
        const val EXTRA_HABIT = "habit"

        fun refresh(context: Context) {
            AppWidgetManager.getInstance(context)
                .updateAppWidget(ComponentName(context, TrackerWidget::class.java), build(context))
        }

        fun build(context: Context): RemoteViews {
            val state = Store.get(context).state
            val today = LocalDate.now()
            val views = RemoteViews(context.packageName, R.layout.widget)
            views.setTextViewText(
                R.id.widget_streak, context.getString(R.string.widget_streak, state.streak(today))
            )
            val sleep = state.value(today, Habit.SLEEP)
            views.setTextViewText(
                R.id.widget_sleep, if (sleep == null) "Sleep" else "Sleep ${formatHours(sleep)}"
            )
            val chips = mapOf(
                Habit.TRAINING to R.id.widget_training,
                Habit.BIBLE to R.id.widget_bible,
                Habit.SLEEP to R.id.widget_sleep,
            )
            for ((habit, id) in chips) {
                val done = state.isDone(today, habit)
                views.setInt(
                    id, "setBackgroundResource",
                    if (done) R.drawable.chip_done else R.drawable.chip_not_done,
                )
                views.setContentDescription(
                    id, "${habit.label}: ${if (done) "done" else "not done"}"
                )
                val toggle = Intent(context, TrackerWidget::class.java)
                    .setAction(ACTION_TOGGLE)
                    .putExtra(EXTRA_HABIT, habit.id)
                views.setOnClickPendingIntent(
                    id,
                    PendingIntent.getBroadcast(
                        context, habit.ordinal, toggle,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
            views.setOnClickPendingIntent(
                R.id.widget_streak,
                PendingIntent.getActivity(
                    context, 0, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            return views
        }
    }
}
