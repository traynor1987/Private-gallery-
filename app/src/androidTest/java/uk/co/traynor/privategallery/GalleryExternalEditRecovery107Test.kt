package uk.co.traynor.privategallery

import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.media.ExternalEditRecoveryStore

/** Synthetic authenticated scope only; no owner media, external apps or network. */
class GalleryExternalEditRecovery107Test {
    private fun invoke(a:MainActivity,name:String,vararg args:Any?):Any? =
        MainActivity::class.java.declaredMethods.single {it.name==name}.apply {isAccessible=true}.invoke(a,*args)

    @Test fun explicitGalleryRecoveryKeepsDismissedReceiptAndChecksOriginSpace() {
        ActivityScenario.launch(MainActivity::class.java).use {scenario -> scenario.onActivity {a ->
            val s=ViewModelProvider(a)[ProtectedSessionState::class.java]
            val store=ExternalEditRecoveryStore(a.noBackupFilesDir,"hidden")
            var receipt=""
            try {
                assertTrue(s.hidden.session.complete(s.hidden.session.beginAuthentication(),ByteArray(32){31}))
                s.hidden.select()
                enterExternalEditingMediaFixture(a)
                a.openExternalEdit("gallery-recovery-origin",s.hidden.session)
                val ticket=checkNotNull(invoke(a,"getExternalTicket"))
                receipt=ticket.javaClass.getDeclaredMethod("getRecoveryId").apply {isAccessible=true}.invoke(ticket) as String
                invoke(a,"persistExternalReceipt",ticket,null)
                invoke(a,"clearExternalEdit")
                assertTrue(store.ids().contains(receipt))
                assertFalse(a.openExternalEditRecovery(false))
                assertNull(invoke(a,"getExternalTicket"))
                assertTrue(a.openExternalEditRecovery(true))
                val recovered=checkNotNull(invoke(a,"getExternalTicket"))
                assertEquals(receipt,recovered.javaClass.getDeclaredMethod("getRecoveryId").apply {isAccessible=true}.invoke(recovered))
                s.hidden.session.lock()
                assertFalse(a.openExternalEditRecovery(true))
            } finally {
                if(receipt.isNotEmpty())store.acknowledge(receipt)
                invoke(a,"clearExternalEdit")
                s.hidden.leave()
            }
        }}
    }
}
