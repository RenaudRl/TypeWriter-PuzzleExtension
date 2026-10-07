package btcrenaud.puzzle.gui

import btcrenaud.puzzle.PuzzleService
import btcrenaud.puzzle.renderPuzzleText
import com.typewritermc.core.entries.Ref
import com.typewritermc.core.extension.annotations.Colored
import com.typewritermc.core.extension.annotations.Entry
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.extension.annotations.Placeholder
import com.typewritermc.core.extension.annotations.Tags
import com.typewritermc.engine.paper.entry.Criteria
import com.typewritermc.engine.paper.entry.Modifier
import com.typewritermc.engine.paper.entry.TriggerableEntry
import com.typewritermc.engine.paper.entry.entries.ActionEntry
import com.typewritermc.engine.paper.entry.entries.ActionTrigger
import com.typewritermc.engine.paper.entry.entries.ConstVar
import com.typewritermc.engine.paper.entry.entries.Var
import net.kyori.adventure.text.event.ClickEvent
import org.bukkit.entity.Player
import org.koin.java.KoinJavaComponent.get

/**
 * Public-build menu action. It intentionally uses chat components instead of
 * the BTC GUI editor, keeping the public artifact free of private GUI APIs.
 */
@Entry("puzzle_menu", "Puzzle Menu", "#00BCD4", "mdi:puzzle")
@Tags("puzzle", "action")
class PuzzleMenuEntry(
    override val id: String = "",
    override val name: String = "",
    override val criteria: List<Criteria> = emptyList(),
    override val modifiers: List<Modifier> = emptyList(),
    override val triggers: List<Ref<TriggerableEntry>> = emptyList(),
    @Help("Puzzle entry IDs shown in the chat menu.")
    val puzzleEntryIds: List<String> = emptyList(),
    @Help("First line of the chat menu. Leave it empty to show no title line.")
    @Placeholder
    @Colored
    val titleText: Var<String> = ConstVar("<gold><bold>Puzzles</bold> <gray>-"),
    @Help("Line shown for each puzzle, clicking it starts the puzzle. {puzzle} is the id of the puzzle entry.")
    @Placeholder
    @Colored
    val puzzleLineText: Var<String> = ConstVar("<green>{puzzle} <gray>- <aqua>click to start"),
    @Help("Last line of the chat menu. Leave it empty to show no closing line.")
    @Placeholder
    @Colored
    val footerText: Var<String> = ConstVar("<gray>Use <white>/typewriter puzzle stop<gray> to stop all active puzzles."),
) : ActionEntry {

    fun openForPlayer(player: Player) {
        val service = get<PuzzleService>(PuzzleService::class.java)
        sendIfNotBlank(player, titleText.get(player))
        puzzleEntryIds.mapNotNull(service::getPuzzleEntry).forEach { entry ->
            val line = puzzleLineText.get(player)
            if (line.isBlank()) return@forEach
            player.sendMessage(
                renderPuzzleText(player, line, values = mapOf("puzzle" to entry.id))
                    .clickEvent(ClickEvent.runCommand("/typewriter puzzle start ${entry.id}"))
            )
        }
        sendIfNotBlank(player, footerText.get(player))
    }

    private fun sendIfNotBlank(player: Player, text: String) {
        if (text.isBlank()) return
        player.sendMessage(renderPuzzleText(player, text))
    }

    override fun ActionTrigger.execute() = openForPlayer(player)
}
