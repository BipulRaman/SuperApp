package com.example.superapp

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.PowerManager
import android.os.SystemClock
import android.view.ContextMenu
import android.view.View
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.example.superapp.browser.BrowserScreen
import com.example.superapp.browser.Downloads
import com.example.superapp.browser.FileChooser
import com.example.superapp.browser.FullscreenVideo
import com.example.superapp.browser.LinkApproval
import com.example.superapp.browser.LiteMode
import com.example.superapp.browser.Profiles
import com.example.superapp.browser.Route
import com.example.superapp.browser.SiteDrawer
import com.example.superapp.browser.Tab
import com.example.superapp.browser.Tabs
import com.example.superapp.browser.WebShare
import com.example.superapp.browser.addWebShare
import com.example.superapp.browser.displayUrl
import com.example.superapp.browser.documentStartScripts
import com.example.superapp.browser.imageMimeType
import com.example.superapp.browser.incomingLink
import com.example.superapp.browser.linkApproval
import com.example.superapp.browser.longPressTarget
import com.example.superapp.browser.mayOpenInApp
import com.example.superapp.browser.openExternally
import com.example.superapp.browser.openInApp
import com.example.superapp.browser.openInBrowser
import com.example.superapp.browser.openLinkSettings
import com.example.superapp.browser.profilesFor
import com.example.superapp.browser.routeFor
import com.example.superapp.browser.runPageTweaks
import com.example.superapp.browser.toSendIntent
import com.example.superapp.browser.withoutTracking
import com.example.superapp.data.Account
import com.example.superapp.data.Accounts
import com.example.superapp.data.SITES
import com.example.superapp.data.Site
import com.example.superapp.home.HomeScreen
import com.example.superapp.ui.LiteToggle
import com.example.superapp.ui.accountTitle
import com.example.superapp.ui.askNickname
import com.example.superapp.ui.confirmRemoveAccount
import com.example.superapp.ui.explainAccountsUnsupported
import com.example.superapp.ui.pickAccountForLink
import com.example.superapp.ui.pickSiteForAccount
import com.example.superapp.ui.setUpEdgeToEdge
import com.example.superapp.ui.showAccountMenu

/**
 * The only activity. It switches between the home grid and the site screen, owns the lifecycle
 * and back navigation, manages the accounts (each site's, plus the ones added to it), connects
 * the WebViews' callbacks to the browser features, and opens site links tapped in other apps
 * (singleTask, so they reach the running app via onNewIntent).
 *
 * Speed comes from never throwing work away (see [Tabs]) and from warming up the WebView engine
 * right after the first frame, so even the first tap doesn't pay for engine start-up.
 */
class MainActivity : Activity() {

    private lateinit var home: HomeScreen
    private lateinit var browser: BrowserScreen
    private lateinit var drawer: SiteDrawer
    private lateinit var tabs: Tabs
    private lateinit var accounts: Accounts
    private lateinit var profiles: Profiles
    private lateinit var fullscreen: FullscreenVideo
    private lateinit var liteMode: LiteMode
    private lateinit var liteToggles: List<LiteToggle>
    private val fileChooser = FileChooser(this, REQUEST_FILE)
    private val downloads = Downloads(this)

    private var backCallback: Any? = null // OnBackInvokedCallback, API 33+
    private var backCallbackRegistered = false

    /**
     * The page showing a link another app sent: back from it returns to that app, like a browser
     * tab opened from a chat. Cleared once you move on to another screen in SuperApp.
     */
    private var linkFromApp: WebView? = null

    /** "Which account?" for a link from another app, while it's asking; a newer link replaces it. */
    private var linkPicker: AlertDialog? = null

