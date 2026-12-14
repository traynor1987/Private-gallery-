package uk.co.traynor.privategallery.core.guardian

/** Descriptive, optional advice only. Never a classifier input or a permission to reveal. */
internal fun personalImpactAdvice(
    settings: PersonalImpactSettings, reports: List<ConversationImpactReport>,
    conversation: String, capturedAt: Long,
): List<String> {
    if (!settings.collect || !settings.learn) return emptyList()
    val previous = priorConversationImpact(
        reports.filter { it.conversation == conversation && !it.feedback.excluded },
        capturedAt, capturedAt,
    )
    val summary = summarizePersonalImpact(previous)
    return buildList {
        when (predictPersonalImpact(settings, previous)) {
            MessageImpact.UPSETTING -> add("You usually found earlier messages here upsetting. You can take a break before replying.")
            MessageImpact.NEUTRAL -> add("You usually described earlier messages here as neutral.")
            MessageImpact.FINE -> add("You usually felt fine about earlier messages here.")
            null -> Unit
        }
        addAll(personalImpactSuggestions(settings, summary))
        if (summary.warningAnswers >= 3 && summary.useful * 2 > summary.warningAnswers) {
            add("Warnings helped you in ${summary.useful} of ${summary.warningAnswers} earlier yes/no answers here.")
        }
        if (summary.falseNegatives >= 3 && summary.falseNegatives > summary.falsePositives) {
            add("You reported ${summary.falseNegatives} missed warnings here. A low estimate can miss context.")
        }
    }
}

internal fun GuardianInboxRow.wordingExplanation(): String {
    val cues = patterns.orEmpty()
    return when {
        NovaBrainPattern.THREAT in cues -> "The wording may contain a threat. Guardian cannot establish intent."
        NovaBrainPattern.HOSTILE_COMMAND in cues || NovaBrainPattern.INSULT in cues ->
            "The wording sounds harsh. Only you can say whether it was upsetting."
        partialCapture == true -> "Only part of this message was captured. Missing context can change its meaning."
        assessmentReason == GuardianAssessmentReason.OWNER_EXAMPLES && assessment == GuardianAssessment.UNCERTAIN ->
            "Local examples leave this uncertain. Similar phrasing can mean different things."
        assessmentReason == GuardianAssessmentReason.OWNER_EXAMPLES ->
            "The wording resembles examples you approved. Your experience can still be different."
        assessmentReason == GuardianAssessmentReason.ROUTINE -> "This resembles an ordinary greeting, reply or request."
        assessmentReason == GuardianAssessmentReason.CONCERNING_CUE ->
            "Some wording suggests pressure or conflict. The effect on you may vary."
        else -> "There is too little information to judge the tone confidently."
    }
}
