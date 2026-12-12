package org.koremc.world

import org.koremc.registry.BlockState
import org.koremc.registry.ItemStacks
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Campfires cooking, in a world of the game's own blocks and recipes. */
class CampfiresTest {
    private val data get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks

    private val at = BlockPos(0, MIN_Y + 3, 0)

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf("minecraft:stone", "minecraft:dirt", "minecraft:grass_block").map(::block), traits = data.traits)
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    private fun block(name: String, vararg properties: Pair<String, Any>): BlockState {
        val default = data.blocks.defaultOf(name) ?: error("no block $name")
        return if (properties.isEmpty()) default else data.blocks.stateOf(name, default.properties + properties)
    }

    private fun use(name: String) = world.useCampfire(at, world.stateAt(at)!!, items.of("minecraft:$name"), data.recipes)

    private fun cook(ticks: Int) = repeat(ticks) { world.cookOnCampfires(data.recipes, mutableListOf(), Random(1)) }

    private fun shown() = Cooking.of(world.blockEntityAt(at)!!, items)

    private val lit get() = world.stateAt(at)?.properties?.get(CAMPFIRE_OUT) == bit(false)

    @Test
    fun `a campfire cooks four things at once for half a minute, each dropping off cooked, and a shovel puts it out`() {
        world[at] = block("minecraft:campfire", CAMPFIRE_OUT to bit(false))
        world.setBlockEntity(at, Cooking().data())
        assertNull(use("stone"), "nothing cooks stone")
        repeat(CAMPFIRE_SPOTS) {
            val used = assertNotNull(use("beef"))
            assertEquals(HeldAfter.USED_UP, used.held)
            assertEquals(listOf(1040), used.events.map { it.event })
        }
        assertNull(use("beef"), "four at a time")
        assertTrue(shown().food.all { it?.item?.name == "minecraft:beef" }, "clients see the food")

        cook(CAMPFIRE_COOK_TICKS - 1)
        assertTrue(world.items.isEmpty(), "not done yet")
        cook(1)
        assertEquals(List(CAMPFIRE_SPOTS) { "minecraft:cooked_beef" }, world.items.map { it.stack.item.name })
        assertTrue(shown().isEmpty)

        val shovel = assertNotNull(use("iron_shovel"))
        assertEquals(HeldAfter.WORN, shovel.held)
        assertTrue(!lit)
        assertNull(use("iron_shovel"), "it's out already")
        assertNotNull(use("salmon"))
        cook(CAMPFIRE_COOK_TICKS + 10)
        assertEquals(CAMPFIRE_SPOTS, world.items.size, "a campfire that's out cooks nothing")
    }

    @Test
    fun `a soul campfire cooks by its own recipes, its food survives saving, and breaking it throws the food off`() {
        world[at] = block("minecraft:soul_campfire", CAMPFIRE_OUT to bit(false))
        assertNotNull(use("potato"))
        cook(100)

        val saved = world.savedBlockEntity(at)!!
        assertEquals(100, saved.getInt("ItemTime1"))
        assertEquals("minecraft:potato", saved.getCompound("Item1").getString("Name"))
        world.campfires.clear()
        world.restoreBlockEntity(saved, items)
        cook(CAMPFIRE_COOK_TICKS - 100)
        assertEquals(listOf("minecraft:baked_potato"), world.items.map { it.stack.item.name }, "it went on from where it was")

        assertNotNull(use("chicken"))
        val broken = HashMap<BlockPos, BrokenBlock>()
        world.breakAt(at, world.stateAt(at)!!, broken)
        assertEquals(listOf("minecraft:chicken"), broken.getValue(at).contents.filterNotNull().map { it.item.name })
    }

    @Test
    fun `water in a campfire puts it out and throws its food off, and water above puts it out`() {
        world[at] = block("minecraft:campfire", CAMPFIRE_OUT to bit(false))
        assertNotNull(use("mutton"))
        world.setLiquid(at, world.liquidState(Liquid.WATER, 0, inside = true))
        world.tickBlocks(Random(1))
        assertTrue(!lit)
        assertEquals(listOf("minecraft:mutton"), world.items.map { it.stack.item.name })
        assertNull(use("mutton"), "nothing cooks in water")

        val dry = BlockPos(4, at.y, 0)
        world[dry] = block("minecraft:campfire", CAMPFIRE_OUT to bit(false))
        world.setLiquid(dry.side(Face.UP), world.liquidState(Liquid.WATER, 0))
        world.tickBlocks(Random(1))
        assertEquals(bit(true), world.stateAt(dry)?.properties?.get(CAMPFIRE_OUT))
    }
}
