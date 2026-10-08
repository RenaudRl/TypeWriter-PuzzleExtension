package btcrenaud.puzzle.entries.block_push

import btcrenaud.puzzle.PuzzleBlockCoordinate
import java.util.concurrent.ConcurrentHashMap

/** What a board cell is drawn as for the player. */
internal enum class BlockPushCell {
    /** A target hole: it stays visible whenever no block sits on it. */
    HOLE,

    /** Nothing: the client sees air, whatever the world holds. */
    EMPTY,
}

/**
 * Whether a pushed block may enter [target].
 *
 * The board is client-side, so the world only matters where the puzzle draws nothing:
 * - another block of the board always blocks the move;
 * - a target hole always accepts a block;
 * - a cell where a block started is the puzzle's own cell, so a block can be pushed back onto it
 *   even when the builder left a real block there (that real block is masked on the client).
 *   Rejecting it made a block pushed back to its origin bounce and vanish;
 * - any other cell must be empty in the world, [isWorldCellEmpty] being read only then.
 */
internal fun canPushInto(
    target: PuzzleBlockCoordinate,
    otherBlocks: Collection<PuzzleBlockCoordinate>,
    holes: Collection<PuzzleBlockCoordinate>,
    startCells: Collection<PuzzleBlockCoordinate>,
    isWorldCellEmpty: () -> Boolean,
): Boolean {
    if (target in otherBlocks) return false
    if (target in holes || target in startCells) return true
    return isWorldCellEmpty()
}

/**
 * The refused pushes of one player since their last successful push.
 *
 * Bumping a block into a wall is the only mistake this puzzle has, and it counts as one attempt
 * (`maxAttempts`, `cooldownOnFail`). Counting every click made a player who held the button down
 * burn the whole attempt budget on a single wall, so a refusal counts once per block and target
 * cell, until a push succeeds and the situation has changed.
 */
internal class RefusedPushes {
    private val refused = ConcurrentHashMap.newKeySet<Pair<Int, PuzzleBlockCoordinate>>()

    /** True the first time this block is refused into this cell, false for every repeat. */
    fun isFirstRefusal(blockIndex: Int, target: PuzzleBlockCoordinate): Boolean =
        refused.add(blockIndex to target)

    /** A push succeeded: the board moved, so the same refusal would count again. */
    fun clear() = refused.clear()
}

/**
 * How a cell a block has just left must be drawn. A hole keeps its marker: replacing it with air
 * made a hole disappear for good once a block had been pushed over it and away again.
 */
internal fun vacatedCell(cell: PuzzleBlockCoordinate, holes: Collection<PuzzleBlockCoordinate>): BlockPushCell =
    if (cell in holes) BlockPushCell.HOLE else BlockPushCell.EMPTY
