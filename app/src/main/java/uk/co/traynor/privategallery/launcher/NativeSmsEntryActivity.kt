package uk.co.traynor.privategallery.launcher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import uk.co.traynor.privategallery.core.messaging.NativeMessagingRole

/** External SENDTO is a navigation request only. Android-supplied text never becomes an approved draft. */
class NativeSmsEntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.action == Intent.ACTION_SENDTO && intent.data?.scheme in supportedSchemes &&
            NativeMessagingRole(this).snapshot().holdsRole) {
            startActivity(GuardianInboxActivity.whatsUpIntent(this))
        }
        finish()
    }

    private companion object {
        val supportedSchemes = setOf("sms", "smsto", "mms", "mmsto")
    }
}
