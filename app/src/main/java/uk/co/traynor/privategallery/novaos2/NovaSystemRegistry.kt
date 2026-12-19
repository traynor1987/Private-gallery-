package uk.co.traynor.privategallery.novaos2

/** Feature branches add their own entry. Only compiled and registered pages appear in Home. */
internal val novaSystemFeatures: List<NovaSystemFeature> = buildList {
    add(NovaSystemFeature(NovaSystemId.DISCOVER, "Discover NovaOS", "What’s New, roadmap, tutorials, version history and Test Centre.") { NovaDiscover(it) })

    add(NovaSystemFeature(NovaSystemId.THEMES, "Themes Studio", "Preview and save Home appearance for both displays.") { NovaThemesStudio(it) })

    add(NovaSystemFeature(NovaSystemId.WORKING, "Working Mode", "Track shifts and open the driving dashboard.") { NovaWorkingMode(it) })

    add(NovaSystemFeature(NovaSystemId.CONTROL, "Control Centre", "Device controls and safe notification status.") { NovaControlCentre(it) })

    add(NovaSystemFeature(NovaSystemId.NOTIFICATIONS, "Notification Centre", "Android alerts, What’s Up and Guardian protection.") { NovaNotificationCentre(it) })

    add(NovaSystemFeature(NovaSystemId.LOCK, "Lock Screen Studio", "Preview styles and choose a supported lock wallpaper.") { NovaLockScreenStudio(it) })

    add(NovaSystemFeature(NovaSystemId.DESKTOP, "Desktop Mode", "Arrange app shortcuts and workspace panels.") { NovaDesktopMode(it) })

    add(NovaSystemFeature(NovaSystemId.HEALTH, "Nova Health & Mind", "Private check-ins, health records, reflections and Health Connect.") { NovaHealthMind(it) })

    add(NovaSystemFeature(NovaSystemId.PRIVACY, "Privacy Dashboard", "Permissions, protection and cloud-consent status.") { NovaPrivacyDashboard(it) })
    add(NovaSystemFeature(NovaSystemId.ACCESS, "Permissions & Access", "Review Android grants and the controls for NovaOS integrations.") { NovaPrivacyDashboard(it, permissionsOnly = true) })

    add(NovaSystemFeature(NovaSystemId.UTILITIES, "Nova Utilities", "Open Nova apps, contacts, sharing, usage and updates.") { NovaUtilities(it) })
}
