package com.example.superapp.data

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AccountsTest {

    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("accounts", Context.MODE_PRIVATE)
    private val facebook = SITES[0]

    private fun accounts() = Accounts(prefs, SITES)

    @Test
    fun `every site starts with its first account, in the default profile`() {
        val accounts = accounts().all

        assertEquals(SITES, accounts.map { it.site })
        assertTrue(accounts.all { it.profile == null && it.number == 1 && it.nickname.isEmpty() && !it.hasSiblings })
    }

    @Test
    fun `added accounts follow their site's, numbered, each in a profile of its own, and are kept`() {
        val accounts = accounts()
        val second = accounts.add(facebook)
        val third = accounts.add(facebook)
        accounts.setNickname(accounts.first(facebook), "Personal")
        accounts.setNickname(third, "  Work  ")

        assertEquals(listOf(facebook, facebook, facebook) + SITES.drop(1), accounts.all.map { it.site })
        assertEquals(listOf(1, 2, 3), accounts.of(facebook).map { it.number })
        assertEquals(3, listOf(null, second.profile, third.profile).distinct().size)
        assertTrue(accounts.of(facebook).all { it.hasSiblings })
        assertFalse(accounts.first(SITES[1]).hasSiblings)

        val restarted = accounts()

        assertEquals(accounts.all.map { it.key }, restarted.all.map { it.key })
        assertEquals(listOf("Personal", "", "Work"), restarted.of(facebook).map { it.nickname })

        restarted.remove(restarted.of(facebook)[1])
        val fourth = restarted.add(facebook)

        assertEquals(listOf(1, 2, 3), restarted.of(facebook).map { it.number }) // Number 2 is free again...
        assertNotEquals(second.profile, fourth.profile) // ...but a removed account's profile never is.
    }

    @Test
    fun `a site takes up to nine accounts, and its first one can't be removed`() {
        val accounts = accounts()
        repeat(8) { accounts.add(facebook) }

        assertEquals((1..9).toList(), accounts.of(facebook).map { it.number })
        assertFalse(accounts.canAdd(facebook))
        assertTrue(accounts.canAdd(SITES[1]))
        assertThrows(IllegalArgumentException::class.java) { accounts.remove(accounts.first(facebook)) }
    }
}
