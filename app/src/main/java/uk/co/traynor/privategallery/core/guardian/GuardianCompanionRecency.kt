package uk.co.traynor.privategallery.core.guardian

/** Captures in one bundled notification share the same arrival timestamp.
 * Use actual message time to select the newest instead of an older bundled item.
 * This order never changes admission or creates a preview entitlement. */
internal val guardianCompanionRecencyOrder = compareByDescending<GuardianInboxRow> { it.arrivedAt }
    .thenByDescending { it.time }
    .thenBy { it.id }
