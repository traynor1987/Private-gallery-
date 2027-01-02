package uk.co.traynor.privategallery.core.update

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PremiumUpdate115UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun availableUpdateUsesRealMetadataAndExplicitDownloadAndWifiChoice() {
        val context = compose.activity.applicationContext
        val oldWifi = UpdateDownloadPolicy.wifiOnly(context)
        try {
            assertTrue(UpdateDownloadPolicy.setWifiOnly(context, false))
            val release = ReleaseMetadata(ReleaseVersion.parse("2.6.11"), "", "", "",
                "Synthetic feature notes", 114, apkSizeBytes = 224_000_000L)
            var downloads = 0
            var opened = 0
            compose.setContent {
                MaterialTheme {
                    NovaUpdateDownloadInterface(NovaUpdateState(UpdatePhase.AVAILABLE, "Synthetic available", release),
                        onCancel = {}, onRetry = { downloads++ }, onOpen = { opened++ })
                }
            }
            compose.onNodeWithText("View update details").performClick()
            compose.onNodeWithTag("update-full-screen").assertIsDisplayed()
            compose.onNodeWithText("NovaOS 2.6.11 · Build 114").assertIsDisplayed()
            compose.onNodeWithText("224.0 MB").assertIsDisplayed()
            compose.onNodeWithTag("update-wifi-only").performScrollTo().assertIsOff().performClick().assertIsOn()
            compose.runOnIdle { assertTrue(UpdateDownloadPolicy.wifiOnly(context)); assertEquals(0, downloads); assertEquals(1, opened) }
            compose.onNodeWithText("Download update").performClick()
            compose.runOnIdle { assertEquals(1, downloads) }
        } finally {
            assertTrue(UpdateDownloadPolicy.setWifiOnly(context, oldWifi))
        }
    }

    @Test fun pauseWaitsForTransferToStopBeforeResumeAndCancelRemainExplicit() {
        val release = ReleaseMetadata(ReleaseVersion.parse("2.6.11"), "", "", "", "", 114, apkSizeBytes = 224_000_000L)
        val state = mutableStateOf(NovaUpdateState(UpdatePhase.DOWNLOADING, "Synthetic download", release,
            bytes = 28_000_000L, total = 224_000_000L))
        var pauses = 0
        var resumes = 0
        var cancels = 0
        compose.setContent {
            MaterialTheme {
                NovaUpdateDownloadInterface(state.value, onCancel = { cancels++ },
                    onRetry = { resumes++ }, onPause = { pauses++ })
            }
        }
        compose.onNodeWithText("Pause download").performClick()
        compose.runOnIdle {
            assertEquals(1, pauses)
            state.value = state.value.copy(phase=UpdatePhase.PAUSING)
        }
        compose.onNodeWithText("Resume download").assertDoesNotExist()
        compose.onNodeWithText("Continue to Android installer").assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(phase=UpdatePhase.PAUSED) }
        compose.onNodeWithTag("update-byte-count").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Resume download").performClick()
        compose.onNodeWithText("Cancel download").performClick()
        compose.runOnIdle { assertEquals(1, resumes); assertEquals(1, cancels) }
    }

    @Test fun verificationChecklistExistsOnlyAfterVerifiedAndInstallerIsExplicit() {
        val state = mutableStateOf(NovaUpdateState(UpdatePhase.DOWNLOADING, "Synthetic download",
            bytes = 1_000_000, total = -1L))
        var installs = 0
        compose.setContent {
            MaterialTheme { NovaUpdateDownloadInterface(state.value, onCancel = {}, onRetry = { installs++ }) }
        }
        compose.onNodeWithTag("update-percent").assertDoesNotExist()
        compose.onNodeWithText("Package integrity verified").assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(phase = UpdatePhase.VERIFYING) }
        compose.onNodeWithText("Package integrity verified").assertDoesNotExist()
        compose.onNodeWithText("Continue to Android installer").assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(phase = UpdatePhase.READY) }
        compose.onNodeWithText("Package integrity verified").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Signing certificate verified").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, installs) }
        compose.onNodeWithText("Install later").performClick()
        compose.onNodeWithText("View update details").performClick()
        compose.onNodeWithText("Continue to Android installer").performClick()
        compose.runOnIdle { assertEquals(1, installs) }
    }
}
