package uk.co.traynor.privategallery.ui

import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import uk.co.traynor.privategallery.core.camera.PhotoCrop
import org.junit.Rule
import org.junit.Test

/** Synthetic controls only; no real camera, microphone or owner media. */
class CameraWaveE107UiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun visibleStopAndLockRequiresAuthorityAndNeverClaimsSave() {
        var visible by mutableStateOf(false)
        var authority by mutableStateOf<(() -> Unit)?>(null)
        var locks=0
        compose.setContent { PrivateGalleryTheme { CameraStopAndLockControl(visible,authority) } }
        compose.onNodeWithText("Stop and lock").assertDoesNotExist()
        compose.runOnIdle {visible=true}
        compose.onNodeWithText("Stop and lock").assertDoesNotExist()
        compose.runOnIdle {authority={locks++;visible=false}}
        compose.onNodeWithText("Stop and lock").assertIsEnabled().performClick()
        compose.runOnIdle {assertEquals(1,locks)}
        compose.onNodeWithText("Stop and lock").assertDoesNotExist()
        compose.runOnIdle {visible=true}
        compose.onNodeWithText("Locks now. Pending capture may need recovery after unlock.").assertExists()
        compose.runOnIdle {visible=false}
        compose.onNodeWithText("Stop and lock").assertDoesNotExist()
        compose.runOnIdle {assertEquals(1,locks)}
    }
    @Test fun compensationIsDiscreteAndDisabledAtLimitsAndDuringCapture() {
        var index by mutableIntStateOf(0)
        var enabled by mutableStateOf(true)
        compose.setContent { PrivateGalleryTheme { CameraExposureControls(-1..1,index,0.5f,enabled){index=it} } }
        compose.onNodeWithContentDescription("Increase exposure").performClick()
        compose.onNodeWithText("Exposure +0.50 EV").assertExists()
        compose.onNodeWithContentDescription("Increase exposure").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Decrease exposure").performClick()
        compose.onNodeWithText("Exposure +0.00 EV").assertExists()
        compose.onNodeWithContentDescription("Decrease exposure").performClick()
        compose.onNodeWithContentDescription("Decrease exposure").assertIsNotEnabled()
        compose.runOnIdle {enabled=false}
        compose.onNodeWithContentDescription("Increase exposure").assertIsNotEnabled()
        compose.runOnIdle {assertEquals(-1,index)}
    }
    @Test fun savedPhotoCropChoiceIsExplicitAndCannotChangeDuringCapture() {
        var crop by mutableStateOf(PhotoCrop.ORIGINAL)
        var enabled by mutableStateOf(true)
        compose.setContent {PrivateGalleryTheme {CameraPhotoCropButton(crop,false,enabled){crop=it}}}
        compose.onNodeWithContentDescription("Saved photo crop").performClick()
        compose.onNodeWithText("Crop 1:1").assertExists()
        compose.onNodeWithContentDescription("Saved photo crop").performClick()
        compose.onNodeWithText("Crop 3:4").assertExists()
        compose.runOnIdle {enabled=false}
        compose.onNodeWithContentDescription("Saved photo crop").assertIsNotEnabled()
        compose.runOnIdle {assertEquals(PhotoCrop.STANDARD,crop)}
    }
    @Test fun modeStripSwipesWithoutCaptureAndDisablesChangesWhileBusy() {
        var video by mutableStateOf(false)
        var busy by mutableStateOf(false)
        var changes=0
        compose.setContent {PrivateGalleryTheme {
            CameraModeSelector(video,busy,{video=it;changes++},FilterChipDefaults.filterChipColors())
        }}
        compose.onNodeWithTag("camera-mode-strip").performTouchInput {swipeLeft()}
        compose.onNodeWithText("Video").assertIsSelected()
        compose.onNodeWithTag("camera-mode-strip").performTouchInput {swipeRight()}
        compose.onNodeWithText("Photo").assertIsSelected()
        compose.runOnIdle {busy=true}
        compose.onNodeWithTag("camera-mode-strip").performTouchInput {swipeLeft()}
        compose.onNodeWithText("Photo").assertIsSelected().assertIsNotEnabled()
        compose.runOnIdle {assertEquals(2,changes)}
    }
}
