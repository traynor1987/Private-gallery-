package uk.co.traynor.privategallery.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CameraFlash107UiTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun visibleTorchReportsActualStateDuringPendingAndDisablesUnknownOrBusy() {
        val actual=mutableStateOf(false)
        val known=mutableStateOf(true)
        val pending=mutableStateOf(false)
        val busy=mutableStateOf(false)
        var requests=0
        compose.setContent {
            CameraVisibleFlashButton(video=true,flash=actual.value,known=known.value,pending=pending.value,
                enabled=!busy.value,onToggle={requests++;pending.value=true})
        }
        val control=compose.onNodeWithContentDescription("Video torch")
        assertEquals("Off",control.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        control.performClick().assertIsNotEnabled()
        assertEquals("Changing · reported Off",control.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        compose.runOnIdle { assertEquals(1,requests);actual.value=true;pending.value=false }
        assertEquals("On",control.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        compose.runOnIdle { busy.value=true }
        control.assertIsNotEnabled()
        compose.runOnIdle { busy.value=false;known.value=false }
        control.assertIsNotEnabled()
        assertEquals("Unavailable",control.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
    }

    @Test fun photoFlashIsDescribedAsSettingRatherThanConfirmedLight() {
        compose.setContent {
            CameraVisibleFlashButton(video=false,flash=true,known=true,pending=false,enabled=true,onToggle={})
        }
        val control=compose.onNodeWithContentDescription("Photo flash")
        assertEquals("Flash setting: On",control.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        compose.onNodeWithContentDescription("Video torch").assertDoesNotExist()
    }
}
