package btcrenaud.puzzle.objective

import btcrenaud.puzzle.PuzzleService
import btcrenaud.puzzle.PuzzleType
import com.typewritermc.engine.paper.entry.entries.GroupEntry
import com.typewritermc.engine.paper.entry.entries.GroupId
import org.bukkit.entity.Player

/**
 * The group [player] shares this puzzle's progression with, or `null` when it is not shared.
 *
 * The group is the one of the puzzle's [BasePuzzleObjectiveEntry.fact]: the fact already carries a
 * Typewriter group entry, so a party or a team is configured once, on the fact, and the progression
 * follows it. Nothing is shared when `isShared` is off, when no fact is set, when the fact has no
 * group, or when [player] belongs to none of that group.
 *
 * Coop Pressure is never shared this way: it already completes the puzzle for every participant
 * itself, and a copied "solved" would make that second completion a no-op.
 */
private fun BasePuzzleObjectiveEntry.sharedGroup(player: Player): Pair<GroupEntry, GroupId>? {
    if (puzzleType == PuzzleType.COOP_PRESSURE) return null
    if (!isShared.get(player)) return null

    val groupEntry = fact.get()?.group?.get() ?: return null
    val groupId = groupEntry.groupId(player) ?: return null
    return groupEntry to groupId
}

/** Whether [player]'s progression on this puzzle is shared with a group. */
fun BasePuzzleObjectiveEntry.sharesProgressionFor(player: Player): Boolean = sharedGroup(player) != null

/** Online players who share [player]'s progression on this puzzle, [player] excluded. */
fun BasePuzzleObjectiveEntry.groupMatesOf(player: Player): List<Player> {
    val (groupEntry, groupId) = sharedGroup(player) ?: return emptyList()
    return groupEntry.group(groupId).players.filter { it.uniqueId != player.uniqueId }
}

/**
 * Copies [player]'s progression onto each of their online group mates, so the whole group advances together.
 *
 * Only the progression state is shared (progress, wrong attempts, cooldown, solved). Personal
 * statistics and live boards stay per player.
 *
 * @return the mates for whom the puzzle has just become solved: the caller owes them their completion.
 */
fun shareProgressWithGroup(
    entry: BasePuzzleObjectiveEntry,
    player: Player,
    service: PuzzleService,
    puzzleId: String,
): List<Player> =
    entry.groupMatesOf(player).filter { mate ->
        service.mirrorProgression(player.uniqueId, mate.uniqueId, puzzleId)
    }

/**
 * Brings a player who was away when their group solved the puzzle in line with the group.
 *
 * The copy done at solve time only reaches online mates. A player who joins later starts from a blank
 * state and could solve again, adding `amount` to the group fact a second time. The group is read first
 * from an online mate who solved it, then from the group fact itself having reached [isGroupFactReached].
 *
 * @return `true` when the puzzle has just become solved for [player]; the caller owes them their completion.
 */
fun alignWithGroup(
    entry: BasePuzzleObjectiveEntry,
    player: Player,
    service: PuzzleService,
    puzzleId: String,
): Boolean {
    if (service.isSolved(player.uniqueId, puzzleId)) return false
    if (!entry.sharesProgressionFor(player)) return false

    val solvedMate = entry.groupMatesOf(player).firstOrNull { service.isSolved(it.uniqueId, puzzleId) }
    if (solvedMate != null) return service.mirrorProgression(solvedMate.uniqueId, player.uniqueId, puzzleId)

    val groupFact = entry.fact.get()?.readForPlayersGroup(player)?.value ?: return false
    if (!isGroupFactReached(groupFact, entry.amount.get(player))) return false
    return service.markSolved(player.uniqueId, puzzleId, entry.amount.get(player))
}

/** The fact is raised by `amount` per solve, so having reached `amount` means the group solved it. */
fun isGroupFactReached(factValue: Int, amount: Int): Boolean = factValue >= amount.coerceAtLeast(1)

/**
 * Whether a solve may add `amount` to the fact. A puzzle shared by a group credits its group fact once:
 * a second member solving the same puzzle must not count it twice.
 */
fun shouldWriteGroupFact(sharedWithGroup: Boolean, factValue: Int, amount: Int): Boolean =
    !sharedWithGroup || !isGroupFactReached(factValue, amount)
