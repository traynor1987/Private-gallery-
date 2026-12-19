package uk.co.traynor.privategallery.launcher

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.GuardianAlertLockScreen
import uk.co.traynor.privategallery.core.guardian.GuardianAlertRetention

class GuardianQuietMainNoticeTest {
    @Test fun privateAndPublicViewsHaveOnlyGenericText() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val route = PendingIntent.getActivity(context, 0, Intent(context, GuardianInboxActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val notice = guardianQuietMainNotice(context, "fixture-silent", route,
            GuardianAlertRetention.entries.first(), GuardianAlertLockScreen.SENDER)
        assertEquals("fixture-silent", notice.channelId)
        assertEquals("Nova Guardian", notice.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals("Main WhatsApp message captured · review when ready.",
            notice.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertNull(notice.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        val public = requireNotNull(notice.publicVersion)
        assertEquals(notice.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            public.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertNull(public.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        assertEquals(Notification.VISIBILITY_PRIVATE, notice.visibility)
    }
}
