package uk.co.traynor.privategallery.launcher

import android.content.pm.ApplicationInfo
import java.text.Collator

internal enum class LauncherCategory(val label: String) {
    SUGGESTIONS("Suggestions"),
    RECENTLY_ADDED("Recently Added"),
    RECENTLY_USED("Recently Used"),
    NOVA_OS("NovaOS Apps"),
    SOCIAL("Social"),
    PRODUCTIVITY("Productivity"),
    ENTERTAINMENT("Entertainment"),
    GAMES("Games"),
    UTILITIES("Utilities"),
    CREATIVITY("Creativity"),
    FINANCE("Finance"),
    SHOPPING("Shopping"),
    HEALTH_FITNESS("Health & Fitness"),
    OTHER("Other");

    val isAssignable: Boolean
        get() = this != SUGGESTIONS && this != RECENTLY_ADDED && this != RECENTLY_USED
}

internal data class LauncherLibraryGroup(val category: LauncherCategory, val apps: List<LauncherApp>)

internal fun launcherLibraryVisibleGroups(
    groups: List<LauncherLibraryGroup>,
    pinnedCategories: Set<LauncherCategory>,
    pinnedApps: List<LauncherApp>,
): List<LauncherLibraryGroup> = groups.mapNotNull { group ->
    val members = if (group.category == LauncherCategory.RECENTLY_USED && pinnedApps.isNotEmpty()) {
        (pinnedApps + group.apps).distinctBy(LauncherApp::component)
    } else group.apps
    if (members.isNotEmpty() || group.category in pinnedCategories) group.copy(apps = members) else null
}

private const val RECENT_INSTALL_AGE = 14 * 86_400_000L

/** Each history group can only use entries from its explicitly visible catalogue. */
internal fun launcherLibraryGroups(
    apps: List<LauncherApp>,
    suggestedApps: List<LauncherApp> = emptyList(),
    recentlyUsed: List<LauncherApp> = emptyList(),
    nowMillis: Long = System.currentTimeMillis(),
    categoryOverrides: Map<String, LauncherCategory> = emptyMap(),
    launchCounts: Map<String, Int> = emptyMap(),
    suggestionCatalog: List<LauncherApp> = apps,
    recentCatalog: List<LauncherApp> = apps,
): List<LauncherLibraryGroup> {
    val byComponent = apps.associateBy(LauncherApp::component)
    val nameOrder = launcherLibraryAppOrder()
    fun eligible(history: List<LauncherApp>, catalog: List<LauncherApp>): List<LauncherApp> {
        if (history.isEmpty()) return emptyList()
        val allowed = if (catalog === apps) byComponent else catalog.associateBy(LauncherApp::component)
        return history.distinctBy(LauncherApp::component).mapNotNull { allowed[it.component] }
    }
    val suggestions = eligible(suggestedApps, suggestionCatalog)
    val recent = eligible(recentlyUsed, recentCatalog)
    val suggestionRank = suggestions.mapIndexed { index, app -> app.component to index }.toMap()
    val recentRank = recent.mapIndexed { index, app -> app.component to index }.toMap()
    val usageOrder = compareByDescending<LauncherApp> { launchCounts[it.component] ?: 0 }
        .thenBy { suggestionRank[it.component] ?: Int.MAX_VALUE }
        .thenBy { recentRank[it.component] ?: Int.MAX_VALUE }
        .then(nameOrder)
    val byCategory = byComponent.values.sortedWith(usageOrder).groupBy { app ->
        categoryOverrides[app.component]?.takeIf(LauncherCategory::isAssignable) ?: launcherPrimaryCategory(app)
    }

    return LauncherCategory.entries.map { category ->
        val members = when (category) {
            LauncherCategory.SUGGESTIONS -> suggestions
            LauncherCategory.RECENTLY_USED -> recent
            LauncherCategory.RECENTLY_ADDED -> byComponent.values.filter { app ->
                val installed = app.firstInstallTime
                installed != null && installed in 1..nowMillis && nowMillis - installed <= RECENT_INSTALL_AGE
            }.sortedWith(compareByDescending(LauncherApp::firstInstallTime).then(nameOrder))
            else -> byCategory[category].orEmpty()
        }
        LauncherLibraryGroup(category, members)
    }
}

internal fun launcherLibraryMatches(
    apps: List<LauncherApp>,
    query: String,
    launchCounts: Map<String, Int> = emptyMap(),
): List<LauncherApp> {
    val term = query.trim()
    val distinctApps = apps.distinctBy(LauncherApp::component)
    val nameOrder = launcherLibraryAppOrder()
    if (term.isEmpty()) return distinctApps.sortedWith(nameOrder)
    return distinctApps.mapNotNull { app -> app.searchRank(term)?.let { app to it } }
        .sortedWith(
            compareBy<Pair<LauncherApp, LauncherSearchRank>> { it.second }
                .thenByDescending { launchCounts[it.first.component] ?: 0 }
                .then(Comparator { first, second -> nameOrder.compare(first.first, second.first) }),
        )
        .map { it.first }
}

private enum class LauncherSearchRank { EXACT, PREFIX, WORD, ALIAS_EXACT, ALIAS_PREFIX, PARTIAL, ALIAS_PARTIAL }

