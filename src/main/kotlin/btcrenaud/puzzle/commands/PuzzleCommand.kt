@file:Suppress("UnstableApiUsage")

package btcrenaud.puzzle.commands

import btcrenaud.puzzle.PuzzleService
import btcrenaud.puzzle.PuzzleTexts
import btcrenaud.puzzle.chain.PuzzleChainEntry
import btcrenaud.puzzle.chain.PuzzleChainService
import btcrenaud.puzzle.gui.PuzzleMenuEntry
import btcrenaud.puzzle.objective.audienceRef
import btcrenaud.puzzle.objective.reopenForGroup
import btcrenaud.puzzle.tell
import com.typewritermc.core.entries.Query
import com.typewritermc.core.extension.annotations.TypewriterCommand
import com.typewritermc.engine.paper.command.dsl.CommandTree
import com.typewritermc.engine.paper.command.dsl.executePlayer
import com.typewritermc.engine.paper.command.dsl.sender
import com.typewritermc.engine.paper.command.dsl.withPermission
import com.typewritermc.engine.paper.command.dsl.word
import com.typewritermc.engine.paper.entry.AudienceManager
import org.bukkit.Bukkit
import org.koin.java.KoinJavaComponent.get

/**
 * Public Typewriter command tree for the Puzzle extension.
 *
 * All user-facing commands intentionally live below `/typewriter puzzle`
 * (and Typewriter's `/tw` alias). This keeps registration, permissions,
 * suggestions and lifecycle ownership inside Typewriter's Brigadier dispatcher.
 *
 * Every reply shown in game, the staff commands included, is a snippet of [PuzzleTexts]; only the
 * server log stays literal.
 */
@TypewriterCommand
fun CommandTree.puzzleCommand() = literal("puzzle") {
    executePlayer { player ->
        val menuEntry = Query.find<PuzzleMenuEntry>().firstOrNull()
        if (menuEntry != null) {
            menuEntry.openForPlayer(player)
        } else {
            player.tell(PuzzleTexts.noMenu)
        }
    }

    literal("list") {
        executes {
            val entries = get<PuzzleService>(PuzzleService::class.java)
                .getAllPuzzleEntries()
                .sortedBy { it.id }

            if (entries.isEmpty()) {
                sender.tell(PuzzleTexts.listNone)
                return@executes
            }

            sender.tell(PuzzleTexts.listHeader)
            entries.forEach { entry ->
                // The type name is a fixed word of the extension, so it is markup of the line, not typed text.
                sender.tell(
                    PuzzleTexts.listLine,
                    values = mapOf("puzzle" to entry.id),
                    markup = mapOf("type" to entry.puzzleType.displayName),
                )
            }
        }
    }

    literal("start") {
        word("puzzleId") { puzzleId ->
            executePlayer { player -> startPuzzleForPlayer(player, puzzleId()) }
        }
    }

    literal("join") {
        word("puzzleId") { puzzleId ->
            executePlayer { player -> joinPuzzleForPlayer(player, puzzleId()) }
        }
    }

    literal("chain") {
        word("chainId") { chainId ->
            executePlayer { player ->
                val chain = Query.find<PuzzleChainEntry>().firstOrNull {
                    it.id == chainId() || it.name.equals(chainId(), ignoreCase = true)
                }
                if (chain == null) {
                    player.tell(PuzzleTexts.chainNotFound, mapOf("chain" to chainId()))
                } else {
                    startChain(player, chain)
                }
            }
        }
    }

    literal("leaderboard") {
        word("puzzleId") { puzzleId ->
            executePlayer { player -> showLeaderboard(player, puzzleId()) }
        }
    }

    literal("close") {
        executePlayer { player -> player.closeInventory() }
    }

    literal("stop") {
        executePlayer { player -> stopAllPuzzlesForPlayer(player) }
        word("puzzleId") { puzzleId ->
            executePlayer { player -> stopPuzzleForPlayer(player, puzzleId()) }
        }
    }

    literal("status") {
        executePlayer { player -> showPuzzleStatus(player) }
    }

    literal("admin") {
        withPermission("puzzle.admin")

        literal("reset") {
            word("player") {
                word("puzzleId") {
                    executes {
                        val targetName = getArgument("player", String::class)
                        val puzzleId = getArgument("puzzleId", String::class)
                        resetPuzzle(sender, targetName, puzzleId)
                    }
                }
            }
        }

        literal("reload") {
            executes {
                Bukkit.getOnlinePlayers().forEach { player -> detachAllPuzzleAudiences(player) }
                get<PuzzleChainService>(PuzzleChainService::class.java).clearAllChains()
                get<PuzzleService>(PuzzleService::class.java).clearAllRuntimeStates()
                sender.tell(PuzzleTexts.reloadDone)
            }
        }
    }
}

