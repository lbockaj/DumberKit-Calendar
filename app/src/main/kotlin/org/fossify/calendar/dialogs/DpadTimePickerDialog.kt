package org.fossify.calendar.dialogs

import android.app.Activity
import org.fossify.calendar.databinding.DialogDpadTimePickerBinding
import org.fossify.calendar.extensions.config
import org.fossify.calendar.helpers.setupDpadSaveCancelRows
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.setupDialogStuff
import java.text.DateFormatSymbols

/**
 * A time picked with the keys: hours and minutes columns (plus AM/PM in the 12-hour format), see
 * [KeypadNumberColumns]. Replaces Android's touch time pickers.
 */
class DpadTimePickerDialog(
    val activity: Activity,
    val initialMinutes: Int,
    val titleId: Int = 0,
    val callback: (hours: Int, minutes: Int) -> Unit,
) {
    private val binding = DialogDpadTimePickerBinding.inflate(activity.layoutInflater)
    private val use24Hour = activity.config.use24HourFormat

    init {
        binding.apply {
            val textColor = activity.getProperTextColor()
            arrayOf(timePickerHours, timePickerMinutes, timePickerAmPm).forEach {
                it.textColor = textColor
                it.selectedTextColor = textColor
                it.dividerColor = textColor
            }

            val hours = initialMinutes / 60
            timePickerMinutes.value = initialMinutes % 60
            if (use24Hour) {
                timePickerHours.value = hours
            } else {
                timePickerHours.minValue = 1
                timePickerHours.maxValue = 12
                timePickerHours.value = if (hours % 12 == 0) 12 else hours % 12
                timePickerAmPm.displayedValues = DateFormatSymbols.getInstance().amPmStrings
                timePickerAmPm.value = if (hours < 12) 0 else 1
                timePickerAmPm.beVisible()
            }
        }

        activity.getAlertDialogBuilder()
            .apply {
                activity.setupDialogStuff(binding.root, this, titleId) { alertDialog ->
                    val saveRow = setupDpadSaveCancelRows(
                        rows = binding.timePickerRows.root,
                        onCancel = alertDialog::dismiss,
                        onSave = {
                            dialogConfirmed()
                            alertDialog.dismiss()
                        }
                    )
                    val columns = listOf(binding.timePickerHours, binding.timePickerMinutes) +
                        listOfNotNull(binding.timePickerAmPm.takeIf { !use24Hour })
                    val keypad = KeypadNumberColumns(columns) { saveRow }
                    keypad.focusFirst()
                    alertDialog.setOnKeyListener { _, keyCode, event -> keypad.onKey(alertDialog.currentFocus, keyCode, event) }
                }
            }
    }

    private fun dialogConfirmed() {
        binding.apply {
            var hours = timePickerHours.value
            if (!use24Hour) {
                hours = hours % 12 + if (timePickerAmPm.value == 1) 12 else 0
            }
            callback(hours, timePickerMinutes.value)
        }
    }
}
