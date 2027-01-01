package io.github.klmguy.resolutiontracker

import android.app.Activity
import android.app.TimePickerDialog
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        val store = Store.get(this)
        val url = findViewById<EditText>(R.id.url)
        val token = findViewById<EditText>(R.id.token)
        val reminder = findViewById<Switch>(R.id.reminder)
        val time = findViewById<Button>(R.id.time)
        val status = findViewById<TextView>(R.id.status)

        url.setText(store.url)
        token.setText(store.token)
        reminder.isChecked = store.reminderOn

        fun showTime() {
            time.text = LocalTime.ofSecondOfDay(store.reminderTime * 60L)
                .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
            time.isEnabled = store.reminderOn
        }
        showTime()

        reminder.setOnCheckedChangeListener { _, on ->
            store.reminderOn = on
            Reminder.schedule(this)
            showTime()
        }
        time.setOnClickListener {
            TimePickerDialog(this, { _, hour, minute ->
                store.reminderTime = hour * 60 + minute
                Reminder.schedule(this)
                showTime()
            }, store.reminderTime / 60, store.reminderTime % 60, DateFormat.is24HourFormat(this)).show()
        }
        findViewById<Button>(R.id.save).setOnClickListener {
            store.url = url.text.toString()
            store.token = token.text.toString()
            url.setText(store.url)
            status.text = "…"
            store.sync { status.text = store.status }
        }
    }
}
