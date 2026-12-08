package org.koremc.world

import org.koremc.registry.ItemStack
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Things moving against the game's own block shapes and friction. */
class PhysicsTest {
    private val floor = MIN_Y + 1f

    private fun world(): FlatWorld {
        assumeGameData()
        val data = vanillaData
        return FlatWorld(data.blocks, listOf(data.blocks.defaultOf("minecraft:stone")!!), traits = data.traits)
    }

    private fun FlatWorld.drop(x: Float, y: Float, velocity: Vec3 = Vec3(0f, 0f, 0f)) =
        spawnItem(ItemStack(vanillaData.items.first { it.name == "minecraft:dirt" }), Vec3(x, y, 0.5f), velocity, pickupDelay = 0)

    @Test
    fun `items land on a fence's top, half a block above the block`() {
        val world = world()
        world[BlockPos(0, MIN_Y + 1, 0)] = world.blocks.defaultOf("minecraft:oak_fence")!!
        val item = world.drop(0.5f, floor + 3)
        repeat(60) { world.tickItems() }
        assertEquals(floor + 1.5f, item.position.y, 0.001f)
    }

    @Test
    fun `items slide further on ice than on stone`() {
        val world = world()
        val ice = world.blocks.defaultOf("minecraft:ice")!!
        for (x in 10..40) world[BlockPos(x, MIN_Y, 0)] = ice
        val onStone = world.drop(-30.5f, floor, Vec3(0.4f, 0f, 0f))
        val onIce = world.drop(10.5f, floor, Vec3(0.4f, 0f, 0f))
        repeat(100) { world.tickItems() }
        val stoneSlide = onStone.position.x + 30.5f
        val iceSlide = onIce.position.x - 10.5f
        assertTrue(iceSlide > stoneSlide * 3, "slid $iceSlide on ice, $stoneSlide on stone")
    }

    @Test
    fun `items rest in a hopper's bowl and on a cauldron's floor`() {
        val world = world()
        world[BlockPos(0, MIN_Y + 1, 0)] = world.blocks.defaultOf("minecraft:hopper")!!
        world[BlockPos(4, MIN_Y + 1, 0)] = world.blocks.defaultOf("minecraft:cauldron")!!
        val inHopper = world.drop(0.5f, floor + 3)
        val inCauldron = world.drop(4.5f, floor + 3)
        repeat(60) { world.tickItems() }
        assertEquals(floor + 0.6875f, inHopper.position.y, 0.001f)
        assertEquals(floor + 0.3125f, inCauldron.position.y, 0.001f)
    }

    @Test
    fun `blocks new to the data borrow the shape of their kind, and doors keep Kore's`() {
        val world = world()
        val stairs = world.blocks.states.first { it.name.endsWith("calcite_stairs") }
        val stoneStairs = checkNotNull(world.blocks.find("minecraft:stone_stairs", stairs.properties)) { "${stairs.properties} vs ${world.blocks.defaultOf("minecraft:stone_stairs")?.properties}" }
        assertEquals(world.collisionOf(stoneStairs), world.collisionOf(stairs))
        assertTrue(world.collisionOf(stairs).size > 1)

        val door = world.blocks.defaultOf("minecraft:wooden_door")!!
        assertEquals(door.solidHeights()?.let { 1 } ?: 0, world.collisionOf(door).size)
        assertTrue(world.collisionOf(world.blocks.defaultOf("minecraft:trapdoor")!!).isNotEmpty())
    }
}
