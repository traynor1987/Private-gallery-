package uk.co.traynor.privategallery.ui

import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID
import uk.co.traynor.privategallery.core.vault.*

/** Real encrypted Primary persistence behind the production protected review surface. */
class PrivateAppScreenshot49Test {
 @get:Rule val compose=createComposeRule()
 private fun assertProtectedDialog() {
  androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.isRoot())
   .inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).check {view,failure ->
    if(failure!=null)throw failure
    val flags=(view.rootView.layoutParams as android.view.WindowManager.LayoutParams).flags
    assertTrue(flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0)
   }
 }
 @Test fun review_cancel_save_and_view_read_the_committed_primary_item() {
  val base=InstrumentationRegistry.getInstrumentation().targetContext
  val root=File(base.noBackupFilesDir,"screenshot-review-${UUID.randomUUID()}").apply { check(mkdirs()) }
  val context=object:ContextWrapper(base){override fun getFilesDir()=root}
  val key=ByteArray(32){49}
  val bitmap=Bitmap.createBitmap(12,8,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.BLUE)}
  val png=java.io.ByteArrayOutputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it);it.toByteArray()};bitmap.recycle()
  val repo=AndroidVaultRepository(context,key)
  val original=(VaultImportCoordinator(repo).acquire(VaultImportSource("ordinary.png","image/png",{png.inputStream()},sourceReference="content://synthetic/original")) as ImportResult.Imported).item
  var request by mutableStateOf<PrivateAppScreenshotRequest?>(null)
  var consumed=0;var reads=0;var receipt:String?=null;var live=true
  val sourceOpened = java.util.concurrent.atomic.AtomicBoolean(false)
  val sourceClosed = java.util.concurrent.atomic.AtomicBoolean(false)
  fun capture()=PrivateAppScreenshotRequest(
   VaultImportSource("browser-screenshot.png","image/png",{
    sourceOpened.set(true)
    object : java.io.ByteArrayInputStream(png) {
     override fun close() {
      super.close()
      sourceClosed.set(true)
     }
    }
   },vaultOnly=true,createDistinctCopy=true,onConsumed={consumed++}),
   "Primary Space",{live},
   {source,done ->done(runCatching {
    val item=(VaultImportCoordinator(repo).acquire(source) as ImportResult.Imported).item
    receipt=item.id;item.id
   })},
   {id ->reads++;assertEquals(receipt,id);repo.readForViewing(repo.items().single{it.id==id})})
  try {
   compose.setContent{PrivateGalleryTheme{request?.let{owned ->PrivateAppScreenshotReview(owned){if(request===owned)request=null}}}}
   compose.runOnIdle{request=capture()}
   // Cold Activity startup, dialog attachment and IO decoding advance on different clocks.
   compose.onNodeWithText("Review screenshot").assertIsDisplayed()
   assertProtectedDialog()
   val preview = compose.onNodeWithContentDescription("Protected screenshot preview")
   val invalidImage = compose.onNodeWithText("The captured image could not be validated. Cancel and try again.")
   try {
    compose.waitUntil(30_000) {
     preview.isDisplayed() || invalidImage.isDisplayed() || consumed != 0
    }
   } catch (timeout: androidx.compose.ui.test.ComposeTimeoutException) {
    val saveEnabled = compose.onAllNodes(hasText("Save screenshot") and isEnabled()).fetchSemanticsNodes().size
    throw AssertionError("Preview did not appear: source opened=${sourceOpened.get()}, stream closed=${sourceClosed.get()}, enabled save buttons=$saveEnabled, consumed=$consumed", timeout)
   }
   invalidImage.assertDoesNotExist()
   compose.runOnIdle { assertEquals(0, consumed) }
   preview.assertIsDisplayed()
   assertEquals(listOf(original.id),repo.items().map{it.id})
   compose.onNodeWithText("Cancel").performClick()
   compose.runOnIdle{assertEquals(1,consumed);assertEquals(listOf(original.id),repo.items().map{it.id});request=capture()}
   compose.waitUntil(5000){compose.onAllNodesWithText("Save screenshot").fetchSemanticsNodes().any{!it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled)}}
   compose.onNodeWithText("Save screenshot").performClick()
   compose.onNodeWithText("Screenshot saved").assertIsDisplayed()
   assertProtectedDialog()
   val item=repo.items().single{it.id!=original.id};assertEquals(receipt,item.id);assertTrue(item.vaultOnly);assertNull(item.sourceUri)
   assertEquals(VaultItemState.COMPLETE,item.state)
   compose.onNodeWithText("View Screenshot").performClick()
   compose.waitUntil(5000){compose.onAllNodesWithText("Saved screenshot").fetchSemanticsNodes().isNotEmpty()}
   compose.onNodeWithContentDescription("Protected screenshot preview").assertIsDisplayed()
   assertProtectedDialog()
   compose.runOnIdle{assertEquals(1,reads)}
   compose.onNodeWithText("Done").performClick()
   compose.runOnIdle{assertEquals(2,consumed);assertNull(request)}
   compose.onNodeWithText("Saved screenshot").assertDoesNotExist()
   compose.onNodeWithContentDescription("Protected screenshot preview").assertDoesNotExist()
   assertEquals(2,repo.items().size)
   compose.runOnIdle{request=capture()}
   compose.waitUntil(5000){compose.onAllNodesWithContentDescription("Protected screenshot preview").fetchSemanticsNodes().isNotEmpty()}
   // Replace a mounted review directly: old effects/disposal must not dismiss the new capture.
   lateinit var replacement:PrivateAppScreenshotRequest
   compose.runOnIdle{replacement=capture();request=replacement}
   compose.waitUntil(5000){consumed==3 && compose.onAllNodesWithContentDescription("Protected screenshot preview").fetchSemanticsNodes().isNotEmpty()}
   compose.runOnIdle{assertSame(replacement,request);assertEquals(1,reads)}
   compose.onNodeWithText("Review screenshot").assertIsDisplayed()
   assertProtectedDialog()
   compose.runOnIdle{live=false}
   compose.waitUntil(5000){compose.onAllNodesWithText("Review screenshot").fetchSemanticsNodes().isEmpty()}
   compose.runOnIdle{assertEquals(4,consumed);assertEquals(1,reads)}
   assertEquals("Revoked preview cannot publish another item",2,repo.items().size)
   val unchanged=repo.items().single{it.id==original.id}
   assertFalse(unchanged.vaultOnly);assertEquals(original.sourceUri,unchanged.sourceUri)
   assertArrayEquals(png,repo.readForViewing(unchanged))
  }finally{compose.runOnIdle{request=null};compose.waitForIdle();png.fill(0);key.fill(0);root.deleteRecursively()}
 }
 @Test fun retired_preview_draws_only_erased_pixels_in_pending_frame() {
  val preview = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
  val frame = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
  try {
   preview.eraseColor(android.graphics.Color.BLUE)
   val canvas = android.graphics.Canvas(frame)
   canvas.drawBitmap(preview, 0f, 0f, null)
   assertEquals(android.graphics.Color.BLUE, frame.getPixel(0, 0))
   clearScreenshotPreview(preview)
   frame.eraseColor(android.graphics.Color.TRANSPARENT)
   canvas.drawBitmap(preview, 0f, 0f, null)
   val pixels = IntArray(4)
   frame.getPixels(pixels, 0, 2, 0, 0, 2, 2)
   assertArrayEquals(IntArray(4), pixels)
  } finally {
   frame.recycle()
   preview.recycle()
  }
 }
 @Test fun disposing_while_saved_image_read_is_in_flight_wipes_late_bytes_without_reopening() {
  val bitmap=Bitmap.createBitmap(12,8,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.GREEN)}
  val png=java.io.ByteArrayOutputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it);it.toByteArray()};bitmap.recycle()
  val entered=java.util.concurrent.CountDownLatch(1)
  val release=java.util.concurrent.CountDownLatch(1)
  val returned=java.util.concurrent.CountDownLatch(1)
  val lateBytes=png.copyOf()
  var request by mutableStateOf<PrivateAppScreenshotRequest?>(null)
  var saves=0;var consumes=0;var reads=0
  val receipt="committed-receipt-49"
  try {
   compose.setContent{PrivateGalleryTheme{request?.let{owned ->PrivateAppScreenshotReview(owned){if(request===owned)request=null}}}}
   compose.runOnIdle {request=PrivateAppScreenshotRequest(
    VaultImportSource("screenshot.png","image/png",{png.inputStream()},vaultOnly=true,onConsumed={consumes++}),
    "Primary Space",{true},
    {source,done ->saves++;source.onConsumed();done(Result.success(receipt))},
    {id ->assertEquals(receipt,id);reads++;entered.countDown()
     check(release.await(10,java.util.concurrent.TimeUnit.SECONDS));returned.countDown();lateBytes})}
   compose.waitUntil(5000){compose.onAllNodesWithText("Save screenshot").fetchSemanticsNodes().any{!it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled)}}
   compose.onNodeWithText("Save screenshot").performClick()
   compose.onNodeWithText("View Screenshot").performClick()
   assertTrue("Committed read started",entered.await(5,java.util.concurrent.TimeUnit.SECONDS))
   assertProtectedDialog()
   compose.onNodeWithText("Done").performClick()
   compose.onNodeWithText("Screenshot saved").assertDoesNotExist()
   compose.onNodeWithContentDescription("Protected screenshot preview").assertDoesNotExist()
   compose.runOnIdle{assertNull(request);assertEquals(1,consumes)}
   release.countDown()
   assertTrue(returned.await(5,java.util.concurrent.TimeUnit.SECONDS))
   compose.waitUntil(5000){lateBytes.all{it==0.toByte()}}
   compose.onNodeWithText("Saved screenshot").assertDoesNotExist()
   compose.onNodeWithContentDescription("Protected screenshot preview").assertDoesNotExist()
   compose.runOnIdle{assertEquals(1,saves);assertEquals(1,reads);assertEquals(1,consumes);assertNull(request)}
  }finally{release.countDown();compose.runOnIdle{request=null};compose.waitForIdle();png.fill(0);lateBytes.fill(0)}
 }

}
