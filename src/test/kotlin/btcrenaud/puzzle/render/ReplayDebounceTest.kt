package btcrenaud.puzzle.render

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReplayDebounceTest {

    private val player = UUID.fromString("00000000-0000-0000-0000-0000000000b1")
    private val other = UUID.fromString("00000000-0000-0000-0000-0000000000b2")

    @Test
    fun `a burst schedules one replay per player`() {
        val debounce = ReplayDebounce()

        assertTrue(debounce.tryBegin(player))
        assertFalse(debounce.tryBegin(player))
        assertTrue(debounce.tryBegin(other), "another player has their own latch")
    }

    @Test
    fun `finishing the replay lets the next burst schedule again`() {
        val debounce = ReplayDebounce()
        debounce.tryBegin(player)

        debounce.finish(player)

        assertTrue(debounce.tryBegin(player))
    }

    @Test
    fun `a latch released at quit lets a reconnected player be replayed`() {
        val debounce = ReplayDebounce()
        debounce.tryBegin(player)
        // The player quits before the task runs: the scheduler cancels it, forget() releases the latch.
        debounce.finish(player)

        assertTrue(debounce.tryBegin(player), "after reconnecting the board must be replayable")
    }
}
