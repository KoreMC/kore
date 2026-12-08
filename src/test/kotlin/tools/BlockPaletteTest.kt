package org.koremc.tools

import org.koremc.registry.assumeGameData
import org.koremc.registry.gameData
import org.koremc.registry.readBlockPalette
import org.koremc.registry.readNbt
import org.koremc.registry.vanillaData
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BlockPaletteTest {
    // The shape of Mojang's list, with a few of its blocks.
    private val mojang = """
        {
          "block_properties": [
            {"name": "age", "type": "int", "values": [{"value": 0}, {"value": 1}, {"value": 2}, {"value": 3}]},
            {"name": "lit", "type": "bool", "values": [{"value": false}, {"value": true}]},
            {"name": "minecraft:cardinal_direction", "type": "string", "values": [{"value": "south"}, {"value": "west"}, {"value": "north"}, {"value": "east"}]}
          ],
          "data_items": [
            {"name": "minecraft:stone", "properties": []},
            {"name": "minecraft:furnace", "properties": [{"name": "minecraft:cardinal_direction"}, {"name": "lit"}]},
            {"name": "minecraft:cocoa", "properties": [{"name": "age"}, {"name": "minecraft:cardinal_direction"}]}
          ]
        }
    """

    private fun build(overrides: String = "{}") = buildPalette(mojang, overrides, version = 7)

    @Test
    fun `every combination of a block's values is a state, the first values its default`() {
        val (states, warnings) = build()
        assertEquals(emptyList(), warnings)
        assertEquals(1 + 8 + 16, states.size)
        val furnace = states.filter { it.name == "minecraft:furnace" }
        assertEquals(mapOf<String, Any>("lit" to 0.toByte(), "minecraft:cardinal_direction" to "south"), furnace.first().properties, "bools as bytes, the first value of each")
        assertTrue(states.all { it.version == 7 })
    }

    @Test
    fun `the overrides narrow a block's values and add blocks Mojang leaves out`() {
        val (states, warnings) = build("""{"values": {"minecraft:cocoa": {"age": [0, 1, 2]}}, "blocks": {"minecraft:chalkboard": {"direction": [0, 1]}, "minecraft:reserved6": {}}}""")
        assertEquals(emptyList(), warnings)
        assertEquals(12, states.count { it.name == "minecraft:cocoa" })
        assertEquals(listOf<Map<String, Any>>(mapOf("direction" to 0), mapOf("direction" to 1)), states.filter { it.name == "minecraft:chalkboard" }.map { it.properties })
        assertEquals(1, states.count { it.name == "minecraft:reserved6" })
    }

    @Test
    fun `overrides that no longer fit Mojang's list are warned of`() {
        val (_, warnings) = build("""{"values": {"minecraft:brittle_ice": {"age": [0]}, "minecraft:cocoa": {"age": [9], "growth": [0]}}, "blocks": {"minecraft:stone": {}}}""")
        assertEquals(4, warnings.size, warnings.toString())
    }

    @Test
    fun `a written palette reads back as the same states`() {
        assumeGameData()
        val states = vanillaData.blocks.states
        val file = File.createTempFile("palette", ".nbt").apply { deleteOnExit() }
        writePalette(states, file)
        val read = readBlockPalette(readNbt(file.toPath())).states
        assertEquals(states.map { it.networkId }, read.map { it.networkId })
        assertTrue(comparePalettes(states, read, "a", "b").endsWith("They're the same.\n"))
    }

    @Test
    fun `the comparison names the states only one palette has`() {
        assumeGameData()
        val states = readBlockPalette(readNbt(gameData.resolve("block_palette.nbt"))).states
        val report = comparePalettes(states, states.filter { it.name != "minecraft:cocoa" }, "old", "new")
        assertTrue("Only in old:\n  minecraft:cocoa: 12 states, as {age=0, direction=0}" in report, report)
    }
}
