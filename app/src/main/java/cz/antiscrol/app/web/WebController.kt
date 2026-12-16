package cz.antiscrol.app.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import cz.antiscrol.app.BuildConfig
import cz.antiscrol.core.Category
import cz.antiscrol.core.Decision
import cz.antiscrol.core.NavGuard
import cz.antiscrol.core.Rules
import cz.antiscrol.core.UrlPolicy
import cz.antiscrol.core.UserAgents
import org.json.JSONObject
import org.json.JSONTokener

enum class Section { STORIES, MESSAGES, ADD_STORY }

private const val LEAVE_CHECK_DELAY_MS = 1500L

/** After a tab switch inside the page: if the address has not changed by then, load it. */
private const val SPA_FALLBACK_MS = 1500L

private const val ADD_STORY_HINT = "Klepni na svůj kroužek s plusem vlevo v liště stories."

/**
 * Owns the WebView and enforces the URL policy on it.
 *
 * Three independent layers keep blocked pages away:
 *  1. shouldOverrideUrlLoading - full page loads and redirects,
 *  2. the injected script - in-page (history.pushState) navigation, asked before it happens,
 *  3. doUpdateVisitedHistory - whatever still got through is detected and navigated away from.
 */
@SuppressLint("SetJavaScriptEnabled")
class WebController(
    context: Context,
    private val host: Host,
    initialRules: Rules,
    profilesEnabled: Boolean,
) {
    interface Host {
        fun onShowFileChooser(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams?)
        fun onWebPermissionRequest(request: PermissionRequest)
        fun openExternal(url: String)
        fun showMessage(text: String)

        /** The page's renderer process died (e.g. killed for memory); the WebView is unusable. */
        fun onRendererGone()
    }

    /** The "Tohle je zablokované" screen is showing. */
    var blockedVisible by mutableStateOf(false)
        private set

    /** Which tab of the bottom bar the current page belongs to. */
    var section by mutableStateOf(Section.STORIES)
        private set

    /** Page load progress, 0-100. */
    var progress by mutableIntStateOf(0)
        private set

    /** Signed in to the site (its session cookie exists). */
    var loggedIn by mutableStateOf(false)
        private set

    /** Category of the page that is shown, null before the first one. */
    var category by mutableStateOf<Category?>(null)
        private set

    /** The first page has finished loading since the app started. */
    var firstPageShown by mutableStateOf(false)
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val script: String = context.assets.open("antiscrol.js").bufferedReader().use { it.readText() }

    @Volatile
    private var rules: Rules = initialRules

    @Volatile
    private var loginCheckedAt = 0L

    @Volatile
    private var loginCached = false

    private var pendingAddStory = false
    private var documentStartScript = false

    /** The current page finished loading (it is false while a full page load runs). */
    private var pageLoaded = false

    /** The post or reel on screen was opened from the time-limited feed. */
    private var contentFromFeed = false

    val webView: WebView = WebView(context)

    private val guard = NavGuard(
        policy = UrlPolicy(initialRules.policy, profilesEnabled),
        isLoggedIn = ::isLoggedIn,
        listener = object : NavGuard.Listener {
            override fun onAllowed(url: String, decision: Decision.Allow) {
                debugLog("allowed ${decision.category}")
                mainHandler.post { onPageAllowed(decision.category) }
            }

            override fun onBlockedAttempt(url: String) {
                debugLog("blocked attempt (in-page navigation refused)")
                mainHandler.post {
                    blockedVisible = true
                    // The page asked for a blocked route and was refused, so its own state may be
                    // inconsistent. Reload the page the user is really on (hidden by the overlay).
                    webView.reload()
                }
            }

            override fun onBlockedCommitted(url: String) {
                debugLog("blocked committed (leaving the page)")
                mainHandler.post {
                    blockedVisible = true
                    leaveBlockedPage()
                }
            }
        },
    )

    init {
        configure()
        loggedIn = isLoggedIn()
    }

    // ------------------------------------------------------------------ public API

    fun start() {
        webView.loadUrl(guard.policy.homeUrl)
    }

    fun openStories() {
        pendingAddStory = false
        navigate(guard.policy.homeUrl)
    }

    /** Straight to the login form (signed out, "/" is a landing page with an "Open app" button). */
    fun openLogin() {
        blockedVisible = false
        pendingAddStory = false
        webView.loadUrl(guard.policy.homeUrl.trimEnd('/') + "/accounts/login/")
    }

    fun openMessages() {
        pendingAddStory = false
        navigate(guard.policy.directUrl)
    }

    /** Goes to the stories row and taps the page's own "your story" control. */
    fun addStory() {
        blockedVisible = false
        if (guard.currentCategory == Category.HOME && pageLoaded) {
            triggerAddStory()
        } else {
            pendingAddStory = true
            navigate(guard.policy.homeUrl)
        }
    }

    /** Opens or closes the home feed (the app keeps track of the daily time limit). */
    fun setFeedOpen(open: Boolean) {
        if (guard.policy.feedOpen == open) return
        guard.policy = guard.policy.with(feedOpen = open)
        webView.evaluateJavascript("window.__antiscrol&&window.__antiscrol.refresh()", null)
        if (!open && contentFromFeed) {
            // A post opened from the feed does not stay on screen once the time is up.
            contentFromFeed = false
            navigate(guard.policy.homeUrl)
        }
    }

    /**
     * Back button. Steps back to the nearest history entry that is allowed from here, so it
     * can never end on a blocked page. Returns false when there is nowhere to go back to.
     */
    fun handleBack(): Boolean {
        if (blockedVisible) {
            blockedVisible = false
            return true
        }
        return goBackToAllowed()
    }

    /** The button on the blocked screen. */
    fun dismissBlockedToStories() {
        blockedVisible = false
        pendingAddStory = false
        if (guard.currentCategory != Category.HOME) webView.loadUrl(guard.policy.homeUrl)
    }

    fun setProfilesEnabled(enabled: Boolean) {
        if (guard.policy.profilesEnabled == enabled) return
        guard.policy = guard.policy.with(profilesEnabled = enabled)
        // If the user is on a profile right now, the reload makes the policy catch it.
        webView.reload()
    }

    fun updateRules(newRules: Rules) {
        rules = newRules
        guard.policy = UrlPolicy(newRules.policy, guard.policy.profilesEnabled, guard.policy.feedOpen)
        webView.evaluateJavascript("window.__antiscrol&&window.__antiscrol.refresh()", null)
    }

    fun isAppHost(hostName: String?): Boolean = guard.policy.isAppHost(hostName)

    /** Signs out by deleting everything the WebView stored. */
    fun clearAllData(onDone: () -> Unit) {
        blockedVisible = false
        pendingAddStory = false
        WebStorage.getInstance().deleteAllData()
        webView.clearCache(true)
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
            loginCheckedAt = 0L
            loggedIn = false
            guard.reset()
            webView.clearHistory()
            webView.loadUrl(guard.policy.homeUrl)
            onDone()
        }
    }

    fun onResume() {
        webView.onResume()
    }

    fun onPause() {
        webView.onPause()
        CookieManager.getInstance().flush()
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
    }

    /** Debug builds only, see MainActivity.handleTestIntent. */
    fun runTestCommand(command: String) {
        if (!BuildConfig.DEBUG) return
        val argument = command.substringAfter(':', "")
        val quoted = "'" + argument.replace("\\", "").replace("'", "") + "'"
        when (command.substringBefore(':')) {
            "load" -> webView.loadUrl(argument)
            "push" -> webView.evaluateJavascript("history.pushState(null,'',$quoted)", null)
            "replace" -> webView.evaluateJavascript("history.replaceState(null,'',$quoted)", null)
            "assign" -> webView.evaluateJavascript("location.href=$quoted", null)
            // Uses an untouched pushState taken from a fresh iframe, i.e. it goes around the
            // page script's wrapper. Only doUpdateVisitedHistory can catch this one.
            "rawpush" -> webView.evaluateJavascript(
                "(function(){var f=document.createElement('iframe');f.style.display='none';" +
                    "document.documentElement.appendChild(f);" +
                    "f.contentWindow.History.prototype.pushState.call(history,null,'',$quoted);})()",
                null,
            )
            "state" -> webView.evaluateJavascript(
                "AntiScrolBridge.report('state',location.pathname+' '+JSON.stringify(window.__antiscrol?window.__antiscrol.state():null))",
                null,
            )
        }
    }

    // ------------------------------------------------------------------ internals

    private fun debugLog(message: String) {
        if (BuildConfig.DEBUG) android.util.Log.d("AntiScrol", message)
    }

    private fun onPageAllowed(newCategory: Category) {
        val previous = category
        contentFromFeed = (newCategory == Category.CONTENT || newCategory == Category.REELS_VIEWER) &&
            guard.policy.feedOpen &&
            (previous == Category.HOME || (contentFromFeed && previous == newCategory))
        category = newCategory
        section = sectionOf(newCategory)
        refreshLoginState()
        if (pendingAddStory && newCategory == Category.HOME && pageLoaded) {
            // Arrived through an in-page switch: no page load will finish, so act here.
            pendingAddStory = false
            mainHandler.postDelayed({ triggerAddStory() }, 1200)
        }
    }

    private fun refreshLoginState() {
        loginCheckedAt = 0L
        val now = isLoggedIn()
        if (now && !loggedIn) {
            // Write the new session to disk right away, so it survives the app being killed.
            CookieManager.getInstance().flush()
        }
        loggedIn = now
    }

    /**
     * Goes to [url]. When the page is already running, it taps the page's own link instead of
     * reloading: the site then switches views in a fraction of the time a full load takes.
     */
    private fun navigate(url: String) {
        blockedVisible = false
        val path = pathOf(url)
        val here = webView.url
        val hereAllowed = here != null && guard.check(here) is Decision.Allow
        if (hereAllowed && pathOf(here) == path) return
        val hereInApp = here != null && guard.policy.isAppHost(Uri.parse(here).host)
        if (!pageLoaded || !hereAllowed || !hereInApp || !loggedIn) {
            webView.loadUrl(url)
            return
        }
        webView.evaluateJavascript("window.__antiscrol?window.__antiscrol.go(${JSONObject.quote(path)}):false") { result ->
            if (result != "true") {
                webView.loadUrl(url)
                return@evaluateJavascript
            }
            mainHandler.postDelayed({
                if (pathOf(webView.url) != path) {
                    debugLog("in-page switch to $path did not happen, loading it")
                    webView.loadUrl(url)
                }
            }, SPA_FALLBACK_MS)
        }
    }

    private fun sectionOf(category: Category): Section = when (category) {
        Category.DIRECT, Category.CONTENT, Category.REELS_VIEWER -> Section.MESSAGES
        Category.CREATE -> Section.ADD_STORY
        else -> Section.STORIES
    }

    /** Called from the JavaScript bridge thread, hence the short cache. */
    private fun isLoggedIn(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - loginCheckedAt < 1000) return loginCached
        val cookies = try {
            CookieManager.getInstance().getCookie(rules.policy.homeUrl)
        } catch (e: Exception) {
            null
        }
        val loggedIn = cookies?.split(';')?.any {
            val name = it.substringBefore('=').trim()
            val value = it.substringAfter('=', "").trim()
            name == "sessionid" && value.isNotEmpty()
        } == true
        loginCached = loggedIn
        loginCheckedAt = now
        return loggedIn
    }

    private fun goBackToAllowed(): Boolean {
        val history = webView.copyBackForwardList()
        val current = history.currentIndex
        if (BuildConfig.DEBUG) {
            val entries = (0 until history.size).joinToString { pathOf(history.getItemAtIndex(it)?.url) }
            debugLog("history: current=$current entries=[$entries]")
        }
        for (index in current - 1 downTo 0) {
            val url = history.getItemAtIndex(index)?.url ?: continue
            if (guard.check(url) is Decision.Allow) {
                debugLog("going back ${current - index} step(s) to ${pathOf(url)}")
                webView.goBackOrForward(index - current)
                return true
            }
        }
        return false
    }

    private fun leaveBlockedPage() {
        if (!goBackToAllowed()) {
            debugLog("no allowed page to go back to, loading home")
            webView.loadUrl(guard.policy.homeUrl)
        }
        // Do not trust that the step back worked: check where the WebView really is.
        mainHandler.postDelayed({ ensureNotOnBlockedPage() }, LEAVE_CHECK_DELAY_MS)
    }

    private fun ensureNotOnBlockedPage() {
        val url = webView.url ?: return
        if (guard.check(url) is Decision.Allow) return
        debugLog("still on ${pathOf(url)}, loading home")
        webView.loadUrl(guard.policy.homeUrl)
    }

    private fun pathOf(url: String?): String = try {
        Uri.parse(url.orEmpty()).path ?: "?"
    } catch (e: Exception) {
        "?"
    }

    /**
     * Taps the "your story" control like a finger would. The site opens its file picker only
     * for a real tap, so a script click would do nothing.
     */
    private fun triggerAddStory() {
        pendingAddStory = false
        webView.evaluateJavascript("window.__antiscrol?window.__antiscrol.addStoryTarget():''") { raw ->
            val target = try {
                (JSONTokener(raw ?: "").nextValue() as? String)?.takeIf { it.isNotEmpty() }?.let { JSONObject(it) }
            } catch (e: Exception) {
                null
            }
            val viewportWidth = target?.optDouble("vw", 0.0) ?: 0.0
            if (target == null || viewportWidth <= 0.0 || webView.width <= 0) {
                host.showMessage(ADD_STORY_HINT)
                return@evaluateJavascript
            }
            val scale = webView.width / viewportWidth
            tapAt((target.optDouble("x") * scale).toFloat(), (target.optDouble("y") * scale).toFloat())
        }
    }

    private fun tapAt(x: Float, y: Float) {
        if (x < 0 || y < 0 || x > webView.width || y > webView.height) {
            host.showMessage(ADD_STORY_HINT)
            return
        }
        val downTime = SystemClock.uptimeMillis()
        dispatchTouch(downTime, downTime, MotionEvent.ACTION_DOWN, x, y)
        mainHandler.postDelayed({
            dispatchTouch(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y)
        }, 60)
    }

    private fun dispatchTouch(downTime: Long, eventTime: Long, action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(downTime, eventTime, action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        webView.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun inject(view: WebView) {
        // Idempotent: the script returns immediately when it is already installed in the page.
        view.evaluateJavascript(script, null)
    }

    private fun configure() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        settings.allowFileAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        // The same user agent mobile Chrome on this phone sends (no "wv" marker).
        settings.userAgentString = UserAgents.chromeLike(settings.userAgentString)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            // Do not send the app's package name with every request.
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
        }

        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(webView, true)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.OFF_SCREEN_PRERASTER)) {
            // Draws a bit beyond the visible area, so scrolling and switching feel smoother.
            WebSettingsCompat.setOffscreenPreRaster(settings, true)
        }
        // Lets the phone's password manager (Google, Bitwarden, ...) fill in the login form.
        webView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES

        webView.overScrollMode = View.OVER_SCROLL_NEVER
        webView.addJavascriptInterface(Bridge(), "AntiScrolBridge")

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                WebViewCompat.addDocumentStartJavaScript(webView, script, setOf("*"))
                documentStartScript = true
            } catch (e: Exception) {
                documentStartScript = false
            }
        }

        webView.webViewClient = Client()
        webView.webChromeClient = Chrome()
    }

    /** Exposed to the page as `AntiScrolBridge`. Methods run on the WebView's bridge thread. */
    private inner class Bridge {
        @JavascriptInterface
        fun getConfig(): String = rules.uiJson()

        @JavascriptInterface
        fun check(url: String?): String = guard.encode(guard.check(url.orEmpty()))

        @JavascriptInterface
        fun commit(url: String?): String {
            val verdict = guard.encode(guard.commit(url.orEmpty()))
            debugLog("page is at ${pathOf(url)} -> $verdict")
            return verdict
        }

        @JavascriptInterface
        fun blocked(url: String?) {
            guard.reportBlockedAttempt(url.orEmpty())
        }

        @JavascriptInterface
        fun report(event: String?, detail: String?) {
            // Diagnostics only (e.g. "safeMode"); nothing leaves the device.
            android.util.Log.d("AntiScrol", "page: $event $detail")
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            val url = request.url.toString()
            return when (guard.check(url)) {
                is Decision.Allow -> false
                is Decision.Block -> {
                    debugLog("blocked load (page load cancelled)")
                    blockedVisible = true
                    true
                }
                Decision.External -> {
                    host.openExternal(url)
                    true
                }
                Decision.Ignore -> true
            }
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            progress = 0
            pageLoaded = false
            if (!documentStartScript) inject(view)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            inject(view)
            pageLoaded = true
            firstPageShown = true
            CookieManager.getInstance().flush()
            refreshLoginState()
            if (pendingAddStory && guard.currentCategory == Category.HOME) {
                pendingAddStory = false
                // Give the page a moment to render the stories row.
                mainHandler.postDelayed({ triggerAddStory() }, 1500)
            }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // Without this the whole app would be killed together with the page.
            android.util.Log.w("AntiScrol", "renderer gone (crashed=${detail.didCrash()})")
            mainHandler.post { host.onRendererGone() }
            return true
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            // Also called for in-page navigation, independently of the injected script.
            debugLog("webview is at ${pathOf(url)} (reload=$isReload)")
            if (url != null) guard.commit(url)
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            progress = newProgress
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?,
        ): Boolean {
            if (filePathCallback == null) return false
            host.onShowFileChooser(filePathCallback, fileChooserParams)
            return true
        }

        override fun onPermissionRequest(request: PermissionRequest?) {
            if (request == null) return
            mainHandler.post { host.onWebPermissionRequest(request) }
        }
    }
}
