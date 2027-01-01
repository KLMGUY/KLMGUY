package io.github.klmguy.resolutiontracker

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

// Tracker logic. The GNOME extension mirrors this in model.js; keep the two in step.

enum class Habit(val id: String, val label: String, val goal: Double) {
    TRAINING("training", "Training", 1.0),
    BIBLE("bible", "Bible reading", 1.0),
    SLEEP("sleep", "Sleep", 8.0),
}

data class Key(val date: String, val habit: String)

data class Entry(val value: Double?, val updatedAt: Long)

/** Immutable, so a sync can work on a snapshot while the user keeps editing. */
data class State(
    val entries: Map<Key, Entry> = emptyMap(),
    val pending: Set<Key> = emptySet(),
) {
    fun value(date: LocalDate, habit: Habit): Double? =
        entries[Key(date.toString(), habit.id)]?.value

    fun isDone(date: LocalDate, habit: Habit): Boolean =
        (value(date, habit) ?: 0.0) >= habit.goal

    fun isPerfect(date: LocalDate): Boolean = Habit.entries.all { isDone(date, it) }

    /** Consecutive perfect days. An unfinished today does not break the streak. */
    fun streak(today: LocalDate): Int {
        val last = if (isPerfect(today)) today else today.minusDays(1)
        return generateSequence(last) { it.minusDays(1) }.takeWhile(::isPerfect).count()
    }

    fun perfectDays(year: Int): Int =
        entries.keys.map { LocalDate.parse(it.date) }.distinct()
            .count { it.year == year && isPerfect(it) }

    fun with(date: LocalDate, habit: Habit, value: Double?, now: Long): State {
        val key = Key(date.toString(), habit.id)
        // Always move forward, even if another device's clock is ahead of ours.
        val updatedAt = maxOf(now, (entries[key]?.updatedAt ?: 0) + 1)
        return State(entries + (key to Entry(value, updatedAt)), pending + key)
    }

    /** Take the server's state, but keep edits made after [sent] was captured. */
    fun afterSync(sent: State, server: Map<Key, Entry>): State {
        val stillPending = pending.filterTo(mutableSetOf()) {
            it !in sent.pending || entries[it] != sent.entries[it]
        }
        return State(server + stillPending.associateWith { entries.getValue(it) }, stillPending)
    }

    fun pendingJson(): JSONArray = toJson(pending)

    fun toJson(): JSONObject = JSONObject()
        .put("entries", toJson(entries.keys))
        .put("pending", pendingJson())

    private fun toJson(keys: Set<Key>) = JSONArray(keys.map {
        val entry = entries.getValue(it)
        JSONObject()
            .put("date", it.date)
            .put("habit", it.habit)
            .put("value", entry.value ?: JSONObject.NULL)
            .put("updated_at", entry.updatedAt)
    })

    companion object {
        fun parseEntries(array: JSONArray): Map<Key, Entry> =
            (0 until array.length()).map(array::getJSONObject).associate {
                Key(it.getString("date"), it.getString("habit")) to Entry(
                    if (it.isNull("value")) null else it.getDouble("value"),
                    it.getLong("updated_at"),
                )
            }

        fun parse(json: JSONObject) = State(
            parseEntries(json.getJSONArray("entries")),
            parseEntries(json.getJSONArray("pending")).keys,
        )
    }
}

/** The first tap logs the goal; later taps move in half hours. */
fun stepSleep(value: Double?, delta: Double): Double =
    if (value == null) Habit.SLEEP.goal else (value + delta).coerceIn(0.0, 24.0)

fun formatHours(value: Double?): String = when {
    value == null -> "–"
    value % 1.0 == 0.0 -> "${value.toInt()} h"
    else -> "$value h"
}

fun normalizeUrl(text: String): String {
    val url = text.trim().trimEnd('/')
    return if (url.isEmpty() || "://" in url) url else "http://$url"
}
