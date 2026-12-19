package uk.co.traynor.privategallery.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CameraCapability107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun visibleZoomShowsReportedValueAndDoesNotInventAlternates() {
        val actual = mutableStateOf<Float?>(1f)
        val requested = mutableStateOf<Float?>(null)
        val available = mutableStateOf(true)
        compose.setContent {
            Column(Modifier.width(240.dp)) {
                CameraCaptureControls(video=false,front=false,audio=false,bound=true,busy=false,
                    saving=false,recording=false,flash=false,hasFlash=false,zoom=0f,
                    status="Ready",elapsed=0,onVideoChange={},onSwitchCamera={error("Unavailable lens")},
                    onCapture={},onFlash={},onZoom={},zoomPresets=listOf(1f,2f),
                    onZoomRatio={requested.value=it},actualZoomRatio=actual.value,
                    zoomEnabled=available.value,cameraSwitchEnabled=false)
            }
        }
        compose.onNodeWithContentDescription("Switch camera").assertIsNotEnabled()
        compose.onNodeWithText("2.0×").performClick()
        compose.runOnIdle {
            assertEquals(2f,requested.value ?: -1f,0.001f)
            assertEquals(1f,actual.value ?: -1f,0.001f)
        }
        compose.runOnIdle { actual.value=2f }
        compose.onNodeWithText("Zoom "+String.format(java.util.Locale.getDefault(),"%.1f×",2f)).assertExists()
        compose.runOnIdle { available.value=false;actual.value=null }
        compose.onNodeWithText("2.0×").assertDoesNotExist()
        compose.onNodeWithContentDescription("Zoom").assertDoesNotExist()
    }
    @Test fun visibleContinuousZoomReportsActualPositionAndDisablesDuringCapture() {
        val actualLinear=mutableStateOf(.25f)
        val actualRatio=mutableStateOf(1f)
        val requested=mutableStateOf<Float?>(null)
        val busy=mutableStateOf(false)
        val available=mutableStateOf(true)
        compose.setContent {
            Column(Modifier.width(240.dp)) {
                CameraCaptureControls(video=false,front=false,audio=false,bound=true,busy=busy.value,
                    saving=busy.value,recording=false,flash=false,hasFlash=false,zoom=actualLinear.value,
                    status="Ready",elapsed=0,onVideoChange={},onSwitchCamera={},onCapture={},onFlash={},
                    onZoom={requested.value=it},zoomPresets=emptyList(),actualZoomRatio=actualRatio.value,
                    zoomEnabled=available.value)
            }
        }
        val slider=compose.onNodeWithContentDescription("Zoom")
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(.8f) }
        compose.runOnIdle {
            assertEquals(.8f,requested.value ?: -1f,.001f)
            assertEquals(.25f,actualLinear.value,.001f)
        }
        assertEquals(.25f,slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current,.001f)
        compose.runOnIdle { actualLinear.value=.8f;actualRatio.value=2f }
        assertEquals(.8f,slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current,.001f)
        compose.runOnIdle { busy.value=true }
        slider.assertIsNotEnabled()
        compose.runOnIdle { available.value=false }
        slider.assertDoesNotExist()
    }
}
