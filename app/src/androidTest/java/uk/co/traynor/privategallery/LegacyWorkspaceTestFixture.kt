package uk.co.traynor.privategallery

import android.content.Context
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.home2.PrivateWorkspaceLayout
import uk.co.traynor.privategallery.home2.PrivateWorkspacePreference

/** Retained legacy-navigation contracts explicitly select the supported legacy layout.
 * Does not change the production default or grant any additional Space authority.
 */
internal fun selectLegacyWorkspaceForTest(context: Context, access: EvidenceAccess) {
    SpaceContext(context, access).use { space ->
        val preference = PrivateWorkspacePreference(space)
        check(preference.save(preference.read().copy(layout = PrivateWorkspaceLayout.LEGACY)))
        check(preference.read().layout == PrivateWorkspaceLayout.LEGACY)
    }
}
