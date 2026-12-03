package com.example.superapp

import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.EditText
import android.widget.TextView
import com.example.superapp.browser.FakeProfiles
import com.example.superapp.browser.WebViewProfiles
import com.example.superapp.browser.profilesFor
import com.example.superapp.data.Accounts
import com.example.superapp.data.SITES
import com.example.superapp.data.Site
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowAlertDialog

/** Several accounts on a site, each kept apart in a WebView profile of its own (faked here). */
@RunWith(RobolectricTestRunner::class)
class MultiAccountTest {

    private var profiles = FakeProfiles()
    private lateinit var controller: ActivityController<MainActivity>
    private val activity: MainActivity get() = controller.get()

    private fun start(supported: Boolean = true) {
        profiles = FakeProfiles(supported)
        profilesFor = { profiles }
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
    }

    @After
    fun restoreProfiles() {
        profilesFor = ::WebViewProfiles
    }

    private val tiles: List<View>
        get() {
            val grid = activity.findViewById<ViewGroup>(R.id.grid)
            return (0 until grid.childCount)
                .map { grid.getChildAt(it) as ViewGroup }
                .flatMap { row -> (0 until row.childCount).map(row::getChildAt) }
                .filter { it.isClickable }
        }

    private val webViews: List<WebView>
        get() {
            val container = activity.findViewById<ViewGroup>(R.id.web_container)
            return (0 until container.childCount).map(container::getChildAt).filterIsInstance<WebView>()
        }

    private fun title() = activity.findViewById<TextView>(R.id.title).text.toString()

    private fun View.text(id: Int) = findViewById<TextView>(id).text.toString()

    private fun View.isShown(id: Int) = findViewById<View>(id).visibility == View.VISIBLE

    @Suppress("DEPRECATION")
    private fun pressBack() = activity.onBackPressed()

    private fun dialog(): AlertDialog = ShadowAlertDialog.getLatestAlertDialog()

    /** Taps the dialog's confirming button, whose listener AlertDialog runs from a message. */
    private fun confirm() {
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** Taps "Add account" on the home screen and picks [site]. */
    private fun addAccount(site: Site) {
        activity.findViewById<View>(R.id.add_account).performClick()
        val sites = shadowOf(dialog()).view as ViewGroup
        (0 until sites.childCount).map(sites::getChildAt).single { it.text(R.id.label) == site.name }.performClick()
    }

    /** The nickname dialog's text field. */
    private fun nicknameField(): EditText = (shadowOf(dialog()).view as ViewGroup).getChildAt(0) as EditText

    private fun link(url: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(url)).putExtra(Intent.EXTRA_REFERRER, Uri.parse("android-app://com.whatsapp"))

    @Test
    fun `an added account opens in a tab and a profile of its own, and each account is told apart`() {
        start()
        tiles[0].performClick()
        val first = webViews.single()
        pressBack()

        addAccount(SITES[0])

        val added = webViews.single { it !== first }
        assertNotNull(profiles.used[added])
        assertNull(profiles.used[first])
        assertEquals(SITES[0].url, shadowOf(added).lastLoadedUrl)
        assertEquals("Facebook · Account 2", title())
        assertEquals(View.GONE, first.visibility)

        pressBack()

        assertEquals(SITES.size + 1, tiles.size)
        assertEquals(listOf("Account 1", "Account 2"), tiles.take(2).map { it.text(R.id.account) })
        assertTrue(tiles.take(2).all { it.isShown(R.id.badge) })
        assertFalse(tiles[2].isShown(R.id.account) || tiles[2].isShown(R.id.badge)) // Instagram has one account.
        assertEquals(
            listOf("Facebook · Account 1, open", "Facebook · Account 2, open", "Instagram"),
            tiles.take(3).map { it.contentDescription.toString() },
        )

        tiles[0].performClick()

        assertEquals("Facebook · Account 1", title())
        assertEquals(listOf(first), webViews.filter { it.visibility == View.VISIBLE })
        activity.findViewById<View>(R.id.menu).performClick()
        val items = activity.findViewById<ViewGroup>(R.id.drawer_items)
        val rows = (1..2).map(items::getChildAt)
        assertEquals(listOf("Account 1", "Account 2"), rows.map { it.text(R.id.detail) })
        assertEquals(listOf(true, false), rows.map { it.isSelected })
    }

    @Test
    fun `downloads carry only their account's cookies`() {
        start()
        profiles.cookies[null] = "c_user=first"
        tiles[0].performClick()
        val first = webViews.single()
        pressBack()
        addAccount(SITES[0])
        val added = webViews.single { it !== first }
        profiles.cookies[profiles.used[added]] = "c_user=second"

        shadowOf(added).downloadListener.onDownloadStart("https://www.facebook.com/f.pdf", "UA", null, "application/pdf", 0)

        val manager = activity.getSystemService(DownloadManager::class.java)
        val request = (0L..3L).firstNotNullOf { shadowOf(manager).getRequest(it) }
        val headers = shadowOf(request).requestHeaders.map { it.first to it.second }
        assertEquals(listOf("c_user=second"), headers.filter { it.first == "Cookie" }.map { it.second })
    }

    @Test
    fun `a link for a site with several accounts asks which one opens it`() {
        start()
        addAccount(SITES[0])
        val added = webViews.single()
        pressBack()
        val url = "https://www.facebook.com/share/p/abc/"

        controller.newIntent(link(url))

        val picker = shadowOf(dialog())
        assertEquals("Open in which Facebook account?", picker.title.toString())
        assertEquals("www.facebook.com/share/p/abc", picker.message.toString())
        val rows = picker.view as ViewGroup
        assertEquals(listOf("Account 1", "Account 2"), (0 until rows.childCount).map { rows.getChildAt(it).text(R.id.label) })
        assertEquals(listOf(added), webViews) // Nothing opens before the pick.

        rows.getChildAt(1).performClick()

        val window = webViews.single { it !== added }
        assertEquals(url, shadowOf(window).lastLoadedUrl)
        assertEquals(profiles.used[added], profiles.used[window]) // Over account 2, in its profile.
        assertEquals("Facebook · Account 2", title())
        pressBack()
        assertTrue(shadowOf(activity).isTaskMovedToBack) // Back returns to the app the link came from.

        controller.newIntent(link("https://www.facebook.com/share/p/def/"))
        dialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf(added), webViews) // Cancel leaves it unopened.
    }

