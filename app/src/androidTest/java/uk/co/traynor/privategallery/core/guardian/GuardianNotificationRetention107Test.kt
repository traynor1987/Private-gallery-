package uk.co.traynor.privategallery.core.guardian

import android.app.Notification
import android.app.Person
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardianNotificationRetention107Test {
    @Test fun onlyTextOnlyAndroidPayloadSupportsOriginalDismissal() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val owner = Person.Builder().setName("Fixture owner").build()
        val sender = Person.Builder().setName("Fixture sender").setKey("fixture").build()
        fun notification() = Notification.Builder(context, "fixture")
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setStyle(Notification.MessagingStyle(owner).addMessage("caption", 100L, sender))
            .build()

        assertTrue(guardianTextOnlyNotificationEnvelope(notification()))
        assertTrue(guardianTextOnlyNotificationEnvelope(notification().apply {
            extras.putParcelableArray(Notification.EXTRA_HISTORIC_MESSAGES, emptyArray<Bundle>())
        }))
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        try {
            assertFalse(guardianTextOnlyNotificationEnvelope(notification().apply {
                extras.putParcelable(Notification.EXTRA_PICTURE, bitmap)
            }))
            assertFalse(guardianTextOnlyNotificationEnvelope(notification().apply {
                extras.putParcelable(Notification.EXTRA_PICTURE_ICON, Icon.createWithBitmap(bitmap))
            }))
            assertFalse(guardianTextOnlyNotificationEnvelope(notification().apply {
                extras.putString(Notification.EXTRA_TEMPLATE, Notification.BigPictureStyle::class.java.name)
            }))
        } finally { bitmap.recycle() }
        assertFalse(guardianTextOnlyNotificationEnvelope(notification().apply {
            extras.putParcelableArray(Notification.EXTRA_HISTORIC_MESSAGES, arrayOf(Bundle()))
        }))
    }
}
