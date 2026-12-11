package uk.co.traynor.privategallery.novaos2.working

import android.content.pm.PackageManager
import java.util.HexFormat
import uk.co.traynor.privategallery.launcher.LauncherWidget

private const val TRACKER_NAMESPACE = "site.chatgpt.traynor1987.dominosshifttracker"
internal const val SHIFT_TRACKER_PACKAGE = "$TRACKER_NAMESPACE.stable"
private const val MEDIUM = "$SHIFT_TRACKER_PACKAGE/$TRACKER_NAMESPACE.MediumShiftWidget"
private const val LARGE = "$SHIFT_TRACKER_PACKAGE/$TRACKER_NAMESPACE.LargeShiftWidget"
private val trackerCertificate = HexFormat.of().parseHex(
    "fdfd0db43b2d1ef9a7516aad5c78f62a16c1f6ae048eccb8c7024f3ceda5d4e1"
)

internal fun PackageManager.trustsShiftTracker() = runCatching {
    hasSigningCertificate(SHIFT_TRACKER_PACKAGE, trackerCertificate, PackageManager.CERT_INPUT_SHA256)
}.getOrDefault(false)

/** Resolves an already bound widget only when the shift tools are available. */
internal fun WorkingState.trackerSummaryWidget(widgets: List<LauncherWidget>, wide: Boolean): LauncherWidget? =
    if (!canUseShiftTools) null else widgets.filter { it.provider == MEDIUM || it.provider == LARGE }
        .minWithOrNull(compareBy<LauncherWidget> { it.wide != wide }.thenBy { it.provider != MEDIUM }.thenBy { it.id })
