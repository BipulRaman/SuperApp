package com.example.superapp.browser

import android.app.Activity
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import com.example.superapp.data.Account
import com.example.superapp.data.Site
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.fakes.RoboWebSettings
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class TabsTest {

    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val container = FrameLayout(activity)
    private val sites = (1..4).map { Site("s$it", "Site $it", "https://s$it.example/", intArrayOf(0)) }
    private val accounts = sites.map { Account(it, profile = null, number = 1) }
    private val profiles = FakeProfiles()

    private fun tabs(maxLive: Int) = Tabs(activity, container, maxLive, profiles) {}

    @Test
    fun `opening past the limit closes the least recently used hidden site`() {
        val tabs = tabs(maxLive = 2)
        val first = tabs.show(accounts[0]).webView
        val second = tabs.show(accounts[1]).webView
        tabs.show(accounts[0]) // site 0 is now the most recently used

        tabs.show(accounts[2])

        assertEquals(listOf(true, false, true), accounts.take(3).map(tabs::isOpen))
        assertTrue(shadowOf(second).wasDestroyCalled())
        assertFalse(shadowOf(first).wasDestroyCalled())
        assertEquals(2, container.childCount)
    }

    @Test
    fun `without a limit every site stays loaded`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)

        accounts.forEach { tabs.show(it) }

        assertTrue(accounts.all(tabs::isOpen))
        assertEquals(sites.size, container.childCount)
    }

    @Test
    fun `closing hidden tabs keeps only the one on screen`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)
        accounts.forEach { tabs.show(it) }

        tabs.closeHidden()

        assertEquals(listOf(accounts.last()), accounts.filter(tabs::isOpen))
        assertEquals(1, container.childCount)
    }

    @Test
    fun `a pop-up opens over its tab and closes back to it`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)
        val tab = tabs.show(accounts[0])

        val popup = tabs.openPopup(tab.webView)!!

        assertSame(popup, tab.top)
        assertSame(tab, tabs.find(popup))
        assertEquals(container.indexOfChild(tab.webView) + 1, container.indexOfChild(popup))
        assertEquals(View.VISIBLE, popup.visibility)

        assertSame(tab, tabs.closePopup(popup))
        assertSame(tab.webView, tab.top)
        assertTrue(shadowOf(popup).wasDestroyCalled())
        assertNull(tabs.find(popup))
    }

    @Test
    fun `pop-ups are hidden, shown and closed with their tab`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)
        val tab = tabs.show(accounts[0])
        val popup = tabs.openPopup(tab.webView)!!

        tabs.show(accounts[1])
        assertEquals(View.GONE, popup.visibility)
        assertTrue(shadowOf(popup).wasOnPauseCalled())

        tabs.show(accounts[0])
        assertEquals(View.VISIBLE, popup.visibility)

        tabs.show(accounts[1])
        tabs.closeHidden()
        assertTrue(shadowOf(popup).wasDestroyCalled())
        assertTrue(shadowOf(tab.webView).wasDestroyCalled())
    }

    @Test
    fun `discarding a pop-up keeps its site open`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)
        val tab = tabs.show(accounts[0])
        val popup = tabs.openPopup(tab.webView)!!

        assertNull(tabs.discard(popup))

        assertTrue(tabs.isOpen(accounts[0]))
        assertSame(tab.webView, tab.top)
    }

    @Test
    fun `closing the tab on screen destroys it and its windows, and keeps the other sites`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)
        val other = tabs.show(accounts[1])
        val tab = tabs.show(accounts[0])
        val popup = tabs.openPopup(tab.webView)!!

        assertSame(tab, tabs.closeActive())

        assertNull(tabs.active)
        assertFalse(tabs.isOpen(accounts[0]))
        assertTrue(tabs.isOpen(accounts[1]))
        assertTrue(shadowOf(tab.webView).wasDestroyCalled())
        assertTrue(shadowOf(popup).wasDestroyCalled())
        assertFalse(shadowOf(other.webView).wasDestroyCalled())
        assertEquals(listOf(other.webView), (0 until container.childCount).map(container::getChildAt))
        assertNull(tabs.closeActive())
    }

    @Test
    fun `pages run only while a site is on screen and the app is in front`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)
        tabs.onStart()

        tabs.show(accounts[0])
        assertFalse(tabs.timersPaused)

        tabs.hideActive() // home grid
        assertTrue(tabs.timersPaused)

        tabs.show(accounts[1])
        assertFalse(tabs.timersPaused)

        tabs.closeActive()
        assertTrue(tabs.timersPaused)

        tabs.destroyAll()
        assertFalse(tabs.timersPaused) // Process-wide, so a new activity mustn't start frozen.
    }

    @Test
    fun `leaving the app stops media first, then pauses every page`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)
        tabs.onStart()
        val tab = tabs.show(accounts[0])
        val popup = tabs.openPopup(tab.webView)!!

        tabs.onStop()

        assertEquals(1, profiles.flushes) // Every profile's cookies (logins) are saved.
        for (view in listOf(tab.webView, popup)) {
            assertTrue(shadowOf(view).wasOnPauseCalled())
            assertEquals(PAUSE_MEDIA_JS, shadowOf(view).lastEvaluatedJavascript)
        }
        assertFalse(tabs.timersPaused) // Not until every page has stopped its media...
        shadowOf(tab.webView).lastEvaluatedJavascriptCallback.onReceiveValue(null)
        assertFalse(tabs.timersPaused)
        shadowOf(popup).lastEvaluatedJavascriptCallback.onReceiveValue(null)
        assertTrue(tabs.timersPaused)

        tabs.onStart()
        assertFalse(tabs.timersPaused)
    }

    @Test
    fun `pages pause even if one never answers, but not after coming back`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)
        tabs.onStart()
        val webView = tabs.show(accounts[0]).webView

        tabs.onStop()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertTrue(tabs.timersPaused)

        tabs.onStart()
        tabs.onStop()
        tabs.onStart()
        shadowOf(webView).lastEvaluatedJavascriptCallback.onReceiveValue(null)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertFalse(tabs.timersPaused)
    }

    @Test
    fun `in battery saver only one site stays loaded`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)
        tabs.prewarm()
        val first = tabs.show(accounts[0]).webView // Takes the pre-warmed WebView.
        val second = tabs.show(accounts[1]).webView
        tabs.show(accounts[2])

        tabs.saveBattery = true

        assertEquals(listOf(false, false, true), accounts.take(3).map(tabs::isOpen))
        assertTrue(shadowOf(first).wasDestroyCalled() && shadowOf(second).wasDestroyCalled())

        tabs.show(accounts[3])
        assertEquals(listOf(false, false, false, true), accounts.map(tabs::isOpen))

        tabs.hideActive() // The site last shown stays loaded on the grid, paused.
        assertTrue(tabs.isOpen(accounts[3]))
        tabs.prewarm()
        assertEquals(1, container.childCount)

        tabs.saveBattery = false
        tabs.show(accounts[0])
        assertEquals(listOf(true, false, false, true), accounts.map(tabs::isOpen))
    }

    @Test
    fun `a link for a site that isn't open opens the site straight at the link`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)

        val tab = tabs.showLink(accounts[0], "https://s1.example/post")

        assertSame(tab, tabs.active)
        assertSame(tab.webView, tab.top)
        assertNull(tab.linkWindow)
        assertEquals("https://s1.example/post", shadowOf(tab.webView).lastLoadedUrl)
        assertEquals(1, container.childCount)
    }

    @Test
    fun `a link for an open site shows over it, and a newer link replaces it`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)
        val tab = tabs.show(accounts[0])
        tabs.show(accounts[1])

        val first = tabs.showLink(accounts[0], "https://s1.example/a").top

        assertSame(tab, tabs.active)
        assertSame(first, tab.linkWindow)
        assertEquals("https://s1.example/a", shadowOf(first).lastLoadedUrl)
        assertEquals(sites[0].url, shadowOf(tab.webView).lastLoadedUrl)
        assertEquals(PAUSE_MEDIA_JS, shadowOf(tab.webView).lastEvaluatedJavascript)
        assertEquals(View.VISIBLE, first.visibility)

        val second = tabs.showLink(accounts[0], "https://s1.example/b").top

        assertTrue(shadowOf(first).wasDestroyCalled())
        assertEquals(listOf(tab.webView, second), tab.views)
        assertSame(second, tab.linkWindow)

        tabs.closePopup(second)

        assertNull(tab.linkWindow)
        assertSame(tab.webView, tab.top)
    }

    @Test
    fun `a site's accounts get tabs of their own, with every window in the account's profile`() {
        val tabs = tabs(maxLive = Int.MAX_VALUE)
        tabs.prewarm()
        val spare = tabs.allWebViews().single()
        val second = Account(sites[0], profile = "p2", number = 2)

        val added = tabs.show(second)

        assertNotSame(spare, added.webView) // The pre-warmed WebView is in the default profile.
        assertEquals("p2", profiles.used[added.webView])
        assertEquals(sites[0].url, shadowOf(added.webView).lastLoadedUrl)
        assertEquals("p2", profiles.used[tabs.openPopup(added.webView)])
        assertEquals("p2", profiles.used[tabs.showLink(second, "https://s1.example/post").top])

        val first = tabs.show(accounts[0])

        assertSame(spare, first.webView)
        assertTrue(first.views.none(profiles.used::containsKey))
        tabs.show(second)
        val windows = added.views

        assertSame(added, tabs.close(second))

        assertEquals(3, windows.size)
        assertTrue(windows.all { shadowOf(it).wasDestroyCalled() })
        assertFalse(tabs.isOpen(second))
        assertTrue(tabs.isOpen(accounts[0]))
        assertNull(tabs.active)
    }

    @Test
    fun `a desktop site's windows all identify as Chrome's desktop site`() {
        // A real WebView's user agent (Robolectric's has no Chrome version to keep).
        RoboWebSettings.setDefaultUserAgentOverride(
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP2A.240805.005; wv) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Version/4.0 Chrome/127.0.6533.103 Mobile Safari/537.36",
        )
        try {
            val tabs = tabs(maxLive = Int.MAX_VALUE)
            tabs.prewarm()
            val spare = tabs.allWebViews().single()
            val site = Site("d", "Desktop", "https://d.example/", intArrayOf(0), desktop = true)
            val tab = tabs.show(Account(site, profile = null, number = 1))

            assertNotSame(spare, tab.webView) // The pre-warmed WebView is a phone one.
            val windows = listOf(tab.webView, tabs.openPopup(tab.webView)!!, tabs.showLink(tab.account, "https://d.example/a").top)
            for (window in windows) assertTrue(window.settings.userAgentString.startsWith("Mozilla/5.0 (X11; Linux x86_64)"))

            val phone = tabs.show(accounts[0])

            assertSame(spare, phone.webView)
            assertTrue(phone.webView.settings.userAgentString.contains("(Linux; Android 10; K)"))
        } finally {
            RoboWebSettings.setDefaultUserAgentOverride(null)
        }
    }
}
