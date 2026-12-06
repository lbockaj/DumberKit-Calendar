package org.fossify.calendar.adapters

import android.util.TypedValue
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import org.fossify.calendar.R
import org.fossify.calendar.extensions.config
import org.fossify.calendar.helpers.DpadEventRow
import org.fossify.calendar.helpers.applyDpadFocusHighlight
import org.fossify.calendar.helpers.dpadEventTime
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.getTextSize
import org.fossify.commons.views.MyTextView

/** The events of the keypad lists, OK opens one, held OK shows its actions. The days are drawn by SectionHeaders. */
class DpadEventsAdapter(
    private val onClick: (DpadEventRow) -> Unit,
    private val onLongClick: (DpadEventRow) -> Unit
) : ListAdapter<DpadEventRow, RecyclerView.ViewHolder>(DIFF) {

    override fun getItemViewType(position: Int) = R.layout.item_dpad_event

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_dpad_event, parent, false)
        view.applyDpadFocusHighlight()
        return object : RecyclerView.ViewHolder(view) {}
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val row = getItem(position)
        val event = row.event
        val view = holder.itemView
        val context = view.context
        val textColor = context.getProperTextColor()
        // like the lists of the other DumberKit apps: the title at the font size of the settings, the details smaller
        val fontSize = context.getTextSize()
        val title = view.findViewById<MyTextView>(R.id.dpad_event_title).apply {
            text = event.title.ifBlank { context.getString(R.string.event) }
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, fontSize)
        }
        val details = view.findViewById<MyTextView>(R.id.dpad_event_details).apply {
            text = listOf(context.dpadEventTime(event), event.location.trim()).filter { it.isNotEmpty() }.joinToString(" · ")
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, fontSize * 0.8f)
        }
        view.findViewById<ImageView>(R.id.dpad_event_color).applyColorFilter(event.color)
        view.findViewById<ImageView>(R.id.dpad_event_repeat).apply {
            beVisibleIf(event.repeatInterval > 0)
            applyColorFilter(textColor)
        }
        // every row equally tall, also with a bigger font
        view.minimumHeight = view.paddingTop + view.paddingBottom + title.lineHeight + details.lineHeight
        view.alpha = if (context.config.dimPastEvents && event.isPastEvent) PAST_EVENT_ALPHA else 1f

        view.setOnClickListener { onClick(row) }
        // held OK (or the center key): Android turns it into a long click
        view.setOnLongClickListener {
            onLongClick(row)
            true
        }
    }

    companion object {
        private const val PAST_EVENT_ALPHA = 0.5f

        private val DIFF = object : DiffUtil.ItemCallback<DpadEventRow>() {
            override fun areItemsTheSame(old: DpadEventRow, new: DpadEventRow) = old.key == new.key

            override fun areContentsTheSame(old: DpadEventRow, new: DpadEventRow) = old == new
        }
    }
}
