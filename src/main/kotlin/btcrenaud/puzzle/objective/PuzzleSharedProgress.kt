package btcrenaud.puzzle.objective

import btcrenaud.puzzle.PuzzleService
import btcrenaud.puzzle.PuzzleType
import btcrenaud.puzzle.SharedPuzzleKey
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
    if (groupId.id.isBlank()) return null
    return groupEntry to groupId
}

/** Key of [player]'s group resolution of this puzzle, or `null` when the puzzle is not shared for them. */
fun BasePuzzleObjectiveEntry.sharedKey(player: Player, puzzleId: String): SharedPuzzleKey? =
    sharedGroup(player)?.let { (_, groupId) -> SharedPuzzleKey(puzzleId, groupId.id) }

/** Online players who share [player]'s progression on this puzzle, [player] excluded. */
fun BasePuzzleObjectiveEntry.groupMatesOf(player: Player): List<Player> {
    val (groupEntry, groupId) = sharedGroup(player) ?: return emptyList()
    return groupEntry.group(groupId).players.filter { it.uniqueId != player.uniqueId }
}

/**
 * Copies [player]'s step, mistake, reset or cooldown onto each online group mate, so the group
 * advances together. The solve itself is not copied here: it goes through the group resolution.
 * Personal statistics and live boards stay per player.
 */
fun shareProgressWithGroup(
    entry: BasePuzzleObjectiveEntry,
    player: Player,
    service: PuzzleService,
    puzzleId: String,
) {
    entry.groupMatesOf(player).forEach { mate ->
        service.mirrorProgression(player.uniqueId, mate.uniqueId, puzzleId)
    }
}

/**
 * Explicitly reopens a shared puzzle for [player]'s group so it can be solved again: the group
 * resolution is reset and the puzzle state of [player] and of their online mates is cleared.
 * Offline members are reset when they come back.
 *
 * @return the online members whose state was cleared, [player] first; empty when the puzzle is not
 * shared for [player].
 */
fun reopenForGroup(
    entry: BasePuzzleObjectiveEntry,
    player: Player,
    service: PuzzleService,
    puzzleId: String,
): List<Player> {
    val key = entry.sharedKey(player, puzzleId) ?: return emptyList()
    val members = listOf(player) + entry.groupMatesOf(player)
    service.reopenShared(key, members.map { it.uniqueId })
    return members
}