private val launcherSearchWordBoundary = Regex("[^\\p{L}\\p{M}\\p{N}]+")
private val launcherSearchAliases = mapOf(
    "com.twitter.android" to listOf("Twitter", "X"),
    "com.google.android.youtube" to listOf("YouTube", "YT"),
    "com.google.android.apps.youtube.music" to listOf("YouTube Music", "YT Music"),
)

private fun LauncherApp.searchRank(term: String): LauncherSearchRank? {
    val aliases = launcherSearchAliases[packageName].orEmpty()
    return when {
        label.equals(term, ignoreCase = true) -> LauncherSearchRank.EXACT
        label.startsWith(term, ignoreCase = true) -> LauncherSearchRank.PREFIX
        label.splitToSequence(launcherSearchWordBoundary).any { it.equals(term, ignoreCase = true) } ->
            LauncherSearchRank.WORD
        aliases.any { it.equals(term, ignoreCase = true) } -> LauncherSearchRank.ALIAS_EXACT
        aliases.any { it.startsWith(term, ignoreCase = true) } -> LauncherSearchRank.ALIAS_PREFIX
        label.contains(term, ignoreCase = true) -> LauncherSearchRank.PARTIAL
        profileLabel?.contains(term, ignoreCase = true) == true ||
            aliases.any { it.contains(term, ignoreCase = true) } -> LauncherSearchRank.ALIAS_PARTIAL
        else -> null
    }
}

private fun launcherLibraryAppOrder(): Comparator<LauncherApp> {
    val collator = Collator.getInstance()
    return Comparator { a, b ->
        collator.compare(a.label, b.label).takeIf { it != 0 } ?: a.component.compareTo(b.component)
    }
}

private fun launcherPrimaryCategory(app: LauncherApp): LauncherCategory {
    if (app.packageName.startsWith("nova:")) return LauncherCategory.NOVA_OS
    // Android does not define categories for these common app types.
    knownPackageCategories[app.packageName]?.let { return it }
    return when (app.category) {
        ApplicationInfo.CATEGORY_GAME -> LauncherCategory.GAMES
        ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_NEWS ->
            LauncherCategory.ENTERTAINMENT
        ApplicationInfo.CATEGORY_IMAGE -> LauncherCategory.CREATIVITY
        ApplicationInfo.CATEGORY_SOCIAL -> LauncherCategory.SOCIAL
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> LauncherCategory.PRODUCTIVITY
        ApplicationInfo.CATEGORY_MAPS, ApplicationInfo.CATEGORY_ACCESSIBILITY -> LauncherCategory.UTILITIES
        else -> LauncherCategory.OTHER
    }
}

private val knownPackageCategories = mapOf(
    "com.paypal.android.p2pmobile" to LauncherCategory.FINANCE,
    "com.google.android.apps.walletnfcrel" to LauncherCategory.FINANCE,
    "com.samsung.android.spay" to LauncherCategory.FINANCE,
    "com.revolut.revolut" to LauncherCategory.FINANCE,
    "com.amazon.mShop.android.shopping" to LauncherCategory.SHOPPING,
    "com.ebay.mobile" to LauncherCategory.SHOPPING,
    "com.etsy.android" to LauncherCategory.SHOPPING,
    "com.vinted" to LauncherCategory.SHOPPING,
    "com.sec.android.app.shealth" to LauncherCategory.HEALTH_FITNESS,
    "com.google.android.apps.fitness" to LauncherCategory.HEALTH_FITNESS,
    "com.fitbit.FitbitMobile" to LauncherCategory.HEALTH_FITNESS,
    "com.strava" to LauncherCategory.HEALTH_FITNESS,
    "com.android.settings" to LauncherCategory.UTILITIES,
    "com.android.dialer" to LauncherCategory.UTILITIES,
    "com.google.android.dialer" to LauncherCategory.UTILITIES,
    "com.sec.android.dialer" to LauncherCategory.UTILITIES,
    "com.sec.android.app.myfiles" to LauncherCategory.UTILITIES,
    "com.google.android.apps.nbu.files" to LauncherCategory.UTILITIES,
    "com.google.android.calculator" to LauncherCategory.UTILITIES,
    "com.sec.android.app.popupcalculator" to LauncherCategory.UTILITIES,
    "com.google.android.deskclock" to LauncherCategory.UTILITIES,
    "com.sec.android.app.clockpackage" to LauncherCategory.UTILITIES,
    "com.google.android.GoogleCamera" to LauncherCategory.CREATIVITY,
    "com.sec.android.app.camera" to LauncherCategory.CREATIVITY,
    "com.google.android.apps.photos" to LauncherCategory.CREATIVITY,
    "com.sec.android.gallery3d" to LauncherCategory.CREATIVITY,
    "com.whatsapp" to LauncherCategory.SOCIAL,
    "com.google.android.apps.messaging" to LauncherCategory.SOCIAL,
    "com.samsung.android.messaging" to LauncherCategory.SOCIAL,
    "com.google.android.gm" to LauncherCategory.PRODUCTIVITY,
    "com.google.android.calendar" to LauncherCategory.PRODUCTIVITY,
    "com.samsung.android.calendar" to LauncherCategory.PRODUCTIVITY,
)
