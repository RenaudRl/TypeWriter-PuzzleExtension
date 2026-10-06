package btcrenaud.puzzle

import btcrenaud.puzzle.artifact.PuzzleArtifactData
import btcrenaud.puzzle.artifact.PuzzleArtifactEntry
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Group resolution of shared puzzles, driven the way the adapter drives it: an accepted COMPLETED goes
 * through [PuzzleService.resolveSharedSolve], every other member through [PuzzleService.syncWithGroup]
 * (online mate after the solve, join, reaching the puzzle). A delivered round stands for the
 * completion message, `onComplete` and the chain step; `creditsFact` for the single fact write.
 */
class SharedPuzzleGroupTest {

    private val amount = 3
    private val group = "party-1"
    private val puzzleA = "puzzle_a"
    private val puzzleB = "puzzle_b"
    private val keyA = SharedPuzzleKey(puzzleA, group)
    private val keyB = SharedPuzzleKey(puzzleB, group)
    private val actor = UUID.randomUUID()
    private val mate = UUID.randomUUID()

    private fun PuzzleService.solve(member: UUID, key: SharedPuzzleKey = keyA): SharedSolve? {
        val accepted = applyResult(member, key.puzzleId, PuzzleResult.COMPLETED, false, 0, amount, 1_000L)
        return if (accepted) resolveSharedSolve(key, member, amount, 1_000L) else null
    }

    /** What a disconnect or a death does to the per-player state. */
    private fun PuzzleService.dropSession(member: UUID) = clearPlayerState(member)

    @Test
    fun `the solver credits the fact and gets its completion once`() {
        val service = PuzzleService()

        val solve = service.solve(actor)

        assertEquals(SharedSolve(creditsFact = true, solverOwedRound = 1L), solve)
        assertNull(service.syncWithGroup(keyA, actor, amount), "the solver is not rewarded a second time")
    }

    @Test
    fun `an online mate is aligned and claims its completion exactly once`() {
        val service = PuzzleService()
        service.solve(actor)

        assertEquals(1L, service.syncWithGroup(keyA, mate, amount))
        assertNull(service.syncWithGroup(keyA, mate, amount))
        assertTrue(service.isSolved(mate, puzzleA))
        assertEquals(0, service.getStats(mate, puzzleA).solves, "the mate did not solve it themselves")
    }

    @Test
    fun `a member away during the solve gets it once on return, never on later reconnections or deaths`() {
        val service = PuzzleService()
        service.solve(actor)

        assertEquals(1L, service.syncWithGroup(keyA, mate, amount), "first return: the missed completion")
        repeat(3) {
            service.dropSession(mate)
            assertFalse(service.isSolved(mate, puzzleA))

            assertNull(service.syncWithGroup(keyA, mate, amount), "reconnection #$it must not reward again")
            assertTrue(service.isSolved(mate, puzzleA), "the group solve still shows after reconnection #$it")
        }
    }

    @Test
    fun `the solver reconnecting is aligned without a second reward`() {
        val service = PuzzleService()
        service.solve(actor)
        service.dropSession(actor)

        assertNull(service.syncWithGroup(keyA, actor, amount))
        assertTrue(service.isSolved(actor, puzzleA))
    }

    @Test
    fun `a stale member solving again after losing its session neither credits the fact nor is rewarded`() {
        val service = PuzzleService()
        service.solve(actor)
        service.syncWithGroup(keyA, mate, amount)
        service.dropSession(mate)

        val again = service.solve(mate)

        assertEquals(SharedSolve(creditsFact = false, solverOwedRound = null), again)
    }

    @Test
    fun `two members finishing at once on different threads resolve the group once`() {
        repeat(RACE_ROUNDS) { round ->
            val service = PuzzleService()
            val factCredits = AtomicInteger()
            val deliveries = mapOf(actor to AtomicInteger(), mate to AtomicInteger())
            val barrier = CyclicBarrier(2)
            val done = CountDownLatch(2)
            val pool = Executors.newFixedThreadPool(2)

            listOf(actor to mate, mate to actor).forEach { (self, other) ->
                pool.execute {
                    try {
                        barrier.await(5, TimeUnit.SECONDS)
                        val solve = service.solve(self)
                        if (solve?.creditsFact == true) factCredits.incrementAndGet()
                        if (solve?.solverOwedRound != null) deliveries.getValue(self).incrementAndGet()
                        // The winner reaches its mate on the mate's own thread; here, right away.
                        if (service.syncWithGroup(keyA, other, amount) != null) deliveries.getValue(other).incrementAndGet()
                    } finally {
                        done.countDown()
                    }
                }
            }
            assertTrue(done.await(10, TimeUnit.SECONDS), "race round $round did not finish")
            pool.shutdownNow()

            assertEquals(1, factCredits.get(), "race round $round: fact credited ${factCredits.get()} times")
            assertEquals(1, deliveries.getValue(actor).get(), "race round $round: actor rewards")
            assertEquals(1, deliveries.getValue(mate).get(), "race round $round: mate rewards")
            assertEquals(GroupResolution(round = 1L, resolved = true), service.sharedResolutions.resolution(keyA))
        }
    }

