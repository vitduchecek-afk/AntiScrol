package cz.antiscrol.shorts.guard

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import cz.antiscrol.shorts.BuildConfig
import cz.antiscrol.shorts.LockAdmin
import cz.antiscrol.shorts.Locks
import cz.antiscrol.shorts.Prefs
import cz.antiscrol.shorts.R
import cz.antiscrol.shorts.core.App
import cz.antiscrol.shorts.core.AppGuard
import cz.antiscrol.shorts.core.Move
import cz.antiscrol.shorts.core.Rules
import cz.antiscrol.shorts.core.Scroll
import cz.antiscrol.shorts.core.SelfGuard
import cz.antiscrol.shorts.core.inWords
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Watches the apps in [Guarded] and the same sites in browsers, and takes the user back from
 * endless videos and feeds. It draws nothing: it only presses Back or a button of the app and
 * scrolls lists back to the top.
 *
 * From other apps it takes only the package name, to recognise a video opened by a link.
 * The decisions are made by [AppGuard]s; this class connects them to Android.
 *
 * The name stays from the first version: Android remembers the user's permission under it.
 */
class ShortsService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs

    /** Only the apps that are switched on. */
    private var guards: Map<String, AppGuard> = emptyMap()
    private var rules = Rules()
    private var launchers: Set<String> = emptySet()
    private var keyboards: Set<String> = emptySet()

    /** The guarded app in front, if any. */
    private var current: String? = null

    // Looking at the screen
    private val lookNow = Runnable { look() }
    private var lastLook = 0L

    /** Last sign of the user doing something. Without one the screen is watched only lightly. */
    private var lastActive = 0L
    private var lastListScroll = 0L

    /** How many times in a row the system did not list the app's window. */
    private var misses = 0

    // Leaving a screen
    private var leaving: Move? = null
    private var steps = 0
    private var nextStepAt = 0L
    private val leaveStep = Runnable { continueLeaving() }

    // Returning a list to its top
    private var pulled: AccessibilityNodeInfo? = null
    private var pulls = 0

    /** Where the web page is, as it last said. */
    private var pageAt: Int? = null
    private val pullStep = Runnable { continuePulling() }

    // Troubleshooting log
    private var described = ""
    private val dumped = HashSet<String>()
    private val scrollsSeen = HashSet<String>()

    // Kept in a field: SharedPreferences holds its listeners weakly.
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> applyPrefs() }

    // Without this the lock could be shortened by moving the clock and restarting the phone.
    private lateinit var locks: Locks

    /** The settings of the phone are watched, too, see [Guarded.SETTINGS]. */
    private var locked = false
    private val lockListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> checkLock() }
    private val lockEnd = Runnable { checkLock() }
    private val chooserLook = Runnable { watchChooser() }
    private var toldAt = 0L

    // Closing a whole app, see Shut
    private lateinit var shut: Shut
    private var closing: String? = null
    private var closeLooks = 0
    private val closeStep = Runnable { continueClosing() }

    private val clockChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = locks.keep()
    }

    // ------------------------------------------------------------------ life cycle

    override fun onServiceConnected() {
        prefs = Prefs(this)
        launchers = packageManager
            .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }.toSet()
        keyboards = getSystemService(InputMethodManager::class.java)
            .enabledInputMethodList.map { it.packageName }.toSet()
        prefs.store.registerOnSharedPreferenceChangeListener(prefsListener)
        shut = Shut(this)
        locks = Locks(this)
        locks.keep()
        locks.store.registerOnSharedPreferenceChangeListener(lockListener)
        if (locks.left() == 0L) LockAdmin.release(this)
        if (instance !== this) registerReceiver(clockChanged, IntentFilter(Intent.ACTION_TIME_CHANGED))
        applyPrefs()
        instance = this
        refreshRunning()
        log("connected")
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
        if (!::prefs.isInitialized) return
        if (instance === this) instance = null
        runCatching { unregisterReceiver(clockChanged) }
        refreshRunning()
        prefs.store.unregisterOnSharedPreferenceChangeListener(prefsListener)
        locks.store.unregisterOnSharedPreferenceChangeListener(lockListener)
        main.removeCallbacksAndMessages(null)
        guards = emptyMap()
    }

    override fun onInterrupt() = Unit

    private fun applyPrefs() {
        rules = prefs.rules
        val left = locks.left()
        locked = left > 0
        guards = Guarded.guards(rules) + if (locked) Guarded.SETTINGS.associateWith { SelfGuard(getString(R.string.app_name)) } else emptyMap()
        main.removeCallbacks(lockEnd)
        if (locked) main.postDelayed(lockEnd, left + 500)
        current = null
        stopLeaving()
        rootInActiveWindow?.packageName?.toString()?.let(::onFront)
        listen()
        log("$rules")
    }

    /** The timer stands still while the phone sleeps, so this is also asked whenever an app is opened. */
    private fun checkLock() {
        val now = locks.left() > 0
        if (now == locked) return
        log(if (now) "locked" else "unlocked")
        if (!now) LockAdmin.release(this)
        applyPrefs()
    }

    /** Outside the guarded apps only changes of the app in front are of interest; the rest would cost battery. */
    private fun listen() {
        val types = if (current != null) IN_APP else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val info = serviceInfo ?: return
        if (info.eventTypes == types) return
        info.eventTypes = types
        serviceInfo = info
    }

    // ------------------------------------------------------------------ events

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (guards.isEmpty() && rules.closed.isEmpty()) return
        val name = event.packageName?.toString()
        val guard = current?.takeIf { it == name }?.let(guards::get)
        // A playing video changes its content all the time; nothing opens from that alone.
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) lastActive = now()
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (locked) checkLock()
                if (locked && name == "android") watchChooser()
                if (name != null) {
                    if (!isOnlyPictureInPicture(name)) onFront(name) else if (name !in guards) close(name)
                }
                if (current != null) lookSoon()
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> if (current != null) lookSoon()
            AccessibilityEvent.TYPE_VIEW_CLICKED -> if (guard != null) {
                val label = (event.contentDescription ?: event.text.joinToString(" ")).toString()
                debug("tap on ${event.className}, the Shorts button: ${label == "Shorts"}")
                guard.onTap(label, now())
                // Something may be opening; that matters more than the list.
                pulled = null
                main.removeCallbacks(pullStep)
                lookSoon()
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (guard != null) onScroll(guard, event)
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if (guard != null) lookSoon()
        }
    }

    private fun isOnlyPictureInPicture(name: String): Boolean =
        (name in guards || shut.has(name, rules, locked = false)) && LiveUi.of(name, windows) == null &&
            windows.any { it.isInPictureInPictureMode && it.root?.packageName?.toString() == name }

    private fun onFront(name: String) {
        val kind = when (name) {
            // Windows that only lie over an app: the system bars, a keyboard.
            "android", "com.android.systemui", in keyboards -> return
            packageName, in launchers -> App.LAUNCHER
            else -> App.OTHER
        }
        if (name !in guards && shut.has(name, rules, locked)) close(name)
        for ((app, guard) in guards) guard.onForeground(if (app == name) App.HERE else kind, now())
        val entered = name.takeIf { it in guards }
        if (entered == current) return
        stopLeaving()
        current = entered
        log(if (entered == null) "left" else "opened $entered")
        listen()
        misses = 0
        described = ""
        if (entered != null) lookSoon()
    }

    private fun onScroll(guard: AppGuard, event: AccessibilityEvent) {
        val app = current ?: return
        val ui = LiveUi.of(app, windows)
        LiveUi.pageAt(event)?.let { pageAt = it }
        if (ui != null && leaving == null && pulled == null) {
            val source = event.source
            val scroll = LiveUi.scroll(event, source, ui.window, inBrowser = app in Guarded.BROWSERS)
            val move = guard.onScroll(scroll, ui, now())
            debug("scroll $scroll -> $move")
            noteScroll(app, scroll)
            if (move?.up == true) pull(source ?: ui.mainList(), move, ui)
            else if (move != null) go(move, "scrolled ${scroll.id ?: scroll.parentId}")
            // The player reports a scroll without any movement when it opens.
            if (scroll.dy != 0) lastListScroll = now()
        }
        lookSoon()
    }

    // ------------------------------------------------------------------ looking

    /** Every look costs the app a little time, so there are fewer of them when they are of no use. */
    private fun pace() = when {
        now() - lastActive > ACTIVE_MS -> IDLE_LOOK_MS
        now() - lastListScroll < SCROLLING_MS -> SCROLL_LOOK_MS
        else -> LOOK_MS
    }

    private fun lookSoon() {
        main.removeCallbacks(lookNow)
        main.postDelayed(lookNow, (lastLook + pace() - now()).coerceAtLeast(0))
    }

    private fun look() {
        val app = current ?: return
        val guard = guards[app] ?: return
        if (leaving != null || pulled != null) return
        lastLook = now()
        val ui = LiveUi.of(app, windows)
        if (ui == null) {
            // The list of windows lags behind while an app is opening, and nothing may announce
            // when it is complete, so ask again.
            debug("window not listed, try $misses, connection=${serviceInfo != null}, windows=${windows.size}")
            if (Build.VERSION.SDK_INT >= 33) clearCache()
            if (misses++ < MAX_MISSES) main.postDelayed({ lookSoon() }, MISS_RETRY_MS)
            return
        }
        misses = 0
        val move = guard.look(ui, now())
        debug("looked in ${now() - lastLook} ms")
        note(app, guard)
        if (move != null) go(move, "opened")
        // Settings may show the name only after their last event.
        else if (app in Guarded.SETTINGS && now() - lastActive < SETTLED_MS) main.postDelayed(lookNow, SETTLE_LOOK_MS)
    }

    /** Once for every list: how the app describes its scrolling. */
    private fun noteScroll(app: String, scroll: Scroll) {
        if (scroll.dy == 0 && scroll.y == null) return
        if (scrollsSeen.size < MAX_DUMPS && scrollsSeen.add("$app ${scroll.id}")) log("first $scroll")
    }

    private fun note(app: String, guard: AppGuard) {
        val description = guard.describe()
        if (description == described) return
        described = description
        log(description)
        // Once for every kind of screen, after it has settled: what its elements are called.
        val kind = app + description.substringBefore(" from")
        // Names in a browser belong to the page being read, not to the browser.
        if (app in Guarded.BROWSERS || dumped.size >= MAX_DUMPS || !dumped.add(kind)) return
        main.postDelayed({
            if (current == app && described == description) {
                LiveUi.of(app, windows)?.let { log("names: ${it.names().joinToString(" ")}") }
            } else {
                dumped -= kind
            }
        }, DUMP_AFTER_MS)
    }

    // ------------------------------------------------------------------ going back

    private fun go(move: Move, reason: String) {
        log("going back: ${move.tab ?: "Back"}, $reason")
        if (move.once) {
            press(move, current?.let { LiveUi.of(it, windows) })
            return
        }
        if (current in Guarded.SETTINGS) tellAboutLock("AntiScrol je zamčený.")
        leaving = move
        steps = 0
        nextStepAt = 0
        continueLeaving()
    }

    /**
     * The system's own list of accessibility shortcuts, opened by the volume keys, can switch services off.
     * It stays open unless AntiScrol is in it.
     */
    private fun watchChooser() {
        main.removeCallbacks(chooserLook)
        val root = rootInActiveWindow?.takeIf { locked && it.packageName == "android" } ?: return
        if (root.findAccessibilityNodeInfosByText(getString(R.string.app_name)).isNullOrEmpty()) {
            main.postDelayed(chooserLook, CHOOSER_LOOK_MS)
            return
        }
        log("closing the list of shortcuts")
        tellAboutLock("AntiScrol je zamčený.")
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private fun close(app: String) {
        closing = app
        closeLooks = 0
        main.removeCallbacks(closeStep)
        main.post(closeStep)
    }

    /**
     * An app announces itself before the system lists its window, and a press of Home may be lost while it is
     * opening. So this looks for a while and presses only when the app is really there.
     */
    private fun continueClosing() {
        val app = closing?.takeIf { shut.has(it, rules, locked) } ?: return
        if (Build.VERSION.SDK_INT >= 33) clearCache()
        if (LiveUi.of(app, windows) != null) {
            log("closing $app, look $closeLooks")
            performGlobalAction(GLOBAL_ACTION_HOME)
            val title = shut.title(app) ?: "Tahle aplikace"
            if (shut.has(app, rules, locked = false)) tell("$title: celá aplikace je zavřená.") else tellAboutLock("$title: zavřeno zámkem.")
        }
        // Home may leave a playing video in a small window.
        windows.filter { it.isInPictureInPictureMode }.mapNotNull { it.root }.filter { it.packageName?.toString() == app }
            .forEach { log("closing its small window: ${it.performAction(AccessibilityNodeInfo.ACTION_DISMISS)}") }
        if (closeLooks++ < CLOSE_LOOKS) main.postDelayed(closeStep, CLOSE_LOOK_MS) else closing = null
    }

    private fun tellAboutLock(what: String) = tell("$what Odemkne se za ${inWords(locks.left())}.")

    private fun tell(what: String) {
        if (toldAt != 0L && now() - toldAt < TELL_EVERY_MS) return
        toldAt = now()
        Toast.makeText(this, what, Toast.LENGTH_LONG).show()
    }

    /** Presses only while the unwanted screen is really there: one Back too many would leave the app. */
    private fun continueLeaving() {
        val move = leaving ?: return
        val app = current ?: return stopLeaving()
        val ui = LiveUi.of(app, windows)
        if (ui == null || guards[app]?.stillThere(ui) != true) {
            log("back after $steps×")
            stopLeaving()
            lookSoon()
            return
        }
        if (now() >= nextStepAt) {
            if (steps == MAX_STEPS) {
                log("still there after $steps×, going home")
                stopLeaving()
                performGlobalAction(GLOBAL_ACTION_HOME)
                if (app !in Guarded.SETTINGS) Toast.makeText(this, "Jinak to zavřít nešlo, proto se zavřela celá aplikace.", Toast.LENGTH_LONG).show()
                return
            }
            // The app's button first; Back when that does not help.
            press(if (steps < MAX_STEPS - 1) move else Move.BACK, ui)
            steps++
            nextStepAt = now() + STEP_EVERY_MS
        }
        main.postDelayed(leaveStep, STEP_CHECK_MS)
    }

    // ------------------------------------------------------------------ back to the top

    private fun pull(list: AccessibilityNodeInfo?, move: Move, ui: LiveUi) {
        // One page at a time, the way a screen reader does it. Nothing is reloaded.
        pageAt = null
        if (list != null && up(list)) {
            log("back to the top")
            pulled = list
            pulls = 1
            main.postDelayed(pullStep, if (current in Guarded.BROWSERS) JUMP_EVERY_MS else PULL_EVERY_MS)
            return
        }
        log("the list does not go up, pressing ${move.tab}")
        if (move.tab != null) press(move.copy(once = true), ui)
        current?.let(guards::get)?.atTop()
    }

    private fun up(list: AccessibilityNodeInfo): Boolean {
        val browser = current?.takeIf { it in Guarded.BROWSERS }
            ?: return list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
        // The remembered screen may be from before the page was there.
        if (Build.VERSION.SDK_INT >= 33) clearCache()
        val page = LiveUi.of(browser, windows)?.webPage() ?: LiveUi.Page(list)
        val first = page.firstAbove()
        debug("up to ${first?.className}, page ${page.node.className}")
        // Chrome hardly moves when asked to scroll, but it jumps to anything it should show.
        if (first?.performAction(AccessibilityAction.ACTION_SHOW_ON_SCREEN.id) != true) {
            page.node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
        }
        // Whether it worked shows only in the next event, see pageAt.
        return true
    }

    private fun continuePulling() {
        val list = pulled ?: return
        // A web page tells where it is. Without that a few jumps have to do.
        val more = if (current in Guarded.BROWSERS) pageAt != 0 && pulls < MAX_JUMPS else pulls < MAX_PULLS
        if (more && up(list)) {
            pulls++
            main.postDelayed(pullStep, if (current in Guarded.BROWSERS) JUMP_EVERY_MS else PULL_EVERY_MS)
            return
        }
        log("at the top after $pulls×")
        pulled = null
        current?.let(guards::get)?.atTop()
        lookSoon()
    }

    private fun press(move: Move, ui: LiveUi?) {
        val tab = move.tab
        if (tab == Move.FIRST_TAB && ui?.pressFirstTab() == true) return
        if (tab != null && ui?.press(tab) == true) return
        // Without the button there is nothing to scroll up with, and Back would do something else.
        if (tab != null && move.once) return log("no $tab to press")
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private fun stopLeaving() {
        leaving = null
        main.removeCallbacks(leaveStep)
        pulled = null
        main.removeCallbacks(pullStep)
    }

    // ------------------------------------------------------------------ helpers

    private fun now() = SystemClock.elapsedRealtime()

    private fun log(message: String) {
        Diary.add(message)
        debug(message)
    }

    private fun debug(message: String) {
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

        private const val IN_APP = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
            AccessibilityEvent.TYPE_WINDOWS_CHANGED or
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
            AccessibilityEvent.TYPE_VIEW_SCROLLED or
            AccessibilityEvent.TYPE_VIEW_CLICKED

        private const val LOOK_MS = 80L
        private const val SCROLL_LOOK_MS = 400L
        private const val SETTLE_LOOK_MS = 400L
        private const val SETTLED_MS = 10_000L
        private const val IDLE_LOOK_MS = 400L
        private const val SCROLLING_MS = 250L
        private const val ACTIVE_MS = 3_000L
        private const val MISS_RETRY_MS = 300L
        private const val MAX_MISSES = 10
        private const val MAX_STEPS = 3
        private const val STEP_EVERY_MS = 700L
        private const val STEP_CHECK_MS = 100L
        private const val PULL_EVERY_MS = 250L
        private const val MAX_PULLS = 16
        private const val JUMP_EVERY_MS = 500L
        private const val MAX_JUMPS = 6
        private const val MAX_DUMPS = 25
        private const val DUMP_AFTER_MS = 700L
        private const val CHOOSER_LOOK_MS = 150L
        private const val CLOSE_LOOK_MS = 250L
        private const val CLOSE_LOOKS = 16
        private const val TELL_EVERY_MS = 4_000L
    }
}
