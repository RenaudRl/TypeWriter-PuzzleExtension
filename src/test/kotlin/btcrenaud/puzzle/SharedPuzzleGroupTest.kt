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

    /** Saves [service]'s ledger the way the artifact does and loads it into a fresh service. */
    private fun restarted(service: PuzzleService): PuzzleService {
        val ledger = service.sharedResolutions.snapshot()
        val json = PuzzleArtifactEntry.json.encodeToString(
            PuzzleArtifactData.serializer(),
            PuzzleArtifactData(
                sharedResolutions = ledger.records.map { it.toSerialized() },
                completionsServed = ledger.servedByPuzzle.mapValues { (_, members) -> members.map(UUID::toString) },
            ),
        )
        val loaded = PuzzleArtifactEntry.json.decodeFromString(PuzzleArtifactData.serializer(), json).migrateToCurrent()
        return PuzzleService().also { it.sharedResolutions.restore(loaded.toLedgerSnapshot()) }
    }

    @Test
    fun `the group resolution and deliveries survive a save and a restart`() {
        val before = PuzzleService()
        before.solve(actor)

        val after = restarted(before)

        assertTrue(after.sharedResolutions.isResolved(keyA))
        assertNull(after.syncWithGroup(keyA, actor, amount), "the solver was already rewarded before the restart")
        assertEquals(1L, after.syncWithGroup(keyA, mate, amount), "the offline mate is still owed")
    }

    // --- one completion per puzzle and player, whatever the group ---------------------------------

    private val otherGroup = "party-2"
    private val keyAOtherGroup = SharedPuzzleKey(puzzleA, otherGroup)
    private val rival = UUID.randomUUID()

    /** [mate] was served `puzzleA` in [group], then [rival]'s group [otherGroup] resolved it too. */
    private fun PuzzleService.mateServedThenOtherGroupSolved() {
        solve(actor)
        syncWithGroup(keyA, mate, amount)
        solve(rival, keyAOtherGroup)
    }

    @Test
    fun `a player who changes group is not served the same puzzle a second time`() {
        val service = PuzzleService()
        service.solve(actor)
        assertEquals(1L, service.syncWithGroup(keyA, mate, amount))

        val otherSolve = service.solve(rival, keyAOtherGroup)

        assertEquals(SharedSolve(creditsFact = true, solverOwedRound = 1L), otherSolve, "the other group still credits its own fact")
        assertNull(service.syncWithGroup(keyAOtherGroup, mate, amount), "mate already got this puzzle's completion")
        assertNull(service.syncWithGroup(keyAOtherGroup, mate, amount), "and it does not come back later")
        assertTrue(service.isSolved(mate, puzzleA), "joining still shows the puzzle as the group's")
    }

    @Test
    fun `a solver already served this puzzle in another group credits the fact but is not served again`() {
        val service = PuzzleService()
        service.solve(actor)
        service.dropSession(actor)

        val inOtherGroup = service.solve(actor, keyAOtherGroup)

        assertEquals(SharedSolve(creditsFact = true, solverOwedRound = null), inOtherGroup)
    }

    @Test
    fun `a newcomer never served this puzzle is served once by a group that already solved it`() {
        val service = PuzzleService()
        service.mateServedThenOtherGroupSolved()

        val newcomer = UUID.randomUUID()

        assertEquals(1L, service.syncWithGroup(keyAOtherGroup, newcomer, amount))
        assertNull(service.syncWithGroup(keyAOtherGroup, newcomer, amount))
    }

    @Test
    fun `being served one puzzle does not serve the others`() {
        val service = PuzzleService()
        service.solve(actor)
        service.syncWithGroup(keyA, mate, amount)
        service.solve(actor, keyB)

        assertEquals(1L, service.syncWithGroup(keyB, mate, amount))
    }

    @Test
    fun `an admin reopen of the new group serves the player again at its next resolution only`() {
        val service = PuzzleService()
        service.mateServedThenOtherGroupSolved()
        assertNull(service.syncWithGroup(keyAOtherGroup, mate, amount))

        service.reopenShared(keyAOtherGroup, listOf(rival, mate))

        assertNull(service.syncWithGroup(keyAOtherGroup, mate, amount), "the reopened round is not delivered while it is open")
        assertEquals(SharedSolve(creditsFact = true, solverOwedRound = 2L), service.solve(rival, keyAOtherGroup))
        assertEquals(2L, service.syncWithGroup(keyAOtherGroup, mate, amount))
        assertNull(service.syncWithGroup(keyAOtherGroup, mate, amount))
    }

    @Test
    fun `an admin reopen of the first group lifts the mark of a member it recorded, even away in another group`() {
        val service = PuzzleService()
        service.mateServedThenOtherGroupSolved()
        service.reopenShared(keyA, listOf(actor))
        service.solve(actor)

        assertEquals(2L, service.syncWithGroup(keyA, mate, amount), "back in the reopened group, mate is served its new round")
        assertNull(service.syncWithGroup(keyAOtherGroup, mate, amount), "and the other group still owes nothing")
    }

    @Test
    fun `a reopen that does not concern a player leaves them served`() {
        val service = PuzzleService()
        service.mateServedThenOtherGroupSolved()

        service.reopenShared(SharedPuzzleKey(puzzleA, "party-3"), listOf(UUID.randomUUID()))

        assertNull(service.syncWithGroup(keyAOtherGroup, mate, amount))
    }

    @Test
    fun `the served record survives a restart, including a reopen that lifted it`() {
        val before = PuzzleService()
        before.mateServedThenOtherGroupSolved()
        assertNull(restarted(before).syncWithGroup(keyAOtherGroup, mate, amount), "still served after a restart")

        before.reopenShared(keyA, listOf(actor))
        before.solve(actor)
        val after = restarted(before)

        assertEquals(2L, after.syncWithGroup(keyA, mate, amount), "the lifted mark was not rebuilt by the restart")
    }

    @Test
    fun `an artifact without the served record counts as served whoever the group records delivered to`() {
        val legacy = """{"schemaVersion":2,"states":{},"stats":{},"sharedResolutions":[
            {"puzzleId":"$puzzleA","groupId":"$group","round":1,"resolved":true,"deliveredRounds":{"$mate":1}},
            {"puzzleId":"$puzzleA","groupId":"$otherGroup","round":1,"resolved":true,"deliveredRounds":{"$rival":1}}]}"""
        val data = PuzzleArtifactEntry.json.decodeFromString(PuzzleArtifactData.serializer(), legacy).migrateToCurrent()
        val service = PuzzleService().also { it.sharedResolutions.restore(data.toLedgerSnapshot()) }

        assertNull(data.completionsServed, "an old artifact has no served record")
        assertNull(service.syncWithGroup(keyAOtherGroup, mate, amount), "mate was delivered in the first group: nothing massive on upgrade")
        assertEquals(1L, service.syncWithGroup(keyAOtherGroup, UUID.randomUUID(), amount), "a player never delivered still gets one")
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
