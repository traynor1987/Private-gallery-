package uk.co.traynor.privategallery.novaos2

import org.json.JSONArray
import org.json.JSONObject

internal enum class OwnerResult(val label: String) {
    PASS("Pass"), FAIL("Fail"), PARTIAL("Partial"), BLOCKED("Blocked"), SKIP("Skip"), UNTESTED("Untested"),
}

internal enum class OwnerTestCategory(val label: String) {
    LAUNCHER("Launcher"), AI("AI"), MESSAGING("Messaging"), PRIVACY("Privacy & Sanctuary"),
    GALLERY("Gallery & Vault"), DRIVING("Driving & Work"), DESKTOP("Desktop"),
    UTILITIES("Utilities"), BACKUP_UPDATES("Backup & Updates"), HEALTH("Health"),
}

internal data class OwnerAcceptanceCheck(val index: Int, val title: String, val category: OwnerTestCategory)

/** These indices are persisted. Never reorder or remove old rows; append new explicit checks. */
internal val ownerAcceptanceChecks = listOf(
    "Main WhatsApp capture" to OwnerTestCategory.MESSAGING,
    "Notification fingerprint unlock" to OwnerTestCategory.PRIVACY,
    "AI provider selector" to OwnerTestCategory.AI,
    "Nova Brain production connectivity" to OwnerTestCategory.AI,
    "Behaviour Insights" to OwnerTestCategory.AI,
    "Nova Lens" to OwnerTestCategory.LAUNCHER,
    "Health Connect" to OwnerTestCategory.HEALTH,
    "Storage Intelligence" to OwnerTestCategory.GALLERY,
    "Swipe-down destination" to OwnerTestCategory.LAUNCHER,
    "Home icon placement" to OwnerTestCategory.LAUNCHER,
    "YouTube Music widget" to OwnerTestCategory.LAUNCHER,
    "Sanctuary early exit" to OwnerTestCategory.PRIVACY,
    "Sanctuary restricted-app blocking" to OwnerTestCategory.PRIVACY,
    "Sanctuary automatic expiry" to OwnerTestCategory.PRIVACY,
    "Desktop activation and cover/inner insets" to OwnerTestCategory.DESKTOP,
    "Desktop icon movement" to OwnerTestCategory.DESKTOP,
    "Desktop exit and Home restoration" to OwnerTestCategory.DESKTOP,
    "Launcher app search" to OwnerTestCategory.LAUNCHER,
    "Trusted-contact history" to OwnerTestCategory.MESSAGING,
    "Duplicate conversations" to OwnerTestCategory.MESSAGING,
    "Notification routing and trusted previews" to OwnerTestCategory.MESSAGING,
    "Default Conversations view" to OwnerTestCategory.MESSAGING,
    "What’s Up Nova Mode" to OwnerTestCategory.MESSAGING,
    "Individual message selection" to OwnerTestCategory.MESSAGING,
    "Screenshot protection" to OwnerTestCategory.PRIVACY,
    "App Usage" to OwnerTestCategory.PRIVACY,
    "Fold layout transition" to OwnerTestCategory.LAUNCHER,
    "Shared Fold layout movement" to OwnerTestCategory.LAUNCHER,
    "Driving Mode landscape" to OwnerTestCategory.DRIVING,
    "Working Mode dashboard" to OwnerTestCategory.DRIVING,
    "Daily briefing" to OwnerTestCategory.AI,
    "Intelligence Insights" to OwnerTestCategory.AI,
    "Private briefing tab restoration" to OwnerTestCategory.AI,
    "Nova Calendar" to OwnerTestCategory.UTILITIES,
    "Visible Android Calendar events" to OwnerTestCategory.UTILITIES,
    "Nova Tasks" to OwnerTestCategory.UTILITIES,
    "Nova Notes" to OwnerTestCategory.UTILITIES,
    "Nova Files" to OwnerTestCategory.UTILITIES,
    "Contacts" to OwnerTestCategory.UTILITIES,
    "Clipboard" to OwnerTestCategory.UTILITIES,
    "Share Hub" to OwnerTestCategory.UTILITIES,
    "Health & Mind" to OwnerTestCategory.HEALTH,
    "Health feature inventory" to OwnerTestCategory.HEALTH,
    "Themes Studio" to OwnerTestCategory.LAUNCHER,
    "Utility resume from Recents" to OwnerTestCategory.UTILITIES,
    "Explicit Home launch and app reopen" to OwnerTestCategory.LAUNCHER,
    "Android back from Calendar" to OwnerTestCategory.UTILITIES,
    "Internal back and scroll restoration" to OwnerTestCategory.UTILITIES,
    "Launcher settings appearance" to OwnerTestCategory.LAUNCHER,
    "Independent Fold layouts" to OwnerTestCategory.LAUNCHER,
    "Encrypted backup progress and verified receipt" to OwnerTestCategory.BACKUP_UPDATES,
    "In-app updater download, verification and Android handover" to OwnerTestCategory.BACKUP_UPDATES,
    "Wave E offline model loading and sensitive photo detection" to OwnerTestCategory.GALLERY,
    "Wave E semantic photo search and result relevance" to OwnerTestCategory.GALLERY,
    "Wave E bulk selection, review and false-positive correction" to OwnerTestCategory.GALLERY,
    "Device Gallery to Nova Vault encrypted transfer and verified original removal" to OwnerTestCategory.GALLERY,
    "Device Gallery to Hidden Vault encrypted transfer with independent authentication" to OwnerTestCategory.GALLERY,
    "Nova Space to Hidden Vault encrypted transfer and source/destination integrity" to OwnerTestCategory.GALLERY,
    "Interrupted transfer, rollback and original recovery without data loss" to OwnerTestCategory.GALLERY,
    "Encrypted photo index and offline-only operation; no hidden-space disclosure" to OwnerTestCategory.PRIVACY,
    "Companion floating assistant visibility and explicit enable/disable" to OwnerTestCategory.AI,
    "Companion opt-in overlay and permission revocation" to OwnerTestCategory.PRIVACY,
    "Companion reminder creation, persistent notification and completion" to OwnerTestCategory.UTILITIES,
    "Guardian incoming-message local assessment and Nova-only summary/tag visibility" to OwnerTestCategory.MESSAGING,
    "Guardian adaptive cooldown recommendation, approval and expiration" to OwnerTestCategory.PRIVACY,
    "Sanctuary selective app/notification controls and explicit owner override" to OwnerTestCategory.PRIVACY,
    "AI provider choice, consent scope and no unapproved cloud request" to OwnerTestCategory.AI,
    "What’s Up direct message selection, date-range picker and omitted-source handling" to OwnerTestCategory.MESSAGING,
    "What’s Up exact approved excerpts, follow-up and stale-source denial" to OwnerTestCategory.MESSAGING,
    "What’s Up bottom provider navigation and account separation" to OwnerTestCategory.MESSAGING,
    "Nova Lens hold gesture, always-on controls and overlay permission revocation" to OwnerTestCategory.LAUNCHER,
    "Launcher cached icons and responsive Home/app return" to OwnerTestCategory.LAUNCHER,
    "Driving Mode direct app launch and no false lock while stationary" to OwnerTestCategory.DRIVING,
    "Driving Mode category navigation and Fold landscape layout" to OwnerTestCategory.DRIVING,
    "Nova Notification Centre screenshot policy and private preview protection" to OwnerTestCategory.PRIVACY,
    "Nova Notification Centre unread badges, acknowledgement and provider routing" to OwnerTestCategory.MESSAGING,
    "Wave E offline inference and result relevance on physical Fold ARM64" to OwnerTestCategory.GALLERY,
    "Photo review index retirement on lock, permission revocation and space exit" to OwnerTestCategory.PRIVACY,
    "Private Camera supported capture, flash and zoom controls across both Fold displays" to OwnerTestCategory.GALLERY,
    "Private Camera authenticated capture, cancellation and space separation" to OwnerTestCategory.GALLERY,
    "Test Edition fresh PIN and recovery key creation with required confirmation" to OwnerTestCategory.BACKUP_UPDATES,
    "Test Edition encrypted archive import and independent Nova Space and Hidden restoration" to OwnerTestCategory.BACKUP_UPDATES,
    "Test Edition restored opt-ins cannot activate Guardian, SMS, Home or reminder integration" to OwnerTestCategory.PRIVACY,
    "Test Edition separate app identity, no production updater handover or data interference" to OwnerTestCategory.BACKUP_UPDATES,
).mapIndexed { index, (title, category) -> OwnerAcceptanceCheck(index, title, category) }

