package org.koremc.entity

import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import org.koremc.world.BlockPos
import org.koremc.world.FlatWorld
import org.koremc.world.MIN_Y
import org.koremc.world.MobTerrain
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A source of chance that always rolls the least it can, so every chance goal passes. */
private object Least : Random() {
    override fun nextBits(bitCount: Int) = 0
}

private class Farm(override val random: Random) : ProbeWorld

/** A mob as Kore's will be: its definition run, its body moving, its goals thinking. */
private class TestMob(definition: EntityDefinition, override val id: Long, x: Float, y: Float, z: Float, world: ProbeWorld, event: String = EntityDefinition.SPAWNED) : GoalMob, EntityView {
    val run = DefinedEntity(definition)
    private val world = world
    override val brain = Brain()
    override val identifier = definition.identifier
    override val definition get() = run.definition
    override val state get() = run.state
    override var health = 10f
    override val mover: Mover
    override val sitting = false
    override val owner: Long? get() = null
    override val tamed get() = traits.flag(28)
    override val trusted: Set<String> get() = emptySet()
    override val heldItem get() = org.koremc.entity.AIR

    init {
        run.init(event, Probe(this, world))
        mover = Mover(run.traits, x, y, z, identifier)
        mover.onGround = true
    }

    override val traits get() = run.traits
    override var loving = false
    override val riding get() = false
    override fun runTrigger(trigger: Trigger) = run.runTrigger(trigger, Probe(this, world))
    override fun evaluate(molang: Molang) = molang.number(Probe(this, world))

    fun kin() = Kin(id, identifier, mover.position.copyOf(), mover.width, mover.height, baby = traits.baby, inLove = loving)
}

/** The farm animals' goals, run by the game's selector in a real flat world. */
class GoalsTest {
    private val floor = MIN_Y + 1

    private fun world(): FlatWorld {
        assumeGameData()
        val data = vanillaData
        return FlatWorld(data.blocks, listOf(data.blocks.defaultOf("minecraft:stone")!!), traits = data.traits)
    }

    private fun FlatWorld.put(x: Int, y: Int, z: Int, name: String) {
        this[BlockPos(x, y, z)] = blocks.defaultOf(name)!!
    }

    private fun mob(identifier: String, id: Long, x: Float, z: Float, random: Random = Random(id), event: String = EntityDefinition.SPAWNED) =
        TestMob(assertNotNull(vanillaData.entities[identifier]), id, x, floor.toFloat(), z, Farm(random), event)

    /** Runs [mobs] for [ticks] ticks with [players] about, and what their goals did. */
    private fun run(world: FlatWorld, mobs: List<TestMob>, ticks: Int, random: Random = Random(1), players: List<Seen> = emptyList(), each: (Int) -> Unit = {}): List<GoalAct> {
        val terrain = MobTerrain(world)
        val finder = PathFinder(terrain)
        val acts = ArrayList<GoalAct>()
        for (tick in 0 until ticks) {
            val goalWorld = GoalWorld(players, mobs.map { it.kin() }, tick.toLong())
            for (mob in mobs) mob.aiTick(GoalContext(terrain, goalWorld, random, finder, acts))
            each(tick)
        }
        return acts
    }

    private fun TestMob.distanceTo(p: FloatArray) = sqrt(dist2(mover.position.let { floatArrayOf(it[0], 0f, it[2]) }, floatArrayOf(p[0], 0f, p[2])))

    private fun running(mob: TestMob) = mob.brain.goals().filter { it.second }.map { it.first::class.simpleName }

    @Test
    fun `a grown cow's goals are its file's, by priority`() {
        val world = world()
        val cow = mob("minecraft:cow", 1, 0.5f, 0.5f)
        run(world, listOf(cow), 1)
        // In component order, as the game's selector keeps them; by priority they're the file's.
        val goals = cow.brain.goals.sortedBy { it.priority }.map { it.goal::class.simpleName }
        assertEquals(listOf("FloatGoal", "PanicGoal", "MountPathingGoal", "BreedGoal", "TemptGoal", "FollowParentGoal", "StrollGoal", "LookAtPlayerGoal", "RandomLookGoal"), goals)
        assertEquals(1, goals.count { it == "BreedGoal" }, "a group's breed takes the base one's place")
    }

    @Test
    fun `a goal waits while a better one has its control, and runs beside one that doesn't`() {
        val world = world()
        val cow = mob("minecraft:cow", 1, 0.5f, 0.5f, Least)
        // The least roll strolls at once, and looks around; nothing has hurt it, so it doesn't panic.
        run(world, listOf(cow), 2, Least)
        val first = running(cow)
        assertTrue("StrollGoal" in first && "RandomLookGoal" in first, "running $first")
        // Hurt, it panics, and the stroll, which wants the same control, stops for it.
        cow.brain.hurtAt = 2
        cow.brain.hurtCause = "entity_attack"
        run(world, listOf(cow), 1, Least)
        val hurt = running(cow)
        assertTrue("PanicGoal" in hurt && "StrollGoal" !in hurt, "running $hurt")
        assertTrue(cow.brain.panicking)
    }

