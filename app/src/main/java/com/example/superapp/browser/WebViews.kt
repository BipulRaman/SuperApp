package com.example.superapp.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.webkit.CookieManager
import android.webkit.WebView
import com.example.superapp.R

/** Pauses audio/video in a page that is being hidden, so it doesn't keep playing in the background. */
internal const val PAUSE_MEDIA_JS =
    "document.querySelectorAll('video,audio').forEach(function(m){m.pause()})"

/**
 * A WebView set up like a mobile browser tab, in WebView profile [profile] (null: the default
 * profile), whose cookies and site data are the only ones its pages see. A [desktop] one
 * identifies as Chrome's "Desktop site".
 */
@SuppressLint("SetJavaScriptEnabled")
internal fun newWebView(context: Context, profile: String?, profiles: Profiles, desktop: Boolean = false): WebView = WebView(context).apply {
    // First: WebView only lets a WebView move to another profile before anything is done with it.
    if (profile != null) profiles.use(this, profile)
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = false
        useWideViewPort = true
        loadWithOverviewMode = true
        builtInZoomControls = true
        displayZoomControls = false
        allowFileAccess = false
        allowContentAccess = false
        // "Sign in with Google/Apple" and similar buttons open a pop-up window and report back to
        // the page through window.opener; without real windows those logins silently break.
        setSupportMultipleWindows(true)
        javaScriptCanOpenWindowsAutomatically = true
        useChromeIdentity(desktop)
    }
    // A setting of this WebView itself, so the default profile's CookieManager sets it for any profile.
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
    addPageTweaks()
    // Visible only until the page paints; match the theme the page will most likely use.
    val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    setBackgroundColor(if (night) context.getColor(R.color.bg) else Color.WHITE)
}