internal fun ownerResultUpdate(previous: Map<Int, OwnerResult>, index: Int, result: OwnerResult): Map<Int, OwnerResult> {
    require(index in ownerAcceptanceChecks.indices)
    return if (result == OwnerResult.UNTESTED) previous - index else previous + (index to result)
}

/** Local triage of owner-recorded results; never generates results or sends a provider request. */
internal fun ownerNextChecksReport(build: Int, record: OwnerAcceptanceRecord): String = buildString {
    val priority = listOf(OwnerResult.FAIL, OwnerResult.PARTIAL, OwnerResult.BLOCKED, OwnerResult.SKIP, OwnerResult.UNTESTED)
    val ordered = priority.flatMap { result ->
        ownerAcceptanceChecks.filter { (record.results[it.index] ?: OwnerResult.UNTESTED) == result }.map { it to result }
    }
    appendLine("NovaOS Build $build · next owner checks")
    appendLine("Local review of recorded outcomes only. Not independent certification. No AI or network request.")
    appendLine(priority.joinToString(" · ") { result -> "${result.label} ${ordered.count { it.second == result }}" })
    if (ordered.isEmpty()) {
        appendLine("No incomplete owner outcomes are recorded. Independent certification is still separate.")
    } else {
        ordered.take(10).forEach { (check, result) ->
            val action = when (result) {
                OwnerResult.FAIL -> "Reproduce and record the observed failure."
                OwnerResult.PARTIAL -> "Retest the incomplete part."
                OwnerResult.BLOCKED -> "Identify the missing prerequisite before retesting."
                OwnerResult.SKIP -> "Review why it was skipped; a skip is not a pass."
                OwnerResult.UNTESTED -> "Run the check and record the actual result."
                OwnerResult.PASS -> error("Passed outcomes cannot be queued.")
            }
            appendLine("owner-${check.index + 1} · ${check.title} · ${result.label}")
            record.observations[check.index]?.let { appendLine("Recorded context: ${it.label}") }
            appendLine(action)
        }
        if (ordered.size > 10) appendLine("${ordered.size - 10} additional incomplete checks remain in the full list.")
    }
}

