package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.koremc.registry.BlockState
import org.koremc.registry.ItemStacks
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Monster spawners, in a flat world of the game's own blocks. */
class MobSpawnersTest {
    private val data get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks
    private val random = Random(5)

    private val at = BlockPos(0, MIN_Y + 3, 0)

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf("minecraft:stone", "minecraft:dirt", "minecraft:grass_block").map(::block), traits = data.traits)
        world.loot = data.loot
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    private val near = Vec3(at.x + 0.5f, at.y + 1.62f, at.z + 6.5f)

    private fun tick(players: List<Vec3> = listOf(near)) = MobSpawnersDid().also { world.tickMobSpawners(players, items, data.enchantments, random, it) }

    @Test
    fun `a spawner set down has BDS's defaults and no mob, and spawns nothing until an egg gives it one`() {
        world[at] = block(MOB_SPAWNER)
        val spawner = assertNotNull(world.mobSpawners[at])
        assertEquals(20, spawner.delay)
        assertEquals("", spawner.mob)
        val saved = assertNotNull(world.blockEntityAt(at))
        assertEquals("MobSpawner", saved.getString("id"))
        assertEquals(800, (saved["MaxSpawnDelay"] as Number).toInt())
        repeat(40) { tick() }
        assertTrue(world.mobs.isEmpty())

        assertTrue(world.setMobSpawnerMob(at, "minecraft:pig"))
        val shown = assertNotNull(world.mobSpawnerShown(at))
        assertEquals("minecraft:pig", shown.getString("EntityIdentifier"))
        assertEquals(listOf(at.x, at.y, at.z), listOf("x", "y", "z").map(shown::getInt), "the client's told where it is, or draws no mob in it")
        assertFalse(world.setMobSpawnerMob(at.side(Face.UP), "minecraft:pig"), "there's no spawner there")
    }

    @Test
    fun `a spawner counts down only with a player near, then spawns its mob around it, and waits again`() {
        world[at] = block(MOB_SPAWNER)
        world.setMobSpawnerMob(at, "minecraft:pig")
        repeat(30) { tick(emptyList()) }
        assertEquals(20, world.mobSpawners[at]?.delay, "nobody's near")
        repeat(30) { tick(listOf(Vec3(at.x + 0.5f, at.y + 1.62f, at.z + 20.5f))) }
        assertEquals(20, world.mobSpawners[at]?.delay, "nobody's within 16 blocks")

        val did = (0..20).map { tick() }
        val pigs = world.mobs.filter { it.kind == MobKind.PIG }
        assertTrue(pigs.isNotEmpty(), "pigs came")
        assertTrue(pigs.size <= 4)
        for (pig in pigs) {
            assertTrue(kotlin.math.abs(pig.position.x - at.x - 0.5f) <= 4f && kotlin.math.abs(pig.position.z - at.z - 0.5f) <= 4f)
            assertTrue(pig.despawns, "they come as natural ones")
        }
        assertTrue(did.any { it.spawned.any { (pos, _) -> pos == at } }, "clients see them come at the spawner")
        assertTrue(did.any { at in it.delays }, "and hear its delay drawn again")
        assertTrue(world.mobSpawners[at]!!.delay in 200 until 800)
    }

    @Test
    fun `a spawner with its mob crowding it only waits again`() {
        world[at] = block(MOB_SPAWNER)
        world.setMobSpawnerMob(at, "minecraft:pig")
        repeat(6) { world.spawnMob(MobKind.PIG, Vec3(at.x + 1.5f, at.y.toFloat(), at.z + 1.5f)) }
        repeat(21) { tick() }
        assertEquals(6, world.mobs.size)
        assertTrue(world.mobSpawners[at]!!.delay in 200 until 800)
    }

    @Test
    fun `a zombie spawner spawns nothing in daylight, as a monster's spawn check wants the dark`() {
        world[at] = block(MOB_SPAWNER)
        world.setMobSpawnerMob(at, "minecraft:zombie")
        repeat(21) { tick() }
        assertTrue(world.mobs.isEmpty())
        assertEquals(0, world.mobSpawners[at]?.delay, "it keeps trying")
    }

    @Test
    fun `a spawner is saved with what it held, draws its next mob from its potentials, and comes back as it was`() {
        world[at] = block(MOB_SPAWNER)
        val potential = { weight: Int, type: String -> NbtMap.builder().putInt("Weight", weight).putString("TypeId", type).putString("Custom", "kept").build() }
        val loaded = NbtMap.builder().putString("id", "MobSpawner").putString("EntityIdentifier", "minecraft:pig").putShort("Delay", 0)
            .putList("SpawnPotentials", NbtType.COMPOUND, listOf(potential(1, "minecraft:cow"), potential(3, "minecraft:sheep")))
            .putInt("Mystery", 7).build()
        world.mobSpawners[at] = MobSpawner.of(loaded)
        assertEquals("minecraft:pig", world.mobSpawners[at]!!.mob)
        repeat(3) { tick() }
        val spawner = world.mobSpawners[at]!!
        assertTrue(spawner.mob == "minecraft:cow" || spawner.mob == "minecraft:sheep", "it drew from its potentials: ${spawner.mob}")
        val saved = spawner.data()
        assertEquals(7, saved.getInt("Mystery"), "the rest is kept")
        assertEquals("kept", saved.getCompound("SpawnData").getString("Custom"), "the potential goes back as it was saved")
        val back = MobSpawner.of(saved)
        assertEquals(spawner.mob, back.mob)
        assertEquals(spawner.delay, back.delay)
        assertEquals(2, back.potentials.size)
    }
}
