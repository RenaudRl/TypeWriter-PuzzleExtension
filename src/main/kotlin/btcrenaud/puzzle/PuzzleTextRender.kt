package btcrenaud.puzzle

import com.typewritermc.engine.paper.extensions.placeholderapi.parsePlaceholders
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/**
 * The MiniMessage [Component] [audience] reads for [template] (a snippet or an entry field): `{name}` placeholders filled
 * from [values] (escaped) and [markup] (as written), then PlaceholderAPI placeholders read for the player. The console
 * has no player, so it reads the text without the PlaceholderAPI step.
 */
internal fun renderPuzzleText(
    audience: CommandSender,
    template: String,
    values: Map<String, String> = emptyMap(),
    markup: Map<String, String> = emptyMap(),
): Component {
    val filled = PuzzleTextTemplate.render(template, values, markup)
    val text = if (audience is Player) filled.parsePlaceholders(audience) else filled
    return MiniMessage.miniMessage().deserialize(text)
}

/** Sends [template] to this sender as chat, see [renderPuzzleText]. */
internal fun CommandSender.tell(
    template: String,
    values: Map<String, String> = emptyMap(),
    markup: Map<String, String> = emptyMap(),
) = sendMessage(renderPuzzleText(this, template, values, markup))
