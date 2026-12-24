package uk.co.traynor.privategallery.launcher

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.GuardianAlertLockScreen
import uk.co.traynor.privategallery.core.guardian.GuardianAlertRetention

/** Builder only: no fixture is ever posted and no existing notification is touched. */
class GuardianMessengerDuplicateNoticeTest {
    @Test fun bothVersionsAreGenericAndProvideNoReplacementOrReplyAction() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val route = PendingIntent.getActivity(context, 107, Intent(context, GuardianInboxActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        try {
            for (lock in GuardianAlertLockScreen.entries) {
                val notice = guardianMessengerDuplicateNotice(context, "fixture-messenger", route,
                    GuardianAlertRetention.entries.first(), lock)
                assertEquals("fixture-messenger", notice.channelId)
                assertEquals(route, notice.contentIntent)
                assertTrue(notice.actions.isNullOrEmpty())
                assertTrue(notice.flags and Notification.FLAG_LOCAL_ONLY != 0)
                for (version in listOfNotNull(notice, notice.publicVersion)) {
                    assertEquals("Nova Guardian", version.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
                    assertEquals("New captured message", version.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
                    assertNull(version.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
                    assertNull(version.extras.get(Notification.EXTRA_MESSAGES))
                    assertTrue(version.actions.isNullOrEmpty())
                }
                if (lock == GuardianAlertLockScreen.SENDER) assertNotNull(notice.publicVersion)
            }
        } finally {
            route.cancel()
        }
    }
}
