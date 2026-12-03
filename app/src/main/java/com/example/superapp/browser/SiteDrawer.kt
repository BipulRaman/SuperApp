package com.example.superapp.browser

import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.superapp.R
import com.example.superapp.data.Account
import com.example.superapp.ui.accountChip
import com.example.superapp.ui.accountLabel
import com.example.superapp.ui.accountTitle
import com.example.superapp.ui.addChip
import com.example.superapp.ui.dp
import com.example.superapp.ui.homeChip
import com.example.superapp.ui.linkChip

/**
 * The site screen's menu: Home, every account and "Add account", sliding in over the page from
 * the start edge, with the app [version] at the bottom. The current account is highlighted and
 * loaded ones carry a dot, so switching is one tap; an account with a label ("Account 2", or its
 * nickname) has a pencil that edits the nickname ([onEditNickname]), and long-pressing an account
 * opens its menu ([onAccountMenu]). It closes on a pick, a tap outside it, or back.
 *
 * With [linkApproval] (Android 12+), an "Open links in SuperApp" row above the version shows
 * whether the sites' links open here and leads to [onLinkSettings].
 */
class SiteDrawer(
    private val layer: View,
    version: String,
    private val covered: View,
    private val onHome: () -> Unit,
    private val onAccount: (Account) -> Unit,
    private val onAccountMenu: (Account) -> Unit,
    private val onEditNickname: (Account) -> Unit,
    onAddAccount: () -> Unit,
    private val linkApproval: (() -> LinkApproval)? = null,
    onLinkSettings: () -> Unit = {},
) {
    private val panel: View = layer.findViewById(R.id.drawer)
    private val scrim: View = layer.findViewById(R.id.drawer_scrim)
    private val items: LinearLayout = layer.findViewById(R.id.drawer_items)
    private val inflater = LayoutInflater.from(layer.context)
    private val rows = LinkedHashMap<Account, View>()
    private val linkRow: View?

    // What open() was given, to mark rows rebuilt while the drawer is open (a nickname edited there).
    private var current: Account? = null
    private var isLoaded: (Account) -> Boolean = { false }

    var isOpen = false
        private set

    init {
        val context = layer.context
        items.addView(row(items, context.getString(R.string.menu_home), context.homeChip()) { pick(onHome) })
        items.addView(row(items, context.getString(R.string.add_account), context.addChip()) { pick(onAddAccount) })
        linkRow = linkApproval?.let {
            val footer = layer.findViewById<LinearLayout>(R.id.drawer_links)
            footer.visibility = View.VISIBLE
            row(footer, context.getString(R.string.links_title), context.linkChip()) { pick(onLinkSettings) }
                .also(footer::addView)
        }
        layer.findViewById<TextView>(R.id.drawer_version).text = context.getString(R.string.version, version)
        context.getDrawable(R.mipmap.ic_launcher)?.let { icon ->
            icon.setBounds(0, 0, context.dp(40), context.dp(40))
            layer.findViewById<TextView>(R.id.drawer_title).setCompoundDrawablesRelative(icon, null, null, null)
        }
        scrim.setOnClickListener { close() }
    }

    /** Lists [accounts], in order, between Home and "Add account". */
    fun showAccounts(accounts: List<Account>) {
        val context = layer.context
        rows.values.forEach(items::removeView)
        rows.clear()
        for (account in accounts) {
            val row = row(items, account.site.name, context.accountChip(account)) { pick { onAccount(account) } }
            context.accountLabel(account)?.let { label ->
                row.findViewById<TextView>(R.id.detail).apply {
                    text = label
                    visibility = View.VISIBLE
                }
                // The drawer stays open, so the new nickname shows right where it was edited.
                row.findViewById<View>(R.id.edit).apply {
                    contentDescription = context.getString(R.string.cd_edit_nickname, context.accountTitle(account))
                    setOnClickListener { onEditNickname(account) }
                    visibility = View.VISIBLE
                }
            }
            row.setOnLongClickListener {
                pick { onAccountMenu(account) }
                true
            }
            items.addView(row, items.childCount - 1)
            rows[account] = row
        }
        if (isOpen) markRows()
    }

    /** Opens the drawer, highlighting [current] and marking the accounts [isLoaded] reports. */
    fun open(current: Account?, isLoaded: (Account) -> Boolean) {
        if (isOpen) return
        isOpen = true
        this.current = current
        this.isLoaded = isLoaded
        markRows()
        showLinkApproval()
        val width = panelWidth()
        panel.layoutParams = panel.layoutParams.apply { this.width = width }
        layer.visibility = View.VISIBLE
        covered.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        panel.translationX = hiddenOffset(width)
        scrim.alpha = 0f
        panel.animate().translationX(0f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
        scrim.animate().alpha(1f).setDuration(220).start()
    }

    fun close(animate: Boolean = true) {
        if (!isOpen) return
        isOpen = false
        covered.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        if (!animate) {
            panel.animate().cancel()
            scrim.animate().cancel()
            layer.visibility = View.GONE
            return
        }
        panel.animate().translationX(hiddenOffset(panel.layoutParams.width)).setDuration(180)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction { if (!isOpen) layer.visibility = View.GONE }
            .start()
        scrim.animate().alpha(0f).setDuration(180).start()
    }

    /** Closes first, so the drawer slides away over the screen the pick leads to. */
    private fun pick(action: () -> Unit) {
        close()
        action()
    }

    /** Highlights the current account's row and marks the loaded ones (see [open]). */
    private fun markRows() {
        for ((account, row) in rows) {
            val loaded = isLoaded(account)
            val title = layer.context.accountTitle(account)
            row.isSelected = account === current
            row.findViewById<View>(R.id.live).visibility = if (loaded) View.VISIBLE else View.GONE
            row.contentDescription = if (loaded) layer.context.getString(R.string.cd_site_open, title) else title
        }
    }

    /** Refreshed on every open: the user may have changed it in Android's settings meanwhile. */
    private fun showLinkApproval() {
        val row = linkRow ?: return
        val approval = linkApproval?.invoke() ?: return
        val context = layer.context
        val title = context.getString(R.string.links_title)
        val state = context.getString(
            when (approval) {
                LinkApproval.OFF -> R.string.links_off
                LinkApproval.SOME -> R.string.links_some
                LinkApproval.ALL -> R.string.links_on
            },
        )
        row.findViewById<TextView>(R.id.detail).apply {
            text = state
            visibility = View.VISIBLE
        }
        row.contentDescription = "$title, $state"
    }

    /** Material's drawer width: the screen minus a 56dp margin to tap outside it, at most 304dp. */
    private fun panelWidth(): Int {
        val context = layer.context
        val parent = layer.parent as View
        val available = (parent.width - parent.paddingLeft - parent.paddingRight)
            .takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels
        return minOf(context.dp(304), available - context.dp(56))
    }

    private fun hiddenOffset(width: Int): Float =
        if (layer.layoutDirection == View.LAYOUT_DIRECTION_RTL) width.toFloat() else -width.toFloat()

    private fun row(parent: ViewGroup, label: String, icon: Drawable, onClick: () -> Unit): View =
        inflater.inflate(R.layout.drawer_item, parent, false).apply {
            findViewById<ImageView>(R.id.icon).setImageDrawable(icon)
            findViewById<TextView>(R.id.label).text = label
            contentDescription = label
            setOnClickListener { onClick() }
        }
}