/** Starts one objective for one player through Typewriter's audience manager. */
fun startPuzzleForPlayer(player: org.bukkit.entity.Player, puzzleId: String): Boolean {
    val service = get<PuzzleService>(PuzzleService::class.java)
    val puzzleEntry = service.getPuzzleEntry(puzzleId)
    if (puzzleEntry == null) {
        player.tell(PuzzleTexts.puzzleNotFound, mapOf("puzzle" to puzzleId))
        return false
    }
    if (service.isSolved(player.uniqueId, puzzleId)) {
        player.tell(PuzzleTexts.startAlreadyCompleted, mapOf("player" to player.name, "puzzle" to puzzleId))
        return false
    }

    get<AudienceManager>(AudienceManager::class.java).addPlayerFor(player, puzzleEntry.audienceRef())
    player.closeInventory()
    player.tell(PuzzleTexts.startStarted, markup = mapOf("type" to puzzleEntry.puzzleType.displayName))
    return true
}

/** Adds a player to an already-started shared objective, notably Coop Pressure. */
fun joinPuzzleForPlayer(player: org.bukkit.entity.Player, puzzleId: String): Boolean {
    val service = get<PuzzleService>(PuzzleService::class.java)
    val puzzleEntry = service.getPuzzleEntry(puzzleId)
    if (puzzleEntry == null) {
        player.tell(PuzzleTexts.puzzleNotFound, mapOf("puzzle" to puzzleId))
        return false
    }
    if (service.isSolved(player.uniqueId, puzzleId)) {
        player.tell(PuzzleTexts.joinAlreadyCompleted, mapOf("puzzle" to puzzleId))
        return false
    }

    get<AudienceManager>(AudienceManager::class.java).addPlayerFor(player, puzzleEntry.audienceRef())
    player.tell(PuzzleTexts.joinJoined, markup = mapOf("type" to puzzleEntry.puzzleType.displayName))
    return true
}

/** Stops a single puzzle, resetting only its transient progress and timers. */
fun stopPuzzleForPlayer(player: org.bukkit.entity.Player, puzzleId: String): Boolean {
    val service = get<PuzzleService>(PuzzleService::class.java)
    val puzzleEntry = service.getPuzzleEntry(puzzleId)
    if (puzzleEntry == null) {
        player.tell(PuzzleTexts.puzzleNotFound, mapOf("puzzle" to puzzleId))
        return false
    }

    val active = isPuzzleActive(player, puzzleEntry)
    val state = service.getExistingState(player.uniqueId, puzzleId)
    if (!active && state == null) {
        player.tell(PuzzleTexts.stopNotActive, mapOf("puzzle" to puzzleId))
        return false
    }

    detachPuzzle(player, puzzleEntry)
    get<PuzzleChainService>(PuzzleChainService::class.java).clearPlayerChains(player.uniqueId)
    player.tell(PuzzleTexts.stopStopped, mapOf("puzzle" to puzzleId))
    return true
}

/** Stops every Puzzle audience owned by a player without touching their statistics. */
fun stopAllPuzzlesForPlayer(player: org.bukkit.entity.Player) {
    val stopped = detachAllPuzzleAudiences(player)
    get<PuzzleChainService>(PuzzleChainService::class.java).clearPlayerChains(player.uniqueId)
    if (stopped == 0) {
        player.tell(PuzzleTexts.stopAllNone)
    } else {
        player.tell(PuzzleTexts.stopAllStopped, mapOf("count" to stopped.toString()))
    }
}

private fun showPuzzleStatus(player: org.bukkit.entity.Player) {
    val service = get<PuzzleService>(PuzzleService::class.java)
    player.tell(PuzzleTexts.statusHeader)
    service.getAllPuzzleEntries().sortedBy { it.id }.forEach { entry ->
        val state = service.getExistingState(player.uniqueId, entry.id)
        val active = isPuzzleActive(player, entry)
        val status = when {
            active -> PuzzleTexts.statusActive
            state?.solved == true -> PuzzleTexts.statusCompleted
            state != null -> PuzzleTexts.statusStopped
            else -> PuzzleTexts.statusInactive
        }
        val progress = state?.progress ?: 0
        player.tell(
            PuzzleTexts.statusLine,
            values = mapOf("puzzle" to entry.id, "progress" to progress.toString()),
            markup = mapOf("status" to status),
        )
    }
}

private fun isPuzzleActive(
    player: org.bukkit.entity.Player,
    puzzleEntry: btcrenaud.puzzle.objective.BasePuzzleObjectiveEntry,
): Boolean = get<AudienceManager>(AudienceManager::class.java)[puzzleEntry.audienceRef()]?.contains(player) == true

