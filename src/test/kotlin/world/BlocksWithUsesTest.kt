package org.koremc.world

import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.koremc.registry.AIR
import org.koremc.registry.BlockState
import org.koremc.registry.ItemStacks
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Decorated pots, chiseled bookshelves, respawn anchors, suspicious blocks and vaults, in a world of the game's own blocks. */
class BlocksWithUsesTest {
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

    private fun item(name: String) = items.of("minecraft:$name")!!

    @Test
    fun `a decorated pot takes one at a time of the same item, wobbling, refuses anything else, and spills when it breaks`() {
        world[at] = block(DECORATED_POT)
        world.setBlockEntity(at, decoratedPotData(item("decorated_pot").copy(nbt = NbtMap.builder().putList("sherds", NbtType.STRING, listOf("minecraft:angler_pottery_sherd", "", "", "")).build())))

        val first = world.useDecoratedPot(at, item("apple"))
        assertEquals(HeldAfter.USED_UP, first.held)
        assertEquals("block.decorated_pot.insert", first.sound?.sound)
        assertEquals(listOf(2040), first.events.map { it.event })
        assertEquals(2.toByte(), world.blockEntityAt(at)!!.getByte("animation"), "clients see it wobble")
        assertEquals(0.toByte(), world.savedBlockEntity(at)!!.getByte("animation"), "but it's saved still")
        world.useDecoratedPot(at, item("apple"))
        assertEquals(2, world.potItems[at]?.count)

        val refused = world.useDecoratedPot(at, item("bread"))
        assertEquals(HeldAfter.KEPT, refused.held)
        assertEquals("block.decorated_pot.insert_fail", refused.sound?.sound)
        assertEquals(1.toByte(), world.blockEntityAt(at)!!.getByte("animation"))
        assertEquals(1 + (2f / 64 * 14).toInt(), world.fullness(at))

        val saved = world.savedBlockEntity(at)!!
        world.potItems.clear()
        world.restoreBlockEntity(saved, items)
        assertEquals(2, world.potItems[at]?.count, "what it holds is saved")

        val broken = HashMap<BlockPos, BrokenBlock>()
        world.breakAt(at, world.stateAt(at)!!, broken)
        assertEquals(listOf("minecraft:apple" to 2), broken.getValue(at).contents.filterNotNull().map { it.item.name to it.count })
    }

    @Test
    fun `a decorated pot broken by a tool shatters into its sherds and bricks, and by hand drops whole with its sherds`() {
        val drops = Drops(data.items, data.creative, data.blocks)
        val sherds = listOf("minecraft:angler_pottery_sherd", "", "minecraft:skull_pottery_sherd", "")
        val kept = decoratedPotData(item("decorated_pot").copy(nbt = NbtMap.builder().putList("sherds", NbtType.STRING, sherds).build()))
        val pot = block(DECORATED_POT)

        assertEquals(
            listOf("minecraft:angler_pottery_sherd", "minecraft:brick", "minecraft:skull_pottery_sherd", "minecraft:brick"),
            drops.of(pot, kept, tool = item("iron_pickaxe")).map { it.item.name },
        )
        val whole = drops.of(pot, kept).single()
        assertEquals("minecraft:decorated_pot", whole.item.name)
        assertEquals(sherds, whole.nbt.getList("sherds", NbtType.STRING))
        assertEquals(4, drops.of(pot, kept, shattered = true).size, "a projectile shatters it")
        assertEquals(NbtMap.EMPTY, drops.of(pot, decoratedPotData(null)).single().nbt, "a plain pot stacks with others")
    }

    @Test
    fun `a chiseled bookshelf takes a book into the slot clicked on its front, gives it back, and shows and saves what it holds`() {
        // Facing north, its front is its north face, whose left as you look at it is east.
        world[at] = block(CHISELED_BOOKSHELF, DIRECTION to 2)
        world.setBlockEntity(at, bookshelfData())
        val books = data.recipes.tagged(BOOKSHELF_BOOKS)
        fun use(face: Face, click: Vec3, held: String?) = world.useBookshelf(at, world.stateAt(at)!!, face, click, held?.let(::item), books)

        assertNull(use(Face.SOUTH, Vec3(0.5f, 0.5f, 1f), "book"), "only the front takes clicks")
        assertEquals(0, use(Face.NORTH, Vec3(0.9f, 0.8f, 0f), "stone")?.changed?.size, "it takes only books")

        val put = assertNotNull(use(Face.NORTH, Vec3(0.9f, 0.8f, 0f), "book"))
        assertEquals(HeldAfter.USED_UP, put.held)
        assertEquals("block.chiseled_bookshelf.insert", put.sound?.sound)
        assertEquals(1, world.stateAt(at)?.properties?.get("books_stored"), "the top left slot, as you look at it")
        assertEquals(1, world.fullness(at))
        use(Face.NORTH, Vec3(0.1f, 0.2f, 0f), "enchanted_book")
        assertEquals(1 or (1 shl 5), world.stateAt(at)?.properties?.get("books_stored"))
        assertEquals(6, world.fullness(at), "a comparator reads the slot last used")

        val saved = world.savedBlockEntity(at)!!
        assertEquals(BOOKSHELF_SLOTS, saved.getList("Items", NbtType.COMPOUND).size, "all six slots, in order")
        world.forget(at)
        world.restoreBlockEntity(saved, items)
        assertEquals("minecraft:enchanted_book", world.bookshelfAt(at)[5]?.stack?.item?.name)

        val taken = assertNotNull(use(Face.NORTH, Vec3(0.1f, 0.2f, 0f), null))
        assertEquals("minecraft:enchanted_book", taken.given?.item?.name)
        assertEquals("block.chiseled_bookshelf.pickup.enchanted", taken.sound?.sound)
        assertEquals(1, world.stateAt(at)?.properties?.get("books_stored"))

        val broken = HashMap<BlockPos, BrokenBlock>()
        world.breakAt(at, world.stateAt(at)!!, broken)
        assertEquals(listOf("minecraft:book"), broken.getValue(at).contents.filterNotNull().map { it.item.name })
    }

