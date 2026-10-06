package btcrenaud.puzzle

import btcrenaud.puzzle.artifact.PuzzleArtifactData
import btcrenaud.puzzle.artifact.PuzzleArtifactEntry
import btcrenaud.puzzle.objective.BasePuzzleObjectiveEntry
import com.typewritermc.core.entries.Query
import com.typewritermc.core.extension.annotations.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe runtime and persistence boundary for Puzzle.
 *
 * The maps are concurrent, but each player's mutable state is additionally
 * serialized through a per-player lock. This is intentional: a concurrent map
 * alone does not make a read-modify-write transition atomic.
 */
@Singleton
class PuzzleService {

    private val logger = LoggerFactory.getLogger(PuzzleService::class.java)

    private val playerStates = ConcurrentHashMap<UUID, ConcurrentHashMap<String, PuzzlePlayerState>>()
    private val playerStats = ConcurrentHashMap<UUID, ConcurrentHashMap<String, PuzzleStats>>()
    private val playerLocks = ConcurrentHashMap<UUID, Any>()
    private val puzzleEntries = ConcurrentHashMap<String, BasePuzzleObjectiveEntry>()

    /**
     * Group resolutions of shared puzzles. Unlike the per-player states it survives disconnects and
     * deaths, and it is persisted with them in the artifact.
     */
    val sharedResolutions = SharedPuzzleLedger()

    fun registerPuzzleEntry(entry: BasePuzzleObjectiveEntry) {
        require(entry.id.isNotBlank()) { "Puzzle entry id cannot be blank" }
        puzzleEntries[entry.id] = entry
        logger.debug("Registered puzzle entry: ${entry.id} (${entry.puzzleType.displayName})")
    }

    fun unregisterPuzzleEntry(id: String) {
        puzzleEntries.remove(id)
    }

    fun getPuzzleEntry(id: String): BasePuzzleObjectiveEntry? = puzzleEntries[id]

    fun getAllPuzzleEntries(): Collection<BasePuzzleObjectiveEntry> = puzzleEntries.values.toList()

    /** Returns the live state object for legacy puzzle adapters. */
    fun getState(playerId: UUID, puzzleId: String): PuzzlePlayerState =
        playerStates
            .computeIfAbsent(playerId) { ConcurrentHashMap() }
            .computeIfAbsent(puzzleId) { PuzzlePlayerState() }

    /** Returns the existing state without creating a new runtime session. */
    fun getExistingState(playerId: UUID, puzzleId: String): PuzzlePlayerState? =
        playerStates[playerId]?.get(puzzleId)

    /** Returns whether this player has already validated the puzzle. */
    fun isSolved(playerId: UUID, puzzleId: String): Boolean =
        getExistingState(playerId, puzzleId)?.solved == true

    fun resetState(playerId: UUID, puzzleId: String) {
        synchronized(lockFor(playerId)) {
            playerStates[playerId]?.remove(puzzleId)
        }
    }

    /** Resets progress while preserving the player's attempt history. */
    fun resetProgress(playerId: UUID, puzzleId: String, nowMillis: Long = System.currentTimeMillis()) {
        synchronized(lockFor(playerId)) {
            val state = getState(playerId, puzzleId)
            state.progress = 0
            state.solved = false
            state.wrongAttempts = 0
            state.startedAtTime = 0L
            state.cooldownUntil = 0L
            state.lastResetTime = nowMillis
        }
    }

    /**
     * Opens a fresh attempt window for an unsolved puzzle.
     *
     * `maxAttempts` and the failure cooldown are session scoped. Because
     * `wrongAttempts` is persisted in the artifact and was never cleared, a
     * puzzle that had already burned its attempts stayed locked forever: each
     * interaction re-armed the cooldown through `MAX_ATTEMPTS_REACHED` and the
     * player only ever saw a wait message.
     *
     * A solved puzzle is left untouched so completion stays idempotent.
     */
    fun beginSession(playerId: UUID, puzzleId: String, nowMillis: Long = System.currentTimeMillis()): Boolean =
        synchronized(lockFor(playerId)) {
            val state = getState(playerId, puzzleId)
            if (state.solved) return@synchronized false
            state.progress = 0
            state.wrongAttempts = 0
            state.cooldownUntil = 0L
            state.startedAtTime = nowMillis
            true
        }

    fun markSessionStarted(playerId: UUID, puzzleId: String, nowMillis: Long = System.currentTimeMillis()) {
        synchronized(lockFor(playerId)) {
            val state = getState(playerId, puzzleId)
            if (!state.solved && state.startedAtTime == 0L) {
                state.startedAtTime = nowMillis
            }
        }
    }

