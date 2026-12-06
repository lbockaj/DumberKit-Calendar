package org.fossify.calendar.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import org.fossify.calendar.extensions.config
import org.fossify.calendar.helpers.Formatter
import org.fossify.calendar.helpers.isWeekend
import org.fossify.commons.extensions.adjustAlpha
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.joda.time.DateTime
import java.text.DateFormatSymbols
import kotlin.math.min

/**
 * A month for the keys: the arrows move the selected day (← / → a day, ↑ / ↓ a week, also into the next or previous
 * month), OK opens it. Today has a ring, days with events up to three dots in the calendars' colors, the days of other
 * months are dimmed. Drawn here, no touch.
 */
class DpadMonthView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    /** The selected day, at the start of the day; the month shown is the one of this day. */
    var selectedDay: DateTime = DateTime().withTimeAtStartOfDay()
        private set

    /** Colors of the events of each day (by day code) of the shown month and its edges. */
    var eventColors: Map<String, List<Int>> = emptyMap()
        set(value) {
            field = value
            invalidate()
        }

    var onSelectedDayChanged: ((day: DateTime, monthChanged: Boolean) -> Unit)? = null
    var onDayOpened: ((day: DateTime) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cell = RectF()

    init {
        isFocusable = true
        defaultFocusHighlightEnabled = false
    }

    fun selectDay(day: DateTime) {
        val newDay = day.withTimeAtStartOfDay()
        val monthChanged = newDay.year != selectedDay.year || newDay.monthOfYear != selectedDay.monthOfYear
        selectedDay = newDay
        invalidate()
        onSelectedDayChanged?.invoke(selectedDay, monthChanged)
    }

    /** The first day in the grid: the start of the week of the month's first day. */
    fun firstShownDay(): DateTime {
        val firstOfMonth = selectedDay.withDayOfMonth(1)
        val shift = Math.floorMod(firstOfMonth.dayOfWeek - context.config.firstDayOfWeek, 7)
        return firstOfMonth.minusDays(shift)
    }

    fun lastShownDay(): DateTime = firstShownDay().plusDays(ROWS * 7 - 1)

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val days = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (layoutDirection == LAYOUT_DIRECTION_RTL) 1 else -1
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (layoutDirection == LAYOUT_DIRECTION_RTL) -1 else 1
            KeyEvent.KEYCODE_DPAD_UP -> -7
            KeyEvent.KEYCODE_DPAD_DOWN -> 7
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> return true
            else -> return super.onKeyDown(keyCode, event)
        }
        selectDay(selectedDay.plusDays(days))
        return true
    }

    // OK on key up, the screen it opens would otherwise get the key up
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) && !event.isCanceled) {
            onDayOpened?.invoke(selectedDay)
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val cellHeight = min(width / 7f * CELL_HEIGHT_RATIO, MAX_CELL_HEIGHT_DP * density)
        val height = (headerHeight() + cellHeight * ROWS + paddingTop + paddingBottom).toInt()
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec))
    }

    private fun headerHeight() = HEADER_HEIGHT_DP * density

    override fun onDraw(canvas: Canvas) {
        val textColor = context.getProperTextColor()
        val background = context.getProperBackgroundColor()
        val primary = readableColor(context.getProperPrimaryColor(), textColor, background)
        val weekendColor = if (context.config.highlightWeekends) context.config.highlightWeekendsColor else textColor

        val left = paddingLeft.toFloat()
        val top = paddingTop.toFloat()
        val cellWidth = (width - paddingLeft - paddingRight) / 7f
        val cellHeight = (height - paddingTop - paddingBottom - headerHeight()) / ROWS
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL

        // weekday letters
        val shortDays = DateFormatSymbols.getInstance().shortWeekdays
        headerPaint.textSize = sp(HEADER_TEXT_SP)
        headerPaint.typeface = Typeface.DEFAULT_BOLD
        for (column in 0 until 7) {
            val dayOfWeek = Math.floorMod(context.config.firstDayOfWeek - 1 + column, 7) + 1
            // Joda: 1 = Monday … 7 = Sunday, DateFormatSymbols: 1 = Sunday … 7 = Saturday
            val label = shortDays[dayOfWeek % 7 + 1].take(2)
            headerPaint.color = (if (isWeekend(dayOfWeek)) weekendColor else textColor).adjustAlpha(HEADER_ALPHA)
            val x = left + cellWidth * (if (rtl) 6 - column else column) + cellWidth / 2
            canvas.drawText(label, x, top + headerHeight() / 2 - (headerPaint.descent() + headerPaint.ascent()) / 2, headerPaint)
        }

        val todayCode = Formatter.getTodayCode()
        val selectedCode = Formatter.getDayCodeFromDateTime(selectedDay)
        val month = selectedDay.monthOfYear
        var day = firstShownDay()
        numberPaint.textSize = sp(NUMBER_TEXT_SP)
        val inset = CELL_INSET_DP * density
        val radius = CELL_RADIUS_DP * density
        for (index in 0 until ROWS * 7) {
            val row = index / 7
            val column = index % 7
            val x = left + cellWidth * (if (rtl) 6 - column else column)
            val y = top + headerHeight() + cellHeight * row
            cell.set(x + inset, y + inset, x + cellWidth - inset, y + cellHeight - inset)
            val code = Formatter.getDayCodeFromDateTime(day)
            val inMonth = day.monthOfYear == month

            if (code == selectedCode) {
                // like the focus frame of the rows: tinted with a frame in the app's color, paler without the focus
                fillPaint.color = context.getProperPrimaryColor().adjustAlpha(if (isFocused) 0.3f else 0.15f)
                canvas.drawRoundRect(cell, radius, radius, fillPaint)
                if (isFocused) {
                    strokePaint.color = context.getProperPrimaryColor()
                    strokePaint.strokeWidth = 2 * density
                    canvas.drawRoundRect(cell, radius, radius, strokePaint)
                }
            }

            val isToday = code == todayCode
            val dayColor = if (isWeekend(day.dayOfWeek)) weekendColor else textColor
            numberPaint.color = when {
                isToday -> primary
                inMonth -> dayColor
                else -> dayColor.adjustAlpha(OTHER_MONTH_ALPHA)
            }
            numberPaint.typeface = if (isToday) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            // the number in the middle of the day, so the selection frame and today's ring sit around it evenly
            val numberY = cell.centerY()
            canvas.drawText(day.dayOfMonth.toString(), cell.centerX(), numberY - (numberPaint.descent() + numberPaint.ascent()) / 2, numberPaint)

            if (isToday) {
                strokePaint.color = primary
                strokePaint.strokeWidth = 1.5f * density
                val ring = min(cell.width(), cell.height()) / 2 - 2 * density
                canvas.drawCircle(cell.centerX(), numberY, min(ring, numberPaint.textSize * RING_RATIO), strokePaint)
            }

            val colors = eventColors[code].orEmpty().distinct().take(MAX_DOTS)
            if (colors.isNotEmpty()) {
                val dotRadius = DOT_RADIUS_DP * density
                val gap = dotRadius * 3
                var dotX = cell.centerX() - gap * (colors.size - 1) / 2
                // under the number (and today's ring), inside the day
                val dotY = min(numberY + numberPaint.textSize * DOT_OFFSET_RATIO, cell.bottom - dotRadius - density)
                colors.forEach {
                    dotPaint.color = if (inMonth) it else it.adjustAlpha(OTHER_MONTH_ALPHA)
                    canvas.drawCircle(dotX, dotY, dotRadius, dotPaint)
                    dotX += gap
                }
            }
            day = day.plusDays(1)
        }
    }

    private fun sp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    /** The app's color, lightened towards the text color until it can be read (dark colors on a dark background). */
    private fun readableColor(color: Int, textColor: Int, background: Int): Int {
        var result = color
        var ratio = 0f
        while (ColorUtils.calculateContrast(result, background or 0xFF000000.toInt()) < 4.5 && ratio < 1f) {
            ratio += 0.1f
            result = ColorUtils.blendARGB(color, textColor, ratio)
        }
        return result
    }

    companion object {
        const val ROWS = 6
        private const val CELL_HEIGHT_RATIO = 0.9f
        private const val MAX_CELL_HEIGHT_DP = 48f
        private const val HEADER_HEIGHT_DP = 22f
        private const val HEADER_TEXT_SP = 11f
        private const val NUMBER_TEXT_SP = 15f
        private const val HEADER_ALPHA = 0.6f
        private const val OTHER_MONTH_ALPHA = 0.35f
        private const val CELL_INSET_DP = 1.5f
        private const val CELL_RADIUS_DP = 6f
        private const val RING_RATIO = 0.8f
        private const val DOT_OFFSET_RATIO = 1.05f
        private const val DOT_RADIUS_DP = 2f
        private const val MAX_DOTS = 3
    }
}
