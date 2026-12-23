package cz.antiscrol.fakeinstagram

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView

/**
 * Five tabs, a chat with a sent reel, a story, comments, posts opened from Explore and the player
 * of reels. Every change of screen goes to logcat, where the smoke test reads it.
 *
 * Like the real one it keeps the player of the Reels tab alive behind the other screens.
 */
class FakeActivity : Activity() {
    private lateinit var root: FrameLayout
    private lateinit var bar: LinearLayout
    private lateinit var viewer: RecyclerView
    private val screens = LinkedHashMap<String, View>()
    private val back = ArrayDeque<String>()
    private var screen = ""
    private var page = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this).apply { fitsSystemWindows = true }

        // The bottom layer: once opened, it stays "visible" under everything else.
        screen("reels", pager("reels"), aboveBar = true)
        screen("feed", column(title("Test gram", R.id.main_feed_action_bar), list("feed", 60) { if (it == 0) stories() else post(it) }), aboveBar = true)
        screen("explore", column(searchBar(), list("explore", 80, make = ::gridRow)), aboveBar = true)
        screen("direct", column(title("Zprávy", R.id.direct_inbox_action_bar), list("direct", 30) { row("Kamarád $it") { show("chat") } }), aboveBar = true)
        screen("profile", column(title("Profil", R.id.profile_header_container), list("profile", 60) { row("Moje fotky $it") { openViewer() } }), aboveBar = true)
        screen("chat", column(title("Kamarád", R.id.direct_thread_header), list("chat", 40, R.id.message_list) { row("Reel pro tebe $it") { openViewer() } }))
        screen("posts", column(title("‹ Objevovat", R.id.action_bar_button_back), list("posts", 60) { post(it) }))
        screen("story", block(0xFF444444.toInt(), "Story", Color.WHITE).apply { id = R.id.reel_viewer_root })
        screen("comments", column(View(this), list("comments", 80) { row("Komentář $it") {} }).apply { id = R.id.bottom_sheet_container })
        viewer = pager("viewer")
        screen("viewer", viewer)

        bar = bottomBar()
        root.addView(bar, 5, FrameLayout.LayoutParams(MATCH_PARENT, dp(56), Gravity.BOTTOM))
        setContentView(root)
        show("feed")
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** --ez reel true stands for a link to a reel, --es go <screen> for finding the way there. */
    private fun handle(intent: Intent) {
        intent.getStringExtra("go")?.let(::show)
        if (intent.getBooleanExtra("reel", false)) openViewer()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val previous = back.removeLastOrNull()
        when {
            previous != null -> show(previous, remember = false)
            screen != "feed" -> show("feed", remember = false)
            else -> { say("screen=left"); super.onBackPressed() }
        }
    }

    // ------------------------------------------------------------------ moving around

    private fun show(name: String, remember: Boolean = true) {
        if (name in TABS.keys) back.clear() else if (remember && screen.isNotEmpty()) back += screen
        screen = name
        for ((other, view) in screens) {
            val under = other == "reels" && view.visibility == View.VISIBLE
            val shown = other == name || under || (other == "feed" && name == "comments")
            view.visibility = if (shown) View.VISIBLE else View.GONE
        }
        val tab = if (name in TABS.keys) name else null
        bar.visibility = if (tab != null) View.VISIBLE else View.GONE
        for (i in 0 until bar.childCount) {
            val button = bar.getChildAt(i) as ViewGroup
            val chosen = button.tag == tab
            // The home tab marks only its icon, the others themselves.
            button.isSelected = chosen && tab != "feed"
            button.getChildAt(0).isSelected = chosen
        }
        say(if (name == "viewer") "screen=viewer page=$page" else "screen=$name")
    }

    private fun openViewer() {
        page = 0
        viewer.stopScroll()
        viewer.scrollToPosition(0)
        show("viewer")
    }

    private fun onTab(name: String) {
        if (name != screen) return show(name)
        say("top of $name")
        screens[name]?.findViewById<RecyclerView>(R.id.recycler_view)?.smoothScrollToPosition(0)
    }

    // ------------------------------------------------------------------ pieces

    private fun screen(name: String, view: View, aboveBar: Boolean = false) {
        screens[name] = view
        view.visibility = View.GONE
        if (name != "reels" && name != "viewer" && name != "story") view.setBackgroundColor(Color.WHITE)
        root.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { if (aboveBar) bottomMargin = dp(56) })
    }

    private fun column(header: View, list: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(header, LinearLayout.LayoutParams(MATCH_PARENT, dp(56)))
        addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    private fun title(text: String, name: Int) = TextView(this).apply {
        id = name
        this.text = "  $text"
        textSize = 20f
        setTextColor(Color.BLACK)
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun searchBar() = FrameLayout(this).apply {
        id = R.id.explore_action_bar
        isFocusableInTouchMode = true
        addView(EditText(context).apply { id = R.id.action_bar_search_edit_text; hint = "Hledat" }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun list(name: String, count: Int, listId: Int = R.id.recycler_view, make: (Int) -> View) = RecyclerView(this).apply {
        id = listId
        layoutManager = LinearLayoutManager(context)
        adapter = Rows(count, make)
        addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(view: RecyclerView, state: Int) {
                if (state == RecyclerView.SCROLL_STATE_IDLE) {
                    say("list=$name at=${(layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()}")
                }
            }
        })
    }

    private fun pager(name: String) = RecyclerView(this).apply {
        id = R.id.clips_viewer_view_pager
        layoutManager = LinearLayoutManager(context)
        adapter = Rows(50) { n ->
            block(COLORS[n % COLORS.size], "Reel $n", Color.WHITE).apply {
                layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
                setOnClickListener { say("liked $n") }
            }
        }
        PagerSnapHelper().attachToRecyclerView(this)
        addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(view: RecyclerView, state: Int) {
                val now = (layoutManager as LinearLayoutManager).findFirstCompletelyVisibleItemPosition()
                if (name == "viewer" && screen == "viewer" && now >= 0 && now != page) {
                    page = now
                    say("screen=viewer page=$page")
                }
            }
        })
    }

    private fun stories() = block(0xFFF6E3D3.toInt(), "Stories", Color.BLACK).apply {
        id = R.id.reels_tray_container
        layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, dp(110))
        setOnClickListener { show("story") }
    }

    private fun post(n: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, dp(420))
        addView(
            block(COLORS[n % COLORS.size], "Příspěvek $n", Color.WHITE).apply { setOnClickListener { openViewer() } },
            LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f),
        )
        addView(
            block(Color.WHITE, "To se mi líbí", Color.BLACK).apply { id = R.id.row_feed_button_like },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(50)),
        )
    }

    /** Reels and posts take turns. */
    private fun gridRow(n: Int) = block(COLORS[n % COLORS.size], if (n % 2 == 0) "Reel" else "Fotka", Color.WHITE).apply {
        id = R.id.grid_card_layout_container
        layoutParams = ViewGroup.MarginLayoutParams(MATCH_PARENT, dp(130)).apply { bottomMargin = dp(2) }
        setOnClickListener { if (n % 2 == 0) openViewer() else show("posts") }
    }

    private fun row(text: String, onClick: () -> Unit) = block(0xFFEFEFEF.toInt(), text, Color.BLACK).apply {
        layoutParams = ViewGroup.MarginLayoutParams(MATCH_PARENT, dp(90)).apply { bottomMargin = dp(4) }
        setOnClickListener { onClick() }
    }

    private fun bottomBar() = LinearLayout(this).apply {
        id = R.id.tab_bar
        setBackgroundColor(Color.WHITE)
        for ((name, tabId) in TABS) {
            val button = FrameLayout(context).apply {
                id = tabId
                tag = name
                contentDescription = name
                setOnClickListener { onTab(name) }
                addView(block(Color.WHITE, name, Color.BLACK).apply { id = R.id.tab_icon; textSize = 11f }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            }
            addView(button, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        }
    }

    private fun block(color: Int, label: String, ink: Int) = TextView(this).apply {
        setBackgroundColor(color)
        setTextColor(ink)
        text = label
        textSize = 22f
        gravity = Gravity.CENTER
    }

    private fun say(what: String) = Log.i("FakeInstagram", what)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private class Rows(private val count: Int, private val make: (Int) -> View) : RecyclerView.Adapter<Rows.Holder>() {
        class Holder(view: View) : RecyclerView.ViewHolder(view)

        override fun getItemCount() = count
        override fun getItemViewType(position: Int) = position
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(make(viewType))
        override fun onBindViewHolder(holder: Holder, position: Int) = Unit
    }

    private companion object {
        val TABS = linkedMapOf(
            "feed" to R.id.feed_tab,
            "reels" to R.id.clips_tab,
            "direct" to R.id.direct_tab,
            "explore" to R.id.search_tab,
            "profile" to R.id.profile_tab,
        )
        val COLORS = listOf(0xFF7A3E9D.toInt(), 0xFF2F6DB5.toInt(), 0xFFB5562F.toInt(), 0xFF2F8F5B.toInt())
    }
}
