package org.koremc.entity

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A source of chance that always rolls [roll]. */
class FixedRandom(private val roll: Float) : Random() {
    override fun nextBits(bitCount: Int) = 0
    override fun nextFloat() = roll
}

/** Molang as the game's entity and block files write it, as Basalt reads it. */
class MolangTest {
    private class Mob(var byPlayer: Boolean) : MolangContext {
        override val random = FixedRandom(0.5f)

        override fun query(name: String) = when (name) {
            "query.last_hit_by_player" -> if (byPlayer) 1f else 0f
            "query.equipment_count" -> 2f
            else -> 0f
        }
    }

    private class Block(var lit: Boolean) : MolangContext {
        override val random = FixedRandom(0f)
        val kept = HashMap<String, MolangValue>()

        override fun query(name: String, args: List<MolangValue>): MolangValue {
            val state = (args.singleOrNull() as? MolangValue.Text)?.text
            return when {
                name == "query.block_state" && state == "probe:lit" -> MolangValue.Number(if (lit) 1f else 0f)
                name == "query.block_state" && state == "color" -> MolangValue.Text("red")
                else -> MolangValue.ZERO
            }
        }

        override fun variable(name: String) = kept[name]

        override fun setVariable(name: String, value: MolangValue) {
            kept[name] = value
        }

        override fun context(name: String) = if (name == "power") MolangValue.Number(7f) else null
    }

    private fun number(source: String, context: MolangContext) = Molang.parse(source)!!.number(context)

    @Test
    fun `the game's experience and chances work out`() {
        val mob = Mob(byPlayer = true)
        assertEquals(2f, number("query.last_hit_by_player ? Math.Random(1,3) : 0", mob))
        val skeleton = "query.last_hit_by_player ? 5 + (query.equipment_count * Math.Random(1,3)) : 0"
        assertEquals(9f, number(skeleton, mob))
        mob.byPlayer = false
        assertEquals(0f, number(skeleton, mob))
        assertEquals(0.001f, number("query.is_baby ? 0.02 : 0.001", mob))
        assertEquals(1f, number("!(1 > 2) && 3 >= 3", mob))
        assertEquals(MolangValue.Text("warm"), Molang.parse("'warm'")!!.eval(mob))
        assertEquals(1f, number("math.random_integer(1, 5)", mob), "the lowest, as chance gives nothing more")
        assertEquals(3f, number("math.round(2.5)", mob), "halves round away from 0")
        assertNull(Molang.parse("1 +"))
        assertNull(Molang.parse("nonsense.word"))
    }

    @Test
    fun `queries take arguments and statements keep variables`() {
        val block = Block(lit = true)
        assertEquals(1f, number("q.block_state('probe:lit') && q.block_state('color') == 'red'", block))
        block.lit = false
        assertEquals(0f, number("q.block_state('probe:lit')", block))
        assertEquals(13f, number("t.a = 2; v.b = t.a * 3; return v.b + c.power;", block))
        assertEquals(MolangValue.Number(6f), block.variable("b"))
        assertEquals(6f, number("v.b", block))
        assertEquals(4f, number("v.missing ?? 4", block))
        assertEquals(6f, number("v.b ?? 4", block))
        assertEquals(0f, number("t.x = 1;", block), "with no return it's 0")
        assertEquals(1f, number("v.b == 6 ? 1 : 2", block))
    }
}
