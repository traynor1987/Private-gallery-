package uk.co.traynor.privategallery.novaos2

import java.util.Locale

internal enum class StorageAdviceTopic { CAPACITY, DUPLICATES, ARCHIVES, LARGE, MEDIA, CACHE, APPS, CLEANUP }

internal enum class StorageFinding(val label: String, val summary: String) {
    DUPLICATE("Same contents as another file in this scan", "confirmed duplicates"),
    ARCHIVE("APK or ZIP last changed over 30 days ago", "older APK or ZIP archives"),
    LARGE("Large file", "large files"),
    MEDIA("Downloaded media", "downloaded media files"),
}

internal data class StorageAdviceSnapshot(
    val total: Long? = null,
    val used: Long? = null,
    val available: Long? = null,
    val reviewed: Int? = null,
    val findings: Map<StorageFinding, Int> = emptyMap(),
    val selected: Int = 0,
    val selectedBytes: Long = 0L,
    val scanLimited: Boolean = false,
)

internal fun storageAdviceTopic(question: String): StorageAdviceTopic? {
    val words = question.lowercase(Locale.ROOT).split(Regex("[^a-z0-9]+")).toSet()
    return when {
        words.any { it in setOf("duplicate", "duplicates", "copies") } -> StorageAdviceTopic.DUPLICATES
        words.any { it in setOf("apk", "apks", "zip", "zips", "archive", "archives") } -> StorageAdviceTopic.ARCHIVES
        words.any { it in setOf("large", "largest", "biggest", "big") } -> StorageAdviceTopic.LARGE
        words.any { it in setOf("media", "photos", "videos", "music", "downloads") } -> StorageAdviceTopic.MEDIA
        words.any { it in setOf("cache", "caches") } -> StorageAdviceTopic.CACHE
        words.any { it in setOf("app", "apps", "unused") } -> StorageAdviceTopic.APPS
        words.any { it in setOf("available", "total", "left", "used") } ||
            ("free" in words && "space" in words && "up" !in words) -> StorageAdviceTopic.CAPACITY
        words.any { it in setOf("free", "clear", "clean", "cleanup", "recover", "delete", "remove", "safe") } -> StorageAdviceTopic.CLEANUP
        words.any { it in setOf("capacity", "space", "storage") } -> StorageAdviceTopic.CAPACITY
        else -> null
    }
}

/** Only fixed topic names and numerical totals are eligible for explicit cloud review. */
internal fun storageCloudPrompt(topic: StorageAdviceTopic, snapshot: StorageAdviceSnapshot): String = buildString {
    appendLine("Give brief, cautious NovaOS storage guidance from the totals below. Respect the folder scan limits and suggest no automatic deletions.")
    appendLine("Topic: ${topic.name.lowercase(Locale.ROOT)}")
    snapshot.total?.let { appendLine("Capacity bytes: $it") }
    snapshot.used?.let { appendLine("Used bytes: $it") }
    snapshot.available?.let { appendLine("Available bytes: $it") }
    snapshot.reviewed?.let {
        appendLine("Files reviewed in the granted folder: $it")
        if (snapshot.scanLimited) appendLine("The scan reached a listing or comparison limit.")
        StorageFinding.entries.forEach { finding -> appendLine("${finding.summary}: ${snapshot.findings[finding] ?: 0}") }
    }
    if (snapshot.selected > 0) append("Selected files: ${snapshot.selected}. Estimated recoverable bytes: ${snapshot.selectedBytes}.")
}.trimEnd()

internal fun storageLocalAdvice(
    topic: StorageAdviceTopic,
    snapshot: StorageAdviceSnapshot,
    format: (Long) -> String,
): String {
    fun report(finding: StorageFinding): String {
        val count = snapshot.findings[finding] ?: 0
        return if (snapshot.reviewed == null) "Review your Nova Files folder first."
        else "$count ${finding.summary} in the scanned folder."
    }

    return when (topic) {
        StorageAdviceTopic.CAPACITY -> snapshot.available?.let { available ->
            "Android reports ${format(available)} available" +
                (snapshot.total?.let { " out of ${format(it)} total" } ?: "") +
                ". The folder scan covers the folder you granted."
        } ?: "Android storage totals are currently unavailable."
        StorageAdviceTopic.DUPLICATES -> "${report(StorageFinding.DUPLICATE)} Keep a copy you can open and review each extra copy before removing it."
        StorageAdviceTopic.ARCHIVES -> "${report(StorageFinding.ARCHIVE)} Check whether each file is a recovery installer or the only copy of important data."
        StorageAdviceTopic.LARGE -> "${report(StorageFinding.LARGE)} Start with the largest items and check what they contain before removing them."
        StorageAdviceTopic.MEDIA -> "${report(StorageFinding.MEDIA)} Check that any photos, videos or audio you want to keep have another usable copy."
        StorageAdviceTopic.CACHE -> "Open Android storage settings and choose the app. Android manages app caches separately from the files in your granted folder."
        StorageAdviceTopic.APPS -> "Use the seven-day review in Nova App Usage. Android foreground events can miss background activity such as notifications and syncing."
        StorageAdviceTopic.CLEANUP -> when {
            snapshot.selected > 0 -> "${snapshot.selected} selected files could free up to ${format(snapshot.selectedBytes)}. Use Nova Files to review any file before removing it."
            snapshot.reviewed != null -> "Start with confirmed duplicates and keep one usable copy. Check old archives and downloaded media for anything you still need."
            else -> "Review a local folder first, then select candidate files to estimate recoverable space."
        }
    }
}