    @Test
    fun `the pencil next to Account 2 gives it a nickname, on the home screen and in the menu`() {
        start()
        addAccount(SITES[0])
        pressBack()

        assertTrue(tiles.take(2).all { it.isShown(R.id.edit) })
        assertFalse(tiles[2].isShown(R.id.edit)) // Instagram's only account has no label to edit.
        assertEquals("Edit nickname of Facebook · Account 2", tiles[1].findViewById<View>(R.id.edit).contentDescription)

        tiles[1].findViewById<View>(R.id.edit).performClick()

        assertEquals("Nickname for Facebook account 2", shadowOf(dialog()).title.toString())
        assertEquals("Account 2", nicknameField().text.toString()) // Edited from what it's called now.
        nicknameField().setText("Work")
        confirm()

        assertEquals("Work", tiles[1].text(R.id.account))
        assertEquals("Edit nickname of Facebook · Work", tiles[1].findViewById<View>(R.id.edit).contentDescription)
        tiles[1].performClick()
        assertEquals("Facebook · Work", title())

        // In the menu, the pencil edits it in place: the menu stays open and shows the change.
        activity.findViewById<View>(R.id.menu).performClick()
        val row = { activity.findViewById<ViewGroup>(R.id.drawer_items).getChildAt(2) }
        assertEquals("Work", row().text(R.id.detail))
        row().findViewById<View>(R.id.edit).performClick()
        assertEquals("Work", nicknameField().text.toString())
        nicknameField().setText("Account 2")
        confirm()

        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.drawer_layer).visibility)
        assertEquals("Account 2", row().text(R.id.detail))
        assertTrue(row().isSelected && row().isShown(R.id.live)) // Still marked as the account on screen.
        assertEquals("Facebook · Account 2", title())
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("accounts", Context.MODE_PRIVATE)
        assertEquals("", Accounts(prefs, SITES).of(SITES[0])[1].nickname) // Its default name isn't a nickname.
    }

    @Test
    fun `removing an added account signs it out and keeps the others`() {
        start()
        addAccount(SITES[0])
        val added = webViews.single()
        val profile = profiles.used[added]!!
        pressBack()

        tiles[0].performLongClick()
        assertEquals(listOf("Add another Facebook account", "Edit nickname"), shadowOf(dialog()).items.map(CharSequence::toString))

        tiles[1].performClick()
        activity.findViewById<View>(R.id.menu).performClick()
        activity.findViewById<ViewGroup>(R.id.drawer_items).getChildAt(2).performLongClick()
        shadowOf(dialog()).clickOnItem(2) // Remove account
        confirm()

        assertTrue(shadowOf(added).wasDestroyCalled())
        assertEquals(listOf(profile), profiles.deleted)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.home).visibility)
        assertEquals(SITES.size, tiles.size)
        assertFalse(tiles[0].isShown(R.id.badge) || tiles[0].isShown(R.id.account)) // Facebook is one account again.
    }

    @Test
    fun `where WebView can't keep accounts apart, none is added or opened`() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("accounts", Context.MODE_PRIVATE)
        Accounts(prefs, SITES).add(SITES[0]) // Added while WebView still could.
        start(supported = false)

        tiles[1].performClick()

        assertEquals(activity.getString(R.string.accounts_unsupported), shadowOf(dialog()).message.toString())
        assertTrue(webViews.isEmpty())

        activity.findViewById<View>(R.id.add_account).performClick()

        assertEquals(activity.getString(R.string.accounts_unsupported), shadowOf(dialog()).message.toString())
        assertEquals(SITES.size + 1, tiles.size)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.home).visibility)

        val explanation = dialog()
        controller.newIntent(link("https://www.facebook.com/share/p/abc/"))

        assertSame(explanation, dialog()) // No "which account?": only the first account can open it.
        assertNull(profiles.used[webViews.single()])
        assertEquals("Facebook · Account 1", title())
    }
}
