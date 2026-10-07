package btcrenaud.puzzle

import com.typewritermc.engine.paper.snippets.snippet

// Every text the Puzzle extension prints that is not a field of an entry is a Typewriter snippet: the server owner changes it in the
// snippets file and nothing is fixed in the code. The values below are the defaults a snippet starts from (see PuzzleTextDefaults).
// The texts specific to one puzzle (hints, completion, progress, the chat menu) are fields of its entry, not snippets.
// All text is MiniMessage. A snippet may use PlaceholderAPI placeholders; the {name} placeholders are listed in each description.

private const val COMMAND = "content.puzzle.command."
private const val PLAY = "content.puzzle.play."

private val noMenuText by snippet(
    COMMAND + "no_menu", PuzzleTextDefaults.NO_MENU,
    "Shown to a player who types /typewriter puzzle when no Puzzle Menu entry exists.",
)
private val listNoneText by snippet(
    COMMAND + "list.none", PuzzleTextDefaults.LIST_NONE,
    "Reply of /typewriter puzzle list when no puzzle entry is configured.",
)
private val listHeaderText by snippet(
    COMMAND + "list.header", PuzzleTextDefaults.LIST_HEADER,
    "First line of the reply of /typewriter puzzle list.",
)
private val listLineText by snippet(
    COMMAND + "list.line", PuzzleTextDefaults.LIST_LINE,
    "One line per puzzle in the reply of /typewriter puzzle list. {puzzle} is the entry id, {type} the puzzle type (Memory Sequence, ...).",
)
private val puzzleNotFoundText by snippet(
    COMMAND + "puzzle_not_found", PuzzleTextDefaults.PUZZLE_NOT_FOUND,
    "Reply of the start, join, stop, leaderboard and admin reset commands when the puzzle id is unknown. {puzzle} is the id typed.",
)
private val startAlreadyCompletedText by snippet(
    COMMAND + "start.already_completed", PuzzleTextDefaults.START_ALREADY_COMPLETED,
    "Reply of /typewriter puzzle start when the player already solved the puzzle. {player} is the player, {puzzle} the puzzle id.",
)
private val startStartedText by snippet(
    COMMAND + "start.started", PuzzleTextDefaults.START_STARTED,
    "Reply of /typewriter puzzle start once the puzzle begins. {type} is the puzzle type.",
)
private val joinAlreadyCompletedText by snippet(
    COMMAND + "join.already_completed", PuzzleTextDefaults.JOIN_ALREADY_COMPLETED,
    "Reply of /typewriter puzzle join when the player already solved the puzzle. {puzzle} is the puzzle id.",
)
private val joinJoinedText by snippet(
    COMMAND + "join.joined", PuzzleTextDefaults.JOIN_JOINED,
    "Reply of /typewriter puzzle join once the player joined a started puzzle. {type} is the puzzle type.",
)
private val stopNotActiveText by snippet(
    COMMAND + "stop.not_active", PuzzleTextDefaults.STOP_NOT_ACTIVE,
    "Reply of /typewriter puzzle stop <puzzle> when that puzzle is not running for the player. {puzzle} is the puzzle id.",
)
private val stopStoppedText by snippet(
    COMMAND + "stop.stopped", PuzzleTextDefaults.STOP_STOPPED,
    "Reply of /typewriter puzzle stop <puzzle> once the puzzle is stopped. {puzzle} is the puzzle id.",
)
private val stopAllNoneText by snippet(
    COMMAND + "stop.all_none", PuzzleTextDefaults.STOP_ALL_NONE,
    "Reply of /typewriter puzzle stop (no argument) when the player had no active puzzle.",
)
private val stopAllStoppedText by snippet(
    COMMAND + "stop.all_stopped", PuzzleTextDefaults.STOP_ALL_STOPPED,
    "Reply of /typewriter puzzle stop (no argument) once puzzles are stopped. {count} is how many.",
)
private val statusHeaderText by snippet(
    COMMAND + "status.header", PuzzleTextDefaults.STATUS_HEADER,
    "First line of the reply of /typewriter puzzle status.",
)
private val statusLineText by snippet(
    COMMAND + "status.line", PuzzleTextDefaults.STATUS_LINE,
    "One line per puzzle in the reply of /typewriter puzzle status. {puzzle} is the entry id, {status} one of the four status snippets below, {progress} the progress count.",
)
private val statusActiveText by snippet(
    COMMAND + "status.active", PuzzleTextDefaults.STATUS_ACTIVE,
    "The {status} of a puzzle the player is playing right now.",
)
private val statusCompletedText by snippet(
    COMMAND + "status.completed", PuzzleTextDefaults.STATUS_COMPLETED,
    "The {status} of a puzzle the player solved.",
)
private val statusStoppedText by snippet(
    COMMAND + "status.stopped", PuzzleTextDefaults.STATUS_STOPPED,
    "The {status} of a puzzle the player started and stopped without solving.",
)
private val statusInactiveText by snippet(
    COMMAND + "status.inactive", PuzzleTextDefaults.STATUS_INACTIVE,
    "The {status} of a puzzle the player never started.",
)
private val chainNotFoundText by snippet(
    COMMAND + "chain.not_found", PuzzleTextDefaults.CHAIN_NOT_FOUND,
    "Reply of /typewriter puzzle chain when no chain has that id or name. {chain} is what was typed.",
)
private val chainInvalidText by snippet(
    COMMAND + "chain.invalid", PuzzleTextDefaults.CHAIN_INVALID,
    "Reply of /typewriter puzzle chain when the chain is invalid or names puzzles that do not exist (a mistake of the entries). {chain} is the chain id.",
)
private val chainEmptyText by snippet(
    COMMAND + "chain.empty", PuzzleTextDefaults.CHAIN_EMPTY,
    "Reply of /typewriter puzzle chain when the chain has no puzzle to start (a mistake of the entries).",
)
private val chainStartedText by snippet(
    COMMAND + "chain.started", PuzzleTextDefaults.CHAIN_STARTED,
    "Reply of /typewriter puzzle chain once the chain begins. {chain} is the chain name, or its id when it has no name.",
)
private val statsHeaderText by snippet(
    COMMAND + "leaderboard.header", PuzzleTextDefaults.STATS_HEADER,
    "First line of the reply of /typewriter puzzle leaderboard. {puzzle} is the puzzle id.",
)
private val statsAttemptsText by snippet(
    COMMAND + "leaderboard.attempts", PuzzleTextDefaults.STATS_ATTEMPTS,
    "The attempts line of /typewriter puzzle leaderboard. {attempts} is the number of attempts of the player.",
)
private val statsSolvesText by snippet(
    COMMAND + "leaderboard.solves", PuzzleTextDefaults.STATS_SOLVES,
    "The solves line of /typewriter puzzle leaderboard. {solves} is the number of solves of the player.",
)
private val statsBestTimeText by snippet(
    COMMAND + "leaderboard.best_time", PuzzleTextDefaults.STATS_BEST_TIME,
    "The best time line of /typewriter puzzle leaderboard, only once the player has a best time. {seconds} is the time in seconds.",
)
private val leaderboardHeaderText by snippet(
    COMMAND + "leaderboard.rows_header", PuzzleTextDefaults.LEADERBOARD_HEADER,
    "Title above the ranking in /typewriter puzzle leaderboard.",
)
private val leaderboardLineText by snippet(
    COMMAND + "leaderboard.row", PuzzleTextDefaults.LEADERBOARD_LINE,
    "One ranking line of /typewriter puzzle leaderboard for a player without a best time. {rank} is the place (from 1), {player} the name, {solves} the solves.",
)
private val leaderboardLineTimedText by snippet(
    COMMAND + "leaderboard.row_timed", PuzzleTextDefaults.LEADERBOARD_LINE_TIMED,
    "One ranking line of /typewriter puzzle leaderboard for a player with a best time. Same placeholders as the row snippet, plus {seconds}, the best time.",
)
private val resetPlayerNotFoundText by snippet(
    COMMAND + "admin.reset.player_not_found", PuzzleTextDefaults.RESET_PLAYER_NOT_FOUND,
    "Reply of /typewriter puzzle admin reset when the player is not online. {player} is the name typed.",
)
private val resetDoneText by snippet(
    COMMAND + "admin.reset.done", PuzzleTextDefaults.RESET_DONE,
    "Reply of /typewriter puzzle admin reset once a puzzle is reset for one player. {puzzle} is the puzzle id, {player} the player.",
)
private val resetDoneGroupText by snippet(
    COMMAND + "admin.reset.done_group", PuzzleTextDefaults.RESET_DONE_GROUP,
    "Reply of /typewriter puzzle admin reset for a shared puzzle, which reopens it for the whole group. Same placeholders as the done snippet, plus {count}, the group members online.",
)
private val reloadDoneText by snippet(
    COMMAND + "admin.reload.done", PuzzleTextDefaults.RELOAD_DONE,
    "Reply of /typewriter puzzle admin reload.",
)

