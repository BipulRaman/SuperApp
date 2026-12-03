package com.example.superapp.ui

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.widget.Switch
import com.example.superapp.R

/** A row's title with a smaller, dimmer line under it saying what it does. */
internal fun Context.titleWithDetail(title: String, detail: String): CharSequence {
    val text = SpannableStringBuilder(title).append('\n')
    val start = text.length
    text.append(detail)
    text.setSpan(AbsoluteSizeSpan(13, true), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    text.setSpan(ForegroundColorSpan(getColor(R.color.text_secondary)), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    return text
}

/**
 * One of the Lite mode switches (top of the home screen and of the drawer): leaf chip, title,
 * what it does, and the switch itself, which the whole row toggles. [onChange] gets the user's
 * changes; [show] mirrors the setting without calling it back.
 */
internal class LiteToggle(private val switch: Switch, private val onChange: (Boolean) -> Unit) {
    private var showing = false

    init {
        val context = switch.context
        switch.text = context.titleWithDetail(context.getString(R.string.lite_title), context.getString(R.string.lite_detail))
        switch.setOnCheckedChangeListener { _, on ->
            switch.setCompoundDrawablesRelative(context.liteChip(on), null, null, null)
            if (!showing) onChange(on)
        }
    }

    fun show(on: Boolean) {
        showing = true
        switch.isChecked = on
        switch.setCompoundDrawablesRelative(switch.context.liteChip(on), null, null, null)
        showing = false
    }
}
