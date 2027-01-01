package uk.co.traynor.privategallery.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.ui.AppTheme

class SettingsPolish1761Test {
 @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
 private fun settings(hidden:Boolean=false){compose.setContent {PrivateGalleryTheme {SettingsFixture(AppTheme.DARK,allowSecretPin=true,onTimeout={},initialDiscovered=true,initialHidden=hidden,storagePanel={androidx.compose.material3.TextButton(onClick={}){androidx.compose.material3.Text("Storage")}})}}}
 @Test fun decoyAboutRestoresGenuineVersionOnlyAfterAuthenticatedReveal() {
  settings(true)
  compose.onNodeWithText("0.0.1 · Build 4").assertExists()
  compose.onNodeWithText("Gallery & Vault").performClick()
  compose.onNodeWithText("Storage").assertDoesNotExist()
  compose.onNodeWithContentDescription("Back to Settings").performClick()
  compose.onNodeWithText("Updates & About").performScrollTo().performClick()
  compose.onNodeWithText("0.0.1 · Build 4").assertExists()
  compose.onNodeWithText("NovaOS 0.0.1").performScrollTo().assertIsDisplayed()
  compose.onNodeWithText("Basic gallery functionality. More features coming soon.").assertExists()
  compose.onNodeWithText("NovaOS ${BuildConfig.VERSION_NAME}").assertDoesNotExist()
  compose.onNodeWithText("System components",ignoreCase=true).assertDoesNotExist()
  compose.onNodeWithText("NovaOS Core").assertDoesNotExist()
  val info=compose.activity.packageManager.getPackageInfo(compose.activity.packageName,0)
  assertEquals(BuildConfig.VERSION_NAME,info.versionName);assertEquals(BuildConfig.VERSION_CODE.toLong(),info.longVersionCode)
  compose.onNodeWithContentDescription("Back to Settings").performClick()
  compose.onNodeWithText("Privacy & Security").performClick()
  compose.onNodeWithText("Secret").performScrollTo().performClick();compose.onNodeWithText("Confirm").performClick()
  compose.onNodeWithTag("privacy-hide-content").performScrollTo().performClick()
  compose.onNodeWithText("Confirm owner identity").assertIsDisplayed();compose.onNodeWithText("Confirm").performClick()
  compose.onNodeWithContentDescription("Back to Security").performClick();compose.onNodeWithContentDescription("Back to Settings").performClick()
  compose.onNodeWithText("${BuildConfig.VERSION_NAME} · Build ${BuildConfig.VERSION_CODE}").assertExists()
  compose.onNodeWithText("Updates & About").performScrollTo().performClick();compose.onNodeWithText("NovaOS ${BuildConfig.VERSION_NAME}").performScrollTo().assertIsDisplayed()
 }
 /** Constrained-layout checks are not hardware Fold acceptance. */
 private fun systemInfoHub(width:Int) {
  var checks=0
  compose.setContent {
   PrivateGalleryTheme {
    Box(Modifier.width(width.dp).testTag("about-width-fixture-$width")) {
     SettingsFixture(AppTheme.DARK,onCheckForUpdates={checks++},onTimeout={})
    }
   }
  }
  val viewport=compose.onNodeWithTag("about-width-fixture-$width")
  val actualDp=viewport.fetchSemanticsNode().boundsInRoot.width / compose.activity.resources.displayMetrics.density
  assertTrue("Synthetic viewport must really fit the requested width", kotlin.math.abs(actualDp-width) <= 2f)
  fun capture(kind:String) {
   val output=androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
   val folder=java.io.File(output,"nova115-updates-about").apply {check(isDirectory || mkdirs())}
   val bitmap=viewport.captureToImage().asAndroidBitmap()
   java.io.File(folder,"about-$width-$kind.png").outputStream().use {check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
  }
  compose.onNodeWithTag("nova-premium-settings-hub").assertExists()
  compose.onNodeWithText("Nova Companion").assertExists()
  compose.onNodeWithText("Privacy & Security").assertExists()
  compose.onNodeWithText("Home & Display").assertExists()
  compose.onNodeWithText("Notifications").assertExists()
  capture("settings")
  compose.onNodeWithTag("space-settings-search").performTextInput("wireguard")
  compose.onNodeWithText("VPN").assertExists()
  compose.onNodeWithText("Nova Companion").assertDoesNotExist()
  compose.onNodeWithContentDescription("Clear search").performClick()
  compose.onNodeWithText("Updates & About").performScrollTo().performClick()
  capture("hub")
  val installed=compose.onNodeWithTag("settings-installed-version").performScrollTo().assertIsDisplayed().assertHasClickAction()
  val version=compose.onNodeWithTag("settings-about-version").performScrollTo().assertIsDisplayed().assertHasClickAction()
  val a=installed.fetchSemanticsNode().boundsInRoot
  val b=version.fetchSemanticsNode().boundsInRoot
  assertTrue(a.right<=b.left || b.right<=a.left || a.bottom<=b.top || b.bottom<=a.top)
  compose.onNodeWithText("Check for updates").performScrollTo().performClick()
  compose.runOnIdle {assertEquals(1,checks)}
  compose.onNodeWithText("System components",ignoreCase=true).performScrollTo().assertIsDisplayed()
  compose.onAllNodesWithText("Hidden Space",substring=true,ignoreCase=true).assertCountEquals(0)
  compose.onAllNodesWithContentDescription("Hidden Space",substring=true,ignoreCase=true).assertCountEquals(0)
  repeat(5){compose.onNodeWithTag("settings-installed-version").performScrollTo().performClick()}
  compose.onNodeWithText("NovaOS Core").performScrollTo().performClick()
  compose.onNodeWithText("NovaOS Core").assertIsDisplayed()
  capture("component")
  compose.onNodeWithTag("settings-installed-version").assertDoesNotExist()
  compose.onNodeWithTag("settings-about-version").assertDoesNotExist()
  compose.runOnIdle {compose.activity.onBackPressedDispatcher.onBackPressed()}
  compose.onNodeWithTag("settings-about-version").performScrollTo().performClick()
  repeat(4){compose.onNodeWithTag("settings-installed-version").performScrollTo().performClick()}
  compose.onNode(isDialog()).assertDoesNotExist()
  compose.onNodeWithText("Protected settings unlocked").assertDoesNotExist()
  compose.onNodeWithText("Licences & legal").performScrollTo().performClick()
  compose.onNode(isDialog()).assertExists()
  compose.onNode(hasText("Third-party licences") and hasAnyAncestor(isDialog())).assertIsDisplayed()
  compose.onNode(hasText("Close") and hasAnyAncestor(isDialog())).performClick()
  compose.onNode(isDialog()).assertDoesNotExist()
  compose.onNodeWithTag("settings-installed-version").performScrollTo().assertIsDisplayed()
 }
 @Test fun compactHubKeepsSeparateVersionTargetsAndResetsOnComponentNavigation() = systemInfoHub(320)
 @Test fun wideHubKeepsSeparateVersionTargetsAndResetsOnComponentNavigation() = systemInfoHub(700)

 @Test fun panicConfigurationIsAbsentFromSecretWhileHideContentAccessRemains() {
  settings()
  compose.onNodeWithText("Privacy & Security").performClick()
  compose.onAllNodesWithText("Enable Panic Exit").assertCountEquals(1)
  compose.onNodeWithTag("privacy-allow-screenshots").performScrollTo().assertExists()
  compose.onNodeWithText("Secret").performScrollTo().performClick();compose.onNodeWithText("Confirm").performClick()
  compose.onNodeWithTag("privacy-hide-content").assertExists()
  compose.onNodeWithText("Enable Panic Exit").assertDoesNotExist()
  compose.onNodeWithTag("privacy-allow-screenshots").assertDoesNotExist()
  compose.onNodeWithText("Hide Secret settings again").performScrollTo().assertExists()
 }
 @Test fun primaryScreenshotEnableStillRequiresFreshAuthenticationInSecurity() {
  settings()
  compose.onNodeWithText("Privacy & Security").performClick()
  val screenshots = compose.onNodeWithTag("privacy-allow-screenshots").performScrollTo().assertIsOff()
  screenshots.performClick()
  compose.onNodeWithText("Confirm owner identity").assertIsDisplayed()
  compose.onNodeWithText("Allow capture across NovaOS?", substring = true).assertIsDisplayed()
  compose.onNodeWithText("Cancel").performClick()
  screenshots.assertIsOff().performClick()
  compose.onNodeWithText("Confirm").performClick()
  screenshots.assertIsOn().performClick()
  compose.onNodeWithText("Confirm owner identity").assertIsDisplayed()
  compose.onNodeWithText("Turn off screenshots across NovaOS?").assertIsDisplayed()
  compose.onNodeWithText("Cancel").performClick()
  screenshots.assertIsOn().performClick()
  compose.onNodeWithText("Confirm").performClick()
  screenshots.assertIsOff()
 }
}
