package btcrenaud.puzzle

import net.kyori.adventure.text.minimessage.MiniMessage

/** The `{name}` placeholders of the texts an admin can edit, whether they come from a snippet or from an entry field. */
internal object PuzzleTextTemplate {

    private val placeholder = Regex("\\{([A-Za-z0-9_]+)}")

    /**
     * Replaces each `{name}` of [text] by its value in [values], in one pass: a value that itself holds `{other}` is
     * never read again. A placeholder without a value stays as written, so a typo of the admin stays visible.
     */
    fun fill(text: String, values: Map<String, String>): String =
        placeholder.replace(text) { match -> values[match.groupValues[1]] ?: match.value }

    /** A value a player or an admin typed (an id, a name), safe to put inside a MiniMessage text. */
    fun safe(value: String): String = MiniMessage.miniMessage().escapeTags(value)

    /**
     * [text] with [values] escaped, then [markup] (values that are MiniMessage on purpose, such as a status word taken
     * from a snippet) inserted as written.
     */
    fun render(text: String, values: Map<String, String> = emptyMap(), markup: Map<String, String> = emptyMap()): String =
        fill(text, values.mapValues { safe(it.value) } + markup)
}
