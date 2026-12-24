package uk.co.traynor.privategallery.core.brain

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManualAssistantAccessRuntime107Test {
    @Test fun encryptedRestrictionsPersistAndNeverFollowAStaleProviderChoice() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val prefix = "manual-permission-fixture-" + UUID.randomUUID()
        val root = File(target.cacheDir, prefix)
        assertTrue(root.mkdir())
        // Isolate all test preferences and credential files from the installed owner's records.
        val isolated = object : ContextWrapper(target) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                baseContext.getSharedPreferences(prefix + name, mode)
        }
        try {
            val selection = AssistantProviderSelection(isolated)
            assertTrue(selection.select(AssistantProvider.NOVA_BRAIN))
            val old = selection.choice()
            assertTrue(old.manualAccess.allowsReview())
            assertTrue(selection.setManualAccess(old, ManualAssistantAccessPolicy.Decision.DENY))
            val reopened = AssistantProviderSelection(isolated)
            val denied = reopened.choice()
            assertFalse(denied.manualAccess.allowsReview())
            val overview = reopened.manualAccessOverview()
            assertEquals(AssistantProvider.NOVA_BRAIN, overview.selected)
            assertEquals(ManualAssistantAccessPolicy.Presentation.DENIED, overview.novaBrain)
            assertEquals(ManualAssistantAccessPolicy.Presentation.ASK_EVERY_TIME, overview.openAiGateway)
            assertEquals(denied, reopened.choice()) // reading both never switches the selected provider

            assertFalse(reopened.setManualAccess(old, ManualAssistantAccessPolicy.Decision.ASK_EVERY_TIME))
            assertTrue(reopened.select(AssistantProvider.OPENAI_GATEWAY))
            assertTrue(reopened.choice().manualAccess.allowsReview())
            assertFalse(reopened.setManualAccess(denied, ManualAssistantAccessPolicy.Decision.ASK_EVERY_TIME))
            assertTrue(reopened.select(AssistantProvider.NOVA_BRAIN))
            val current = reopened.choice()
            assertFalse(current.manualAccess.allowsReview())
            assertTrue(reopened.setManualAccess(current, ManualAssistantAccessPolicy.Decision.ASK_EVERY_TIME))
            assertTrue(AssistantProviderSelection(isolated).choice().manualAccess.allowsReview())
            val file = File(root, "ai-provider-manual-assistant-nova-brain.enc")
            assertTrue(file.isFile)
            assertTrue(file.delete())
            val unavailable = reopened.choice()
            assertFalse(unavailable.manualAccess.allowsReview())
            assertEquals(ManualAssistantAccessPolicy.Presentation.UNAVAILABLE_BLOCKED,
                reopened.manualAccessOverview().novaBrain)
            assertFalse(reopened.setManualAccess(unavailable, ManualAssistantAccessPolicy.Decision.ASK_EVERY_TIME))
            assertTrue(reopened.setManualAccess(unavailable, ManualAssistantAccessPolicy.Decision.DENY))
            assertEquals(ManualAssistantAccessPolicy.Presentation.DENIED,
                reopened.manualAccessOverview().novaBrain)
            assertFalse(reopened.choice().manualAccess.allowsReview())
        } finally {
            target.deleteSharedPreferences(prefix + "nova_assistant_provider")
            root.deleteRecursively()
        }
    }
}
