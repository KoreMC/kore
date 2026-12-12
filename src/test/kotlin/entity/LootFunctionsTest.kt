package org.koremc.entity

import org.koremc.registry.ItemStacks
import org.koremc.registry.assumeGameData
import org.koremc.registry.enchantments
import org.koremc.registry.vanillaData
import org.koremc.world.stackOf
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The loot functions the game's chest, trial chamber and equipment tables use, rolled from tables written here and from the game's. */
class LootFunctionsTest {
    @BeforeTest
    fun setUp() = assumeGameData()

    private val items get() = ItemStacks(vanillaData.items, vanillaData.creative, vanillaData.blocks)

    private fun one(item: String, functions: String, seed: Int = 1) =
        LootTables.parse("""{"t":{"pools":[{"rolls":1,"entries":[{"type":"item","name":"$item","functions":$functions}]}]}}""")
            .roll("t", Death(), Random(seed)).single()

    @Test
    fun `a potion and a tipped arrow take the named potion, and an ominous bottle its amplifier`() {
        assertEquals(21, one("minecraft:potion", """[{"function":"set_potion","id":"healing"}]""").data)
        assertEquals(26, one("minecraft:arrow", """[{"function":"set_potion","id":"poison"}]""").data)
        val bottle = one("minecraft:ominous_bottle", """[{"function":"set_ominous_bottle_amplifier","amplifier":{"min":2,"max":4}}]""").data
        assertTrue(bottle in 2..4)
    }

    @Test
    fun `a book for trading gets one of its enchantments, enchant_randomly one the item takes, and armour its trim`() {
        val enchantments = vanillaData.enchantments
        val book = one("minecraft:book", """[{"function":"enchant_book_for_trading","enchantments":[{"name":"smite","min":1,"max":5}]}]""")
        val stack = items.stackOf(book, enchantments, Random(1))!!
        assertEquals("minecraft:enchanted_book", stack.item.name)
        assertEquals(enchantments.named("smite")!!.id, stack.enchantments.single().id)

        repeat(20) { seed ->
            val sword = items.stackOf(one("minecraft:diamond_sword", """[{"function":"enchant_randomly"}]""", seed), enchantments, Random(seed))!!
            val got = enchantments.all.first { it.id == sword.enchantments.single().id }
            assertTrue(got.goesOn(sword.item) && !got.treasure, got.name)
        }

        val helmet = items.stackOf(one("minecraft:iron_helmet", """[{"function":"set_armor_trim","material":"copper","pattern":"bolt"}]"""), enchantments, Random(1))!!
        assertEquals("bolt", helmet.nbt.getCompound("Trim").getString("Pattern"))
        assertEquals("copper", helmet.nbt.getCompound("Trim").getString("Material"))
    }

    @Test
    fun `the trial chambers' tables roll`() {
        val loot = vanillaData.loot
        val random = Random(3)
        assertEquals("minecraft:trial_key", loot.roll("loot_tables/spawners/trial_chamber/key.json", Death(), random).single().name)
        repeat(20) { assertTrue(loot.roll("loot_tables/chests/trial_chambers/reward.json", Death(), random).isNotEmpty()) }
        val gear = loot.roll("loot_tables/equipment/trial_chamber_melee.json", Death(), random)
        assertTrue(gear.any { it.name.endsWith("_sword") }, gear.toString())
    }
}
