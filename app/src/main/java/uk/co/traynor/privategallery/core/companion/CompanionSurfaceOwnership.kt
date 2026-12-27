package uk.co.traynor.privategallery.core.companion

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-process window arbitration. Both hosts call on the main thread.
 * Foreground permission/session checks are still mandatory for a service window. */
internal object CompanionSurfaceOwnership : CompanionSurfaceArbiter()

internal open class CompanionSurfaceArbiter {
    @Volatile private var homeOwner: Any? = null
    private var outsideOwner: Any? = null
    private var closeOutside: (() -> Unit)? = null
    private val visible = MutableStateFlow(false)
    val outsideVisible = visible.asStateFlow()

    fun setHomeResumed(owner: Any, resumed: Boolean) {
        if (resumed) {
            homeOwner = owner
            // Remove the foreign overlay synchronously before the Home host can draw.
            closeOutside?.invoke()
        } else if (homeOwner === owner) {
            homeOwner = null
        }
    }

    fun bindOutside(owner: Any, close: () -> Unit) {
        if (outsideOwner !== owner) closeOutside?.invoke()
        outsideOwner = owner
        closeOutside = close
    }

    fun unbindOutside(owner: Any) {
        if (outsideOwner !== owner) return
        closeOutside?.invoke()
        outsideOwner = null
        closeOutside = null
        visible.value = false
    }

    fun canShowOutside() = homeOwner == null

    fun outsideWindow(owner: Any, showing: Boolean) {
        if (outsideOwner === owner && (!showing || canShowOutside())) visible.value = showing
    }
}
