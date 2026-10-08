package btcrenaud.puzzle.entries.combination_lock

import btcrenaud.puzzle.PuzzleResult
import btcrenaud.puzzle.PuzzleType
import btcrenaud.puzzle.objective.BasePuzzleObjectiveEntry
import btcrenaud.puzzle.objective.DEFAULT_PUZZLE_ACTIVATION_RADIUS
import btcrenaud.puzzle.objective.DEFAULT_PUZZLE_COMPLETION_MESSAGE
import btcrenaud.puzzle.objective.withoutUnsetAnchors
import btcrenaud.puzzle.objective.PuzzleObjectiveDisplay
import btcrenaud.puzzle.objective.handlePuzzleResult
import btcrenaud.puzzle.isPuzzleBlockPosition
import com.typewritermc.core.entries.Ref
import com.typewritermc.core.entries.emptyRef
import com.typewritermc.core.extension.annotations.Entry
import com.typewritermc.core.extension.annotations.Colored
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.extension.annotations.Placeholder
import com.typewritermc.core.extension.annotations.Tags
import com.typewritermc.core.utils.point.Position
import com.typewritermc.engine.paper.entry.Criteria
import com.typewritermc.engine.paper.entry.TriggerableEntry
import com.typewritermc.engine.paper.entry.entries.*
import com.typewritermc.engine.paper.utils.Sound
import com.typewritermc.engine.paper.utils.DefaultSoundId
import com.typewritermc.engine.paper.utils.toBukkitLocation
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.block.Action
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Entry(
    "puzzle_combination_lock",
    "Enter the correct code by pressing buttons/levers in sequence",
    "#E74C3C",
    "mdi:lock"
)
@Tags("puzzle", "combination_lock")
class CombinationLockEntry(
    override val id: String = "",
    override val name: String = "",

    override val puzzleType: PuzzleType = PuzzleType.COMBINATION_LOCK,
    override val fact: Ref<CachableFactEntry> = emptyRef(),
    override val amount: Var<Int> = ConstVar(1),
    override val timeLimit: Var<Int> = ConstVar(0),
    override val cooldownOnFail: Var<Int> = ConstVar(0),
    override val maxAttempts: Var<Int> = ConstVar(0),
    override val resetOnWrong: Var<Boolean> = ConstVar(true),
    override val showHints: Var<Boolean> = ConstVar(true),
    @Help("Chat message sent after each step of the puzzle when hints are on. {progress} is the steps done, {total} the steps needed. Leave it empty to send nothing.")
    @Placeholder
    @Colored
    override val hintMessage: Var<String> = ConstVar("<yellow>Enter the correct code sequence! {progress}/{total}"),
    @Help("Chat message sent once to the player who solves the puzzle. Leave it empty to send nothing.")
    @Placeholder
    @Colored
    override val completionMessage: Var<String> = ConstVar(DEFAULT_PUZZLE_COMPLETION_MESSAGE),
    override val onStart: Ref<TriggerableEntry> = emptyRef(),
    override val onComplete: Ref<TriggerableEntry> = emptyRef(),
    override val onFail: Ref<TriggerableEntry> = emptyRef(),
    override val onTimeout: Ref<TriggerableEntry> = emptyRef(),
    override val onLifespanExpire: Ref<TriggerableEntry> = emptyRef(),
    override val lifespan: Var<Int> = ConstVar(0),
    @Help("Share the progression with the players of the group set on the fact: a step, a mistake or the solve by one player applies to the others. Needs a fact with a group; has no effect without one.")
    override val isShared: Var<Boolean> = ConstVar(false),
    @Help("Detection radius in blocks. The lock only answers players standing in the world of the digits, within this radius. 0 = no distance limit (the world is still enforced).")
    override val activationRadius: Var<Double> = ConstVar(DEFAULT_PUZZLE_ACTIVATION_RADIUS),

    @Help("Digit button/lever positions. Digits are numbered from 0 in list order: the first position of the list is digit 0, the second is digit 1, and so on.")
    val digits: List<Var<Position>> = emptyList(),
    @Help("The unlock code as a list of digit numbers, counted from 0 like in the digits list. With 4 digits (0 to 3), [0, 2, 1, 3] means: press the 1st, 3rd, 2nd then 4th position of the digits list. A number outside 0 to (digits - 1) makes the lock ignore every press; the server log names it.")
    val code: List<Var<Int>> = emptyList(),
    @Help("Sound played when a digit is pressed (correct step).")
    val digitPressSound: Sound = Sound(soundId = DefaultSoundId("minecraft:block.note_block.pling")),
    @Help("Sound played when a wrong digit is pressed.")
    val wrongDigitSound: Sound = Sound(soundId = DefaultSoundId("minecraft:block.note_block.bass")),
    @Help("Sound played on puzzle completion.")
    val solveSound: Sound = Sound(soundId = DefaultSoundId("minecraft:ui.toast.challenge_complete")),

    override val criteria: List<Criteria> = emptyList(),

) : AudienceEntry, BasePuzzleObjectiveEntry {

    override suspend fun display(): AudienceDisplay =
        CombinationLockDisplay(
            this,
            digits, code,
            digitPressSound, wrongDigitSound, solveSound,
        )
}

