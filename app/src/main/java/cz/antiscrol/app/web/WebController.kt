package cz.antiscrol.app.web

import android.annotation.SuppressLint
import android.app.ActivityManager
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
import android.widget.FrameLayout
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
import java.util.concurrent.Executors

enum class Section { STORIES, MESSAGES, ADD_STORY }

private const val LEAVE_CHECK_DELAY_MS = 1500L

/** After a switch inside the page: if the address has not changed by then, load it. */
private const val SPA_FALLBACK_MS = 4000L

/** The messages page starts loading in the background this long after the stories page is done. */
private const val PRELOAD_DELAY_MS = 2500L

/** How long a page loaded in the background may keep drawing before it is put to sleep. */
private const val PRELOAD_SETTLE_MS = 4000L

/** Longest wait for the first picture of the page that is being switched to. */
private const val SWITCH_TIMEOUT_MS = 250L

private const val ADD_STORY_HINT = "Klepni na svůj kroužek s plusem vlevo v liště stories."

/**
 * Owns the web pages and enforces the URL policy on them.
 *
 * Stories and messages are two separate pages ([Pane]) lying on top of each other in
 * [container]. Switching tabs only changes which one is visible: it is instant, each keeps
 * its place, and the home page with the feed never has a chance to show through.
 *
 * Three independent layers keep blocked pages away, in each pane:
 *  1. shouldOverrideUrlLoading - full page loads and redirects,
 *  2. the injected script - in-page (history.pushState) navigation, asked before it happens,
 *  3. doUpdateVisitedHistory - whatever still got through is detected and navigated away from.
 */
