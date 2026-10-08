package btcrenaud.puzzle.entries.lever_order

/**
 * Drawn power of a lever: its rest state, inverted once the player has flipped it.
 *
 * The rest state is the one the lever had when the player reached the board. Drawing "flipped" as
 * "powered" and "reset" as "unpowered" left every lever that rests powered stuck in the wrong
 * position after a wrong order, and made flipping it invisible.
 */
internal fun leverPowerFor(restPowered: Boolean, flipped: Boolean): Boolean = restPowered != flipped
