package uk.co.traynor.privategallery.core.messaging

import android.content.Context

/**
 * Restricted Test Edition has no native SMS/MMS role or notification authority.
 * Keep the shared callsites inert even if they are reached unexpectedly.
 */
internal fun notifyNativeMessage(app: Context) = Unit

internal fun clearNativeMessageReminder(app: Context) = Unit
