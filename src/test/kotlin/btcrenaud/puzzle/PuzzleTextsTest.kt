package btcrenaud.puzzle

import btcrenaud.puzzle.entries.item_frame.ItemFrameEntry
import btcrenaud.puzzle.entries.lever_order.LeverOrderEntry
import btcrenaud.puzzle.entries.memory_sequence.MemorySequenceEntry
import btcrenaud.puzzle.entries.pattern_placement.PatternPlacementEntry
import btcrenaud.puzzle.gui.PuzzleMenuEntry
import btcrenaud.puzzle.objective.DEFAULT_PUZZLE_COMPLETION_MESSAGE
import com.typewritermc.engine.paper.entry.entries.ConstVar
import com.typewritermc.engine.paper.entry.entries.Var
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PuzzleTextsTest {

    private fun placeholdersIn(text: String): Set<String> =
        Regex("\\{([A-Za-z0-9_]+)}").findAll(text).map { it.groupValues[1] }.toSet()

    private fun defaultOf(field: Var<String>): String = (field as ConstVar<String>).value

    @Test
    fun `a command text gets its placeholders filled`() {
        val text = PuzzleTextTemplate.render(
            PuzzleTextDefaults.START_ALREADY_COMPLETED,
            mapOf("player" to "Steve", "puzzle" to "memory_1"),
        )

        assertEquals(
            "<yellow>Puzzle already completed. Use <white>/typewriter puzzle admin reset Steve memory_1<yellow> to replay it.",
            text,
        )
    }

    @Test
    fun `a placeholder without a value stays as the admin wrote it`() {
        assertEquals("Reset {puzzle} for Steve", PuzzleTextTemplate.fill("Reset {puzzle} for {player}", mapOf("player" to "Steve")))
    }

    @Test
    fun `a value that holds a placeholder is not read again`() {
        val filled = PuzzleTextTemplate.fill("{player}: {puzzle}", mapOf("player" to "{puzzle}", "puzzle" to "memory_1"))

        assertEquals("{puzzle}: memory_1", filled)
    }

    @Test
    fun `a typed value cannot add MiniMessage tags to the reply`() {
        val text = PuzzleTextTemplate.render(PuzzleTextDefaults.PUZZLE_NOT_FOUND, mapOf("puzzle" to "<click:run_command:'/op me'>x"))

        assertTrue(text.startsWith("<red>Puzzle not found: <white>"), text)
        assertTrue(text.contains("\\<click"), text)
        assertFalse(text.replace("\\<", "").contains("<click"), text)
    }

    @Test
    fun `markup is inserted as written while values are escaped`() {
        val text = PuzzleTextTemplate.render(
            PuzzleTextDefaults.STATUS_LINE,
            values = mapOf("puzzle" to "memory_1", "progress" to "3"),
            markup = mapOf("status" to PuzzleTextDefaults.STATUS_ACTIVE),
        )

        assertEquals("<gray>memory_1: <green>ACTIVE <dark_gray>progress=3", text)
    }

    @Test
    fun `every command default is filled by the placeholders the code gives it`() {
        val filledBy = mapOf(
            PuzzleTextDefaults.LIST_LINE to setOf("puzzle", "type"),
            PuzzleTextDefaults.PUZZLE_NOT_FOUND to setOf("puzzle"),
            PuzzleTextDefaults.START_ALREADY_COMPLETED to setOf("player", "puzzle"),
            PuzzleTextDefaults.START_STARTED to setOf("type"),
            PuzzleTextDefaults.JOIN_ALREADY_COMPLETED to setOf("puzzle"),
            PuzzleTextDefaults.JOIN_JOINED to setOf("type"),
            PuzzleTextDefaults.STOP_NOT_ACTIVE to setOf("puzzle"),
            PuzzleTextDefaults.STOP_STOPPED to setOf("puzzle"),
            PuzzleTextDefaults.STOP_ALL_STOPPED to setOf("count"),
            PuzzleTextDefaults.STATUS_LINE to setOf("puzzle", "status", "progress"),
            PuzzleTextDefaults.CHAIN_NOT_FOUND to setOf("chain"),
            PuzzleTextDefaults.CHAIN_INVALID to setOf("chain"),
            PuzzleTextDefaults.CHAIN_STARTED to setOf("chain"),
            PuzzleTextDefaults.STATS_HEADER to setOf("puzzle"),
            PuzzleTextDefaults.STATS_ATTEMPTS to setOf("attempts"),
            PuzzleTextDefaults.STATS_SOLVES to setOf("solves"),
            PuzzleTextDefaults.STATS_BEST_TIME to setOf("seconds"),
            PuzzleTextDefaults.LEADERBOARD_LINE to setOf("rank", "player", "solves"),
            PuzzleTextDefaults.LEADERBOARD_LINE_TIMED to setOf("rank", "player", "solves", "seconds"),
            PuzzleTextDefaults.RESET_PLAYER_NOT_FOUND to setOf("player"),
            PuzzleTextDefaults.RESET_DONE to setOf("puzzle", "player"),
            PuzzleTextDefaults.RESET_DONE_GROUP to setOf("puzzle", "player", "count"),
            PuzzleTextDefaults.COOLDOWN_WAIT to setOf("seconds"),
        )

        filledBy.forEach { (text, names) -> assertEquals(names, placeholdersIn(text), text) }
    }

    @Test
    fun `the texts without a placeholder have none to fill`() {
        listOf(
            PuzzleTextDefaults.NO_MENU, PuzzleTextDefaults.LIST_NONE, PuzzleTextDefaults.LIST_HEADER,
            PuzzleTextDefaults.STOP_ALL_NONE, PuzzleTextDefaults.STATUS_HEADER, PuzzleTextDefaults.CHAIN_EMPTY,
            PuzzleTextDefaults.LEADERBOARD_HEADER, PuzzleTextDefaults.RELOAD_DONE, PuzzleTextDefaults.MAX_ATTEMPTS_REACHED,
        ).forEach { assertEquals(emptySet(), placeholdersIn(it), it) }
    }

    @Test
    fun `the entry message defaults name the placeholders the puzzle fills`() {
        assertEquals(setOf("progress", "total"), placeholdersIn(defaultOf(MemorySequenceEntry().yourTurnMessage)))
        assertEquals(setOf("progress", "total"), placeholdersIn(defaultOf(MemorySequenceEntry().stepCorrectMessage)))
        assertEquals(setOf("progress", "total"), placeholdersIn(defaultOf(PatternPlacementEntry().progressMessage)))
        assertEquals(setOf("current", "total"), placeholdersIn(defaultOf(ItemFrameEntry().rotationMessage)))
        assertEquals(setOf("x", "y", "z"), placeholdersIn(defaultOf(ItemFrameEntry().missingFrameMessage)))
        assertEquals(setOf("puzzle"), placeholdersIn(defaultOf(PuzzleMenuEntry().puzzleLineText)))
    }

    @Test
    fun `an entry message reads as the admin wrote it once filled`() {
        val text = PuzzleTextTemplate.render(
            defaultOf(ItemFrameEntry().rotationMessage),
            mapOf("current" to "3", "total" to "8"),
        )

        assertEquals("<gray>Rotation 3/8", text)
    }

    @Test
    fun `no default text is left in French`() {
        val french = Regex("[àâçéèêëîïôûùœ]|Puzzle complété|Mémorise|Mauvais|Motif|cadre|objet", RegexOption.IGNORE_CASE)
        val defaults = listOf(
            DEFAULT_PUZZLE_COMPLETION_MESSAGE,
            defaultOf(MemorySequenceEntry().memorizeMessage),
            defaultOf(MemorySequenceEntry().yourTurnMessage),
            defaultOf(MemorySequenceEntry().stepCorrectMessage),
            defaultOf(LeverOrderEntry().wrongOrderMessage),
            defaultOf(PatternPlacementEntry().progressMessage),
            defaultOf(ItemFrameEntry().missingFrameMessage),
            defaultOf(ItemFrameEntry().wrongItemMessage),
            defaultOf(ItemFrameEntry().insertingMessage),
            defaultOf(ItemFrameEntry().missingItemMessage),
            defaultOf(ItemFrameEntry().itemPlacedMessage),
            defaultOf(ItemFrameEntry().rotationMessage),
            PuzzleTextDefaults.COOLDOWN_WAIT,
            PuzzleTextDefaults.MAX_ATTEMPTS_REACHED,
        )

        defaults.forEach { assertFalse(french.containsMatchIn(it), it) }
    }
}
