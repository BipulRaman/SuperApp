package com.example.superapp.browser

import android.webkit.WebView
import java.util.IdentityHashMap

/** [Profiles] for tests, where WebView can't run: records which WebView went to which profile. */
internal class FakeProfiles(override val isSupported: Boolean = true) : Profiles {
    /** Each WebView moved to a profile, and that profile; WebViews in the default profile aren't here. */
    val used = IdentityHashMap<WebView, String>()

    /** The cookie each profile (null: the default one) has for any URL. */
    val cookies = HashMap<String?, String>()
    val deleted = ArrayList<String>()
    var flushes = 0

    override fun use(webView: WebView, name: String) {
        check(isSupported)
        check(webView !in used) { "A WebView's profile can only be set once" }
        used[webView] = name
    }

    override fun cookie(name: String?, url: String): String? = cookies[name]

    override fun flush() {
        flushes++
    }

    override fun delete(name: String) {
        deleted += name
    }

    override fun deletePending() {}
}
