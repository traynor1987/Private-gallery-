package uk.co.traynor.privategallery.launcher

import org.json.JSONArray

/** Launcher protection follows an app in one Android profile across its exported activities. */
internal data class LauncherAppLockKey(val packageName: String, val profileSerial: Long?) {
    val stored: String get() = profileSerial?.let { "$packageName#$it" } ?: packageName

    companion object {
        fun parse(value: String): LauncherAppLockKey? {
            val packageName = value.substringBefore('#')
            val serial = if ('#' in value) value.substringAfter('#').toLongOrNull() ?: return null else null
            if (LauncherAppIdentity.forComponent("$packageName/.Main", serial) == null) return null
            return LauncherAppLockKey(packageName, serial).takeIf { it.stored == value }
        }
    }
}

internal object LauncherAppLockRules {
    fun encode(keys: Set<LauncherAppLockKey>): String {
        require(keys.size <= 512)
        return JSONArray(keys.map { it.stored }.sorted()).toString()
    }

    fun decode(raw: String): Set<LauncherAppLockKey> {
        val values = JSONArray(raw)
        require(values.length() <= 512)
        val keys = buildSet {
            repeat(values.length()) { index ->
                val value = values.get(index)
                require(value is String)
                require(add(requireNotNull(LauncherAppLockKey.parse(value))))
            }
        }
        return keys
    }
}
