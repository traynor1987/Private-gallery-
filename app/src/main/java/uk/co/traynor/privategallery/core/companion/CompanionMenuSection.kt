package uk.co.traynor.privategallery.core.companion

/** Presentation only, shared by Home and the permitted native overlay.
 * No section grants data, session or cloud authority. */
internal enum class CompanionMenuSection(val label: String, val glyph: String) {
    ROOT("Companion options", "⋯"),
    PERMISSIONS("Permissions", "◇"),
    AI_MEMORY("AI & memory", "✦"),
    FLOATING("Floating assistant settings", "▣"),
    TOOLS("More tools", "▤"),
}
