package uk.co.traynor.privategallery

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.core.vault.*
import uk.co.traynor.privategallery.ui.PrivateGalleryTheme

class CollectionDialogs1762Test {
 @get:Rule val compose = createComposeRule()

 private fun scrollToItem(index: Int) {
  // A collection lookup avoids formatting the lazy list's live children on the runner thread.
  val list = compose.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().single()
  compose.runOnIdle {
   val scroll = checkNotNull(list.config[SemanticsActions.ScrollToIndex].action)
   assertTrue("Scroll to item $index", scroll(index))
  }
 }

 @Test fun largeMediaListCanScrollAndSelectInDarkTheme() {
  val media=(0..320).map { VaultItem("id-$it","image/png","Photo $it",0,1,ByteArray(32),ByteArray(12),VaultItemState.COMPLETE) }
  var added:List<String>?=null
  compose.setContent { PrivateGalleryTheme(AppTheme.DARK) { ExistingVaultItemsDialog(media,{added=it},{}) } }
  compose.onNodeWithText("Add").assertIsNotEnabled()
  compose.onNodeWithText("Photo 0").assertIsDisplayed()
  scrollToItem(299)
  compose.onNodeWithText("Photo 299").assertIsDisplayed().performClick()
  val selectedPhoto = compose.onNodeWithText("✓ Photo 299")
  selectedPhoto.assertIsDisplayed()
  // Drag from the second visible row up by two row heights, across the first row.
  compose.onNodeWithText("Photo 300").performTouchInput { swipeUp(endY = -height.toFloat()) }
  selectedPhoto.assertIsNotDisplayed()
  scrollToItem(media.lastIndex)
  compose.onNodeWithText("Photo 320").assertIsDisplayed().performClick()
  scrollToItem(299)
  selectedPhoto.assertIsDisplayed()
  compose.onNodeWithText("Add").assertIsEnabled().performClick()
  compose.runOnIdle { assertEquals(listOf("id-299", "id-320"), added) }
 }
 @Test fun largeCollectionListCanChooseLastInLightTheme() {
  val collections=(0 until 300).map { VaultCollection("id-$it","Collection $it",0) }
  var selected:VaultCollection?=null
  compose.setContent { PrivateGalleryTheme(AppTheme.LIGHT) { CollectionPickerDialog(collections,{selected=it},{}) } }
  scrollToItem(collections.lastIndex)
  compose.onNodeWithText("Collection 299").assertIsDisplayed().performClick()
  compose.runOnIdle { assertEquals("id-299",selected?.id) }
 }
}
