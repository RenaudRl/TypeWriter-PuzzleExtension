package btcrenaud.puzzle.entries.laser_grid

import btcrenaud.puzzle.PuzzleResult
import btcrenaud.puzzle.PuzzleType
import btcrenaud.puzzle.objective.BasePuzzleObjectiveEntry
import btcrenaud.puzzle.objective.DEFAULT_PUZZLE_ACTIVATION_RADIUS
import btcrenaud.puzzle.objective.DEFAULT_PUZZLE_COMPLETION_MESSAGE
import btcrenaud.puzzle.objective.PuzzleObjectiveDisplay
import btcrenaud.puzzle.objective.handlePuzzleResult
import btcrenaud.puzzle.objective.withoutUnsetAnchors
import btcrenaud.puzzle.render.PuzzleRenderers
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
import btcrenaud.puzzle.runtime.PuzzleScheduler
import com.typewritermc.engine.paper.utils.Sound
import com.typewritermc.engine.paper.utils.DefaultSoundId
import com.typewritermc.engine.paper.utils.toBukkitLocation
import org.bukkit.Color
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.block.BlockFace
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.block.Action
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Laser Grid puzzle -
 *
 * Uses particle beams for visualization. Mirrors redirect beams at 90-degree
 * angles based on which face is hit. Receivers activate when hit by their
 * required color. Puzzle solved when all receivers are active.
 *
 * This is a UNIFIED entry -
 * directly here instead of as separate @Entry classes.
 */

data class LaserEmitterDef(
    @Help("World position of the emitter.")
    val position: Var<Position> = ConstVar(Position.ORIGIN),
    @Help("Beam color.")
    val color: Var<BeamColor> = ConstVar(BeamColor.RED),
    @Help("Initial beam direction.")
    val direction: Var<BlockFace> = ConstVar(BlockFace.NORTH),
)

data class LaserMirrorDef(
    @Help("World position of the mirror.")
    val position: Var<Position> = ConstVar(Position.ORIGIN),
    @Help("Can players rotate this mirror by right-clicking? A right click on a side of the mirror sends the beam away from the player; a right click on its top or bottom turns it a quarter turn (north, east, south, west).")
    val rotatable: Var<Boolean> = ConstVar(true),
    @Help("Initial horizontal mirror direction. The test board uses this to require several rotations.")
    val initialDirection: Var<BlockFace> = ConstVar(BlockFace.NORTH),
    @Help("Material used for mirror visual.")
    val mirrorMaterial: Var<Material> = ConstVar(Material.WHITE_STAINED_GLASS),
)

data class LaserReceiverDef(
    @Help("World position of the receiver.")
    val position: Var<Position> = ConstVar(Position.ORIGIN),
    @Help("Required beam color.")
    val requiredColor: Var<BeamColor> = ConstVar(BeamColor.RED),
)

enum class BeamColor(val displayName: String, val red: Float, val green: Float, val blue: Float) {
    RED("Red", 1f, 0f, 0f),
    GREEN("Green", 0f, 1f, 0f),
    BLUE("Blue", 0f, 0f, 1f),
    YELLOW("Yellow", 1f, 1f, 0f),
    PURPLE("Purple", 1f, 0f, 1f),
    CYAN("Cyan", 0f, 1f, 1f),
    WHITE("White", 1f, 1f, 1f),
}

@Entry(
    "puzzle_laser_grid",
    "Laser grid puzzle -",
    "#E67E22",
    "mdi:laser"
)
@Tags("puzzle", "laser_grid")
class LaserGridEntry(
    override val id: String = "",
    override val name: String = "",

    override val puzzleType: PuzzleType = PuzzleType.LASER_GRID,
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
    override val hintMessage: Var<String> = ConstVar("<yellow>Redirect the beams to the receivers!"),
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
    @Help("Detection radius in blocks. The beams are only drawn for players standing in the world of the emitters, within this radius. 0 = no distance limit (the world is still enforced).")
    override val activationRadius: Var<Double> = ConstVar(DEFAULT_PUZZLE_ACTIVATION_RADIUS),

    @Help("Laser emitters in this puzzle.")
    val emitters: List<LaserEmitterDef> = emptyList(),
    @Help("Laser mirrors in this puzzle.")
    val mirrors: List<LaserMirrorDef> = emptyList(),
    @Help("Laser receivers in this puzzle.")
    val receivers: List<LaserReceiverDef> = emptyList(),
    @Help("Maximum beam reflections before stopping.")
    val maxReflections: Var<Int> = ConstVar(16),
    @Help("Maximum length of a beam, in blocks counted from its emitter. A beam also stops at a wall, at a receiver and at the edge of the loaded world: it never loads a chunk. Keep it as short as the board allows, a long beam costs server time. 0 or less = the default of 64 blocks, never unlimited.")
    val maxBeamLength: Var<Int> = ConstVar(BeamPath.DEFAULT_MAX_LENGTH),
    @Help("Beam particles per block along the beam (0.5 = one every two blocks). The beam runs through the centre of the blocks and the corners on the mirrors are always drawn. 0 = no beam drawn.")
    val beamDensity: Var<Double> = ConstVar(0.5),
    @Help("Sound on solve.")
    val solveSound: Sound = Sound(soundId = DefaultSoundId("minecraft:ui.toast.challenge_complete")),

    override val criteria: List<Criteria> = emptyList(),
) : AudienceEntry, BasePuzzleObjectiveEntry {

    override suspend fun display(): AudienceDisplay =
        LaserGridDisplay(this, emitters, mirrors, receivers, maxReflections, maxBeamLength, beamDensity, solveSound)
}

