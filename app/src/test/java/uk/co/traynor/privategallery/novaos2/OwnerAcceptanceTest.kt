package uk.co.traynor.privategallery.novaos2

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OwnerAcceptanceTest {
    @Test fun originalIndicesStayBoundToExactOwnerChecks() {
        assertEquals(listOf("Main WhatsApp capture" ,"Notification fingerprint unlock" ,"AI provider selector" ,"Nova Brain production connectivity" ,"Behaviour Insights" ,"Nova Lens" ,"Health Connect" ,"Storage Intelligence" ,"Swipe-down destination" ,"Home icon placement" ,"YouTube Music widget" ,"Sanctuary early exit" ,"Sanctuary restricted-app blocking" ,"Sanctuary automatic expiry" ,"Desktop activation and cover/inner insets" ,"Desktop icon movement" ,"Desktop exit and Home restoration" ,"Launcher app search" ,"Trusted-contact history" ,"Duplicate conversations" ,"Notification routing and trusted previews" ,"Default Conversations view" ,"What’s Up Nova Mode" ,"Individual message selection" ,"Screenshot protection" ,"App Usage" ,"Fold layout transition" ,"Shared Fold layout movement" ,"Driving Mode landscape" ,"Working Mode dashboard" ,"Daily briefing" ,"Intelligence Insights" ,"Private briefing tab restoration" ,"Nova Calendar" ,"Visible Android Calendar events" ,"Nova Tasks" ,"Nova Notes" ,"Nova Files" ,"Contacts" ,"Clipboard" ,"Share Hub" ,"Health & Mind" ,"Health feature inventory" ,"Themes Studio" ,"Utility resume from Recents" ,"Explicit Home launch and app reopen" ,"Android back from Calendar" ,"Internal back and scroll restoration" ,"Launcher settings appearance" ,"Independent Fold layouts"), ownerAcceptanceChecks.take(50).map { it.title })
        assertEquals(ownerAcceptanceChecks.indices.toList(), ownerAcceptanceChecks.map { it.index })
        assertEquals(OwnerTestCategory.entries.toSet(), ownerAcceptanceChecks.map { it.category }.toSet())
    }

    @Test fun filteredViewNeverChangesPersistedIndices() {
        val messaging = ownerAcceptanceChecks.filter { it.category == OwnerTestCategory.MESSAGING }
        assertEquals(listOf(0, 18, 19, 20, 21, 22, 23), messaging.map { it.index })
        assertEquals("Main WhatsApp capture", ownerAcceptanceChecks[messaging.first().index].title)
    }

    @Test fun resetUntestedRemovesOnlyTheSelectedSavedOutcome() {
        val prior = mapOf(0 to OwnerResult.PASS, 17 to OwnerResult.FAIL)
        assertEquals(mapOf(17 to OwnerResult.FAIL), ownerResultUpdate(prior, 0, OwnerResult.UNTESTED))
        assertEquals(prior + (4 to OwnerResult.PARTIAL), ownerResultUpdate(prior, 4, OwnerResult.PARTIAL))
        assertTrue(runCatching { ownerResultUpdate(prior, 10000, OwnerResult.PASS) }.isFailure)
    }

    @Test fun completeReportIncludesEachStableIdAndNeverInventsPass() {
        val saved = mapOf(0 to OwnerResult.PASS, 1 to OwnerResult.PARTIAL, 5 to OwnerResult.BLOCKED)
        val report = JSONObject(ownerReportJson(107, saved))
        assertEquals(107, report.getInt("build"))
        val checks = report.getJSONArray("checks")
        assertEquals(ownerAcceptanceChecks.size, checks.length())
        val ids = (0 until checks.length()).map { checks.getJSONObject(it).getInt("index") }
        assertEquals(ownerAcceptanceChecks.indices.toList(), ids)
        assertEquals("PASS", checks.getJSONObject(0).getString("result"))
        assertEquals("PARTIAL", checks.getJSONObject(1).getString("result"))
        assertEquals("BLOCKED", checks.getJSONObject(5).getString("result"))
        assertEquals("UNTESTED", checks.getJSONObject(2).getString("result"))
        val plain = ownerReportPlain(107, saved)
        assertTrue(plain.contains("Build 107"))
        assertTrue(plain.contains("3. AI provider selector · Untested"))
        assertEquals(ownerAcceptanceChecks.size, plain.lineSequence().count { it.matches(Regex("[0-9]+\\. .+ · .+")) })
    }
}
