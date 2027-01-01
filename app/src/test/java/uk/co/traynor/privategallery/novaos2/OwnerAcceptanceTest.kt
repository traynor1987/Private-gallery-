package uk.co.traynor.privategallery.novaos2

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OwnerAcceptanceTest {
    @Test fun originalIndicesStayBoundToExactOwnerChecks() {
        assertEquals(listOf("Main WhatsApp capture" ,"Notification fingerprint unlock" ,"AI provider selector" ,"Nova Brain production connectivity" ,"Behaviour Insights" ,"Nova Lens" ,"Health Connect" ,"Storage Intelligence" ,"Swipe-down destination" ,"Home icon placement" ,"YouTube Music widget" ,"Sanctuary early exit" ,"Sanctuary restricted-app blocking" ,"Sanctuary automatic expiry" ,"Desktop activation and cover/inner insets" ,"Desktop icon movement" ,"Desktop exit and Home restoration" ,"Launcher app search" ,"Trusted-contact history" ,"Duplicate conversations" ,"Notification routing and trusted previews" ,"Default Conversations view" ,"What’s Up Nova Mode" ,"Individual message selection" ,"Screenshot protection" ,"App Usage" ,"Fold layout transition" ,"Shared Fold layout movement" ,"Driving Mode landscape" ,"Working Mode dashboard" ,"Daily briefing" ,"Intelligence Insights" ,"Private briefing tab restoration" ,"Nova Calendar" ,"Visible Android Calendar events" ,"Nova Tasks" ,"Nova Notes" ,"Nova Files" ,"Contacts" ,"Clipboard" ,"Share Hub" ,"Health & Mind" ,"Health feature inventory" ,"Themes Studio" ,"Utility resume from Recents" ,"Explicit Home launch and app reopen" ,"Android back from Calendar" ,"Internal back and scroll restoration" ,"Launcher settings appearance" ,"Independent Fold layouts" ,"Encrypted backup progress and verified receipt" ,"In-app updater download, verification and Android handover"), ownerAcceptanceChecks.take(52).map { it.title })
        assertEquals(ownerAcceptanceChecks.indices.toList(), ownerAcceptanceChecks.map { it.index })
        assertEquals(OwnerTestCategory.entries.toSet(), ownerAcceptanceChecks.map { it.category }.toSet())
    }

    @Test fun filteredViewNeverChangesPersistedIndices() {
        val messaging = ownerAcceptanceChecks.take(52).filter { it.category == OwnerTestCategory.MESSAGING }
        assertEquals(listOf(0, 18, 19, 20, 21, 22, 23), messaging.map { it.index })
        assertEquals("Main WhatsApp capture", ownerAcceptanceChecks[messaging.first().index].title)
    }

    @Test fun build107ChecksAppendStableIdsAndDefaultToUntested() {
        val additions = listOf(
            "Wave E offline model loading and sensitive photo detection",
            "Wave E semantic photo search and result relevance",
            "Wave E bulk selection, review and false-positive correction",
            "Device Gallery to Nova Vault encrypted transfer and verified original removal",
            "Device Gallery to Hidden Vault encrypted transfer with independent authentication",
            "Nova Space to Hidden Vault encrypted transfer and source/destination integrity",
            "Interrupted transfer, rollback and original recovery without data loss",
            "Encrypted photo index and offline-only operation; no hidden-space disclosure",
            "Companion floating assistant visibility and explicit enable/disable",
            "Companion opt-in overlay and permission revocation",
            "Companion reminder creation, persistent notification and completion",
            "Guardian incoming-message local assessment and Nova-only summary/tag visibility",
            "Guardian adaptive cooldown recommendation, approval and expiration",
            "Sanctuary selective app/notification controls and explicit owner override",
            "AI provider choice, consent scope and no unapproved cloud request",
            "What’s Up direct message selection, date-range picker and omitted-source handling",
            "What’s Up exact approved excerpts, follow-up and stale-source denial",
            "What’s Up bottom provider navigation and account separation",
            "Nova Lens hold gesture, always-on controls and overlay permission revocation",
            "Launcher cached icons and responsive Home/app return",
            "Driving Mode direct app launch and no false lock while stationary",
            "Driving Mode category navigation and Fold landscape layout",
            "Nova Notification Centre screenshot policy and private preview protection",
            "Nova Notification Centre unread badges, acknowledgement and provider routing",
            "Wave E offline inference and result relevance on physical Fold ARM64",
            "Photo review index retirement on lock, permission revocation and space exit",
            "Private Camera supported capture, flash and zoom controls across both Fold displays",
            "Private Camera authenticated capture, cancellation and space separation",
            "Test Edition fresh PIN and recovery key creation with required confirmation",
            "Test Edition encrypted archive import and independent Nova Space and Hidden restoration",
            "Test Edition restored opt-ins cannot activate Guardian, SMS, Home or reminder integration",
            "Test Edition separate app identity, no production updater handover or data interference",
        )
        val newChecks = ownerAcceptanceChecks.drop(52)
        assertEquals(additions, newChecks.map { it.title })
        assertEquals((52 until 52 + additions.size).toList(), newChecks.map { it.index })
        val report = JSONObject(ownerReportJson(107, emptyMap())).getJSONArray("checks")
        newChecks.forEach { check ->
            val row = report.getJSONObject(check.index)
            assertEquals("owner-${check.index + 1}", row.getString("id"))
            assertEquals("UNTESTED", row.getString("result"))
            assertEquals(check.category.name, row.getString("category"))
        }
        assertEquals(mapOf(51 to OwnerResult.PASS, 52 to OwnerResult.FAIL),
            ownerResultUpdate(mapOf(51 to OwnerResult.PASS), 52, OwnerResult.FAIL))
        val prior = mapOf(0 to OwnerResult.PASS, 75 to OwnerResult.FAIL)
        val restoredReport = JSONObject(ownerReportJson(107, prior)).getJSONArray("checks")
        assertEquals(84, restoredReport.length())
        assertEquals("PASS", restoredReport.getJSONObject(0).getString("result"))
        assertEquals("FAIL", restoredReport.getJSONObject(75).getString("result"))
        val supplementalCategories = listOf(
            OwnerTestCategory.GALLERY, OwnerTestCategory.PRIVACY, OwnerTestCategory.GALLERY,
            OwnerTestCategory.GALLERY, OwnerTestCategory.BACKUP_UPDATES, OwnerTestCategory.BACKUP_UPDATES,
            OwnerTestCategory.PRIVACY, OwnerTestCategory.BACKUP_UPDATES,
        )
        supplementalCategories.forEachIndexed { offset, category ->
            val row = restoredReport.getJSONObject(76 + offset)
            assertEquals("owner-${77 + offset}", row.getString("id"))
            assertEquals(category.name, row.getString("category"))
            assertEquals("UNTESTED", row.getString("result"))
        }
        assertEquals(prior + (83 to OwnerResult.PARTIAL), ownerResultUpdate(prior, 83, OwnerResult.PARTIAL))
        assertEquals(prior, ownerResultUpdate(prior + (83 to OwnerResult.PASS), 83, OwnerResult.UNTESTED))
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