private val cooldownWaitText by snippet(
    PLAY + "cooldown_wait", PuzzleTextDefaults.COOLDOWN_WAIT,
    "Action bar shown to a player who interacts with a puzzle while its failure cooldown runs. {seconds} is the time left.",
)
private val maxAttemptsText by snippet(
    PLAY + "max_attempts", PuzzleTextDefaults.MAX_ATTEMPTS_REACHED,
    "Chat message sent to a player who used every attempt the puzzle allows (the Max attempts field of the entry).",
)

/** The texts of the Puzzle commands and of what every puzzle tells its players; each is a snippet, read when it is sent. */
internal object PuzzleTexts {

    val noMenu get() = noMenuText
    val listNone get() = listNoneText
    val listHeader get() = listHeaderText
    val listLine get() = listLineText
    val puzzleNotFound get() = puzzleNotFoundText
    val startAlreadyCompleted get() = startAlreadyCompletedText
    val startStarted get() = startStartedText
    val joinAlreadyCompleted get() = joinAlreadyCompletedText
    val joinJoined get() = joinJoinedText
    val stopNotActive get() = stopNotActiveText
    val stopStopped get() = stopStoppedText
    val stopAllNone get() = stopAllNoneText
    val stopAllStopped get() = stopAllStoppedText
    val statusHeader get() = statusHeaderText
    val statusLine get() = statusLineText
    val statusActive get() = statusActiveText
    val statusCompleted get() = statusCompletedText
    val statusStopped get() = statusStoppedText
    val statusInactive get() = statusInactiveText
    val chainNotFound get() = chainNotFoundText
    val chainInvalid get() = chainInvalidText
    val chainEmpty get() = chainEmptyText
    val chainStarted get() = chainStartedText
    val statsHeader get() = statsHeaderText
    val statsAttempts get() = statsAttemptsText
    val statsSolves get() = statsSolvesText
    val statsBestTime get() = statsBestTimeText
    val leaderboardHeader get() = leaderboardHeaderText
    val leaderboardLine get() = leaderboardLineText
    val leaderboardLineTimed get() = leaderboardLineTimedText
    val resetPlayerNotFound get() = resetPlayerNotFoundText
    val resetDone get() = resetDoneText
    val resetDoneGroup get() = resetDoneGroupText
    val reloadDone get() = reloadDoneText
    val cooldownWait get() = cooldownWaitText
    val maxAttempts get() = maxAttemptsText

    /**
     * Reads every snippet once so that they all register with the snippet database when the extension starts, and show
     * in the snippets file before the first command uses them. The file-level properties initialise together.
     */
    fun registerAll() {
        noMenuText.length
    }
}
