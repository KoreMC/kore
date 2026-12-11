package org.koremc.entity

import org.koremc.registry.assumeGameData
import org.koremc.registry.gameData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A source of chance that always rolls the least it can. */
private object Lowest : Random() {
    override fun nextBits(bitCount: Int) = 0
}

/** An entity standing in a world of [biomeTags], as the server's will be. */
private class TestEntity(definition: EntityDefinition) : EntityView {
    val run = DefinedEntity(definition)
    override val definition get() = run.definition
    override val state get() = run.state
    override val traits get() = run.traits
    override var health = 10f
    override var riders = 0
    override var heldItem = AIR
}

private class TestWorld(val biomeTags: Set<String> = emptySet(), override val difficulty: Int = 2) : ProbeWorld {
    override val random: Random = Lowest
    override fun biomeTags(entity: EntityView) = biomeTags
}

private class TestPlayer(override val heldItem: String, override val interactionItem: String = heldItem) : PlayerView

/** The farm animals' components and sensors, read from the game's own files as Basalt reads them. */
class ComponentsTest {
    private lateinit var entities: EntityDefinitions

    @BeforeTest
    fun read() {
        assumeGameData()
        entities = EntityDefinitions.read(gameData.resolve("entities"))
    }

    private fun spawn(identifier: String, world: ProbeWorld = TestWorld()): Pair<TestEntity, ProbeWorld> {
        val entity = TestEntity(assertNotNull(entities[identifier]))
        entity.run.init(EntityDefinition.SPAWNED, Probe(entity, world))
        return entity to world
    }

    @Test
    fun `a grown cow is what its file makes it`() {
        val (cow, _) = spawn("minecraft:cow")
        val traits = cow.traits
        assertFalse(traits.baby)
        assertEquals(10f, traits.maxHealth)
        assertEquals(0.9f to 1.3f, traits.width to traits.height)
        assertEquals(listOf("cow", "mob"), traits.families)
        assertEquals(NavKind.WALK, traits.pathing.kind)
        assertEquals("loot_tables/entities/cow.json", traits.loot)
        assertEquals(listOf("minecraft:wheat" to null), traits.breedable?.breedItems)
        assertEquals("minecraft:cow", traits.breedable?.breedType("minecraft:cow")?.mate)
        assertTrue(traits.leashable != null && traits.rideable != null && traits.despawn != null)
        assertTrue(traits.hurtConditions.isEmpty(), "lava's is the world's own")
        assertTrue(traits.behaviors.any { it.name == "breed" }, "a grown cow breeds")
        val milking = traits.interactions.single()
        assertEquals("minecraft:milk_bucket", milking.transformToItem)
        assertEquals(listOf("milk"), milking.sounds)
        assertTrue(milking.useItem)
    }

    @Test
    fun `a cow is milked with a bucket and not with anything else`() {
        val (cow, world) = spawn("minecraft:cow")
        val milking = cow.traits.interactions.single().onInteract!!
        assertTrue(milking.passes(Probe(cow, world, Other.Player(TestPlayer("minecraft:bucket")))))
        assertFalse(milking.passes(Probe(cow, world, Other.Player(TestPlayer("minecraft:wheat")))))
        assertFalse(milking.passes(Probe(cow, world)), "nobody holds a bucket")
    }

    @Test
    fun `with Off-hand Parity, a cow's file takes the bucket from whichever hand the player uses, as the experiment's pack has it`() {
        val parity = entities + EntityDefinitions.read(gameData.resolve("experiments/offhand_parity/entities"))
        val cow = TestEntity(assertNotNull(parity["minecraft:cow"]))
        val world = TestWorld()
        cow.run.init(EntityDefinition.SPAWNED, Probe(cow, world))
        val milking = cow.traits.interactions.single().onInteract!!
        val offhandBucket = TestPlayer(heldItem = "minecraft:wheat", interactionItem = "minecraft:bucket")
        assertTrue(milking.passes(Probe(cow, world, Other.Player(offhandBucket))))
        assertFalse(milking.passes(Probe(cow, world, Other.Player(TestPlayer(heldItem = "minecraft:bucket", interactionItem = "minecraft:wheat")))), "the hand used holds wheat")
        val (vanilla, _) = spawn("minecraft:cow")
        assertFalse(vanilla.traits.interactions.single().onInteract!!.passes(Probe(vanilla, world, Other.Player(offhandBucket))), "without it, only the main hand's bucket milks")
    }

