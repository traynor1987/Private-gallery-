package uk.co.traynor.privategallery.ui

import android.app.Activity
import android.app.KeyguardManager
import android.view.ViewTreeObserver
import android.view.WindowManager
import uk.co.traynor.privategallery.core.security.ScreenPrivacyPreference

/** Owns capture flags for one Activity after its existing presentation authority has admitted it. */
internal class AuthenticatedScreenCapture(
    private val activity: Activity,
    private val authorized: () -> Boolean,
    private val onProtectionFailed: () -> Unit,
) {
    private val preference = ScreenPrivacyPreference(activity)
    private val decor get() = activity.window.decorView
    private val windows = PrivacyWindowTracker(activity, ::ownedFocusChanged)
    private var observation: AutoCloseable? = null
    private var resumed = false
    private var userLeaving = false
    private var closed = false
    private var pendingFrame = false

    fun start() {
        activity.setRecentsScreenshotEnabled(false)
        protect()
        observation = preference.observe { contentCommitted() }
    }

    fun resume() {
        resumed = true
        userLeaving = false
        contentCommitted()
    }

    fun pause() {
        resumed = false
        protect()
    }

    fun userLeaving() {
        userLeaving = true
        protect()
    }

    fun protect() {
        if (closed) return
        if (!windows.protect()) onProtectionFailed()
    }

    fun focusChanged() = ownedFocusChanged(activity.hasWindowFocus())

    private fun ownedFocusChanged(focused: Boolean) {
        if (closed) return
        if (focused) userLeaving = false else protect()
        contentCommitted()
    }

    private fun canCapture(): Boolean = resumed && !userLeaving && !activity.isFinishing &&
        preference.isAllowed && activity.captureDeviceUnlocked() && authorized() && windows.hasFocus()

    fun contentCommitted() {
        if (closed) return
        if (!canCapture()) {
            protect()
            return
        }
        if (pendingFrame) return
        pendingFrame = true
        val observer = decor.viewTreeObserver
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (observer.isAlive) observer.removeOnPreDrawListener(this)
                else decor.viewTreeObserver.removeOnPreDrawListener(this)
                pendingFrame = false
                if (closed) return true
                if (!canCapture() || !windows.restore(true)) protect()
                else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                return true
            }
        })
        decor.invalidate()
    }

    fun close() {
        pause()
        observation?.close()
        observation = null
        closed = true
        windows.close()
    }
}

internal fun Activity.captureDeviceUnlocked(): Boolean =
    getSystemService(KeyguardManager::class.java)?.let { !it.isDeviceLocked && !it.isKeyguardLocked } == true