    private val blankPoster by lazy(LazyThreadSafetyMode.NONE) { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Debug builds only: lets Chrome DevTools (chrome://inspect) inspect the sites' pages.
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
        setContentView(R.layout.activity_main)
        window.setUpEdgeToEdge(findViewById(R.id.root))
        accounts = Accounts(getSharedPreferences("accounts", MODE_PRIVATE), SITES)
        profiles = profilesFor(this)
        home = HomeScreen(
            findViewById(R.id.home),
            onOpen = ::open,
            onMenu = ::openAccountMenu,
            onEditNickname = ::editNickname,
            onAdd = ::addAccount,
        )
        browser = BrowserScreen(
            findViewById(R.id.browser),
            onMenu = ::openDrawer,
            onClose = ::closeSite,
            onReload = { tabs.active?.top?.reload() },
            onShare = ::shareCurrentPage,
        )
        drawer = SiteDrawer(
            findViewById(R.id.drawer_layer),
            version = BuildConfig.VERSION_NAME,
            covered = findViewById(R.id.browser),
            onHome = ::showHome,
            onAccount = ::open,
            onAccountMenu = ::openAccountMenu,
            onEditNickname = ::editNickname,
            onAddAccount = ::addAccount,
            // Android 12+ only sends the sites' links to SuperApp once the user approves them.
            linkApproval = if (Build.VERSION.SDK_INT >= 31) this::linkApproval else null,
            onLinkSettings = ::openLinkSettingsWithHint,
        )
        tabs = Tabs(this, browser.webContainer, liveSiteLimit(), profiles, ::attachCallbacks)
        fullscreen = FullscreenVideo(this, findViewById(R.id.fullscreen), ::updateBackCallback)
        liteMode = LiteMode(this)
        liteToggles = listOf(R.id.home_lite, R.id.drawer_lite).map { LiteToggle(findViewById(it), ::setLiteMode) }
        liteToggles.forEach { it.show(liteMode.isOn) }
        showAccounts()
        // Started by a link tapped in another app. Not when restored or reopened from Recents,
        // which hand back the same link that was already shown.
        if (savedInstanceState == null && (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
            openLink(intent)
        }
        afterFirstFrame {
            Looper.myQueue().addIdleHandler {
                if (!isDestroyed) {
                    tabs.prewarm()
                    // What WebView couldn't delete of accounts removed during the last run.
                    profiles.deletePending()
                }
                false
            }
        }
    }

    /** A link tapped in another app while SuperApp was already running (singleTask). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openLink(intent) // Now, while referrer still names the app that sent it.
    }

    override fun onStart() {
        super.onStart()
        // Listened to only while in front (nothing runs in the background); re-checked on every start.
        registerReceiver(batterySaverChanged, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        applyBatterySaver()
        tabs.onStart()
    }

    override fun onStop() {
        unregisterReceiver(batterySaverChanged)
        tabs.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        tabs.destroyAll()
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Only delivered up to Android 13; newer versions rely on the live-site limit in Tabs.
        @Suppress("DEPRECATION")
        if (level == TRIM_MEMORY_RUNNING_CRITICAL) {
            tabs.closeHidden()
            onTabsChanged()
        }
    }

    @SuppressLint("GestureBackNavigation") // API 33+ registers an OnBackInvokedCallback instead.
    @Deprecated("Only called below API 33; newer versions use OnBackInvokedCallback.")
    override fun onBackPressed() {
        // Never finish: moving to the background keeps the open sites alive.
        if (!handleBack()) moveTaskToBack(true)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!fileChooser.onActivityResult(requestCode, resultCode, data)) super.onActivityResult(requestCode, resultCode, data)
    }

    // ---- Screens -----------------------------------------------------------------------------

    private fun open(account: Account) {
        // An added account never opens without its own profile: it would see another's logins.
        if (account.profile != null && !profiles.isSupported) return explainAccountsUnsupported()
        linkFromApp = null
        showTab(tabs.show(account))
    }

    private fun showTab(tab: Tab) {
        browser.showAccount(tab.account, tab.progress)
        home.isVisible = false
        browser.isVisible = true
        onTabsChanged()
    }

    /**
     * Shows a site link another app sent (e.g. tapped in WhatsApp) on that site's tab. When the
     * site has several accounts, the user picks the one that opens it; Cancel leaves it unopened.
     */
    private fun openLink(intent: Intent) {
        val link = incomingLink(intent, SITES) ?: return
        val fromOtherApp = referrer?.host != packageName
        drawer.close(animate = false)
        fullscreen.exit()
        linkPicker?.dismiss()
        // Added accounts only open with their own profile (see open()).
        val choices = accounts.of(link.site).filter { it.profile == null || profiles.isSupported }
        if (choices.size == 1) return showLink(choices.single(), link.url, fromOtherApp)
        linkPicker = pickAccountForLink(link.site, displayUrl(link.url), choices) { account ->
            showLink(account, link.url, fromOtherApp)
        }
    }

    private fun showLink(account: Account, url: String, fromOtherApp: Boolean) {
        val tab = tabs.showLink(account, url)
        showTab(tab)
        linkFromApp = if (fromOtherApp) tab.top else null
    }

    private fun showHome() {
        linkFromApp = null
        drawer.close(animate = false)
        tabs.hideActive()
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(window.decorView.windowToken, 0)
        browser.isVisible = false
        home.isVisible = true
        onTabsChanged()
    }

    /** Unloads the account on screen to free its memory and returns to the grid; logins stay. */
    private fun closeSite() {
        tabs.closeActive() ?: return
        showHome()
    }

    private fun onTabsChanged() {
        home.showOpen(tabs::isOpen)
        updateBackCallback()
    }

    // ---- Accounts ----------------------------------------------------------------------------

    /** Shows the accounts as they are now: home tiles, drawer rows, and the name of the one on screen. */
    private fun showAccounts() {
        home.showAccounts(accounts.all)
        drawer.showAccounts(accounts.all)
        tabs.active?.let { browser.showAccount(it.account, it.progress) }
        onTabsChanged()
    }

    /** "Add account" (home screen, drawer): asks for the site, then adds an account there. */
    private fun addAccount() {
        if (!profiles.isSupported) return explainAccountsUnsupported()
        pickSiteForAccount(SITES.filter(accounts::canAdd), ::addAccount)
    }

    /** Adds an account to [site] and opens it, so the user can sign in. */
    private fun addAccount(site: Site) {
        if (!profiles.isSupported) return explainAccountsUnsupported()
        if (!accounts.canAdd(site)) return
        val account = accounts.add(site)
        showAccounts()
        open(account)
    }

    /** Long-press on an account: add another one to its site, edit its nickname, or remove it if it was added. */
    private fun openAccountMenu(account: Account) {
        val site = account.site
        val actions = ArrayList<Pair<String, () -> Unit>>()
        if (accounts.canAdd(site)) actions += getString(R.string.add_account_to, site.name) to { addAccount(site) }
        actions += getString(R.string.account_nickname) to { editNickname(account) }
        if (account.profile != null) actions += getString(R.string.account_remove) to { removeAccountIfConfirmed(account) }
        showAccountMenu(account, actions)
    }

    /** Gives [account] a nickname ("Work"...) shown in place of "Account 2"; clearing it brings that back. */
    private fun editNickname(account: Account) = askNickname(account) { nickname ->
        accounts.setNickname(account, nickname)
        showAccounts()
    }

    private fun removeAccountIfConfirmed(account: Account) = confirmRemoveAccount(account) { removeAccount(account) }

    /** Closes an added account's tab and forgets it; deleting its profile signs it out. */
    private fun removeAccount(account: Account) {
        val profile = account.profile ?: return
        val onScreen = tabs.active?.account === account
        tabs.close(account)
        accounts.remove(account)
        profiles.delete(profile)
        if (onScreen) showHome()
        showAccounts()
    }

    private val batterySaverChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = applyBatterySaver()
    }

    /** With Android's Battery Saver on, only one site stays loaded and nothing is pre-warmed. */
    private fun applyBatterySaver() {
        val on = getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        if (on == tabs.saveBattery) return
        tabs.saveBattery = on
        onTabsChanged()
    }

    private fun openDrawer() {
        drawer.open(tabs.active?.account, tabs::isOpen)
        updateBackCallback()
    }

    /** Opens Android's link settings for SuperApp, with a reminder of what to tap there. */
    private fun openLinkSettingsWithHint() {
        if (Build.VERSION.SDK_INT < 31) return
        if (linkApproval() != LinkApproval.ALL) Toast.makeText(this, R.string.links_hint, Toast.LENGTH_LONG).show()
        openLinkSettings()
    }

    /** Shares the page on screen through the system share sheet: just its link, minus tracking parameters. */
    private fun shareCurrentPage() {
        val tab = tabs.active ?: return
        val url = withoutTracking(tab.top.url?.takeIf(URLUtil::isNetworkUrl) ?: tab.site.url)
        showShareSheet(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url))
    }

