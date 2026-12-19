package uk.co.traynor.privategallery.home2

import android.content.Context
import java.util.UUID
import uk.co.traynor.privategallery.core.home2.SpaceContext

internal enum class HiddenFavouritePhotoAction(val route: String) {
    OPEN("hidden-favourite-photo-open"),
    CHOOSE("hidden-favourite-photo-choose");

    companion object {
        fun fromRoute(route: String?) = entries.firstOrNull { it.route == route }
    }
}

internal class HiddenFavouritePhotoState(val photoId: String?, val visible: Boolean)

internal class HiddenFavouritePhotoPreference(private val space: SpaceContext) {
    init { require(space.spaceId == "hidden") }

    private fun preferences() = space.getSharedPreferences("nova-hidden-favourite-photo", Context.MODE_PRIVATE)

    fun read(): HiddenFavouritePhotoState {
        val saved = preferences().all
        val reference = (saved["reference"] as? String)?.takeIf(::validReference)
        return HiddenFavouritePhotoState(reference, saved["visible"] as? Boolean ?: true)
    }

    fun choose(reference: String): Boolean {
        require(validReference(reference))
        return preferences().edit().putString("reference", reference).putBoolean("visible", true).commit()
    }

    fun show(visible: Boolean): Boolean = preferences().edit().putBoolean("visible", visible).commit()

    fun remove(): Boolean = preferences().edit().remove("reference").putBoolean("visible", false).commit()

    private fun validReference(reference: String): Boolean =
        runCatching { UUID.fromString(reference).toString() == reference }.getOrDefault(false)
}
