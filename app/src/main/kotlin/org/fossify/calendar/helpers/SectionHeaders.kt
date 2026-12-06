package org.fossify.calendar.helpers

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import org.fossify.calendar.R
import org.fossify.commons.extensions.adjustAlpha
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor

/**
 * A list split into sections (days of the event lists), drawn like the letters of DumberKit Contacts and the days of
 * DumberKit Messages: a small label with a thin line above the first row of each section. Drawn as a decoration, not as list items, so focus and positions work as before.
 *
 * [sectionAt] gives the section label of a list position, null for rows outside the sections (e.g. "+ New event").
 */
class SectionHeaders(private val sectionAt: (Context, Int) -> String?) : RecyclerView.ItemDecoration() {
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val linePaint = Paint()

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildAdapterPosition(view)
        outRect.top = if (header(parent.context, position) != null) headerHeight(parent) else 0
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val context = parent.context
        val dp = context.resources.displayMetrics.density
        val padding = context.resources.getDimension(R.dimen.dpad_list_row_padding_horizontal)
        textPaint.color = readableColor(context.getProperPrimaryColor(), context.getProperTextColor(), context.getProperBackgroundColor())
        textPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, context.resources.displayMetrics)
        linePaint.color = context.getProperTextColor().adjustAlpha(0.2f)
        linePaint.strokeWidth = dp

        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val label = header(context, parent.getChildAdapterPosition(child)) ?: continue
            val top = child.top + child.translationY - headerHeight(parent)
            val baseline = top + headerHeight(parent) / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(label, padding, baseline, textPaint)

            val lineStart = padding + textPaint.measureText(label) + 8 * dp
            val lineY = top + headerHeight(parent) / 2f
            canvas.drawLine(lineStart, lineY, parent.width - padding, lineY, linePaint)
        }
    }

    /** The header above this position, null when it continues the section of the row above. */
    private fun header(context: Context, position: Int): String? {
        if (position == RecyclerView.NO_POSITION) {
            return null
        }

        val label = sectionAt(context, position) ?: return null
        val previous = if (position > 0) sectionAt(context, position - 1) else null
        return if (previous != label) label else null
    }

    /** The app's color, lightened towards the text color until the small label stands out (dark green on dark). */
    private fun readableColor(color: Int, textColor: Int, background: Int): Int {
        var result = color
        var ratio = 0f
        while (ColorUtils.calculateContrast(result, background or 0xFF000000.toInt()) < 4.5 && ratio < 1f) {
            ratio += 0.1f
            result = ColorUtils.blendARGB(color, textColor, ratio)
        }
        return result
    }

    private fun headerHeight(parent: RecyclerView) = (24 * parent.resources.displayMetrics.density).toInt()
}
