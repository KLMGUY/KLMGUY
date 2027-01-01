package io.github.klmguy.resolutiontracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.DayOfWeek
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class ModelTest {
    private val jan1 = LocalDate.of(2027, 1, 1)

    private fun State.perfect(date: LocalDate) =
        Habit.entries.fold(this) { state, habit -> state.with(date, habit, habit.goal, 1) }

    @Test
    fun sleepCountsFromEightHours() {
        assertFalse(State().with(jan1, Habit.SLEEP, 7.5, 1).isDone(jan1, Habit.SLEEP))
        assertTrue(State().with(jan1, Habit.SLEEP, 8.0, 1).isDone(jan1, Habit.SLEEP))
    }

    @Test
    fun streakCrossesYearsAndSurvivesUnfinishedToday() {
        val state = State().perfect(jan1.minusDays(3)).perfect(jan1.minusDays(1)).perfect(jan1)
        assertEquals(2, state.streak(jan1))
        assertEquals(2, state.streak(jan1.plusDays(1)))
        assertEquals(0, state.streak(jan1.plusDays(2)))
        assertEquals(2, state.perfectDays(2026))
    }

    @Test
    fun calendarCoversTheYearAndFindsTheTappedDay() {
        val layout = CalendarLayout(2027, DayOfWeek.MONDAY, 3)
        assertEquals(365, layout.days.size)
        assertEquals(DayCell(jan1, 4f, 1.5f), layout.days.first()) // a Friday
        for (day in layout.days) {
            assertEquals(day.date, layout.dayAt(day.x + 0.5f, day.y + 0.5f))
            assertTrue(day.x + 1 <= layout.width && day.y + 1 <= layout.height)
        }
        assertEquals(5f, CalendarLayout(2027, DayOfWeek.SUNDAY, 3).days.first().x)
        assertEquals(2027, calendarYear(jan1.minusDays(1)))
    }

    @Test
    fun sleepSteps() {
        assertEquals(8.0, stepSleep(null, -0.5), 0.0)
        assertEquals(0.0, stepSleep(0.0, -0.5), 0.0)
        assertEquals(24.0, stepSleep(24.0, 0.5), 0.0)
        assertEquals("7.5 h", formatHours(7.5))
    }

    @Test
    fun editDuringSyncIsKeptAndStaysPending() {
        val sent = State().with(jan1, Habit.TRAINING, 1.0, 10).with(jan1, Habit.BIBLE, 1.0, 10)
        val edited = sent.with(jan1, Habit.TRAINING, 0.0, 10)
        val result = edited.afterSync(sent, sent.entries)
        assertEquals(setOf(Key("2027-01-01", "training")), result.pending)
        assertEquals(0.0, result.value(jan1, Habit.TRAINING)!!, 0.0)
        assertEquals(1.0, result.value(jan1, Habit.BIBLE)!!, 0.0)
    }

    @Test
    fun jsonRoundTrip() {
        val state = State().perfect(jan1).with(jan1, Habit.SLEEP, null, 5)
        assertEquals(state, State.parse(state.toJson()))
    }

    @Test
    fun addressWithoutSchemeGetsHttp() {
        assertEquals("http://192.168.1.20:8787", normalizeUrl(" 192.168.1.20:8787/ "))
        assertEquals("https://example.com", normalizeUrl("https://example.com"))
    }
}
