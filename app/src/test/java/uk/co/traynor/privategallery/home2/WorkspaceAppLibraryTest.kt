package uk.co.traynor.privategallery.home2

import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.home2.NovaCoreApp

class WorkspaceAppLibraryTest {
    private val web = LaunchApp("web:fixture", "Private research", "website",
        StoreEntry("web:fixture", "Private research", "https://example.com/", "Example", "Research", "Synthetic fixture"))
    private val legacy = builtinApps + NovaCoreApp.entries.map { LaunchApp(it.route, it.label, it.symbol) }
    private val profile = Profile(folders = listOf(AppFolder("folder:research", "Reading", listOf(web.id, "nova-calculator"))),
        dock = listOf(web.id, "photos"), drawerOrder = listOf("nova-calculator"))

    @Test fun primaryIncludesEveryLegacyAppConceptAndSavedShortcut() {
        val library = workspaceLibraryItems(legacy + web + LaunchApp("hidden-tor", "Tor Browser", "browser"),
            profile, hidden = false, hiddenNetworking = false)
        assertEquals((legacy + web).map { it.id }.toSet(), library.filter { it.app != null }.map { it.route }.toSet())
        assertEquals(visualModules.map { "workspace-concept:${it.id}" }.toSet(),
            library.filter { it.badge == "Concept" }.map { it.route }.toSet())
        assertEquals("Beta", library.single { it.route == "chat" }.badge)
        assertTrue(library.single { it.route == "folder:research" }.matches("calculator reading"))
        assertTrue(library.any { it.route == web.id && it.group == WorkspaceAppGroup.SHORTCUTS })
        assertTrue(library.any { it.route == web.id && it.group == WorkspaceAppGroup.WEB && it.matches("Research") })
        assertTrue(library.none { it.route == "workspace-primary-gallery" || it.route == "workspace-favourite-settings" })
    }

    @Test fun hiddenKeepsPermittedRoutesWithoutPrimaryWebMetadataOrLabs() {
        val hiddenInventory = legacy + web + LaunchApp("hidden-tor", "Tor Browser", "browser")
        val library = workspaceLibraryItems(hiddenInventory, profile, hidden = true, hiddenNetworking = true)
        assertEquals((hiddenInventory.map { it.id }.toSet() - setOf("chat", "store", web.id)),
            library.filter { it.app != null }.map { it.route }.toSet())
        assertTrue(library.none { it.group == WorkspaceAppGroup.LABS || it.matches("private research") })
        assertTrue(library.any { it.route == "workspace-primary-gallery" })
        assertTrue(library.any { it.route == "workspace-favourite-settings" })
        assertTrue(library.any { it.route == "private-apps" && it.enabled })
        assertTrue(library.any { it.route == "hidden-tor" && it.badge == "Beta" })
        val isolatedEdition = workspaceLibraryItems(hiddenInventory, profile, hidden = true, hiddenNetworking = false)
        assertEquals(setOf("private-apps", "browser-v1", "hidden-tor"), isolatedEdition.filterNot { it.enabled }.map { it.route }.toSet())
        assertTrue(isolatedEdition.single { it.route == "folder:research" }.matches("calculator"))
    }
}
