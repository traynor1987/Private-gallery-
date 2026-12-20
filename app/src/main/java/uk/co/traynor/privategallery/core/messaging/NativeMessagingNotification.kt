package uk.co.traynor.privategallery.core.messaging

import android.content.Context

// Restore Only diagnostic derivative: this package has no native messaging role
// or notification permission. Keep callers link-compatible without notification APIs.
// Do not merge into a production or admitted rehearsal source tree.
internal fun notifyNativeMessage(app: Context) = Unit

internal fun clearNativeMessageReminder(app: Context) = Unit