private fun detachPuzzle(
    player: org.bukkit.entity.Player,
    puzzleEntry: btcrenaud.puzzle.objective.BasePuzzleObjectiveEntry,
): Boolean {
    val service = get<PuzzleService>(PuzzleService::class.java)
    val active = isPuzzleActive(player, puzzleEntry)
    get<AudienceManager>(AudienceManager::class.java).removePlayerFor(player, puzzleEntry.audienceRef())
    if (!service.isSolved(player.uniqueId, puzzleEntry.id)) {
        service.resetProgress(player.uniqueId, puzzleEntry.id)
    }
    return active
}

private fun detachAllPuzzleAudiences(player: org.bukkit.entity.Player): Int {
    val service = get<PuzzleService>(PuzzleService::class.java)
    var stopped = 0
    service.getAllPuzzleEntries().forEach { entry ->
        if (detachPuzzle(player, entry)) stopped++
    }
    return stopped
}

private fun startChain(player: org.bukkit.entity.Player, chain: PuzzleChainEntry) {
    val chainService = get<PuzzleChainService>(PuzzleChainService::class.java)
    if (!chainService.startChain(player, chain)) {
        player.tell(PuzzleTexts.chainInvalid, mapOf("chain" to chain.id))
        return
    }

    val firstPuzzle = chain.resolvePuzzles().firstOrNull()
    if (firstPuzzle == null) {
        player.tell(PuzzleTexts.chainEmpty)
        return
    }

    get<AudienceManager>(AudienceManager::class.java).addPlayerFor(player, firstPuzzle.audienceRef())
    player.closeInventory()
    player.tell(PuzzleTexts.chainStarted, mapOf("chain" to chain.name.ifBlank { chain.id }))
}

private fun showLeaderboard(player: org.bukkit.entity.Player, puzzleId: String) {
    val service = get<PuzzleService>(PuzzleService::class.java)
    if (service.getPuzzleEntry(puzzleId) == null) {
        player.tell(PuzzleTexts.puzzleNotFound, mapOf("puzzle" to puzzleId))
        return
    }

    val stats = service.getStats(player.uniqueId, puzzleId)
    player.tell(PuzzleTexts.statsHeader, mapOf("puzzle" to puzzleId))
    player.tell(PuzzleTexts.statsAttempts, mapOf("attempts" to stats.attempts.toString()))
    player.tell(PuzzleTexts.statsSolves, mapOf("solves" to stats.solves.toString()))
    if (stats.bestTimeMs > 0) {
        player.tell(PuzzleTexts.statsBestTime, mapOf("seconds" to (stats.bestTimeMs / 1000.0).toString()))
    }
    player.tell(PuzzleTexts.leaderboardHeader)
    service.leaderboard(puzzleId).forEachIndexed { index, row ->
        val name = Bukkit.getOfflinePlayer(row.playerId).name ?: row.playerId.toString().take(8)
        val values = mapOf("rank" to (index + 1).toString(), "player" to name, "solves" to row.solves.toString())
        if (row.bestTimeMs > 0L) {
            player.tell(PuzzleTexts.leaderboardLineTimed, values + ("seconds" to (row.bestTimeMs / 1000.0).toString()))
        } else {
            player.tell(PuzzleTexts.leaderboardLine, values)
        }
    }
}

private fun resetPuzzle(sender: org.bukkit.command.CommandSender, targetName: String, puzzleId: String) {
    val target = Bukkit.getPlayerExact(targetName)
    if (target == null) {
        sender.tell(PuzzleTexts.resetPlayerNotFound, mapOf("player" to targetName))
        return
    }

    val service = get<PuzzleService>(PuzzleService::class.java)
    val puzzle = service.getPuzzleEntry(puzzleId)
    if (puzzle == null) {
        sender.tell(PuzzleTexts.puzzleNotFound, mapOf("puzzle" to puzzleId))
        return
    }

    // A shared puzzle belongs to the group: resetting it is the explicit reopen that lets the group
    // solve it, and be rewarded, once more.
    val reopened = reopenForGroup(puzzle, target, service, puzzleId)
    val members = reopened.ifEmpty {
        service.resetState(target.uniqueId, puzzleId)
        listOf(target)
    }
    val manager = get<AudienceManager>(AudienceManager::class.java)
    members.forEach { member ->
        manager.removePlayerFor(member, puzzle.audienceRef())
        manager.addPlayerFor(member, puzzle.audienceRef())
    }
    val values = mapOf("puzzle" to puzzleId, "player" to target.name)
    if (reopened.isEmpty()) {
        sender.tell(PuzzleTexts.resetDone, values)
    } else {
        sender.tell(PuzzleTexts.resetDoneGroup, values + ("count" to members.size.toString()))
    }
}