class CombinationLockDisplay(
    private val entry: CombinationLockEntry,
    private val digits: List<Var<Position>>,
    private val code: List<Var<Int>>,
    private val digitPressSound: Sound,
    private val wrongDigitSound: Sound,
    private val solveSound: Sound,
) : PuzzleObjectiveDisplay<CombinationLockEntry>(entry, entry.id) {

    private val currentInputIndex = ConcurrentHashMap<UUID, Int>()
    private val logger = LoggerFactory.getLogger(CombinationLockDisplay::class.java)

    override fun puzzleAnchors(player: Player): List<org.bukkit.Location> =
        digits.map { it.get(player).toBukkitLocation() }.withoutUnsetAnchors()

    override fun onPuzzleActivate(player: Player) {
        if (player !in this || digits.isEmpty() || code.isEmpty()) return
        warnAboutUnreachableCode(player)
        currentInputIndex[player.uniqueId] = 0
    }

    private fun warnAboutUnreachableCode(player: Player) {
        val outside = codeValuesOutsideDigits(code.map { it.get(player) }, digits.size)
        if (outside.isEmpty()) return
        logger.warn(
            "Combination lock '{}': code value(s) {} point at no digit (digits are numbered from 0 to {}, in list order); " +
                "the lock ignores every press.",
            puzzleId, outside, digits.size - 1,
        )
    }

    override fun onPuzzleDeactivate(player: Player) {
        currentInputIndex.remove(player.uniqueId)
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    fun onPlayerInteract(event: PlayerInteractEvent) {
        val player = event.player
        if (player !in this) return
        if (event.hand != EquipmentSlot.HAND) return
        if (event.action != Action.RIGHT_CLICK_BLOCK && event.action != Action.LEFT_CLICK_BLOCK) return
        if (player.isDead) return

        val clickedBlock = event.clickedBlock ?: return
        if (processInteraction(player, clickedBlock.location)) event.isCancelled = true
    }

    private fun processInteraction(player: Player, clickedLocation: org.bukkit.Location): Boolean {
        // A solved lock lets its levers and buttons work like any other block.
        if (isPuzzleSolved(player)) return false

        val digitPositions = digits.map { it.get(player).toBukkitLocation() }
        val unlockCode = code.map { it.get(player) }

        if (unlockCode.isEmpty() || codeValuesOutsideDigits(unlockCode, digitPositions.size).isNotEmpty()) return false

        val clickedDigitIndex = digitPositions.indices.firstOrNull { index ->
            val pos = digitPositions[index]
            isPuzzleBlockPosition(pos, clickedLocation)
        } ?: return false

        if (service.isOnCooldown(player.uniqueId, puzzleId)) return true
        if (hasExceededMaxAttempts(player)) {
            handlePuzzleResult(PuzzleResult.MAX_ATTEMPTS_REACHED, player, entry, service, puzzleId)
            return true
        }

        val inputIndex = currentInputIndex[player.uniqueId] ?: 0
        if (inputIndex >= unlockCode.size) return true

        val press = judgeDigitPress(clickedDigitIndex, unlockCode, inputIndex)

        if (press == DigitPress.WRONG) {
            wrongDigitSound.play(player, null)

            clickedLocation.world?.spawnParticle(
                Particle.ANGRY_VILLAGER,
                clickedLocation.toCenterLocation(),
                3, 0.3, 0.3, 0.3, 0.0
            )

            currentInputIndex[player.uniqueId] = 0
            handlePuzzleResult(PuzzleResult.WRONG_RESET, player, entry, service, puzzleId)
            return true
        }

        digitPressSound.play(player, null)

        clickedLocation.world?.spawnParticle(
            Particle.HAPPY_VILLAGER,
            clickedLocation.toCenterLocation(),
            5, 0.3, 0.3, 0.3, 0.0
        )
        currentInputIndex[player.uniqueId] = inputIndex + 1

        if (press == DigitPress.CODE_COMPLETE) {
            solveSound.play(player, null)
            handlePuzzleResult(PuzzleResult.COMPLETED, player, entry, service, puzzleId)
            removePlayer(player)
        } else {
            // Fire STEP_CORRECT trigger for intermediate correct digits
            handlePuzzleResult(PuzzleResult.STEP_CORRECT, player, entry, service, puzzleId)
        }
        return true
    }
}

