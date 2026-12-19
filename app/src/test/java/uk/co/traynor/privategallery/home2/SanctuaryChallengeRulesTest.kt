package uk.co.traynor.privategallery.home2

import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.arcade.SudokuGame
import uk.co.traynor.privategallery.core.arcade.SudokuSolver

class SanctuaryChallengeRulesTest {
    @Test fun combinedChallengesRequireEveryEnabledStep() {
        val rules = SanctuaryChallenges(SanctuarySudoku.MEDIUM, pin = true, hold = true)
        assertFalse(rules.passed(false, true, true))
        assertFalse(rules.passed(true, false, true))
        assertFalse(rules.passed(true, true, false))
        assertTrue(rules.passed(true, true, true))
        assertTrue(SanctuaryChallenges().passed(false, false, false))
    }

    @Test fun restoredDraftAndExtraPhraseCannotSkipChallenges() {
        val valid = "1" + "0".repeat(80)
        assertEquals(valid, sanctuarySudokuDraft(valid))
        assertEquals("0".repeat(81), sanctuarySudokuDraft("invalid"))
        val rules = SanctuaryChallenges(SanctuarySudoku.EASY, extraPhrase = "I am ready")
        assertFalse(rules.passed(true, false, false, "I am Ready"))
        assertFalse(rules.passed(false, false, false, "I am ready"))
        assertTrue(rules.passed(true, false, false, "I am ready"))
    }

    @Test fun manualExitProofRequiresAllStepsExactAttemptAndLiveSession() {
        val proof = SanctuaryManualExitProof("session-a", 7, true, true, true)
        assertTrue(proof.permits("session-a", 7, true))
        assertFalse(proof.copy(pinVerified = false).permits("session-a", 7, true))
        assertFalse(proof.copy(holdVerified = false).permits("session-a", 7, true))
        assertFalse(proof.copy(optionalChallengesPassed = false).permits("session-a", 7, true))
        assertFalse(proof.permits("session-a", 7, false))
        assertFalse(proof.permits("session-a", 8, true))
        assertFalse(proof.permits("session-b", 7, true))
        assertFalse(proof.permits(null, 7, true))
    }

    @Test fun everyOfferedDifficultyHasAUniqueSolution() {
        for (difficulty in 0..2) {
            val puzzle = SudokuGame.create(difficulty, 42)
            assertEquals(1, SudokuSolver.count(puzzle.givens(), 2))
            assertFalse(sanctuarySudokuSolved(puzzle, "0".repeat(81)))
            assertTrue(sanctuarySudokuSolved(puzzle, puzzle.solution().joinToString("")))
        }
    }
}
