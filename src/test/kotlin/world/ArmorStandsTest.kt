package org.koremc.world

import org.koremc.registry.BlockState
import org.koremc.registry.ItemStack
import org.koremc.registry.ItemStacks
import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Armour stands, as Basalt ports BDS's. */
class ArmorStandsTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks

    // One layer of stone: its top is at y -63.
    private val ground = MIN_Y + 1
    private val floor = BlockPos(8, MIN_Y, 8)

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf(block("minecraft:stone")))
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    private fun stack(name: String, count: Int = 1) = assertNotNull(items.of(name, count))

    private fun placed(): ArmorStand = assertNotNull(world.placeStand(floor, Face.UP, yaw = 0f))

    @Test
    fun `a stand goes on top of the block clicked, facing back at the player, and not where something is`() {
        val stand = placed()
        assertEquals(listOf(8.5f, ground.toFloat(), 8.5f), stand.position.toList())
        assertEquals(-180f, stand.yaw, "facing back at a player looking south")
        assertNull(world.placeStand(floor, Face.UP, yaw = 0f), "not into another stand")
        assertNull(world.placeStand(BlockPos(2, MIN_Y, 2), Face.DOWN, yaw = 0f), "not on the bottom of a block")
        world[BlockPos(4, ground, 4)] = block("minecraft:short_grass")
        assertNotNull(world.placeStand(BlockPos(4, ground, 4), Face.NORTH, yaw = 90f), "in grass, which it clears")
        assertEquals("minecraft:air", world.stateAt(BlockPos(4, ground, 4))!!.name)
        world[BlockPos(6, ground + 1, 2)] = block("minecraft:stone")
        assertNull(world.placeStand(BlockPos(6, MIN_Y, 2), Face.UP, yaw = 0f), "not under a block")
    }

    @Test
    fun `a stand is dressed and undressed by the height clicked, and posed by a sneaking click`() {
        val stand = placed()
        assertEquals(StandUse.Swapped(null), stand.clickedWith(stack("minecraft:iron_helmet"), 1.8f, sneaking = false, creative = false))
        assertEquals("minecraft:iron_helmet", stand.armour[0]?.item?.name, "a helmet goes on the head, wherever it's clicked")
        assertNull(stand.clickedWith(null, 1.0f, sneaking = false, creative = false), "an empty hand at the chest takes nothing")
        val back = assertIs<StandUse.Swapped>(stand.clickedWith(null, ground + 1.8f, sneaking = false, creative = false))
        assertEquals("minecraft:iron_helmet", back.hand?.item?.name, "at the head, as a world height, the helmet comes back")
        assertNull(stand.armour[0])
        assertEquals(StandUse.PutOne(usedUp = true), stand.clickedWith(stack("minecraft:stick", 2), 1.0f, sneaking = false, creative = false))
        assertEquals(1, stand.mainhand?.count, "of two sticks, one goes in its hand")
        assertNull(stand.clickedWith(stack("minecraft:stick", 2), 1.0f, sneaking = false, creative = false), "not two onto a full hand")
        assertEquals(StandUse.PutOne(usedUp = false), stand.clickedWith(stack("minecraft:iron_boots"), 0.2f, sneaking = false, creative = true))
        assertNull(stand.clickedWith(stack(ARMOR_STAND), 1f, sneaking = false, creative = false), "a stand doesn't go on a stand")

        assertEquals(StandUse.Posed, stand.clickedWith(null, 1f, sneaking = true, creative = false))
        assertEquals(1, stand.pose)
        repeat(12) { stand.clickedWith(null, 1f, sneaking = true, creative = false) }
        assertEquals(0, stand.pose, "thirteen poses go round")
    }

    @Test
    fun `two quick hits break a stand into its item and gear, and a slow second only wobbles it again`() {
        val stand = placed()
        stand.armour[3] = stack("minecraft:iron_boots")
        assertEquals(StandHit.WOBBLED, world.hitStand(stand, projectile = false, creative = false, now = 100, items, Random(1)))
        assertEquals(STAND_WOBBLE_TICKS, stand.hurt)
        assertEquals(StandHit.WOBBLED, world.hitStand(stand, projectile = false, creative = false, now = 110, items, Random(1)), "too late to break it")
        assertEquals(StandHit.BROKEN, world.hitStand(stand, projectile = false, creative = false, now = 114, items, Random(1)))
        assertTrue(world.stands.isEmpty())
        assertEquals(setOf(ARMOR_STAND, "minecraft:iron_boots"), world.items.map { it.stack.item.name }.toSet(), "the stand and its boots")
    }

    @Test
    fun `a creative player's hit breaks a stand leaving nothing, and a projectile's breaks it at once`() {
        world.hitStand(placed(), projectile = false, creative = true, now = 0, items)
        assertTrue(world.stands.isEmpty() && world.items.isEmpty())
        assertEquals(StandHit.BROKEN, world.hitStand(placed(), projectile = true, creative = false, now = 0, items))
        assertEquals(1, world.items.size)
    }

    @Test
    fun `a stand falls, and a redstone signal puts it in the pose one less`() {
        val stand = assertNotNull(world.addStand(floatArrayOf(2.5f, ground + 3f, 2.5f), 0f))
        repeat(30) { world.tickStands() }
        assertEquals(ground.toFloat(), stand.position[1], 1e-4f, "it fell to the ground")
        world[BlockPos(3, ground, 2)] = block("minecraft:redstone_block")
        world.tickStands()
        assertEquals(12, stand.pose, "a full signal: the last pose")
        stand.clickedWith(null, 1f, sneaking = true, creative = false)
        world.tickStands()
        assertEquals(0, stand.pose, "the same signal again leaves it be")
    }

    @Test
    fun `fire burns a stand up, throwing out what it wore`() {
        val stand = placed()
        stand.armour[1] = stack("minecraft:iron_chestplate")
        world[BlockPos(8, ground, 8)] = block("minecraft:fire")
        var ticks = 0
        while (world.stands.isNotEmpty() && ticks < 400) {
            world.tickStands(Random(1))
            ticks++
        }
        assertTrue(world.stands.isEmpty(), "it burnt up")
        assertTrue(stand.burning)
        assertEquals(listOf("minecraft:iron_chestplate"), world.items.map { it.stack.item.name }, "not its own item")
    }

    @Test
    fun `a blast takes stands apart, and a stand is saved and read back`() {
        val stand = placed()
        stand.mainhand = stack("minecraft:stick")
        stand.armour[0] = stack("minecraft:iron_helmet")
        stand.clickedWith(null, 1f, sneaking = true, creative = false)
        val saved = savedStand(stand, 77)
        world.removeStand(stand.id)
        assertTrue(world.restoreActor(saved, items))
        val back = world.stands.single()
        assertEquals(1, back.pose)
        assertEquals("minecraft:stick", back.mainhand?.item?.name)
        assertEquals("minecraft:iron_helmet", back.armour[0]?.item?.name)
        assertEquals(stand.yaw, back.yaw)

        world.blastStands(Vec3(8.5f, ground.toFloat(), 8.5f), 4f, Random(1))
        assertTrue(world.stands.isEmpty())
        assertEquals(2, world.items.size, "what it had on, not itself")
    }

    @Test
    fun `a dispenser puts armour on a stand in front whose slot for it is free`() {
        val stand = placed()
        val dispenserAt = BlockPos(7, ground, 8)
        assertTrue(world.dressStandFrom(dispenserAt, Face.EAST, stack("minecraft:iron_boots")))
        assertEquals("minecraft:iron_boots", stand.armour[3]?.item?.name)
        assertTrue(!world.dressStandFrom(dispenserAt, Face.EAST, stack("minecraft:golden_boots")), "the feet are taken")
        assertTrue(!world.dressStandFrom(dispenserAt, Face.EAST, stack("minecraft:stick")), "a stick isn't worn")
        assertTrue(!world.dressStandFrom(dispenserAt, Face.WEST, stack("minecraft:iron_helmet")), "nobody that way")
    }

    @Test
    fun `a dispenser dresses a player in front first, then a zombie, but not a cow`() {
        world.entities = data.entities
        val dispenserAt = BlockPos(7, ground, 8)
        val front = Vec3(8.5f, ground.toFloat(), 8.5f)
        val cow = world.spawnMob(MobKind.COW, front)
        val zombie = world.spawnMob(MobKind.ZOMBIE, front)
        val worn = arrayOfNulls<ItemStack>(4)
        world.armourTakers = listOf(ArmourTaker(99, front, { worn[it] == null }) { slot, piece -> worn[slot] = piece })

        assertTrue(world.dressStandFrom(dispenserAt, Face.EAST, stack("minecraft:iron_helmet")))
        assertEquals("minecraft:iron_helmet", worn[0]?.item?.name, "the player first")
        assertNull(zombie.worn[0])
        assertTrue(world.dressStandFrom(dispenserAt, Face.EAST, stack("minecraft:golden_helmet")))
        assertEquals("minecraft:golden_helmet", zombie.worn[0]?.item?.name, "then the zombie, the player's head taken")
        assertTrue(zombie.gearChanged)
        assertTrue(!world.dressStandFrom(dispenserAt, Face.EAST, stack("minecraft:chainmail_helmet")), "a cow wears no helmet")
        assertNull(cow.worn[0])
    }

    @Test
    fun `a stand presses a stone pressure plate, as a mob does on BDS`() {
        val plate = BlockPos(8, ground, 8)
        world[plate] = block("minecraft:stone_pressure_plate")
        world.addStand(floatArrayOf(8.5f, ground.toFloat(), 8.5f), 0f)
        world.pressPlates(emptyList())
        assertEquals(1, world.stateAt(plate)!!.properties["redstone_signal"], "pressed, as BDS shows a stone plate under a stand")
    }
}