@SuppressLint("SetJavaScriptEnabled")
class WebController(
    private val context: Context,
    private val host: Host,
    initialRules: Rules,
    private var profilesEnabled: Boolean,
) {
    interface Host {
        fun onShowFileChooser(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams?)
        fun onWebPermissionRequest(request: PermissionRequest)
        fun openExternal(url: String)
        fun showMessage(text: String)

        /** The pages' renderer process died (e.g. killed for memory); the WebViews are unusable. */
        fun onRendererGone()
    }

    /** The "Tohle je zablokované" screen is showing. */
    var blockedVisible by mutableStateOf(false)
        private set

    /** Which tab of the bottom bar the current page belongs to. */
    var section by mutableStateOf(Section.STORIES)
        private set

    /** Load progress of the visible page, 0-100. */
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

    /** The visible page has something to show (false while it loads for the first time). */
    var visiblePageReady by mutableStateOf(false)
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val background = Executors.newSingleThreadExecutor()
    private val script: String = context.assets.open("antiscrol.js").bufferedReader().use { it.readText() }
    private val lowMemory =
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true

    @Volatile
    private var rules: Rules = initialRules

    @Volatile
    private var loginCheckedAt = 0L

    @Volatile
    private var loginCached = false

    private var pendingAddStory = false
    private var rendererGone = false
    private var appPaused = false
    private var switchCount = 0

    /** Holds both pages; the only view the UI has to place. */
    val container = FrameLayout(context)

    private val stories = Pane(PaneKind.STORIES)
    private var messages: Pane? = null
    private var active: Pane = stories

    init {
        loggedIn = isLoggedIn()
    }

    // ------------------------------------------------------------------ public API

    fun start() {
        stories.webView.loadUrl(stories.rootUrl)
    }

    fun openStories() {
        blockedVisible = false
        pendingAddStory = false
        if (active !== stories) {
            show(stories)
            if (stories.guard.currentCategory == Category.CREATE) stories.navigate(stories.rootUrl)
        } else {
            stories.navigate(stories.rootUrl)
        }
    }

    /** Straight to the login form (signed out, "/" is a landing page with an "Open app" button). */
    fun openLogin() {
        blockedVisible = false
        pendingAddStory = false
        show(stories)
        stories.webView.loadUrl(stories.rootUrl.trimEnd('/') + "/accounts/login/")
    }

    /** Shows the messages where they were left; tapped once more, goes to the list of chats. */
    fun openMessages() {
        blockedVisible = false
        pendingAddStory = false
        val pane = messages
        when {
            pane == null -> show(createMessages())
            active === pane -> pane.navigate(pane.rootUrl)
            else -> {
                // Left on a page that is not messages (a redirect in the background): start again.
                if (pane.guard.currentCategory == Category.HOME) pane.webView.loadUrl(pane.rootUrl)
                show(pane)
            }
        }
    }

    /** Goes to the stories row and taps the page's own "your story" control. */
    fun addStory() {
        blockedVisible = false
        val switched = active !== stories
        show(stories)
        if (stories.guard.currentCategory == Category.HOME && stories.pageLoaded) {
            // A page that was hidden a moment ago needs a frame or two before it takes a tap.
            if (switched) mainHandler.postDelayed({ triggerAddStory() }, 350) else triggerAddStory()
        } else {
            pendingAddStory = true
            stories.navigate(stories.rootUrl)
        }
    }

    /** Opens or closes the home feed (the app keeps track of the daily time limit). */
    fun setFeedOpen(open: Boolean) {
        if (stories.guard.policy.feedOpen == open) return
        stories.guard.policy = stories.guard.policy.with(feedOpen = open)
        stories.refreshScript()
        if (!open && stories.contentFromFeed) {
            // A post opened from the feed does not stay on screen once the time is up.
            stories.contentFromFeed = false
            stories.navigate(stories.rootUrl)
        }
    }

    /**
     * Back button. Steps back to the nearest history entry that is allowed from here, so it
     * can never end on a blocked page; from the first page of messages it goes to stories.
     * Returns false when there is nowhere to go back to.
     */
    fun handleBack(): Boolean {
        if (blockedVisible) {
            blockedVisible = false
            return true
        }
        if (active.goBackToAllowed()) return true
        if (active !== stories && loggedIn) {
            show(stories)
            return true
        }
        return false
    }

    /** The button on the blocked screen. */
    fun dismissBlockedToStories() {
        blockedVisible = false
        pendingAddStory = false
        show(stories)
        if (stories.guard.currentCategory != Category.HOME) stories.webView.loadUrl(stories.rootUrl)
    }

    fun setProfilesEnabled(enabled: Boolean) {
        if (profilesEnabled == enabled) return
        profilesEnabled = enabled
        for (pane in panes()) {
            pane.guard.policy = pane.guard.policy.with(profilesEnabled = enabled)
            // If a profile is open right now, the reload makes the policy catch it.
            if (!enabled && pane.guard.currentCategory == Category.PROFILE) pane.webView.reload()
        }
    }

    fun updateRules(newRules: Rules) {
        rules = newRules
        for (pane in panes()) {
            pane.guard.policy = UrlPolicy(newRules.policy, profilesEnabled, pane.guard.policy.feedOpen)
            pane.refreshScript()
        }
    }

    fun isAppHost(hostName: String?): Boolean = stories.guard.policy.isAppHost(hostName)

    /** Signs out by deleting everything the WebView stored. */
    fun clearAllData(onDone: () -> Unit) {
        blockedVisible = false
        pendingAddStory = false
        dropMessages()
        WebStorage.getInstance().deleteAllData()
        stories.webView.clearCache(true)
        CookieManager.getInstance().removeAllCookies {
            flushCookies()
            loginCheckedAt = 0L
            loggedIn = false
            stories.guard.reset()
            stories.webView.clearHistory()
            stories.webView.loadUrl(stories.rootUrl)
            onDone()
        }
    }

    fun onResume() {
        appPaused = false
        for (pane in panes()) if (!pane.asleep) pane.webView.onResume()
        if (stories.pageLoaded) mainHandler.postDelayed({ preloadMessages() }, PRELOAD_DELAY_MS)
    }

    fun onPause() {
        appPaused = true
        for (pane in panes()) pane.webView.onPause()
        flushCookies()
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        (container.parent as? ViewGroup)?.removeView(container)
        val all = panes()
        container.removeAllViews()
        for (pane in all) pane.webView.destroy()
        messages = null
        background.shutdown()
    }

    /** Debug builds only, see MainActivity.handleTestIntent. */
    fun runTestCommand(command: String) {
        if (!BuildConfig.DEBUG) return
        val webView = active.webView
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
            // Works signed out too: the second page then ends up at the sign-in form.
            "tab" -> if (argument == "messages") openMessages() else openStories()
            "state" -> webView.evaluateJavascript(
                "AntiScrolBridge.report('state',location.pathname+' '+JSON.stringify(window.__antiscrol?window.__antiscrol.state():null))",
                null,
            )
        }
    }

    // ------------------------------------------------------------------ the two pages

    private fun panes(): List<Pane> = listOfNotNull(stories, messages)

    private fun createMessages(): Pane {
        messages?.let { return it }
        debugLog("creating the messages page")
        val pane = Pane(PaneKind.MESSAGES)
        messages = pane
        pane.webView.loadUrl(pane.rootUrl)
        return pane
    }

    /** Signed out: the second page would only be another sign-in form. */
    private fun dropMessages() {
        val pane = messages ?: return
        show(stories)
        messages = null
        container.removeView(pane.webView)
        pane.webView.destroy()
    }

    /** Loads messages behind the stories page, so that the first switch is instant too. */
    private fun preloadMessages() {
        if (lowMemory || appPaused || messages != null || !loggedIn) return
        if (stories.guard.currentCategory != Category.HOME) return
        createMessages()
    }

    private fun show(pane: Pane) {
        if (active === pane) return
        debugLog("showing ${pane.kind}")
        val previous = active
        active = pane
        publish()

        // The previous page stays on top until the new one has a picture ready: no white flash.
        previous.webView.translationZ = 1f
        pane.webView.translationZ = 0f
        pane.wakeUp()
        val token = ++switchCount
        val finish = {
            if (token == switchCount) {
                switchCount++
                for (other in panes()) if (other !== active) other.sleep()
                active.webView.translationZ = 0f
                active.webView.requestFocus()
            }
        }
        if (pane.pageLoaded) {
            pane.webView.postVisualStateCallback(
                token.toLong(),
                object : WebView.VisualStateCallback() {
                    override fun onComplete(requestId: Long) {
                        finish()
                    }
                },
            )
            mainHandler.postDelayed({ finish() }, SWITCH_TIMEOUT_MS)
        } else {
            finish()
        }
    }

    /** Copies the state of the visible page to what the UI shows. */
    private fun publish() {
        category = active.guard.currentCategory
        section = when {
            active === messages -> Section.MESSAGES
            category == Category.CREATE -> Section.ADD_STORY
            else -> Section.STORIES
        }
        progress = active.progress
        visiblePageReady = active.everLoaded
    }

    private fun flushCookies() {
        // Writes to disk; done elsewhere so that it cannot hold up the screen.
        if (!background.isShutdown) background.execute { CookieManager.getInstance().flush() }
    }

    // ------------------------------------------------------------------ internals

    private fun debugLog(message: String) {
        if (BuildConfig.DEBUG) android.util.Log.d("AntiScrol", message)
    }

    private fun refreshLoginState() {
        loginCheckedAt = 0L
        val now = isLoggedIn()
        if (now == loggedIn) return
        loggedIn = now
        // Write a new session to disk right away, so it survives the app being killed.
        if (now) flushCookies() else mainHandler.post { if (!loggedIn) dropMessages() }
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
        val webView = stories.webView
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
        val webView = stories.webView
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
        stories.webView.dispatchTouchEvent(event)
        event.recycle()
    }

    private enum class PaneKind { STORIES, MESSAGES }

    /** One web page with its own history, guard and copy of the page script. */
    private inner class Pane(val kind: PaneKind) {
        val webView = WebView(context)

        val guard = NavGuard(
            policy = UrlPolicy(rules.policy, profilesEnabled),
            isLoggedIn = this@WebController::isLoggedIn,
            listener = object : NavGuard.Listener {
                override fun onAllowed(url: String, decision: Decision.Allow) {
                    debugLog("allowed ${decision.category}")
                    mainHandler.post { onPageAllowed(url, decision.category) }
                }

                override fun onBlockedAttempt(url: String) {
                    debugLog("blocked attempt (in-page navigation refused)")
                    mainHandler.post {
                        if (isActive) blockedVisible = true
                        // The page asked for a blocked route and was refused, so its own state may be
                        // inconsistent. Reload the page the user is really on (hidden by the overlay).
                        webView.reload()
                    }
                }

                override fun onBlockedCommitted(url: String) {
                    debugLog("blocked committed (leaving the page)")
                    mainHandler.post {
                        if (isActive) blockedVisible = true
                        leaveBlockedPage()
                    }
                }
            },
        )

        /** Where this page starts: the stories row or the list of chats. */
        val rootUrl: String
            get() = if (kind == PaneKind.STORIES) guard.policy.homeUrl else guard.policy.directUrl

        val isActive: Boolean get() = active === this

        /** The current page finished loading (it is false while a full page load runs). */
        var pageLoaded = false

        /** Some page has finished loading here. */
        var everLoaded = false
        var progress = 0

        /** Hidden and paused. */
        var asleep = false

        /** The post or reel on screen was opened from the time-limited feed. */
        var contentFromFeed = false
        private var previousCategory: Category? = null
        private var documentStartScript = false
        private var returnedToRootAt = 0L

        init {
            configure()
            container.addView(
                webView,
                if (kind == PaneKind.STORIES) -1 else 0,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
            if (kind != PaneKind.STORIES) webView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }

        fun refreshScript() {
            webView.evaluateJavascript("window.__antiscrol&&window.__antiscrol.refresh()", null)
        }

        fun sleep() {
            if (asleep) return
            asleep = true
            webView.evaluateJavascript("window.__antiscrol&&window.__antiscrol.sleep()", null)
            webView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            webView.visibility = View.INVISIBLE
            webView.onPause()
        }

        fun wakeUp() {
            webView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            webView.visibility = View.VISIBLE
            if (!asleep) return
            asleep = false
            webView.onResume()
            webView.evaluateJavascript("window.__antiscrol&&window.__antiscrol.wake()", null)
        }

        /** Does [category] belong to the other page? */
        private fun belongsElsewhere(category: Category): Boolean = when (kind) {
            PaneKind.STORIES -> category == Category.DIRECT && isLoggedIn()
            PaneKind.MESSAGES -> category == Category.HOME
        }

        /** Shows [url] in the page it belongs to. Returns false when that is this one. */
        fun handOver(url: String, resetThis: Boolean): Boolean {
            val decision = guard.check(url) as? Decision.Allow ?: return false
            if (!belongsElsewhere(decision.category)) return false
            debugLog("$kind hands over ${pathOf(url)}")
            mainHandler.post {
                val fromHere = isActive
                if (kind == PaneKind.MESSAGES && guard.currentCategory != Category.DIRECT && guard.currentCategory != Category.HOME) {
                    // Closing a story or a reel somebody sent: the site would go home, but the
                    // user came from a conversation.
                    if (!goBackToAllowed(only = Category.DIRECT)) webView.loadUrl(rootUrl)
                    return@post
                }
                if (resetThis) returnToRoot()
                // A page in the background must not pull the user away from what they are doing.
                if (!fromHere) return@post
                if (kind == PaneKind.STORIES) {
                    val existing = messages
                    val target = existing ?: createMessages()
                    if (pathOf(url) != pathOf(target.rootUrl)) target.webView.loadUrl(url)
                    show(target)
                } else {
                    show(stories)
                }
            }
            return true
        }

        private fun returnToRoot() {
            val now = SystemClock.elapsedRealtime()
            if (now - returnedToRootAt < 10_000) return
            returnedToRootAt = now
            webView.loadUrl(rootUrl)
        }

        private fun onPageAllowed(url: String, newCategory: Category) {
            val previous = previousCategory
            previousCategory = newCategory
            contentFromFeed = (newCategory == Category.CONTENT || newCategory == Category.REELS_VIEWER) &&
                guard.policy.feedOpen &&
                (previous == Category.HOME || (contentFromFeed && previous == newCategory))
            if (isActive) publish()
            refreshLoginState()
            if (belongsElsewhere(newCategory)) {
                // Neither the link nor the pushState check caught it (a redirect, for example).
                handOver(url, resetThis = true)
                return
            }
            if (kind == PaneKind.STORIES && pendingAddStory && newCategory == Category.HOME && pageLoaded) {
                // Arrived through an in-page switch: no page load will finish, so act here.
                pendingAddStory = false
                mainHandler.postDelayed({ triggerAddStory() }, 1200)
            }
        }

        /**
         * Goes to [url]. When the page is already running, it taps the page's own link instead of
         * reloading: the site then switches views in a fraction of the time a full load takes.
         */
        fun navigate(url: String) {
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
                    if (pathOf(webView.url) == pathOf(here)) {
                        debugLog("in-page switch to $path did not happen, loading it")
                        webView.loadUrl(url)
                    }
                }, SPA_FALLBACK_MS)
            }
        }

        fun goBackToAllowed(only: Category? = null): Boolean {
            val history = webView.copyBackForwardList()
            val current = history.currentIndex
            if (BuildConfig.DEBUG) {
                val entries = (0 until history.size).joinToString { pathOf(history.getItemAtIndex(it)?.url) }
                debugLog("history: current=$current entries=[$entries]")
            }
            for (index in current - 1 downTo 0) {
                val url = history.getItemAtIndex(index)?.url ?: continue
                val decision = guard.check(url)
                if (decision is Decision.Allow && !belongsElsewhere(decision.category) &&
                    (only == null || decision.category == only)
                ) {
                    debugLog("going back ${current - index} step(s) to ${pathOf(url)}")
                    webView.goBackOrForward(index - current)
                    return true
                }
            }
            return false
        }

        private fun leaveBlockedPage() {
            if (!goBackToAllowed()) {
                debugLog("no allowed page to go back to, loading the first page")
                webView.loadUrl(rootUrl)
            }
            // Do not trust that the step back worked: check where the WebView really is.
            mainHandler.postDelayed({ ensureNotOnBlockedPage() }, LEAVE_CHECK_DELAY_MS)
        }

        private fun ensureNotOnBlockedPage() {
            val url = webView.url ?: return
            if (guard.check(url) is Decision.Allow) return
            debugLog("still on ${pathOf(url)}, loading the first page")
            webView.loadUrl(rootUrl)
        }

        private fun inject() {
            // Idempotent: the script returns immediately when it is already installed in the page.
            webView.evaluateJavascript(script, null)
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

            if (WebViewFeature.isFeatureSupported(WebViewFeature.OFF_SCREEN_PRERASTER) && !lowMemory) {
                // Keeps the picture of a hidden page ready, so switching tabs shows it at once.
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

            /** A tapped link. True: the app shows it in the other page, this one stays as it is. */
            @JavascriptInterface
            fun openTab(url: String?): Boolean = this@Pane.handOver(url.orEmpty(), resetThis = false)

            /** The same for a route the page's code has already started to change to. */
            @JavascriptInterface
            fun handOver(url: String?): Boolean = this@Pane.handOver(url.orEmpty(), resetThis = true)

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
                    is Decision.Allow -> handOver(url, resetThis = !pageLoaded)
                    is Decision.Block -> {
                        debugLog("blocked load (page load cancelled)")
                        if (isActive) blockedVisible = true
                        true
                    }
                    Decision.External -> {
                        if (isActive) host.openExternal(url)
                        true
                    }
                    Decision.Ignore -> true
                }
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                reportProgress(0)
                pageLoaded = false
                if (!documentStartScript) inject()
            }

            override fun onPageFinished(view: WebView, url: String?) {
                inject()
                pageLoaded = true
                everLoaded = true
                firstPageShown = true
                if (isActive) publish()
                refreshLoginState()
                if (kind == PaneKind.MESSAGES) {
                    // Loaded in the background: let it finish drawing, then stop its work.
                    mainHandler.postDelayed({ if (messages === this@Pane && !isActive) sleep() }, PRELOAD_SETTLE_MS)
                    return
                }
                if (pendingAddStory && guard.currentCategory == Category.HOME) {
                    pendingAddStory = false
                    // Give the page a moment to render the stories row.
                    mainHandler.postDelayed({ triggerAddStory() }, 1500)
                }
                if (guard.currentCategory == Category.HOME) {
                    mainHandler.postDelayed({ preloadMessages() }, PRELOAD_DELAY_MS)
                }
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                // Without this the whole app would be killed together with the page.
                android.util.Log.w("AntiScrol", "renderer gone (crashed=${detail.didCrash()})")
                // Both pages share one renderer, so this is reported twice.
                if (!rendererGone) {
                    rendererGone = true
                    mainHandler.post { host.onRendererGone() }
                }
                return true
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                // Also called for in-page navigation, independently of the injected script.
                debugLog("webview is at ${pathOf(url)} (reload=$isReload)")
                if (url != null) guard.commit(url)
            }
        }

        private fun reportProgress(value: Int) {
            progress = value
            if (isActive) this@WebController.progress = value
        }

        private inner class Chrome : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                reportProgress(newProgress)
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
}
