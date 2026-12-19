package uk.co.traynor.privategallery.home2

import androidx.compose.foundation.lazy.grid.LazyGridState
import uk.co.traynor.privategallery.core.home2.NovaCoreApp

internal val coreWorkspaceParents = setOf(
    "store", "search", "recents", "hidden-overview", "hidden-search", "workspace-apps", "workspace-search",
)

/** UI state owned by the live authenticated workspace, outside its foreground-only composition. */
internal class PrivateCoreNavigation {
    var recentRoute: String? = null
        private set
    var parentRoute: String = "home"
        private set
    var parentDrawer: Boolean = false
        private set
    val libraryScroll = LazyGridState()
    val recordSearch = SpaceSearchNavigation()
    var calendar = NovaCalendarNavigation()
    var tasks = NovaTaskNavigation()

    fun record(route: String, parent: String, drawer: Boolean) {
        recentRoute = route.takeIf { candidate -> NovaCoreApp.entries.any { it.route == candidate } }
        parentRoute = parent.takeIf { recentRoute != null && it in coreWorkspaceParents } ?: "home"
        parentDrawer = recentRoute != null && parentRoute == "home" && drawer
    }

    fun clear() {
        record("home", "home", false)
        recordSearch.query = ""
        calendar = NovaCalendarNavigation()
        tasks = NovaTaskNavigation()
    }
}
