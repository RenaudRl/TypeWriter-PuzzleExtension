package btcrenaud.puzzle.entries.laser_grid

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LaserBeamPathTest {

    private val east = BeamStep(1, 0, 0)
    private val south = BeamStep(0, 0, 1)
    private val west = BeamStep(-1, 0, 0)

    private fun trace(
        emitter: BeamCell,
        direction: BeamStep,
        mirrors: Map<BeamCell, BeamStep> = emptyMap(),
        receivers: Map<BeamCell, Int> = emptyMap(),
        walls: Set<BeamCell> = emptySet(),
        maxReflections: Int = 16,
    ) = BeamPath.trace(emitter, direction, maxReflections, { mirrors[it] }, { receivers[it] }, { it in walls })

    @Test
    fun `a straight beam runs from the centre of the emitter to the centre of the receiver`() {
        val trace = trace(BeamCell(10, 64, 20), east, receivers = mapOf(BeamCell(14, 64, 20) to 0))

        assertEquals(listOf(BeamPoint(10.5, 64.5, 20.5), BeamPoint(14.5, 64.5, 20.5)), trace.vertices)
        assertEquals(0, trace.receiverIndex)
    }

    @Test
    fun `a turn passes through the centre of the mirror, incoming and outgoing segments meet there`() {
        val trace = trace(
            BeamCell(0, 70, 0),
            east,
            mirrors = mapOf(BeamCell(3, 70, 0) to south),
            receivers = mapOf(BeamCell(3, 70, 5) to 1),
        )

        assertEquals(
            listOf(BeamPoint(0.5, 70.5, 0.5), BeamPoint(3.5, 70.5, 0.5), BeamPoint(3.5, 70.5, 5.5)),
            trace.vertices,
        )
        assertEquals(1, trace.receiverIndex)
    }

    @Test
    fun `two turns keep every corner on a block centre`() {
        val trace = trace(
            BeamCell(-5, 64, -5),
            east,
            mirrors = mapOf(BeamCell(-2, 64, -5) to south, BeamCell(-2, 64, 1) to west),
            receivers = mapOf(BeamCell(-4, 64, 1) to 0),
        )

        assertEquals(
            listOf(
                BeamPoint(-4.5, 64.5, -4.5),
                BeamPoint(-1.5, 64.5, -4.5),
                BeamPoint(-1.5, 64.5, 1.5),
                BeamPoint(-3.5, 64.5, 1.5),
            ),
            trace.vertices,
        )
    }

    @Test
    fun `the beam stops on the last free cell before a wall`() {
        val trace = trace(BeamCell(0, 64, 0), east, walls = setOf(BeamCell(3, 64, 0)))

        assertEquals(listOf(BeamPoint(0.5, 64.5, 0.5), BeamPoint(2.5, 64.5, 0.5)), trace.vertices)
        assertNull(trace.receiverIndex)
    }

    @Test
    fun `once the reflections are spent a mirror lets the beam through`() {
        val trace = trace(
            BeamCell(0, 64, 0),
            east,
            mirrors = mapOf(BeamCell(2, 64, 0) to south),
            receivers = mapOf(BeamCell(5, 64, 0) to 0),
            maxReflections = 0,
        )

        assertEquals(listOf(BeamPoint(0.5, 64.5, 0.5), BeamPoint(5.5, 64.5, 0.5)), trace.vertices)
        assertEquals(0, trace.receiverIndex)
    }

    @Test
    fun `a mirror that does not change the heading adds no corner`() {
        val trace = trace(
            BeamCell(0, 64, 0),
            east,
            mirrors = mapOf(BeamCell(2, 64, 0) to east),
            receivers = mapOf(BeamCell(4, 64, 0) to 0),
        )

        assertEquals(2, trace.vertices.size)
    }

    @Test
    fun `sampling always keeps the corners and spaces the points along each segment`() {
        val corner = BeamPoint(3.5, 70.5, 0.5)
        val points = BeamPath.sample(
            listOf(BeamPoint(0.5, 70.5, 0.5), corner, BeamPoint(3.5, 70.5, 5.5)),
            spacing = 2.0,
        )

        assertTrue(corner in points, "the mirror centre is always drawn")
        assertEquals(BeamPoint(0.5, 70.5, 0.5), points.first())
        assertEquals(BeamPoint(3.5, 70.5, 5.5), points.last())
        assertEquals(BeamPoint(2.5, 70.5, 0.5), points[1])
        assertTrue(points.all { it.y == 70.5 }, "the beam never leaves the centre height")
        assertTrue(points.all { it.x == 3.5 || it.z == 0.5 }, "every point is on one of the two segments")
    }

    @Test
    fun `a single vertex gives a single point and an empty beam gives none`() {
        assertEquals(listOf(BeamPoint(1.5, 2.5, 3.5)), BeamPath.sample(listOf(BeamPoint(1.5, 2.5, 3.5)), 1.0))
        assertEquals(emptyList(), BeamPath.sample(emptyList(), 1.0))
    }

    @Test
    fun `a fractional position still lands on the block centre`() {
        // An editor position taken where the admin stood: 10.3 belongs to block 10 whose centre is 10.5.
        val cell = BeamCell(Math.floor(10.3).toInt(), Math.floor(64.9).toInt(), Math.floor(-3.2).toInt())

        assertEquals(BeamPoint(10.5, 64.5, -3.5), cell.center())
    }
}
