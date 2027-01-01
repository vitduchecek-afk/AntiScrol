package cz.antiscrol.fakeyoutube

import android.app.Activity
import android.app.AlertDialog
import android.app.PictureInPictureParams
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
 * A feed with a shelf of Shorts, a bottom bar, a search, a Shorts player that swipes like the real one and
 * a regular video, which Back only makes small. Every change of screen goes to logcat, where the smoke test reads it.
 */
class FakeActivity : Activity() {
    private lateinit var results: RecyclerView
    private lateinit var reels: RecyclerView
    private lateinit var watch: LinearLayout
    private lateinit var home: LinearLayout
    private lateinit var search: LinearLayout
    private lateinit var small: FrameLayout
    private val tabs = mutableListOf<View>()
    private var smallWindow = false
    private var page = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this).apply { fitsSystemWindows = true }
        home = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        home.addView(header(), LinearLayout.LayoutParams(MATCH_PARENT, dp(56)))
        results = RecyclerView(this).apply {
            id = R.id.results
            layoutManager = LinearLayoutManager(context)
            adapter = Rows(60) { feedRow(it) }
            report("home")
        }
        home.addView(results, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        root.addView(home, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { bottomMargin = dp(56) })

        search = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            val arrow = TextView(context).apply { text = "  <  dort"; textSize = 20f; contentDescription = "Přejít nahoru"; setOnClickListener { onBackPressed() } }
            addView(arrow, LinearLayout.LayoutParams(dp(90), dp(56)))
            addView(
                RecyclerView(context).apply {
                    id = R.id.results
                    layoutManager = LinearLayoutManager(context)
                    adapter = Rows(60) { videoRow("Nalezené video $it") }
                    report("search")
                },
                LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f),
            )
        }
        root.addView(search, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { bottomMargin = dp(56) })

        small = FrameLayout(this).apply {
            visibility = View.GONE
            addView(block(0xFF222222.toInt(), "Small", Color.WHITE).apply { id = R.id.watch_player; setOnClickListener { openWatch() } }, FrameLayout.LayoutParams(dp(160), dp(70)))
            addView(
                block(Color.WHITE, "X", Color.BLACK).apply { id = R.id.modern_miniplayer_close; setOnClickListener { this@FakeActivity.small.visibility = View.GONE; say("small player closed") } },
                FrameLayout.LayoutParams(dp(50), dp(70), Gravity.END),
            )
        }
        root.addView(small, FrameLayout.LayoutParams(dp(210), dp(70), Gravity.BOTTOM or Gravity.END).apply { bottomMargin = dp(64) })

        watch = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            visibility = View.GONE
            addView(block(0xFF222222.toInt(), "Regular video", Color.WHITE).apply { id = R.id.watch_player }, LinearLayout.LayoutParams(MATCH_PARENT, dp(230)))
            addView(View(context).apply { id = R.id.reel_time_bar; setBackgroundColor(Color.RED) }, LinearLayout.LayoutParams(MATCH_PARENT, dp(3)))
            addView(
                RecyclerView(context).apply {
                    id = R.id.watch_list
                    layoutManager = LinearLayoutManager(context)
                    adapter = Rows(30) { videoRow("Další video $it") }
                    report("watch")
                },
                LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f),
            )
        }
        root.addView(watch, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        reels = RecyclerView(this).apply {
            id = R.id.reel_recycler
            layoutManager = LinearLayoutManager(context)
            visibility = View.GONE
            adapter = Rows(50) { n ->
                block(COLORS[n % COLORS.size], "Short $n", Color.WHITE).apply {
                    layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
                    setOnClickListener { say("liked $n") }
                }
            }
            PagerSnapHelper().attachToRecyclerView(this)
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(view: RecyclerView, state: Int) {
                    val now = (layoutManager as LinearLayoutManager).findFirstCompletelyVisibleItemPosition()
                    if (now >= 0 && now != page && visibility == View.VISIBLE) {
                        page = now
                        say("screen=reel page=$page")
                    }
                }
            })
        }
        root.addView(reels, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { bottomMargin = dp(56) })
        root.addView(bottomBar(), FrameLayout.LayoutParams(MATCH_PARENT, dp(56), Gravity.BOTTOM))
        setContentView(root)
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        say("resumed")
    }

    override fun onPause() {
        say("paused")
        super.onPause()
    }

    /** --ez short true stands for a link; YouTube, too, goes straight to the player. */
    private fun handle(intent: Intent) {
        if (intent.getBooleanExtra("short", false)) openReels() else if (reels.visibility != View.VISIBLE) say("screen=${under()}")
        // Like a video that goes on in a small window when the app is left.
        smallWindow = intent.getBooleanExtra("small", false)
        if (intent.getBooleanExtra("dialog", false)) showDialog()
    }

    override fun onUserLeaveHint() {
        if (smallWindow) say("small window=${enterPictureInPictureMode(PictureInPictureParams.Builder().build())}")
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            reels.visibility == View.VISIBLE -> { reels.visibility = View.GONE; say("screen=${under()}") }
            watch.visibility == View.VISIBLE -> { watch.visibility = View.GONE; small.visibility = View.VISIBLE; say("screen=${under()}") }
            search.visibility == View.VISIBLE -> { search.visibility = View.GONE; home.visibility = View.VISIBLE; say("screen=home") }
            else -> { say("screen=left"); super.onBackPressed() }
        }
    }

    private fun under() = if (search.visibility == View.VISIBLE) "search" else "home"

    private fun openWatch() {
        small.visibility = View.GONE
        watch.visibility = View.VISIBLE
        say("screen=watch")
    }

    private fun openSearch() {
        home.visibility = View.GONE
        search.visibility = View.VISIBLE
        say("screen=search")
    }

    private fun openReels() {
        page = 0
        reels.stopScroll()
        reels.scrollToPosition(0)
        reels.visibility = View.VISIBLE
        say("screen=reel page=0")
    }

    private fun showDialog() {
        AlertDialog.Builder(this).setTitle("Dialog").setMessage("A window of YouTube over the feed.\n\n\n\n\n\n").setPositiveButton("OK", null).show()
        say("dialog")
    }

    // ------------------------------------------------------------------ rows

    private fun feedRow(position: Int): View = when (position % 6) {
        1 -> shelf()
        3 -> videoRow("Jak natočit Shorts")
        else -> videoRow("Dlouhé video $position")
    }

    private fun videoRow(title: String) = block(0xFFDDE3EA.toInt(), title, Color.BLACK).apply {
        contentDescription = "$title - 12 minut - Kanál - 1 tis. zhlédnutí - přehrát video"
        layoutParams = ViewGroup.MarginLayoutParams(MATCH_PARENT, dp(230)).apply { bottomMargin = dp(10) }
        setOnClickListener { openWatch() }
    }

    private fun shelf() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        addView(TextView(context).apply { text = "Shorts"; textSize = 20f; setTextColor(Color.BLACK); setPadding(dp(14), dp(12), 0, dp(8)) })
        val row = LinearLayout(context)
        for (i in 0..1) {
            row.addView(
                block(COLORS[i], "Náhled Shortu", Color.WHITE).apply {
                    contentDescription = "Kočka $i, 2 mil. zhlédnutí – přehrát Short"
                    setOnClickListener { openReels() }
                },
                LinearLayout.LayoutParams(0, dp(300), 1f).apply { setMargins(dp(6), 0, dp(6), dp(14)) },
            )
        }
        addView(row)
    }

    private fun header() = LinearLayout(this).apply {
        val title = TextView(context).apply {
            id = R.id.youtube_logo
            text = "  Test feed"
            textSize = 20f
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER_VERTICAL
        }
        addView(title, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        addView(block(Color.WHITE, "?", Color.BLACK).apply { contentDescription = "Hledat"; setOnClickListener { openSearch() } }, LinearLayout.LayoutParams(dp(80), MATCH_PARENT))
    }

    /** Says where the list has stopped. */
    private fun RecyclerView.report(name: String) = addOnScrollListener(object : RecyclerView.OnScrollListener() {
        override fun onScrollStateChanged(view: RecyclerView, state: Int) {
            if (state == RecyclerView.SCROLL_STATE_IDLE) say("list=$name at=${(layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()}")
        }
    })

    private fun bottomBar() = LinearLayout(this).apply {
        id = R.id.pivot_bar
        setBackgroundColor(Color.WHITE)
        for (name in listOf("Domů", "Shorts", "Vytvořit", "Odběry", "Vy")) {
            val item = TextView(context).apply {
                text = name
                textSize = 11f
                setTextColor(Color.BLACK)
                gravity = Gravity.CENTER
                contentDescription = name
                isSelected = name == "Domů"
                setOnClickListener {
                    if (name == "Shorts") return@setOnClickListener openReels()
                    for (tab in tabs) tab.isSelected = tab === it
                    results.scrollToPosition(0)
                    say("tab=$name")
                }
            }
            tabs += item
            addView(item, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        }
    }

    private fun block(color: Int, label: String, ink: Int) = TextView(this).apply {
        setBackgroundColor(color)
        setTextColor(ink)
        text = label
        textSize = 22f
        gravity = Gravity.CENTER
    }

    private fun say(what: String) = Log.i("FakeYouTube", what)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private class Rows(private val count: Int, private val make: (Int) -> View) : RecyclerView.Adapter<Rows.Holder>() {
        class Holder(view: View) : RecyclerView.ViewHolder(view)

        override fun getItemCount() = count
        override fun getItemViewType(position: Int) = position
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(make(viewType))
        override fun onBindViewHolder(holder: Holder, position: Int) = Unit
    }

    private companion object {
        val COLORS = listOf(0xFF7A3E9D.toInt(), 0xFF2F6DB5.toInt(), 0xFFB5562F.toInt(), 0xFF2F8F5B.toInt())
    }
}
