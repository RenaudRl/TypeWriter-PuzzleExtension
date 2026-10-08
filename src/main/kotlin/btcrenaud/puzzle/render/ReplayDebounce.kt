package btcrenaud.puzzle.render

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * One scheduled replay per player at a time, so a burst of renders or clicks costs a single task.
 *
 * The latch is released by the scheduled task, but a task scheduled on a player's entity is cancelled
 * when that player disconnects and never runs. [finish] must therefore also be called when the player
 * is forgotten, or the latch stays closed and the board is never replayed again after they reconnect.
 */
internal class ReplayDebounce {
    private val pending = ConcurrentHashMap.newKeySet<UUID>()

    /** True when the caller must schedule the replay, false when one is already waiting. */
    fun tryBegin(playerId: UUID): Boolean = pending.add(playerId)

    fun finish(playerId: UUID) {
        pending.remove(playerId)
    }
}
