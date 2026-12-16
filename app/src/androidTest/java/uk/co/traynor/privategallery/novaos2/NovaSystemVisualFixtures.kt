package uk.co.traynor.privategallery.novaos2

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/** Test data only. Collects the real, compositor-rendered, non-sensitive fixture screen. */
internal fun captureNovaSystem(
    name: String,
    compositorCheck: ((Bitmap) -> Boolean)? = null,
    gestureContrast: ((Bitmap) -> Double)? = null,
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
    fun captureFocusedDisplay(): Pair<Bitmap, String> {
        val focusDeadline = SystemClock.elapsedRealtime() + 2_000L
        var before = focusedWindow()
        while (before.endsWith(" Pop-Up Window}") && SystemClock.elapsedRealtime() < focusDeadline) {
            SystemClock.sleep(50)
            before = focusedWindow()
        }
        check(targetWindow.matches(before)) { "Cannot capture $name with $before" }
        val image = checkNotNull(automation.takeScreenshot())
        try {
            val after = focusedWindow()
            check(after == before) { "Window changed during $name capture: $before -> $after" }
            return image to after
        } catch (failure: Throwable) {
            image.recycle()
            throw failure
        }
    }
    var (screenshot, focus) = captureFocusedDisplay()
    try {
        // SystemUI and view-owned surfaces can appear after the Compose frame settles.
        val deadline = SystemClock.elapsedRealtime() + 3_000
        var contrast = gestureContrast?.invoke(screenshot)
        var compositorReady = compositorCheck?.invoke(screenshot) ?: true
        while ((!compositorReady || (contrast != null && contrast < 3.0)) &&
            SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(50)
            val (next, nextFocus) = captureFocusedDisplay()
            screenshot.recycle()
            screenshot = next
            focus = nextFocus
            contrast = gestureContrast?.invoke(screenshot)
            compositorReady = compositorCheck?.invoke(screenshot) ?: true
        }
        File(directory, "$name.png").outputStream().use {
            check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        check(contrast == null || contrast >= 3.0) { "Gesture handle contrast for $name was $contrast, expected at least 3:1" }
        check(compositorReady) { "Expected native surface is absent from $name" }
        File(instrumentation.targetContext.cacheDir, "novaos2-capture-focus.tsv")
            .appendText("$name.png\t$focus\n")
        if (contrast != null) println("NovaOS gesture handle contrast $name=$contrast")
    } finally { screenshot.recycle() }
}

@androidx.compose.runtime.Composable
internal fun Build106ReviewTheme(premium: Boolean, dark: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
    val style = if (premium) uk.co.traynor.privategallery.ui.NovaAppearanceStyle.PREMIUM
        else uk.co.traynor.privategallery.ui.NovaAppearanceStyle.CLASSIC
    androidx.compose.material3.MaterialTheme(colorScheme = uk.co.traynor.privategallery.ui.novaColorScheme(style, dark)) {
        androidx.compose.runtime.CompositionLocalProvider(uk.co.traynor.privategallery.ui.LocalNovaPremium provides premium,
            content = content)
    }
}
