package btcrenaud.puzzle.entries.combination_lock

/** Result of pressing one digit of the lock. */
internal enum class DigitPress {
    /** The right digit, more of the code remains. */
    CORRECT_STEP,

    /** The right digit and the last of the code. */
    CODE_COMPLETE,

    /** Any other digit: the entry starts over. */
    WRONG,
}

/**
 * Judges the press of the digit at [pressedIndex] against [code].
 *
 * Digits are numbered from 0 in the order of the `digits` list, and `code` holds those same numbers:
 * the first listed position is digit 0, the second digit 1. Both sides are zero-based and compared
 * as is, so there is no offset between what `digits` documents and what `code` matches.
 */
internal fun judgeDigitPress(pressedIndex: Int, code: List<Int>, inputIndex: Int): DigitPress {
    val expected = code.getOrNull(inputIndex) ?: return DigitPress.WRONG
    if (pressedIndex != expected) return DigitPress.WRONG
    return if (inputIndex + 1 >= code.size) DigitPress.CODE_COMPLETE else DigitPress.CORRECT_STEP
}

/**
 * Code values that point at no digit. A lock with such a value can never be completed, and used to
 * go silent without a word, which is how a code written with numbers from 1 looked like a lock
 * "shifted by one". Returned so the activation can name them in the log.
 */
internal fun codeValuesOutsideDigits(code: List<Int>, digitCount: Int): List<Int> =
    code.filter { it !in 0 until digitCount }