    /**
     * Clears ephemeral session state. Persistent statistics are deliberately
     * retained so a disconnect cannot erase the leaderboard.
     */
    fun clearPlayerState(playerId: UUID) {
        synchronized(lockFor(playerId)) {
            playerStates.remove(playerId)
        }
    }

    fun isOnCooldown(playerId: UUID, puzzleId: String? = null, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val states = playerStates[playerId] ?: return false
        val onCooldown = if (puzzleId == null) {
            states.values.any { it.cooldownUntil > nowMillis }
        } else {
            states[puzzleId]?.cooldownUntil?.let { it > nowMillis } == true
        }
        if (!onCooldown && puzzleId != null) {
            states[puzzleId]?.let { state ->
                if (state.cooldownUntil != 0L && state.cooldownUntil <= nowMillis) {
                    state.cooldownUntil = 0L
                }
            }
        }
        return onCooldown
    }

    /** Remaining cooldown in milliseconds, or 0 when the player can act again. */
    fun remainingCooldownMillis(
        playerId: UUID,
        puzzleId: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long {
        val until = playerStates[playerId]?.get(puzzleId)?.cooldownUntil ?: return 0L
        return (until - nowMillis).coerceAtLeast(0L)
    }

    fun setCooldown(
        playerId: UUID,
        durationSeconds: Int,
        puzzleId: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        if (durationSeconds <= 0) return
        require(!puzzleId.isNullOrBlank()) { "Puzzle-specific cooldowns require a puzzle id" }
        synchronized(lockFor(playerId)) {
            getState(playerId, puzzleId).cooldownUntil = nowMillis + durationSeconds * 1_000L
        }
    }

    /**
     * Applies a common result exactly once and returns whether side effects such
     * as facts or Typewriter triggers should be emitted by the adapter.
     */
    fun applyResult(
        playerId: UUID,
        puzzleId: String,
        result: PuzzleResult,
        resetOnWrong: Boolean,
        cooldownSeconds: Int,
        progressLimit: Int = Int.MAX_VALUE,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean = synchronized(lockFor(playerId)) {
        val state = getState(playerId, puzzleId)

        if (result == PuzzleResult.COMPLETED && state.solved) return@synchronized false
        if (result != PuzzleResult.COMPLETED && state.solved) return@synchronized false

        when (result) {
            PuzzleResult.COMPLETED -> {
                state.progress = progressLimit.coerceAtLeast(1)
                state.solved = true
                state.lastSolveTime = nowMillis
                recordAttemptLocked(playerId, puzzleId)
                val solveTime = if (state.startedAtTime > 0L) {
                    (nowMillis - state.startedAtTime).coerceAtLeast(0L)
                } else {
                    0L
                }
                recordSolveLocked(playerId, puzzleId, solveTime)
            }

            PuzzleResult.STEP_CORRECT -> {
                state.progress = (state.progress + 1).coerceAtMost(progressLimit.coerceAtLeast(1))
                state.lastInteractionTime = nowMillis
                recordAttemptLocked(playerId, puzzleId)
            }

            PuzzleResult.WRONG -> {
                state.wrongAttempts++
                state.lastInteractionTime = nowMillis
                recordAttemptLocked(playerId, puzzleId)
            }

            PuzzleResult.WRONG_RESET -> {
                state.wrongAttempts++
                state.lastResetTime = nowMillis
                state.lastInteractionTime = nowMillis
                if (resetOnWrong || result == PuzzleResult.WRONG_RESET) {
                    state.progress = 0
                }
                recordAttemptLocked(playerId, puzzleId)
                setCooldownLocked(state, cooldownSeconds, nowMillis)
            }

            PuzzleResult.TIMEOUT,
            PuzzleResult.LIFESPAN_EXPIRED,
            -> {
                state.progress = 0
                state.solved = false
                state.lastResetTime = nowMillis
                setCooldownLocked(state, cooldownSeconds, nowMillis)
            }

            PuzzleResult.MAX_ATTEMPTS_REACHED -> {
                setCooldownLocked(state, cooldownSeconds, nowMillis)
            }

            else -> return@synchronized false
        }
        true
    }

    /**
     * Copies the progression of [sourceId] on [puzzleId] onto [targetId], for puzzles whose
     * progression is shared by a group. A target that has already solved the puzzle is left alone,
     * so completion stays idempotent. Statistics and the target's own session start are untouched.
     *
     * The two player locks are taken one after the other, never nested, so two mates mirroring each
     * other at the same time cannot deadlock.
     *
     * @return `true` when the target has just become solved.
     */
    fun mirrorProgression(sourceId: UUID, targetId: UUID, puzzleId: String): Boolean {
        if (sourceId == targetId) return false
        val source = synchronized(lockFor(sourceId)) { getExistingState(sourceId, puzzleId)?.copy() } ?: return false

        return synchronized(lockFor(targetId)) {
            val target = getState(targetId, puzzleId)
            if (target.solved) return@synchronized false

            target.progress = source.progress
            target.wrongAttempts = source.wrongAttempts
            target.lastInteractionTime = source.lastInteractionTime
            target.lastResetTime = source.lastResetTime
            target.cooldownUntil = source.cooldownUntil
            target.lastSolveTime = source.lastSolveTime
            target.solved = source.solved
            source.solved
        }
    }

    /**
     * Marks the puzzle solved for a player whose group already solved it, without recording a solve
     * in their statistics.
     *
     * @return `false` when it was already solved, so completion side effects fire once.
     */
    fun markSolved(playerId: UUID, puzzleId: String, progressLimit: Int, nowMillis: Long = System.currentTimeMillis()): Boolean =
        synchronized(lockFor(playerId)) {
            val state = getState(playerId, puzzleId)
            if (state.solved) return@synchronized false
            state.progress = progressLimit.coerceAtLeast(1)
            state.solved = true
            state.lastSolveTime = nowMillis
            true
        }

    /**
     * Settles a member's accepted solve of a shared puzzle against their group.
     *
     * The resolution is reserved by compare-and-set: of several members finishing at once, on any
     * threads, exactly one gets [SharedSolve.creditsFact]. The solver's own completion is claimed in
     * the same step; online mates claim theirs through [syncWithGroup] on their own thread.
     */
    fun resolveSharedSolve(
        key: SharedPuzzleKey,
        solverId: UUID,
        progressLimit: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): SharedSolve {
        val openedRound = sharedResolutions.tryResolve(key)
        val owedRound = syncWithGroup(key, solverId, progressLimit, nowMillis)
        return SharedSolve(creditsFact = openedRound != null, solverOwedRound = owedRound)
    }

    /**
     * Explicit reset of a shared puzzle: the group may solve it again, and its next resolution
     * credits the fact and delivers the completion once more. The states of [onlineMemberIds] are
     * cleared now; offline members are cleared by [syncWithGroup] when they come back.
     */
    fun reopenShared(key: SharedPuzzleKey, onlineMemberIds: Collection<UUID>) {
        sharedResolutions.reopen(key, onlineMemberIds)
        onlineMemberIds.forEach { resetState(it, key.puzzleId) }
    }

    /**
     * Brings [memberId]'s state on [key]'s puzzle in line with their group's resolution, then claims
     * the completion they are owed.
     *
     * Safe to call any number of times (join, activation, after a resolution): the solve is never
     * recorded in the member's statistics, and a given round is claimed once per member.
     *
     * @return the round whose completion the caller must now deliver to the member, or `null`.
     */
    fun syncWithGroup(
        key: SharedPuzzleKey,
        memberId: UUID,
        progressLimit: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long? {
        val resolution = sharedResolutions.resolution(key)
        when (resolution.alignmentFor(isSolved(memberId, key.puzzleId))) {
            MemberAlignment.MARK_SOLVED -> markSolved(memberId, key.puzzleId, progressLimit, nowMillis)
            MemberAlignment.CLEAR_SOLVED -> resetState(memberId, key.puzzleId)
            MemberAlignment.UNCHANGED -> Unit
        }
        return sharedResolutions.claimCompletion(key, memberId)
    }

    fun getStats(playerId: UUID, puzzleId: String): PuzzleStats =
        playerStats
            .computeIfAbsent(playerId) { ConcurrentHashMap() }
            .computeIfAbsent(puzzleId) { PuzzleStats() }

    fun recordSolve(playerId: UUID, puzzleId: String, solveTimeMs: Long) {
        synchronized(lockFor(playerId)) {
            recordSolveLocked(playerId, puzzleId, solveTimeMs)
        }
    }

    fun recordAttempt(playerId: UUID, puzzleId: String) {
        synchronized(lockFor(playerId)) {
            recordAttemptLocked(playerId, puzzleId)
        }
    }

    fun leaderboard(puzzleId: String, limit: Int = 10): List<PuzzleLeaderboardRow> =
        playerStats.entries
            .mapNotNull { (playerId, statsByPuzzle) ->
                val stats = statsByPuzzle[puzzleId] ?: return@mapNotNull null
                PuzzleLeaderboardRow(
                    playerId = playerId,
                    solves = stats.solves,
                    bestTimeMs = stats.bestTimeMs,
                    attempts = stats.attempts,
                )
            }
            .sortedWith(
                compareByDescending<PuzzleLeaderboardRow> { it.solves }
                    .thenBy { if (it.bestTimeMs > 0L) it.bestTimeMs else Long.MAX_VALUE }
                    .thenBy { it.attempts },
            )
            .take(limit.coerceIn(1, 100))

    private fun recordSolveLocked(playerId: UUID, puzzleId: String, solveTimeMs: Long) {
        val stats = getStats(playerId, puzzleId)
        stats.solves++
        if (solveTimeMs > 0L && (stats.bestTimeMs <= 0L || solveTimeMs < stats.bestTimeMs)) {
            stats.bestTimeMs = solveTimeMs
        }
    }

    private fun recordAttemptLocked(playerId: UUID, puzzleId: String) {
        getStats(playerId, puzzleId).attempts++
    }

    private fun setCooldownLocked(state: PuzzlePlayerState, durationSeconds: Int, nowMillis: Long) {
        if (durationSeconds > 0) {
            state.cooldownUntil = nowMillis + durationSeconds * 1_000L
        }
    }

    private fun lockFor(playerId: UUID): Any = playerLocks.computeIfAbsent(playerId) { Any() }

    private fun findArtifact(): PuzzleArtifactEntry? {
        val artifacts = Query.find<PuzzleArtifactEntry>().toList()
        val current = artifacts.firstOrNull { !it.usesLegacyIdentity }
        if (current != null) return current

        val legacy = artifacts.firstOrNull()
        if (legacy?.usesLegacyIdentity == true) {
            logger.warn(
                "Puzzle artifact ${PuzzleArtifactEntry.LEGACY_ARTIFACT_ID} uses a legacy identity; " +
                    "create a generated artifact page and migrate it before changing the existing page.",
            )
        }
        return legacy
    }

    /** Builds a defensive snapshot while each player's mutable state is locked. */
    private fun snapshot(): PuzzleArtifactData {
        val states = playerStates.entries.associate { (uuid, puzzleMap) ->
            val serialized = synchronized(lockFor(uuid)) {
                puzzleMap.mapValues { (_, state) ->
                    PuzzleArtifactData.SerializedState(
                        progress = state.progress,
                        solved = state.solved,
                        wrongAttempts = state.wrongAttempts,
                        lastInteractionTime = state.lastInteractionTime,
                        startedAtTime = state.startedAtTime,
                        lastSolveTime = state.lastSolveTime,
                        lastResetTime = state.lastResetTime,
                        cooldownUntil = state.cooldownUntil,
                    )
                }
            }
            uuid.toString() to serialized
        }
        val stats = playerStats.entries.associate { (uuid, puzzleMap) ->
            val serialized = synchronized(lockFor(uuid)) {
                puzzleMap.mapValues { (_, value) ->
                    PuzzleArtifactData.SerializedStats(
                        attempts = value.attempts,
                        solves = value.solves,
                        bestTimeMs = value.bestTimeMs,
                    )
                }
            }
            uuid.toString() to serialized
        }
        val ledger = sharedResolutions.snapshot()
        return PuzzleArtifactData(
            states = states,
            stats = stats,
            sharedResolutions = ledger.records.map { it.toSerialized() },
            completionsServed = ledger.servedByPuzzle.toSerialized(),
        )
    }

    suspend fun saveToArtifact() {
        val artifact = findArtifact() ?: run {
            logger.debug("No PuzzleArtifactEntry found - skipping save")
            return
        }
        try {
            withContext(Dispatchers.IO) {
                artifact.saveData(snapshot())
            }
            logger.debug("Saved puzzle states to artifact")
        } catch (e: Exception) {
            logger.error("Failed to save puzzle states", e)
        }
    }

    suspend fun loadFromArtifact() {
        val artifact = findArtifact() ?: run {
            logger.info("No PuzzleArtifactEntry found - starting fresh")
            return
        }

        try {
            val data = withContext(Dispatchers.IO) { artifact.loadData() }
            data.states.forEach { (playerIdStr, puzzleMap) ->
                val playerId = runCatching { UUID.fromString(playerIdStr) }.getOrNull() ?: return@forEach
                synchronized(lockFor(playerId)) {
                    val puzzleStates = playerStates.computeIfAbsent(playerId) { ConcurrentHashMap() }
                    puzzleMap.forEach { (puzzleId, serialized) ->
                        puzzleStates[puzzleId] = PuzzlePlayerState(
                            progress = serialized.progress.coerceAtLeast(0),
                            solved = serialized.solved,
                            wrongAttempts = serialized.wrongAttempts.coerceAtLeast(0),
                            lastInteractionTime = serialized.lastInteractionTime.coerceAtLeast(0L),
                            startedAtTime = serialized.startedAtTime.coerceAtLeast(0L),
                            lastSolveTime = serialized.lastSolveTime.coerceAtLeast(0L),
                            lastResetTime = serialized.lastResetTime.coerceAtLeast(0L),
                            cooldownUntil = serialized.cooldownUntil.coerceAtLeast(0L),
                        )
                    }
                }
            }
            data.stats.forEach { (playerIdStr, puzzleMap) ->
                val playerId = runCatching { UUID.fromString(playerIdStr) }.getOrNull() ?: return@forEach
                synchronized(lockFor(playerId)) {
                    val puzzleStats = playerStats.computeIfAbsent(playerId) { ConcurrentHashMap() }
                    puzzleMap.forEach { (puzzleId, serialized) ->
                        puzzleStats[puzzleId] = PuzzleStats(
                            attempts = serialized.attempts.coerceAtLeast(0),
                            solves = serialized.solves.coerceAtLeast(0),
                            bestTimeMs = serialized.bestTimeMs.coerceAtLeast(0L),
                        )
                    }
                }
            }
            sharedResolutions.restore(data.toLedgerSnapshot())
            logger.info("Loaded puzzle states from artifact")
        } catch (e: Exception) {
            logger.warn("Failed to load puzzle states from artifact; keeping current state", e)
        }
    }

    /**
     * Drops every per-player session. [sharedResolutions] is deliberately kept: it is what stops a
     * group from solving a shared puzzle, and being rewarded, a second time after a runtime reset.
     */
    fun clearAllRuntimeStates() {
        playerStates.clear()
        playerLocks.clear()
    }
}

/**
 * Outcome of [PuzzleService.resolveSharedSolve].
 *
 * @property creditsFact this solve resolved the group: the caller raises the fact, once for the group.
 * @property solverOwedRound the round whose completion the caller now delivers to the solver, or `null`.
 */
data class SharedSolve(val creditsFact: Boolean, val solverOwedRound: Long?)

internal fun SharedPuzzleRecord.toSerialized(): PuzzleArtifactData.SerializedSharedResolution =
    PuzzleArtifactData.SerializedSharedResolution(
        puzzleId = key.puzzleId,
        groupId = key.groupId,
        round = resolution.round,
        resolved = resolution.resolved,
        deliveredRounds = deliveredRounds.mapKeys { (member, _) -> member.toString() },
    )

/** Parses a stored record; an unreadable one is dropped rather than failing the whole load. */
internal fun PuzzleArtifactData.SerializedSharedResolution.toRecord(): SharedPuzzleRecord? = runCatching {
    SharedPuzzleRecord(
        key = SharedPuzzleKey(puzzleId, groupId),
        resolution = GroupResolution(round = round, resolved = resolved),
        deliveredRounds = deliveredRounds.entries.mapNotNull { (member, deliveredRound) ->
            val memberId = runCatching { UUID.fromString(member) }.getOrNull() ?: return@mapNotNull null
            memberId to deliveredRound.coerceAtLeast(0L)
        }.toMap(),
    )
}.getOrNull()

private fun Map<String, Set<UUID>>.toSerialized(): Map<String, List<String>> =
    mapValues { (_, members) -> members.map(UUID::toString) }

/**
 * Ledger stored in the artifact. An artifact written before the per-puzzle served record existed
 * (key absent) is read through its group records, so nobody already delivered to is served again.
 */
internal fun PuzzleArtifactData.toLedgerSnapshot(): SharedPuzzleSnapshot {
    val records = sharedResolutions.mapNotNull { it.toRecord() }
    val stored = completionsServed ?: return SharedPuzzleSnapshot.fromRecordsOnly(records)
    return SharedPuzzleSnapshot(
        records = records,
        servedByPuzzle = stored.mapValues { (_, members) ->
            members.mapNotNull { runCatching { UUID.fromString(it) }.getOrNull() }.toSet()
        },
    )
}

data class PuzzleStats(
    @Volatile var attempts: Int = 0,
    @Volatile var solves: Int = 0,
    @Volatile var bestTimeMs: Long = 0L,
)

data class PuzzleLeaderboardRow(
    val playerId: UUID,
    val solves: Int,
    val bestTimeMs: Long,
    val attempts: Int,
)
