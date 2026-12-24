package uk.co.traynor.privategallery.core.photointelligence

import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenSession

/** Real protected review consent UI; denied enrollment factory is intentional.
 * Separate exact-model controller tests exercise successful protected operations. */
class PhotoIndexHostConsentUiTest {
    @get:Rule val compose=createComposeRule()

    @Test fun protectedRoutesRequireExplicitSelectionAndClearConfirmation(){
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(base.noBackupFilesDir,"photo-index-consent-ui-${UUID.randomUUID()}")
        val context=object:ContextWrapper(base){
            override fun getFilesDir()=File(root,"primary").apply{mkdirs()}
            override fun getNoBackupFilesDir()=File(root,"hidden").apply{mkdirs()}
        }
        val hidden=HiddenSession(android.os.SystemClock::elapsedRealtime)
        assertTrue(hidden.complete(hidden.beginAuthentication(),ByteArray(32){7}))
        val epoch=hidden.authority()
        val live={hidden.isAuthorityCurrent(epoch)}
        val identity=Any()
        val calls=AtomicInteger()
        val route=mutableStateOf<PhotoVaultScanSource?>(null)
        val hiddenAccess=EvidenceAccess.hidden(context,hidden,live)
        val primaryAccess=EvidenceAccess.primary(context,identity,{identity},live,{ByteArray(32){9}},Any())
        try{
            compose.setContent{
                MaterialTheme {
                    route.value?.let{source->
                        PhotoVaultReviewHost(source,live,{true},{route.value=null},indexAccess={calls.incrementAndGet();null})
                    }
                }
            }
            for(access in listOf(hiddenAccess,primaryAccess)){
                val source=PhotoVaultScanSource.indexed(access,live)
                val baseline=calls.get()
                compose.runOnIdle{route.value=source}
                compose.onNodeWithTag("photo-index-mode-SESSION_ONLY").assertIsSelected()
                compose.onNodeWithText("Scan vault photos").assertExists()
                compose.onNodeWithTag("photo-index-mode-CREATE_NEW").performScrollTo().performClick()
                compose.onNodeWithTag("photo-index-mode-CREATE_NEW").assertIsSelected()
                compose.onNodeWithText("Scan with encrypted index").assertExists()
                compose.onNodeWithText("Cancel").performScrollTo().performClick()
                compose.runOnIdle{assertEquals(baseline,calls.get());assertNull(route.value);route.value=source}
                compose.onNodeWithTag("photo-index-mode-SESSION_ONLY").assertIsSelected()
                compose.onNodeWithText("Clear encrypted index").performScrollTo().performClick()
                compose.onNodeWithText("Confirm clear index").assertExists()
                compose.onNodeWithText("Cancel").performScrollTo().performClick()
                compose.onNodeWithTag("photo-index-mode-SESSION_ONLY").assertIsSelected()
                compose.runOnIdle{assertEquals(baseline,calls.get())}
                compose.onNodeWithText("Clear encrypted index").performScrollTo().performClick()
                compose.onNodeWithText("Confirm clear index").performScrollTo().performClick()
                compose.waitUntil(10_000){calls.get()==baseline+1}
                compose.waitUntil(10_000){
                    compose.onAllNodesWithText("Index could not be cleared safely. Originals unchanged.").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag("photo-index-mode-REUSE_EXISTING").performScrollTo().performClick()
                compose.runOnIdle{assertEquals(baseline+1,calls.get())}
                compose.onNodeWithText("Scan with encrypted index").performScrollTo().performClick()
                compose.waitUntil(15_000){calls.get()==baseline+2}
                compose.waitUntil(15_000){
                    compose.onAllNodesWithText("Encrypted index unavailable.",substring=true).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("Close").performClick()
                compose.runOnIdle{assertNull(route.value)}
            }
            assertEquals(4,calls.get())
            assertTrue(root.walkTopDown().none{it.name.startsWith("photo-index-durable-v1-")})
        }finally{
            compose.runOnIdle{route.value=null}
            primaryAccess.close();hiddenAccess.close();hidden.lock();root.deleteRecursively()
        }
    }
}
