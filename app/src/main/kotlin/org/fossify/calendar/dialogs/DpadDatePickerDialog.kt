package org.fossify.calendar.dialogs

import android.app.Activity
import android.text.format.DateFormat
import android.view.ViewGroup
import com.shawnlin.numberpicker.NumberPicker
import org.fossify.calendar.databinding.DialogDpadDatePickerBinding
import org.fossify.calendar.helpers.dpadDateLabel
import org.fossify.calendar.helpers.setupDpadSaveCancelRows
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.setupDialogStuff
import org.joda.time.DateTime

/**
 * A date picked with the keys: day, month and year columns in the phone's order, see [KeypadNumberColumns] (↑ / ↓
 * change, digits type, OK or → move on, after the last column to Save). Replaces Android's touch date pickers.
 */
class DpadDatePickerDialog(
    val activity: Activity,
    initialDate: DateTime,
    titleId: Int = 0,
    val callback: (date: DateTime) -> Unit,
) {
    private val binding = DialogDpadDatePickerBinding.inflate(activity.layoutInflater)

    init {
        binding.apply {
            val textColor = activity.getProperTextColor()
            listOf(datePickerDay, datePickerMonth, datePickerYear).forEach {
                it.textColor = textColor
                it.selectedTextColor = textColor
                it.dividerColor = textColor
            }
            datePickerLabel.setTextColor(textColor)
            // the year without a thousands separator (2026, not 2,026)
            datePickerYear.formatter = NumberPicker.Formatter { it.toString() }

            datePickerYear.value = initialDate.year.coerceIn(datePickerYear.minValue, datePickerYear.maxValue)
            datePickerMonth.value = initialDate.monthOfYear
            updateDayRange()
            datePickerDay.value = initialDate.dayOfMonth
            updateLabel()

            datePickerMonth.setOnValueChangedListener { _, _, _ -> dateChanged() }
            datePickerYear.setOnValueChangedListener { _, _, _ -> dateChanged() }
            datePickerDay.setOnValueChangedListener { _, _, _ -> updateLabel() }

            // the columns in the phone's order, e.g. day, month, year
            val byLetter = mapOf('d' to datePickerDay, 'M' to datePickerMonth, 'y' to datePickerYear)
            val inOrder = DateFormat.getDateFormatOrder(activity).toList().mapNotNull { letter -> byLetter[letter] }
            val ordered = if (inOrder.size == byLetter.size) inOrder else byLetter.values.toList()
            val holder = datePickerHolder as ViewGroup
            holder.removeAllViews()
            ordered.forEach { holder.addView(it) }

            activity.getAlertDialogBuilder().apply {
                activity.setupDialogStuff(root, this, titleId) { alertDialog ->
                    val saveRow = setupDpadSaveCancelRows(
                        rows = datePickerRows.root,
                        onCancel = alertDialog::dismiss,
                        onSave = {
                            callback(pickedDate())
                            alertDialog.dismiss()
                        }
                    )
                    val keypad = KeypadNumberColumns(ordered) { saveRow }
                    keypad.focusFirst()
                    alertDialog.setOnKeyListener { _, keyCode, event -> keypad.onKey(alertDialog.currentFocus, keyCode, event) }
                }
            }
        }
    }

    private fun dateChanged() {
        updateDayRange()
        updateLabel()
    }

    /** 28–31 days, the picked day stays when the month has it. */
    private fun updateDayRange() {
        val days = DateTime(binding.datePickerYear.value, binding.datePickerMonth.value, 1, 0, 0).dayOfMonth().maximumValue
        binding.datePickerDay.maxValue = days
    }

    private fun updateLabel() {
        binding.datePickerLabel.text = activity.dpadDateLabel(pickedDate())
    }

    private fun pickedDate(): DateTime = binding.run {
        DateTime(datePickerYear.value, datePickerMonth.value, 1, 0, 0).withDayOfMonth(
            datePickerDay.value.coerceAtMost(DateTime(datePickerYear.value, datePickerMonth.value, 1, 0, 0).dayOfMonth().maximumValue)
        )
    }
}
