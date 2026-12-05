package uk.co.traynor.privategallery.novaos2

/** Feature branches add their own entry. Only compiled and registered pages appear in Home. */
internal val novaSystemFeatures: List<NovaSystemFeature> = buildList {
    add(NovaSystemFeature(NovaSystemId.THEMES, "Themes Studio", "Preview and save Home appearance for both displays.") { NovaThemesStudio(it) })

    add(NovaSystemFeature(NovaSystemId.WORKING, "Working Mode", "Start a shift or open the driving dashboard.") { NovaWorkingMode(it) })

    add(NovaSystemFeature(NovaSystemId.CONTROL, "Control Centre", "Device controls and safe notification status.") { NovaControlCentre(it) })

    // LOCK

    add(NovaSystemFeature(NovaSystemId.DESKTOP, "Nova Desktop", "Open a workspace with resizable Nova panels.") { NovaDesktopMode(it) })

    // HEALTH

    // PRIVACY

    // UTILITIES
}
