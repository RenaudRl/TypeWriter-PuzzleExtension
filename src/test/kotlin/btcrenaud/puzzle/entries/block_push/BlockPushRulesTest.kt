package btcrenaud.puzzle.entries.block_push

import btcrenaud.puzzle.PuzzleBlockCoordinate
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BlockPushRulesTest {

    private val world = UUID.fromString("00000000-0000-0000-0000-0000000000a1")

    private fun cell(x: Int, z: Int) = PuzzleBlockCoordinate(world, x, 64, z)

    private val origin = cell(0, 0)
    private val ahead = cell(1, 0)
    private val hole = cell(3, 0)

    @Test
    fun `a block can be pushed back onto its starting cell even if the world holds a block there`() {
        val allowed = canPushInto(
            target = origin,
            otherBlocks = emptyList(),
            holes = listOf(hole),
            startCells = listOf(origin),
            isWorldCellEmpty = { false },
        )

        assertTrue(allowed)
    }

    @Test
    fun `another block of the board always stops the push, even on a hole`() {
        val allowed = canPushInto(
            target = hole,
            otherBlocks = listOf(hole),
            holes = listOf(hole),
            startCells = listOf(origin),
            isWorldCellEmpty = { true },
        )

        assertFalse(allowed)
    }

    @Test
    fun `a free cell follows the world and the world is only read when needed`() {
        var worldReads = 0

        fun pushInto(target: PuzzleBlockCoordinate, worldIsEmpty: Boolean): Boolean = canPushInto(
            target = target,
            otherBlocks = emptyList(),
            holes = listOf(hole),
            startCells = listOf(origin),
            isWorldCellEmpty = { worldReads++; worldIsEmpty },
        )

        assertTrue(pushInto(ahead, worldIsEmpty = true))
        assertFalse(pushInto(ahead, worldIsEmpty = false))
        assertEquals(2, worldReads)

        assertTrue(pushInto(hole, worldIsEmpty = false))
        assertTrue(pushInto(origin, worldIsEmpty = false))
        assertEquals(2, worldReads, "holes and starting cells never consult the world")
    }

    @Test
    fun `a refused push counts once however many times the click repeats`() {
        val refused = RefusedPushes()

        assertTrue(refused.isFirstRefusal(blockIndex = 0, target = ahead))
        assertFalse(refused.isFirstRefusal(blockIndex = 0, target = ahead))
        assertFalse(refused.isFirstRefusal(blockIndex = 0, target = ahead))
    }

    @Test
    fun `a different block or a different cell is a distinct refusal`() {
        val refused = RefusedPushes()
        refused.isFirstRefusal(0, ahead)

        assertTrue(refused.isFirstRefusal(1, ahead))
        assertTrue(refused.isFirstRefusal(0, cell(0, 1)))
    }

    @Test
    fun `the same refusal counts again after a push succeeded`() {
        val refused = RefusedPushes()
        refused.isFirstRefusal(0, ahead)

        refused.clear()

        assertTrue(refused.isFirstRefusal(0, ahead))
    }

    @Test
    fun `a hole stays drawn once a block has left it and any other cell goes empty`() {
        assertEquals(BlockPushCell.HOLE, vacatedCell(hole, listOf(hole)))
        assertEquals(BlockPushCell.EMPTY, vacatedCell(origin, listOf(hole)))
    }

    @Test
    fun `pushing a block out and back leaves it on its origin and the cell it crossed empty`() {
        val holes = listOf(hole)
        val starts = listOf(origin)
        val drawn = mutableMapOf<PuzzleBlockCoordinate, String>()
        drawn[hole] = "hole"
        drawn[origin] = "block"
        var block = origin

        fun push(to: PuzzleBlockCoordinate, worldIsEmpty: Boolean) {
            assertTrue(canPushInto(to, emptyList(), holes, starts) { worldIsEmpty }, "push to $to")
            drawn[block] = if (vacatedCell(block, holes) == BlockPushCell.HOLE) "hole" else "air"
            drawn[to] = "block"
            block = to
        }

        push(ahead, worldIsEmpty = true)
        push(origin, worldIsEmpty = false)

        assertEquals(origin, block)
        assertEquals("block", drawn[origin])
        assertEquals("air", drawn[ahead])
        assertEquals("hole", drawn[hole])
    }

    @Test
    fun `a block pushed through a hole and on leaves the hole drawn`() {
        val holes = listOf(hole)
        val starts = listOf(origin)
        val drawn = mutableMapOf<PuzzleBlockCoordinate, String>(hole to "hole", origin to "block")
        var block = hole.copy(x = hole.x - 1)

        fun push(to: PuzzleBlockCoordinate) {
            assertTrue(canPushInto(to, emptyList(), holes, starts) { true })
            drawn[block] = if (vacatedCell(block, holes) == BlockPushCell.HOLE) "hole" else "air"
            drawn[to] = "block"
            block = to
        }

        push(hole)
        assertEquals("block", drawn[hole])
        push(hole.copy(x = hole.x + 1))

        assertEquals("hole", drawn[hole], "the hole marker comes back when the block moves on")
    }
}
