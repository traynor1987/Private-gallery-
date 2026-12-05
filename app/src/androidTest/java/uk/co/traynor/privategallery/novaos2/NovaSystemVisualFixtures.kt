package uk.co.traynor.privategallery.novaos2

import android.app.UiAutomation
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Test data only. Collects the real, compositor-rendered, non-sensitive fixture screen. */
internal fun captureNovaSystem(name: String, gestureContrast: ((Bitmap) -> Double)? = null) {
    captureFocusedNovaWindow(name, gestureContrast) { automation ->
        checkNotNull(automation.takeScreenshot())
    }
}

/** Compose fixtures need a committed frame before capturing their content. */
internal fun captureNovaSystem(name: String, compose: AndroidComposeTestRule<*, ComponentActivity>) {
    val committed = CountDownLatch(1)
    compose.runOnIdle {
        val view = compose.activity.window.decorView
        check(view.isHardwareAccelerated)
        view.viewTreeObserver.registerFrameCommitCallback { committed.countDown() }
        view.invalidate()
    }
    check(committed.await(5, TimeUnit.SECONDS)) { "Fixture never committed its rendered window" }
    captureFocusedNovaWindow(name, null) { compose.onRoot().captureToImage().asAndroidBitmap() }
}

private fun captureFocusedNovaWindow(
    name: String,
    gestureContrast: ((Bitmap) -> Double)?,
    capture: (UiAutomation) -> Bitmap,
) {
    require(Regex("[a-z0-9-]{1,70}").matches(name))
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    check(instrumentation.targetContext.packageName.endsWith(".hiddenprototype"))
    instrumentation.waitForIdleSync()
    val directory = File(instrumentation.targetContext.cacheDir, "novaos2-captures").apply { mkdirs() }
    val automation = instrumentation.uiAutomation
    val targetPackage = instrumentation.targetContext.packageName
    val targetWindow = Regex("""mCurrentFocus=Window\{\S+ u\d+ ${Regex.escape(targetPackage)}/[^\s}]+\}""")
    fun focusedWindow(): String = ParcelFileDescriptor.AutoCloseInputStream(
        automation.executeShellCommand("dumpsys window displays")
    ).bufferedReader().use { reader ->
        reader.readLines().map { it.trim() }.singleOrNull { it.startsWith("mCurrentFocus=") } ?: "unknown"
    }
    fun captureFocusedFrame(): Pair<Bitmap, String> {
        val before = focusedWindow()
        check(targetWindow.matches(before)) { "Cannot capture $name with $before" }
        val image = capture(automation)
        try {
            val after = focusedWindow()
            check(after == before) { "Window changed during $name capture: $before -> $after" }
            return image to after
        } catch (failure: Throwable) {
            image.recycle()
            throw failure
        }
    }
    var (screenshot, focus) = captureFocusedFrame()
    try {
        // SystemUI samples and tints the native gesture handle asynchronously.
        val deadline = SystemClock.elapsedRealtime() + 3_000
        var contrast = gestureContrast?.invoke(screenshot)
        while (contrast != null && contrast < 3.0 && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(50)
            val (next, nextFocus) = captureFocusedFrame()
            screenshot.recycle()
            screenshot = next
            focus = nextFocus
            contrast = gestureContrast?.invoke(screenshot)
        }
        File(directory, "$name.png").outputStream().use {
            check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        check(contrast == null || contrast >= 3.0) { "Gesture handle contrast for $name was $contrast, expected at least 3:1" }
        File(instrumentation.targetContext.cacheDir, "novaos2-capture-focus.tsv")
            .appendText("$name.png\t$focus\n")
        if (contrast != null) println("NovaOS gesture handle contrast $name=$contrast")
    } finally { screenshot.recycle() }
}