    /** A site's own Share button (navigator.share), at most once a second so pages can't nag. */
    private fun shareFromPage(share: WebShare): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPageShare < 1000) return false
        lastPageShare = now
        return showShareSheet(share.toSendIntent())
    }

    private var lastPageShare = -1000L

    private fun showShareSheet(send: Intent): Boolean =
        try {
            startActivity(Intent.createChooser(send, null))
            true
        } catch (e: ActivityNotFoundException) {
            false // Nothing on the device can share text.
        }

    private fun copyToClipboard(text: String) {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
        // Android 13+ confirms copies itself.
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    /** Lite mode from either switch (home screen or drawer): applies to every page, mirrored in both. */
    private fun setLiteMode(on: Boolean) {
        if (on != liteMode.isOn) liteMode.set(on, tabs.allWebViews())
        liteToggles.forEach { it.show(on) }
    }

    /** The long-press menu for a link or image in a page (see LongPress.kt). */
    override fun onCreateContextMenu(menu: ContextMenu, view: View, menuInfo: ContextMenu.ContextMenuInfo?) {
        val webView = view as? WebView ?: return super.onCreateContextMenu(menu, view, menuInfo)
        val hit = webView.hitTestResult
        val target = longPressTarget(hit.type, hit.extra) ?: return
        var link = target.link
        if (target.linkInImage) {
            webView.requestFocusNodeHref(
                Handler(Looper.getMainLooper()) { message ->
                    link = message.data?.getString("url")?.takeIf(URLUtil::isNetworkUrl)
                    true
                }.obtainMessage(),
            )
        }
        // Where the link leads: a click-tracking redirect (Facebook's l.php...) shows its destination.
        menu.setHeaderTitle(target.link?.let { displayUrl(withoutTracking(it)) } ?: getString(R.string.menu_image))
        if (target.hasLink) {
            menu.add(R.string.menu_open_in_browser).setOnMenuItemClickListener { link?.let(::openInBrowser); true }
            menu.add(R.string.menu_copy_link).setOnMenuItemClickListener { link?.let { copyToClipboard(withoutTracking(it)) }; true }
            menu.add(R.string.menu_share_link).setOnMenuItemClickListener {
                link?.let { showShareSheet(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, withoutTracking(it))) }
                true
            }
        }
        target.image?.let { image ->
            menu.add(R.string.menu_save_image).setOnMenuItemClickListener {
                downloads.start(image, webView.settings.userAgentString, null, imageMimeType(image), cookiesFor(webView, image))
                true
            }
            menu.add(R.string.menu_copy_image_link).setOnMenuItemClickListener { copyToClipboard(image); true }
        }
    }

    // ---- WebView callbacks -------------------------------------------------------------------

    private fun attachCallbacks(webView: WebView) {
        webView.webViewClient = pageClient
        webView.webChromeClient = chromeClient
        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            downloads.start(url, userAgent, contentDisposition, mimeType, cookiesFor(webView, url))
        }
        registerForContextMenu(webView)
        webView.addWebShare(::shareFromPage)
        liteMode.setUp(webView)
    }

    /** The cookies [webView]'s account has for [url], for its downloads: never another account's. */
    private fun cookiesFor(webView: WebView, url: String): String? =
        tabs.find(webView)?.let { profiles.cookie(it.account.profile, url) }

    // Lint misses the onRenderProcessGone override below in a Kotlin anonymous object.
    @SuppressLint("MissingOnRenderProcessGone")
    private val pageClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            return when (routeFor(uri.scheme, request.hasGesture())) {
                Route.WEB_VIEW -> {
                    // A blank pop-up has no page of its own yet: its first link leaves the opener's.
                    val current = if (isBlank(view)) null else view.url
                    val toApp = mayOpenInApp(uri, current, request.isForMainFrame, request.hasGesture(), SITES) && openInApp(uri)
                    if (toApp) closeIfBlank(view)
                    toApp
                }
                Route.EXTERNAL_APP -> {
                    if (openExternally(view, uri)) closeIfBlank(view)
                    true
                }
                Route.BLOCK -> true
            }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onRendererGone(view)
            return true // Handled: without this, a renderer crash or OOM kill takes the whole app down.
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            if (!documentStartScripts) view.runPageTweaks(url)
        }
    }

    private val chromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            val tab = tabs.find(view) ?: return
            if (view !== tab.top) return
            tab.progress = newProgress
            if (tab === tabs.active) browser.setProgress(newProgress)
        }

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            // Like a browser's pop-up blocker: only windows the user asked for, e.g. by tapping
            // "Sign in with Google". The page keeps a live window.opener link to the pop-up.
            if (!isUserGesture) return false
            val popup = tabs.openPopup(view) ?: return false
            (resultMsg.obj as WebView.WebViewTransport).webView = popup
            resultMsg.sendToTarget()
            if (tabs.find(popup) === tabs.active) browser.setProgress(0, animate = false)
            return true
        }

        override fun onCloseWindow(window: WebView) {
            val tab = tabs.closePopup(window) ?: return
            if (tab === tabs.active) browser.setProgress(tab.progress, animate = false)
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) = fullscreen.show(view, callback)

        override fun onHideCustomView() = fullscreen.exit()

        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams,
        ): Boolean = fileChooser.show(filePathCallback, fileChooserParams)

        // Otherwise videos without a poster flash WebView's grey placeholder while loading.
        override fun getDefaultVideoPoster(): Bitmap = blankPoster
    }

    /** A page renderer crashed or was killed for memory: drop what it showed, never the whole app. */
    private fun onRendererGone(view: WebView) {
        if (view === linkFromApp) linkFromApp = null
        val activeOwner = tabs.find(view)?.takeIf { it === tabs.active }
        if (activeOwner != null) fullscreen.dismiss()
        val closed = tabs.discard(view)
        if (activeOwner != null && closed != null) {
            showHome()
            Toast.makeText(this, getString(R.string.site_closed, accountTitle(closed.account)), Toast.LENGTH_LONG).show()
        } else {
            if (activeOwner != null) browser.setProgress(activeOwner.progress, animate = false)
            onTabsChanged()
        }
    }

    // ---- Back navigation ---------------------------------------------------------------------

    /**
     * Leaves fullscreen, goes back in the page (or out of a pop-up window), or returns to the grid.
     * Back from a link another app sent closes it and returns to that app. False when already on
     * the grid.
     */
    private fun handleBack(): Boolean {
        if (drawer.isOpen) {
            drawer.close()
            return true
        }
        if (fullscreen.isShowing) {
            fullscreen.exit()
            return true
        }
        val tab = tabs.active ?: return false
        val top = tab.top
        when {
            top.canGoBack() -> top.goBack()
            top === linkFromApp -> {
                linkFromApp = null
                if (top !== tab.webView) closePopup(tab, top)
                moveTaskToBack(true)
            }
            top !== tab.webView -> closePopup(tab, top)
            else -> showHome()
        }
        return true
    }

    private fun closePopup(tab: Tab, popup: WebView) {
        tabs.closePopup(popup)
        browser.setProgress(tab.progress, animate = false)
    }

    /** Whether [view] hasn't shown a page yet, like a pop-up whose first page is still on its way. */
    private fun isBlank(view: WebView): Boolean {
        val history = view.copyBackForwardList()
        if (history.size == 0) return true
        val url = history.currentItem?.url
        return history.size == 1 && (url.isNullOrEmpty() || url == "about:blank")
    }

    /** A pop-up opened only to reach another app (e.g. "Share to WhatsApp") closes once that app opens. */
    private fun closeIfBlank(view: WebView) {
        val tab = tabs.find(view) ?: return
        if (view === tab.webView || !isBlank(view)) return
        view.post { if (tab.popups.contains(view)) closePopup(tab, view) }
    }

    /** API 33+: only intercept back while there is something to go back from, so the system's
     *  predictive back-to-home animation still works on the grid. */
    private fun updateBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return
        val wanted = drawer.isOpen || fullscreen.isShowing || tabs.active != null
        if (wanted == backCallbackRegistered) return
        val callback = (backCallback ?: OnBackInvokedCallback { handleBack() }.also { backCallback = it }) as OnBackInvokedCallback
        if (wanted) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        } else {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback)
        }
        backCallbackRegistered = wanted
    }

    /** How many sites may stay loaded at once; phones with less memory keep fewer (see [Tabs]). */
    private fun liveSiteLimit(): Int {
        val manager = getSystemService(ActivityManager::class.java) ?: return Int.MAX_VALUE
        val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
        val gigabytes = memory.totalMem / (1024.0 * 1024 * 1024)
        return when {
            manager.isLowRamDevice || gigabytes < 3 -> 2
            gigabytes < 6 -> 3
            else -> Int.MAX_VALUE
        }
    }

    /** Runs [action] once the first frame has been drawn, so start-up work never delays it. */
    private fun afterFirstFrame(action: () -> Unit) {
        val decor = window.decorView
        decor.viewTreeObserver.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
            private var fired = false

            override fun onDraw() {
                if (fired) return
                fired = true
                decor.post {
                    decor.viewTreeObserver.removeOnDrawListener(this)
                    action()
                }
            }
        })
    }

    private companion object {
        const val REQUEST_FILE = 1
    }
}
