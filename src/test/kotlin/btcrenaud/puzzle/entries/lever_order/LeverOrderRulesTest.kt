package btcrenaud.puzzle.entries.lever_order

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LeverOrderRulesTest {

    @Test
    fun `a lever resting off is drawn on once flipped and off again after a reset`() {
        assertTrue(leverPowerFor(restPowered = false, flipped = true))
        assertFalse(leverPowerFor(restPowered = false, flipped = false))
    }

    @Test
    fun `a lever resting on is drawn off once flipped and back on after a reset`() {
        assertFalse(leverPowerFor(restPowered = true, flipped = true))
        assertTrue(leverPowerFor(restPowered = true, flipped = false), "the reset must restore the original position")
    }

    @Test
    fun `a wrong order brings every lever back to its own rest state`() {
        val rest = listOf(false, true, true, false)
        val flippedBeforeMistake = setOf(0, 1)

        val duringPuzzle = rest.mapIndexed { index, powered -> leverPowerFor(powered, index in flippedBeforeMistake) }
        val afterReset = rest.map { powered -> leverPowerFor(powered, flipped = false) }

        assertEquals(listOf(true, false, true, false), duringPuzzle)
        assertEquals(rest, afterReset)
    }
}
