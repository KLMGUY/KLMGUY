package io.github.klmguy.resolutiontracker

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class MainActivity : Activity() {
    private lateinit var store: Store
    private var day = LocalDate.now()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = Store.get(this)

        findViewById<View>(R.id.previous).setOnClickListener { moveDay(-1) }
        findViewById<View>(R.id.next).setOnClickListener { moveDay(1) }
        for ((id, habit) in listOf(R.id.training to Habit.TRAINING, R.id.bible to Habit.BIBLE)) {
            findViewById<CheckBox>(id).setOnClickListener {
                edit(habit, if ((it as CheckBox).isChecked) 1.0 else 0.0)
            }
        }
        for ((id, delta) in listOf(R.id.less to -0.5, R.id.more to 0.5)) {
            findViewById<View>(id).setOnClickListener {
                edit(Habit.SLEEP, stepSleep(store.state.value(day, Habit.SLEEP), delta))
            }
        }
        findViewById<View>(R.id.settings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<YearCalendarView>(R.id.calendar).onSelect = {
            day = it
            refresh()
            findViewById<ScrollView>(R.id.scroll).smoothScrollTo(0, 0)
        }

        SyncJob.schedulePeriodic(this)
        Reminder.schedule(this)
        if (Build.VERSION.SDK_INT >= 33 && store.reminderOn &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    override fun onStart() {
        super.onStart()
        day = LocalDate.now()
        store.onChange = ::refresh
        refresh()
        store.sync()
    }

    override fun onStop() {
        store.onChange = null
        super.onStop()
    }

    // Turning the screen recreates the activity; stay on the day being edited.
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("day", day.toString())
        outState.putString("today", LocalDate.now().toString())
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        if (savedInstanceState.getString("today") == LocalDate.now().toString()) {
            day = LocalDate.parse(savedInstanceState.getString("day"))
        }
        refresh()
    }

    private fun moveDay(days: Long) {
        day = minOf(day.plusDays(days), LocalDate.now())
        refresh()
    }

    private fun edit(habit: Habit, value: Double) {
        store.set(day, habit, value)
        store.sync()
    }

    private fun refresh() {
        val state = store.state
        val today = LocalDate.now()
        findViewById<TextView>(R.id.day).text =
            if (day == today) getString(R.string.today)
            else day.format(DateTimeFormatter.ofPattern("EEEE d MMMM"))
        findViewById<View>(R.id.next).isEnabled = day < today
        findViewById<CheckBox>(R.id.training).isChecked = state.isDone(day, Habit.TRAINING)
        findViewById<CheckBox>(R.id.bible).isChecked = state.isDone(day, Habit.BIBLE)
        findViewById<TextView>(R.id.sleep).text = formatHours(state.value(day, Habit.SLEEP))

        findViewById<YearCalendarView>(R.id.calendar).update(state, day, today)
        val year = calendarYear(day)
        findViewById<TextView>(R.id.stats).text =
            getString(R.string.stats, state.streak(today), year, state.perfectDays(year))
        findViewById<TextView>(R.id.status).text = store.status
    }
}
