package cz.antiscrol.shorts.guard

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.TextView
import cz.antiscrol.shorts.core.Box

/** Everything the service draws over YouTube. Main thread only. */
class Overlays(private val service: AccessibilityService) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private var sheet: SheetView? = null
    private var tab: View? = null
    private var tabBox: Box? = null
    private var notice: TextView? = null
    private val dropNotice = Runnable { fadeOutNotice() }

    var onTabTapped: () -> Unit = {}

    var dark = false
        set(value) {
            if (field == value) return
            field = value
            sheet?.dark = value
            tab?.setBackgroundColor(background(value))
        }

    /** Tiles over shelves of Shorts. They let touches through, so the feed scrolls under them. */
    fun showShelves(shelves: List<Box>) {
        if (shelves.isEmpty() && sheet == null) return
        updateSheet { it.shelves = shelves }
    }

    /** Hides the whole YouTube window while a Short is being closed. */
    fun showCurtain(area: Box?) {
        if (area == null && sheet == null) return
        updateSheet { it.curtain = area }
    }

    private fun updateSheet(change: (SheetView) -> Unit) {
        val view = sheet ?: SheetView(service).also {
            it.dark = dark
            if (!add(it, fullScreenParams())) return
            sheet = it
        }
        change(view)
        view.invalidate()
        if (view.isEmpty) {
            remove(view)
            sheet = null
        }
    }

    /** An empty place over the Shorts button that swallows taps. */
    @SuppressLint("ClickableViewAccessibility")
    fun showTab(box: Box?) {
        if (box == tabBox) return
        tabBox = box
        val current = tab
        if (box == null) {
            current?.let(::remove)
            tab = null
            return
        }
        // The thin line above the bottom bar stays visible.
        val line = dp(1)
        val params = params("tab", box.width, box.height - line, touchable = true).apply {
            gravity = Gravity.TOP or Gravity.START
            x = box.left
            y = box.top + line
        }
        if (current != null) {
            windowManager.updateViewLayout(current, params)
        } else {
            val view = View(service).apply {
                setBackgroundColor(background(dark))
                contentDescription = "Záložka Shorts je vypnutá"
                setOnClickListener { onTabTapped() }
            }
            if (add(view, params)) tab = view else tabBox = null
        }
    }

    /** A short message at the bottom of the screen that goes away on its own. */
    fun showNotice(title: String, text: String) {
        handler.removeCallbacks(dropNotice)
        notice?.let(::remove)
        val view = noticeView(title, text)
        val params = params("notice", LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, touchable = false).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(104)
        }
        if (!add(view, params)) return
        notice = view
        view.alpha = 0f
        view.animate().alpha(1f).setDuration(160).start()
        handler.postDelayed(dropNotice, NOTICE_MS)
    }

    private fun fadeOutNotice() {
        val view = notice ?: return
        view.animate().alpha(0f).setDuration(220).withEndAction {
            if (notice === view) notice = null
            remove(view)
        }.start()
    }

    /** The covers go at once; a notice may stay to be read. */
    fun hideCovers() {
        showShelves(emptyList())
        showTab(null)
    }

    fun removeAll() {
        handler.removeCallbacks(dropNotice)
        listOfNotNull(sheet, tab, notice).forEach(::remove)
        sheet = null
        tab = null
        tabBox = null
        notice = null
    }

    // ------------------------------------------------------------------ views

    private fun noticeView(title: String, text: String) = TextView(service).apply {
        val full = android.text.SpannableString("$title\n$text")
        full.setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, title.length, 0)
        full.setSpan(android.text.style.ForegroundColorSpan(0xFFB9C4BF.toInt()), title.length, full.length, 0)
        setText(full)
        setTextColor(0xFFFFFFFF.toInt())
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        setLineSpacing(0f, 1.15f)
        gravity = Gravity.CENTER
        maxWidth = dp(320)
        setPadding(dp(22), dp(13), dp(22), dp(14))
        background = GradientDrawable().apply {
            setColor(0xF215302A.toInt())
            cornerRadius = dp(22).toFloat()
        }
        // Announced by TalkBack when it appears.
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    private class SheetView(context: Context) : View(context) {
        var shelves: List<Box> = emptyList()
        var curtain: Box? = null
        var dark = false
            set(value) {
                field = value
                invalidate()
            }

        val isEmpty get() = shelves.isEmpty() && curtain == null

        private val density = resources.displayMetrics.density
        private val fill = Paint()
        private val card = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 14f * resources.displayMetrics.scaledDensity
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        private val location = IntArray(2)
        private val rect = RectF()

        override fun onDraw(canvas: Canvas) {
            getLocationOnScreen(location)
            canvas.translate(-location[0].toFloat(), -location[1].toFloat())
            fill.color = Overlays.background(dark)
            card.color = if (dark) 0xFF1C1C1C.toInt() else 0xFFF4F4F2.toInt()
            ink.color = if (dark) 0xFF9A9A9A.toInt() else 0xFF6A6A6A.toInt()
            for (box in shelves) drawTile(canvas, box)
            curtain?.let { canvas.drawRect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat(), fill) }
        }

        private fun drawTile(canvas: Canvas, box: Box) {
            canvas.drawRect(box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat(), fill)
            val margin = 12 * density
            rect.set(box.left + margin, box.top + margin, box.right - margin, box.bottom - margin)
            if (rect.height() < 24 * density) return
            canvas.drawRoundRect(rect, 16 * density, 16 * density, card)
            if (rect.height() < 72 * density) return
            // A pause sign over one quiet line of text.
            val x = rect.centerX()
            val y = rect.centerY()
            val bar = 4 * density
            for (side in listOf(-1, 1)) {
                val cx = x + side * 5 * density
                canvas.drawRoundRect(cx - bar / 2, y - 22 * density, cx + bar / 2, y - 4 * density, bar / 2, bar / 2, ink)
            }
            canvas.drawText("Shorts jsou skryté", x, y + 18 * density, ink)
        }
    }

    // ------------------------------------------------------------------ windows

    private fun params(name: String, width: Int, height: Int, touchable: Boolean) = LayoutParams(
        width,
        height,
        LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or
            LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply {
        title = "AntiScrolShorts:$name"
        if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        // Coordinates are those of the whole screen, not of the area between the system bars.
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }

    private fun fullScreenParams() = params("sheet", LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, touchable = false)

    /** False when the system refuses the window, e.g. while the service is being switched off. */
    private fun add(view: View, params: LayoutParams): Boolean =
        runCatching { windowManager.addView(view, params) }.isSuccess

    private fun remove(view: View) {
        runCatching { windowManager.removeView(view) }
    }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()

    companion object {
        private const val NOTICE_MS = 3200L

        /** YouTube's own background colours. */
        private fun background(dark: Boolean) = if (dark) 0xFF0F0F0F.toInt() else 0xFFFFFFFF.toInt()
    }
}
