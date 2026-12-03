package com.example.superapp.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import com.example.superapp.R
import com.example.superapp.data.Account
import com.example.superapp.ui.accountBadge
import com.example.superapp.ui.accountLabel
import com.example.superapp.ui.accountTitle
import com.example.superapp.ui.addChip
import com.example.superapp.ui.dp
import com.example.superapp.ui.siteBackground
import com.example.superapp.ui.titleWithDetail

/**
 * The home grid: a short card per account (TileLayout), two per row, so the sites fit without
 * scrolling, with a dot on those already loaded, and "Add account" under it ([onAdd]). A site's
 * accounts sit together, and when it has several, each tile shows its account's number and name
 * ("Account 2", or its nickname), with a pencil that edits the nickname ([onEditNickname]).
 * Long-pressing a tile opens its account's menu ([onMenu]).
 */
class HomeScreen(
    private val view: View,
    private val onOpen: (Account) -> Unit,
    private val onMenu: (Account) -> Unit,
    private val onEditNickname: (Account) -> Unit,
    onAdd: () -> Unit,
) {

    private val grid: LinearLayout = view.findViewById(R.id.grid)
    private val tiles = LinkedHashMap<Account, View>()

    init {
        val context = view.context
        view.findViewById<TextView>(R.id.add_account).apply {
            text = context.titleWithDetail(context.getString(R.string.add_account), context.getString(R.string.add_account_detail))
            setCompoundDrawablesRelative(context.addChip(), null, null, null)
            setOnClickListener { onAdd() }
        }
    }

    var isVisible: Boolean
        get() = view.visibility == View.VISIBLE
        set(value) {
            view.visibility = if (value) View.VISIBLE else View.GONE
        }

    /** Lays out a tile for each of [accounts], in order. */
    fun showAccounts(accounts: List<Account>) {
        val context = view.context
        val inflater = LayoutInflater.from(context)
        val gap = context.dp(12)
        grid.removeAllViews()
        tiles.clear()
        accounts.chunked(2).forEachIndexed { rowIndex, rowAccounts ->
            val row = LinearLayout(context)
            rowAccounts.forEachIndexed { column, account ->
                val tile = inflater.inflate(R.layout.tile, row, false)
                bind(tile, account)
                row.addView(tile, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (column == 0) marginEnd = gap })
            }
            if (rowAccounts.size == 1) row.addView(Space(context), LinearLayout.LayoutParams(0, 0, 1f))
            grid.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (rowIndex > 0) topMargin = gap })
        }
    }

    /** Marks the tiles of accounts that are loaded in the background (reopening those is instant). */
    fun showOpen(isOpen: (Account) -> Boolean) {
        for ((account, tile) in tiles) {
            val open = isOpen(account)
            val title = view.context.accountTitle(account)
            tile.findViewById<View>(R.id.live).visibility = if (open) View.VISIBLE else View.GONE
            tile.contentDescription = if (open) view.context.getString(R.string.cd_site_open, title) else title
        }
    }

    private fun bind(tile: View, account: Account) {
        val context = tile.context
        val site = account.site
        tile.background = context.siteBackground(site, radiusDp = 20, sheen = true)
        tile.contentDescription = context.accountTitle(account)
        if (site.icon != 0) {
            tile.findViewById<ImageView>(R.id.glyph).setImageResource(site.icon)
        } else {
            tile.findViewById<View>(R.id.glyph).visibility = View.GONE
            tile.findViewById<TextView>(R.id.initial).apply {
                visibility = View.VISIBLE
                text = site.initial
            }
        }
        tile.findViewById<TextView>(R.id.name).text = site.name
        val label = context.accountLabel(account)
        tile.findViewById<TextView>(R.id.account).apply {
            text = label
            visibility = if (label != null) View.VISIBLE else View.GONE
        }
        if (label != null) {
            tile.findViewById<View>(R.id.edit).apply {
                contentDescription = context.getString(R.string.cd_edit_nickname, context.accountTitle(account))
                setOnClickListener { onEditNickname(account) }
                visibility = View.VISIBLE
            }
        }
        if (account.hasSiblings) {
            tile.findViewById<View>(R.id.badge).apply {
                background = context.accountBadge(account)
                visibility = View.VISIBLE
            }
        }
        tile.setOnClickListener { onOpen(account) }
        tile.setOnLongClickListener {
            onMenu(account)
            true
        }
        tiles[account] = tile
    }
}
