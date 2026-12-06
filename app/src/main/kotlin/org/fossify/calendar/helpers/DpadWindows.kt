package org.fossify.calendar.helpers

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.NumberPicker
import android.widget.ScrollView
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.tabs.TabLayout
import org.fossify.commons.extensions.adjustAlpha
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.helpers.PROTECTION_PATTERN
import org.fossify.commons.views.MyDialogViewPager
import org.fossify.calendar.R

/**
 * Dialogs from Commons (radio lists, sort options, alarm sounds…) were made for touch: their rows don't show the
 * focus and the focus starts on a button. Every new dialog window is prepared once (see NoTouch.kt): clickable rows
 * get the focus highlight, and if nothing else was focused yet, the checked option (or the first row) gets the focus.
 * Dialog buttons keep their own style, our own dialogs set up their focus themselves.
 */
fun prepareWindowForKeys(root: View) {
    prepareSecurityDialog(root)
    val rows = ArrayList<View>()
    fun collect(view: View) {
        if (!view.isShown) {
            return
        }

        // lists, pickers and popup menus handle their own items
        if (view is AbsListView || view is RecyclerView || view is NumberPicker) {
            return
        }

        // radio buttons and checkboxes are buttons too, the dialog's own buttons are not rows
        val isDialogButton = view is Button && view !is CompoundButton
        // the focused dialog button: frame in the app's primary color (the dialog theme's one was too pale to see) and
        // the text color, its label in the primary color was hard to read on the tinted background
        if (isDialogButton && view is MaterialButton && view.getTag(R.id.dpad_focus_prepared) == null) {
            view.setTag(R.id.dpad_focus_prepared, true)
            val focusedState = arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf())
            val primary = view.context.getProperPrimaryColor()
            view.setTextColor(ColorStateList(focusedState, intArrayOf(view.context.getProperTextColor(), view.currentTextColor)))
            view.strokeColor = ColorStateList(focusedState, intArrayOf(primary, Color.TRANSPARENT))
            view.backgroundTintList = ColorStateList(focusedState, intArrayOf(primary.adjustAlpha(0.3f), Color.TRANSPARENT))
        }
        if (view.isClickable && !isDialogButton && view !is EditText && view.getTag(R.id.dpad_focus_prepared) == null) {
            rows.add(view)
        }

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collect(view.getChildAt(i))
            }
        }
    }
    collect(root)

    rows.forEach {
        it.setTag(R.id.dpad_focus_prepared, true)
        it.isFocusable = true
        it.applyDpadFocusHighlight()
    }

    val focused = root.findFocus()
    // the dialog's scroll container can take the focus first (unit list), it doesn't show where the keys are
    if (focused == null || focused is Button || focused is ScrollView || focused is NestedScrollView) {
        val target = rows.firstOrNull { it is CompoundButton && it.isChecked } ?: rows.firstOrNull()
        target?.requestFocus()
    }
}

/**
 * Commons' password dialog (locking, protecting the app): only PIN, a pattern can't be drawn with keys. The PIN tab has
 * no number pad (layout/tab_pin.xml), the keypad's digits press its hidden buttons, Delete clears the last one and OK
 * on the PIN line confirms.
 */
private fun prepareSecurityDialog(root: View) {
    val tabs = root.findViewById<TabLayout>(org.fossify.commons.R.id.dialog_tab_layout) ?: return
    if (root.getTag(R.id.dpad_security_prepared) != null) {
        return
    }

    root.setTag(R.id.dpad_security_prepared, true)
    // a new password: the pattern tab stays (the dialog maps tabs to pages by position) but is hidden; unlocking shows
    // only the tab of the saved type, a pattern from an older version can still be drawn
    if (tabs.isVisible) {
        val pattern = root.context.getString(org.fossify.commons.R.string.pattern)
        val pin = root.context.getString(org.fossify.commons.R.string.pin)
        val allTabs = (0 until tabs.tabCount).mapNotNull { tabs.getTabAt(it) }
        allTabs.firstOrNull { it.text == pattern }?.view?.beGone()
        allTabs.firstOrNull { it.text == pin }?.select()
        root.findViewById<MyDialogViewPager>(org.fossify.commons.R.id.dialog_tab_view_pager)?.allowSwiping = false
        // just PIN, no biometrics on this phone
        if (allTabs.count { it.text != pattern } <= 1) {
            tabs.beGone()
        }
    }

    // the pages are usually there already, else the pager creates them on its first layout
    if (!prepareSecurityPages(root)) {
        root.postDelayed({ prepareSecurityPages(root) }, PIN_PAGES_DELAY_MS)
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        // digits aren't handled by the PIN line or the dialog, so they arrive here
        root.addOnUnhandledKeyEventListener { _, event ->
            val button = when (event.keyCode) {
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> PIN_BUTTONS[event.keyCode - KeyEvent.KEYCODE_0]
                KeyEvent.KEYCODE_DEL -> org.fossify.commons.R.id.pin_c
                else -> return@addOnUnhandledKeyEventListener false
            }
            val field = root.findViewById<View>(org.fossify.commons.R.id.pin_lock_current_pin)
            if (field?.isShown != true) {
                return@addOnUnhandledKeyEventListener false
            }
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                root.findViewById<View>(button)?.performClick()
            }
            true
        }
    }
}

private const val PIN_PAGES_DELAY_MS = 200L

/** The PIN line confirms with OK and takes the focus; false if the PIN page doesn't exist yet. */
private fun prepareSecurityPages(root: View): Boolean {
    val field = root.findViewById<View>(org.fossify.commons.R.id.pin_lock_current_pin) ?: return false
    val pager = root.findViewById<MyDialogViewPager>(org.fossify.commons.R.id.dialog_tab_view_pager)
    // the pager is as tall as its tallest page, the unused pattern page made the dialog fill the screen
    if (pager?.currentItem != PROTECTION_PATTERN) {
        (root.findViewById<View>(org.fossify.commons.R.id.pattern_lock_holder) as? ViewGroup)?.children?.forEach { it.beGone() }
    }

    field.setTag(R.id.dpad_focus_prepared, true)
    field.backgroundTintList = ColorStateList.valueOf(root.context.getProperPrimaryColor())
    field.setOnClickListener { root.findViewById<View>(org.fossify.commons.R.id.pin_ok)?.performClick() }
    if (field.isShown) {
        field.requestFocus()
    }
    return true
}

private val PIN_BUTTONS = intArrayOf(
    org.fossify.commons.R.id.pin_0, org.fossify.commons.R.id.pin_1, org.fossify.commons.R.id.pin_2,
    org.fossify.commons.R.id.pin_3, org.fossify.commons.R.id.pin_4, org.fossify.commons.R.id.pin_5,
    org.fossify.commons.R.id.pin_6, org.fossify.commons.R.id.pin_7, org.fossify.commons.R.id.pin_8,
    org.fossify.commons.R.id.pin_9
)
