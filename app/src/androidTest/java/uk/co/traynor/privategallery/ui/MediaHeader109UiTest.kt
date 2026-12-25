package uk.co.traynor.privategallery.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MediaHeader109UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun deviceGalleryCountSharesCompactToolbarWithoutLosingActions() {
        var opened = 0
        compose.setContent {
            Box(Modifier.width(320.dp)) {
                MediaHeader("Gallery", "120 loaded · On this device", onMenu = { opened++ },
                    onAdd = {}, showTitle = false)
            }
        }
        compose.onNodeWithTag("media-header-compact").assertIsDisplayed()
        compose.onNodeWithText("120 loaded · On this device").assertIsDisplayed()
        compose.onNodeWithContentDescription("Gallery menu").performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Test fun narrowVaultRetainsAllActionsAndUsesWrappedHeader() {
        compose.setContent {
            Box(Modifier.width(240.dp)) {
                MediaHeader("Vault", "0 photos · 0 videos", onAdd = {}, onLock = {},
                    onMenu = {}, onGenerate = {}, onSearch = {}, showTitle = false)
            }
        }
        compose.onNodeWithTag("media-header-wrapped").assertIsDisplayed()
        compose.onNodeWithText("0 photos · 0 videos").assertIsDisplayed()
        listOf("Add media", "Lock Vault", "Vault menu", "Create image", "Search vault").forEach {
            compose.onNodeWithContentDescription(it).assertIsDisplayed()
        }
    }
}
