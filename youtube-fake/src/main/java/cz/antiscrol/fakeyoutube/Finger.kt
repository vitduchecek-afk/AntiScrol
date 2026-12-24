package cz.antiscrol.fakeyoutube

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Finds and taps things in AntiScrol by what is written on them, for the emulator test only.
 * uiautomator cannot be used: it switches accessibility services off, and AntiScrol is one.
 */
class Finger : AccessibilityService() {
    private val orders = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val text = intent.getStringExtra("text").orEmpty()
            val node = windows.firstNotNullOfOrNull { window -> window.root?.let { find(it, text, intent.getBooleanExtra("part", false)) } }
            var target = node
            if (intent.getBooleanExtra("tap", false)) {
                while (target != null && !target.isClickable) target = target.parent
                val done = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                Log.i("Finger", if (done) "tapped" else "not tapped")
            } else {
                Log.i("Finger", if (node != null) "sees ${node.text.take(40).replace(Regex("\\s"), " ")}" else "does not see it")
            }
        }
    }

    override fun onServiceConnected() {
        val filter = IntentFilter("cz.antiscrol.FINGER")
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(orders, filter, RECEIVER_EXPORTED) else registerReceiver(orders, filter)
        Log.i("Finger", "ready")
    }

    private fun find(node: AccessibilityNodeInfo, text: String, part: Boolean): AccessibilityNodeInfo? {
        val here = node.text?.toString().orEmpty()
        if (node.isVisibleToUser && (here == text || part && text in here)) return node
        for (i in 0 until node.childCount) node.getChild(i)?.let { child -> find(child, text, part)?.let { return it } }
        return null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) = Unit
    override fun onInterrupt() = Unit
}
