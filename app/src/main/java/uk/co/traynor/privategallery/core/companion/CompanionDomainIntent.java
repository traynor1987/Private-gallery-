package uk.co.traynor.privategallery.core.companion;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Anchored, read-only domain requests. This classifier grants no authority and does
 * not read any data. Unknown, write, export and cross-domain requests are not matched. */
final class CompanionDomainIntent {
    enum Domain { REMINDERS, TASKS, CALENDAR, NOTES, GUARDIAN }

    private static final Pattern ANALYSIS = Pattern.compile(
        "^(?:(?:can|could|would) you )?(?:analy[sz]e|summari[sz]e|explain|review|interpret|" +
        "help me (?:with|organise|organize|prioriti[sz]e|plan|understand)|" +
        "what (?:is|are) important in|what do i need to know about|" +
        "what should i (?:prioriti[sz]e|focus on|do first) (?:in|from|on)|" +
        "give me (?:a |an )?(?:summary|overview|breakdown) of|" +
        "tell me (?:about|what is important in)|" +
        "how should i (?:prioriti[sz]e|organise|organize|plan)) " +
        "(?:my |the |recent )?(reminders|tasks|calendar|notes|guardian(?: warnings| assessments| summary)?)" +
        "(?: (?:for )?(?:today|tomorrow))?$");

    static Domain match(String normalized) {
        Matcher matcher = ANALYSIS.matcher(normalized);
        if (!matcher.matches()) return null;
        String domain = matcher.group(1);
        return domain.startsWith("guardian") ? Domain.GUARDIAN : Domain.valueOf(domain.toUpperCase(Locale.ROOT));
    }

    private CompanionDomainIntent() {}
}
