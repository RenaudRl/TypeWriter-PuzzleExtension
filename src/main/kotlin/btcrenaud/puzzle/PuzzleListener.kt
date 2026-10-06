package btcrenaud.puzzle

import btcrenaud.puzzle.chain.PuzzleChainService
import btcrenaud.puzzle.objective.audienceRef
import btcrenaud.puzzle.objective.catchUpWithGroup
import btcrenaud.puzzle.objective.sharedKey
import btcrenaud.puzzle.runtime.PuzzleScheduler
import com.typewritermc.engine.paper.entry.AudienceManager
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.koin.java.KoinJavaComponent.get
import org.slf4j.LoggerFactory

/** Technical wait for the engine to load a joining player's facts; not a gameplay value. */
private const val JOIN_ALIGNMENT_DELAY_TICKS = 40L

/**
 * Global listener for the Puzzle extension.
 *
 * Handles player death and quit cleanup to prevent dead-player ticking.
 * Puzzle-specific interactions are handled by individual displays.
 */
class PuzzleListener : Listener {

    private val logger = LoggerFactory.getLogger(PuzzleListener::class.java)
    private val service = get<PuzzleService>(PuzzleService::class.java)
    private val chainService = get<PuzzleChainService>(PuzzleChainService::class.java)
    private val audienceManager = get<AudienceManager>(AudienceManager::class.java)

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onPlayerDeath(event: PlayerDeathEvent) {
        val player = event.entity
        service.getAllPuzzleEntries().forEach { entry ->
            audienceManager.removePlayerFor(player, entry.audienceRef())
        }
        service.clearPlayerState(player.uniqueId)
        chainService.clearPlayerChains(player.uniqueId)
        logger.trace("Cleared puzzle state for dead player ${player.name}")
    }

    /**
     * A player who was away when their group solved a shared puzzle is brought in line with it and gets
     * the completion they missed, once. The group resolution is persistent, so reconnecting again
     * delivers nothing more. The delay lets the engine load the player's facts and group first.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    fun onPlayerJoin(event: PlayerJoinEvent) {
        val player = event.player
        PuzzleScheduler.runAtEntityLater(player, JOIN_ALIGNMENT_DELAY_TICKS) { catchUpSharedPuzzles(player) }
    }

    private fun catchUpSharedPuzzles(player: Player) {
        if (!player.isOnline) return
        service.getAllPuzzleEntries().forEach { entry ->
            val key = entry.sharedKey(player, entry.id) ?: return@forEach
            catchUpWithGroup(player, entry, service, entry.id, key)
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onPlayerQuit(event: PlayerQuitEvent) {
        service.clearPlayerState(event.player.uniqueId)
        chainService.clearPlayerChains(event.player.uniqueId)
    }
}

