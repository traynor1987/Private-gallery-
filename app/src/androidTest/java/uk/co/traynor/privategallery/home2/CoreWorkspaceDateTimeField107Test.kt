package uk.co.traynor.privategallery.home2

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso.pressBack
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CoreWorkspaceDateTimeField107Test {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun monthSelectionClampsLeapDayWithoutChangingEditorUntilConfirmed() {
        val value = mutableStateOf("2024-01-31")
        var changes = 0
        compose.setContent {
            Column(Modifier.width(240.dp)) {
                CoreWorkspaceDateField(value.value, "Date", true, { value.value = it; changes++ })
            }
        }
        compose.onNodeWithContentDescription("Choose date").performClick()
        compose.onNodeWithContentDescription("Increase month").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("2024-01-31", value.value); assertEquals(0, changes) }
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals("2024-01-31", value.value); assertEquals(0, changes) }
        compose.onNodeWithContentDescription("Choose date").performClick()
        compose.onNodeWithContentDescription("Increase month").performScrollTo().performClick()
        compose.onNodeWithText("Use date").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("2024-02-29", value.value); assertEquals(1, changes) }
    }

    @Test fun clockSelectionNeedsNoTypingAndCancelIsNonMutating() {
        val date = mutableStateOf("2026-12-19")
        val time = mutableStateOf("23:59")
        var changes = 0
        compose.setContent {
            Column(Modifier.width(240.dp)) {
                CoreWorkspaceDateField(date.value, "Date", true, { date.value = it })
                CoreWorkspaceTimeField(time.value, "Start time (HH:MM)", true, { time.value = it; changes++ })
            }
        }
        compose.onNodeWithContentDescription("Choose time").performClick()
        compose.onNodeWithContentDescription("Increase minute").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("23:59", time.value); assertEquals(0, changes) }
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithContentDescription("Choose time").performClick()
        compose.onNodeWithContentDescription("Increase minute").performScrollTo().performClick()
        compose.onNodeWithText("Use time").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals("00:00", time.value)
            assertEquals("2026-12-19", date.value)
            assertEquals(1, changes)
        }
    }

    @Test fun manualInputAndSystemBackPreserveExistingDraft() {
        val value = mutableStateOf("")
        compose.setContent {
            Column(Modifier.width(240.dp)) {
                CoreWorkspaceDateField(value.value, "Date", true, { value.value = it })
            }
        }
        compose.onNodeWithText("Date (YYYY-MM-DD)").performTextInput("2026-12-19")
        compose.onNodeWithContentDescription("Choose date").performClick()
        compose.onNodeWithContentDescription("Increase day").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("2026-12-19", value.value) }
        pressBack()
        compose.waitForIdle()
        compose.onNodeWithText("Use date").assertDoesNotExist()
        compose.runOnIdle { assertEquals("2026-12-19", value.value) }
    }

    @Test fun disabledEditorCannotOpenPicker() {
        compose.setContent {
            Column(Modifier.width(240.dp)) {
                CoreWorkspaceDateField("", "Date", false, { error("Disabled") })
                CoreWorkspaceTimeField("", "Reminder time (HH:MM)", false, { error("Disabled") })
            }
        }
        compose.onNodeWithContentDescription("Choose date").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Choose time").assertIsNotEnabled()
    }
}
