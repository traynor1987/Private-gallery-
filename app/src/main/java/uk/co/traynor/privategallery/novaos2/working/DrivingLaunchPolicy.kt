package uk.co.traynor.privategallery.novaos2.working

/** Scope: launcher affordances only; never grants app, Sanctuary, or App Lock authority. */
internal enum class DrivingLaunchAction { DIRECT, PARKED_HANDOFF, BLOCKED }

internal object DrivingLaunchPolicy {
    /** Null GPS is not proof of parking: only an explicit exit/handoff dialog may be offered. */
    fun canOfferParkedHandoff(foreground: Boolean, moving: Boolean?): Boolean =
        foreground && moving != true

    fun action(available: Boolean, allowlisted: Boolean, foreground: Boolean, moving: Boolean?): DrivingLaunchAction {
        if (!available || !foreground) return DrivingLaunchAction.BLOCKED
        if (allowlisted) return DrivingLaunchAction.DIRECT
        return if (canOfferParkedHandoff(foreground, moving)) DrivingLaunchAction.PARKED_HANDOFF
        else DrivingLaunchAction.BLOCKED
    }
}
