package uk.co.traynor.privategallery.core.companion;

/** Distinct disclosure domains. A legacy chat grant can never admit captured records. */
public enum CompanionConsentScope {
    CHAT("owner-entered-question-and-exact-provider-approved-cloud-context-v1",
         "companion-cloud-consent-v1", "nova_companion_cloud_consent"),
    CAPTURED_CONTEXT("owner-requested-authorised-captured-conversation-context-v1",
         "companion-captured-context-consent-v1", "nova_companion_captured_context_consent"),
    GUARDIAN_SUMMARY("companion-guardian-summary-only-v1", "companion-guardian-cloud-v1", "nova_companion_guardian_cloud"),
    PRIMARY_REMINDERS("companion-primary-reminders-review-v1", "companion-reminders-cloud-v1", "nova_companion_reminders_cloud"),
    PRIMARY_TASKS("companion-primary-tasks-review-v1", "companion-tasks-cloud-v1", "nova_companion_tasks_cloud"),
    PRIMARY_NOTES("companion-primary-notes-review-v1", "companion-notes-cloud-v1", "nova_companion_notes_cloud"),
    PRIMARY_CALENDAR("companion-primary-calendar-review-v1", "companion-calendar-cloud-v1", "nova_companion_calendar_cloud");

    public final String id;
    public final String credentialId;
    public final String preferencesName;
    CompanionConsentScope(String id, String credentialId, String preferencesName) {
        this.id = id; this.credentialId = credentialId; this.preferencesName = preferencesName;
    }

    public String bindingMaterial(String authority) {
        if (this == CHAT) return id;
        if (this != CAPTURED_CONTEXT) {
            // Domain permission is independent of capture; exact signed-in Primary authority
            // and record equality must additionally be checked at every transport boundary.
            return authority != null && authority.matches("[0-9]{1,19}") ? id + "|" + authority : null;
        }
        // Local grant revision, durable capture-policy revision and hashed current source identity.
        if (authority == null || !authority.matches("[0-9]{1,19}:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}:[0-9a-f]{64}")) return null;
        // The record ID stays decodable, but old latest-only bindings can no longer
        // authorize named/source-selected context. A new exact review grants the new scope.
        return id + "|named-and-source-selected-v2|" + authority;
    }

    public boolean allowsAutomatic(String status, boolean explicitOwnerRequest) {
        return this == CAPTURED_CONTEXT && explicitOwnerRequest &&
               ("ALWAYS_ALLOW".equals(status) || "ALLOW_ONE_HOUR".equals(status));
    }
}