class LaserGridDisplay(
    private val entry: LaserGridEntry,
    private val emitterDefs: List<LaserEmitterDef>,
    private val mirrorDefs: List<LaserMirrorDef>,
    private val receiverDefs: List<LaserReceiverDef>,
    private val maxReflections: Var<Int>,
    private val maxBeamLength: Var<Int>,
    private val beamDensity: Var<Double>,
    private val solveSound: Sound,
) : PuzzleObjectiveDisplay<LaserGridEntry>(entry, entry.id), TickableDisplay {

    private var tickCounter = 0
    private val mirrorDirections = ConcurrentHashMap<UUID, ConcurrentHashMap<String, BlockFace>>()
    private val renderer = PuzzleRenderers.blocks

    override fun puzzleAnchors(player: Player): List<org.bukkit.Location> =
        (emitterDefs.map { it.position.get(player).toBukkitLocation() } +
            mirrorDefs.map { it.position.get(player).toBukkitLocation() } +
            receiverDefs.map { it.position.get(player).toBukkitLocation() })
            .withoutUnsetAnchors()

    override fun onPuzzleActivate(player: Player) {
        if (player !in this || isPuzzleSolved(player)) return
        val directions = ConcurrentHashMap<String, BlockFace>()
        mirrorDirections[player.uniqueId] = directions
        mirrorDefs.forEach { mirror ->
            val location = mirror.position.get(player).toBukkitLocation()
            directions[mirrorId(mirror, player)] = normalizeDirection(mirror.initialDirection.get(player))
            PuzzleScheduler.runAtEntity(player) {
                renderer.show(player, location, mirror.mirrorMaterial.get(player), puzzleId)
            }
        }
    }

    override fun onPuzzleDeactivate(player: Player) {
        mirrorDirections.remove(player.uniqueId)
        PuzzleScheduler.runAtEntity(player) { renderer.clearOwner(player, puzzleId) }
    }

    override fun tick() {
        tickCounter++
        if (tickCounter % 5 != 0) return
        // `players` lists the whole audience; `player !in this` below keeps the
        // trace for the ones actually standing at the board.
        val players = this.players
        if (players.isEmpty()) return

        players.forEach { player ->
            PuzzleScheduler.runAtEntity(player) {
                if (player.isDead || player !in this || isPuzzleSolved(player)) return@runAtEntity
                traceAndCheck(player)
            }
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    fun onPlayerInteract(event: PlayerInteractEvent) {
        val player = event.player
        if (player !in this) return
        if (event.hand != EquipmentSlot.HAND) return
        if (player.isDead) return
        if (isPuzzleSolved(player)) return

        val clickedBlock = event.clickedBlock ?: return
        if (event.action == Action.LEFT_CLICK_BLOCK) {
            // Hitting a drawn mirror makes the client break it; the server then answers with the real block.
            if (findMirror(player, clickedBlock.location) != null) renderer.resync(player)
            return
        }
        if (event.action != Action.RIGHT_CLICK_BLOCK) return

        if (!rotateMirror(player, clickedBlock.location, event.blockFace)) return
        event.isCancelled = true
        // The server answers a cancelled click with the real (empty) state of the block, which erased
        // the drawn mirror: replay the board so the mirror stays and only its direction changes.
        renderer.resync(player)
    }

    private fun findMirror(player: Player, clickedLocation: org.bukkit.Location): LaserMirrorDef? =
        mirrorDefs.firstOrNull { m ->
            val pos = m.position.get(player).toBukkitLocation()
            pos.blockX == clickedLocation.blockX && pos.blockY == clickedLocation.blockY &&
                pos.blockZ == clickedLocation.blockZ && pos.world?.uid == clickedLocation.world?.uid
        }

    private fun rotateMirror(
        player: Player,
        clickedLocation: org.bukkit.Location,
        clickedFace: BlockFace? = null,
    ): Boolean {

        val mirror = findMirror(player, clickedLocation) ?: return false

        if (!mirror.rotatable.get(player)) return false

        val mirrorId = mirrorId(mirror, player)
        val directions = mirrorDirections.computeIfAbsent(player.uniqueId) { ConcurrentHashMap() }
        val currentDir = directions[mirrorId] ?: BlockFace.NORTH
        val faceDirection = clickedFace?.oppositeFace?.takeIf { isHorizontal(it) }
        val newDir = faceDirection ?: when (currentDir) {
            BlockFace.NORTH -> BlockFace.EAST
            BlockFace.EAST -> BlockFace.SOUTH
            BlockFace.SOUTH -> BlockFace.WEST
            BlockFace.WEST -> BlockFace.NORTH
            else -> BlockFace.NORTH
        }
        directions[mirrorId] = newDir

        return true
    }

    private fun mirrorId(mirror: LaserMirrorDef, player: Player): String {
        val location = mirror.position.get(player).toBukkitLocation()
        return "${location.world?.uid}:${location.blockX}:${location.blockY}:${location.blockZ}"
    }

    private fun isHorizontal(face: BlockFace): Boolean = when (face) {
        BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST -> true
        else -> false
    }

    private fun normalizeDirection(direction: BlockFace): BlockFace = when (direction) {
        BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST -> direction
        else -> BlockFace.NORTH
    }

    private fun traceAndCheck(player: Player) {
        val maxRefl = maxReflections.get(player)
        if (receiverDefs.isEmpty() || emitterDefs.isEmpty()) return
        val receiverStates = mutableMapOf<Int, Boolean>()
        receiverDefs.indices.forEach { receiverStates[it] = false }

        for (emitter in emitterDefs) {
            val startPos = emitter.position.get(player).toBukkitLocation()
            val dir = emitter.direction.get(player)
            val color = emitter.color.get(player)

            traceRay(startPos, dir, color, maxRefl, receiverStates, player)
        }

        val allActive = receiverDefs.indices.all { receiverStates[it] == true }
        if (allActive && !service.getState(player.uniqueId, puzzleId).solved) {
            solveSound.play(player, null)
            handlePuzzleResult(PuzzleResult.COMPLETED, player, entry, service, puzzleId)
            removePlayer(player)
        }
    }

    private fun traceRay(
        startPos: org.bukkit.Location,
        startDir: BlockFace,
        color: BeamColor,
        maxReflections: Int,
        receiverStates: MutableMap<Int, Boolean>,
        player: Player,
    ) {
        // A particle packet carries coordinates and no world: sending one for a
        // beam that lives in another world draws it in front of the player,
        // wherever they are. This is what made the grid visible in every
        // dimension before the activation gate existed. Blocks of another world
        // also belong to another Folia region, so the whole trace is dropped.
        val world = startPos.world ?: return
        if (world.uid != player.world.uid) return

        // Positions may be fractional (an editor position taken where the admin stood): the beam only
        // reasons on block cells and is drawn through their centres.
        val receiverCells = receiverDefs.indices.mapNotNull { index ->
            cellInWorld(receiverDefs[index].position.get(player).toBukkitLocation(), world)?.let { it to index }
        }.reversed().toMap()
        val mirrorCells = mirrorDefs.mapNotNull { mirror ->
            cellInWorld(mirror.position.get(player).toBukkitLocation(), world)?.let { it to mirror }
        }.reversed().toMap()
        val directions = mirrorDirections[player.uniqueId]

        val trace = BeamPath.trace(
            emitter = BeamCell(startPos.blockX, startPos.blockY, startPos.blockZ),
            direction = stepOf(startDir),
            maxReflections = maxReflections,
            maxLength = maxBeamLength.get(player),
            mirrorDirectionAt = { cell ->
                mirrorCells[cell]?.let { stepOf(directions?.get(mirrorId(it, player)) ?: BlockFace.NORTH) }
            },
            receiverAt = { cell -> receiverCells[cell] },
            // Never read a block of an unloaded chunk: it would load it. The beam stops there instead.
            isBlocked = { cell ->
                !world.isChunkLoaded(cell.x shr 4, cell.z shr 4) ||
                    !world.getBlockAt(cell.x, cell.y, cell.z).isPassable
            },
        )

        val density = beamDensity.get(player)
        if (density > 0) drawBeam(player, world, trace.vertices, 1.0 / density, color)

        val receiverIndex = trace.receiverIndex ?: return
        if (receiverDefs[receiverIndex].requiredColor.get(player) == color) {
            receiverStates[receiverIndex] = true
        }
    }

    private fun drawBeam(
        player: Player,
        world: org.bukkit.World,
        vertices: List<BeamPoint>,
        spacing: Double,
        color: BeamColor,
    ) {
        val dust = Particle.DustOptions(
            Color.fromRGB(
                (color.red * 255).toInt(),
                (color.green * 255).toInt(),
                (color.blue * 255).toInt(),
            ),
            0.8f,
        )
        BeamPath.sample(vertices, spacing).forEach { point ->
            player.spawnParticle(
                Particle.DUST,
                org.bukkit.Location(world, point.x, point.y, point.z),
                1,
                0.0,
                0.0,
                0.0,
                0.0,
                dust,
            )
        }
    }

    private fun cellInWorld(location: org.bukkit.Location, world: org.bukkit.World): BeamCell? =
        if (location.world?.uid == world.uid) BeamCell(location.blockX, location.blockY, location.blockZ) else null

    private fun stepOf(face: BlockFace): BeamStep = BeamStep(face.modX, face.modY, face.modZ)

}






