package uk.co.traynor.privategallery.core.brain

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class NovaBrain86RuntimeTest {
    @Test fun sharedConfigurationIsKeystoreEncryptedSurvivesRecreationAndCanBeRemoved() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val store=NovaBrainConnectionStore(context)
        val before=store.read()
        val synthetic=NovaBrainConfiguration("https://synthetic.example","synthetic-isolated-owner-token-".repeat(2))
        try {
            store.save(synthetic)
            assertEquals(synthetic,NovaBrainConnectionStore(context).read())
            val file=java.io.File(context.noBackupFilesDir,"ai-provider-nova-brain-connection.enc")
            assertTrue(file.isFile)
            val stored=file.readBytes().decodeToString()
            assertFalse(stored.contains(synthetic.token))
            assertFalse(stored.contains(synthetic.origin))
            store.clear()
            assertNull(NovaBrainConnectionStore(context).read())
        } finally { if(before==null)store.clear() else store.save(before) }
    }
    @Test fun connectionChangesInvalidateConsentAndLocalModeHasNoActiveCredentials() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val selection = AssistantProviderSelection(context)
        val previous = selection.current()
        val gateway = NovaBrainConnectionStore(context, AssistantProvider.OPENAI_GATEWAY)
        val saved = gateway.read()
        val fixture = NovaBrainConfiguration("https://isolated-gateway.example", "isolated-gateway-fixture-token-".repeat(2))
        try {
            assertTrue(selection.select(AssistantProvider.OPENAI_GATEWAY))
            gateway.save(fixture)
            val consent = selection.choice()
            assertEquals(fixture, NovaBrainConnectionStore(context).read())
            gateway.save(fixture.copy(origin = "https://changed-gateway.example"))
            assertNotEquals(consent, selection.choice())
            assertTrue(selection.select(AssistantProvider.LOCAL_ONLY))
            assertNull(NovaBrainConnectionStore(context).read())
            assertTrue(selection.select(AssistantProvider.OPENAI_GATEWAY))
            assertNotEquals(consent, selection.choice())
            assertEquals("https://changed-gateway.example", gateway.read()?.origin)
        } finally {
            if (saved == null) gateway.clear() else gateway.save(saved)
            selection.select(previous)
        }
    }

    @Test fun authenticatedDisabledStatusNeverActivatesAnalysisAndOfflineUsesNoOwnerContent() {
        val config=NovaBrainConfiguration("https://synthetic.example","synthetic-isolated-owner-token-".repeat(2))
        val status=NovaBrainConnection { uri,_ -> BrainResponse(200,if(uri.path=="/health")"""{"status":"ok"}""".toByteArray() else
            """{"status":"authenticated","model":"staging","analysis_enabled":false,"budget":null}""".toByteArray()) }.check(config)
        assertEquals(BrainConnectionPhase.CONNECTED,status.phase)
        assertFalse(status.analysisEnabledOnServer)
        val offline=NovaBrainConnection { _,_ -> throw java.net.SocketTimeoutException() }.check(config)
        assertEquals(BrainConnectionPhase.OFFLINE,offline.phase)
        assertFalse(offline.analysisEnabledOnServer)
    }
}
