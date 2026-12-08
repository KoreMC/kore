package org.koremc.registry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** How many of each item stack together, for items newer than the data that says so too. */
class StackSizesTest {
    private val known = mapOf(
        "minecraft:oak_boat" to 1, "minecraft:birch_boat" to 1, "minecraft:oak_sign" to 16, "minecraft:oak_hanging_sign" to 16,
        "minecraft:music_disc_cat" to 1, "minecraft:music_disc_13" to 1, "minecraft:bed" to 1, "minecraft:oak_stairs" to 64,
        "minecraft:white_wool" to 64, "minecraft:white_bed" to 1,
        // More double slabs, which stack to one, than slabs, but one kind of them.
        "minecraft:oak_slab" to 64, "minecraft:stone_slab" to 64, "minecraft:oak_double_slab" to 1, "minecraft:stone_double_slab" to 1,
        "minecraft:brick_double_slab" to 1,
    )

    @Test
    fun `a new item stacks as those named like it, sharing its end first`() {
        assertEquals(1, stackSizeByName("minecraft:poplar_boat", known))
        assertEquals(16, stackSizeByName("minecraft:poplar_hanging_sign", known))
        assertEquals(16, stackSizeByName("minecraft:poplar_standing_sign", known))
        assertEquals(1, stackSizeByName("minecraft:straw_bed", known))
        assertEquals(64, stackSizeByName("minecraft:white_wool_stairs", known), "stairs, not the white bed")
        assertEquals(1, stackSizeByName("minecraft:music_disc_flurry", known), "the other discs, by the start")
        assertNull(stackSizeByName("minecraft:portfolio", known))
        assertEquals(64, stackSizeByName("minecraft:white_wool_slab", known), "double slabs are one kind")
        assertEquals(1, stackSizeByName("minecraft:white_wool_double_slab", known))
    }

    @Test
    fun `music discs, Flurry too, don't stack, nor do new boats, and new signs, straw beds and cushions stack to 16`() {
        assumeGameData()
        val items = vanillaData.items.associateBy { it.name }
        val discs = items.values.filter { it.name.startsWith("minecraft:music_disc_") }
        assertEquals(emptyList(), discs.filter { it.maxStackSize != 1 }.map { "${it.name} ${it.maxStackSize}" })
        for (name in listOf("poplar_boat", "poplar_chest_boat", "bed")) assertEquals(1, items.getValue("minecraft:$name").maxStackSize, name)
        // A straw bed and cushions stack to 16 in the game, unlike the beds named like them, which the name alone would follow.
        for (name in listOf("poplar_sign", "poplar_hanging_sign", "straw_bed", "white_cushion", "light_blue_cushion")) {
            assertEquals(16, items.getValue("minecraft:$name").maxStackSize, name)
        }
        for (name in listOf("poplar_door", "white_wool_stairs", "white_wool_slab", "poplar_slab", "calcite_slab", "snow_bricks", "calcite_wall")) assertEquals(64, items.getValue("minecraft:$name").maxStackSize, name)
    }
}
