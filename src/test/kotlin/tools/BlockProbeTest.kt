package org.koremc.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.cloudburstmc.nbt.NbtMap
import org.koremc.registry.BlockState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BlockProbeTest {
    private fun block(name: String) = BlockState("minecraft:$name", NbtMap.EMPTY, version = 1)

    private fun check(name: String, skyThrough: Int, dampening: Int) =
        Check(block(name), Probe("#00000000", 0, skyThrough, "BLOCKING", false), Json.parseToJsonElement("""{"lightDampening": $dampening}""").jsonObject)

    private fun probe(skyThrough: Int, liquid: String = "BLOCKING") = Probe("#d1b1a1ff", 0, skyThrough, liquid, false)

    @Test
    fun `none or all of the light is read as it is`() {
        assertEquals(15, lightDampening(block("snow_bricks"), probe(skyThrough = 0), emptyList()))
        assertEquals(0, lightDampening(block("calcite_wall"), probe(skyThrough = 15), emptyList()))
    }

    @Test
    fun `light between none and all takes what AllayMC says of blocks of the same kind that let as much through`() {
        val checks = listOf(check("tuff_slab", 13, 0), check("stone_slab", 13, 0), check("oak_leaves", 13, 1), check("ice", 13, 3), check("ice", 13, 3))

        assertEquals(0, lightDampening(block("calcite_slab"), probe(skyThrough = 13), checks))
        assertEquals(3, lightDampening(block("brittle_ice"), probe(skyThrough = 13), checks))
        assertNull(lightDampening(block("calcite_slab"), probe(skyThrough = 12), checks), "no slab let as little through")
        assertNull(lightDampening(block("brittle_ice"), probe(skyThrough = 13), checks + check("blue_ice", 13, 15)), "ice disagrees")
    }

    @Test
    fun `the probe can't say a block water passes by, as the server says of flowers water breaks`() {
        assertNull(settle(block("calcite"), probe(skyThrough = 0, liquid = "NOREACTION"), emptyList()))
        assertEquals("BROKEN", settle(block("calcite"), probe(skyThrough = 0, liquid = "BROKEN"), emptyList())?.liquid)
    }

    @Test
    fun `the probe's states list bytes as true or false, and the states it found as AllayMC lists them`() {
        val stairs = BlockState("minecraft:calcite_stairs", NbtMap.builder().putByte("upside_down_bit", 1).putInt("weirdo_direction", 2).putString("x", "y").build(), version = 1)

        assertEquals("""export const states = [["minecraft:calcite_stairs",{"upside_down_bit":true,"weirdo_direction":2,"x":"y"}]];""" + "\n", statesScript(listOf(stairs)))
        assertEquals(
            "[\n  {\"blockStateHash\":${stairs.networkId.toUInt()},\"name\":\"minecraft:calcite_stairs\",\"mapColor\":\"#d1b1a1ff\",\"tintMethod\":\"None\"," +
                "\"lightDampening\":0,\"lightEmission\":0,\"liquidReactionOnTouch\":\"BLOCKING\",\"canContainLiquidSource\":true}\n]\n",
            writeProbed(listOf(stairs to Settled("#d1b1a1ff", 0, 0, "BLOCKING", holdsWater = true))),
        )
    }
}
