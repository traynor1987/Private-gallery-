package uk.co.traynor.privategallery.novaos2

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.WindowManager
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
    fun captureFocusedDisplay(): Pair<Bitmap, String> {
        val focusDeadline = SystemClock.elapsedRealtime() + 2_000L
        var before = focusedNovaWindow(automation)
        while (!targetWindow.matches(before) && SystemClock.elapsedRealtime() < focusDeadline) {
            SystemClock.sleep(50)
            before = focusedNovaWindow(automation)
        }
        check(targetWindow.matches(before)) { "Cannot capture $name with $before" }
        val image = checkNotNull(automation.takeScreenshot())
        try {
            val after = focusedNovaWindow(automation)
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
        var compositorReady = visibleFixtureContent(screenshot) && (compositorCheck?.invoke(screenshot) ?: true)
        while ((!compositorReady || (contrast != null && contrast < 3.0)) &&
            SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(50)
            val (next, nextFocus) = captureFocusedDisplay()
            screenshot.recycle()
            screenshot = next
            focus = nextFocus
            contrast = gestureContrast?.invoke(screenshot)
            compositorReady = visibleFixtureContent(screenshot) && (compositorCheck?.invoke(screenshot) ?: true)
        }
        check(contrast == null || contrast >= 3.0) { "Gesture handle contrast for $name was $contrast, expected at least 3:1" }
        check(compositorReady) { "Expected rendered fixture content is absent from $name" }
        File(directory, "$name.png").outputStream().use {
            check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        File(instrumentation.targetContext.cacheDir, "novaos2-capture-focus.tsv")
            .appendText("$name.png\t$focus\n")
        if (contrast != null) println("NovaOS gesture handle contrast $name=$contrast")
    } finally { screenshot.recycle() }
}

private fun focusedNovaWindow(automation: android.app.UiAutomation): String = ParcelFileDescriptor.AutoCloseInputStream(
    automation.executeShellCommand("dumpsys window displays")
).bufferedReader().use { reader ->
    reader.readLines().map { it.trim() }.singleOrNull { it.startsWith("mCurrentFocus=") } ?: "unknown"
}

/** Pair a fixture-owned Compose capture with the same before/after focus check. */
internal fun novaFixtureFocus(): String? {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val target = instrumentation.targetContext.packageName
    check(target.endsWith(".hiddenprototype"))
    val owned = Regex("""mCurrentFocus=Window\{\S+ u\d+ ${Regex.escape(target)}/[^\s}]+\}""")
    return focusedNovaWindow(instrumentation.uiAutomation).takeIf(owned::matches)
}

private fun visibleFixtureContent(bitmap: Bitmap): Boolean {
    val sampled = HashMap<Int, Int>()
    for (row in 3..35) for (column in 3..35) {
        val pixel = bitmap.getPixel(bitmap.width * column / 40, bitmap.height * row / 40) and 0x00ffffff
        sampled[pixel] = (sampled[pixel] ?: 0) + 1
    }
    // Exclude the system bars so a clock or gesture handle cannot validate a blank app.
    return (sampled.values.maxOrNull() ?: 0) < 1_075
}

internal fun ownerInterfaceReviewEnabled(): Boolean =
    InstrumentationRegistry.getArguments().getString("novaos106OwnerInterfaceReview") == "true"

/** Draws only this process's synthetic view hierarchy, leaving protected windows secure. */
internal fun captureNovaOwnerView(activity: Activity, name: String, secure: Boolean = true) {
    if (!ownerInterfaceReviewEnabled()) return
    require(Regex("[a-z0-9-]{1,70}").matches(name))
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    check(activity.packageName.endsWith(".hiddenprototype"))
    ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand("getprop ro.kernel.qemu")
    ).bufferedReader().use { check(it.readText().trim() == "1") }
    instrumentation.waitForIdleSync()
    lateinit var image: Bitmap
    instrumentation.runOnMainSync {
        val view = activity.window.decorView
        check(view.hasWindowFocus())
        if (secure) check(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
    }
    try {
        check(visibleFixtureContent(image)) { "Protected fixture $name has no rendered content" }
        val directory = File(activity.cacheDir, "novaos106-owner-review").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use {
            check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    } finally { image.recycle() }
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
