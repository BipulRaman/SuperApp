package com.example.superapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import com.example.superapp.R
import com.example.superapp.data.Account

/*
 * When a site has several accounts, each of them is marked with its number on a dot of its own
 * color (home tile, drawer row, toolbar) and named: by its nickname, else "Account 2". A site's
 * only account looks just like the site.
 */

/** Badge colors by account number (1 to 9): told apart easily, and white reads well on each. */
internal val ACCOUNT_COLORS = intArrayOf(
    0xFF64748B.toInt(), // slate
    0xFFB45309.toInt(), // amber
    0xFF047857.toInt(), // emerald
    0xFFBE185D.toInt(), // pink
    0xFF7C3AED.toInt(), // violet
    0xFF0E7490.toInt(), // cyan
    0xFFDC2626.toInt(), // red
    0xFF4D7C0F.toInt(), // lime
    0xFFC2410C.toInt(), // orange
)

/**
 * The account's own name: its nickname, else "Account 2" when its site has several accounts; null
 * for a site's only account without a nickname (it's simply "Facebook").
 */
internal fun Context.accountLabel(account: Account): String? = when {
    account.nickname.isNotEmpty() -> account.nickname
    account.hasSiblings -> defaultAccountLabel(account)
    else -> null
}

/** What the account is called without a nickname: "Account 2". */
internal fun Context.defaultAccountLabel(account: Account): String = getString(R.string.account_number, account.number)

/** The account's full name, as the toolbar and screen readers give it: "Facebook" or "Facebook · Work". */
internal fun Context.accountTitle(account: Account): String =
    accountLabel(account)?.let { getString(R.string.account_title, account.site.name, it) } ?: account.site.name

/** The account's number on a dot of its color. */
internal fun Context.accountBadge(account: Account): AccountBadge =
    AccountBadge(account.number, ACCOUNT_COLORS[(account.number - 1) % ACCOUNT_COLORS.size], getColor(R.color.bg))

/** The site's chip, with the account's badge in its corner when its site has several accounts. */
internal fun Context.accountChip(account: Account): Drawable {
    val chip = siteChip(account.site)
    if (!account.hasSiblings) return chip
    return LayerDrawable(arrayOf(chip, accountBadge(account))).apply {
        setLayerSize(1, dp(13), dp(13))
        setLayerGravity(1, Gravity.BOTTOM or Gravity.END)
        setBounds(chip.bounds)
    }
}

/** [number] in white on a dot of [color], ringed with [ringColor] so it stands out on any site's colors. */
internal class AccountBadge(val number: Int, color: Int, ringColor: Int) : Drawable() {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = ringColor }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val digit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val paints = listOf(ring, dot, digit)

    override fun draw(canvas: Canvas) {
        val radius = minOf(bounds.width(), bounds.height()) / 2f
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        canvas.drawCircle(x, y, radius, ring)
        canvas.drawCircle(x, y, radius * 0.82f, dot)
        digit.textSize = radius * 1.1f
        canvas.drawText(number.toString(), x, y - (digit.descent() + digit.ascent()) / 2, digit)
    }

    override fun setAlpha(alpha: Int) {
        for (paint in paints) paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        for (paint in paints) paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