    @Test
    fun `two shared puzzles on the same fact and group do not contaminate each other`() {
        val service = PuzzleService()
        service.solve(actor, keyA)

        assertNull(service.syncWithGroup(keyB, mate, amount))
        assertFalse(service.isSolved(mate, puzzleB), "solving A must not mark B solved")

        val solveB = service.solve(mate, keyB)
        assertEquals(SharedSolve(creditsFact = true, solverOwedRound = 1L), solveB, "B credits its own amount")
    }

    @Test
    fun `a reopened puzzle is solved, credited and rewarded once per round`() {
        val service = PuzzleService()
        service.solve(actor)
        service.syncWithGroup(keyA, mate, amount)

        service.reopenShared(keyA, listOf(actor, mate))

        assertFalse(service.isSolved(actor, puzzleA))
        assertFalse(service.isSolved(mate, puzzleA))
        assertNull(service.syncWithGroup(keyA, mate, amount), "nothing new is owed while the round is open")

        val second = service.solve(mate)
        assertEquals(SharedSolve(creditsFact = true, solverOwedRound = 2L), second)
        assertEquals(2L, service.syncWithGroup(keyA, actor, amount))
        assertNull(service.syncWithGroup(keyA, actor, amount))
    }

    @Test
    fun `an offline member whose saved state predates a reopen comes back unsolved`() {
        val service = PuzzleService()
        service.solve(actor)
        service.syncWithGroup(keyA, mate, amount)

        service.reopenShared(keyA, listOf(actor))

        assertTrue(service.isSolved(mate, puzzleA), "offline: their loaded state is untouched")
        assertNull(service.syncWithGroup(keyA, mate, amount), "round 1 was already delivered")
        assertFalse(service.isSolved(mate, puzzleA), "back: aligned with the reopened group")
    }

    @Test
    fun `rounds missed while away are delivered as one completion`() {
        val service = PuzzleService()
        service.solve(actor)
        service.reopenShared(keyA, listOf(actor))
        service.solve(actor)

        assertEquals(2L, service.syncWithGroup(keyA, mate, amount))
        assertNull(service.syncWithGroup(keyA, mate, amount))
    }

    @Test
    fun `the group resolution and deliveries survive a save and a restart`() {
        val before = PuzzleService()
        before.solve(actor)

        val json = PuzzleArtifactEntry.json.encodeToString(
            PuzzleArtifactData.serializer(),
            PuzzleArtifactData(sharedResolutions = before.sharedResolutions.snapshot().map { it.toSerialized() }),
        )
        val loaded = PuzzleArtifactEntry.json.decodeFromString(PuzzleArtifactData.serializer(), json).migrateToCurrent()
        val after = PuzzleService()
        after.sharedResolutions.restore(loaded.sharedResolutions.mapNotNull { it.toRecord() })

        assertTrue(after.sharedResolutions.isResolved(keyA))
        assertNull(after.syncWithGroup(keyA, actor, amount), "the solver was already rewarded before the restart")
        assertEquals(1L, after.syncWithGroup(keyA, mate, amount), "the offline mate is still owed")
    }

    @Test
    fun `an artifact written before shared resolutions existed still loads`() {
        val legacy = """{"schemaVersion":2,"states":{},"stats":{}}"""

        val data = PuzzleArtifactEntry.json.decodeFromString(PuzzleArtifactData.serializer(), legacy)

        assertTrue(data.sharedResolutions.isEmpty())
    }

    @Test
    fun `an unreadable stored record is dropped, not fatal`() {
        val blankGroup = PuzzleArtifactData.SerializedSharedResolution(puzzleId = puzzleA, groupId = "", round = 1, resolved = true)
        val resolvedWithoutRound = PuzzleArtifactData.SerializedSharedResolution(puzzleId = puzzleA, groupId = group, round = 0, resolved = true)

        assertNull(blankGroup.toRecord())
        assertNull(resolvedWithoutRound.toRecord())
    }

    @Test
    fun `member alignment follows the group resolution`() {
        val never = GroupResolution()
        val resolved = GroupResolution(round = 1L, resolved = true)
        val reopened = GroupResolution(round = 1L, resolved = false)

        assertEquals(MemberAlignment.MARK_SOLVED, resolved.alignmentFor(memberSolved = false))
        assertEquals(MemberAlignment.UNCHANGED, resolved.alignmentFor(memberSolved = true))
        assertEquals(MemberAlignment.CLEAR_SOLVED, reopened.alignmentFor(memberSolved = true))
        assertEquals(MemberAlignment.UNCHANGED, reopened.alignmentFor(memberSolved = false))
        assertEquals(MemberAlignment.UNCHANGED, never.alignmentFor(memberSolved = true), "a solve from before the group is kept")
    }

    private companion object {
        const val RACE_ROUNDS = 300
    }
}
