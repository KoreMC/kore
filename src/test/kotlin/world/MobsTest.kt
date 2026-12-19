package org.koremc.world

import org.koremc.protocol.LongItem
import org.koremc.protocol.ActorDataId
import org.koremc.entity.Death
import org.koremc.entity.PLAYER_RIDER
import org.koremc.entity.Rider
import org.koremc.entity.jumpCharge
import org.koremc.entity.RideInput
import org.koremc.entity.Seen
import org.koremc.entity.exitPosition
import org.koremc.entity.ridePosition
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
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.assertContentEquals
import org.koremc.registry.enchantments
import org.koremc.registry.EnchantmentLevel

/** A source of chance that always rolls the least it can, so every chance goal passes. */
private object Least : Random() {
    override fun nextBits(bitCount: Int) = 0
}

/** A source of chance that always rolls the most it can. */
private object Most : Random() {
    override fun nextBits(bitCount: Int) = (1 shl (bitCount - 1)) - 1
    override fun nextInt(until: Int) = until - 1
    override fun nextInt(from: Int, until: Int) = until - 1
    override fun nextFloat() = 0.999f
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
    fun `a tame horse and donkey in love have a mule, which takes after them`() {
        val horse = world.spawnMob(MobKind.HORSE, Vec3(0.5f, ground, 0.5f), random = Random(1))
        horse.runEvent("minecraft:spawn_tame_adult")
        horse.runEvent("minecraft:ageable_grow_up")
        val donkey = world.spawnMob(MobKind.DONKEY, Vec3(4.5f, ground, 0.5f), random = Random(2))
        donkey.runEvent("minecraft:spawn_adult")
        donkey.runEvent("minecraft:ageable_grow_up")
        assertFalse("minecraft:golden_carrot" in donkey.food, "a wild donkey isn't fed to breed")
        donkey.runEvent("minecraft:spawn_tame_adult")
        donkey.runEvent("minecraft:ageable_grow_up")
        assertTrue(horse.canFallInLove && donkey.canFallInLove)
        horse.fallInLove()
        donkey.fallInLove()
        for (t in 1..400) {
            world.tickMobs(items, Random(t))
            if (world.mobs.any { it.baby }) break
        }
        val mule = world.mobs.single { it.baby }
        assertEquals(MobKind.MULE, mule.kind)
        assertFalse(mule.tamed)
        // Health is parent-centric for both: it lands within the file's range.
        assertTrue(mule.maxHealth in 15f..30f, "${mule.maxHealth}")
    }

    @Test
    fun `a foal grows by what it's fed, a hay bale far more than wheat`() {
        val foal = world.spawnMob(MobKind.HORSE, Vec3(0.5f, ground, 0.5f), baby = true, random = Random(1))
        assertTrue(foal.baby)
        repeat(6) { foal.feedBaby("minecraft:hay_block") }
        assertTrue(foal.baby, "six hay bales are 0.9 of the way")
        foal.feedBaby("minecraft:hay_block")
        assertFalse(foal.baby)
        val other = world.spawnMob(MobKind.HORSE, Vec3(3.5f, ground, 0.5f), baby = true, random = Random(2))
        repeat(50) { other.feedBaby("minecraft:wheat") }
        assertTrue(other.baby, "50 wheat are under the whole way")
    }

    @Test
    fun `a parent-centric attribute lands about the parents' middle, inside its range`() {
        val half = object : Random() {
            override fun nextBits(bitCount: Int) = 0
            override fun nextFloat() = 0.5f
        }
        assertEquals(25f, blendAttribute("minecraft:health", 15f, 20f, 30f, 15f to 30f, listOf("minecraft:health"), half))
        assertEquals((20f + 30f + 15f) / 3f, blendAttribute("minecraft:movement", 15f, 20f, 30f, 15f to 30f, listOf("minecraft:health"), half))
        val high = object : Random() {
            override fun nextBits(bitCount: Int) = 0
            override fun nextFloat() = 0.99f
        }
        assertTrue(blendAttribute("minecraft:health", 15f, 29f, 30f, 15f to 30f, listOf("minecraft:health"), high) <= 30f)
    }

