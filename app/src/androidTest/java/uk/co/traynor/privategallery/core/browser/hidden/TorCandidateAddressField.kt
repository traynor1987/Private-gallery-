package uk.co.traynor.privategallery.core.browser.hidden

import android.app.UiAutomation
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Drives the real native address field in the isolated candidate's two live tests. */
internal class TorCandidateAddressField(private val automation: UiAutomation, context: Context) {
    private val appPackage = context.packageName
    private var previousBounds: Rect? = null
    private var touchedWindow: Int? = null
    private var lastObservation = ""

    private fun findGo(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.contentDescription?.toString() == "Go" && node.isVisibleToUser && node.isEnabled) return node
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            findGo(child)?.let { return it }
        }
        return null
    }

    fun enter(address: String): Boolean {
        automation.clearCache()
        val root = automation.rootInActiveWindow
        val appWindow = root?.packageName?.toString() == appPackage
        val go = if (root != null && appWindow) findGo(root) else null
        var ancestor = go
        while (ancestor != null && !ancestor.isEditable) ancestor = ancestor.parent
        val field = ancestor?.takeIf { it.windowId == root?.windowId && it.isVisibleToUser && it.isEnabled }
        val matches = field?.text?.toString() == address
        val observation = "appWindow=$appWindow go=${go != null} field=${field != null} focused=${field?.isFocused} textMatches=$matches"
        if (observation != lastObservation) {
            Log.i("TorCandidateAddress", observation)
            lastObservation = observation
        }
        if (field == null || root == null) {
            previousBounds = null
            return false
        }
        if (field.isFocused) {
            if (matches) return true
            field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, address)
            })
            return false // Require a fresh readback before the caller can press Go.
        }
        val bounds = Rect().also(field::getBoundsInScreen)
        val window = Rect().also(root::getBoundsInScreen)
        if (!bounds.intersect(window) || previousBounds != bounds) {
            previousBounds = bounds
            return false
        }
        if (touchedWindow != field.windowId) {
            val start = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, bounds.exactCenterX(), bounds.exactCenterY(), 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                try {
                    check(automation.injectInputEvent(event, true)) { "Address field focus touch was rejected" }
                } finally {
                    event.recycle()
                }
            }
            touchedWindow = field.windowId
        } else {
            field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        }
        return false
    }
}
