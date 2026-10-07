package btcrenaud.puzzle.objective

import btcrenaud.puzzle.PuzzleResult
import btcrenaud.puzzle.PuzzleService
import btcrenaud.puzzle.PuzzleType
import btcrenaud.puzzle.PuzzleTexts
import btcrenaud.puzzle.SharedPuzzleKey
import btcrenaud.puzzle.renderPuzzleText
import btcrenaud.puzzle.chain.PuzzleChainService
import btcrenaud.puzzle.runtime.PuzzleScheduler
import com.typewritermc.core.entries.Ref
import com.typewritermc.core.entries.emptyRef
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.interaction.context
import com.typewritermc.engine.paper.entry.Criteria
import com.typewritermc.engine.paper.entry.TriggerableEntry
import com.typewritermc.engine.paper.entry.entries.AudienceEntry
import com.typewritermc.engine.paper.entry.entries.CachableFactEntry
import com.typewritermc.engine.paper.entry.entries.Var
import com.typewritermc.engine.paper.entry.triggerFor
import org.bukkit.entity.Player
import org.koin.java.KoinJavaComponent.get
import kotlin.math.ceil

/**
 * Base interface for all puzzle objective entries.
 */
interface BasePuzzleObjectiveEntry {
    val id: String
    val puzzleType: PuzzleType
    val fact: Ref<CachableFactEntry>
    val amount: Var<Int>
    val timeLimit: Var<Int>
    val cooldownOnFail: Var<Int>
    val maxAttempts: Var<Int>
    val resetOnWrong: Var<Boolean>
    val showHints: Var<Boolean>
    val hintMessage: Var<String>

    /**
     * Message sent to the player once the puzzle transitions to COMPLETED.
     *
     * Blank disables the message. It is only emitted for a transition that
     * [PuzzleService.applyResult] actually accepted, so a duplicated event or a
     * re-entered interaction never sends it twice. Entries expose it as an editor field.
     */
    val completionMessage: Var<String>

    val onStart: Ref<TriggerableEntry>
    val onComplete: Ref<TriggerableEntry>
    val onFail: Ref<TriggerableEntry>
    val onTimeout: Ref<TriggerableEntry>
    val onLifespanExpire: Ref<TriggerableEntry>
    val lifespan: Var<Int>
    val isShared: Var<Boolean>

    /**
     * Detection radius, in blocks, around the puzzle positions.
     *
     * The puzzle only renders and runs for a player standing in the world of its
     * own positions **and** within this radius of at least one of them. `0`
     * disables the distance check only — the world check always applies, since a
     * client-side board carries coordinates but no dimension.
     */
    val activationRadius: Var<Double>

    val criteria: List<Criteria>
}

/** Default detection radius applied to every puzzle entry. */
const val DEFAULT_PUZZLE_ACTIVATION_RADIUS: Double = 16.0

/** Default used by every entry; a page that already stores its own message keeps it. */
const val DEFAULT_PUZZLE_COMPLETION_MESSAGE: String = "<green>Puzzle completed!"

/** Builds a runtime reference without requiring a concrete objective class at the call site. */
fun BasePuzzleObjectiveEntry.audienceRef(): Ref<AudienceEntry> =
    Ref(id, AudienceEntry::class, this as AudienceEntry)

/**
 * Handles common puzzle attempt flow: validation -
 */
fun handlePuzzleResult(
    result: PuzzleResult,
    player: Player,
    entry: BasePuzzleObjectiveEntry,
    service: PuzzleService,
    puzzleId: String,
) {
    val sharedKey = entry.sharedKey(player, puzzleId)
    if (sharedKey != null && service.sharedResolutions.isResolved(sharedKey)) {
        // The group already solved it and this player's state lagged behind (death, disconnect,
        // runtime reset): align it, never run the puzzle or its completion again.
        catchUpWithGroup(player, entry, service, puzzleId, sharedKey)
        return
    }

    val accepted = service.applyResult(
        playerId = player.uniqueId,
        puzzleId = puzzleId,
        result = result,
        resetOnWrong = entry.resetOnWrong.get(player),
        cooldownSeconds = entry.cooldownOnFail.get(player),
        progressLimit = entry.amount.get(player),
    )
    if (!accepted) return

    val chainService = get<PuzzleChainService>(PuzzleChainService::class.java)
    if (sharedKey != null && result != PuzzleResult.COMPLETED) {
        shareProgressWithGroup(entry, player, service, puzzleId)
    }

    when (result) {
        PuzzleResult.COMPLETED -> {
            if (sharedKey == null) {
                creditFact(player, entry)
                deliverCompletion(player, entry, puzzleId)
            } else {
                completeForGroup(player, entry, service, puzzleId, sharedKey)
            }
        }

        PuzzleResult.STEP_CORRECT -> {
            // State mutation and attempt accounting are centralized in PuzzleService.
            sendHintIfEnabled(player, entry, service, puzzleId)
        }

        PuzzleResult.WRONG -> {
            // State mutation and attempt accounting are centralized in PuzzleService.
            sendHintIfEnabled(player, entry, service, puzzleId)
        }

        PuzzleResult.WRONG_RESET -> {
            entry.onFail.triggerFor(player, context())
            chainService.onPuzzleFailed(player, puzzleId)
            sendHintIfEnabled(player, entry, service, puzzleId)
        }

        PuzzleResult.TIMEOUT -> {
            entry.onTimeout.triggerFor(player, context())
            chainService.onPuzzleFailed(player, puzzleId)
        }

        PuzzleResult.MAX_ATTEMPTS_REACHED -> {
            // This branch used to be silent, which is how a puzzle out of
            // attempts looked identical to a broken one: every interaction
            // re-armed the cooldown and the player only saw a wait message.
            player.sendMessage(renderPuzzleText(player, PuzzleTexts.maxAttempts))
            entry.onFail.triggerFor(player, context())
            chainService.onPuzzleFailed(player, puzzleId)
        }

        PuzzleResult.LIFESPAN_EXPIRED -> {
            entry.onLifespanExpire.triggerFor(player, context())
            chainService.onPuzzleFailed(player, puzzleId)
        }

        else -> {}
    }
}

