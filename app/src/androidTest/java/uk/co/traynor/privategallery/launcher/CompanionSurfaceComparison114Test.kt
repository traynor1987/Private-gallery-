package uk.co.traynor.privategallery.launcher

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.companion.CompanionChat
import uk.co.traynor.privategallery.core.companion.CompanionChatPanel
import uk.co.traynor.privategallery.core.companion.CompanionPresentation

/** Synthetic screenshot fixture. Renders the actual Home composable and the actual
 * native outside-app panel, not a mockup. The native panel is hosted in this test
 * Activity; window overlay and Fold hardware still require separate acceptance.
 * No real captures, notification listener, provider call or confirmed reminder. */
class CompanionSurfaceComparison114Test {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun captureSameRememberedLocalTurnOnHomeAndNativeOutsidePanel() {
        assumeFalse(BuildConfig.NOVAOS_TEST_EDITION)
        val base = compose.activity
        val root = File(base.cacheDir, "companion-synthetic-surface-" + UUID.randomUUID())
        check(root.mkdir())
        val prefix = root.name + "-"
        val preferenceNames = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val isolated = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int): android.content.SharedPreferences {
                preferenceNames += prefix + name
                return base.getSharedPreferences(prefix + name, mode)
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val useOutside = mutableStateOf(false)
        val mounted = mutableStateOf(true)
        val question = "Remind me to buy milk tomorrow at 12:30"
        val answer = "I can remind you to buy milk."
        var nativePanel: CompanionChatPanel? = null
        var nativeChat: CompanionChat? = null
        // Use the Android Gradle Plugin's additional test output transport, so
        // the evidence is collected before connected-test app cleanup/uninstall.
        val testOutput = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            ?: File(InstrumentationRegistry.getInstrumentation().targetContext.externalMediaDirs.first(),
                "additional_test_output").absolutePath
        val outputDir = File(testOutput, "nova114-synthetic-comparison")
        check(outputDir.isDirectory || outputDir.mkdirs())
        fun save(name: String, tag: String) {
            val bitmap = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
            val output = File(outputDir, name)
            output.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            assertTrue(output.length() > 0)
        }
        try {
            compose.setContent {
                CompositionLocalProvider(LocalContext provides isolated) {
                    MaterialTheme {
                        if (mounted.value) {
                            if (!useOutside.value) Box(Modifier.fillMaxSize()) {
                                NovaCompanion(
                                    canNavigate = { true },
                                    onDestination = { false },
                                    signalSurfaceAllowed = { false })
                            } else {
                                val density = base.resources.displayMetrics.density
                                val chat = remember { CompanionChat(isolated, scope) { true } }
                                DisposableEffect(chat) {
                                    onDispose {
                                        nativePanel?.retire()
                                        nativePanel = null
                                    }
                                }
                                AndroidView(factory = {
                                    LinearLayout(base).apply {
                                        orientation = LinearLayout.VERTICAL
                                        background = CompanionPresentation.panelBackground(density)
                                        val inset = (CompanionPresentation.panelPadding * density).toInt()
                                        setPadding(inset, inset, inset, inset)
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT)
                                        nativePanel = CompanionChatPanel(base, this,
                                            (330 * density).toInt(), (440 * density).toInt(),
                                            chat, scope, { true }, {}, onMinimize = {},
                                            onVoiceRequested = {}, contextLabel = "Synthetic host")
                                        nativeChat = chat
                                        nativePanel?.restore(emptyList())
                                    }
                                }, modifier = Modifier.width(330.dp).height(440.dp)
                                    .testTag("companion-native-synthetic-panel"))
                            }
                        }
                    }
                }
            }
            compose.onNodeWithTag("nova-companion-bubble").performClick()
            compose.onNodeWithTag("companion-menu").performClick()
            compose.onNodeWithTag("companion-menu-ai_memory").performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText("Remember future chats").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Remember future chats").performScrollTo().performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText("Turn off & delete memory").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("companion-menu").performClick()
            compose.onNodeWithTag("companion-chat-input").performTextInput(question)
            compose.onNodeWithTag("companion-chat-send").performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText(answer, substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            // Explicit minimize removes action drafts but the encrypted dialogue survives.
            compose.onNodeWithTag("companion-minimize").performClick()
            compose.onNodeWithTag("nova-companion-bubble").performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText(answer, substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            save("home-companion-synthetic.png", "nova-companion-panel")
            compose.onNodeWithTag("companion-minimize").performClick()
            compose.runOnIdle { useOutside.value = true }
            compose.waitUntil(15_000) {
                nativeChat?.current?.value?.let { it.memoryReady && !it.memorySaving &&
                    it.exchanges.singleOrNull()?.question == question && it.reminder == null } == true
            }
            save("outside-companion-synthetic.png", "companion-native-synthetic-panel")
            InstrumentationRegistry.getInstrumentation().sendStatus(0, android.os.Bundle().apply {
                putString("nova114_synthetic_screenshot_directory", outputDir.absolutePath)
            })
        } finally {
            compose.runOnIdle {
                mounted.value = false
                nativePanel?.retire()
                nativePanel = null
                scope.cancel()
            }
            compose.waitForIdle()
            preferenceNames.forEach { base.deleteSharedPreferences(it) }
            check(root.deleteRecursively())
        }
    }
}