internal fun ownerReportPlain(build: Int, results: Map<Int, OwnerResult>): String = buildString {
    appendLine("NovaOS Build $build · owner test results")
    appendLine("Owner-recorded outcomes only. Untested is not a pass.")
    OwnerTestCategory.entries.forEach { category ->
        appendLine()
        appendLine("## ${category.label}")
        ownerAcceptanceChecks.filter { it.category == category }.forEach { check ->
            appendLine("${check.index + 1}. ${check.title} · ${(results[check.index] ?: OwnerResult.UNTESTED).label}")
        }
    }
}

internal fun ownerReportJson(build: Int, results: Map<Int, OwnerResult>): String =
    JSONObject().put("schema", 1).put("build", build).put("kind", "owner_acceptance")
        .put("checks", JSONArray().apply {
            ownerAcceptanceChecks.forEach { check ->
                put(JSONObject().put("index", check.index).put("id", "owner-${check.index + 1}")
                    .put("category", check.category.name).put("title", check.title)
                    .put("result", (results[check.index] ?: OwnerResult.UNTESTED).name))
            }
        }).toString(2)


/** Owner-selected, bounded context only; not an independent verification receipt. */
internal enum class OwnerObservation(val label: String) {
    FOLD_COVER("Physical Fold cover display"),
    FOLD_INNER("Physical Fold inner display"),
    OTHER_DEVICE("Other physical device"),
    SYNTHETIC_FIXTURE("Synthetic fixture"),
}

internal data class OwnerAcceptanceRecord(
    val results: Map<Int, OwnerResult> = emptyMap(),
    val observations: Map<Int, OwnerObservation> = emptyMap(),
)

private const val OWNER_EVIDENCE_KEY = "_evidence_v1"

