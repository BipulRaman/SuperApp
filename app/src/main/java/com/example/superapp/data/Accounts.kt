package com.example.superapp.data

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

/**
 * One account on a site, with a tab, home tile and drawer row of its own. A site's first account
 * uses WebView's default profile, where SuperApp has always kept logins; every account added to a
 * site gets a WebView profile of its own ([profile]), so its cookies, logins and site data are
 * never seen by any other account.
 */
class Account internal constructor(
    val site: Site,
    /** The WebView profile holding this account's cookies and site data; null for the site's first account. */
    val profile: String?,
    /** 1 for the site's first account; added ones take the lowest free number from 2. */
    val number: Int,
    nickname: String = "",
) {
    /** What the user calls it ("Work"...), shown instead of "Account 2"; empty if nothing. */
    var nickname: String = nickname
        internal set

    /** Whether its site has other accounts too, so it shows its number. */
    var hasSiblings: Boolean = false
        internal set

    /** Tells accounts apart, e.g. their tabs: the site for its first account, else the profile. */
    val key: String get() = profile ?: site.id
}

/**
 * Every account in home grid order: each site's first account, then the ones added to it, by
 * number. Added accounts, and the nicknames given to accounts, are kept across restarts.
 */
class Accounts(private val prefs: SharedPreferences, private val sites: List<Site>) {

    var all: List<Account> = arrange(load())
        private set

    /** [site]'s accounts, its first one first. */
    fun of(site: Site): List<Account> = all.filter { it.site === site }

    /** The account [site] started with, which is always there. */
    fun first(site: Site): Account = all.first { it.site === site && it.profile == null }

    /** Whether [site] can take another account: at most [MAX_PER_SITE], so numbers stay one digit. */
    fun canAdd(site: Site): Boolean = of(site).size < MAX_PER_SITE

    /**
     * Adds an account to [site] with the lowest free number and a new profile. Profile names are
     * never reused, so a new account can't see anything a removed one left behind.
     */
    fun add(site: Site): Account {
        val taken = of(site).map { it.number }
        val account = Account(site, "account-" + UUID.randomUUID(), (2..MAX_PER_SITE).first { it !in taken })
        all = arrange(all + account)
        save()
        return account
    }

    /** Gives [account] a nickname ("Work"...); a blank one brings back its default name ("Account 2"). */
    fun setNickname(account: Account, nickname: String) {
        account.nickname = nickname.trim().take(MAX_NICKNAME_LENGTH)
        save()
    }

    /** Forgets an added account (its profile is the caller's to delete); first accounts stay. */
    fun remove(account: Account) {
        require(account.profile != null) { "A site's first account can't be removed" }
        all = arrange(all - account)
        save()
    }

    private fun arrange(accounts: List<Account>): List<Account> {
        val sorted = accounts.sortedWith(compareBy({ sites.indexOf(it.site) }, { it.number }))
        for (account in sorted) account.hasSiblings = sorted.count { it.site === account.site } > 1
        return sorted
    }

    private fun load(): List<Account> {
        val stored = try {
            JSONArray(prefs.getString(KEY, null) ?: "[]")
        } catch (e: JSONException) {
            JSONArray()
        }
        val accounts = ArrayList<Account>()
        for (i in 0 until stored.length()) {
            val item = stored.optJSONObject(i) ?: continue
            val site = sites.firstOrNull { it.id == item.optString("site") } ?: continue
            val profile = item.optString("profile").ifEmpty { null }
            val number = item.optInt("number")
            // Only a site's first account (number 1) goes without a profile of its own.
            if (number !in 1..MAX_PER_SITE || (number == 1) != (profile == null)) continue
            if (accounts.any { it.site === site && it.number == number }) continue
            accounts += Account(site, profile, number, item.optString("nickname"))
        }
        for (site in sites) {
            if (accounts.none { it.site === site && it.profile == null }) accounts += Account(site, null, 1)
        }
        return accounts
    }

    private fun save() {
        val list = JSONArray()
        for (account in all) {
            if (account.profile == null && account.nickname.isEmpty()) continue // Nothing to remember.
            val item = JSONObject().put("site", account.site.id).put("number", account.number)
            account.profile?.let { item.put("profile", it) }
            if (account.nickname.isNotEmpty()) item.put("nickname", account.nickname)
            list.put(item)
        }
        prefs.edit().putString(KEY, list.toString()).apply()
    }

    companion object {
        const val MAX_PER_SITE = 9
        const val MAX_NICKNAME_LENGTH = 30
        private const val KEY = "accounts"
    }
}
