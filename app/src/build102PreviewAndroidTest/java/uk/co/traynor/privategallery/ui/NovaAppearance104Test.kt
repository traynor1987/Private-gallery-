package uk.co.traynor.privategallery.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import java.io.File
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertTextEquals
import uk.co.traynor.privategallery.core.update.NovaUpdateDownloadInterface
import uk.co.traynor.privategallery.core.update.NovaUpdateState
import uk.co.traynor.privategallery.core.update.ReleaseMetadata
import uk.co.traynor.privategallery.core.update.ReleaseVersion
import uk.co.traynor.privategallery.core.update.UpdatePhase
import uk.co.traynor.privategallery.launcher.LauncherUtility
import uk.co.traynor.privategallery.launcher.LauncherUtilityScreen
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.launcher.NovaLauncherStore

class NovaAppearance104Test {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(BrowserViewportRule { 398 to 880 }).around(compose)

    @Test fun switchesSharedTokensWithoutChangingHomeAndPersistsChoice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("nova_system_appearance", Context.MODE_PRIVATE)
        val oldStyle = prefs.getString("appearance", null)
        val oldMode = prefs.getString("mode", null)
        val launcher = NovaLauncherStore(context)
        val layout = launcher.read()
        var surface = Color.Unspecified
        try {
            check(prefs.edit().remove("appearance").remove("mode").commit())
            val workspaceContext = object : ContextWrapper(context) {
                override fun getApplicationContext(): Context = this
                override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                    error("Shared appearance must not use the workspace preference store")
            }
            compose.setContent {
                CompositionLocalProvider(LocalContext provides workspaceContext) {
                    PrivateGalleryTheme(AppTheme.DARK) {
                        val activeSurface = MaterialTheme.colorScheme.surface
                        SideEffect { surface = activeSurface }
                        Surface(Modifier.fillMaxSize()) {
                            Column(Modifier.safeDrawingPadding().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                NovaAppearanceSettings()
                            }
                        }
                    }
                }
            }
            compose.runOnIdle { assertEquals(novaColorScheme(NovaAppearanceStyle.PREMIUM, true).surface, surface) }
            capture("appearance-premium")
            compose.onNodeWithText("Light").performClick()
            compose.runOnIdle { assertEquals(novaColorScheme(NovaAppearanceStyle.PREMIUM, false).surface, surface) }
            compose.onNodeWithText("Dark").performClick()
            compose.onNodeWithText("Nova Classic").performClick()
            compose.runOnIdle {
                assertEquals(novaColorScheme(NovaAppearanceStyle.CLASSIC, true).surface, surface)
                assertEquals(layout, launcher.read())
                assertEquals("classic", prefs.getString("appearance", null))
                assertEquals("dark", prefs.getString("mode", null))
            }
            capture("appearance-classic")
        } finally {
            check(prefs.edit().putString("appearance", oldStyle).putString("mode", oldMode).commit())
        }
    }

    @Test fun capturesUtilityAndUpdaterWithFictionalData() {
        var updater by androidx.compose.runtime.mutableStateOf(false)
        val fixture = ReleaseMetadata(
            ReleaseVersion.parse("2.3.0"), "", "", "", "Fictional release notes",
            104, apkSizeBytes = 100_000_000,
        )
        compose.setContent {
            PrivateGalleryTheme(AppTheme.DARK) {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    if (updater) NovaUpdateDownloadInterface(
                        NovaUpdateState(UpdatePhase.DOWNLOADING, "Downloading…", fixture, 25_000_000, 100_000_000, 2_000_000),
                        {}, {},
                    ) else LauncherUtilityScreen(LauncherUtility.CALCULATOR, onBack = {}, onOpenWorkspace = {})
                }
            }
        }
        for (key in listOf("2", "+", "2", "=")) {
            compose.onNodeWithTag("calculator-key-$key").performScrollTo().performClick()
        }
        compose.onNodeWithTag("calculator-result").assertTextEquals("4")
        capture("premium-calculator")
        compose.runOnIdle { updater = true }
        compose.onNodeWithTag("update-percent").assertTextEquals("25%")
        capture("premium-updater", dialog = true)
    }

    private fun capture(name: String, dialog: Boolean = false) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        if (args.getString("novaosBuild102Preview") != "true") return
        val context = instrumentation.targetContext
        check(Build.VERSION.SDK_INT == 37 && context.packageName == "uk.co.traynor.privategallery.hiddenprototype")
        check(context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode == 104L)
        val emulator = ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand("getprop ro.kernel.qemu"),
        ).bufferedReader().use { it.readText().trim() }
        check(emulator == "1")
        compose.runOnIdle {
            check((dialog || compose.activity.hasWindowFocus()) &&
                compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0)
        }
        val root = File(checkNotNull(args.getString("additionalTestOutputDir"))).apply { mkdirs() }
        val target = File(root, "$name.png")
        check(!target.exists())
        val rootNode = if (dialog) compose.onNode(isDialog()) else compose.onRoot()
        val bitmap = rootNode.captureToImage().asAndroidBitmap()
        target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
