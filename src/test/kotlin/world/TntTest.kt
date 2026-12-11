package org.koremc.world

import org.koremc.inventory.SlotStack
import org.koremc.registry.BlockState
import org.koremc.registry.Fuel
import org.koremc.registry.ItemStacks
import org.koremc.registry.Recipes
import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.damage
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** TNT, as Basalt ports BDS's. */
class TntTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks

    // One layer of stone: its top is at y -63.
    private val ground = MIN_Y + 1

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf(block("minecraft:stone")))
        items = ItemStacks(data.items, data.creative, data.blocks)
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    private val tntAt = BlockPos(3, MIN_Y + 1, 3)

    @Test
    fun `lit TNT hops, lands, and goes off at the end of its fuse, as BDS's does`() {
        world[tntAt] = block(TNT)
        val lit = assertNotNull(world.primeTnt(tntAt, Random(1)))
        assertEquals(AIR_NAME, world.stateAt(tntAt)!!.name, "the block gives way to it")
        assertEquals(listOf(Vec3(3.5f, ground.toFloat(), 3.5f)), world.fuseHisses, "its fuse hisses")
        assertEquals(0.2f, lit.velocity[1], "it hops")
        val blasts = (1..TNT_FUSE).flatMap { world.tickTnt() }
        assertTrue(blasts.isEmpty(), "not before its fuse runs out")
        assertTrue(lit.onGround)
        assertEquals(ground.toFloat(), lit.position[1], 1e-4f, "it came back down")
        val blast = world.tickTnt().single()
        assertEquals(TNT_POWER, blast.power)
        assertTrue(blast.tnt && blast.breaks)
        assertEquals(ground + 0.06125f, blast.at.y, 1e-4f, "a sixteenth of its height up")
        assertTrue(world.primedTnt.isEmpty())
    }

    @Test
    fun `power lights TNT, unless tntexplodes is off`() {
        world.rules.set("tntexplodes", false)
        world[tntAt] = block(TNT)
        world[BlockPos(4, ground, 3)] = block("minecraft:redstone_block")
        world.updatePower()
        assertEquals(TNT, world.stateAt(tntAt)!!.name, "TNT doesn't go off")
        assertTrue(world.primedTnt.isEmpty())

        world.rules.set("tntexplodes", true)
        world[BlockPos(4, ground, 3)] = block("minecraft:air")
        world[BlockPos(4, ground, 3)] = block("minecraft:redstone_block")
        world.updatePower()
        assertEquals(1, world.primedTnt.size, "lit")
        assertEquals(AIR_NAME, world.stateAt(tntAt)!!.name)
    }

    @Test
    fun `flint and steel lights TNT and wears, and a fire charge lights it without being used up`() {
        world[tntAt] = block(TNT)
        val flint = assertNotNull(world.lightTntWith(tntAt, items.of(FLINT_AND_STEEL)!!))
        assertEquals(HeldAfter.WORN, flint.held)
        world[tntAt] = block(TNT)
        val charge = assertNotNull(world.lightTntWith(tntAt, items.of(FIRE_CHARGE)!!))
        assertEquals(HeldAfter.KEPT, charge.held)
        assertEquals(2, world.primedTnt.size)
        world[tntAt] = block(TNT)
        assertNull(world.lightTntWith(tntAt, items.of("minecraft:stick")!!), "a stick lights nothing")
    }

    @Test
    fun `TNT an explosion takes lights with a short fuse`() {
        world[tntAt] = block(TNT)
        world.breakBlock(tntAt)
        world.tntExploded(tntAt, Random(3))
        val lit = world.primedTnt.single()
        assertTrue(lit.fuse in 10..40, "half a second to two: ${lit.fuse}")
    }

    @Test
    fun `a dispenser shoots TNT out lit`() {
        val at = BlockPos(0, ground, 0)
        val facingEast = data.blocks.find("minecraft:dispenser", block("minecraft:dispenser").properties.toBuilder().putInt("facing_direction", 5).build())!!
        world[at] = facingEast
        val dispenser = world.dispenserAt(at)!!
        dispenser.slots[0] = SlotStack(items.of(TNT)!!, 1)
        val fired = assertNotNull(world.fire(at, dispenser, Recipes.NONE, Fuel(Recipes.NONE, items.of("minecraft:bucket"))))
        assertTrue(fired.dispensed)
        val lit = world.primedTnt.single()
        assertEquals(1.5f, lit.position[0])
        assertEquals(ground + 0.5f, lit.position[1])
        assertTrue(world.items.isEmpty())
    }

    private fun eastDispenser(holding: String): Pair<BlockPos, Dispenser> {
        val at = BlockPos(0, ground, 0)
        world[at] = data.blocks.find("minecraft:dispenser", block("minecraft:dispenser").properties.toBuilder().putInt("facing_direction", 5).build())!!
        val dispenser = world.dispenserAt(at)!!
        dispenser.slots[0] = SlotStack(items.of(holding)!!, 1)
        return at to dispenser
    }

    private fun Pair<BlockPos, Dispenser>.fire() = world.fire(first, second, Recipes.NONE, Fuel(Recipes.NONE, items.of("minecraft:bucket")))!!

    @Test
    fun `a dispenser's flint and steel lights TNT in front of it, and wears`() {
        val dispenser = eastDispenser("minecraft:flint_and_steel")
        world[BlockPos(1, ground, 0)] = block(TNT)
        val fired = dispenser.fire()
        assertTrue(fired.dispensed)
        assertEquals(listOf(BlockPos(1, ground, 0)), fired.grew!!.changed)
        assertEquals(1, world.primedTnt.size)
        assertEquals(1, dispenser.second.slots[0]!!.stack.damage, "it wore")
    }

    @Test
    fun `a dispenser's flint and steel sets the air in front alight, and fails against stone`() {
        val dispenser = eastDispenser("minecraft:flint_and_steel")
        assertTrue(dispenser.fire().dispensed)
        assertEquals("minecraft:fire", world.stateAt(BlockPos(1, ground, 0))!!.name)
        world[BlockPos(1, ground, 0)] = block("minecraft:stone")
        assertFalse(dispenser.fire().dispensed)
        assertEquals(1, dispenser.second.slots[0]!!.stack.damage, "a miss doesn't wear it")
    }

    @Test
    fun `a burning arrow stuck in TNT lights it, and its blast is put down to the archer`() {
        world[tntAt] = block(TNT)
        val arrow = world.spawnProjectile(ProjectileKind.ARROW, thrower = 7, Vec3(1f, ground + 0.5f, 3.5f), Vec3(1.5f, 0f, 0f), ArrowShot(2f, burns = true))
        val lit = assertNotNull(world.burningShotIn(arrow, tntAt, Random(1), shooter = 7))
        assertEquals(7, lit.owner)
        assertNull(world.burningShotIn(arrow, BlockPos(0, MIN_Y, 0), Random(1), shooter = 7), "stone doesn't light")
        world.removeProjectile(arrow.id)
        val blast = (0..TNT_FUSE).flatMap { world.tickTnt() }.single()
        assertEquals(7, blast.owner)
        // TNT that blast sets off is theirs too.
        world[tntAt] = block(TNT)
        world.tntExploded(tntAt, Random(2), blast.owner)
        assertEquals(7, world.primedTnt.single().owner)
    }

    @Test
    fun `an arrow bounces off lit TNT, a tenth as fast, as on BDS`() {
        val lit = world.spawnTnt(Vec3(8.5f, ground.toFloat(), 0.5f), TNT_FUSE, Random(1))
        lit.velocity.fill(0f)
        val arrow = world.spawnProjectile(ProjectileKind.ARROW, thrower = 9, Vec3(6.5f, ground + 0.5f, 0.5f), Vec3(1.5f, 0f, 0f), ArrowShot(2f))
        val hit = world.tickProjectiles(emptyMap(), arrowTargets = mapOf(lit.id to lit.box)).single()
        assertEquals(lit.id, (hit as ProjectileHit.Entity).entityId)
        // Kore's session bounces what it can't hurt, as off a shield.
        arrow.bounce(lit.id)
        assertTrue(arrow.velocity.x < 0f && arrow.velocity.x > -0.16f, "back the way it came: ${arrow.velocity.x}")
        val bouncedAt = arrow.position.x
        val later = (1..10).flatMap { world.tickProjectiles(emptyMap(), arrowTargets = mapOf(lit.id to lit.box)) }
        assertTrue(later.none { it is ProjectileHit.Entity }, "it doesn't bounce off it again and again: $later")
        assertTrue(arrow.position.x < bouncedAt - 0.5f, "it flew off back the way it came: ${arrow.position.x}")
    }

    @Test
    fun `a burning arrow lights a TNT block and flies on into it rather than sticking`() {
        world[tntAt] = block(TNT)
        val arrow = world.spawnProjectile(ProjectileKind.ARROW, thrower = 9, Vec3(1f, ground + 0.5f, 3.5f), Vec3(1.5f, 0f, 0f), ArrowShot(2f, burns = true))
        val hit = generateSequence { world.tickProjectiles(emptyMap()) }.take(3).flatten().first() as ProjectileHit.Block
        assertEquals(tntAt, hit.pos)
        assertNull(arrow.stuckIn, "it didn't stick")
        assertTrue(arrow.velocity.x > 1f, "it flies on")
        // The session lights it, and the arrow bounces straight back off it.
        val struckAt = arrow.position.x
        val lit = assertNotNull(world.burningShotIn(arrow, hit.pos, Random(1)))
        assertTrue(arrow.velocity.x < 0f, "it's on its way back at once: ${arrow.velocity.x}")
        // As the session does, it bounces off the TNT whenever it hits it, which it doesn't again: it's clear of it.
        val first = world.tickProjectiles(emptyMap(), arrowTargets = mapOf(lit.id to lit.box))
        assertTrue(first.isEmpty())
        assertTrue(arrow.position.x < struckAt, "it moved back the very next tick: ${arrow.position.x}")
        val entityHits = (1..15).flatMap {
            val hits = world.tickProjectiles(emptyMap(), arrowTargets = mapOf(lit.id to lit.box))
            world.tickTnt()
            hits.filterIsInstance<ProjectileHit.Entity>().onEach { arrow.bounce(it.entityId) }
        }
        assertTrue(entityHits.isEmpty(), "it never hit the lit TNT again: $entityHits")
        assertTrue(arrow.position.x < 7.5f, "and flew back off it: ${arrow.position.x}")

        world[tntAt] = block("minecraft:stone")
        val plain = world.spawnProjectile(ProjectileKind.ARROW, thrower = 9, Vec3(1f, ground + 0.5f, 3.5f), Vec3(1.5f, 0f, 0f), ArrowShot(2f))
        world.removeProjectile(arrow.id)
        repeat(3) { world.tickProjectiles(emptyMap()) }
        assertEquals(tntAt, plain.stuckIn, "a plain arrow sticks in what it hits")
    }

    @Test
    fun `lit TNT is saved as BDS saves it`() {
        val lit = world.spawnTnt(Vec3(2.5f, ground.toFloat(), 2.5f), 33, Random(1))
        val saved = savedTnt(lit, 1)
        assertEquals(ground + TNT_HALF_SIZE, saved.getList("Pos", org.cloudburstmc.nbt.NbtType.FLOAT)[1], "the middle of its box")
        val loaded = FlatWorld(data.blocks, listOf(block("minecraft:stone")))
        assertTrue(loaded.restoreActor(saved, items))
        val back = loaded.primedTnt.single()
        assertEquals(33, back.fuse)
        assertTrue(back.lit)
        assertEquals(lit.position.toList(), back.position.toList())
    }

    private companion object {
        const val AIR_NAME = "minecraft:air"
    }
}
