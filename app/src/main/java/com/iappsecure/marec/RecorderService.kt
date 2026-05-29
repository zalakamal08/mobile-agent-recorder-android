package com.iappsecure.marec

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONArray
import org.json.JSONObject

/**
 * The capture engine.
 *
 * Android pushes one [AccessibilityEvent] per user interaction, each carrying the
 * exact node that was touched — its resource-id, text, content-description, class
 * and on-screen bounds. We serialise those facts to [EventEmitter]; the PC
 * collector turns them into the orchestrator's recorded steps.
 *
 * This is the fix for the old getevent+poll recorder: there is no coordinate
 * scaling, no racy `uiautomator dump`, and no polling — the data arrives with the
 * event, at the moment of the interaction.
 */
class RecorderService : AccessibilityService() {

    private var screenW = 0
    private var screenH = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        EventEmitter.init(this)
        cacheScreenSize()
        EventEmitter.control(
            "service_connected",
            JSONObject().put("screen_w", screenW).put("screen_h", screenH),
        )
    }

    private fun cacheScreenSize() {
        try {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val p = Point()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealSize(p)
            screenW = p.x
            screenH = p.y
        } catch (_: Exception) {
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !recording) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED ->
                emitNode("clicked", event)

            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED ->
                emitNode("long_clicked", event)

            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED ->
                emitTextChanged(event)

            AccessibilityEvent.TYPE_VIEW_SCROLLED ->
                emitScroll(event)

            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ->
                emitWindow(event)
        }
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        // Observe hardware BACK / ENTER, never consume them.
        if (event != null && recording && event.action == KeyEvent.ACTION_UP) {
            val key = when (event.keyCode) {
                KeyEvent.KEYCODE_BACK -> "back"
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> "enter"
                else -> null
            }
            if (key != null) {
                val o = base("key")
                o.put("key", key)
                EventEmitter.write(o)
            }
        }
        return false
    }

    override fun onInterrupt() {}

    // ── emit helpers ──────────────────────────────────────────────────────────

    private fun base(type: String): JSONObject =
        JSONObject()
            .put("type", type)
            .put("t", SystemClock.uptimeMillis())
            .put("screen_w", screenW)
            .put("screen_h", screenH)

    private fun emitNode(type: String, event: AccessibilityEvent) {
        val o = base(type)
        o.put("pkg", event.packageName?.toString() ?: "")
        val src = event.source
        if (src != null) {
            fillNode(o, src)
            fillParent(o, src)
        } else {
            // Some custom views fire a click with no retrievable source node.
            // Record class/text from the event itself; PC falls back to tap_at
            // when there is no usable label or bounds.
            o.put("cls", event.className?.toString() ?: "")
            o.put("text", joinText(event))
        }
        EventEmitter.write(o)
    }

    private fun emitTextChanged(event: AccessibilityEvent) {
        val o = base("text_changed")
        o.put("pkg", event.packageName?.toString() ?: "")
        val src = event.source
        // Prefer the live node text; fall back to the event's text payload.
        val text = src?.text?.toString() ?: joinText(event)
        o.put("text", text ?: "")
        if (src != null) {
            fillNode(o, src, includeText = false)
            o.put("password", src.isPassword)
        }
        EventEmitter.write(o)
    }

    private fun emitScroll(event: AccessibilityEvent) {
        val o = base("scrolled")
        o.put("pkg", event.packageName?.toString() ?: "")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            o.put("scroll_dx", event.scrollDeltaX)
            o.put("scroll_dy", event.scrollDeltaY)
        }
        // fromIndex/toIndex give a coarse direction hint when deltas are absent.
        o.put("from_index", event.fromIndex)
        o.put("to_index", event.toIndex)
        val src = event.source
        if (src != null) fillNode(o, src)
        EventEmitter.write(o)
    }

    private fun emitWindow(event: AccessibilityEvent) {
        val o = base("window_state")
        o.put("pkg", event.packageName?.toString() ?: "")
        o.put("cls", event.className?.toString() ?: "")
        EventEmitter.write(o)
    }

    // ── node serialisation ──────────────────────────────────────────────────

    private fun fillNode(
        o: JSONObject,
        node: AccessibilityNodeInfo,
        includeText: Boolean = true,
    ) {
        if (includeText) o.put("text", node.text?.toString() ?: "")
        o.put("desc", node.contentDescription?.toString() ?: "")
        o.put("rid", node.viewIdResourceName ?: "")
        o.put("cls", node.className?.toString() ?: "")
        o.put("clickable", node.isClickable)
        o.put("enabled", node.isEnabled)
        val r = Rect()
        node.getBoundsInScreen(r)
        o.put("bounds", JSONArray().put(r.left).put(r.top).put(r.right).put(r.bottom))
    }

    /** One level of parent context — mirrors the recorder's parent_desc field. */
    private fun fillParent(o: JSONObject, node: AccessibilityNodeInfo) {
        val parent = node.parent ?: return
        o.put("parent_rid", (parent.viewIdResourceName ?: "").substringAfterLast('/'))
        o.put("parent_text", parent.text?.toString() ?: "")
        o.put("parent_desc", parent.contentDescription?.toString() ?: "")
    }

    private fun joinText(event: AccessibilityEvent): String =
        event.text.joinToString(" ") { it?.toString() ?: "" }.trim()

    companion object {
        /** Flipped by [ControlReceiver]; events are dropped while false. */
        @Volatile
        var recording: Boolean = false
    }
}