    @Test
    fun `a foal's coat is a parent's, or now and then a new one`() {
        val a = world.spawnMob(MobKind.HORSE, Vec3(0.5f, ground, 0.5f), random = Random(1))
        a.runEvent("minecraft:spawn_tame_adult")
        val b = world.spawnMob(MobKind.HORSE, Vec3(2.5f, ground, 0.5f), random = Random(5))
        b.runEvent("minecraft:spawn_tame_adult")
        val coats = (0 until 200).map { seed ->
            val foal = world.spawnMob(MobKind.HORSE, Vec3(4.5f, ground, 0.5f), baby = true, random = Random(seed))
            foal.inherit(a, b, Random(seed))
            world.removeMob(foal.id)
            foal.variant
        }
        val parents = setOf(a.variant, b.variant)
        val followed = coats.count { it in parents }
        assertTrue(followed > 150, "most follow a parent: $followed of 200")
        assertTrue(coats.all { it in 0..6 })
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
        assertNull(MobKind.of("minecraft:warden"))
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
    fun `a zombie's gear is enchanted by chance on hard, and a piglin barters boots with soul speed`() {
        // On hard in the full moon, regional difficulty is 1: a quarter of zombies' swords and shovels come enchanted, at 5 to 22.
        val hard = Death(difficulty = 3, time = 1)
        val rolled = (0 until 400).flatMap { data.loot.roll("loot_tables/entities/zombie_equipment.json", hard, Random(it.toLong())) }
        val enchanted = rolled.filter { it.enchantLevel != null }
        assertTrue(enchanted.isNotEmpty() && enchanted.size < rolled.size, "enchanted ${enchanted.size} of ${rolled.size}")
        assertTrue(enchanted.all { it.enchantLevel!! in 5..22 })
        val stack = (0 until 50).firstNotNullOf { seed -> items.stackOf(enchanted.first(), data.enchantments, Random(seed.toLong())).takeIf { it!!.enchantments.isNotEmpty() } }
        assertTrue(stack!!.enchantments.isNotEmpty())
        // On peaceful, none.
        assertTrue((0 until 100).flatMap { data.loot.roll("loot_tables/entities/zombie_equipment.json", Death(difficulty = 0), Random(it.toLong())) }.none { it.enchantLevel != null })

        val boots = (0 until 500).asSequence().flatMap { data.loot.roll("loot_tables/entities/piglin_barter.json", Death(), Random(it.toLong())) }
            .first { it.name == "minecraft:iron_boots" }
        val (name, level) = boots.enchants.single()
        assertEquals("soul_speed", name)
        assertTrue(level in 1..3)
        val worn = assertNotNull(items.stackOf(boots, data.enchantments, Random(0)))
        assertEquals(listOf(EnchantmentLevel(data.enchantments.named("soul_speed")!!.id, level)), worn.enchantments)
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
    fun `a pig takes a player once saddled, a player in front of a mob, and only the families its seats let on`() {
        val pig = world.spawnMob(MobKind.PIG, Vec3(0.5f, ground, 0.5f))
        val steve = Rider(1000, PLAYER_RIDER, player = true)
        assertFalse(assertNotNull(pig.seats).canAdd(steve), "unsaddled, only a baby zombie rides it")
        pig.runEvent("minecraft:on_saddled")
        val seats = assertNotNull(pig.seats)
        assertTrue(seats.add(steve))
        assertFalse(seats.add(Rider(1001, PLAYER_RIDER, player = true)), "it seats one")
        assertEquals(1, pig.riders)
        // The seat, 0.63 up, with the player's eyes 1.62 over their feet and sat 0.4 lower.
        val offset = seats.seatOffset(1000)
        assertEquals(0.63f + 1.62f - 0.4f, offset[1], 1e-5f)
        // Turned a quarter, a seat ahead of it is off to its side.
        val turned = ridePosition(floatArrayOf(0f, 0f, 0f), 90f, floatArrayOf(0f, 0f, 1f))
        assertEquals(-1f, turned[0], 1e-5f)
        assertEquals(0f, turned[2], 1e-5f)
    }

    @Test
    fun `a rider gets off beside a mob at rest, on the ground`() {
        val pig = world.spawnMob(MobKind.PIG, Vec3(0.5f, ground, 0.5f))
        val seat = floatArrayOf(0.5f, ground + 1.85f, 0.5f)
        val exit = world.mobTerrain.exitPosition(PLAYER_RIDER, pig.mover.position, floatArrayOf(0f, 0f, 0f), seat, ground + pig.height)
        // At rest it counts as going west, so its right is north: the rider lands a block north, their eyes over the ground.
        assertEquals(0.5f, exit[0], 1e-5f)
        assertEquals(-0.5f, exit[2], 1e-5f)
        assertEquals(ground + 1.62f + 0.001f, exit[1], 1e-4f)
    }

    @Test
    fun `a ridden pig walks where its rider looks while they hold a carrot on a stick, and faster boosted`() {
        val pig = world.spawnMob(MobKind.PIG, Vec3(0.5f, ground, 0.5f))
        pig.runEvent("minecraft:on_saddled")
        assertNotNull(pig.seats).add(Rider(1000, PLAYER_RIDER, player = true))
        // Looking east, a yaw of -90, with nothing in hand, it goes its own way, slowly.
        val bare = Seen(1000, floatArrayOf(0.5f, ground + 1f, 0.5f), yaw = -90f)
        repeat(40) { world.tickMobs(items, Least, listOf(bare)) }
        assertTrue(pig.position.x < 3f, "it went to ${pig.position} by itself")

        val stick = Seen(1000, floatArrayOf(0.5f, ground + 1f, 0.5f), held = "minecraft:carrot_on_a_stick", yaw = -90f)
        // It turns at most 5 degrees a tick, half the way each time, to face where its rider looks.
        repeat(30) { world.tickMobs(items, Least, listOf(stick)) }
        assertEquals(-90f, pig.yaw, 1f)
        val from = pig.position.x
        repeat(40) { world.tickMobs(items, Least, listOf(stick)) }
        val walked = pig.position.x - from
        assertTrue(walked > 2f, "it went $walked east")

        val boosted = assertNotNull(pig.boost("minecraft:carrot_on_a_stick"))
        assertEquals(2, boosted.damage)
        assertEquals("minecraft:fishing_rod", boosted.replace)
        assertNull(pig.boost("minecraft:carrot_on_a_stick"), "it's boosting already")
        val start = pig.position.x
        repeat(40) { world.tickMobs(items, Least, listOf(stick)) }
        assertTrue(pig.sprinting)
        assertTrue(pig.position.x - start > walked * 1.5f, "boosted it went ${pig.position.x - start}, against $walked")
        repeat(30) { world.tickMobs(items, Least, listOf(stick)) }
        assertFalse(pig.sprinting, "the boost is over")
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

    @Test
    fun `a rabbit fleeing a player hops away without turning back for the path points it hops past`() {
        val rabbit = world.spawnMob(MobKind.RABBIT, Vec3(0.5f, ground, 0.5f), random = Random(4))
        rabbit.runEvent("grow_up")
        val player = listOf(Seen(1000, floatArrayOf(4.5f, ground, 0.5f)))
        var furthest = rabbit.position.x
        repeat(100) { t ->
            world.tickMobs(items, Random(t), player)
            furthest = minOf(furthest, rabbit.position.x)
            assertTrue(rabbit.position.x - furthest < 0.1f, "at ${t + 1} it went back to ${rabbit.position.x} from $furthest")
        }
        assertTrue(furthest < -3f, "it fled to $furthest")
    }

    @Test
    fun `a horse draws its own health, speed and jump strength from its file's ranges, and carries a saddle and armour`() {
        val horse = world.spawnMob(MobKind.HORSE, Vec3(0.5f, ground, 0.5f), random = Random(7))
        repeat(20) { horse.runEvent("minecraft:spawn_adult") }
        assertTrue(horse.maxHealth in 15f..30f && horse.health == horse.maxHealth, "health ${horse.health} of ${horse.maxHealth}")
        assertTrue(horse.movement in 0.1125f..0.3375f, "movement ${horse.movement}")
        val (jump, most) = assertNotNull(horse.jumpStrength)
        assertTrue(jump in 0.4f..1f && most == 1f, "jump $jump of $most")
        assertEquals(2, horse.inventory.size)
        assertFalse(horse.tamed)
    }

    @Test
    fun `a wild horse throws a player who rides it while its temper holds, rearing up, and a fed one is tamed`() {
        val horse = world.spawnMob(MobKind.HORSE, Vec3(0.5f, ground, 0.5f), random = Most)
        horse.runEvent("minecraft:spawn_adult")
        val news = mutableListOf<MobNews>()
        // A saddle on a wild horse is refused: it rears up.
        assertEquals(false, horse.feedMount("minecraft:saddle", news))
        assertTrue(horse.standing)
        assertTrue(news.any { it.sound == "mad" })

        val steve = Rider(1000, PLAYER_RIDER, player = true)
        assertTrue(assertNotNull(horse.seats).add(steve))
        var thrown: List<MobNews> = emptyList()
        repeat(60) { thrown = world.tickMobs(items, Least) }
        // The most it draws is 99, its temper too: a draw at the temper throws its rider.
        assertEquals(0, horse.riders)
        assertTrue(thrown.any { it.mob == horse && it.doing == MobDoing.TAME_FAILED })
        assertEquals(99 + 5, horse.temper)

        assertEquals(true, horse.feedMount("minecraft:golden_apple", news))
        assertEquals(99 + 5 + 10, horse.temper)
        assertTrue(assertNotNull(horse.seats).add(steve))
        var tamed: List<MobNews> = emptyList()
        repeat(60) { tamed = world.tickMobs(items, Least) }
        assertTrue(tamed.any { it.mob == horse && it.doing == MobDoing.TAMED })
        assertTrue(horse.tamed)
        assertEquals(1000L, horse.owner)
        assertEquals(1, horse.riders, "a tamed horse keeps its rider")
        assertFalse(horse.clientDriven(1000), "unsaddled, its rider's client doesn't drive it")
    }

    @Test
    fun `a tame horse saddled is its rider's client's to drive, and its armour shows on its body`() {
        val horse = world.spawnMob(MobKind.HORSE, Vec3(0.5f, ground, 0.5f), random = Random(3))
        horse.runEvent("minecraft:spawn_tame_adult")
        assertTrue(horse.tamed)
        assertNull(horse.putInSlot(0, items.of("minecraft:saddle")))
        assertTrue(horse.traits.flag(8), "saddled")
        assertTrue("minecraft:saddle" in horse.inventoryItems)
        horse.putInSlot(1, items.of("minecraft:iron_horse_armor"))
        assertEquals("minecraft:iron_horse_armor", horse.bodyArmour?.item?.name)

        assertTrue(assertNotNull(horse.seats).add(Rider(1000, PLAYER_RIDER, player = true)))
        assertTrue(horse.clientDriven(1000))
        assertFalse(horse.clientDriven(1001))
        horse.drive(Vec3(4.5f, ground, 2.5f), 30f)
        world.tickMobs(items, Least)
        assertEquals(Vec3(4.5f, ground, 2.5f), horse.position, "it stays where its rider's client put it")
        assertEquals(30f, horse.yaw)

        // Shears take the saddle off: it's unsaddled.
        assertEquals("minecraft:saddle", horse.putInSlot(0, null)?.item?.name)
        assertFalse(horse.traits.flag(8))
        assertFalse(horse.clientDriven(1000))
    }

    @Test
    fun `a tame horse shows its window's container, two slots, and a ridden one doesn't turn its head to its rider`() {
        val horse = world.spawnMob(MobKind.HORSE, Vec3(0.5f, ground, 0.5f), random = Random(3))
        horse.runEvent("minecraft:spawn_tame_adult")
        val shown = org.koremc.mobExtra(horse)
        assertTrue(org.koremc.protocol.ByteItem(org.koremc.protocol.ActorDataId.CONTAINER_TYPE, 12) in shown)
        assertTrue(org.koremc.protocol.IntItem(org.koremc.protocol.ActorDataId.CONTAINER_SIZE, 2) in shown)

        assertNotNull(horse.seats).add(Rider(1000, PLAYER_RIDER, player = true))
        val rider = listOf(Seen(1000, floatArrayOf(0.5f, ground + 1.85f, 0.5f), yaw = 90f))
        repeat(200) { world.tickMobs(items, Least, rider) }
        assertEquals(horse.yaw, horse.headYaw, 1f)
    }

    @Test
    fun `a tame donkey given a chest opens fifteen more slots, and a llama's chest goes by its strength`() {
        val donkey = world.spawnMob(MobKind.DONKEY, Vec3(0.5f, ground, 0.5f), random = Random(3))
        donkey.runEvent("minecraft:spawn_tame_adult")
        assertEquals(1, donkey.windowSlots, "only its saddle")
        donkey.runEvent("minecraft:on_chest")
        assertTrue(donkey.chested)
        assertEquals(16, donkey.windowSlots)

        val llama = world.spawnMob(MobKind.LLAMA, Vec3(4.5f, ground, 0.5f), random = Random(3))
        llama.runEvent("minecraft:spawn_tame_adult")
        val (strength, most) = assertNotNull(llama.traits.strength)
        assertTrue(strength in 1..5 && most == 5)
        llama.runEvent("minecraft:on_chest")
        assertEquals(1 + 3 * strength, llama.windowSlots)
        // Any carpet goes on its back, and shows.
        assertTrue(assertNotNull(llama.equipSlot(0)).takes("minecraft:red_carpet"))
        llama.putInSlot(0, items.of("minecraft:red_carpet"))
        assertEquals("minecraft:red_carpet", llama.bodyArmour?.item?.name)
    }

    @Test
    fun `a camel sitting down keeps its goals, so it stays sat`() {
        val camel = world.spawnMob(MobKind.CAMEL, Vec3(0.5f, ground, 0.5f), random = Random(3))
        camel.runEvent("minecraft:spawn_adult")
        world.tickMobs(items, Least)
        val goals = camel.brain.goals
        camel.runEvent("minecraft:start_sitting")
        world.tickMobs(items, Least)
        assertSame(goals, camel.brain.goals)
    }

    @Test
    fun `a zombie goes for a player in survival and hits them, but leaves one in creative be`() {
        val zombie = world.spawnMob(MobKind.ZOMBIE, Vec3(0.5f, ground, 0.5f), random = Random(1))
        zombie.runEvent("minecraft:as_adult")
        assertNotNull(zombie.traits.attack)
        val creative = Seen(1000, floatArrayOf(6.5f, ground, 0.5f), creative = true)
        repeat(60) { assertTrue(world.tickMobs(items, Random(it), listOf(creative)).none { n -> n.hit != null }) }
        assertNull(zombie.brain.target)

        val player = Seen(1001, floatArrayOf(6.5f, ground, 0.5f))
        var hit: MobNews? = null
        for (t in 0 until 400) {
            hit = world.tickMobs(items, Random(t), listOf(player)).firstOrNull { it.hit != null }
            if (hit != null) break
        }
        assertEquals(1001L, assertNotNull(hit).hit)
        assertEquals(MobDoing.SWING, hit.doing, "it swings its arms")
        // At their feet, it keeps hitting a second apart.
        zombie.teleport(Vec3(6.5f, ground, 0.9f))
        var hits = 0
        for (t in 0 until 100) hits += world.tickMobs(items, Random(t), listOf(player)).count { it.hit != null }
        assertTrue(hits >= 4, "$hits hits in five seconds")
        assertTrue(zombie.position.x > 4f, "it walked over, to ${zombie.position}")
    }

    @Test
    fun `bogged, parched, zombie villagers, silverfish and endermites run from their files`() {
        world.time = 18000
        val player = Seen(1001, floatArrayOf(6.5f, ground, 0.5f))
        for (kind in listOf(MobKind.BOGGED, MobKind.PARCHED, MobKind.ZOMBIE_VILLAGER, MobKind.SILVERFISH, MobKind.ENDERMITE)) {
            val mob = world.spawnMob(kind, Vec3(0.5f, ground, 40.5f), random = Random(1))
            val near = player.copy(feet = floatArrayOf(6.5f, ground, 40.5f))
            var acted = false
            for (t in 0 until 300) {
                val news = world.tickMobs(items, Random(t), listOf(near))
                if (news.any { it.mob === mob && it.hit != null } || world.projectiles.any { it.thrower == mob.id }) acted = true
            }
            assertTrue(acted, "$kind went for them")
            world.removeMob(mob.id)
            world.projectiles.toList().forEach { world.removeProjectile(it.id) }
        }
        assertEquals("minecraft:zombie_villager_spawn_egg", MobKind.ZOMBIE_VILLAGER.spawnEgg)
        // Commands name it zombie_villager, as BDS's `/summon zombie_villager` makes the v2.
        assertSame(MobKind.ZOMBIE_VILLAGER, MobKind.named("minecraft:zombie_villager"))
        assertNull(MobKind.named("minecraft:zombie_villager_v2"))
        assertSame(MobKind.COW, MobKind.named("minecraft:cow"))
    }

    @Test
    fun `a witch throws a potion picked for its target`() {
        val witch = world.spawnMob(MobKind.WITCH, Vec3(0.5f, ground, 0.5f), random = Random(1))
        val player = Seen(1001, floatArrayOf(6.5f, ground, 0.5f))
        world.time = 18000
        var thrown: Projectile? = null
        for (t in 0 until 400) {
            world.tickMobs(items, Random(t), listOf(player))
            thrown = world.projectiles.firstOrNull { it.thrower == witch.id }
            if (thrown != null) break
        }
        assertNotNull(thrown, "it threw")
        assertEquals(ProjectileKind.SPLASH_POTION, thrown.kind)
        // Healthy and unpoisoned, and nearer than eight blocks: poison.
        assertEquals(25, thrown.potion)
    }

    @Test
    fun `a burning witch drinks fire resistance`() {
        val witch = world.spawnMob(MobKind.WITCH, Vec3(0.5f, ground, 0.5f), random = Random(1))
        var held = false
        for (t in 0 until 600) {
            witch.setOnFire(100)
            world.tickMobs(items, Random(t))
            if (witch.heldItem == "minecraft:potion") held = true
            if (witch.effects[Effect.FIRE_RESISTANCE] != null) break
        }
        assertTrue(held, "it held the potion up")
        assertNotNull(witch.effects[Effect.FIRE_RESISTANCE])
        assertTrue("fire_resistance" in witch.effectNames)
    }

    @Test
    fun `a splash of healing heals a mob, and harms the undead`() {
        val cow = world.spawnMob(MobKind.COW, Vec3(0.5f, ground, 0.5f))
        val zombie = world.spawnMob(MobKind.ZOMBIE, Vec3(4.5f, ground, 0.5f))
        cow.health = 2f
        val news = mutableListOf<MobNews>()
        cow.takePotion(21, 1.0, news)
        zombie.takePotion(21, 1.0, news)
        assertEquals(6f, cow.health)
        assertTrue(zombie.health < zombie.maxHealth)
    }

    @Test
    fun `a slime hops after a player, hurts them by touch, and a big one splits when it dies`() {
        val slime = world.spawnMob(MobKind.SLIME, Vec3(0.5f, ground, 0.5f), random = Random(1))
        slime.runEvent("spawn_large")
        slime.health = slime.maxHealth
        assertEquals(4, slime.traits.variant)
        val player = Seen(1001, floatArrayOf(6.5f, ground, 0.5f))
        var hit = false
        var airborne = false
        var top = ground
        for (t in 0 until 300) {
            val news = world.tickMobs(items, Random(t), listOf(player))
            if (!slime.mover.onGround) airborne = true
            top = maxOf(top, slime.position.y)
            if (news.any { it.mob === slime && it.hit == 1001L }) hit = true
        }
        assertTrue(airborne, "it hopped")
        // A big slime hops as high as a small one, a block and a quarter: BDS jumps them all at 0.42.
        assertTrue(top - ground in 1.2f..1.3f, "it hopped ${top - ground} high")
        assertEquals(slime.maxHealth, slime.health, "its hops' landings didn't hurt it")
        assertTrue(org.koremc.mobExtra(slime).any { it is org.koremc.protocol.ByteItem && it.id == ActorDataId.SLIME_JUMP && it.value > 0 }, "its jump state shown")
        assertTrue(hit, "it hurt them by touch: ${slime.position}")
        slime.hurt(100f, mutableListOf())
        repeat(40) { world.tickMobs(items, Random(900 + it)) }
        val children = world.mobs.filter { it.kind == MobKind.SLIME }
        assertTrue(children.size in 2..4, "it split: ${children.size}")
        assertTrue(children.all { it.traits.variant == 2 && it.health == it.maxHealth })
    }

    @Test
    fun `slime chunks are a tenth of them, as the game picks them`() {
        assertTrue(slimeChunk(-1, 0))
        assertTrue(slimeChunk(0, 4))
        assertFalse(slimeChunk(0, 0))
        var count = 0
        for (x in -50 until 50) for (z in -50 until 50) if (slimeChunk(x, z)) count++
        assertEquals(1050, count)
    }

    @Test
    fun `an enderman stared at makes the player its target and gets angry`() {
        val enderman = world.spawnMob(MobKind.ENDERMAN, Vec3(5.5f, ground, 0.5f), random = Random(1))
        enderman.ender.timer = 100000
        var targeted = false
        for (t in 0 until 60) {
            // The player keeps looking at its eyes, wherever it went.
            val eye = enderman.mover.eye()
            val dx = eye[0] - 0.5f
            val dy = eye[1] - (ground + 1.62f)
            val dz = eye[2] - 0.5f
            val yaw = Math.toDegrees(kotlin.math.atan2(-dx, dz).toDouble()).toFloat()
            val pitch = -Math.toDegrees(kotlin.math.atan2(dy, kotlin.math.hypot(dx, dz)).toDouble()).toFloat()
            world.tickMobs(items, Random(t), listOf(Seen(1001, floatArrayOf(0.5f, ground, 0.5f), pitch = pitch, yaw = yaw)))
            if (enderman.brain.target == 1001L) {
                targeted = true
                break
            }
        }
        assertTrue(targeted, "it noticed")
        // Its target taken, it turns angry, and opens its mouth.
        repeat(3) { world.tickMobs(items, Random(100 + it), listOf(Seen(1001, floatArrayOf(0.5f, ground, 0.5f)))) }
        assertNotNull(enderman.traits.angry, "angry")
        assertTrue(25 in enderman.shownMarkers, "its mouth open")
    }

    @Test
    fun `an angry enderman stays angry while it keeps hitting, and calms 25 seconds on when it can't`() {
        // One stands by the player it's angry at, the other has no way to reach them: as BDS does it.
        val near = world.spawnMob(MobKind.ENDERMAN, Vec3(1.5f, ground, 0.5f), random = Random(1))
        val far = world.spawnMob(MobKind.ENDERMAN, Vec3(40.5f, ground, 0.5f), random = Random(2))
        for (e in listOf(near, far)) {
            e.ender.timer = 100000
            e.brain.target = 1001
        }
        far.brain.target = 1002
        var nearCalm = -1
        var farCalm = -1
        for (t in 0 until 800) {
            near.teleport(Vec3(1.5f, ground, 0.5f))
            far.teleport(Vec3(40.5f, ground, 0.5f))
            world.tickMobs(items, Random(t), listOf(Seen(1001, floatArrayOf(0.5f, ground, 0.5f)), Seen(1002, floatArrayOf(40.5f, ground + 40, 0.5f))))
            if (nearCalm < 0 && near.brain.target == null) nearCalm = t
            if (farCalm < 0 && far.brain.target == null) farCalm = t
        }
        assertEquals(-1, nearCalm, "the one hitting stayed angry")
        assertTrue(farCalm in 490..510, "the other calmed at 25 seconds: $farCalm")
    }

    /** A pool 24 across and 8 deep, walled with stone, its floor on the ground. */
    private fun pool() {
        val water = world.blocks.defaultOf("minecraft:water")!!
        val stone = world.blocks.defaultOf("minecraft:stone")!!
        val g = ground.toInt()
        for (x in -1..24) for (z in -1..24) for (y in 0..9) {
            val wall = x == -1 || x == 24 || z == -1 || z == 24
            world[BlockPos(x, g + y, z)] = if (wall) stone else if (y < 8) water else world.blocks.defaultOf("minecraft:air")!!
        }
    }

    @Test
    fun `fish swim about a pool and stay in it`() {
        pool()
        for (kind in listOf(MobKind.COD, MobKind.SALMON, MobKind.TROPICAL_FISH, MobKind.PUFFERFISH)) {
            val fish = world.spawnMob(kind, Vec3(12.5f, ground + 4f, 12.5f), random = Random(1))
            val seen = HashSet<Triple<Int, Int, Int>>()
            for (t in 0 until 600) {
                world.tickMobs(items, Random(t))
                val p = fish.position
                seen += Triple(p.x.toInt() / 2, p.y.toInt() / 2, p.z.toInt() / 2)
                assertTrue(p.y < ground + 8f && p.y >= ground && p.x in 0f..24f && p.z in 0f..24f, "$kind stays in the pool: $p at $t")
            }
            assertTrue(seen.size > 3, "$kind swims about: ${seen.size}")
            world.removeMob(fish.id)
        }
    }

    @Test
    fun `cod gather into flocks`() {
        pool()
        val cods = (0 until 6).map { world.spawnMob(MobKind.COD, Vec3(10.5f + it % 3, ground + 4f, 10.5f + it / 3), random = Random(it)) }
        for (t in 0 until 200) world.tickMobs(items, Random(t))
        val leaders = cods.filter { it.flock?.leader == true }
        val joinable = cods.count { it.flock?.joinable == true }
        assertTrue(leaders.isNotEmpty() || joinable < 2, "a flock formed: ${cods.map { it.flock?.let { f -> "${f.leader}/${f.inFlock}/${f.members.size}/${f.joinable}" } }}")
        assertTrue(leaders.all { it.flock!!.members.size >= 2 }, "each leader leads a flock")
    }

    @Test
    fun `a squid swims about a pool, and squirts ink when hit`() {
        pool()
        val squid = world.spawnMob(MobKind.SQUID, Vec3(12.5f, ground + 4f, 12.5f), random = Random(1))
        val seen = HashSet<Triple<Int, Int, Int>>()
        for (t in 0 until 600) {
            world.tickMobs(items, Random(t))
            val p = squid.position
            seen += Triple(p.x.toInt(), p.y.toInt(), p.z.toInt())
            assertTrue(p.y < ground + 8f && p.x in 0f..24f && p.z in 0f..24f, "it stays in the pool: $p at $t")
        }
        assertTrue(seen.size > 3, "it swims about: ${seen.size}")
        val news = mutableListOf<MobNews>()
        squid.hurt(1f, news, byPlayer = true, attacker = 1001)
        assertTrue(news.any { it.doing == MobDoing.SQUID_INK && it.sound == "squid.ink_squirt" }, "it squirts ink")
    }

    @Test
    fun `a bat flutters about in the air`() {
        val bat = world.spawnMob(MobKind.BAT, Vec3(8.5f, ground + 6f, 8.5f), random = Random(1))
        val seen = HashSet<Triple<Int, Int, Int>>()
        var airborne = 0
        for (t in 0 until 400) {
            world.tickMobs(items, Random(t))
            val p = bat.position
            seen += Triple(p.x.toInt(), p.y.toInt(), p.z.toInt())
            if (p.y > ground + 0.5f) airborne++
        }
        assertTrue(seen.size > 5, "it flies about: ${seen.size}")
        assertTrue(airborne > 200, "it stays up: $airborne of 400")
    }

    @Test
    fun `a tadpole swims about a pool`() {
        pool()
        val tadpole = world.spawnMob(MobKind.TADPOLE, Vec3(12.5f, ground + 4f, 12.5f), random = Random(1))
        val seen = HashSet<Triple<Int, Int, Int>>()
        for (t in 0 until 600) {
            world.tickMobs(items, Random(t))
            val p = tadpole.position
            seen += Triple(p.x.toInt() / 2, p.y.toInt() / 2, p.z.toInt() / 2)
            assertTrue(p.y < ground + 8f, "it stays in the water: $p at $t")
        }
        assertTrue(seen.size > 2, "it swims about: ${seen.size}")
    }

    @Test
    fun `a fish on land flops`() {
        val cod = world.spawnMob(MobKind.COD, Vec3(8.5f, ground, 8.5f), random = Random(1))
        var flops = 0
        for (t in 0 until 40) flops += world.tickMobs(items, Random(t)).count { it.mob === cod && it.sound == "flop" }
        assertTrue(flops > 3, "it flopped $flops times")
    }

    /**
     * Stone two high over 24 by 24 blocks, with a pond two deep in its
     * middle, 8 across from 6 to 13: land stands at [ground] + 2.
     */
    private fun shore() {
        val water = world.blocks.defaultOf("minecraft:water")!!
        val stone = world.blocks.defaultOf("minecraft:stone")!!
        val g = ground.toInt()
        for (x in 0 until 24) for (z in 0 until 24) for (y in 0..1) {
            world[BlockPos(x, g + y, z)] = if (x in 6..13 && z in 6..13) water else stone
        }
    }

    private fun inPond(p: Vec3) = p.x in 6f..14f && p.z in 6f..14f && p.y < ground + 2f

    @Test
    fun `a frog in a pond swims out onto the land`() {
        shore()
        val frog = world.spawnMob(MobKind.FROG, Vec3(9.5f, ground + 0.5f, 9.5f), random = Random(1))
        assertEquals("amphibious", frog.traits.movement)
        var out = -1
        for (t in 0 until 1200) {
            world.tickMobs(items, Random(t))
            if (!inPond(frog.position) && !frog.mover.inWater) {
                out = t
                break
            }
        }
        assertTrue(out >= 0, "it got out: ${frog.position}")
    }

    @Test
    fun `a turtle on land heads for the water`() {
        shore()
        val turtle = world.spawnMob(MobKind.TURTLE, Vec3(2.5f, ground + 2f, 9.5f), random = Random(1))
        assertNotNull(turtle.home, "it has a home where it came into the world")
        var wet = -1
        for (t in 0 until 1200) {
            world.tickMobs(items, Random(t))
            if (turtle.mover.inWater) {
                wet = t
                break
            }
        }
        assertTrue(wet >= 0, "it reached the water: ${turtle.position}")
    }

    @Test
    fun `a frog croaks now and then, and leaps about`() {
        val frog = world.spawnMob(MobKind.FROG, Vec3(8.5f, ground, 8.5f), random = Random(1))
        var croaked = false
        var leapt = false
        for (t in 0 until 800) {
            world.tickMobs(items, Random(t))
            if (frog.brain.flag(org.koremc.entity.CROAKING_FLAG)) croaked = true
            if (frog.brain.flag(org.koremc.entity.JUMP_GOAL_FLAG)) leapt = true
        }
        assertTrue(croaked, "it croaked")
        assertTrue(leapt, "it leapt to a block")
        assertEquals(frog.maxHealth, frog.health, "its leaps didn't hurt it")
    }

    @Test
    fun `a frog eats a small slime and leaves a slimeball`() {
        val frog = world.spawnMob(MobKind.FROG, Vec3(8.5f, ground, 8.5f), random = Random(1))
        val slime = world.spawnMob(MobKind.SLIME, Vec3(11.5f, ground, 8.5f), random = Random(2))
        slime.runEvent("spawn_small")
        slime.health = slime.maxHealth
        assertEquals(1, slime.traits.variant)
        var eaten = -1
        for (t in 0 until 600) {
            world.tickMobs(items, Random(t))
            if (world.mobWith(slime.id) == null) {
                eaten = t
                break
            }
        }
        assertTrue(eaten >= 0, "the slime was eaten: frog at ${frog.position}, slime at ${slime.position}")
        assertTrue(world.items.any { it.stack.item.name == "minecraft:slime_ball" }, "a slimeball dropped: ${world.items.map { it.stack.item.name }}")
    }

    @Test
    fun `turtles in love make a pregnancy, not a baby, and a turtle egg hatches baby turtles at dawn`() {
        val a = world.spawnMob(MobKind.TURTLE, Vec3(8.5f, ground, 8.5f), random = Random(1))
        val b = world.spawnMob(MobKind.TURTLE, Vec3(9.5f, ground, 8.5f), random = Random(2))
        a.inLove = 600
        b.inLove = 600
        for (t in 0 until 200) world.tickMobs(items, Random(t))
        assertTrue(a.inLove == 0 && b.inLove == 0, "they bred")
        assertEquals(2, world.mobs.count { it.kind == MobKind.TURTLE }, "no baby came")
        val pregnant = listOf(a, b).filter { it.brain.flag(org.koremc.entity.PREGNANT_FLAG) }
        assertEquals(1, pregnant.size, "one is pregnant")
        assertTrue(pregnant.single().traits.behaviors.any { it.name == "go_home" }, "and heads home")

        val sand = world.blocks.defaultOf("minecraft:sand")!!
        val at = BlockPos(20, ground.toInt() + 1, 20)
        world[BlockPos(20, ground.toInt(), 20)] = sand
        world[at] = world.blocks.find("minecraft:turtle_egg", mapOf("turtle_egg_count" to "two_egg", "cracked_state" to "no_cracks"))!!
        world.eggLaid(at)
        world.time = 21500
        val before = world.mobs.count { it.kind == MobKind.TURTLE }
        for (t in 0 until 6000) {
            world.tickBlocks(Random(t))
            if (world.stateAt(at)?.name != "minecraft:turtle_egg") break
        }
        val babies = world.mobs.filter { it.kind == MobKind.TURTLE }.drop(before)
        assertEquals(2, babies.size, "two eggs, two turtles")
        assertTrue(babies.all { it.baby && it.home?.contentEquals(intArrayOf(at.x, at.y, at.z)) == true }, "babies, at home by the eggs")
    }

    @Test
    fun `a pregnant frog lays spawn on the water, which hatches tadpoles`() {
        shore()
        val frog = world.spawnMob(MobKind.FROG, Vec3(4.5f, ground + 2f, 9.5f), random = Random(1))
        frog.brain.setFlag(org.koremc.entity.PREGNANT_FLAG, true)
        frog.runEvent("become_pregnant")
        assertTrue(frog.traits.behaviors.any { it.name == "lay_egg" })
        var spawn: BlockPos? = null
        for (t in 0 until 2400) {
            world.tickMobs(items, Random(t))
            spawn = (6..13).flatMap { x -> (6..13).map { z -> BlockPos(x, ground.toInt() + 2, z) } }.firstOrNull { world.stateAt(it)?.name == "minecraft:frog_spawn" }
            if (spawn != null) break
        }
        assertNotNull(spawn, "it laid spawn: frog at ${frog.position}")
        assertFalse(frog.brain.flag(org.koremc.entity.PREGNANT_FLAG), "it's no longer pregnant")
        val before = world.mobs.count { it.kind == MobKind.TADPOLE }
        for (t in 0 until 12100) {
            world.tickBlocks(Random(t))
            if (world.stateAt(spawn)?.name != "minecraft:frog_spawn") break
        }
        val tadpoles = world.mobs.count { it.kind == MobKind.TADPOLE } - before
        assertTrue(tadpoles in 2..6, "two to six tadpoles hatched: $tadpoles")
    }

    @Test
    fun `a dolphin short of air swims up to the surface`() {
        pool()
        val dolphin = world.spawnMob(MobKind.DOLPHIN, Vec3(12.5f, ground + 1f, 12.5f), random = Random(1))
        assertEquals("dolphin", dolphin.traits.movement)
        // Its four minutes of air nearly gone.
        dolphin.air = 160
        var rose = false
        var top = ground
        for (t in 0 until 300) {
            world.tickMobs(items, Random(t))
            if (dolphin.brain.goals().any { (goal, running) -> running && goal is org.koremc.entity.SwimUpForBreathGoal }) rose = true
            top = maxOf(top, dolphin.position.y)
        }
        assertTrue(rose, "it swam up for breath")
        assertTrue(top >= ground + 6.5f, "it reached the surface: ${top - ground}")
    }

    @Test
    fun `a hurt axolotl in water plays dead, regenerating`() {
        pool()
        val axolotl = world.spawnMob(MobKind.AXOLOTL, Vec3(12.5f, ground + 1f, 12.5f), random = Random(1))
        for (t in 0 until 5) world.tickMobs(items, Random(t))
        axolotl.hurt(7f, mutableListOf(), attacker = 1001)
        var dead = false
        for (t in 0 until 5) {
            world.tickMobs(items, Random(10 + t))
            if (axolotl.brain.flag(org.koremc.entity.PLAYING_DEAD_FLAG)) dead = true
        }
        assertTrue(dead, "it plays dead")
        assertNotNull(axolotl.effects[Effect.REGENERATION], "it regenerates")
    }

    /** A wolf tamed to the player 1000, who's [uuid]. */
    private fun tameWolf(at: Vec3, uuid: String = "owner"): Mob {
        val wolf = world.spawnMob(MobKind.WOLF, at, random = Least)
        val news = mutableListOf<MobNews>()
        assertEquals(true, wolf.tameWith("minecraft:bone", 1000, uuid, { false }, news), "a bone tames it, at the least roll")
        return wolf
    }

    @Test
    fun `a wolf fed a bone is tamed, with a red collar, sits for its owner and follows them`() {
        val wolf = world.spawnMob(MobKind.WOLF, Vec3(0.5f, ground, 0.5f), random = Most)
        val news = mutableListOf<MobNews>()
        assertEquals(false, wolf.tameWith("minecraft:bone", 1000, "owner", { false }, news), "a high roll fails")
        assertFalse(wolf.tamed)
        assertNull(wolf.tameWith("minecraft:stick", 1000, "owner", { false }, news), "a stick isn't a tame item")
        val tame = tameWolf(Vec3(0.5f, ground, 0.5f))
        assertTrue(tame.tamed)
        assertEquals(1000L, tame.owner)
        assertEquals(14, tame.colour, "a red collar")
        assertTrue(tame.traits.hasComponent("minecraft:sittable"))
        assertFalse(tame.sitFor(1001), "only its owner sits it")
        assertTrue(tame.sitFor(1000))
        assertTrue(tame.sitting)
        val start = tame.position
        val owner = listOf(Seen(1000, floatArrayOf(15.5f, ground, 0.5f), uuid = "owner"))
        repeat(100) { world.tickMobs(items, Random(it), owner) }
        assertTrue(tame.position.distanceTo(start) < 0.5f, "it stays sitting: ${tame.position}")
        assertTrue(tame.sitFor(1000))
        assertFalse(tame.sitting)
        repeat(200) { world.tickMobs(items, Random(it), owner) }
        assertTrue(tame.position.distanceTo(Vec3(15.5f, ground, 0.5f)) < 4f, "it came after its owner: ${tame.position}")
    }

    @Test
    fun `a tame wolf walled in and left behind teleports to its owner`() {
        val stone = block("minecraft:stone")
        val g = ground.toInt()
        for (x in -1..1) for (z in -1..1) for (y in 0..3) if (x != 0 || z != 0) world[BlockPos(x, g + y, z)] = stone
        val wolf = tameWolf(Vec3(0.5f, ground, 0.5f))
        val owner = listOf(Seen(1000, floatArrayOf(20.5f, ground, 0.5f), uuid = "owner"))
        repeat(60) { world.tickMobs(items, Random(it), owner) }
        assertTrue(wolf.position.distanceTo(Vec3(20.5f, ground, 0.5f)) < 5f, "it came to its owner: ${wolf.position}")
    }

    @Test
    fun `a tame wolf goes after the mob its owner hits, but never a creeper`() {
        val wolf = tameWolf(Vec3(0.5f, ground, 0.5f))
        val creeper = world.spawnMob(MobKind.CREEPER, Vec3(6.5f, ground, 0.5f))
        val hitCreeper = listOf(Seen(1000, floatArrayOf(3.5f, ground, 0.5f), uuid = "owner", hurtMob = creeper.id, hits = 1))
        repeat(5) { world.tickMobs(items, Random(it), hitCreeper) }
        assertNull(wolf.brain.target, "not the creeper")
        val sheep = world.spawnMob(MobKind.SHEEP, Vec3(0.5f, ground, 6.5f))
        val hitSheep = listOf(Seen(1000, floatArrayOf(3.5f, ground, 0.5f), uuid = "owner", hurtMob = sheep.id, hits = 2))
        repeat(5) { world.tickMobs(items, Random(it), hitSheep) }
        assertEquals(sheep.id, wolf.brain.target, "the sheep its owner hit")
    }

    @Test
    fun `a tame wolf's pups are tame to its owner`() {
        val mother = tameWolf(Vec3(0.5f, ground, 0.5f))
        val father = tameWolf(Vec3(1.5f, ground, 0.5f))
        mother.fallInLove()
        father.fallInLove()
        var pup: Mob? = null
        for (t in 0 until 200) {
            world.tickMobs(items, Random(t))
            pup = world.mobs.firstOrNull { it.kind == MobKind.WOLF && it.baby }
            if (pup != null) break
        }
        assertNotNull(pup, "they had a pup")
        assertTrue(pup.tamed, "it's tame")
        assertEquals(1000L, pup.owner)
        assertTrue(pup.traits.hasComponent("minecraft:sittable"), "its born event read it as tame")
    }

    @Test
    fun `a tame wolf and a goat keep their owner, sitting, collar, horns and genes when saved`() {
        val wolf = tameWolf(Vec3(0.5f, ground, 0.5f), uuid = "owner-uuid")
        wolf.sitFor(1000)
        wolf.colour = 4
        val goat = world.spawnMob(MobKind.GOAT, Vec3(3.5f, ground, 0.5f), random = Least)
        goat.horns = 1
        val saved = world.savedActors()
        val loaded = FlatWorld(data.blocks, listOf(block("minecraft:dirt"), block("minecraft:grass_block")))
        loaded.entities = data.entities
        saved.values.flatten().forEach { assertTrue(loaded.restoreActor(it, items)) }
        val back = loaded.mobs.single { it.kind == MobKind.WOLF }
        assertTrue(back.tamed)
        assertTrue(back.sitting)
        assertEquals(4, back.colour, "its dyed collar")
        assertEquals("owner-uuid", back.ownerUuid)
        // Its owner's back, under a new entity ID.
        loaded.tickMobs(items, Random(1), listOf(Seen(2000, floatArrayOf(8.5f, ground, 0.5f), uuid = "owner-uuid")))
        assertEquals(2000L, back.owner)
        val goatBack = loaded.mobs.single { it.kind == MobKind.GOAT }
        assertEquals(1, goatBack.horns)
        assertEquals(goat.genes.map { it.toList() }, goatBack.genes.map { it.toList() })
    }

    @Test
    fun `an ocelot fed fish comes to trust, and then breeds`() {
        val ocelot = world.spawnMob(MobKind.OCELOT, Vec3(0.5f, ground, 0.5f), random = Least)
        assertFalse(ocelot.traits.hasComponent("minecraft:breedable"))
        val news = mutableListOf<MobNews>()
        assertEquals(true, ocelot.trustWith("minecraft:cod", news))
        assertTrue(ocelot.traits.hasComponent("minecraft:breedable"), "trusting, it breeds")
        assertNull(ocelot.trustWith("minecraft:cod", news), "it trusts already")
    }

    @Test
    fun `a cat stalks a rabbit, sneaking then sprinting, and pounces`() {
        val cat = world.spawnMob(MobKind.CAT, Vec3(0.5f, ground, 0.5f), random = Least)
        val rabbit = world.spawnMob(MobKind.RABBIT, Vec3(6.5f, ground, 0.5f), random = Random(3))
        var sneaked = false
        var pounced = false
        for (t in 0 until 400) {
            val news = world.tickMobs(items, Random(t))
            if (cat.brain.flag(1)) sneaked = true
            // Its hit lands where the players' side carries mobs' hits out.
            if (news.any { it.mob === cat && it.hit == rabbit.id }) {
                pounced = true
                break
            }
        }
        assertTrue(sneaked, "it sneaked up")
        assertTrue(pounced, "it pounced")
        assertEquals(4f to 4f, cat.traits.attack?.damage, "its attack_damage")
    }

    @Test
    fun `a goat is born a screamer or not by its genes, and rams what it targets, knocking it away`() {
        val goat = world.spawnMob(MobKind.GOAT, Vec3(0.5f, ground, 0.5f), random = Least)
        assertEquals(1, goat.genes.size)
        val main = goat.genes[0][0]
        assertEquals(if (main <= 2) 1 else 0, goat.traits.variant ?: 0, "allele $main makes it a screamer or not")
        assertTrue(goat.traits.hasComponent("minecraft:behavior.ram_attack"))
        assertTrue(goat.horns in 1..2)
        val sheep = world.spawnMob(MobKind.SHEEP, Vec3(0.5f, ground, 10.5f))
        goat.brain.target = sheep.id
        var rammed = false
        var flag = false
        for (t in 0 until 1200) {
            val news = world.tickMobs(items, Random(t))
            if (goat.brain.flag(org.koremc.entity.RAM_ATTACK_FLAG)) flag = true
            val ram = news.firstOrNull { it.mob === goat && it.hit == sheep.id && it.ram != null }
            if (ram != null) {
                // Knocked along the ram, its way from the goat, and up.
                val push = ram.ram!!
                assertTrue(push[1] > 0f, "lifted")
                world.ramMob(goat, sheep, push, Random(1), mutableListOf())
                assertTrue(sheep.health < sheep.maxHealth, "hurt")
                rammed = true
                break
            }
            if (goat.brain.target == null && !goat.brain.goals().any { (g, on) -> on && g is org.koremc.entity.RamAttackGoal }) goat.brain.target = sheep.id
        }
        assertTrue(flag, "it wound up")
        assertTrue(rammed, "it rammed the sheep")
    }

    /** A grown fox holding nothing. */
    private fun fox(at: Vec3): Mob {
        val fox = world.spawnMob(MobKind.FOX, at, random = Least)
        assertFalse(fox.baby)
        fox.restoreGear(null, listOf(null, null, null, null))
        return fox
    }

    @Test
    fun `commands name the zombie villager zombie_villager, as BDS's summon makes the v2`() {
        assertSame(MobKind.ZOMBIE_VILLAGER, MobKind.named("minecraft:zombie_villager"))
        assertEquals("minecraft:zombie_villager_v2", MobKind.ZOMBIE_VILLAGER.entity)
        assertNull(MobKind.named("minecraft:zombie_villager_v2"))
    }

    @Test
    fun `a fox picks up food lying near, carries it in its mouth, and eats it`() {
        val fox = fox(Vec3(0.5f, ground, 0.5f))
        world.spawnItem(items.of("minecraft:sweet_berries")!!, Vec3(2.5f, ground, 0.5f), Vec3(0f, 0f, 0f), pickupDelay = 0)
        var held: String? = null
        for (t in 0 until 400) {
            world.tickMobs(items, Random(t))
            held = fox.mainhand?.item?.name
            if (held != null) break
        }
        assertEquals("minecraft:sweet_berries", held, "it picked them up")
        assertEquals(1, fox.mainhand!!.count)
        assertTrue(fox.holdsFood)
        var eaten = false
        for (t in 0 until 400) {
            world.tickMobs(items, Random(1000 + t))
            if (fox.mainhand?.item?.name != "minecraft:sweet_berries") {
                eaten = true
                break
            }
        }
        assertTrue(eaten, "it ate them")
    }

    @Test
    fun `a fox stalks a chicken, crouching, then pounces on it`() {
        val fox = fox(Vec3(0.5f, ground, 0.5f))
        val chicken = world.spawnMob(MobKind.CHICKEN, Vec3(9.5f, ground, 0.5f))
        var stalked = false
        var pounced = false
        // It looks about for prey by chance, once in its attack_interval of two seconds or so.
        for (t in 0 until 2400) {
            val news = world.tickMobs(items, Random(t))
            if (fox.brain.flag(91) || fox.brain.flag(26)) stalked = true
            if (news.any { it.mob === fox && it.hit == chicken.id }) {
                pounced = true
                break
            }
        }
        assertTrue(stalked, "it stalked")
        assertTrue(pounced, "it pounced")
    }

    @Test
    fun `a fox naps under cover by day, woken by a stranger but not by one sneaking up`() {
        val stone = block("minecraft:stone")
        val g = ground.toInt()
        for (x in -10..10) for (z in -10..10) world[BlockPos(x, g + 3, z)] = stone
        val fox = fox(Vec3(0.5f, ground, 0.5f))
        var slept = false
        for (t in 0 until 200) {
            world.tickMobs(items, Random(t))
            if (fox.sleeping) {
                slept = true
                break
            }
        }
        assertTrue(slept, "it napped")
        val sneaking = listOf(Seen(1000, floatArrayOf(4.5f, ground, 0.5f), sneaking = true))
        repeat(40) { world.tickMobs(items, Random(it), sneaking) }
        assertTrue(fox.sleeping, "sneaking up doesn't wake it")
        val stranger = listOf(Seen(1000, floatArrayOf(4.5f, ground, 0.5f)))
        repeat(40) { world.tickMobs(items, Random(it), stranger) }
        assertFalse(fox.sleeping, "a stranger does")
    }

    @Test
    fun `a fox kit trusts who fed its parents, and goes for what hurts them`() {
        val a = fox(Vec3(0.5f, ground, 0.5f))
        val b = fox(Vec3(1.5f, ground, 0.5f))
        a.fallInLove("feeder")
        b.fallInLove("feeder")
        var kit: Mob? = null
        for (t in 0 until 200) {
            world.tickMobs(items, Random(t))
            kit = world.mobs.firstOrNull { it.kind == MobKind.FOX && it.baby }
            if (kit != null) break
        }
        assertNotNull(kit, "a kit was born")
        assertEquals(setOf("feeder"), kit.trusted)
        val zombie = world.spawnMob(MobKind.ZOMBIE, Vec3(6.5f, ground, 0.5f))
        val hurt = listOf(Seen(1000, floatArrayOf(4.5f, ground, 0.5f), uuid = "feeder", hurtBy = zombie.id))
        repeat(5) { world.tickMobs(items, Random(it), hurt) }
        assertEquals(zombie.id, kit.brain.target, "it defends them")
        // Saved and loaded, it still trusts them.
        val loaded = FlatWorld(data.blocks, listOf(block("minecraft:dirt"), block("minecraft:grass_block")))
        loaded.entities = data.entities
        world.savedActors().values.flatten().forEach { loaded.restoreActor(it, items) }
        assertEquals(setOf("feeder"), loaded.mobs.single { it.kind == MobKind.FOX && it.baby }.trusted)
    }

    @Test
    fun `an arctic fox is born where snow falls`() {
        world.climate = world.climate.copy(temperature = 0f)
        val fox = world.spawnMob(MobKind.FOX, Vec3(0.5f, ground, 0.5f), random = Least)
        assertEquals(1, fox.variant, "arctic")
    }

    @Test
    fun `a panda picks up bamboo lying near to snack on, and hides from thunder`() {
        val panda = world.spawnMob(MobKind.PANDA, Vec3(0.5f, ground, 0.5f), random = Least)
        assertFalse(panda.baby)
        assertEquals(1, panda.genes.size, "its gene pair")
        world.spawnItem(items.of("minecraft:bamboo")!!, Vec3(3.5f, ground, 0.5f), Vec3(0f, 0f, 0f), pickupDelay = 0)
        var held = false
        for (t in 0 until 400) {
            world.tickMobs(items, Random(t))
            if (panda.mainhand?.item?.name == "minecraft:bamboo") {
                held = true
                break
            }
        }
        assertTrue(held, "it took the bamboo")
        assertTrue(world.items.none { it.stack.item.name == "minecraft:bamboo" })
        // Allele 0 makes a lazy panda, which snacks; a worried one hides from thunder.
        assertEquals(0, panda.genes[0][0])
        assertTrue(panda.traits.hasComponent("minecraft:behavior.snacking"))
        val other = world.spawnMob(MobKind.PANDA, Vec3(8.5f, ground, 8.5f), random = Least)
        other.runEvent("minecraft:panda_worried")
        world.weather.thundering = true
        world.weather.raining = true
        var scared = false
        for (t in 0 until 100) {
            world.tickMobs(items, Random(t))
            if (other.brain.flag(68)) {
                scared = true
                break
            }
        }
        assertTrue(scared, "it covers its eyes")
    }

    @Test
    fun `a parrot flies about, off the ground, as gravity lets it`() {
        val parrot = world.spawnMob(MobKind.PARROT, Vec3(0.5f, ground, 0.5f), random = Least)
        var flew = false
        var lifted = false
        for (t in 0 until 1200) {
            world.tickMobs(items, Random(t))
            if (parrot.mover.nav.lifted) lifted = true
            if (parrot.position.y > ground + 0.5f) flew = true
            if (flew && lifted) break
        }
        assertTrue(lifted, "its flying path turned gravity off")
        assertTrue(flew, "it left the ground")
    }

    /** Basalt's port of BDS's parrot tamed two and a half blocks from its player flew to them and took a shoulder after find_mount's wait. */
    @Test
    fun `a tamed parrot flies to its player's shoulder, and a jump throws it off`() {
        val parrot = world.spawnMob(MobKind.PARROT, Vec3(6.5f, ground, 4.5f), random = Least)
        val player = Seen(1000, floatArrayOf(6.5f, ground, 2.0f))
        assertFalse(org.koremc.entity.shoulderTakes(player, parrot, listOf(player)), "a wild parrot isn't parrot_tame")
        parrot.runEvent("minecraft:on_tame")
        parrot.owner = 1000
        assertTrue(org.koremc.entity.shoulderTakes(player, parrot, listOf(player)))
        var on: Int? = null
        for (t in 0 until 400) {
            world.tickMobs(items, Random(t), listOf(player))
            if (parrot.riding) {
                on = t
                break
            }
        }
        assertNotNull(on, "it took a shoulder")
        assertTrue(on >= 100, "after find_mount's wait, at $on")
        assertEquals(setOf(parrot.id), world.shoulders[1000L]!!.riders.map { it.id }.toSet())
        repeat(5) { world.tickMobs(items, Random(it), listOf(player)) }
        assertTrue(parrot.riding, "it stays on")
        // It sits by the player's eyes, a shoulder's width aside.
        assertEquals(ground + 1.62f - 0.2f, parrot.position.y, 0.01f)
        world.shouldersOff(1000)
        assertFalse(parrot.riding)
        assertTrue(world.shoulders.isEmpty())
        // A player gone takes no parrot with them.
        val other = world.spawnMob(MobKind.PARROT, Vec3(6.5f, ground, 4.5f), random = Least)
        other.runEvent("minecraft:on_tame")
        world.shoulderMount(player, other)
        assertTrue(other.riding)
        world.tickMobs(items, Random(0))
        assertFalse(other.riding)
    }

    @Test
    fun `a bee hovers about, gravity off for good once its hover control runs`() {
        val bee = world.spawnMob(MobKind.BEE, Vec3(0.5f, ground, 0.5f), random = Least)
        var up = false
        for (t in 0 until 600) {
            world.tickMobs(items, Random(t))
            if (bee.position.y > ground + 0.9f) {
                up = true
                break
            }
        }
        assertTrue(bee.mover.controls.hovering)
        assertTrue(up, "it rose off the ground")
        // Left alone, it doesn't fall back.
        val y = bee.position.y
        assertTrue(!bee.mover.hasGravity())
        assertTrue(y > ground)
    }

    @Test
    fun `a bee with nectar finds a hive, goes in, and comes out by day filling the honey`() {
        world.time = 6000
        val hive = BlockPos(4, ground.toInt(), 0)
        world[hive] = block("minecraft:beehive")
        val bee = world.spawnMob(MobKind.BEE, Vec3(0.5f, ground, 0.5f), random = Least)
        assertFalse(bee.baby)
        bee.runEvent("collected_nectar")
        bee.runEvent("find_hive_event")
        // An event's properties settle as it ticks.
        world.tickMobs(items, Random(0))
        assertTrue(bee.boolProperty("minecraft:has_nectar"))
        var inside = false
        for (t in 0 until 1200) {
            world.tickMobs(items, Random(t))
            if (world.mobWith(bee.id) == null) {
                inside = true
                break
            }
        }
        assertTrue(inside, "it went in")
        assertEquals(1, world.beesIn(hive))
        assertEquals(0, (world.stateAt(hive)!!.properties["honey_level"] as Number).toInt())
        // With nectar it stays 2400 ticks, then comes out the front, by day, and the honey's a level up.
        var out: Mob? = null
        for (t in 0 until 3000) {
            world.tickMobs(items, Random(t))
            out = world.mobs.firstOrNull { it.kind == MobKind.BEE }
            if (out != null) break
        }
        assertNotNull(out, "it came out")
        assertEquals(0, world.beesIn(hive))
        assertEquals(1, (world.stateAt(hive)!!.properties["honey_level"] as Number).toInt())
        world.tickMobs(items, Random(0))
        assertFalse(out.boolProperty("minecraft:has_nectar"), "its nectar's spent")
        assertContentEquals(intArrayOf(hive.x, hive.y, hive.z), out.home)
    }

    @Test
    fun `a full hive gives honey to a bottle, and its bees come out angry unless smoked`() {
        val hive = BlockPos(4, ground.toInt(), 0)
        val full = data.blocks.find("minecraft:beehive", block("minecraft:beehive").properties + ("honey_level" to FULL_HONEY))!!
        world[hive] = full
        val bee = world.spawnMob(MobKind.BEE, Vec3(4.5f, ground, 1.5f), random = Least)
        assertTrue(world.beeToHive(bee, hive, "minecraft:bee_returned_to_hive", mutableListOf()))
        assertEquals(1, world.beesIn(hive))
        val used = world.useHive(hive, "minecraft:glass_bottle", items)
        assertNotNull(used)
        assertEquals("minecraft:honey_bottle", used.given?.item?.name)
        assertEquals(0, (world.stateAt(hive)!!.properties["honey_level"] as Number).toInt())
        assertEquals(0, world.beesIn(hive), "they came out")
        val angry = world.mobs.single { it.kind == MobKind.BEE }
        assertTrue(angry.traits.hasComponent("minecraft:behavior.nearest_attackable_target"), "out for whoever's near")
        // A lit campfire below calms them.
        world[hive] = full
        world[BlockPos(4, ground.toInt() - 1, 0)] = block("minecraft:campfire")
        assertTrue(world.beeToHive(angry, hive, "minecraft:bee_returned_to_hive", mutableListOf()))
        assertEquals(HeldAfter.WORN, world.useHive(hive, "minecraft:shears", items)?.held)
        assertEquals(1, world.beesIn(hive), "smoked, they stay in")
    }

    @Test
    fun `a bee's nectar is saved with it`() {
        val bee = world.spawnMob(MobKind.BEE, Vec3(0.5f, ground, 0.5f), random = Least)
        bee.runEvent("collected_nectar")
        world.tickMobs(items, Random(0))
        val loaded = FlatWorld(data.blocks, listOf(block("minecraft:dirt"), block("minecraft:grass_block")))
        loaded.entities = data.entities
        world.savedActors().values.flatten().forEach { loaded.restoreActor(it, items) }
        assertTrue(loaded.mobs.single().boolProperty("minecraft:has_nectar"))
    }

    @Test
    fun `a phantom with no target circles high over the ground, gliding with gravity off`() {
        // By night: by day it burns, and a hurt phantom pulls out of its swoop.
        world.time = 18000
        val phantom = world.spawnMob(MobKind.PHANTOM, Vec3(0.5f, ground + 20, 0.5f), random = Least)
        assertFalse(phantom.mover.hasGravity())
        var lowest = Float.MAX_VALUE
        for (t in 0 until 400) {
            world.tickMobs(items, Random(t))
            if (t > 300) lowest = minOf(lowest, phantom.position.y)
        }
        // Its anchor keeps over the sea level, 63, less its height offset, four at most.
        assertTrue(lowest > 55f, "it climbed to circle: $lowest")
        assertFalse(phantom.onGround)
    }

    @Test
    fun `a phantom swoops down on a player and bites`() {
        // By night: by day it burns, and a hurt phantom pulls out of its swoop.
        world.time = 18000
        val phantom = world.spawnMob(MobKind.PHANTOM, Vec3(0.5f, ground + 20, 0.5f), random = Least)
        val player = Seen(1000, floatArrayOf(6.5f, ground, 0.5f))
        var bit: Int? = null
        for (t in 0 until 800) {
            if (world.tickMobs(items, Random(t), listOf(player)).any { it.mob === phantom && it.hit == 1000L }) {
                bit = t
                break
            }
        }
        assertNotNull(bit, "it bit")
        assertEquals(1000L, phantom.brain.target)
    }

    @Test
    fun `phantoms come over a player who hasn't rested in three days, at night`() {
        val player = Vec3(0.5f, ground, 0.5f)
        val eye = Vec3(0.5f, ground + 1.62f, 0.5f)
        world.time = 18000
        repeat(400) { world.spawnMonsters(listOf(player), Random(it)) }
        assertTrue(world.mobs.none { it.kind == MobKind.PHANTOM }, "rested")
        // The monsters that came instead are gone, under the cap again.
        world.mobs.toList().forEach { world.removeMob(it.id) }
        val spawned = (0 until 400).flatMap { world.spawnMonsters(listOf(player), Random(it), listOf(eye to INSOMNIA_TICKS * 10)) }
        val phantoms = spawned.filter { it.kind == MobKind.PHANTOM }
        assertTrue(phantoms.isNotEmpty(), "some came")
        assertTrue(phantoms.all { it.position.y >= kotlin.math.floor(eye.y + 20) && it.position.y <= eye.y + 34 }, "20 to 34 over")
        assertTrue(phantoms.all { kotlin.math.abs(it.position.x - eye.x) <= 10.5f && kotlin.math.abs(it.position.z - eye.z) <= 10.5f }, "up to 10 aside")
        assertTrue(phantoms.all { it.position.x == kotlin.math.floor(it.position.x) }, "on a block's corner")
    }

    @Test
    fun `an allay given an item gathers more of it and brings them to its owner`() {
        val allay = world.spawnMob(MobKind.ALLAY, Vec3(0.5f, ground + 1, 0.5f), random = Least)
        val owner = Seen(1000, floatArrayOf(10.5f, ground, 0.5f))
        val diamond = items.of("minecraft:diamond")!!
        assertTrue(allay.takeGiven(diamond.copy(count = 5), 1000, "someone"))
        assertEquals(1, allay.mainhand?.count, "one of what was given")
        assertEquals(1000L, allay.owner)
        assertFalse(allay.tamed, "an allay's owner doesn't tame it")
        world.spawnItem(diamond.copy(count = 2), Vec3(3.5f, ground, 3.5f), Vec3(0f, 0f, 0f), pickupDelay = 0)
        world.spawnItem(items.of("minecraft:dirt")!!, Vec3(2.5f, ground, 2.5f), Vec3(0f, 0f, 0f), pickupDelay = 0)
        var carried = false
        var given = false
        for (t in 0 until 1200) {
            world.tickMobs(items, Random(t), listOf(owner))
            if (allay.inventory.any { it?.item?.name == "minecraft:diamond" }) carried = true
            given = world.items.any { it.stack.item.name == "minecraft:diamond" && kotlin.math.abs(it.position.x - owner.feet[0]) < 3f && kotlin.math.abs(it.position.z - owner.feet[2]) < 3f }
            if (carried && given) break
        }
        assertTrue(carried, "it gathered the diamonds")
        assertTrue(given, "and threw them to its owner")
        assertTrue(world.items.any { it.stack.item.name == "minecraft:dirt" }, "but left the dirt")
        // The owner's empty hand takes back what it holds, and it's nobody's.
        assertEquals("minecraft:diamond", allay.giveUpHeld()?.item?.name)
        assertNull(allay.owner)
    }

    @Test
    fun `an allay hears a note block and takes what it carries there`() {
        val note = BlockPos(6, ground.toInt(), 6)
        world[note] = block("minecraft:noteblock")
        val allay = world.spawnMob(MobKind.ALLAY, Vec3(0.5f, ground + 1, 0.5f), random = Least)
        val diamond = items.of("minecraft:diamond")!!
        allay.takeGiven(diamond, 1000, null)
        allay.store(diamond, 1)
        assertNotNull(world.playNote(note))
        world.tickMobs(items, Random(0))
        assertNull(allay.heardNote, "the vibration has yet to fly")
        var heardAt: Int? = null
        var thrown = false
        for (t in 1 until 600) {
            world.tickMobs(items, Random(t))
            if (heardAt == null && allay.heardNote != null) heardAt = t
            if (world.items.any { kotlin.math.abs(it.position.x - 6.5f) < 2f && kotlin.math.abs(it.position.z - 6.5f) < 2f }) {
                thrown = true
                break
            }
        }
        assertNotNull(heardAt, "it heard the note")
        assertContentEquals(intArrayOf(6, ground.toInt(), 6), allay.heardNote!!.first)
        assertTrue(thrown, "it threw what it carried onto the note block")
    }

    @Test
    fun `a grown tadpole becomes a frog`() {
        pool()
        val tadpole = world.spawnMob(MobKind.TADPOLE, Vec3(12.5f, ground + 4f, 12.5f), random = Random(1))
        tadpole.runEvent("ageable_grow_up")
        var frog: Mob? = null
        for (t in 0 until 40) {
            world.tickMobs(items, Random(t))
            frog = world.mobs.firstOrNull { it.kind == MobKind.FROG }
            if (frog != null) break
        }
        assertNotNull(frog, "it became a frog")
        assertNull(world.mobWith(tadpole.id), "the tadpole is gone")
    }

    @Test
    fun `a fish out of water runs out of air and is hurt`() {
        val cod = world.spawnMob(MobKind.COD, Vec3(8.5f, ground, 8.5f), random = Random(1))
        for (t in 0 until 320) world.tickMobs(items, Random(t))
        assertTrue(cod.health < cod.maxHealth, "it suffocated: ${cod.health}, air ${cod.air}")
    }

    @Test
    fun `an armadillo rolls up when a player sprints near, and unrolls once they're gone, showing its state`() {
        val armadillo = world.spawnMob(MobKind.ARMADILLO, Vec3(8.5f, ground, 8.5f), random = Random(1))
        // Its rolled-up state is its one synced property, by its place among them, unrolled first.
        assertEquals(listOf(0 to 0), armadillo.shownProperties)
        val runner = Seen(1001, floatArrayOf(11.5f, ground, 8.5f), sprinting = true)
        var rolled = false
        for (t in 0 until 40) {
            world.tickMobs(items, Random(t), listOf(runner))
            if (armadillo.shownProperties.single().second != 0) rolled = true
            if (rolled) break
        }
        assertTrue(rolled, "it rolled up")
        assertTrue(armadillo.reshaped || armadillo.propertiesChanged().not(), "the change goes out")
        var unrolled = false
        for (t in 0 until 2400) {
            world.tickMobs(items, Random(100 + t))
            if (armadillo.shownProperties.single().second == 0) unrolled = true
            if (unrolled) break
        }
        assertTrue(unrolled, "it unrolled with nobody about")
    }

    @Test
    fun `a mob's health shows again once it changes`() {
        val golem = world.spawnMob(MobKind.IRON_GOLEM, Vec3(8.5f, ground, 8.5f), random = Random(1))
        golem.shown()
        assertFalse(golem.healthChanged)
        golem.hurt(30f, mutableListOf(), byPlayer = true, attacker = 1001)
        assertTrue(golem.healthChanged, "its cracks show")
        golem.shown()
        assertFalse(golem.healthChanged)
    }

    @Test
    fun `a camel husk spawned with its riders carries a husk and a parched`() {
        val husk = world.spawnMob(MobKind.CAMEL_HUSK, Vec3(8.5f, ground, 8.5f), random = Random(1), spawnEvent = "minecraft:spawn_with_rider")
        val riders = husk.seats?.riders?.map { rider -> world.mobs.first { it.id == rider.id }.kind }
        assertEquals(listOf(MobKind.HUSK, MobKind.PARCHED), riders)
        repeat(3) { world.tickMobs(items, Random(it)) }
        assertTrue(world.mobs.filter { it.kind != MobKind.CAMEL_HUSK }.all { it.vehicleId == husk.id && it.position.y > husk.position.y }, "both sit up on it")
    }

    @Test
    fun `a snow golem leaves snow where it walks, in a cool enough biome`() {
        world.spawnMob(MobKind.SNOW_GOLEM, Vec3(8.5f, ground, 8.5f), random = Random(1))
        repeat(200) { world.tickMobs(items, Random(it)) }
        val g = ground.toInt()
        val snow = (-8..24).sumOf { x -> (-8..24).count { z -> world.stateAt(BlockPos(x, g, z))?.name == "minecraft:snow_layer" } }
        assertTrue(snow > 0, "it left snow")
    }

    @Test
    fun `a snow golem throws snowballs at a monster`() {
        val golem = world.spawnMob(MobKind.SNOW_GOLEM, Vec3(8.5f, ground, 8.5f), random = Random(1))
        val zombie = world.spawnMob(MobKind.ZOMBIE, Vec3(14.5f, ground, 8.5f), random = Random(2))
        zombie.mover.ownSpeed = 0f
        var thrown = false
        for (t in 0 until 200) {
            world.tickMobs(items, Random(t))
            if (world.projectiles.any { it.kind == ProjectileKind.SNOWBALL && it.thrower == golem.id }) thrown = true
            if (thrown) break
        }
        assertTrue(thrown, "it threw a snowball")
    }

    @Test
    fun `a llama spits at a wild wolf near it, as hard as its spit flies`() {
        val llama = world.spawnMob(MobKind.LLAMA, Vec3(8.5f, ground, 8.5f), random = Random(1))
        val wolf = world.spawnMob(MobKind.WOLF, Vec3(14.5f, ground, 8.5f), random = Random(2))
        wolf.mover.ownSpeed = 0f
        // It stays put, as it would wander out of reach in the seconds it may take to look its way.
        llama.mover.ownSpeed = 0f
        var spit: org.koremc.world.Projectile? = null
        // It looks for a wolf to spit at by chance, once in its attack_interval of up to 16 seconds.
        for (t in 0 until 4000) {
            world.tickMobs(items, Random(t))
            spit = world.projectiles.firstOrNull { it.kind == ProjectileKind.LLAMA_SPIT && it.thrower == llama.id }
            if (spit != null) break
        }
        assertNotNull(spit, "it spat")
        val speed = kotlin.math.sqrt(spit.velocity.x * spit.velocity.x + spit.velocity.y * spit.velocity.y + spit.velocity.z * spit.velocity.z)
        assertEquals(1.5f, speed, 0.2f)
        assertTrue(spit.velocity.x > 0.5f, "toward the wolf: ${spit.velocity}")
    }

    @Test
    fun `a pumpkin on two snow blocks is a snow golem, and on a T of iron an iron golem`() {
        val g = ground.toInt()
        world[BlockPos(2, g, 2)] = block("minecraft:snow")
        world[BlockPos(2, g + 1, 2)] = block("minecraft:snow")
        world[BlockPos(2, g + 2, 2)] = block("minecraft:carved_pumpkin")
        val (broken, golem) = world.golemBuilt(BlockPos(2, g + 2, 2)) ?: error("no golem")
        assertEquals(MobKind.SNOW_GOLEM, golem.kind)
        assertEquals(3, broken.size)
        assertEquals("minecraft:air", world.stateAt(BlockPos(2, g + 1, 2))?.name)
        for (at in listOf(BlockPos(8, g, 8), BlockPos(8, g + 1, 8), BlockPos(7, g + 1, 8), BlockPos(9, g + 1, 8))) world[at] = block("minecraft:iron_block")
        world[BlockPos(8, g + 2, 8)] = block("minecraft:lit_pumpkin")
        val (_, iron) = world.golemBuilt(BlockPos(8, g + 2, 8)) ?: error("no iron golem")
        assertEquals(MobKind.IRON_GOLEM, iron.kind)
        assertEquals(g.toFloat(), iron.position.y, 0.01f)
        // A block in a corner spoils it.
        for (at in listOf(BlockPos(20, g, 20), BlockPos(20, g + 1, 20), BlockPos(19, g + 1, 20), BlockPos(21, g + 1, 20), BlockPos(19, g, 20))) world[at] = block("minecraft:iron_block")
        world[BlockPos(20, g + 2, 20)] = block("minecraft:carved_pumpkin")
        assertEquals(null, world.golemBuilt(BlockPos(20, g + 2, 20)))
    }

    @Test
    fun `an iron golem fights a zombie and throws it up`() {
        // At night, so the zombie isn't burning.
        world.time = 18000
        val golem = world.spawnMob(MobKind.IRON_GOLEM, Vec3(8.5f, ground, 8.5f), random = Random(1))
        val zombie = world.spawnMob(MobKind.ZOMBIE, Vec3(11.5f, ground, 8.5f), random = Random(2))
        var thrown = false
        for (t in 0 until 300) {
            val news = world.tickMobs(items, Random(t))
            for (hit in news.filter { it.hit == zombie.id && it.mob === golem }) world.mobHitsMob(golem, zombie, Random(t), mutableListOf())
            if (zombie.mover.velocity[1] > 0.3f) thrown = true
            if (zombie.dead || thrown) break
        }
        assertTrue(thrown || zombie.dead, "the golem hit it hard")
        assertEquals(golem.id, zombie.brain.hurtBy?.first)
    }

    @Test
    fun `a hurt polar bear rears up and stomps`() {
        val bear = world.spawnMob(MobKind.POLAR_BEAR, Vec3(8.5f, ground, 8.5f), random = Random(1))
        bear.brain.hurtBy = 1001L to world.mobTicks
        var reared = false
        var hit = false
        for (t in 0 until 200) {
            val news = world.tickMobs(items, Random(t), listOf(Seen(1001, floatArrayOf(10.5f, ground, 8.5f))))
            if (bear.brain.standing) reared = true
            if (news.any { it.hit == 1001L }) hit = true
            if (hit) break
        }
        assertTrue(reared, "it stood up")
        assertTrue(hit, "and came down on them")
    }

    @Test
    fun `a skeleton trap springs into four ridden horses when a player comes near`() {
        val trap = world.spawnMob(MobKind.SKELETON_HORSE, Vec3(8.5f, ground, 8.5f), random = Random(1), spawnEvent = "minecraft:set_trap")
        var news = emptyList<MobNews>()
        for (t in 0 until 20) {
            news = world.tickMobs(items, Random(t), listOf(Seen(1001, floatArrayOf(12.5f, ground, 8.5f))))
            if (news.any { it.bolt != null }) break
        }
        assertTrue(news.any { it.bolt != null }, "lightning came down")
        assertTrue(world.mobs.none { it === trap }, "the trap is gone")
        val horses = world.mobs.filter { it.kind == MobKind.SKELETON_HORSE }
        assertEquals(4, horses.size)
        assertTrue(horses.all { it.owner == 1001L && it.seats?.riders?.size == 1 }, "tamed to them, each ridden")
    }

    @Test
    fun `a silverfish hides in stone, and a hit one wakes those hiding around it`() {
        val g = ground.toInt()
        // Stone on every side of it, below too: wherever it looks, it can hide.
        for (x in -1..1) for (z in -1..1) for (y in g - 1..g + 1) if (x != 0 || z != 0 || y == g - 1) world[BlockPos(x, y, z)] = block("minecraft:stone")
        val hider = world.spawnMob(MobKind.SILVERFISH, Vec3(0.5f, ground, 0.5f), random = Random(1))
        var hid = false
        for (t in 0 until 600) {
            world.tickMobs(items, Random(t))
            if (world.mobs.none { it === hider }) {
                hid = true
                break
            }
        }
        assertTrue(hid, "it hid")
        assertTrue((-1..1).any { x -> (-1..1).any { z -> (g - 1..g + 1).any { y -> world.stateAt(BlockPos(x, y, z))?.name == "minecraft:infested_stone" } } }, "in an infested block")
        // One hit nearby calls out the hidden one.
        val caller = world.spawnMob(MobKind.SILVERFISH, Vec3(4.5f, ground, 4.5f), random = Random(2))
        caller.brain.hurtBy = 1001L to world.mobTicks
        repeat(300) { if (world.mobs.count { it.kind == MobKind.SILVERFISH } < 2) world.tickMobs(items, Random(100 + it), listOf(Seen(1001, floatArrayOf(8.5f, ground, 8.5f)))) }
        assertEquals(2, world.mobs.count { it.kind == MobKind.SILVERFISH }, "the hidden one came out")
    }

    @Test
    fun `a baby zombie jockey finds a chicken and rides it`() {
        val zombie = world.spawnMob(MobKind.ZOMBIE, Vec3(8.5f, ground, 8.5f), random = Random(1))
        zombie.runEvent("minecraft:as_baby_jockey")
        val chicken = world.spawnMob(MobKind.CHICKEN, Vec3(12.5f, ground, 8.5f), random = Random(2))
        for (t in 0 until 200) {
            world.tickMobs(items, Random(t))
            if (zombie.vehicleId != null) break
        }
        assertEquals(chicken.id, zombie.vehicleId, "it got on")
        assertEquals(listOf(zombie.id), chicken.seats?.riders?.map { it.id })
        repeat(5) { world.tickMobs(items, Random(500 + it)) }
        assertEquals(chicken.position.x, zombie.position.x, 0.01f, "it sits on the chicken")
        assertTrue(zombie.position.y > chicken.position.y, "on top of it")
    }

    @Test
    fun `rain hurts an enderman, and it carries blocks it takes and puts down`() {
        val enderman = world.spawnMob(MobKind.ENDERMAN, Vec3(0.5f, ground, 0.5f), random = Random(1))
        world.weather.raining = true
        repeat(20) { world.tickMobs(items, Random(it)) }
        assertTrue(enderman.health < enderman.maxHealth, "the rain hurt it")
        world.weather.raining = false
        val at = BlockPos(3, ground.toInt(), 3)
        world[at] = block("minecraft:dirt")
        world.takeBlock(enderman, at, items, mutableListOf())
        assertEquals("minecraft:dirt", enderman.mainhand?.item?.name)
        assertEquals(block("minecraft:dirt").networkId, enderman.carriedBlock)
        assertEquals("minecraft:air", world.stateAt(at)?.name)
        world.placeBlock(enderman, BlockPos(-3, ground.toInt(), -3), mutableListOf())
        assertNull(enderman.mainhand)
        assertEquals("minecraft:dirt", world.stateAt(BlockPos(-3, ground.toInt(), -3))?.name)
    }

    @Test
    fun `a led cow follows its holder, and the lead breaks and drops when they get too far`() {
        val cow = world.spawnMob(MobKind.COW, Vec3(0.5f, ground, 0.5f), random = Random(1))
        cow.leashHolder = 1001
        var player = Seen(1001, floatArrayOf(7.5f, ground, 0.5f))
        repeat(100) { world.tickMobs(items, Random(it), listOf(player)) }
        assertTrue(cow.position.x > 2f, "it came along: ${cow.position}")
        assertEquals(1001L, cow.leashHolder)
        player = Seen(1001, floatArrayOf(40.5f, ground, 0.5f))
        world.tickMobs(items, Random(200), listOf(player))
        assertNull(cow.leashHolder, "the lead broke")
        assertTrue(world.items.any { it.stack.item.name == LEAD }, "and dropped")
    }

    @Test
    fun `a lead a player holds waits while they're away and goes back to them as they return`() {
        val cow = world.spawnMob(MobKind.COW, Vec3(0.5f, ground, 0.5f), random = Random(1))
        cow.leashHolder = 1001
        world.tickMobs(items, Random(1), listOf(Seen(1001, floatArrayOf(2.5f, ground, 0.5f), uuid = "abc")))
        repeat(20) { world.tickMobs(items, Random(2 + it)) }
        assertEquals(1001L, cow.leashHolder, "kept while they're gone")
        cow.leashHolder = null
        cow.leashOwner = "abc"
        world.tickMobs(items, Random(50), listOf(Seen(2002, floatArrayOf(2.5f, ground, 0.5f), uuid = "abc")))
        assertEquals(2002L, cow.leashHolder, "back to them, by their new ID")
        assertTrue(org.koremc.mobExtra(cow).none { it is LongItem && it.id == ActorDataId.LEASH_HOLDER && it.value == -1L })
    }

    @Test
    fun `a mob tied to a fence stays tied, and goes free when the fence breaks`() {
        val fence = BlockPos(3, ground.toInt(), 0)
        world[fence] = world.blocks.defaultOf("minecraft:oak_fence")!!
        val sheep = world.spawnMob(MobKind.SHEEP, Vec3(1.5f, ground, 0.5f), random = Random(1))
        sheep.leashHolder = world.knotOn(fence)
        repeat(40) { world.tickMobs(items, Random(it)) }
        assertEquals(1, world.knots.size)
        assertNotNull(sheep.leashHolder)
        world[fence] = world.blocks.defaultOf("minecraft:air")!!
        world.tickMobs(items, Random(99))
        assertNull(sheep.leashHolder)
        assertTrue(world.knots.isEmpty())
    }

    @Test
    fun `llamas near a led one follow it in a caravan`() {
        val lead = world.spawnMob(MobKind.LLAMA, Vec3(0.5f, ground, 0.5f), random = Random(1))
        val next = world.spawnMob(MobKind.LLAMA, Vec3(3.5f, ground, 0.5f), random = Random(2))
        val last = world.spawnMob(MobKind.LLAMA, Vec3(6.5f, ground, 0.5f), random = Random(3))
        listOf(lead, next, last).forEach { it.runEvent("minecraft:on_tame") }
        lead.leashHolder = 1001
        val player = Seen(1001, floatArrayOf(-2.5f, ground, 0.5f))
        repeat(60) { world.tickMobs(items, Random(it), listOf(player)) }
        // Whichever looked first joins first: one behind the led llama, the other behind it.
        val heads = setOf(next.caravanHead, last.caravanHead)
        assertTrue(lead.id in heads, "one follows the led llama: $heads")
        assertTrue(next.id in heads || last.id in heads, "and the other follows that one: $heads")
    }

    @Test
    fun `a zombie kept under water turns into a drowned, keeping its gear`() {
        val water = world.blocks.defaultOf("minecraft:water")!!
        for (x in -2..2) for (z in -2..2) for (y in 0..3) world[BlockPos(x, ground.toInt() + y, z)] = water
        val zombie = world.spawnMob(MobKind.ZOMBIE, Vec3(0.5f, ground, 0.5f), random = Random(1))
        world.time = 6000
        zombie.restoreGear(items.of("minecraft:iron_sword"), listOf(null, null, null, null))
        var drowned: Mob? = null
        for (t in 0 until 1200) {
            world.tickMobs(items, Random(t))
            // Kept down, as the water holds it.
            world.mobs.firstOrNull()?.teleport(Vec3(0.5f, ground, 0.5f))
            drowned = world.mobs.firstOrNull { it.kind == MobKind.DROWNED }
            if (drowned != null) break
        }
        assertNotNull(drowned, "it drowned")
        assertEquals("minecraft:iron_sword", drowned.mainhand?.item?.name)
    }

    @Test
    fun `a drowned with a trident throws it at a player`() {
        val drowned = world.spawnMob(MobKind.DROWNED, Vec3(0.5f, ground, 0.5f), random = Random(1))
        drowned.runEvent("minecraft:as_ranged_adult")
        drowned.restoreGear(items.of("minecraft:trident"), listOf(null, null, null, null))
        world.time = 18000
        val player = Seen(1001, floatArrayOf(8.5f, ground, 0.5f))
        var thrown = false
        for (t in 0 until 300) {
            world.tickMobs(items, Random(t), listOf(player))
            if (world.projectiles.any { it.thrower == drowned.id && it.kind == ProjectileKind.TRIDENT }) {
                thrown = true
                break
            }
        }
        assertTrue(thrown, "it threw")
    }

    @Test
    fun `a zombie picks up a better helmet, takes less from a hit wearing it, and drops it when it dies`() {
        val zombie = world.spawnMob(MobKind.ZOMBIE, Vec3(0.5f, ground, 0.5f), random = Random(1))
        repeat(2) { world.tickMobs(items, Random(it)) }
        zombie.restoreGear(null, listOf(null, null, null, null))
        world.spawnItem(items.of("minecraft:diamond_helmet")!!, Vec3(0.5f, ground, 0.5f), Vec3(0f, 0f, 0f), pickupDelay = 0)
        // Only one that rolled to pick up loot does.
        zombie.picksUpLoot = false
        repeat(10) { world.tickMobs(items, Random(10 + it)) }
        assertNull(zombie.worn[0], "it never rolled to")
        zombie.picksUpLoot = true
        repeat(10) { world.tickMobs(items, Random(20 + it)) }
        assertEquals("minecraft:diamond_helmet", zombie.worn[0]?.item?.name)
        assertTrue(world.items.none { it.stack.item.name == "minecraft:diamond_helmet" }, "it took it")
        val before = zombie.health
        zombie.hurt(10f, mutableListOf())
        assertTrue(before - zombie.health < 10f, "softened: ${before - zombie.health}")
        zombie.hurt(1000f, mutableListOf(), cause = "void")
        repeat(30) { world.tickMobs(items, Random(50 + it)) }
        assertTrue(world.items.any { it.stack.item.name == "minecraft:diamond_helmet" }, "dropped what it picked up")
    }

    @Test
    fun `monsters appear in the dark at night, not by day, and only they go when nobody is near`() {
        val player = Vec3(0.5f, ground, 0.5f)
        world.time = 6000
        repeat(400) { world.spawnMonsters(listOf(player), Random(it)) }
        assertTrue(world.mobs.none { it.despawns }, "none by day")
        world.time = 18000
        val spawned = (0 until 400).flatMap { world.spawnMonsters(listOf(player), Random(it)) }
        assertTrue(spawned.isNotEmpty(), "some at night")
        assertTrue(spawned.all { it.despawns && it.position.distanceTo(player) >= 24f }, "away from the player")
        assertTrue(world.mobs.count { it.despawns } <= 15 + 4, "up to the cap")
        val cow = world.spawnMob(MobKind.COW, Vec3(200.5f, ground, 0.5f))
        val far = Seen(1001, floatArrayOf(400f, ground, 0f))
        world.tickMobs(items, Random(1), listOf(far))
        assertTrue(world.mobs.none { it.despawns }, "the monsters went")
        assertTrue(cow in world.mobs, "the cow stayed")
    }

    @Test
    fun `a creeper near a player hisses, swells and blows up, breaking blocks`() {
        val creeper = world.spawnMob(MobKind.CREEPER, Vec3(0.5f, ground, 0.5f), random = Random(1))
        val player = Seen(1001, floatArrayOf(2.5f, ground, 0.5f))
        world.time = 18000
        var blast: Blast? = null
        var hissed = false
        for (t in 0 until 200) {
            val news = world.tickMobs(items, Random(t), listOf(player))
            if (news.any { it.mob === creeper && it.sound == "fuse" }) hissed = true
            blast = news.firstNotNullOfOrNull { it.blast }
            if (blast != null) break
        }
        assertTrue(hissed, "its fuse hissed")
        assertNotNull(blast, "it blew up")
        assertTrue(world.mobs.none { it === creeper }, "it's gone")
        val broken = world.explosionBlocks(blast.at, blast.power, { 0.5 }, Random(2))
        assertTrue(broken.isNotEmpty(), "dirt breaks")
        val stone = world.explosionBlocks(blast.at, blast.power, { 1200.0 }, Random(2))
        assertTrue(stone.isEmpty(), "obsidian holds: $stone")
    }

    @Test
    fun `a spider in the dark turns on a player, and one in daylight leaves them be`() {
        world.time = 6000
        val calm = world.spawnMob(MobKind.SPIDER, Vec3(0.5f, ground, 0.5f), random = Random(1))
        val player = Seen(1001, floatArrayOf(6.5f, ground, 0.5f))
        repeat(40) { t -> world.tickMobs(items, Random(t), listOf(player)) }
        assertNull(calm.brain.target, "by day")
        world.time = 18000
        // A spider looks about by chance, once in its attack_interval of five seconds or so.
        repeat(600) { t -> if (calm.brain.target == null) world.tickMobs(items, Random(100 + t), listOf(player)) }
        assertEquals(1001L, calm.brain.target, "by night")
    }

    @Test
    fun `explosions hurt less the further off and not at all past twice their power`() {
        val (near, push) = explosionImpact(3f, 0f, 1.0)!!
        assertEquals(43f, near)
        assertEquals(1f, push)
        assertTrue(explosionImpact(3f, 5f, 1.0)!!.first < near)
        assertNull(explosionImpact(3f, 6.1f, 1.0))
    }

    @Test
    fun `a skeleton gets a bow, aims at a player in range and shoots arrows at them`() {
        val skeleton = world.spawnMob(MobKind.SKELETON, Vec3(0.5f, ground, 0.5f), random = Random(1))
        val player = Seen(1001, floatArrayOf(14.5f, ground, 0.5f))
        world.time = 18000
        var shot = false
        for (t in 0 until 200) {
            world.tickMobs(items, Random(t), listOf(player))
            if (world.projectiles.any { it.thrower == skeleton.id }) {
                shot = true
                break
            }
        }
        assertEquals("minecraft:bow", skeleton.mainhand?.item?.name)
        assertTrue(shot, "it shot")
        val arrow = world.projectiles.first { it.thrower == skeleton.id }
        assertTrue(arrow.velocity.x > 1f, "toward them: ${arrow.velocity}")
        assertTrue(88 in skeleton.shownMarkers, "its bow raised")
        assertTrue(org.koremc.mobExtra(skeleton).any { it is LongItem && it.id == ActorDataId.TARGET && it.value == 1001L }, "its target shown")
        repeat(80) { t -> world.tickMobs(items, Random(500 + t), listOf(player)) }
        assertTrue(skeleton.position.x > 2f, "it closed in: ${skeleton.position}")
    }

    @Test
    fun `a held jump charges a tenth a tick, falling off past nine`() {
        val ticks = IntArray(1)
        repeat(3) { assertNull(jumpCharge(ticks, held = true)) }
        assertEquals(30, jumpCharge(ticks, held = false))
        assertEquals(-10, ticks[0])
        assertNull(jumpCharge(ticks, held = false))
        val long = IntArray(1)
        repeat(12) { jumpCharge(long, held = true) }
        assertEquals(86, jumpCharge(long, held = false))
    }

    @Test
    fun `a saddled camel walks where its driver steers, takes a second rider, and dashes with a cooldown`() {
        val camel = world.spawnMob(MobKind.CAMEL, Vec3(0.5f, ground, 0.5f), random = Random(3))
        camel.runEvent("minecraft:spawn_adult")
        camel.putInSlot(0, items.of("minecraft:saddle"))
        val seats = assertNotNull(camel.seats)
        assertTrue(seats.add(Rider(1000, PLAYER_RIDER, player = true)))
        assertTrue(seats.add(Rider(1001, PLAYER_RIDER, player = true)))
        assertFalse(seats.add(Rider(1002, PLAYER_RIDER, player = true)), "it seats two")
        assertEquals(1000L, camel.controllingPlayer())
        // Two on, the driver sits ahead and the other behind.
        assertTrue(seats.seatOffset(1000)[2] > seats.seatOffset(1001)[2])

        // The passenger's keys don't steer it; the driver's, looking east, do.
        camel.rideInput = RideInput(1001, 0f, 1f, 0f, -90f, jump = false, sprint = false)
        repeat(20) { world.tickMobs(items, Least) }
        assertEquals(0.5f, camel.position.x, 0.01f)
        camel.rideInput = RideInput(1000, 0f, 1f, 0f, -90f, jump = false, sprint = false)
        repeat(40) { world.tickMobs(items, Least) }
        assertEquals(-90f, camel.yaw, 1f)
        assertTrue(camel.position.x > 2f, "it went east to ${camel.position}")

        camel.rideInput = null
        repeat(20) { world.tickMobs(items, Least) }
        val from = camel.position.x
        assertTrue(camel.dash(1f))
        assertTrue(camel.dashCooling)
        assertFalse(camel.dash(1f), "it's cooling down")
        world.tickMobs(items, Least)
        assertTrue(camel.position.x - from > 0.5f, "the dash took it east, to ${camel.position.x} from $from")
        var ready: List<MobNews> = emptyList()
        repeat(60) { world.tickMobs(items, Least).takeIf { news -> news.any { it.sound == "dash_ready" } }?.let { ready = it } }
        assertTrue(ready.isNotEmpty())
        assertFalse(camel.dashCooling)
    }


    @Test
    fun `a guardian stares a player down, its beam charging, then hits them with magic on top`() {
        pool()
        val guardian = world.spawnMob(MobKind.GUARDIAN, Vec3(4.5f, ground + 3f, 12.5f), random = Random(1))
        val player = Seen(1000, floatArrayOf(13.5f, ground + 3f, 12.5f))
        var sound: Int? = null
        var beam: Int? = null
        var magic: Float? = null
        for (t in 0 until 400) {
            val news = world.tickMobs(items, Random(t), listOf(player))
            if (sound == null && news.any { it.mob === guardian && it.actorEvent == org.koremc.entity.GUARDIAN_BEAM_EVENT }) sound = t
            news.firstOrNull { it.mob === guardian && it.hit == 1000L }?.let {
                beam = t
                magic = it.magic
            }
            if (beam != null) break
        }
        val heard = assertNotNull(sound, "its beam's sound")
        val hit = assertNotNull(beam, "its beam hit")
        assertEquals(80, hit - heard, "charged 80 ticks from its sound")
        assertEquals(1f, magic, "1 magic on normal")
        assertNull(guardian.brain.target, "it lets go of its target, to charge again")
    }

    @Test
    fun `an elder guardian's beam is quicker and stronger, and it curses the players near`() {
        pool()
        world.difficulty = org.koremc.protocol.Difficulty.HARD
        val elder = world.spawnMob(MobKind.ELDER_GUARDIAN, Vec3(4.5f, ground + 3f, 12.5f), random = Random(1))
        assertTrue(org.koremc.protocol.ActorFlag.ELDER in org.koremc.flagsOf(elder))
        val player = Seen(1000, floatArrayOf(13.5f, ground + 3f, 12.5f))
        var sound: Int? = null
        var beam: Pair<Int, Float?>? = null
        var curses = 0
        for (t in 0 until 400) {
            val news = world.tickMobs(items, Random(t), listOf(player))
            if (sound == null && news.any { it.mob === elder && it.actorEvent == org.koremc.entity.GUARDIAN_BEAM_EVENT }) sound = t
            curses += news.count { it.mob === elder && it.curse }
            if (beam == null) news.firstOrNull { it.mob === elder && it.hit == 1000L }?.let { beam = t to it.magic }
        }
        val (hit, magic) = assertNotNull(beam, "its beam hit")
        assertEquals(60, hit - assertNotNull(sound))
        assertEquals(1f + 2f + 2f, magic, "1, 2 more on hard, 2 more for an elder")
        assertEquals(4, curses, "every hundred ticks")
    }

    @Test
    fun `a still guardian's spikes hurt whoever hits it close up, but not what's shot at it`() {
        pool()
        val guardian = world.spawnMob(MobKind.GUARDIAN, Vec3(4.5f, ground + 3f, 12.5f), random = Random(1))
        assertFalse(guardian.guardianMoving)
        val news = mutableListOf<MobNews>()
        guardian.hurt(1f, news, byPlayer = true, attacker = 1000L)
        assertEquals(listOf(1000L), news.mapNotNull { it.spiked })
        news.clear()
        guardian.endGrace()
        guardian.hurt(1f, news, byPlayer = true, attacker = 1000L, cause = "projectile")
        assertTrue(news.none { it.spiked != null })
    }

    @Test
    fun `a guardian on dry ground flops about`() {
        val guardian = world.spawnMob(MobKind.GUARDIAN, Vec3(0.5f, ground, 0.5f), random = Random(1))
        var highest = ground
        var flops = 0
        for (t in 0 until 100) {
            flops += world.tickMobs(items, Random(t)).count { it.mob === guardian && it.sound == "flop" }
            highest = maxOf(highest, guardian.position.y)
        }
        assertTrue(highest > ground + 0.1f, "it threw itself up: ${highest - ground}")
        assertTrue(flops > 0, "it flopped")
    }
    private companion object {
        /** How long a dead mob lies before it's gone, and the cap on animals near a player, as [Mob] has them. */
        const val DYING = 20
        const val ANIMAL_CAP_FOR_TEST = 10
    }

    @Test
    fun `a tipped arrow's effects take hold of a mob all or none, the undead taking no poison`() {
        val cow = world.spawnMob(MobKind.COW, Vec3(0.5f, ground, 0.5f))
        val zombie = world.spawnMob(MobKind.ZOMBIE, Vec3(4.5f, ground, 0.5f))
        val news = mutableListOf<MobNews>()
        cow.takeTipped(tippedEffects(25, byMob = false), news)
        assertEquals(0, cow.effects[Effect.POISON]?.amplifier)
        zombie.takeTipped(tippedEffects(25, byMob = false), news)
        assertEquals(null, zombie.effects[Effect.POISON])
        // Harming heals the undead.
        zombie.health = 10f
        zombie.takeTipped(tippedEffects(23, byMob = false), news)
        assertEquals(14f, zombie.health)
    }
}
