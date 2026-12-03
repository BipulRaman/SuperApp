package com.example.superapp.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.drawable.Drawable
import android.text.InputFilter
import android.text.InputType
import android.view.LayoutInflater
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.superapp.R
import com.example.superapp.data.Account
import com.example.superapp.data.Accounts
import com.example.superapp.data.Site

/* The accounts' dialogs. Like SuperApp's own screens, they're dark whatever the system theme. */

private fun Activity.dialog() = AlertDialog.Builder(this, R.style.Theme_SuperApp_Dialog)

/** One row of a [choose] dialog: chip, label, what screen readers say, and what tapping it does. */
private class Choice(val icon: Drawable, val label: String, val description: String, val onPick: () -> Unit)

/** A dialog listing [choices] as drawer-style rows; tapping one closes it and runs its action. */
private fun Activity.choose(title: String, message: String, choices: List<Choice>): AlertDialog {
    val builder = dialog()
        .setTitle(title)
        .setMessage(message)
        .setNegativeButton(android.R.string.cancel, null)
    val context = builder.context
    val list = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, context.dp(8), 0, context.dp(8))
    }
    val dialog = builder.setView(list).create()
    val inflater = LayoutInflater.from(context)
    for (choice in choices) {
        val row = inflater.inflate(R.layout.drawer_item, list, false)
        row.findViewById<ImageView>(R.id.icon).setImageDrawable(choice.icon)
        row.findViewById<TextView>(R.id.label).text = choice.label
        row.contentDescription = choice.description
        row.setOnClickListener {
            dialog.dismiss()
            choice.onPick()
        }
        list.addView(row)
    }
    dialog.show()
    return dialog
}

/** "Add account": asks which of [sites] gets the new account; [onPick] gets the one tapped. */
internal fun Activity.pickSiteForAccount(sites: List<Site>, onPick: (Site) -> Unit) {
    val choices = sites.map { site -> Choice(siteChip(site), site.name, site.name) { onPick(site) } }
    choose(getString(R.string.add_account), getString(R.string.add_account_message), choices)
}

/**
 * Asks which of [site]'s [accounts] opens [link] (shown as is), a link another app sent; [onPick]
 * gets the one tapped. Returns the dialog, so a newer link can replace it.
 */
internal fun Activity.pickAccountForLink(site: Site, link: String, accounts: List<Account>, onPick: (Account) -> Unit): AlertDialog {
    val choices = accounts.map { account ->
        Choice(accountChip(account), accountLabel(account) ?: site.name, accountTitle(account)) { onPick(account) }
    }
    return choose(getString(R.string.link_account_title, site.name), link, choices)
}

/** An account's menu, under its name: [actions] by label. */
internal fun Activity.showAccountMenu(account: Account, actions: List<Pair<String, () -> Unit>>) {
    dialog()
        .setTitle(accountTitle(account))
        .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
        .show()
}

/**
 * Edits [account]'s nickname, starting from what it's called now ("Account 2", or its nickname),
 * selected so typing replaces it. [onNickname] gets the new nickname: empty when the field is
 * cleared or left at the default name, which brings that name back.
 */
internal fun Activity.askNickname(account: Account, onNickname: (String) -> Unit) {
    val builder = dialog()
    val context = builder.context
    val default = defaultAccountLabel(account)
    val input = EditText(context).apply {
        setText(account.nickname.ifEmpty { default })
        setSelectAllOnFocus(true)
        hint = default
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        imeOptions = EditorInfo.IME_ACTION_DONE
        filters = arrayOf(InputFilter.LengthFilter(Accounts.MAX_NICKNAME_LENGTH))
    }
    val frame = FrameLayout(context).apply {
        setPadding(context.dp(20), context.dp(8), context.dp(20), 0)
        addView(input)
    }
    fun save() = onNickname(input.text.toString().trim().takeIf { it != default }.orEmpty())
    val dialog = builder
        .setTitle(getString(R.string.account_nickname_title, account.site.name, account.number))
        .setView(frame)
        .setPositiveButton(R.string.account_save) { _, _ -> save() }
        .setNegativeButton(android.R.string.cancel, null)
        .create()
    input.setOnEditorActionListener { _, action, _ ->
        if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
        dialog.dismiss()
        save()
        true
    }
    input.requestFocus()
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    dialog.show()
}

/** Asks before removing [account], which signs it out and deletes its data. */
internal fun Activity.confirmRemoveAccount(account: Account, onRemove: () -> Unit) {
    dialog()
        .setTitle(getString(R.string.account_remove_title, accountTitle(account)))
        .setMessage(R.string.account_remove_message)
        .setPositiveButton(R.string.account_remove_confirm) { _, _ -> onRemove() }
        .setNegativeButton(android.R.string.cancel, null)
        .show()
}

/** Explains that this WebView can't keep accounts apart, so added accounts can't be used. */
internal fun Activity.explainAccountsUnsupported() {
    dialog()
        .setMessage(R.string.accounts_unsupported)
        .setPositiveButton(android.R.string.ok, null)
        .show()
}
