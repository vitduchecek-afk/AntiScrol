package cz.antiscrol.fakesocial

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView

/**
 * Like Facebook: tabs on top that say "Home, tab 1 of 4", a tab of videos and a player described
 * as "Reel". Like X and LinkedIn: tabs at the bottom that hide while scrolling down. Nothing here has a view id.
 */
class FakeActivity : Activity() {
    private val isFacebook by lazy { packageName == "com.facebook.katana" }
    private val names by lazy {
        when {
            isFacebook -> listOf("Home", "Reels", "Friends", "Menu")
            packageName == "com.linkedin.android" -> listOf("Home", "Video", "My Network", "Jobs")
            else -> listOf("Home", "Search", "Notifications", "Messages")
        }
    }
    private val lists = mutableListOf<View>()
    private lateinit var bar: LinearLayout
    private lateinit var player: RecyclerView
    private lateinit var post: LinearLayout
    private var screen = ""
    private var tab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this).apply { fitsSystemWindows = true }
        for (name in names) {
            val view = if (name == "Reels" || name == "Video") pager(name) else list(name)
            lists += view
            root.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { if (isFacebook) topMargin = dp(56) })
        }
        bar = tabBar()
        root.addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, dp(56), if (isFacebook) Gravity.TOP else Gravity.BOTTOM))
        post = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            addView(block(Color.WHITE, "‹", Color.BLACK).apply { contentDescription = "Back" }, LinearLayout.LayoutParams(dp(56), dp(56)))
            addView(list("comments"), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        root.addView(post, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        player = pager("player").apply { contentDescription = "Reel" }
        root.addView(player, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)
        onTab(0)
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        if (intent.getBooleanExtra("reel", false)) openPlayer()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            screen == "player" || screen == "post" -> onTab(tab)
            tab != 0 -> onTab(0)
            else -> { say("screen=left"); super.onBackPressed() }
        }
    }

    private fun onTab(n: Int) {
        if (n == tab && screen == names[n]) say("pressed ${names[n]}")
        tab = n
        show(names[n])
    }

    private fun openPlayer() {
        player.scrollToPosition(0)
        show("player")
    }

    private fun show(name: String) {
        screen = name
        player.visibility = if (name == "player") View.VISIBLE else View.GONE
        post.visibility = if (name == "post") View.VISIBLE else View.GONE
        val plain = name in names
        bar.visibility = if (plain) View.VISIBLE else View.GONE
        lists.forEachIndexed { i, view -> view.visibility = if (plain && i == tab) View.VISIBLE else View.GONE }
        for (i in 0 until bar.childCount) bar.getChildAt(i).isSelected = i == tab
        say("screen=$name")
    }

    private fun list(name: String) = RecyclerView(this).apply {
        layoutManager = LinearLayoutManager(context)
        adapter = Rows(60) { n ->
            block(COLORS[n % COLORS.size], if (n % 2 == 0) "Video $n" else "Příspěvek $n", Color.WHITE).apply {
                layoutParams = ViewGroup.MarginLayoutParams(MATCH_PARENT, dp(260)).apply { bottomMargin = dp(8) }
                setOnClickListener { if (n % 2 == 0 && isFacebook) openPlayer() else show("post") }
            }
        }
        addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(view: RecyclerView, dx: Int, dy: Int) {
                if (!isFacebook && screen == "Home" && dy != 0) bar.visibility = if (dy > 0) View.GONE else View.VISIBLE
            }

            override fun onScrollStateChanged(view: RecyclerView, state: Int) {
                if (state == RecyclerView.SCROLL_STATE_IDLE) say("list=$name y=${computeVerticalScrollOffset()}")
            }
        })
    }

    private fun pager(name: String) = RecyclerView(this).apply {
        layoutManager = LinearLayoutManager(context)
        adapter = Rows(50) { n ->
            block(COLORS[n % COLORS.size], "$name $n", Color.WHITE).apply { layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT) }
        }
        PagerSnapHelper().attachToRecyclerView(this)
    }

    private fun tabBar() = LinearLayout(this).apply {
        setBackgroundColor(Color.WHITE)
        for ((n, name) in names.withIndex()) {
            val button = block(Color.WHITE, name, Color.BLACK).apply {
                textSize = 12f
                contentDescription = if (isFacebook) "$name, tab ${n + 1} of ${names.size}" else name
                setOnClickListener { onTab(n) }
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

    private fun say(what: String) = Log.i("FakeSocial", what)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private class Rows(private val count: Int, private val make: (Int) -> View) : RecyclerView.Adapter<Rows.Holder>() {
        class Holder(view: View) : RecyclerView.ViewHolder(view)

        override fun getItemCount() = count
        override fun getItemViewType(position: Int) = position
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(make(viewType))
        override fun onBindViewHolder(holder: Holder, position: Int) = Unit
    }

    private companion object {
        val COLORS = listOf(0xFF3E5C9D.toInt(), 0xFF8A4FA3.toInt(), 0xFFB5662F.toInt(), 0xFF2F8F7B.toInt())
    }
}
