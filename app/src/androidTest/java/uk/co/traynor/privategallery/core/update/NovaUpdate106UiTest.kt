package uk.co.traynor.privategallery.core.update

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class NovaUpdate106UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun downloadShowsRealProgressAndHandsOffOnlyOnExplicitAction() {
        val state = mutableStateOf(NovaUpdateState(UpdatePhase.DOWNLOADING, "Downloading…",
            bytes = 2_000_000, total = 4_000_000, bytesPerSecond = 1_000_000))
        var handovers = 0
        compose.setContent {
            MaterialTheme {
                NovaUpdateDownloadInterface(state.value, onCancel = {}, onRetry = { handovers++ })
            }
        }
        compose.onNodeWithTag("update-full-screen").assertIsDisplayed()
        compose.onNodeWithText("50%").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(phase = UpdatePhase.VERIFYING) }
        compose.onNodeWithText("Checking SHA-256, NovaOS package, original signing certificate and build number.").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(phase = UpdatePhase.READY) }
        compose.runOnIdle { assertEquals(0, handovers) }
        compose.onNodeWithText("Continue to Android installer").performClick()
        compose.runOnIdle { assertEquals(1, handovers) }
    }
}
