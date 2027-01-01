package io.github.klmguy.resolutiontracker

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var store: Store
    private var day = LocalDate.now()
    private val weekDays = mutableListOf<TextView>()
    private val dots = mutableListOf<Triple<ImageView, Habit, Int>>()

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
        buildWeek()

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

    private fun moveDay(days: Long) {
        day = minOf(day.plusDays(days), LocalDate.now())
        refresh()
    }

    private fun edit(habit: Habit, value: Double) {
        store.set(day, habit, value)
        store.sync()
    }

    private fun buildWeek() {
        val density = resources.displayMetrics.density
        val week = findViewById<LinearLayout>(R.id.week)

        fun addRow(name: String, cell: (Int) -> View) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(
                TextView(this).apply { text = name },
                LinearLayout.LayoutParams((110 * density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT),
            )
            for (column in 0 until 7) {
                val holder = FrameLayout(this)
                holder.addView(
                    cell(column),
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER,
                    ),
                )
                row.addView(holder, LinearLayout.LayoutParams(0, (32 * density).toInt(), 1f))
            }
            week.addView(row)
        }

        addRow("") { TextView(this).also(weekDays::add) }
        for (habit in Habit.entries) {
            addRow(habit.label) { column ->
                ImageView(this).also { dots += Triple(it, habit, column) }
            }
        }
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

        weekDays.forEachIndexed { column, label ->
            label.text = today.minusDays(6L - column).dayOfWeek
                .getDisplayName(TextStyle.NARROW, Locale.getDefault())
        }
        for ((view, habit, column) in dots) {
            val done = state.isDone(today.minusDays(6L - column), habit)
            view.setImageResource(
                if (done) R.drawable.dot_done else R.drawable.dot_not_done
            )
        }
        findViewById<TextView>(R.id.stats).text =
            getString(R.string.stats, state.streak(today), today.year, state.perfectDays(today.year))
        findViewById<TextView>(R.id.status).text = store.status
    }
}
