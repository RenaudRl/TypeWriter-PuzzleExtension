package btcrenaud.puzzle.entries.laser_grid

import kotlin.math.sqrt

/** A block cell of the board. The beam is reasoned on cells, never on the raw (possibly fractional) positions. */
internal data class BeamCell(val x: Int, val y: Int, val z: Int) {
    fun step(direction: BeamStep): BeamCell = BeamCell(x + direction.dx, y + direction.dy, z + direction.dz)

    /** The beam runs through the middle of the block, so it is centred whatever the stored position. */
    fun center(): BeamPoint = BeamPoint(x + 0.5, y + 0.5, z + 0.5)
}

internal data class BeamStep(val dx: Int, val dy: Int, val dz: Int)

internal data class BeamPoint(val x: Double, val y: Double, val z: Double)

/**
 * [vertices] are the corners of the beam: the centre of the emitter, the centre of every mirror that turns the
 * beam, and the centre of the last cell the beam reaches. [receiverIndex] is the receiver the beam ended on.
 */
internal class BeamTrace(val vertices: List<BeamPoint>, val receiverIndex: Int?)

/** Pure geometry of a laser beam: which cells it crosses and where it is drawn. No Bukkit, no player. */
internal object BeamPath {
    const val MIN_Y = -64
    const val MAX_Y = 320

    /** Below this, a dense setting would send an unreasonable number of particles per tick. */
    private const val MIN_SPACING = 0.1
    private const val EPSILON = 1.0e-9

    /** Cells a beam may cross after its emitter when the entry sets no usable length. */
    const val DEFAULT_MAX_LENGTH = 64

    /** A zero or negative length means "use the default", never "unlimited". */
    fun effectiveMaxLength(configured: Int): Int = if (configured > 0) configured else DEFAULT_MAX_LENGTH

    /**
     * Follows the beam from [emitter] along [direction]. A mirror turns it toward [mirrorDirectionAt] while
     * reflections remain, then lets it through; a receiver or a blocked cell ends it, and so does the
     * [maxLength]th cell it crosses (see [effectiveMaxLength]). The caller's [isBlocked] also answers true
     * for a cell it must not read (an unloaded chunk), which stops the beam there.
     */
    fun trace(
        emitter: BeamCell,
        direction: BeamStep,
        maxReflections: Int,
        maxLength: Int,
        mirrorDirectionAt: (BeamCell) -> BeamStep?,
        receiverAt: (BeamCell) -> Int?,
        isBlocked: (BeamCell) -> Boolean,
    ): BeamTrace {
        val vertices = mutableListOf(emitter.center())
        var lastReached = emitter
        var cell = emitter.step(direction)
        var heading = direction
        var reflectionsLeft = maxReflections
        var cellsLeft = effectiveMaxLength(maxLength)

        while (cellsLeft > 0 && cell.y in MIN_Y..MAX_Y) {
            cellsLeft--
            val receiver = receiverAt(cell)
            if (receiver != null) {
                vertices += cell.center()
                return BeamTrace(vertices, receiver)
            }
            val mirrorDirection = mirrorDirectionAt(cell)
            if (mirrorDirection != null) {
                if (reflectionsLeft > 0) {
                    // The incoming and the outgoing segment meet at the centre of the mirror.
                    if (mirrorDirection != heading) vertices += cell.center()
                    heading = mirrorDirection
                    reflectionsLeft--
                }
            } else if (isBlocked(cell)) {
                break
            }
            lastReached = cell
            cell = cell.step(heading)
        }

        val end = lastReached.center()
        if (vertices.last() != end) vertices += end
        return BeamTrace(vertices, null)
    }

    /**
     * Points to draw along the polyline: every vertex, plus one point every [spacing] blocks on each
     * segment. Corners are always drawn, so a turn is never cut short or drawn off its mirror.
     */
    fun sample(vertices: List<BeamPoint>, spacing: Double): List<BeamPoint> {
        if (vertices.isEmpty()) return emptyList()
        val step = spacing.coerceAtLeast(MIN_SPACING)
        val points = mutableListOf(vertices.first())
        for (index in 1 until vertices.size) {
            val from = vertices[index - 1]
            val to = vertices[index]
            val length = distance(from, to)
            if (length < EPSILON) continue
            var travelled = step
            while (travelled < length - EPSILON) {
                val ratio = travelled / length
                points += BeamPoint(
                    from.x + (to.x - from.x) * ratio,
                    from.y + (to.y - from.y) * ratio,
                    from.z + (to.z - from.z) * ratio,
                )
                travelled += step
            }
            points += to
        }
        return points
    }

    private fun distance(a: BeamPoint, b: BeamPoint): Double {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val dz = b.z - a.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}
