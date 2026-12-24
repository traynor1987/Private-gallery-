package uk.co.traynor.privategallery.launcher

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryMode
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryPersistence
import uk.co.traynor.privategallery.core.sanctuary.SanctuarySnapshot
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryTime
import uk.co.traynor.privategallery.core.security.PinVaultKeyStore
import uk.co.traynor.privategallery.core.security.PrimaryCredentialFixture
import uk.co.traynor.privategallery.novaos2.captureNovaSystem
import uk.co.traynor.privategallery.ui.BrowserViewportRule
import uk.co.traynor.privategallery.ui.LocalNovaPremium

class LauncherSanctuaryControls70Test {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    private val viewport = BrowserViewportRule { method ->
        if (method.startsWith("inner")) 820 to 920 else 375 to 850
    }
    @get:Rule val rules: TestRule = RuleChain.outerRule(viewport).around(compose)

    @Test fun coverCanStartASelectedModeThroughTheExistingPolicyCallback() {
        var requested: SanctuaryMode? = null
        compose.setContent {
            LauncherSanctuaryDialog(
                status = null,
                modeMinutes = mapOf(SanctuaryMode.GAMING to 35),
                guardianStatus = "Guardian off",
                onStart = { requested = it },
                onReview = {}, onPhone = {}, onManage = {}, onDismiss = {},
            )
        }
        compose.onNodeWithTag("launcher-sanctuary-mode-gaming").performClick()
        compose.onNodeWithText("35 min", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { assertEquals(null, requested) }
        compose.onNodeWithTag("launcher-sanctuary-start").performClick()
        compose.runOnIdle { assertEquals(SanctuaryMode.GAMING, requested) }
    }

    @Test fun coverPremiumCardsShowTheSavedTwoMinuteGamingDuration() {
        var requested: SanctuaryMode? = null
        compose.setContent {
            CompositionLocalProvider(LocalNovaPremium provides true) {
                LauncherSanctuaryDialog(
                    status = null,
                    modeMinutes = mapOf(SanctuaryMode.GAMING to 2),
                    guardianStatus = "Guardian off",
                    onStart = { requested = it },
                    onReview = {}, onPhone = {}, onManage = {}, onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("2 minutes", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("launcher-sanctuary-mode-gaming").performClick()
        captureNovaSystem("sanctuary-premium-cover-modes")
        compose.onNodeWithTag("launcher-sanctuary-start").performClick()
        compose.runOnIdle { assertEquals(SanctuaryMode.GAMING, requested) }
    }

    @Test fun innerShowsCountdownAndPauseStateWithoutReplacingTheMode() {
        var status by mutableStateOf(LauncherSanctuaryStatus(SanctuaryMode.WORK, 3_661_000L, paused = false))
        var opened = 0
        compose.setContent {
            CompositionLocalProvider(LocalNovaPremium provides true) {
                Surface(Modifier.fillMaxSize()) {
                    // The standalone fixture has no launcher header or insets.
                    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
                        contentAlignment = Alignment.Center) {
                        LauncherSanctuaryStatusCard(status, expanded = true) { opened++ }
                    }
                }
            }
        }
        compose.onNodeWithTag("launcher-sanctuary-countdown", useUnmergedTree = true).assertTextEquals("1:01:01")
        compose.onNodeWithText("Work Mode", useUnmergedTree = true).assertIsDisplayed()
        captureNovaSystem("sanctuary-premium-inner-countdown")
        compose.onNodeWithTag("launcher-sanctuary-status").performClick()
        compose.runOnIdle {
            assertEquals(1, opened)
            status = status.copy(remainingMillis = 999L, paused = true)
        }
        compose.onNodeWithTag("launcher-sanctuary-countdown", useUnmergedTree = true).assertTextEquals("0:01")
        compose.onNodeWithText("Launcher protection paused", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun coverActiveControlsSendManagementToNovaOsAndKeepEmergencyAvailable() {
        val status = LauncherSanctuaryStatus(SanctuaryMode.PANIC, 60_000L, paused = false)
        var managed = 0
        var phone = 0
        compose.setContent {
            LauncherSanctuaryDialog(
                status, emptyMap(), "Guardian available", onStart = {},
                onReview = {}, onPhone = { phone++ }, onManage = { managed++ }, onDismiss = {},
            )
        }
        compose.onNodeWithText("Pause", substring = true).assertDoesNotExist()
        compose.onNodeWithText("End session").assertDoesNotExist()
        compose.onNodeWithText("Manage in NovaOS").performScrollTo().performClick()
        compose.onNodeWithText("Phone and emergency access").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, managed)
            assertEquals(1, phone)
        }
    }

    @Test fun coverEarlyExitRequiresConfiguredHoldAndFinalConfirmation() {
        val app = compose.activity.applicationContext
        val keys = PinVaultKeyStore(app)
        check(!keys.isConfigured)
        val fixturePin = "219438"
        val prefs = app.getSharedPreferences("nova_sanctuary_exit_challenges", Context.MODE_PRIVATE)
        val previous = prefs.all
        val mode = SanctuaryMode.GAMING
        val prefix = mode.name
        val store = SanctuaryStore(object : SanctuaryPersistence {
            override fun read(): SanctuarySnapshot? = null
            override fun write(value: SanctuarySnapshot): Boolean = true
        }) { SanctuaryTime(1_000_000_000L, 120_000L, 1) }
        check(store.start(mode))
        val sessionId = checkNotNull(store.current.value).id
        var exit by mutableStateOf(false)
        try {
            keys.create(fixturePin.toCharArray()).fill(0)
            check(prefs.edit().putBoolean("${prefix}_hold", false).putBoolean("${prefix}_pin", false)
                .putString("${prefix}_sudoku", "OFF").putString("${prefix}_extra_phrase", "").commit())
            compose.setContent {
                if (exit) LauncherSanctuaryExitDialog(store, { exit = false }, { exit = false })
                else LauncherSanctuaryDialog(
                    LauncherSanctuaryStatus(mode, 60_000L, paused = false), emptyMap(), "Guardian available",
                    onStart = {}, onReview = {}, onPhone = {}, onManage = {}, onDismiss = {},
                    onEndEarly = { exit = true },
                )
            }
            compose.onNodeWithTag("launcher-sanctuary-end").performClick()
            compose.onNodeWithTag("sanctuary-end-phrase").performScrollTo().performTextInput(SanctuaryStore.END_PHRASE)
            val review = compose.onNodeWithTag("sanctuary-end-review")
            val hold = compose.onNodeWithTag("sanctuary-end-hold")
            review.performScrollTo().assertIsNotEnabled()
            hold.performScrollTo().performTouchInput { click() }
            review.performScrollTo().assertIsNotEnabled()
            compose.runOnIdle { assertEquals(sessionId, store.current.value?.id) }
            hold.performScrollTo().performTouchInput { down(center) }
            compose.waitUntil(8_000) {
                compose.onAllNodesWithText("Release to continue").fetchSemanticsNodes().isNotEmpty()
            }
            hold.performTouchInput { up() }
            compose.onNodeWithTag("sanctuary-hold-verified").performScrollTo().assertIsDisplayed()
            review.performScrollTo().assertIsNotEnabled()
            compose.onNodeWithTag("sanctuary-end-pin").performScrollTo().performTextInput(fixturePin)
            compose.onNodeWithText("Verify PIN").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Verify PIN").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithTag("sanctuary-pin-verified").performScrollTo().assertIsDisplayed()
            review.performScrollTo().assertIsEnabled().performClick()
            compose.runOnIdle { assertEquals(sessionId, store.current.value?.id) }
            compose.onNodeWithTag("sanctuary-confirm-end").performClick()
            compose.runOnIdle { assertEquals(null, store.current.value) }
        } finally {
            prefs.edit().apply {
                for (suffix in listOf("hold", "pin")) {
                    val key = "${prefix}_$suffix"
                    (previous[key] as? Boolean)?.let { putBoolean(key, it) } ?: remove(key)
                }
                for (suffix in listOf("sudoku", "extra_phrase")) {
                    val key = "${prefix}_$suffix"
                    (previous[key] as? String)?.let { putString(key, it) } ?: remove(key)
                }
            }.commit()
            if (keys.isConfigured) PrimaryCredentialFixture.clearPin(app)
        }
    }

    @Test fun coverEarlyExitDropsPinPhraseAndHoldOnPauseAndKeepsPhoneAvailable() {
        val app = compose.activity.applicationContext
        check(app.packageName.endsWith(".hiddenprototype"))
        val keys = PinVaultKeyStore(app)
        check(!keys.isConfigured)
        val prefs = app.getSharedPreferences("nova_sanctuary_exit_challenges", Context.MODE_PRIVATE)
        val previous = prefs.all
        val mode = SanctuaryMode.GAMING
        val prefix = mode.name
        val store = SanctuaryStore(object : SanctuaryPersistence {
            override fun read(): SanctuarySnapshot? = null
            override fun write(value: SanctuarySnapshot): Boolean = true
        }) { SanctuaryTime(1_000_000_000L, 120_000L, 1) }
        check(store.start(mode))
        val session = checkNotNull(store.current.value)
        var phoneOpened = 0
        var ended = 0
        val fixturePin = "219438"
        val pin = compose.onNodeWithTag("sanctuary-end-pin")
        val phrase = compose.onNodeWithTag("sanctuary-end-phrase")
        val review = compose.onNodeWithTag("sanctuary-end-review")
        val hold = compose.onNodeWithTag("sanctuary-end-hold")
        val confirm = compose.onNodeWithTag("sanctuary-confirm-end")

        fun verifyPin(value: String) {
            pin.performScrollTo().performTextInput(value)
            compose.onNodeWithText("Verify PIN").performScrollTo().performClick()
        }
        fun finishReview() {
            phrase.performScrollTo().performTextInput(SanctuaryStore.END_PHRASE)
            verifyPin(fixturePin)
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Verify PIN").fetchSemanticsNodes().isEmpty() }
            hold.performScrollTo().performTouchInput { down(center) }
            compose.waitUntil(8_000) {
                compose.onAllNodesWithText("Release to continue").fetchSemanticsNodes().isNotEmpty()
            }
            hold.performTouchInput { up() }
            review.performScrollTo().assertIsEnabled().performClick()
            confirm.assertIsDisplayed()
        }
        fun assertReset() {
            confirm.assertDoesNotExist()
            pin.performScrollTo().assertIsDisplayed()
            hold.performScrollTo().assertIsDisplayed()
            phrase.performScrollTo().assert(!hasText(SanctuaryStore.END_PHRASE))
            review.performScrollTo().assertIsNotEnabled()
            compose.runOnIdle { assertEquals(session.id, store.current.value?.id) }
        }

        try {
            keys.create(fixturePin.toCharArray()).fill(0)
            check(prefs.edit().putBoolean("${prefix}_hold", true).putBoolean("${prefix}_pin", true)
                .putString("${prefix}_sudoku", "OFF").putString("${prefix}_extra_phrase", "").commit())
            compose.setContent { LauncherSanctuaryExitDialog(store, { ended++ }, {}, onPhone = { phoneOpened++ }) }
            compose.onNodeWithTag("sanctuary-exit-phone").performScrollTo().performClick()
            verifyPin("821943")
            compose.waitUntil(10_000) { compose.onAllNodesWithText("PIN could not be verified.").fetchSemanticsNodes().isNotEmpty() }
            hold.performScrollTo().performTouchInput { click() }
            review.performScrollTo().assertIsNotEnabled()

            finishReview()
            compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            assertReset()

            finishReview()
            compose.onNodeWithTag("sanctuary-confirm-phone").performClick()
            assertReset()
            compose.runOnIdle {
                assertEquals(2, phoneOpened)
                assertEquals(0, ended)
            }
        } finally {
            prefs.edit().apply {
                for (suffix in listOf("hold", "pin")) {
                    val key = "${prefix}_$suffix"
                    (previous[key] as? Boolean)?.let { putBoolean(key, it) } ?: remove(key)
                }
                for (suffix in listOf("sudoku", "extra_phrase")) {
                    val key = "${prefix}_$suffix"
                    (previous[key] as? String)?.let { putString(key, it) } ?: remove(key)
                }
            }.commit()
            if (keys.isConfigured) PrimaryCredentialFixture.clearPin(app)
        }
    }

    @Test fun innerExpiryRetiresAnOpenManualExitWithoutReportingEarlyEnd() {
        val elapsed = java.util.concurrent.atomic.AtomicLong(120_000L)
        val store = SanctuaryStore(object : SanctuaryPersistence {
            override fun read(): SanctuarySnapshot? = null
            override fun write(value: SanctuarySnapshot): Boolean = true
        }) { SanctuaryTime(1_000_000_000L + elapsed.get(), elapsed.get(), 1) }
        check(store.startFoldTest(SanctuaryMode.GAMING))
        var ended = 0
        var phoneOpened = 0
        compose.setContent {
            LauncherSanctuaryExitDialog(store, { ended++ }, {}, onPhone = { phoneOpened++ })
        }
        compose.onNodeWithTag("sanctuary-exit-phone").performScrollTo().performClick()
        compose.onNodeWithTag("sanctuary-end-phrase").performScrollTo().performTextInput(SanctuaryStore.END_PHRASE)
        compose.onNodeWithTag("sanctuary-end-review").performScrollTo().assertIsNotEnabled()
        elapsed.addAndGet(300_001L)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("There is no active Sanctuary session.").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("sanctuary-end-review").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, ended)
            assertEquals(1, phoneOpened)
            assertEquals(null, store.current.value)
            assertEquals(uk.co.traynor.privategallery.core.sanctuary.SanctuaryOutcome.EXPIRED,
                store.history().last().outcome)
        }
    }
}
