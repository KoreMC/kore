package org.koremc.world

import org.koremc.entity.PLAYER_RIDER
import org.koremc.entity.Rider
import org.koremc.inventory.SlotStack
import org.koremc.registry.BlockState
import org.koremc.registry.Fuel
import org.koremc.registry.ItemStacks
import org.koremc.registry.Recipes
import org.koremc.registry.VanillaData
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Minecarts, as Basalt ports BDS's. */
class MinecartsTest {
    private val data: VanillaData get() = vanillaData
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks
    private lateinit var fuel: Fuel

    // One layer of stone: its top is at y -63, where the rails go.
    private val ground = MIN_Y + 1

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(data.blocks, listOf(block("minecraft:stone")))
        world.entities = data.entities
        world.loot = data.loot
        items = ItemStacks(data.items, data.creative, data.blocks)
        fuel = Fuel(Recipes.NONE, items.of("minecraft:bucket"))
    }

    private fun block(name: String): BlockState = data.blocks.defaultOf(name) ?: error("no block $name")

    /** A rail of [name] at [x], [y] above the ground, [z], running [direction], on or not. */
    private fun rail(x: Int, z: Int, name: String = "minecraft:rail", direction: Int = 0, on: Boolean = false, y: Int = 0) {
        val state = block(name)
        val properties = state.properties.toBuilder().putInt(RAIL_DIRECTION, direction)
        if (RAIL_DATA in state.properties) properties.putByte(RAIL_DATA, if (on) 1 else 0)
        world[BlockPos(x, ground + y, z)] = data.blocks.find(name, properties.build()) ?: error("no $name state")
    }

    private fun cartAt(x: Float, z: Float, kind: CartKind = CartKind.PLAIN, y: Float = 0.5f) = world.spawnCart(kind, Vec3(x, ground + y, z))

    private fun roll(cart: Minecart, ticks: Int) = repeat(ticks) { world.stepCart(cart, ridden = false) }

    private fun tick(ticks: Int) = (1..ticks).flatMap { world.tickCarts(emptyList(), Recipes.NONE, fuel) }

    @Test
    fun `a cart rolls along a rail and slows down`() {
        for (z in 0..15) rail(10, z)
        val cart = cartAt(10.5f, 5.5f)
        cart.velocity[2] = 0.3f
        roll(cart, 8)
        assertEquals(10.5f, cart.position[0], "it keeps to the line")
        assertTrue(cart.position[1] in ground.toFloat()..ground + 1f && cart.position[2] > 7f, "on the rail and moving: ${cart.at}")
        assertTrue(cart.velocity[2] > 0f && cart.velocity[2] < 0.3f, "slowing: ${cart.velocity[2]}")
    }

    @Test
    fun `a powered rail speeds a cart up and an unpowered one brakes it`() {
        for (z in 0..63) rail(10, z, GOLDEN_RAIL, on = true)
        val cart = cartAt(10.5f, 2.5f)
        cart.velocity[2] = 0.1f
        roll(cart, 10)
        assertTrue(cart.velocity[2] > 0.3f, "boosted to ${cart.velocity.toList()}")
        for (z in 0..63) rail(10, z, GOLDEN_RAIL, on = false)
        roll(cart, 12)
        assertEquals(listOf(0f, 0f, 0f), cart.velocity.toList(), "braked to a stop")
    }

    @Test
    fun `a powered rail kicks a still cart away from a block`() {
        for (z in 5..15) rail(10, z, GOLDEN_RAIL, on = true)
        world[BlockPos(10, ground, 4)] = block("minecraft:stone")
        val cart = cartAt(10.5f, 5.5f)
        roll(cart, 6)
        assertTrue(cart.velocity[2] > 0f && cart.position[2] > 6f, "${cart.at}")
    }

    @Test
    fun `a cart rolls down a slope`() {
        for (z in 0..15) rail(10, z)
        // Up to the south: the slope stands in the low block.
        rail(10, 10, direction = 5)
        world[BlockPos(10, ground, 11)] = block("minecraft:stone")
        rail(10, 11, y = 1)
        val cart = cartAt(10.5f, 10.75f)
        var ticks = 0
        while (cart.position[2] >= 8f) {
            roll(cart, 1)
            assertTrue(++ticks < 200, "it never came down: ${cart.at}")
        }
        assertTrue(cart.velocity[2] < 0f, "going down the way it slopes")
        assertTrue(cart.position[1] < ground + 1f, "off the slope: ${cart.at}")
    }

    @Test
    fun `a curve turns the cart`() {
        for (x in 0..4) rail(x, 0, direction = 1)
        // Direction 7 joins west and south.
        rail(5, 0, direction = 7)
        for (z in 1..9) rail(5, z)
        val cart = cartAt(1.5f, 0.5f)
        cart.velocity[0] = 0.4f
        roll(cart, 30)
        assertTrue(abs(cart.position[0] - 5.5f) < 0.01f && cart.position[2] > 1.5f, "round the curve: ${cart.at}")
        assertTrue(cart.velocity[2] > 0f && abs(cart.velocity[0]) < 1e-6f, "${cart.velocity.toList()}")
    }

    @Test
    fun `a rider pushes a still cart the way they look`() {
        for (z in 0..15) rail(10, z)
        val cart = cartAt(10.5f, 5.5f)
        cart.steer = floatArrayOf(1f, 0f)
        world.stepCart(cart, ridden = true)
        assertTrue(cart.velocity[2] > 0f, "yaw 0 looks south: ${cart.velocity.toList()}")
    }

    @Test
    fun `a cart goes on a rail with no cart in the way, and a dispenser puts one on the rail in front`() {
        rail(3, 3)
        assertNull(world.placeCart(CartKind.PLAIN, BlockPos(4, ground, 4)), "not off a rail")
        val cart = assertNotNull(world.placeCart(CartKind.CHEST, BlockPos(3, ground, 3)))
        assertEquals(Vec3(3.5f, ground + 0.5f, 3.5f), cart.at)
        assertNull(world.placeCart(CartKind.PLAIN, BlockPos(3, ground, 3)), "one's there")

        rail(6, 3)
        val dispensed = assertNotNull(world.dispenseCart("minecraft:minecart", BlockPos(6, ground + 1, 3), Face.EAST), "a rail under the empty block in front")
        assertEquals(Vec3(6.625f, ground + 0.5f, 3.5f), dispensed.at)
        assertNull(world.dispenseCart("minecraft:minecart", BlockPos(8, ground, 3), Face.EAST), "no rail: it drops out")
    }

    @Test
    fun `a powered rail takes power along a line of eight from what powers it`() {
        for (z in 0..11) rail(2, z, GOLDEN_RAIL)
        world[BlockPos(1, ground, 0)] = block("minecraft:redstone_block")
        world.updatePower()
        val on = (0..11).map { world.stateAt(BlockPos(2, ground, it))!!.railOn }
        assertEquals(List(9) { true } + List(3) { false }, on, "the powered one and eight more")
        world[BlockPos(1, ground, 0)] = block("minecraft:air")
        world.updatePower()
        assertTrue((0..11).none { world.stateAt(BlockPos(2, ground, it))!!.railOn }, "all off again")
    }

    @Test
    fun `a cart on a detector rail presses it, powering the block under it, and it comes up once the cart's gone`() {
        for (z in 0..9) rail(2, z, if (z == 5) DETECTOR_RAIL else "minecraft:rail")
        val cart = cartAt(2.5f, 5.5f)
        tick(1)
        assertTrue(world.stateAt(BlockPos(2, ground, 5))!!.railOn)
        assertEquals(MAX_POWER, world.signal(BlockPos(2, ground, 5), Face.EAST))
        assertEquals(0, world.detectorSignal(BlockPos(2, ground, 5)), "a plain cart has nothing for a comparator")
        world.removeCart(cart.id)
        val detector = BlockPos(2, ground, 5)
        assertTrue(world.checkDetector(detector, world.stateAt(detector)!!))
        assertFalse(world.stateAt(detector)!!.railOn)
    }

    @Test
    fun `an activator rail with power throws a mob out, stops a hopper cart and lights a TNT cart`() {
        for (z in 0..9) rail(2, z, ACTIVATOR_RAIL, on = true)
        val cart = cartAt(2.5f, 2.5f)
        val pig = world.spawnMob(MobKind.PIG, Vec3(2.5f, ground.toFloat(), 2.5f))
        assertTrue(world.rideCart(cart, pig))
        tick(1)
        assertNull(pig.vehicleId, "thrown out")
        assertTrue(cart.seats!!.riders.isEmpty())

        val hopper = cartAt(2.5f, 5.5f, CartKind.HOPPER)
        val tnt = cartAt(2.5f, 8.5f, CartKind.TNT)
        tick(1)
        assertTrue(hopper.hopperOff)
        assertTrue(tnt.lit)
        assertEquals(TNT_CART_FUSE - 1, tnt.fuse)
    }

    @Test
    fun `a lit TNT cart goes off at the end of its fuse`() {
        rail(2, 2)
        val tnt = cartAt(2.5f, 2.5f, CartKind.TNT)
        val news = mutableListOf<CartNews>()
        world.primeCart(tnt, 3, news)
        assertEquals("fuse", news.single().sound)
        val blasts = tick(5).mapNotNull { it.blast }
        assertEquals(1, blasts.size)
        assertEquals(TNT_CART_POWER, blasts[0].power)
        assertTrue(blasts[0].tnt)
        assertNull(world.cartWith(tnt.id))
    }

    @Test
    fun `a hopper fills a chest cart over it, and a hopper cart takes in the items at it`() {
        rail(3, 3)
        val chest = cartAt(3.5f, 3.5f, CartKind.CHEST)
        world[BlockPos(3, ground - 1, 3)] = block("minecraft:hopper")
        val reach = assertNotNull(world.hopperReach(BlockPos(3, ground, 3), Face.DOWN, Recipes.NONE, fuel), "the cart's slots, where it stands")
        assertTrue(reach.slots === chest.slots)

        rail(6, 3)
        val hopper = cartAt(6.5f, 3.5f, CartKind.HOPPER)
        world.spawnItem(items.of("minecraft:dirt")!!.copy(count = 5), Vec3(6.5f, ground + 0.1f, 3.5f), Vec3(0f, 0f, 0f), 0)
        tick(1)
        assertEquals(5, hopper.slots!![0]?.stack?.count)
        assertTrue(world.items.isEmpty())
        assertEquals(1, hopper.signal(), "a comparator reads it")
    }

    @Test
    fun `a broken cart leaves a minecart and its block, with what was inside, and its rider lands where it was`() {
        rail(3, 3)
        val chest = cartAt(3.5f, 3.5f, CartKind.CHEST)
        chest.slots!![4] = SlotStack(items.of("minecraft:apple")!!, 1)
        world.breakCart(chest, drops = true, items)
        assertEquals(listOf("minecraft:apple", "minecraft:chest", "minecraft:minecart"), world.items.map { it.stack.item.name }.sorted())
        assertNull(world.cartWith(chest.id))

        val plain = cartAt(3.5f, 3.5f)
        assertTrue(plain.seats!!.add(Rider(99, PLAYER_RIDER, player = true)))
        val off = world.breakCart(plain, drops = false, items)
        val at = assertNotNull(off[99L])
        assertEquals(3.5f, at[0])
        assertEquals(3.5f, at[2])
    }

    @Test
    fun `a cart is saved as BDS saves one`() {
        rail(3, 3)
        val tnt = cartAt(3.5f, 3.5f, CartKind.TNT)
        tnt.prime(40)
        val hopper = cartAt(5.5f, 3.5f, CartKind.HOPPER)
        hopper.slots!![2] = SlotStack(items.of("minecraft:apple")!!.copy(count = 3), 1)
        val loaded = FlatWorld(data.blocks, listOf(block("minecraft:stone")))
        assertTrue(loaded.restoreActor(savedCart(tnt, 1), items))
        assertTrue(loaded.restoreActor(savedCart(hopper, 2), items))
        val back = loaded.carts.toList()
        assertEquals(listOf(CartKind.TNT, CartKind.HOPPER), back.map { it.kind })
        assertTrue(back[0].lit)
        assertEquals(40, back[0].fuse)
        assertEquals(3, back[1].slots!![2]?.stack?.count)
        assertEquals(tnt.at, back[0].at)
    }
}
