package uk.co.traynor.privategallery.novaos2

import org.json.JSONObject

internal data class DiscoverRoadmap(val targetBuild: Int, val items: List<String>) {
    companion object {
        /** Historical unsigned upgrade fixtures intentionally keep package build 71.
         * Never substitute source metadata for an installed production/rehearsal build.
         */
        fun sourceVersion(installedBuild: Int, sourceBuild: Int, debug: Boolean, prototype: Boolean, applicationId: String): Int =
            if (debug && prototype && installedBuild == 71 && applicationId == "uk.co.traynor.privategallery.hiddenprototype")
                sourceBuild else installedBuild

        fun decode(text: String, installedBuild: Int): DiscoverRoadmap {
            require(text.length <= 4096)
            val json = JSONObject(text)
            require(json.keys().asSequence().toSet() == setOf("schema", "sourceBuild", "targetBuild", "items"))
            require(json.get("schema") == 1 && json.get("sourceBuild") == installedBuild)
            val target = json.get("targetBuild") as? Int ?: error("Invalid target build")
            require(target > installedBuild)
            val entries = json.getJSONArray("items")
            require(entries.length() in 1..16)
            val items = List(entries.length()) { index ->
                (entries.get(index) as? String ?: error("Invalid roadmap entry")).also {
                    require(it.length in 1..120 && it == it.trim() && it.none(Char::isISOControl))
                }
            }
            require(items.distinct().size == items.size)
            return DiscoverRoadmap(target, items)
        }
    }
}
