package btcrenaud.puzzle

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PuzzleServiceMirrorTest {

    private val puzzleId = "puzzle_test_shared"
    private val actor = UUID.randomUUID()
    private val mate = UUID.randomUUID()

    @Test
    fun `a mate receives the progress and the mistakes of the actor`() {
        val service = PuzzleService()
        service.applyResult(actor, puzzleId, PuzzleResult.STEP_CORRECT, false, 0, 3, 1_000L)
        service.applyResult(actor, puzzleId, PuzzleResult.WRONG, false, 0, 3, 1_100L)

        val newlySolved = service.mirrorProgression(actor, mate, puzzleId)

        assertFalse(newlySolved)
        assertEquals(1, service.getState(mate, puzzleId).progress)
        assertEquals(1, service.getState(mate, puzzleId).wrongAttempts)
    }

    @Test
    fun `solving for the actor solves the mate and reports it once`() {
        val service = PuzzleService()
        service.applyResult(actor, puzzleId, PuzzleResult.COMPLETED, false, 0, 3, 2_000L)

        assertTrue(service.mirrorProgression(actor, mate, puzzleId))
        assertTrue(service.isSolved(mate, puzzleId))
        assertFalse(service.mirrorProgression(actor, mate, puzzleId), "a mate already solved is not announced twice")
    }

    @Test
    fun `a solved mate keeps its solved state when the actor was reset`() {
        val service = PuzzleService()
        service.applyResult(mate, puzzleId, PuzzleResult.COMPLETED, false, 0, 3, 1_000L)
        service.applyResult(actor, puzzleId, PuzzleResult.STEP_CORRECT, false, 0, 3, 2_000L)

        service.mirrorProgression(actor, mate, puzzleId)

        assertTrue(service.isSolved(mate, puzzleId))
        assertEquals(3, service.getState(mate, puzzleId).progress)
    }

    @Test
    fun `a wrong reset is mirrored with its cooldown`() {
        val service = PuzzleService()
        val now = 5_000L
        service.applyResult(actor, puzzleId, PuzzleResult.STEP_CORRECT, true, 4, 3, now)
        service.applyResult(actor, puzzleId, PuzzleResult.WRONG_RESET, true, 4, 3, now + 10)

        service.mirrorProgression(actor, mate, puzzleId)

        assertEquals(0, service.getState(mate, puzzleId).progress)
        assertTrue(service.isOnCooldown(mate, puzzleId, now + 20))
    }

    @Test
    fun `mirroring without any actor state or onto oneself changes nothing`() {
        val service = PuzzleService()

        assertFalse(service.mirrorProgression(actor, mate, puzzleId))
        assertEquals(null, service.getExistingState(mate, puzzleId))

        service.applyResult(actor, puzzleId, PuzzleResult.COMPLETED, false, 0, 3, 1_000L)
        assertFalse(service.mirrorProgression(actor, actor, puzzleId))
    }

    @Test
    fun `marking solved for a returning mate fires once and records no solve`() {
        val service = PuzzleService()

        assertTrue(service.markSolved(mate, puzzleId, 3, 1_000L))
        assertFalse(service.markSolved(mate, puzzleId, 3, 2_000L))
        assertTrue(service.isSolved(mate, puzzleId))
        assertEquals(3, service.getState(mate, puzzleId).progress)
        assertEquals(0, service.getStats(mate, puzzleId).solves)
    }

    @Test
    fun `mirroring leaves the personal statistics of the mate alone`() {
        val service = PuzzleService()
        service.applyResult(actor, puzzleId, PuzzleResult.COMPLETED, false, 0, 3, 1_000L)

        service.mirrorProgression(actor, mate, puzzleId)

        assertEquals(0, service.getStats(mate, puzzleId).solves)
        assertEquals(1, service.getStats(actor, puzzleId).solves)
    }
}