    @Test
    fun `glowstone charges a respawn anchor up to four, and a charged one goes off in the Overworld, calmed by water around it`() {
        world[at] = block(RESPAWN_ANCHOR)
        fun use(held: String?, explodes: Boolean = true) = world.useAnchor(at, world.stateAt(at)!!, held?.let(::item), explodes)

        assertNull(use("stone"), "an empty anchor leaves the click to the item")
        repeat(MAX_ANCHOR_CHARGE) {
            val charged = assertIs<AnchorUse.Charged>(use("glowstone"))
            assertEquals(HeldAfter.USED_UP, charged.used.held)
            assertEquals("respawn_anchor.charge", charged.used.sound?.sound)
        }
        assertEquals(MAX_ANCHOR_CHARGE, world.stateAt(at)?.properties?.get(ANCHOR_CHARGE))
        assertEquals(15, world.fullness(at))
        assertEquals(0, assertIs<AnchorUse.Exploded>(use("glowstone", explodes = true)).changed.size - 1, "full, glowstone sets it off too")

        world[at] = block(RESPAWN_ANCHOR, ANCHOR_CHARGE to 1)
        assertEquals(0, assertIs<AnchorUse.Charged>(use(null, explodes = false)).used.changed.size, "with respawnBlocksExplode off, nothing happens")
        val blast = assertIs<AnchorUse.Exploded>(use(null)).blast
        assertEquals(AIR, world.stateAt(at)?.name)
        assertEquals(ANCHOR_BLAST, blast.power)
        assertTrue(blast.fire && blast.breaks && blast.byBlock)

        world[at] = block(RESPAWN_ANCHOR, ANCHOR_CHARGE to 1)
        world.setLiquid(at.side(Face.EAST), world.liquidState(Liquid.WATER, 0))
        world.setLiquid(at.side(Face.WEST), world.liquidState(Liquid.WATER, 0))
        assertTrue(!assertIs<AnchorUse.Exploded>(use(null)).blast.breaks, "water on two sides keeps the blocks")
    }

    @Test
    fun `in the Nether a charged anchor sets the spawn, and respawning at it takes a charge, where the player stood or beside it`() {
        world[at] = block(RESPAWN_ANCHOR, ANCHOR_CHARGE to 2)
        fun charge() = world.stateAt(at)?.properties?.get(ANCHOR_CHARGE)

        assertEquals(AnchorUse.SetsSpawn, world.useAnchor(at, world.stateAt(at)!!, null, explodes = true, setsSpawn = true))
        assertEquals(2, charge(), "nothing goes off")
        assertIs<AnchorUse.Charged>(world.useAnchor(at, world.stateAt(at)!!, item("glowstone"), explodes = true, setsSpawn = true), "glowstone still charges it")
        world[at] = block(RESPAWN_ANCHOR, ANCHOR_CHARGE to 2)

        val stand = BlockPos(1, MIN_Y + 3, 0)
        val found = assertIs<AnchorRespawn.At>(world.anchorRespawn(at, stand))
        assertEquals(Vec3(1.5f, (MIN_Y + 3).toFloat(), 0.5f), found.feet)
        assertEquals(1, charge())
        assertEquals("respawn_anchor.deplete", found.changes.sounds.single().sound)

        // Where they stood filled in, the place search finds the first spot around it to stand.
        world[stand] = block("minecraft:stone")
        val beside = assertIs<AnchorRespawn.At>(world.anchorRespawn(at, stand))
        assertEquals(Vec3(0.5f, (MIN_Y + 3).toFloat(), -0.5f), beside.feet)
        assertEquals(0, charge())

        assertEquals(AnchorRespawn.Blocked, world.anchorRespawn(at, stand), "out of charges")
        world[at] = block(AIR)
        assertEquals(AnchorRespawn.Gone, world.anchorRespawn(at, stand))
    }

