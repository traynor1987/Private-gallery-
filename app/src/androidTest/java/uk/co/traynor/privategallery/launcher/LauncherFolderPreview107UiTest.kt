package uk.co.traynor.privategallery.launcher

import android.os.Process
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.ui.BrowserViewportRule
import kotlin.math.abs
import kotlin.math.hypot

/** Proposed B07 regression against unchanged Build106 APIs; execute RED first. */
class LauncherFolderPreview107UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules = RuleChain.outerRule(BrowserViewportRule { method ->
        if (method.startsWith("inner")) 820 to 920 else 375 to 850
    }).around(compose)

    // Distinct fixture components ensure exact profile badges remain visible even
    // when PackageManager cannot supply artwork and LauncherAppIcon uses fallback.
    private val members = (1..4).map { index ->
        val packageName = "example.folderpreview$index"
        val serial = 424200L + index
        LauncherApp(
            component = checkNotNull(LauncherAppIdentity.forComponent("$packageName/.Main", serial)).key,
            packageName = packageName,
            label = "Courier $index",
            profile = LauncherProfile(Process.myUserHandle(), serial, "Synthetic profile", isClone = true),
        )
    }

    @Test fun coverFolderPreviewKeepsEveryBadgeWithinTheOuterMask() = checkMasks()

    @Test fun innerFolderPreviewKeepsEveryBadgeWithinTheOuterMask() = checkMasks()

    private fun checkMasks() {
        val folder = LauncherItem.Folder("Work", members.map(LauncherApp::component))
        val map = members.associateBy(LauncherApp::component)
        val shape = mutableStateOf(LauncherIconShape.CIRCLE)
        var opened = 0
        compose.setContent {
            Box(Modifier.width(96.dp)) {
                LauncherTile(
                    folder, LauncherAppearance(iconSize = LauncherIconSize.LARGE, iconShape = shape.value),
                    map, emptyMap(), { opened++ },
                    modifier = Modifier.testTag("folder-preview-fixture"),
                    showLabel = false,
                )
            }
        }
        for (mask in LauncherIconShape.entries) {
            compose.runOnIdle { shape.value = mask }
            val tile = compose.onNodeWithTag("folder-preview-fixture", useUnmergedTree = true)
                .assertIsDisplayed().fetchSemanticsNode()
            val center = tile.positionInRoot + Offset(tile.size.width / 2f, tile.size.height / 2f)
            // With the 96dp host, showLabel=false and LARGE, the unmodified
            // LauncherTile layout contract is a centred 68dp square.
            val half = with(compose.density) { 34.dp.toPx() }
            val tileSize = half * 2f
            val cornerRadius = when (mask) {
                LauncherIconShape.CIRCLE -> half
                LauncherIconShape.ROUNDED -> tileSize * .30f
                LauncherIconShape.SQUIRCLE -> tileSize * .41f
            }
            val innerHalf = half - cornerRadius
            for (app in members) {
                val badge = compose.onNodeWithTag("launcher-profile-badge-${app.component}", useUnmergedTree = true)
                    .assertIsDisplayed().fetchSemanticsNode()
                // Position and measured size (not clipped visible bounds) avoid
                // making a cropped icon pass by examining only the visible part.
                assertTrue("Badge cannot collapse: ${app.component}", badge.size.width > 0 && badge.size.height > 0)
                val topLeft = badge.positionInRoot
                for (x in listOf(topLeft.x, topLeft.x + badge.size.width)) {
                    for (y in listOf(topLeft.y, topLeft.y + badge.size.height)) {
                        val dx = (abs(x - center.x) - innerHalf).coerceAtLeast(0f)
                        val dy = (abs(y - center.y) - innerHalf).coerceAtLeast(0f)
                        // 1px covers independent Compose measurement rounding.
                        assertTrue("$mask cuts ${app.component} at ($x,$y)",
                            hypot(dx, dy) <= cornerRadius + 1f)
                    }
                }
            }
        }
        compose.onNodeWithTag("folder-preview-fixture").performClick()
        compose.runOnIdle {
            assertEquals(1, opened)
            assertEquals(members.map(LauncherApp::component), folder.apps)
        }
    }
}