/**
 * A member's accepted solve of a shared puzzle.
 *
 * Only the member who reserves the group resolution credits the fact, once for the whole group. The
 * completion (message, `onComplete`, chain step) then goes to each member through
 * [catchUpWithGroup], which claims it exactly once per member: the solver here, each online mate on
 * their own entity thread, and each offline member when they come back.
 */
private fun completeForGroup(
    player: Player,
    entry: BasePuzzleObjectiveEntry,
    service: PuzzleService,
    puzzleId: String,
    key: SharedPuzzleKey,
) {
    val solve = service.resolveSharedSolve(key, player.uniqueId, entry.amount.get(player))
    if (solve.creditsFact) creditFact(player, entry)
    if (solve.solverOwedRound != null) deliverCompletion(player, entry, puzzleId)

    // A member who lost the race finds the group resolved and only claims their own completion;
    // the winner reaches every online mate.
    if (!solve.creditsFact) return
    entry.groupMatesOf(player).forEach { mate ->
        PuzzleScheduler.runAtEntity(mate) { catchUpWithGroup(mate, entry, service, puzzleId, key) }
    }
}

/**
 * Aligns [member] with their group's resolution of a shared puzzle and delivers the completion they
 * are still owed, if any. Idempotent: call it from the member's own thread whenever the group state
 * may have moved (solve, join, reaching the puzzle).
 */
fun catchUpWithGroup(
    member: Player,
    entry: BasePuzzleObjectiveEntry,
    service: PuzzleService,
    puzzleId: String,
    key: SharedPuzzleKey,
) {
    val owedRound = service.syncWithGroup(key, member.uniqueId, entry.amount.get(member))
    if (owedRound != null) deliverCompletion(member, entry, puzzleId)
}

/** Raises the puzzle fact by `amount`; for a shared puzzle the fact is the group's. */
private fun creditFact(player: Player, entry: BasePuzzleObjectiveEntry) {
    val factEntry = entry.fact.get() ?: return
    val current = factEntry.readForPlayersGroup(player).value
    factEntry.write(player, current + entry.amount.get(player).coerceAtLeast(1))
}

private fun deliverCompletion(player: Player, entry: BasePuzzleObjectiveEntry, puzzleId: String) {
    sendCompletionMessage(player, entry)
    entry.onComplete.triggerFor(player, context())
    get<PuzzleChainService>(PuzzleChainService::class.java).onPuzzleCompleted(player, puzzleId)
}

/**
 * Tells the player why an interaction was swallowed.
 *
 * Every puzzle silently ignores interactions during the cooldown that follows a
 * wrong answer. Without this feedback the board looks broken.
 */
fun notifyCooldown(
    player: Player,
    service: PuzzleService,
    puzzleId: String,
) {
    val remaining = service.remainingCooldownMillis(player.uniqueId, puzzleId)
    if (remaining <= 0L) return
    val seconds = ceil(remaining / 1000.0).toInt().coerceAtLeast(1)
    player.sendActionBar(renderPuzzleText(player, PuzzleTexts.cooldownWait, mapOf("seconds" to seconds.toString())))
}

/**
 * Sends [message], a text the admin wrote in an entry field, on the action bar: `{name}` placeholders filled from
 * [values], then PlaceholderAPI. A blank message sends nothing, which is how an admin turns it off.
 */
fun notifyProgress(player: Player, message: String, values: Map<String, String> = emptyMap()) {
    if (message.isBlank()) return
    player.sendActionBar(renderPuzzleText(player, message, values))
}

private fun sendCompletionMessage(player: Player, entry: BasePuzzleObjectiveEntry) {
    val message = entry.completionMessage.get(player)
    if (message.isBlank()) return
    player.sendMessage(renderPuzzleText(player, message))
}

private fun sendHintIfEnabled(
    player: Player,
    entry: BasePuzzleObjectiveEntry,
    service: PuzzleService,
    puzzleId: String,
) {
    if (!entry.showHints.get(player)) return
    val state = service.getState(player.uniqueId, puzzleId)
    val message = entry.hintMessage.get(player)
    if (message.isBlank()) return
    val values = mapOf(
        "progress" to state.progress.toString(),
        "total" to entry.amount.get(player).coerceAtLeast(1).toString(),
    )
    player.sendMessage(renderPuzzleText(player, message, values))
}