    @Test
    fun `a brush strokes suspicious sand clean in ten strokes, half a second apart, giving up what a structure buried in it`() {
        world.loot = data.loot
        world[at] = block("minecraft:suspicious_sand")
        world.setBlockEntity(at, NbtMap.builder().putString("id", "BrushableBlock").putString("LootTable", "loot_tables/entities/desert_well_brushable_block.json").build())
        fun stroke() = world.brush(at, world.stateAt(at)!!, Face.UP, items, data.enchantments, kotlin.random.Random(1))
        fun wait(ticks: Int) = repeat(ticks) { world.tickBlocks(kotlin.random.Random(1)) }

        assertNotNull(stroke())
        assertNull(stroke(), "too soon")
        assertEquals(1, world.stateAt(at)?.properties?.get("brushed_progress"))
        repeat(8) {
            wait(11)
            assertEquals(HeldAfter.KEPT, assertNotNull(stroke()).held)
        }
        assertEquals(3, world.stateAt(at)?.properties?.get("brushed_progress"))
        wait(11)
        val clean = assertNotNull(stroke())
        assertEquals(HeldAfter.WORN, clean.held)
        assertEquals("brush_completed", clean.sound?.sound)
        assertEquals("minecraft:sand", world.stateAt(at)?.name)
        assertNull(world.blockEntityAt(at))
        val found = world.items.single()
        assertEquals(at.side(Face.UP).centre, found.position, "out on the side brushed")
    }

    @Test
    fun `suspicious gravel left alone fades back once it isn't busy`() {
        world[at] = block("minecraft:suspicious_gravel")
        fun stroke() = world.brush(at, world.stateAt(at)!!, Face.NORTH, items, data.enchantments)
        fun wait(ticks: Int) = repeat(ticks) { world.tickBlocks(kotlin.random.Random(1)) }
        repeat(3) {
            assertNotNull(stroke())
            wait(11)
        }
        assertEquals(2, world.stateAt(at)?.properties?.get("brushed_progress"))
        wait(15)
        assertEquals(2, world.stateAt(at)?.properties?.get("brushed_progress"), "still busy from the last stroke")
        wait(100)
        assertEquals(0, world.stateAt(at)?.properties?.get("brushed_progress"))
        assertEquals(0, world.blockEntityAt(at)?.getInt("brush_count"))
        assertEquals("minecraft:suspicious_gravel", world.stateAt(at)?.name)
    }

    @Test
    fun `a vault turns on for a player near, takes a trial key once a player, and puts out its reward one a second`() {
        world.loot = data.loot
        world[at] = block(VAULT)
        val random = kotlin.random.Random(2)
        val player = VaultPlayer(77, 7, at.centre.let { Vec3(it.x, it.y + 1, it.z + 2) })
        fun state() = world.stateAt(at)?.properties?.get("vault_state")
        fun tick(players: List<VaultPlayer>): VaultsDid {
            world.gameTime++
            return VaultsDid().also { world.tickVaults(players, items, data.enchantments, random, it) }
        }
        fun use(held: String): ItemUsedOn? =
            world.useVault(at, world.stateAt(at)!!, item(held), player, listOf(player), items, data.enchantments, random, VaultsDid())

        repeat(20) { tick(emptyList()) }
        assertEquals("inactive", state(), "nobody near")
        assertEquals(0, assertNotNull(use("trial_key")).changed.size, "an inactive vault takes nothing")
        assertEquals(HeldAfter.KEPT, use("trial_key")?.held)
        val on = (1..20).map { tick(listOf(player)) }
        assertEquals("active", state())
        assertTrue(on.any { did -> did.events.any { it.event == 9811 } })
        assertNotNull(world.vaults[at]?.display, "it shows a reward")
        assertEquals(listOf(7L), world.vaults[at]?.clientData()?.getList("connected_players", NbtType.LONG, emptyList<Long>()))

        val stone = VaultsDid()
        assertEquals(HeldAfter.KEPT, world.useVault(at, world.stateAt(at)!!, item("stone"), player, listOf(player), items, data.enchantments, random, stone)?.held)
        assertEquals("vault.insert_item_fail", stone.sounds.single().sound)
        assertEquals(HeldAfter.USED_UP, use("trial_key")?.held)
        assertEquals("unlocking", state())
        assertEquals(HeldAfter.KEPT, use("trial_key")?.held, "once a player")
        val reward = world.vaults[at]!!.totalEjections.toInt()
        assertTrue(reward > 0)

        var ticks = 0
        while (state() != "inactive" && ticks++ < 2000) tick(listOf(player))
        assertEquals("inactive", state(), "the player it rewarded doesn't keep it on")
        assertEquals(reward, world.items.size)
        assertEquals(listOf(77L), world.blockEntityAt(at)?.getCompound("data")?.getList("rewarded_players", NbtType.LONG, emptyList<Long>()))

        val saved = assertNotNull(world.savedBlockEntity(at))
        world.vaults.clear()
        world.restoreBlockEntity(saved, items)
        assertEquals<List<Long>?>(listOf(77L), world.vaults[at]?.rewarded?.toList(), "kept over a save")
        assertEquals("minecraft:trial_key", world.vaults[at]?.keyItem)
    }
}
