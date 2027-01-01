package io.github.klmguy.resolutiontracker

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** The whole year, one cell per day. Tap a day to open it. */
class YearCalendarView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    var onSelect: (LocalDate) -> Unit = {}

    private val textColor = context.obtainStyledAttributes(intArrayOf(android.R.attr.textColorPrimary))
        .run { getColor(0, 0).also { recycle() } }
    private val green = context.getColor(R.color.done)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = textColor
    }

    private var year = calendarYear(LocalDate.now())
    private var columns = 3
    private var layout = newLayout()
    private var state = State()
    private var selected = LocalDate.now()
    private var today = LocalDate.now()
    private val cell get() = width / layout.width

    private val taps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val date = layout.dayAt(e.x / cell, e.y / cell)
            if (date != null && date <= today) {
                performClick()
                onSelect(date)
            }
            return true
        }
    })

    private fun newLayout() =
        CalendarLayout(year, WeekFields.of(Locale.getDefault()).firstDayOfWeek, columns)

    fun update(state: State, selected: LocalDate, today: LocalDate) {
        if (year != calendarYear(selected)) {
            year = calendarYear(selected)
            layout = newLayout()
        }
        this.state = state
        this.selected = selected
        this.today = today
        contentDescription = context.getString(R.string.calendar, year)
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val available = MeasureSpec.getSize(widthSpec)
        val density = resources.displayMetrics.density
        val wanted = if (available >= 440 * density) 4 else 3
        if (columns != wanted) {
            columns = wanted
            layout = newLayout()
        }
        // Fill a phone's width, but do not grow past a comfortable size on a tablet.
        val size = minOf(available / layout.width, MAX_CELL_DP * density)
        setMeasuredDimension((size * layout.width).toInt(), (size * layout.height).toInt())
    }

    override fun onTouchEvent(event: MotionEvent) = taps.onTouchEvent(event) || super.onTouchEvent(event)

    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(canvas: Canvas) {
        val size = cell
        val gap = size * 0.06f
        val radius = size * 0.2f

        text.color = textColor
        text.textAlign = Paint.Align.LEFT
        text.textSize = size * 0.85f
        for ((date, x, y) in layout.months) {
            val name = date.month.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault())
            canvas.drawText(name, x * size + gap, (y + 1) * size, text)
        }

        text.textAlign = Paint.Align.CENTER
        text.textSize = size * 0.55f
        outline.strokeWidth = size * 0.1f
        for ((date, x, y) in layout.days) {
            val done = state.doneCount(date)
            fill.color = if (done > 0) green else textColor
            fill.alpha = when {
                done > 0 -> intArrayOf(0, 80, 150, 255)[done]
                date > today -> 10
                else -> 35
            }
            val left = x * size + gap
            val top = y * size + gap
            val right = (x + 1) * size - gap
            val bottom = (y + 1) * size - gap
            canvas.drawRoundRect(left, top, right, bottom, radius, radius, fill)
            if (date == selected) canvas.drawRoundRect(left, top, right, bottom, radius, radius, outline)
            text.color = if (done == Habit.entries.size) 0xFFFFFFFF.toInt() else textColor
            text.alpha = if (date > today) 110 else 255
            canvas.drawText(
                date.dayOfMonth.toString(), (x + 0.5f) * size, (y + 0.7f) * size, text
            )
        }
    }

    private companion object {
        const val MAX_CELL_DP = 24
    }
}
