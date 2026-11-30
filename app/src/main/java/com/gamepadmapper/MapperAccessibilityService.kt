package com.gamepadmapper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class MapperAccessibilityService : AccessibilityService() {

    lateinit var overlay: OverlayController
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        overlay = OverlayController(this)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean =
        if (::overlay.isInitialized) overlay.onKey(event) else false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        overlay.onForegroundChanged(pkg)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (::overlay.isInitialized) overlay.hide()
        instance = null
        super.onDestroy()
    }

    fun sendSegment(
        prev: GestureDescription.StrokeDescription?,
        x: Float,
        y: Float,
        willContinue: Boolean,
        onDone: () -> Unit
    ): GestureDescription.StrokeDescription {
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x + 1f, y + 1f)
        }
        val stroke = if (prev == null) {
            GestureDescription.StrokeDescription(path, 0L, SEGMENT_MS, willContinue)
        } else {
            prev.continueStroke(path, 0L, SEGMENT_MS, willContinue)
        }
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) = onDone()
            override fun onCancelled(gestureDescription: GestureDescription?) = onDone()
        }, null)
        return stroke
    }

    companion object {
        const val SEGMENT_MS = 100L
        var instance: MapperAccessibilityService? = null
            private set
    }
}