internal fun readOwnerAcceptanceRecord(text: String?): OwnerAcceptanceRecord {
    if (text == null) return OwnerAcceptanceRecord()
    val json = JSONObject(text)
    val results = ownerAcceptanceChecks.indices.mapNotNull { index ->
        val result = OwnerResult.entries.firstOrNull { it.name == json.optString(index.toString()) }
        result?.takeUnless { it == OwnerResult.UNTESTED }?.let { index to it }
    }.toMap()
    val evidence = json.optJSONObject(OWNER_EVIDENCE_KEY)
    val observations = results.mapNotNull { (index, result) ->
        val row = evidence?.optJSONObject(index.toString()) ?: return@mapNotNull null
        if (row.optString("result") != result.name) return@mapNotNull null
        OwnerObservation.entries.firstOrNull { it.name == row.optString("context") }?.let { index to it }
    }.toMap()
    return OwnerAcceptanceRecord(results, observations)
}

/** Existing persisted numeric keys are unchanged; optional context is additive. */
internal fun ownerAcceptanceRecordJson(record: OwnerAcceptanceRecord): String = JSONObject().apply {
    val evidence = JSONObject()
    ownerAcceptanceChecks.forEach { check ->
        val result = record.results[check.index]?.takeUnless { it == OwnerResult.UNTESTED }
        if (result != null) {
            put(check.index.toString(), result.name)
            record.observations[check.index]?.let { observation ->
                evidence.put(check.index.toString(), JSONObject()
                    .put("result", result.name).put("context", observation.name))
            }
        }
    }
    if (evidence.length() != 0) put(OWNER_EVIDENCE_KEY, evidence)
}.toString()

internal fun ownerRecordResult(previous: OwnerAcceptanceRecord, index: Int, result: OwnerResult): OwnerAcceptanceRecord {
    val results = ownerResultUpdate(previous.results, index, result)
    val observations = if (result == OwnerResult.UNTESTED || previous.results[index] != result)
        previous.observations - index else previous.observations
    return OwnerAcceptanceRecord(results, observations)
}

internal fun ownerRecordObservation(previous: OwnerAcceptanceRecord, index: Int,
    observation: OwnerObservation?): OwnerAcceptanceRecord {
    require(index in ownerAcceptanceChecks.indices)
    val current = previous.results[index]
    if (current == null || current == OwnerResult.UNTESTED) return previous
    return previous.copy(observations = if (observation == null) previous.observations - index
        else previous.observations + (index to observation))
}

/** Local report contains only fixed catalogue labels, enum values and build metadata. */
internal fun ownerEvidenceMarkdown(build: Int, sourceBuild: Int, testEdition: Boolean,
    record: OwnerAcceptanceRecord): String = buildString {
    appendLine("# NovaOS owner acceptance · Build $build")
    appendLine()
    appendLine("- Source build: $sourceBuild")
    appendLine("- Edition: ${if (testEdition) "Test Edition" else "Ordinary"}")
    appendLine("- Owner-recorded only; neither results nor context are independently verified.")
    appendLine("- No commit SHA, device identity, certification, or signing receipt is asserted.")
    appendLine("- Untested is not a pass. An unspecified context is not evidence of a physical test.")
    appendLine()
    appendLine("## Summary")
    OwnerResult.entries.forEach { result ->
        val count = ownerAcceptanceChecks.count { (record.results[it.index] ?: OwnerResult.UNTESTED) == result }
        appendLine("- ${result.label}: $count")
    }
    appendLine()
    OwnerTestCategory.entries.forEach { category ->
        appendLine("## ${category.label}")
        appendLine()
        appendLine("| Stable ID | Check | Owner result | Owner-selected context |")
        appendLine("|---|---|---|---|")
        ownerAcceptanceChecks.filter { it.category == category }.forEach { check ->
            val result = record.results[check.index] ?: OwnerResult.UNTESTED
            val context = if (result == OwnerResult.UNTESTED) "Not recorded"
                else record.observations[check.index]?.label ?: "Not specified"
            appendLine("| owner-${check.index + 1} | ${check.title} | ${result.label} | $context |")
        }
        appendLine()
    }
}
