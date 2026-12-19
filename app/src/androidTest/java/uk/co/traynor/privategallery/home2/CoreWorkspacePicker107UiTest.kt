package uk.co.traynor.privategallery.home2

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CoreWorkspacePicker107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun calendarSelectionAndCancelAreExplicit() {
        val date = mutableStateOf("2026-12-19")
        compose.setContent { CoreWorkspaceDateField(date.value, "Due date", true, { date.value = it }) }
        compose.onNodeWithTag("workspace-date-open").performClick()
        compose.onNodeWithTag("workspace-date-day-2026-12-20").assertIsDisplayed().performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals("2026-12-19", date.value) }
        compose.onNodeWithTag("workspace-date-open").performClick()
        compose.onNodeWithTag("workspace-date-next").performClick()
        compose.onNodeWithTag("workspace-date-day-2027-01-01").assertIsDisplayed().performClick()
        compose.onNodeWithTag("workspace-date-confirm").performClick()
        compose.runOnIdle { assertEquals("2027-01-01", date.value) }
    }

    @Test fun timeSelectionIsExplicitAndRevocationClosesDialog() {
        val time = mutableStateOf("08:00")
        val enabled = mutableStateOf(true)
        compose.setContent { Column { CoreWorkspaceTimeField(time.value, "Reminder time", enabled.value, { time.value = it }) } }
        compose.onNodeWithTag("workspace-time-open").performClick()
        compose.onNodeWithTag("workspace-time-hours").performClick()
        compose.onNodeWithTag("workspace-time-hour-3").performScrollTo().performClick()
        compose.onNodeWithTag("workspace-time-minutes").performClick()
        compose.onNodeWithTag("workspace-time-minute-5").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("08:00", time.value) }
        compose.onNodeWithTag("workspace-time-confirm").performClick()
        compose.runOnIdle { assertEquals("03:05", time.value) }
        compose.onNodeWithTag("workspace-time-open").performClick()
        compose.runOnIdle { enabled.value = false }
        compose.onNodeWithTag("workspace-time-confirm").assertDoesNotExist()
        compose.runOnIdle { enabled.value = true; assertEquals("03:05", time.value) }
        compose.onNodeWithTag("workspace-time-confirm").assertDoesNotExist()
    }
}
