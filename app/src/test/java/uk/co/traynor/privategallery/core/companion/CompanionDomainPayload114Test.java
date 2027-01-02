package uk.co.traynor.privategallery.core.companion;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompanionDomainPayload114Test {
    @Test public void domainBindingIsIndependentAndNeverAutomaticallySubmits() {
        var domain = CompanionConsentScope.PRIMARY_NOTES;
        assertTrue(domain.bindingMaterial("7").endsWith("|7"));
        assertNull(domain.bindingMaterial(null));
        assertNull(domain.bindingMaterial("7:fake"));
        assertFalse(domain.bindingMaterial("7").equals(CompanionConsentScope.PRIMARY_CALENDAR.bindingMaterial("7")));
        assertFalse(domain.allowsAutomatic("ALWAYS_ALLOW", true));
        assertFalse(domain.allowsAutomatic("ALLOW_ONE_HOUR", true));
    }

    @Test public void boundedDisclosureContainsOnlyApprovedSingleDomainRecords() {
        String prompt = CompanionDomainPayload.build(CompanionConsentScope.PRIMARY_NOTES, "Summarise this",
                List.of("Fictional note", "A".repeat(1200), "Third note"), 4096);
        assertTrue(prompt.contains("Fictional note"));
        assertTrue(prompt.contains("[truncated]"));
        assertTrue(prompt.contains("Third note"));
        assertTrue(prompt.length() <= 4096);
        assertFalse(prompt.contains("A".repeat(1000)));
        assertNull(CompanionDomainPayload.build(CompanionConsentScope.CHAT,"Q",List.of("record"),4096));
        assertNull(CompanionDomainPayload.build(CompanionConsentScope.CAPTURED_CONTEXT,"Q",List.of("record"),4096));
    }

    @Test public void invalidUnicodeCannotCreateUnreviewedInvisiblePayload() {
        String prompt = CompanionDomainPayload.build(CompanionConsentScope.PRIMARY_REMINDERS,
                "Q", List.of("abc\u202Exyz\u0000ok"), 4096);
        assertTrue(prompt.contains("abc xyz ok"));
        assertFalse(prompt.contains("\u202E"));
        assertFalse(prompt.contains("\u0000"));
        assertNull(CompanionDomainPayload.build(CompanionConsentScope.PRIMARY_NOTES,"",List.of("record"),4096));
    }
}
