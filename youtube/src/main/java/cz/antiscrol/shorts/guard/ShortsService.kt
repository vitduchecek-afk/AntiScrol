package cz.antiscrol.shorts.guard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import cz.antiscrol.shorts.BuildConfig
import cz.antiscrol.shorts.Prefs
import cz.antiscrol.shorts.core.App
import cz.antiscrol.shorts.core.Box
import cz.antiscrol.shorts.core.Screen
import cz.antiscrol.shorts.core.ScreenReader
import cz.antiscrol.shorts.core.ShortsGuard
import cz.antiscrol.shorts.core.Verdict
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Watches the official YouTube app: closes the Shorts player and covers the ways into it.
 *
 * From other apps it takes only the package name, to recognise a Short opened by a link.
 * The decisions are made by [ShortsGuard] and [ScreenReader]; this class connects them to Android.
 */
class ShortsService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private var readerThread: HandlerThread? = null
    private var reader: Handler? = null

    private lateinit var prefs: Prefs
    private lateinit var overlays: Overlays
    private var guard = ShortsGuard()

    private var launchers: Set<String> = emptySet()
    private var keyboards: Set<String> = emptySet()
    private var inYouTube = false

    // Looking at the screen
    private var lastLook = 0L

    /** Last sign of the user doing something. Without one the screen is watched only lightly. */
    private var lastActive = 0L

    /** How many times in a row the system did not list YouTube's window. */
    private var misses = 0
    private val lookNow = Runnable { look() }

    // Covers
    private var shown: Screen? = null
    private var reading = false
    private var readAgain = false
    private var lastRead = 0L
    private val readNow = Runnable { readCovers() }

    /** Covers wait until then: something on the screen is moving. */
    private var movingUntil = 0L

    /** Distance the feed has scrolled, to correct a reading that was made on the way. */
    private var scrolled = 0

    // Closing a Short
    private var closing = false
    private var backs = 0
    private var nextBackAt = 0L
    private val closeStep = Runnable { continueClosing() }

    // Kept in a field: SharedPreferences holds its listeners weakly.
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> applyPrefs() }

    // ------------------------------------------------------------------ life cycle

    override fun onServiceConnected() {
        prefs = Prefs(this)
        overlays = Overlays(this).apply {
            onTabTapped = { showNotice("Shorts jsou vypnuté", "Zbytek YouTube funguje jako vždycky.") }
        }
        readerThread = HandlerThread("youtube-reader").also {
            it.start()
            reader = Handler(it.looper)
        }
        launchers = packageManager
            .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }.toSet()
        keyboards = getSystemService(InputMethodManager::class.java)
            .enabledInputMethodList.map { it.packageName }.toSet()
        prefs.store.registerOnSharedPreferenceChangeListener(prefsListener)
        applyPrefs()
        instance = this
        refreshRunning()
        log("connected, launchers=$launchers")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        shutDown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutDown()
        super.onDestroy()
    }

    private fun shutDown() {
        if (!::overlays.isInitialized) return
        if (instance === this) instance = null
        refreshRunning()
        prefs.store.unregisterOnSharedPreferenceChangeListener(prefsListener)
        main.removeCallbacksAndMessages(null)
        readerThread?.quitSafely()
        reader = null
        overlays.removeAll()
    }

    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!::overlays.isInitialized) return
        overlays.dark = prefs.darkCovers(newConfig)
        // After rotation the old positions are wrong.
        clearCovers()
        lookSoon()
    }

    private fun applyPrefs() {
        overlays.dark = prefs.darkCovers(resources.configuration)
        guard = ShortsGuard()
        inYouTube = false
        stopClosing()
        clearCovers()
        if (prefs.enabled) appKind(rootInActiveWindow?.packageName?.toString())?.let(::onApp)
        listen()
        log("enabled=${prefs.enabled}")
    }

    /** Outside YouTube only changes of the foreground app are of interest; the rest would cost battery. */
    private fun listen() {
        val types = if (prefs.enabled && inYouTube) IN_YOUTUBE else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val info = serviceInfo ?: return
        if (info.eventTypes == types) return
        info.eventTypes = types
        serviceInfo = info
    }

    // ------------------------------------------------------------------ events

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!::overlays.isInitialized || !prefs.enabled) return
        val fromYouTube = event.packageName?.toString() == YOUTUBE
        // A playing video changes its content all the time; a Short cannot open from that alone.
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) lastActive = now()
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                log("window of ${event.packageName} (${event.className})")
                val app = appKind(event.packageName?.toString())
                // A window of ours that is not the active one is just an overlay.
                val ours = event.packageName?.toString() == packageName && rootInActiveWindow?.packageName?.toString() != packageName
                if (app != null && !ours && !(fromYouTube && isOnlyPictureInPicture())) onApp(app)
                if (inYouTube) lookSoon()
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> if (inYouTube) lookSoon()
            AccessibilityEvent.TYPE_VIEW_CLICKED -> if (fromYouTube) {
                guard.onTouch()
                lookSoon()
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (fromYouTube) onScroll(event)
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if (fromYouTube) lookSoon()
        }
    }

    /** Null for windows that only lie over an app: the system bars, a keyboard. */
    private fun appKind(name: String?): App? = when (name) {
        null, "android", "com.android.systemui", in keyboards -> null
        YOUTUBE -> App.YOUTUBE
        packageName, in launchers -> App.LAUNCHER
        else -> App.OTHER
    }

    private fun isOnlyPictureInPicture(): Boolean =
        windows.any { it.isInPictureInPictureMode && it.root?.packageName?.toString() == YOUTUBE } &&
            TreeReader.findYouTube(windows) == null

    private fun onApp(app: App) {
        guard.onForeground(app, now())
        val entered = app == App.YOUTUBE
        if (entered == inYouTube) return
        inYouTube = entered
        log(if (entered) "YouTube opened" else "YouTube left")
        listen()
        if (entered) {
            // The opening animation moves the whole window; positions read during it are wrong.
            movingUntil = now() + OPENING_MS
            misses = 0
            lookSoon()
        } else {
            clearCovers()
        }
    }

    private fun onScroll(event: AccessibilityEvent) {
        val source = event.source
        val deltaY = scrollDelta(event)
        if (TreeReader.isPlayerScroller(source)) {
            val bounds = android.graphics.Rect().also { source?.getBoundsInScreen(it) }
            val verdict = guard.onPlayerScroll(deltaY, event.fromIndex, event.toIndex, bounds.height())
            log("player scroll dy=$deltaY items=${event.fromIndex}..${event.toIndex} -> $verdict")
            if (verdict == Verdict.CLOSE_NEXT) close(verdict)
        } else if (deltaY != null && deltaY != 0) {
            guard.onTouch()
            moveCovers(deltaY)
        }
        lookSoon()
    }

    /** Null when the system does not tell how far a view scrolled. */
    private fun scrollDelta(event: AccessibilityEvent): Int? {
        if (Build.VERSION.SDK_INT < 28) return null
        val undefined = event.scrollDeltaX == -1 && event.scrollDeltaY == -1
        return if (undefined) null else event.scrollDeltaY
    }

    // ------------------------------------------------------------------ the player

    private fun pace(interval: Long) = if (now() - lastActive < ACTIVE_MS) interval else interval * IDLE_FACTOR

    private fun lookSoon() {
        main.removeCallbacks(lookNow)
        main.postDelayed(lookNow, (lastLook + pace(LOOK_EVERY_MS) - now()).coerceAtLeast(0))
    }

    private fun look() {
        lastLook = now()
        if (!inYouTube || !prefs.enabled || closing) return
        val window = TreeReader.findYouTube(windows)
        if (window == null) {
            clearCovers()
            // The list of windows lags behind while YouTube is opening, and nothing may announce
            // when it is complete, so ask again.
            log("YouTube window not listed, try $misses, connection=${serviceInfo != null}, windows=${windows.size}")
            if (Build.VERSION.SDK_INT >= 33) clearCache()
            if (misses++ < MAX_MISSES) main.postDelayed({ lookSoon() }, MISS_RETRY_MS)
            return
        }
        misses = 0
        val verdict = guard.onPlayer(TreeReader.isPlayerOpen(window), now())
        if (verdict == Verdict.CLOSE_INSIDE || verdict == Verdict.CLOSE_NEXT) {
            close(verdict)
        } else {
            readCoversSoon()
        }
    }

    private fun close(reason: Verdict) {
        if (closing) return
        log("closing a Short: $reason")
        closing = true
        backs = 0
        nextBackAt = 0
        clearCovers()
        overlays.showCurtain(TreeReader.findYouTube(windows)?.bounds)
        if (reason == Verdict.CLOSE_NEXT) {
            overlays.showNotice("Jeden Short stačil", "Další už se neotevře.")
        } else {
            overlays.showNotice("Shorts jsou vypnuté", "Přehraje se jen Short z odkazu.")
        }
        continueClosing()
    }

    /** Presses Back, but only while the player is really there: otherwise Back would leave YouTube. */
    private fun continueClosing() {
        if (!closing) return
        val window = TreeReader.findYouTube(windows)
        if (window == null || !TreeReader.isPlayerOpen(window)) {
            log("closed after $backs× back")
            guard.onPlayer(false, now())
            stopClosing()
            lookSoon()
            return
        }
        if (now() >= nextBackAt) {
            if (backs == MAX_BACKS) {
                log("still open after $backs× back, going home")
                performGlobalAction(GLOBAL_ACTION_HOME)
                overlays.showNotice("Short nešel zavřít", "Proto se zavřel celý YouTube.")
                stopClosing()
                return
            }
            performGlobalAction(GLOBAL_ACTION_BACK)
            backs++
            nextBackAt = now() + BACK_EVERY_MS
        }
        main.postDelayed(closeStep, CLOSE_CHECK_MS)
    }

    private fun stopClosing() {
        closing = false
        main.removeCallbacks(closeStep)
        overlays.showCurtain(null)
    }

    // ------------------------------------------------------------------ covers

    private fun clearCovers() {
        shown = null
        main.removeCallbacks(readNow)
        overlays.hideCovers()
    }

    private fun readCoversSoon() {
        main.removeCallbacks(readNow)
        main.postDelayed(readNow, (maxOf(lastRead + pace(READ_EVERY_MS), movingUntil) - now()).coerceAtLeast(0))
    }

    /** Reads the whole YouTube window on another thread; it can take a while on slow phones. */
    private fun readCovers() {
        val worker = reader ?: return
        if (!inYouTube || closing) return
        if (reading) {
            readAgain = true
            return
        }
        val window = TreeReader.findYouTube(windows) ?: return clearCovers()
        reading = true
        val scrolledBefore = scrolled
        val started = now()
        worker.post {
            val screen = runCatching {
                ScreenReader.read(TreeReader.read(window), window.bounds, window.obstacles)
            }.getOrNull()
            main.post {
                reading = false
                lastRead = now()
                if (screen != null && inYouTube && !closing && prefs.enabled) {
                    log("covers tab=${screen.tab} shelves=${screen.shelves} in ${now() - started} ms")
                    show(screen.movedBy(scrolled - scrolledBefore))
                }
                if (readAgain) {
                    readAgain = false
                    readCoversSoon()
                }
            }
        }
    }

    private fun show(screen: Screen) {
        shown = screen
        overlays.showTab(screen.tab)
        overlays.showShelves(if (now() < movingUntil) emptyList() else screen.shelves)
    }

    /** Between two readings the covers follow the feed. In a fast fling they would lag, so they step aside. */
    private fun moveCovers(deltaY: Int) {
        scrolled += deltaY
        val screen = shown ?: return
        if (abs(deltaY) > screen.feed.height * FAST_SCROLL) movingUntil = now() + SETTLE_MS
        show(screen.movedBy(deltaY))
    }

    private fun Screen.movedBy(deltaY: Int): Screen {
        if (deltaY == 0) return this
        return copy(
            shelves = shelves
                .map { Box(it.left, it.top - deltaY, it.right, it.bottom - deltaY).clip(feed) }
                .filter { !it.isEmpty },
        )
    }

    private fun now() = SystemClock.elapsedRealtime()

    private fun log(message: String) {
        if (BuildConfig.DEBUG) Log.d("AntiScrolShorts", message)
    }

    companion object {
        private val runningState = MutableStateFlow(false)

        /** Whether the system has the service running right now. */
        val running: StateFlow<Boolean> = runningState

        private var instance: ShortsService? = null

        /** The system can drop its side of the connection without telling; then it has no info about us. */
        fun refreshRunning() {
            runningState.value = instance?.serviceInfo != null
        }

        private const val IN_YOUTUBE = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
            AccessibilityEvent.TYPE_WINDOWS_CHANGED or
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
            AccessibilityEvent.TYPE_VIEW_SCROLLED or
            AccessibilityEvent.TYPE_VIEW_CLICKED

        private const val LOOK_EVERY_MS = 80L
        private const val READ_EVERY_MS = 250L
        private const val ACTIVE_MS = 3_000L
        private const val IDLE_FACTOR = 5
        private const val SETTLE_MS = 180L
        private const val OPENING_MS = 400L
        private const val MISS_RETRY_MS = 300L
        private const val MAX_MISSES = 10
        private const val FAST_SCROLL = 0.12
        private const val MAX_BACKS = 3
        private const val BACK_EVERY_MS = 700L
        private const val CLOSE_CHECK_MS = 100L
    }
}
