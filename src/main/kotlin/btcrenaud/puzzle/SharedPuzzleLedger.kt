package btcrenaud.puzzle

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** One group's resolution of one shared puzzle. */
data class SharedPuzzleKey(val puzzleId: String, val groupId: String) {
    init {
        require(puzzleId.isNotBlank()) { "Shared puzzle key needs a puzzle id" }
        require(groupId.isNotBlank()) { "Shared puzzle key needs a group id" }
    }
}

/**
 * Where a group stands on a shared puzzle.
 *
 * [round] counts the resolutions so far (`0` = never solved). [resolved] is `true` from a resolution
 * until the puzzle is explicitly reopened; a reopened puzzle keeps its round, so the next resolution
 * opens round `round + 1`.
 */
data class GroupResolution(val round: Long = 0L, val resolved: Boolean = false) {
    init {
        require(round >= 0L) { "Resolution round cannot be negative" }
        require(!resolved || round > 0L) { "A resolved puzzle has at least one round" }
    }
}

/** How a member's own puzzle state must change to match their group's resolution. */
enum class MemberAlignment {
    /** The group solved it while the member's state says otherwise (away, died, runtime cleared). */
    MARK_SOLVED,

    /** The group puzzle was explicitly reopened after this member's state recorded the solve. */
    CLEAR_SOLVED,
    UNCHANGED,
}

fun GroupResolution.alignmentFor(memberSolved: Boolean): MemberAlignment = when {
    resolved && !memberSolved -> MemberAlignment.MARK_SOLVED
    !resolved && round > 0L && memberSolved -> MemberAlignment.CLEAR_SOLVED
    else -> MemberAlignment.UNCHANGED
}

/** Persistable view of one ledger record. */
data class SharedPuzzleRecord(
    val key: SharedPuzzleKey,
    val resolution: GroupResolution,
    val deliveredRounds: Map<UUID, Long>,
)

/**
 * Source of truth for puzzles whose progression is shared by a group.
 *
 * Why it exists: the per-player puzzle state is dropped at disconnect and death (documented
 * behaviour), and the group fact may be shared by several puzzles, so neither can prove that a group
 * solved a puzzle. The ledger keeps, per (puzzle, group):
 * - the resolution, reserved by compare-and-set so two members finishing on different region threads
 *   resolve it once ([tryResolve]);
 * - per member, the last round whose completion was delivered, so the completion reaches each member
 *   exactly once per round, including a member who was offline ([claimCompletion]).
 *
 * Every operation is atomic per key and safe from any thread. The ledger never touches Bukkit.
 */
class SharedPuzzleLedger {

    private val resolutions = ConcurrentHashMap<SharedPuzzleKey, GroupResolution>()
    private val deliveredRounds = ConcurrentHashMap<SharedPuzzleKey, ConcurrentHashMap<UUID, Long>>()

    fun resolution(key: SharedPuzzleKey): GroupResolution = resolutions[key] ?: GroupResolution()

    fun isResolved(key: SharedPuzzleKey): Boolean = resolution(key).resolved

    /**
     * Reserves the resolution of [key] for the caller.
     *
     * @return the round this call opened, or `null` when the group had already resolved the puzzle:
     * the caller lost the race and must not credit the fact nor fire completion effects.
     */
    fun tryResolve(key: SharedPuzzleKey): Long? {
        var opened: Long? = null
        resolutions.compute(key) { _, current ->
            val state = current ?: GroupResolution()
            if (state.resolved) {
                state
            } else {
                GroupResolution(round = state.round + 1, resolved = true).also { opened = it.round }
            }
        }
        return opened
    }

    /**
     * Claims the completion [member] is owed on [key]: the latest round not yet delivered to them.
     *
     * Rounds missed while away are not stacked: a member who missed several rounds gets one completion.
     * The completion stays owed after a reopen, so a member offline during the resolution still gets it.
     *
     * @return the round claimed, or `null` when nothing is owed. Exactly one caller gets a given round.
     */
    fun claimCompletion(key: SharedPuzzleKey, member: UUID): Long? {
        val round = resolution(key).round
        if (round <= 0L) return null

        var claimed: Long? = null
        deliveredRounds.computeIfAbsent(key) { ConcurrentHashMap() }.compute(member) { _, last ->
            if ((last ?: 0L) >= round) last else round.also { claimed = it }
        }
        return claimed
    }

    /**
     * Explicit reset that makes a shared puzzle solvable again by the group. Deliveries are kept, so a
     * member never receives the completion of a past round twice.
     *
     * @return `true` when the puzzle was resolved and is now open again.
     */
    fun reopen(key: SharedPuzzleKey): Boolean {
        var reopened = false
        resolutions.computeIfPresent(key) { _, current ->
            if (current.resolved) {
                reopened = true
                current.copy(resolved = false)
            } else {
                current
            }
        }
        return reopened
    }

    fun snapshot(): List<SharedPuzzleRecord> =
        resolutions.entries.map { (key, resolution) ->
            SharedPuzzleRecord(
                key = key,
                resolution = resolution,
                deliveredRounds = deliveredRounds[key]?.toMap().orEmpty(),
            )
        }

    /** Replaces the whole ledger with [records], as loaded from storage. */
    fun restore(records: List<SharedPuzzleRecord>) {
        resolutions.clear()
        deliveredRounds.clear()
        records.forEach { record ->
            resolutions[record.key] = record.resolution
            if (record.deliveredRounds.isNotEmpty()) {
                deliveredRounds[record.key] = ConcurrentHashMap(record.deliveredRounds)
            }
        }
    }
}
