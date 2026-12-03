package com.example.superapp.browser

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * WebView profiles keep accounts apart. Each profile has its own cookies, local storage,
 * IndexedDB, cache and service workers, and its pages run in a renderer process of their own, so
 * a page in one profile never sees another's data. A site's first account uses the default
 * profile, where SuperApp has always kept logins; each account added to a site gets its own.
 */
internal interface Profiles {
    /** Whether this WebView can keep several profiles; older versions of it can't. */
    val isSupported: Boolean

    /** Moves a just-created WebView to profile [name]. Must come before anything else is done with it. */
    fun use(webView: WebView, name: String)

    /** The cookies profile [name] (null: the default profile) has for [url]. */
    fun cookie(name: String?, url: String): String?

    /** Writes every profile's cookies to disk, so logins survive the app being closed. */
    fun flush()

    /**
     * Signs out of profile [name] and deletes everything in it. WebView can't delete a profile it
     * has loaded since the app started: that one loses its cookies and site data now and is
     * deleted on the next start ([deletePending]).
     */
    fun delete(name: String)

    /** Deletes what [delete] had to leave for the next start; starts WebView only if there's any. */
    fun deletePending()
}

/** Where MainActivity gets its [Profiles]: WebView's own; tests swap in a fake, as WebView can't run there. */
internal var profilesFor: (Context) -> Profiles = ::WebViewProfiles

/**
 * [Profiles] backed by WebView's multi-profile support (androidx.webkit). Every use first checks
 * [isSupported], which also survives a broken WebView, then the feature itself, as lint requires.
 */
internal class WebViewProfiles(context: Context) : Profiles {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override val isSupported: Boolean by lazy {
        try {
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        } catch (e: RuntimeException) {
            false
        }
    }

    override fun use(webView: WebView, name: String) {
        if (isSupported && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            WebViewCompat.setProfile(webView, name)
            loaded += name
            return
        }
        // Never fall back to the default profile: the page would see another account's logins.
        throw UnsupportedOperationException("This WebView can't keep accounts apart")
    }

    override fun cookie(name: String?, url: String): String? = cookies(name)?.getCookie(url)

    override fun flush() {
        CookieManager.getInstance().flush()
        for (name in loaded) cookies(name)?.flush()
    }

    override fun delete(name: String) {
        pending = pending + name
        if (name !in loaded) {
            deletePending()
            return
        }
        // In use since the app started, so WebView deletes it on the next start. Sign it out now.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            val profile = ProfileStore.getInstance().getProfile(name) ?: return
            val cookies = profile.cookieManager
            cookies.removeAllCookies { cookies.flush() }
            profile.webStorage.deleteAllData()
        }
    }

    override fun deletePending() {
        val names = pending
        if (names.isEmpty() || !isSupported || !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        val store = ProfileStore.getInstance()
        pending = names.filterTo(HashSet()) { name ->
            // deleteProfile() is false when there's nothing left to delete.
            name in loaded || try {
                store.deleteProfile(name)
                false
            } catch (e: IllegalStateException) {
                true
            }
        }
    }

    /** The default profile's cookies, or a loaded profile's: loading one would keep it from being deleted. */
    private fun cookies(name: String?): CookieManager? {
        if (name == null) return CookieManager.getInstance()
        if (name !in loaded || !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return null
        return ProfileStore.getInstance().getProfile(name)?.cookieManager
    }

    /** Profiles to delete, kept with the accounts so a removed account's data is never forgotten. */
    private var pending: Set<String>
        get() = prefs.getStringSet(PENDING, null).orEmpty().toSet()
        set(value) {
            prefs.edit().putStringSet(PENDING, value).apply()
        }

    private companion object {
        const val PREFS = "accounts"
        const val PENDING = "deleted_profiles"

        /** Profiles loaded since the app started: WebView keeps them loaded until it ends. */
        val loaded = HashSet<String>()
    }
}
