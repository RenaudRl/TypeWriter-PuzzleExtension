package btcrenaud.puzzle

/**
 * The defaults the snippets of [PuzzleTexts] start from. They live apart from the snippet declarations so that they
 * can be read without the Typewriter snippet database (the tests do). Each name tells the placeholders it uses.
 */
internal object PuzzleTextDefaults {

    // The replies of /typewriter puzzle ... (staff commands included: what shows in game is a snippet).
    const val NO_MENU = "<red>No puzzle menu configured."
    const val LIST_NONE = "<red>No puzzles configured."
    const val LIST_HEADER = "<gold>=== Available Puzzles ==="
    const val LIST_LINE = "<green>{puzzle} <gray>- {type}"
    const val PUZZLE_NOT_FOUND = "<red>Puzzle not found: <white>{puzzle}"
    const val START_ALREADY_COMPLETED =
        "<yellow>Puzzle already completed. Use <white>/typewriter puzzle admin reset {player} {puzzle}<yellow> to replay it."
    const val START_STARTED = "<green>Starting puzzle: <white>{type}"
    const val JOIN_ALREADY_COMPLETED = "<yellow>Puzzle already completed for you: <white>{puzzle}"
    const val JOIN_JOINED = "<green>Joined puzzle: <white>{type}"
    const val STOP_NOT_ACTIVE = "<gray>Puzzle is not active: <white>{puzzle}"
    const val STOP_STOPPED = "<yellow>Stopped puzzle: <white>{puzzle}"
    const val STOP_ALL_NONE = "<gray>No active puzzle."
    const val STOP_ALL_STOPPED = "<yellow>Stopped <white>{count} <yellow>puzzle(s)."
    const val STATUS_HEADER = "<gold>=== Puzzle Status ==="
    const val STATUS_LINE = "<gray>{puzzle}: {status} <dark_gray>progress={progress}"
    const val STATUS_ACTIVE = "<green>ACTIVE"
    const val STATUS_COMPLETED = "<aqua>COMPLETED"
    const val STATUS_STOPPED = "<yellow>STOPPED"
    const val STATUS_INACTIVE = "<gray>INACTIVE"
    const val CHAIN_NOT_FOUND = "<red>Chain not found: <white>{chain}"
    const val CHAIN_INVALID = "<red>Chain is invalid or contains unresolved puzzles: <white>{chain}"
    const val CHAIN_EMPTY = "<red>Chain has no resolvable puzzle entries."
    const val CHAIN_STARTED = "<green>Starting puzzle chain: <white>{chain}"
    const val STATS_HEADER = "<gold>=== Puzzle Stats: <white>{puzzle} <gold>==="
    const val STATS_ATTEMPTS = "<gray>Attempts: <white>{attempts}"
    const val STATS_SOLVES = "<gray>Solves: <white>{solves}"
    const val STATS_BEST_TIME = "<gray>Best time: <white>{seconds}s"
    const val LEADERBOARD_HEADER = "<gold>--- Leaderboard ---"
    const val LEADERBOARD_LINE = "<gray>#{rank} <white>{player} <gray>- <white>{solves} solves"
    const val LEADERBOARD_LINE_TIMED = "<gray>#{rank} <white>{player} <gray>- <white>{solves} solves <gray>{seconds}s"
    const val RESET_PLAYER_NOT_FOUND = "<red>Player not found: <white>{player}"
    const val RESET_DONE = "<green>Reset puzzle <white>{puzzle} <green>for <white>{player}"
    const val RESET_DONE_GROUP =
        "<green>Reset puzzle <white>{puzzle} <green>for <white>{player} <green>and its group (<white>{count}<green> online)"
    const val RELOAD_DONE = "<green>Puzzle runtime states cleared."

    // What every puzzle tells a player who plays it.
    const val COOLDOWN_WAIT = "<red>Puzzle on cooldown — <white>{seconds}s"
    const val MAX_ATTEMPTS_REACHED = "<red>Too many mistakes — restart the puzzle to try again."
}
