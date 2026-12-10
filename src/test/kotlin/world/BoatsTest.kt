package org.koremc.world

import org.koremc.entity.PLAYER_RIDER
import org.koremc.entity.Rider
import org.koremc.entity.Seen
import org.koremc.inventory.SlotStack
import org.koremc.registry.BlockState
import org.koremc.registry.ItemStacks
import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Boats and chest boats, as Basalt ports BDS's. */
class BoatsTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks

    // One layer of stone: its top is at y -63.
    private val ground = MIN_Y + 1

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf(block("minecraft:stone")))
        world.entities = data.entities
        world.loot = data.loot
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    /** A pool of still water [depth] deep, 6 by 6 from x and z 0, on the ground. */
    private fun pool(depth: Int) {
        val water = block("minecraft:water")
        for (x in 0..5) for (z in 0..5) for (y in 0 until depth) world[BlockPos(x, ground + y, z)] = water
    }

    private fun tick(times: Int, players: List<Seen> = emptyList()) = (1..times).flatMap { world.tickBoats(players, Random(it)) }

    @Test
    fun `an empty boat floats to the top of the water`() {
        pool(2)
        val boat = world.spawnBoat(0, false, Vec3(2.5f, ground + 5f, 2.5f), 0f)
        tick(200)
        val waterline = ground + 2f
        assertTrue(kotlin.math.abs(boat.position[1] - waterline) < 0.3f, "it settled at the surface, $waterline: ${boat.at}")
    }

    @Test
    fun `a boat with no water under it falls and lands on the ground`() {
        val boat = world.spawnBoat(0, false, Vec3(2.5f, ground + 5f, 2.5f), 0f)
        tick(1)
        assertEquals(ground + 5f, boat.position[1], "its first tick it stays where it was put")
        tick(200)
        assertTrue(boat.onGround)
        assertEquals(ground + BOAT_OFFSET, boat.position[1], 1e-3f, "its box rests on the ground")
    }

    @Test
    fun `boat items name each wood, and whether it has a chest`() {
        assertEquals("minecraft:oak_boat", boatItemName(0, false))
        assertEquals("minecraft:dark_oak_chest_boat", boatItemName(5, true))
        assertEquals("minecraft:bamboo_raft", boatItemName(RAFT_WOOD, false))
        assertEquals("minecraft:bamboo_chest_raft", boatItemName(RAFT_WOOD, true))
        assertEquals(8 to false, boatOfItem("minecraft:cherry_boat"))
        assertEquals(RAFT_WOOD to true, boatOfItem("minecraft:bamboo_chest_raft"))
        assertEquals(1 to true, boatOfItem("minecraft:spruce_chest_boat"))
        assertNull(boatOfItem("minecraft:stone"))
        // Every one is an item the game has.
        for (wood in 0..9) for (chest in listOf(false, true)) assertNotNull(items.of(boatItemName(wood, chest)), boatItemName(wood, chest))
    }

    @Test
    fun `a raft seats its riders higher than a boat, and a chest boat has one front seat and a chest`() {
        val boat = world.spawnBoat(0, false, Vec3(0f, 0f, 0f), 0f)
        val raft = world.spawnBoat(RAFT_WOOD, false, Vec3(0f, 0f, 0f), 0f)
        val chest = world.spawnBoat(0, true, Vec3(0f, 0f, 0f), 0f)
        assertEquals(-0.2f, boat.seats.rules.seats[0].position[1])
        assertEquals(0.1f, raft.seats.rules.seats[0].position[1])
        assertEquals(2, boat.seats.rules.seatCount)
        assertEquals(1, chest.seats.rules.seatCount)
        assertEquals(0.2f, chest.seats.rules.seats.single().position[0])
        assertEquals(CHEST_BOAT_SLOTS, chest.slots?.size)
        assertNull(boat.slots)
    }

    @Test
    fun `a boat goes only on the top of a block with air over it, at the point clicked, turned from the player, and not into another`() {
        val on = BlockPos(2, ground - 1, 2)
        assertNull(world.placeBoat(0, false, on, Face.NORTH, Vec3(0.5f, 0.5f, 0f), 30f), "not on a side")
        world[on.copy(y = on.y + 1)] = block("minecraft:stone")
        assertNull(world.placeBoat(0, false, on, Face.UP, Vec3(0.5f, 1f, 0.5f), 30f), "not under a block")
        world[on.copy(y = on.y + 1)] = block("minecraft:air")
        val boat = assertNotNull(world.placeBoat(0, false, on, Face.UP, Vec3(0.25f, 1f, 0.75f), 30f))
        assertEquals(Vec3(2.25f, ground + BOAT_OFFSET, 2.75f), boat.at)
        assertEquals(120f, boat.yaw)
        assertNull(world.placeBoat(0, false, on, Face.UP, Vec3(0.5f, 1f, 0.5f), 30f), "another boat's in the way")
    }

    @Test
    fun `a mob touching a boat no one steers gets in, and out where the game lands it`() {
        pool(1)
        val boat = world.spawnBoat(0, false, Vec3(2.5f, ground + 1f, 2.5f), 0f)
        tick(1)
        val cow = world.spawnMob(MobKind.COW, Vec3(2.5f, ground + 1f, 3.2f))
        val news = tick(1)
        assertEquals(listOf("mount"), news.map { it.sound })
        assertEquals(boat.id, cow.vehicleId)
        assertTrue(boat.seats.has(cow.id))
        tick(3)
        assertEquals(boat.position[0], cow.position.x, 1e-3f, "it sits in the middle seat")

        assertNotNull(world.leaveBoat(boat, cow.id))
        assertNull(cow.vehicleId)
        tick(1)
        assertTrue(!boat.seats.has(cow.id), "it isn't taken straight back on")
    }

    @Test
    fun `a player getting out of a boat in shallow water stands on top of it, but on land beside it, as BDS lands them`() {
        pool(1)
        val boat = world.spawnBoat(0, false, Vec3(2.5f, ground + 1f, 2.5f), 0f)
        tick(40)
        assertTrue(boat.seats.add(Rider(99, PLAYER_RIDER, player = true)))
        val exit = assertNotNull(world.leaveBoat(boat, 99))
        assertEquals(boat.position[0], exit[0], 1e-4f)
        assertEquals(boat.position[2], exit[2], 1e-4f)
        assertEquals(boat.top + 1.62f + 0.001f, exit[1], 1e-4f, "on top of the boat, not on the bed of the pool")

        val onLand = world.spawnBoat(0, false, Vec3(10.5f, ground + BOAT_OFFSET, 10.5f), 0f)
        tick(2)
        assertTrue(onLand.seats.add(Rider(98, PLAYER_RIDER, player = true)))
        val beside = assertNotNull(world.leaveBoat(onLand, 98))
        assertEquals(ground + 1.62f + 0.001f, beside[1], 1e-4f, "on the ground")
        assertTrue(kotlin.math.abs(beside[2] - onLand.position[2]) >= 0.99f, "beside it: ${beside.toList()}")
    }

    @Test
    fun `a broken chest boat spills its items and leaves itself, while entity drops are on`() {
        val boat = world.spawnBoat(2, true, Vec3(2.5f, ground + BOAT_OFFSET, 2.5f), 0f)
        boat.slots!![4] = SlotStack(items.of("minecraft:emerald", 5)!!, 1)
        world.breakBoat(boat, drops = true, items)
        assertNull(world.boatWith(boat.id))
        assertEquals(setOf("minecraft:emerald", "minecraft:birch_chest_boat"), world.items.map { it.stack.item.name }.toSet())

        world.rules.set("doEntityDrops", false)
        val another = world.spawnBoat(0, false, Vec3(2.5f, ground + BOAT_OFFSET, 2.5f), 0f)
        world.breakBoat(another, drops = true, items)
        assertEquals(2, world.items.size, "no boat this time")
    }

    @Test
    fun `a hit shakes a boat, and enough of them break it, its integrity coming back a point a tick`() {
        val boat = world.spawnBoat(0, false, Vec3(2.5f, ground + BOAT_OFFSET, 2.5f), 0f)
        assertEquals(false, boat.hurt(1f))
        assertEquals(30, boat.integrity)
        assertEquals(10, boat.hurtTime)
        tick(1)
        assertEquals(31, boat.integrity)
        assertEquals(9, boat.hurtTime)
        assertEquals(true, boat.hurt(4f))
    }

    @Test
    fun `a boat saves with its wood, name and chest, and comes back`() {
        val boat = world.spawnBoat(2, true, Vec3(1.5f, ground + BOAT_OFFSET, 3.5f), 90f)
        boat.nameTag = "Nelly"
        boat.slots!![4] = SlotStack(items.of("minecraft:emerald", 5)!!, 1)
        val saved = world.savedActors()
        val loaded = FlatWorld(data.blocks, listOf(block("minecraft:stone")))
        saved.values.flatten().forEach { assertTrue(loaded.restoreActor(it, items)) }
        val back = loaded.boats.single()
        assertEquals(2, back.wood)
        assertTrue(back.chest)
        assertEquals("Nelly", back.nameTag)
        assertEquals(90f, back.yaw)
        assertEquals(boat.at, back.at)
        assertEquals(5, back.slots!![4]?.stack?.count)
    }
}