    @Test
    fun `a cow in deep water keeps itself afloat`() {
        val world = world()
        for (y in MIN_Y..MIN_Y + 1) for (x in -3..3) for (z in -3..3) world.put(x, y, z, "minecraft:air")
        for (y in floor - 1..floor + 6) for (x in -3..3) for (z in -3..3) world.put(x, y, z, "minecraft:water")
        val cow = mob("minecraft:cow", 1, 0.5f, 0.5f)
        cow.mover.teleport(0.5f, floor + 3f, 0.5f)
        val still = mob("minecraft:cow", 2, 0.5f, 0.5f)
        still.mover.teleport(0.5f, floor + 3f, 0.5f)
        still.brain.setGoals(emptyList(), still.traits.behaviors)
        run(world, listOf(cow, still), 200)
        assertTrue(cow.mover.position[1] > floor + 5f, "floated at ${cow.mover.position[1]}")
        assertTrue(still.mover.position[1] < floor, "sank to ${still.mover.position[1]}")
    }

    @Test
    fun `a hurt cow runs from whoever hurt it`() {
        val world = world()
        val cow = mob("minecraft:cow", 1, 0.5f, 0.5f)
        val player = Seen(100, floatArrayOf(0.5f, floor.toFloat(), -2.5f))
        cow.brain.hurtBy = 100L to 0L
        cow.brain.hurtAt = 0
        run(world, listOf(cow), 40, players = listOf(player))
        assertTrue(cow.mover.position[2] > 3f, "ran to ${cow.mover.position.toList()}")
    }

    @Test
    fun `a cow follows a player holding wheat, and not one holding nothing`() {
        val world = world()
        val tempted = mob("minecraft:cow", 1, 0.5f, 0.5f)
        val wheat = Seen(100, floatArrayOf(0.5f, floor.toFloat(), 10.5f), held = "minecraft:wheat")
        run(world, listOf(tempted), 200, players = listOf(wheat))
        assertTrue(tempted.distanceTo(wheat.feet) < 3.5f, "stopped ${tempted.distanceTo(wheat.feet)} off")
        assertTrue(tempted.brain.tempted)
        // It faces the player it follows.
        assertTrue(abs(tempted.mover.headYaw) < 15f, "head at ${tempted.mover.headYaw}")

        val idle = mob("minecraft:cow", 2, 40.5f, 0.5f)
        val nothing = Seen(101, floatArrayOf(40.5f, floor.toFloat(), 10.5f))
        run(world, listOf(idle), 60, Random(3), players = listOf(nothing))
        assertFalse(idle.brain.tempted)
    }

    @Test
    fun `two cows in love come together and breed`() {
        val world = world()
        val a = mob("minecraft:cow", 1, 0.5f, 0.5f)
        val b = mob("minecraft:cow", 2, 5.5f, 0.5f)
        a.loving = true
        b.loving = true
        val acts = run(world, listOf(a, b), 200)
        assertTrue(acts.any { it is GoalAct.Breed }, "they never bred")
        assertTrue(a.distanceTo(b.mover.position) < 2f)
    }

    @Test
    fun `a calf walks back to a grown cow`() {
        val world = world()
        val calf = mob("minecraft:cow", 1, 0.5f, 0.5f, event = EntityDefinition.BORN)
        assertTrue(calf.traits.baby)
        val mother = mob("minecraft:cow", 2, 7.5f, 0.5f)
        mother.brain.setGoals(emptyList(), mother.traits.behaviors)
        // It walks until it's within 3 blocks, where following stops, and is free to stroll off again.
        var nearest = Float.MAX_VALUE
        run(world, listOf(calf, mother), 100) { nearest = minOf(nearest, calf.distanceTo(mother.mover.position)) }
        assertTrue(nearest < 3.2f, "came no nearer than $nearest")
    }

    @Test
    fun `cows stroll about`() {
        val world = world()
        val cow = mob("minecraft:cow", 1, 0.5f, 0.5f)
        var furthest = 0f
        run(world, listOf(cow), 1200, Random(7)) { furthest = maxOf(furthest, cow.distanceTo(floatArrayOf(0.5f, 0f, 0.5f))) }
        assertTrue(furthest > 2f, "went no further than $furthest")
    }

    @Test
    fun `a sheep on grass bows its head and eats it, leaving dirt`() {
        val world = world()
        world.put(0, MIN_Y, 0, "minecraft:grass_block")
        val sheep = mob("minecraft:sheep", 1, 0.5f, 0.5f, Least)
        val acts = run(world, listOf(sheep), 40, Least)
        assertTrue(GoalAct.EatGrass in acts)
        val eat = acts.filterIsInstance<GoalAct.Eat>().single()
        assertEquals(GoalAct.Eat(0, MIN_Y, 0, "minecraft:dirt"), eat)
    }

    @Test
    fun `a cow turns its head to a player near it`() {
        val world = world()
        val cow = mob("minecraft:cow", 1, 0.5f, 0.5f, Least)
        // Only its look goal, which the least roll starts at once.
        cow.brain.setGoals(listOf(7 to assertNotNull(Goals.of(cow.traits.behaviors.first { it.name == "look_at_player" }))), cow.traits.behaviors)
        val player = Seen(100, floatArrayOf(4.5f, floor.toFloat(), 0.5f))
        run(world, listOf(cow), 20, Least, players = listOf(player))
        // East of it: yaw -90.
        assertEquals(-90f, cow.mover.headYaw, 2f)
    }
}
