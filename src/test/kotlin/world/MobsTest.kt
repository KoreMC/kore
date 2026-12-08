package org.koremc.world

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

/** Cows, pigs, sheep and chickens, standing still, as Kore has them so far. */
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
        sheared.sheared = true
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
        val news = tick()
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
        val far = world.spawnMob(MobKind.COW, Vec3(10.5f, ground, 0.5f))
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

    private companion object {
        /** How long a dead mob lies before it's gone, and the cap on animals near a player, as [Mob] has them. */
        const val DYING = 20
        const val ANIMAL_CAP_FOR_TEST = 10
    }
}
