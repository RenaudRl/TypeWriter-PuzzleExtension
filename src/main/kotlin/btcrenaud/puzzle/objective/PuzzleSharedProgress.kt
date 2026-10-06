package btcrenaud.puzzle.objective

import btcrenaud.puzzle.PuzzleService
import btcrenaud.puzzle.PuzzleType
import org.bukkit.entity.Player

/**
 * Online players who share [player]'s progression on this puzzle, [player] excluded.
 *
 * The group is the one of the puzzle's [BasePuzzleObjectiveEntry.fact]: the fact already carries a
 * Typewriter group entry, so a party or a team is configured once, on the fact, and the progression
 * follows it. Nobody is shared with when `isShared` is off, when no fact is set, when the fact has no
 * group, or when [player] belongs to none of that group.
 *
 * Coop Pressure is never mirrored: it already completes the puzzle for every participant itself, and
 * a mirrored "solved" would make that second completion a no-op.
 */
fun BasePuzzleObjectiveEntry.groupMatesOf(player: Player): List<Player> {
    if (puzzleType == PuzzleType.COOP_PRESSURE) return emptyList()
    if (!isShared.get(player)) return emptyList()

    val groupEntry = fact.get()?.group?.get() ?: return emptyList()
    val groupId = groupEntry.groupId(player) ?: return emptyList()
    return groupEntry.group(groupId).players.filter { it.uniqueId != player.uniqueId }
}

/**
 * Copies [player]'s progression onto each of their group mates, so the whole group advances together.
 *
 * Only the progression state is shared (progress, wrong attempts, cooldown, solved). Personal
 * statistics and live boards stay per player.
 *
 * @return the mates for whom the puzzle has just become solved, so the caller can tell them.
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
