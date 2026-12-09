package org.koremc.world

import org.koremc.entity.Death
import org.koremc.entity.Seen
import org.koremc.registry.BiomeDefinition
import org.koremc.registry.BlockState
import org.koremc.registry.ItemStacks
import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A source of chance that always rolls the least it can, so every chance goal passes. */
private object Least : Random() {
    override fun nextBits(bitCount: Int) = 0
}

/** Cows, pigs, sheep and chickens, running their entity files. */
class MobsTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks

    // A world of a layer of dirt under grass: its top is at y -62, and mobs stand on it at -62.
    private val ground = MIN_Y + 2f

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf(block("minecraft:dirt"), block("minecraft:grass_block")))
        world.entities = data.entities
        world.loot = data.loot
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    private fun tick(times: Int = 1): List<MobNews> = (1..times).flatMap { world.tickMobs(items, Random(it)) }

    @Test
    fun `mobs fall and land, hurt by a long fall, but a chicken flaps down slowly, unhurt`() {
        val cow = world.spawnMob(MobKind.COW, Vec3(0.5f, ground + 10, 0.5f))
        val chicken = world.spawnMob(MobKind.CHICKEN, Vec3(4.5f, ground + 10, 0.5f))
        tick(5)
        assertTrue(chicken.position.y > cow.position.y, "the chicken falls slower")
        tick(150)
        assertEquals(ground, cow.position.y)
        assertTrue(cow.onGround)
        assertEquals(10f - 7f, cow.health, "a ten-block fall hurts by seven")
        assertEquals(ground, chicken.position.y)
        assertEquals(4f, chicken.health)
    }

    @Test
    fun `a sprinting hit sends a mob away at the classic push, however fast it was going`() {
        val cow = world.spawnMob(MobKind.COW, Vec3(0.5f, ground, 0.5f))
        cow.knockedTo(Vec3(2f, 1f, 0f))
        cow.pushed(Vec3(-1.5f, ground, 0.5f), meleePush(0, sprinting = true))
        assertEquals(0.54f, cow.velocity.x, 1e-5f)
        assertEquals(0.4f, cow.velocity.y, 1e-5f)
        assertEquals(0f, cow.velocity.z)
    }

    @Test
    fun `a hit hurts and knocks back, a weaker one straight after doesn't, and a harder one hurts by the difference`() {
        val pig = world.spawnMob(MobKind.PIG, Vec3(0.5f, ground, 0.5f))
        val news = mutableListOf<MobNews>()
        assertTrue(pig.hurt(3f, news, byPlayer = true))
        pig.knockBack(Vec3(-1f, ground, 0.5f))
        assertTrue(pig.velocity.x > 0 && pig.velocity.y > 0)
        assertFalse(pig.hurt(2f, news))
        assertTrue(pig.hurt(5f, news))
        assertEquals(10f - 5f, pig.health)
        assertEquals(listOf(MobDoing.HURT, MobDoing.HURT), news.map { it.doing })
        assertEquals(listOf(HURT_SOUND, HURT_SOUND), news.map { it.sound })
    }

    @Test
    fun `a mob that dies lies a second, then drops its loot, cooked if it burned, and experience if a player killed it`() {
        val cow = world.spawnMob(MobKind.COW, Vec3(0.5f, ground, 0.5f))
        val news = mutableListOf<MobNews>()
        cow.setOnFire(100)
        assertTrue(cow.hurt(20f, news, byPlayer = true))
        assertEquals(MobDoing.DIED, news.single().doing)
        assertEquals(DEATH, news.single().sound)
        tick(19)
        assertTrue(world.mobs.isNotEmpty())
        tick()
        assertTrue(world.mobs.isEmpty())
        val dropped = world.items.map { it.stack.item.name }.toSet()
        assertTrue("minecraft:cooked_beef" in dropped, "dropped $dropped")
        assertFalse("minecraft:beef" in dropped)
        assertTrue(world.orbs.isNotEmpty())
    }

    @Test
    fun `babies drop nothing, nor does anything with doMobLoot off, and a sheep drops its wool unless it's sheared`() {
        world.spawnMob(MobKind.COW, Vec3(0.5f, ground, 0.5f), baby = true).kill()
        tick(DYING)
        assertTrue(world.items.isEmpty())

        val sheep = world.spawnMob(MobKind.SHEEP, Vec3(0.5f, ground, 0.5f))
        sheep.colour = 14
        sheep.kill()
        tick(DYING)
        assertEquals(setOf("minecraft:red_wool", "minecraft:mutton"), world.items.map { it.stack.item.name }.toSet())
        world.items.toList().forEach { world.removeItem(it.id) }
        assertTrue(world.orbs.isEmpty(), "nobody killed it")

        val sheared = world.spawnMob(MobKind.SHEEP, Vec3(0.5f, ground, 0.5f))
        sheared.shear()
        sheared.kill()
        tick(DYING)
        assertEquals(setOf("minecraft:mutton"), world.items.map { it.stack.item.name }.toSet())
        world.items.toList().forEach { world.removeItem(it.id) }

        world.rules.set("doMobLoot", false)
        world.spawnMob(MobKind.PIG, Vec3(0.5f, ground, 0.5f)).kill()
        tick(DYING)
        assertTrue(world.items.isEmpty())
    }

    @Test
    fun `lava hurts a mob and sets it burning, which hurts it on after, until it's out`() {
        val chicken = world.spawnMob(MobKind.CHICKEN, Vec3(0.5f, ground, 0.5f))
        world.set(BlockPos(0, ground.toInt(), 0), block("minecraft:lava"))
        tick()
        assertTrue(chicken.dead, "4 damage kills a chicken")
        assertTrue(chicken.fireTicks > 0)
    }

    @Test
    fun `cows, pigs and chickens come in their biome's climate, and sheep in its colours`() {
        assertEquals(TEMPERATE_VARIANT, Climate.of(biome("minecraft:plains")).farmAnimals)
        assertEquals(WARM_VARIANT, Climate.of(biome("minecraft:desert")).farmAnimals)
        assertEquals(COLD_VARIANT, Climate.of(biome("minecraft:ice_plains")).farmAnimals)

        world.climate = Climate.of(biome("minecraft:desert"))
        assertEquals(WARM_VARIANT, world.spawnMob(MobKind.COW, Vec3(0.5f, ground, 0.5f)).climate)
        assertEquals(TEMPERATE_VARIANT, world.spawnMob(MobKind.SHEEP, Vec3(0.5f, ground, 0.5f)).climate, "sheep have no climate variant")
        val random = Random(7)
        val colours = List(200) { world.spawnMob(MobKind.SHEEP, Vec3(0.5f, ground, 0.5f), random = random).colour }
        assertTrue(colours.count { it == COLOURS.indexOf("brown") } > 150, "warm sheep are mostly brown")

        world.climate = Climate.of(biome("minecraft:ice_plains"))
        val cold = List(200) { world.spawnMob(MobKind.SHEEP, Vec3(0.5f, ground, 0.5f), random = random).colour }
        assertTrue(cold.count { it == COLOURS.indexOf("black") } > 150, "cold sheep are mostly black")
    }

    private fun biome(name: String) = BiomeDefinition(name, null, 0.8f, 0.4f, 0f, 0.1f, 0.2f, 0, true, emptyList())

    @Test
    fun `a chicken lays an egg of its climate now and then, with a plop`() {
        val chicken = world.spawnMob(MobKind.CHICKEN, Vec3(0.5f, ground, 0.5f), variant = COLD_VARIANT)
        chicken.eggIn = 1
        val news = tick()
        assertTrue(news.any { it.sound == PLOP })
        assertEquals("minecraft:blue_egg", world.items.single().stack.item.name)
        assertTrue(chicken.eggIn > 5000)
    }

    @Test
    fun `fed babies grow up sooner, and two in love near each other have a baby of one's climate`() {
        val calf = world.spawnMob(MobKind.COW, Vec3(0.5f, ground, 0.5f), baby = true)
        assertEquals(0.5f, calf.scale)
        repeat(10) { calf.feedBaby() }
        assertFalse(calf.baby)
        assertTrue(calf.reshaped)

        val warm = world.spawnMob(MobKind.COW, Vec3(3.5f, ground, 0.5f), variant = WARM_VARIANT)
        val cold = world.spawnMob(MobKind.COW, Vec3(9.5f, ground, 0.5f), variant = COLD_VARIANT)
        assertTrue(warm.canFallInLove)
        warm.fallInLove()
        cold.fallInLove()
        assertFalse(warm.canFallInLove)
        // They walk together, and breed once they're close.
        val news = mutableListOf<MobNews>()
        for (t in 1..300) {
            news += world.tickMobs(items, Random(t))
            if (world.mobs.any { it.baby }) break
        }
        val baby = world.mobs.single { it.baby }
        assertTrue(baby.climate == WARM_VARIANT || baby.climate == COLD_VARIANT)
        assertEquals(MobKind.COW, baby.kind)
        assertEquals(MobDoing.HEARTS, news.single { it.mob === baby }.doing)
        assertEquals(0, warm.inLove)
        assertEquals(BREED_COOLDOWN, warm.breedCooldown)
        assertTrue(world.orbs.isNotEmpty())
        assertFalse(warm.canFallInLove)
    }

    @Test
    fun `mobs in love too far apart, or of different kinds, don't breed`() {
        val cow = world.spawnMob(MobKind.COW, Vec3(0.5f, ground, 0.5f))
        val pig = world.spawnMob(MobKind.PIG, Vec3(1.5f, ground, 0.5f))
        val far = world.spawnMob(MobKind.COW, Vec3(80.5f, ground, 0.5f))
        listOf(cow, pig, far).forEach { it.fallInLove() }
        tick()
        assertTrue(world.mobs.none { it.baby })
        tick(LOVE_TICKS)
        assertEquals(0, cow.inLove, "love wears off")
    }

    @Test
    fun `an egg hatches a chick an eighth of the time, of the egg's climate`() {
        var hatched = 0
        repeat(400) { seed ->
            val chicks = world.hatchEgg(Vec3(0.5f, ground, 0.5f), WARM_VARIANT, Random(seed))
            hatched += chicks.size
            assertTrue(chicks.all { it.baby && it.kind == MobKind.CHICKEN && it.climate == WARM_VARIANT })
        }
        assertTrue(hatched in 30..80, "hatched $hatched")
    }

    @Test
    fun `animals appear in packs on grass near players, up to a cap`() {
        val player = Vec3(0.5f, ground, 0.5f)
        val random = Random(3)
        repeat(40000) { world.spawnAnimals(listOf(player), random) }
        assertTrue(world.mobs.size in 2..ANIMAL_CAP_FOR_TEST + 3, "${world.mobs.size} appeared")
        for (mob in world.mobs) {
            assertEquals(ground, mob.position.y)
            val distance = mob.position.distanceTo(player)
            assertTrue(distance in 18.0..56.0, "$distance away")
        }
    }

    @Test
    fun `mobs save as the game's entities, with their climate and voice by name, and come back as they were`() {
        val cow = world.spawnMob(MobKind.COW, Vec3(20.5f, ground, 3.5f), yaw = 90f, variant = COLD_VARIANT)
        cow.health = 6f
        val lamb = world.spawnMob(MobKind.SHEEP, Vec3(1.5f, ground, 1.5f), baby = true)
        lamb.colour = 3
        val saved = world.savedActors()
        val record = saved.getValue(ChunkPos(1, 0)).single()
        assertEquals("minecraft:cow", record.getString("identifier"))
        assertEquals("cold", record.getCompound("properties").getString(CLIMATE_VARIANT))
        assertEquals(listOf("+minecraft:cow", "+minecraft:cow_adult"), record.getList("definitions", org.cloudburstmc.nbt.NbtType.STRING))

        val loaded = FlatWorld(data.blocks, listOf(block("minecraft:dirt"), block("minecraft:grass_block")))
        saved.values.flatten().forEach { assertTrue(loaded.restoreActor(it, items)) }
        val back = loaded.mobs.single { it.kind == MobKind.COW }
        assertEquals(COLD_VARIANT, back.climate)
        assertEquals(cow.voice, back.voice)
        assertEquals(6f, back.health)
        assertEquals(90f, back.yaw)
        assertEquals(Vec3(20.5f, ground, 3.5f), back.position)
        val lambBack = loaded.mobs.single { it.kind == MobKind.SHEEP }
        assertTrue(lambBack.baby)
        assertEquals(3, lambBack.colour)
        assertNotNull(MobKind.of("minecraft:chicken"))
        assertNull(MobKind.of("minecraft:zombie"))
        assertEquals(MobKind.PIG, MobKind.hatchedFrom("minecraft:pig_spawn_egg"))
    }

    private fun seen(id: Long, x: Float, z: Float, held: String = "minecraft:air") = Seen(id, floatArrayOf(x, ground, z), held = held)

    @Test
    fun `a cow walks to a player holding wheat, turning its head to them`() {
        val cow = world.spawnMob(MobKind.COW, Vec3(0.5f, ground, 0.5f))
        val player = seen(1000, 0.5f, 12.5f, held = "minecraft:wheat")
        var moved = false
        repeat(200) {
            world.tickMobs(items, Random(it), listOf(player))
            moved = moved || cow.moved
            cow.shown()
        }
        assertTrue(moved, "those who see it hear it moved")
        assertTrue(cow.position.distanceTo(Vec3(0.5f, ground, 12.5f)) < 3.5f, "it stopped at ${cow.position}")
        // Facing +z, yaw 0.
        assertEquals(0f, cow.headYaw, 15f)
    }

    @Test
    fun `a pig hit by a player runs from them`() {
        val pig = world.spawnMob(MobKind.PIG, Vec3(0.5f, ground, 0.5f))
        val player = seen(1000, 0.5f, -1.5f)
        assertTrue(pig.hurt(1f, mutableListOf(), byPlayer = true, attacker = 1000))
        repeat(60) { world.tickMobs(items, Random(it), listOf(player)) }
        assertTrue(pig.position.z > 4f, "it ran to ${pig.position}")
    }

    @Test
    fun `a sheared sheep eats the grass under it, which grows its wool back and leaves dirt`() {
        val sheep = world.spawnMob(MobKind.SHEEP, Vec3(0.5f, ground, 0.5f))
        sheep.shear()
        val under = BlockPos(0, MIN_Y + 1, 0)
        val news = mutableListOf<MobNews>()
        repeat(60) { news += world.tickMobs(items, Least) }
        assertTrue(news.any { it.mob === sheep && it.doing == MobDoing.EAT_GRASS }, "it bowed its head")
        assertEquals(under, news.mapNotNull { it.changed }.single())
        assertEquals("minecraft:dirt", world.stateAt(under)?.name)
        assertFalse(sheep.sheared)
    }

    @Test
    fun `with mobGriefing off a sheep eats without taking the grass`() {
        world.rules.set("mobGriefing", false)
        val sheep = world.spawnMob(MobKind.SHEEP, Vec3(0.5f, ground, 0.5f))
        sheep.shear()
        val news = mutableListOf<MobNews>()
        repeat(60) { news += world.tickMobs(items, Least) }
        assertTrue(news.none { it.changed != null })
        assertEquals("minecraft:grass_block", world.stateAt(BlockPos(0, MIN_Y + 1, 0))?.name)
        assertFalse(sheep.sheared)
    }

    @Test
    fun `a world made without the game's entity files still has mobs that fall, with no minds`() {
        val bare = FlatWorld(data.blocks, listOf(block("minecraft:dirt"), block("minecraft:grass_block")))
        val cow = bare.spawnMob(MobKind.COW, Vec3(0.5f, ground + 5, 0.5f))
        repeat(100) { bare.tickMobs(items, Random(it), listOf(seen(1000, 0.5f, 4.5f, held = "minecraft:wheat"))) }
        assertEquals(ground, cow.position.y)
        assertEquals(0.5f, cow.position.z)
        assertTrue(cow.brain.goals.isEmpty())
    }

    @Test
    fun `a calf grows up into its file's grown goals`() {
        val calf = world.spawnMob(MobKind.COW, Vec3(0.5f, ground, 0.5f), baby = true)
        assertTrue(calf.traits.baby)
        repeat(10) { calf.feedBaby() }
        assertFalse(calf.traits.baby)
        world.tickMobs(items)
        assertTrue(calf.brain.goals.any { it.goal::class.simpleName == "BreedGoal" })
    }

    @Test
    fun `the game's loot tables are read, and a burning cow drops cooked beef by its table`() {
        assertTrue(data.loot.size > 100, "read ${data.loot.size} tables")
        val drops = data.loot.roll("loot_tables/entities/cow.json", Death(onFire = true), Random(1))
        assertTrue(drops.any { it.name == "minecraft:cooked_beef" }, "dropped $drops")
        assertTrue(drops.none { it.name == "minecraft:beef" })
        // A sheep's wool is its colour, by the old name and data the table gives it.
        val wool = data.loot.roll("loot_tables/entities/sheep.json", Death(colour = 14), Random(1))
        assertTrue(wool.any { it.name == "minecraft:red_wool" }, "dropped $wool")
    }

    @Test
    fun `rabbits run their file, with a coat, hopping to a carrot and away from a player near them`() {
        val rabbit = world.spawnMob(MobKind.RABBIT, Vec3(0.5f, ground, 0.5f), random = Random(4))
        rabbit.runEvent("grow_up")
        assertFalse(rabbit.baby)
        assertTrue(rabbit.variant in 0..5)
        assertEquals(3f, rabbit.maxHealth)
        val carrot = seen(1000, 0.5f, 10.5f, held = "minecraft:carrot")
        var hopped = false
        repeat(200) {
            world.tickMobs(items, Random(it), listOf(carrot))
            hopped = hopped || rabbit.jumpDuration > 0
        }
        assertTrue(hopped, "it hopped")
        assertTrue(rabbit.position.z > 6f, "it came to ${rabbit.position}")

        val shy = world.spawnMob(MobKind.RABBIT, Vec3(40.5f, ground, 0.5f), random = Random(4))
        shy.runEvent("grow_up")
        val player = seen(1001, 40.5f, 3.5f)
        repeat(100) { world.tickMobs(items, Random(it), listOf(player)) }
        assertTrue(shy.position.distanceTo(Vec3(40.5f, ground, 3.5f)) > 6f, "it stayed at ${shy.position}")
    }

    @Test
    fun `a rabbit eats from ripe carrots, which grow back a stage, unless mobGriefing is off`() {
        val farmland = BlockPos(3, MIN_Y + 1, 0)
        val carrots = BlockPos(3, MIN_Y + 2, 0)
        world[farmland] = block("minecraft:farmland")
        world[carrots] = assertNotNull(data.blocks.find("minecraft:carrots", block("minecraft:carrots").properties + ("growth" to 7)))
        val rabbit = world.spawnMob(MobKind.RABBIT, Vec3(0.5f, ground, 0.5f), random = Random(4))
        rabbit.runEvent("grow_up")
        val news = mutableListOf<MobNews>()
        repeat(300) { news += world.tickMobs(items, Random(it)) }
        val growth = world.stateAt(carrots)?.properties?.get("growth") as Int
        assertTrue(growth < 7, "still at $growth")
        assertTrue(news.any { it.changed == carrots })
    }

    @Test
    fun `a mooshroom sheared by its file's event becomes a cow where it stood`() {
        val mooshroom = world.spawnMob(MobKind.MOOSHROOM, Vec3(0.5f, ground, 0.5f), yaw = 45f, random = Random(2))
        mooshroom.runEvent("minecraft:become_red_adult")
        assertFalse(mooshroom.baby)
        mooshroom.runEvent("minecraft:become_brown_adult")
        assertEquals(1, mooshroom.variant, "brown")
        mooshroom.runEvent("become_cow")
        assertNotNull(mooshroom.transformation)
        tick()
        val cow = world.mobs.single()
        assertEquals(MobKind.COW, cow.kind)
        assertEquals(mooshroom.position, cow.position)
        assertNull(world.mobWith(mooshroom.id))
    }

    @Test
    fun `lightning turns a mooshroom brown and back unhurt, and hurts and burns a cow`() {
        val mooshroom = world.spawnMob(MobKind.MOOSHROOM, Vec3(0.5f, ground, 0.5f), random = Random(2))
        assertEquals(0, mooshroom.variant, "red")
        val news = world.strikeMobs(Vec3(1f, ground, 1f))
        assertEquals(1, mooshroom.variant, "brown")
        assertEquals(mooshroom.maxHealth, mooshroom.health)
        assertTrue(news.any { it.sound == "convert_mooshroom" })
        assertTrue(mooshroom.reshaped, "its new coat is shown")
        world.strikeMobs(Vec3(1f, ground, 1f))
        assertEquals(0, mooshroom.variant, "red again")

        val cow = world.spawnMob(MobKind.COW, Vec3(20.5f, ground, 0.5f))
        world.strikeMobs(Vec3(21f, ground, 1f))
        assertEquals(10f - 5f, cow.health)
        assertTrue(cow.fireTicks > 0)
        // Too far off, it's left alone.
        val far = world.spawnMob(MobKind.COW, Vec3(40.5f, ground, 0.5f))
        world.strikeMobs(Vec3(45f, ground, 1f))
        assertEquals(10f, far.health)
    }

    @Test
    fun `a rabbit saves its groups and comes back with its coat`() {
        val rabbit = world.spawnMob(MobKind.RABBIT, Vec3(1.5f, ground, 1.5f), random = Random(4))
        rabbit.runEvent("grow_up")
        rabbit.runEvent("in_desert")
        assertEquals(4, rabbit.variant)
        val saved = world.savedActors()
        val loaded = FlatWorld(data.blocks, listOf(block("minecraft:dirt"), block("minecraft:grass_block")))
        loaded.entities = data.entities
        saved.values.flatten().forEach { assertTrue(loaded.restoreActor(it, items)) }
        val back = loaded.mobs.single()
        assertEquals(MobKind.RABBIT, back.kind)
        assertEquals(4, back.variant)
        assertFalse(back.baby)
        assertEquals(3f, back.maxHealth)
    }

    private companion object {
        /** How long a dead mob lies before it's gone, and the cap on animals near a player, as [Mob] has them. */
        const val DYING = 20
        const val ANIMAL_CAP_FOR_TEST = 10
    }
}
