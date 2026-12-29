package uk.co.traynor.privategallery.launcher

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

internal data class LauncherFolderTileVisual(
    val cornerFraction: Float,
    val background: Color,
    val border: Color?,
    val foreground: Color,
)

/** Shared by actual Home folder tiles and the live Theme Studio preview.
 * Full-tile sizing changes bounds, not the owner's chosen folder mask. */
@Suppress("UNUSED_PARAMETER")
internal fun launcherFolderTileVisual(
    appearance: LauncherAppearance,
    folder: LauncherFolderAppearance,
    fullTileIcon: Boolean = false,
): LauncherFolderTileVisual {
    val corner = when (folder.tileShape) {
        LauncherFolderTileShape.MATCH_HOME -> when (appearance.iconShape) {
            LauncherIconShape.ROUNDED -> .30f
            LauncherIconShape.CIRCLE -> .50f
            LauncherIconShape.SQUIRCLE -> .41f
        }
        LauncherFolderTileShape.ROUNDED -> .30f
        LauncherFolderTileShape.CIRCLE -> .50f
        LauncherFolderTileShape.SQUIRCLE -> .41f
    }
    val base = folder.tileColor?.let { Color(it or 0xff000000.toInt()) } ?: launcherAccent(appearance)
    val background = when (folder.tileFinish) {
        LauncherFolderTileFinish.MATCH_THEME ->
            if (folder.tileColor == null && appearance.christmasPalette != LauncherChristmasPalette.OFF) ChristmasFrost
            else base.copy(alpha = .29f)
        LauncherFolderTileFinish.GLASS -> base.copy(alpha = .20f)
        LauncherFolderTileFinish.SOLID -> base.copy(alpha = 1f)
    }
    return LauncherFolderTileVisual(corner, background,
        if (folder.tileFinish == LauncherFolderTileFinish.GLASS) Color.White.copy(alpha = .26f) else null,
        if (folder.tileFinish == LauncherFolderTileFinish.SOLID && background.luminance() > .179f) Color.Black else Color.White)
}
