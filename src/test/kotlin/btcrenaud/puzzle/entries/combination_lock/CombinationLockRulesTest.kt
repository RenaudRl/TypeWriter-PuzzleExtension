package btcrenaud.puzzle.entries.combination_lock

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CombinationLockRulesTest {

    private val code = listOf(0, 2, 1, 3)

    @Test
    fun `the first listed digit is digit 0 and matches code value 0`() {
        assertEquals(DigitPress.CORRECT_STEP, judgeDigitPress(pressedIndex = 0, code = code, inputIndex = 0))
    }

    @Test
    fun `the digit listed second matches code value 1 and not code value 2`() {
        val oneValueCode = listOf(1, 2)

        assertEquals(DigitPress.CORRECT_STEP, judgeDigitPress(pressedIndex = 1, code = oneValueCode, inputIndex = 0))
        assertEquals(DigitPress.WRONG, judgeDigitPress(pressedIndex = 2, code = oneValueCode, inputIndex = 0))
    }

    @Test
    fun `the full code in order completes the lock`() {
        val outcomes = code.mapIndexed { step, digit -> judgeDigitPress(digit, code, step) }

        assertEquals(
            listOf(DigitPress.CORRECT_STEP, DigitPress.CORRECT_STEP, DigitPress.CORRECT_STEP, DigitPress.CODE_COMPLETE),
            outcomes,
        )
    }

    @Test
    fun `a digit pressed out of turn is wrong`() {
        assertEquals(DigitPress.WRONG, judgeDigitPress(pressedIndex = 2, code = code, inputIndex = 0))
    }

    @Test
    fun `an input beyond the code is wrong rather than an error`() {
        assertEquals(DigitPress.WRONG, judgeDigitPress(pressedIndex = 0, code = code, inputIndex = code.size))
    }

    @Test
    fun `code values outside the digits are reported, in range values are not`() {
        assertEquals(emptyList(), codeValuesOutsideDigits(listOf(0, 1, 2), digitCount = 3))
        // A code written with numbers from 1 points one past the last digit.
        assertEquals(listOf(3), codeValuesOutsideDigits(listOf(1, 2, 3), digitCount = 3))
        assertEquals(listOf(-1, 5), codeValuesOutsideDigits(listOf(-1, 0, 5), digitCount = 4))
        assertTrue(codeValuesOutsideDigits(emptyList(), digitCount = 0).isEmpty())
    }
}