    @Test
    fun `a calf grows up when its time comes`() {
        val cow = TestEntity(assertNotNull(entities["minecraft:cow"]))
        val world = TestWorld()
        cow.run.state.push(cow.definition, "minecraft:cow_baby", added = true)
        cow.run.refresh()
        assertTrue(cow.traits.baby)
        assertEquals(0.5f, cow.traits.scale)
        val ageable = assertNotNull(cow.traits.ageable)
        assertEquals(24000, ageable.duration)
        assertEquals(listOf("minecraft:wheat"), ageable.feedItems)
        assertEquals(listOf(0.1f), ageable.feedGrowth)
        val probe = Probe(cow, world)
        var acts = emptyList<SensorAct>()
        for (tick in 1..ageable.duration) acts = cow.run.tick(tick.toLong(), probe)
        assertEquals(listOf<SensorAct>(SensorAct.GrewUp), acts)
        assertFalse(cow.traits.baby, "its grow up event took the baby group away")
        assertNotNull(cow.traits.breedable)
    }

    @Test
    fun `a chicken lays the egg of its climate`() {
        val (chicken, world) = spawn("minecraft:chicken", TestWorld(setOf("spawns_warm_variant_farm_animals")))
        val entries = chicken.traits.spawnEntity
        assertEquals(listOf("minecraft:egg", "minecraft:brown_egg", "minecraft:blue_egg"), entries.map { it.item })
        assertEquals(6000 to 12000, entries[0].wait)
        val probe = Probe(chicken, world)
        val laid = (1..6000).flatMap { chicken.run.tick(it.toLong(), probe) }
        assertEquals(listOf("minecraft:brown_egg"), laid.filterIsInstance<SensorAct.Lay>().map { it.entry.item })
        chicken.riders = 1
        assertTrue((1..6000).flatMap { chicken.run.tick(it.toLong(), probe) }.none { it is SensorAct.Lay }, "nor with a rider")
    }

    @Test
    fun `lightning turns a pig, unless it's peaceful`() {
        val (pig, world) = spawn("minecraft:pig")
        val lightning = { hurt: Pair<String, Boolean> -> Probe(pig, world, Other.Family("lightning"), hurt) }
        assertNull(pig.run.senseDamage("entity_attack", 5f, lightning, pig.health), "the sensor takes the damage")
        assertNotNull(pig.traits.transformation, "and it's turning")
        assertEquals("minecraft:pig_zombie", pig.traits.transformation?.into)
        assertEquals(10, pig.traits.transformation?.delay)

        val (calm, peaceful) = spawn("minecraft:pig", TestWorld(difficulty = 0))
        val hurt = calm.run.senseDamage("entity_attack", 5f, { Probe(calm, peaceful, Other.Family("lightning"), it) }, calm.health)
        assertEquals(SensedDamage(5f), hurt)
        assertNull(calm.traits.transformation)
        val byPlayer = calm.run.senseDamage("entity_attack", 5f, { Probe(calm, peaceful, Other.Player(TestPlayer(AIR)), it) }, calm.health)
        assertEquals(SensedDamage(5f), byPlayer)
    }

    @Test
    fun `a pig is ridden and steered with a carrot on a stick`() {
        val (pig, world) = spawn("minecraft:pig")
        assertNull(pig.traits.boostable, "not without a saddle")
        assertTrue(pig.run.runEvent("minecraft:on_saddled", Probe(pig, world)))
        assertTrue(pig.traits.flag(8), "saddled")
        assertEquals(listOf("minecraft:carrot_on_a_stick"), pig.traits.controlItems)
        assertEquals(listOf("minecraft:carrot_on_a_stick"), pig.traits.boostable?.items?.map { it.item })
        assertEquals("minecraft:fishing_rod", pig.traits.boostable?.items?.single()?.replace)
        assertEquals(60, pig.traits.boostable?.duration)
        val ambient = assertNotNull(pig.traits.ambient)
        assertEquals(60, ambient.every)
        assertEquals(listOf("ambient.baby"), ambient.picks.map { it.second })
    }

    @Test
    fun `a sheep comes in its climate's colour and can be dyed`() {
        val (sheep, _) = spawn("minecraft:sheep", TestWorld(setOf("spawns_cold_variant_farm_animals")))
        assertNotNull(sheep.traits.colour)
        assertEquals("action.interact.dye", sheep.traits.dyeable)
        assertTrue(sheep.traits.hasComponent("is_dyeable"))
        assertFalse(sheep.traits.flag(31), "not sheared")
    }

    @Test
    fun `old item names are today's`() {
        assertEquals("minecraft:carrot_on_a_stick", itemName("carrotOnAStick"))
        assertEquals("minecraft:red_wool", itemName("wool:14"))
        assertEquals("minecraft:milk_bucket", itemName("bucket:1"))
        assertEquals("minecraft:mutton", itemName("minecraft:muttonRaw"))
        assertEquals("test:thing", itemName("test:thing"))
    }

    @Test
    fun `every vanilla entity's components read`() {
        for (definition in entities.all) {
            val state = EntityState(definition)
            definition.traits(state)
            for ((name, _) in definition.groups) {
                state.push(definition, name, added = true)
                definition.traits(state)
            }
        }
    }
}
