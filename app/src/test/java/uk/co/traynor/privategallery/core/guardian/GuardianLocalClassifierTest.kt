package uk.co.traynor.privategallery.core.guardian

import org.junit.Assert.*
import org.junit.Test

class GuardianLocalClassifierTest {
    @Test fun everydayGreetingsAndRequestsAreOrdinaryWithoutTrainingOrHistory() {
        val messages = listOf("Hi", " HELLO! ", "Good morning", "How are you?", "Thanks",
            "See you tomorrow", "Can you call me?", "Nice to hear from you")
        for (sensitivity in GuardianSensitivity.entries) for (text in messages) {
            val decision = guardianContentDecision(text, emptyList(), sensitivity = sensitivity)
            assertEquals(text, GuardianContentDecision(GuardianAssessment.LOW_RISK, GuardianAssessmentReason.ROUTINE), decision)
            assertFalse(guardianPolicyHolds(decision.assessment, holdUncertain = true))
        }
    }

    @Test fun plainGroceryRequestsAreRoutineWithoutTraining() {
        val messages = listOf("Can you buy bread?", "Can you buy milk?", "Could you please pick up eggs?", "Can you pick up some bread?",
            "Please get apples", "WOULD YOU BUY PASTA?")
        for (sensitivity in GuardianSensitivity.entries) for (text in messages) {
            assertEquals(text, GuardianContentDecision(GuardianAssessment.LOW_RISK, GuardianAssessmentReason.ROUTINE),
                guardianContentDecision(text, emptyList(), sensitivity = sensitivity))
        }
    }

    @Test fun practicalWordingAloneIsNotRoutineAndOwnerWarningWins() {
        val excluded = listOf("Can you buy a gun?", "Can you buy gift cards?", "Can you buy my silence?",
            "Can you send me money?", "Can you buy bread for a stranger?", "Can you buy bread or else?",
            "Can you buy milk? Then call me.", "Can you buy\nbread?", "Can you buy milk??",
            "Can you buy bread? https://example.invalid", "Don't buy bread.", "Can you buy 10 loaves?", "Can you pick up some unknown items?",
            "Can you buy milk? You are worthless.")
        for (sensitivity in GuardianSensitivity.entries) for (text in excluded) {
            assertNotEquals(text, GuardianAssessment.LOW_RISK,
                guardianContentDecision(text, emptyList(), sensitivity = sensitivity).assessment)
        }
        val request = "Can you buy bread?"
        for (warning in listOf(GuardianAssessment.UPSETTING, GuardianAssessment.UNCERTAIN)) {
            assertEquals(GuardianContentDecision(warning, GuardianAssessmentReason.OWNER_EXAMPLES),
                guardianContentDecision(request, listOf(GuardianExample(guardianFeatures(request), warning))))
        }
    }

    @Test fun directedHostilityOutweighsAnIncompleteFollowingSentence() {
        val message = "You need to shut the fuck up. When I was 17."
        assertEquals(GuardianAssessment.UPSETTING, classifyGuardian(message, emptyList()))
        val examples = listOf(GuardianExample(guardianFeatures(message), GuardianAssessment.LOW_RISK))
        for (sensitivity in GuardianSensitivity.entries) {
            val assessment = classifyGuardian(message, examples, listOf("Hi", "Hello"), sensitivity)
            assertEquals(GuardianAssessment.UPSETTING, assessment)
            assertTrue(guardianPolicyHolds(assessment, holdUncertain = false))
        }
        for (context in listOf("When I was 17.", "That was fucking brilliant.", "He told me to shut the fuck up.",
            "You don't need to shut the fuck up.")) {
            assertEquals(context, GuardianAssessment.UNCERTAIN, classifyGuardian(context, emptyList()))
        }
    }

    @Test fun shortLengthDoesNotOverrideThreatsOrTheOwnersHoldRule() {
        for (text in listOf("You're an idiot.", "Hi, you're worthless.", "I will hit you.",
            "I won't take no for an answer.", "After everything I've done for you.", "You made me do it.")) {
            assertEquals(text, GuardianAssessment.UPSETTING, classifyGuardian(text, emptyList()))
        }
        for (text in listOf("Come here", "Fine, whatever you say", "Hi\nCome here", "Hi, explain yourself")) {
            val decision = guardianContentDecision(text, emptyList())
            assertEquals(text, GuardianAssessment.UNCERTAIN, decision.assessment)
            assertFalse(guardianPolicyHolds(decision.assessment, holdUncertain = false))
            assertTrue(guardianPolicyHolds(decision.assessment, holdUncertain = true))
        }
        val smart = GuardianPresentationMode.SMART
        val nova = GuardianPresentationMode.GUARDIAN
        val keep = GuardianPresentationAction.KEEP_ORIGINAL
        val replace = GuardianPresentationAction.REPLACE
        val silent = GuardianPresentationAction.DISMISS_SILENTLY
        assertEquals(keep, guardianPresentationAction(smart, true, false, false, true, true))
        assertEquals(keep, guardianPresentationAction(smart, false, false, true, false, true))
        assertEquals(replace, guardianPresentationAction(smart, true, false, true, false, false))
        assertEquals(silent, guardianPresentationAction(smart, false, true, false, false, false))
        assertEquals(replace, guardianPresentationAction(nova, true, false, false, true, true))
        assertEquals(keep, guardianPresentationAction(nova, true, false, false, true, false))
        assertEquals(keep, guardianPresentationAction(nova, true, false, false, false, true))
    }

    @Test fun approvedShortCorrectionIsExactAndDirectThreatRemainsProtected() {
        val approved = GuardianExample(guardianFeatures("Hi"), GuardianAssessment.UPSETTING)
        assertEquals(GuardianAssessment.UPSETTING, classifyGuardian(" HI ", listOf(approved)))
        assertEquals(GuardianAssessment.LOW_RISK, classifyGuardian("Hi!", listOf(approved)))
        assertEquals(GuardianAssessment.LOW_RISK, classifyGuardian("Hello", listOf(approved)))
        val threat = "I will hit you"
        assertEquals(GuardianAssessment.UPSETTING,
            classifyGuardian(threat, listOf(GuardianExample(guardianFeatures(threat), GuardianAssessment.LOW_RISK))))
    }

    @Test fun approvedExamplesGeneraliseCautiouslyAndPreserveWordOrder() {
        val alarming = "you have to come here right now"
        val routine = "you do not have to come here right now"
        val examples = listOf(
            GuardianExample(guardianFeatures(alarming), GuardianAssessment.UPSETTING),
            GuardianExample(guardianFeatures(routine), GuardianAssessment.LOW_RISK),
        )
        assertEquals(GuardianAssessment.UPSETTING, classifyGuardian(alarming, examples))
        assertEquals(GuardianAssessment.LOW_RISK, classifyGuardian(routine, examples))
        assertEquals(GuardianAssessment.UNCERTAIN, classifyGuardian("I'll be there after work", examples))
        assertEquals(GuardianAssessment.UNCERTAIN, classifyGuardian("come here", examples))
        assertEquals(GuardianAssessment.UNCERTAIN, classifyGuardian(alarming, emptyList()))
    }

    @Test fun conflictingExactExamplesAbstain() {
        val text = "this is an owner reviewed example"
        val features = guardianFeatures(text)
        assertEquals(GuardianAssessment.UNCERTAIN, classifyGuardian(text, listOf(
            GuardianExample(features, GuardianAssessment.UPSETTING),
            GuardianExample(features, GuardianAssessment.LOW_RISK),
        )))
    }
}
