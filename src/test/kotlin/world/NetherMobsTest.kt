package org.koremc.world

import org.koremc.entity.KineticCharge
import org.koremc.entity.KineticOutcome
import org.koremc.entity.KineticWeapon
import org.koremc.entity.Seen
import org.koremc.registry.BlockState
import org.koremc.registry.ItemStacks
import org.koremc.registry.assumeGameData
import org.koremc.registry.vanillaData
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Ghasts, blazes, shulkers, breezes, hoglins, zoglins, striders and magma cubes, running their entity files. */
class NetherMobsTest {
    private lateinit var world: FlatWorld
    private lateinit var items: ItemStacks

    // A world of a layer of dirt under grass: mobs stand on it at -62.
    private val ground = MIN_Y + 2f

    @BeforeTest
    fun startWorld() {
        assumeGameData()
        world = FlatWorld(vanillaData.blocks, listOf(block("minecraft:dirt"), block("minecraft:grass_block")))
        world.entities = vanillaData.entities
        world.loot = vanillaData.loot
        items = ItemStacks(vanillaData.items, vanillaData.creative, vanillaData.blocks)
    }

    private fun block(name: String): BlockState = vanillaData.blocks.defaultOf(name) ?: error("no block $name")

    private fun tick(players: List<Seen> = emptyList(), times: Int = 1, from: Int = 0) {
        for (t in from until from + times) world.tickMobs(items, Random(t), players)
    }

    @Test
    fun `a ghast floats with gravity off and shoots fireballs at a player`() {
        val ghast = world.spawnMob(MobKind.GHAST, Vec3(0.5f, ground + 6, 0.5f))
        assertFalse(ghast.mover.hasGravity())
        val yaws = mutableSetOf<Int>()
        var charged = 0
        for (t in 0 until 300) {
            tick(listOf(Seen(1000, floatArrayOf(0.5f, ground, 10.5f))), from = t)
            if (ghast.charged) charged++
            yaws += ghast.mover.yaw.toInt()
        }
        assertFalse(ghast.onGround, "it never came down")
        assertTrue(charged > 0, "its mouth opened to shoot")
        assertTrue(yaws.size > 1, "it turned")
        // It faces its target.
        val dx = 0.5f - ghast.position.x
        val dz = 10.5f - ghast.position.z
        assertEquals(-Math.toDegrees(kotlin.math.atan2(dx, dz).toDouble()).toFloat(), ghast.mover.yaw, 2f)
        assertTrue(world.projectiles.any { it.kind == ProjectileKind.FIREBALL && it.thrower == ghast.id }, "it shot")
    }

    @Test
    fun `a blaze rises to keep over its target's head, and falls slowly with none`() {
        val blaze = world.spawnMob(MobKind.BLAZE, Vec3(0.5f, ground, 0.5f))
        val player = Seen(1000, floatArrayOf(0.5f, ground + 6, 10.5f))
        var highest = ground
        for (t in 0 until 100) {
            tick(listOf(player), from = t)
            highest = maxOf(highest, blaze.position.y)
        }
        assertTrue(highest > ground + 3, "it rose towards the player: $highest")
        assertTrue(world.projectiles.any { it.kind == ProjectileKind.SMALL_FIREBALL && it.thrower == blaze.id }, "it shot")

        // With nobody about, it keeps 0.6 of each tick's fall: BDS's fell 0.047, then 0.0747, and on to 0.1142 a tick.
        val falling = world.spawnMob(MobKind.BLAZE, Vec3(30.5f, ground + 20, 0.5f))
        val heights = (0 until 4).map { t -> tick(from = t); falling.position.y }
        assertEquals(0.047f, heights[0] - heights[1], 0.001f)
        assertEquals(0.0747f, heights[1] - heights[2], 0.001f)
    }

    @Test
    fun `a shulker holds the ground and sits in the middle of its block`() {
        val shulker = world.spawnMob(MobKind.SHULKER, Vec3(8.3f, ground, 8.8f))
        tick()
        val shell = assertNotNull(shulker.shell)
        assertEquals(0, shell.face)
        assertTrue(shell.attached)
        assertEquals(listOf(8, ground.toInt(), 8), shell.attach.toList())
        assertEquals(Vec3(8.5f, ground, 8.5f), shulker.position)
    }

    @Test
    fun `a shulker with nothing to hold goes where it can`() {
        val shulker = world.spawnMob(MobKind.SHULKER, Vec3(0.5f, ground + 6, 0.5f))
        tick(times = 40)
        val shell = assertNotNull(shulker.shell)
        assertEquals(ground, shulker.position.y, "it went down onto the ground")
        assertEquals(0, shell.face)
    }

    @Test
    fun `a shulker teleported into the air goes where it can, and one teleported beside a wall holds there`() {
        val shulker = world.spawnMob(MobKind.SHULKER, Vec3(0.5f, ground, 0.5f))
        tick()
        shulker.teleport(Vec3(3.5f, ground + 6, 3.5f))
        tick()
        assertEquals(listOf(3, ground.toInt() + 6, 3), shulker.shell!!.attach.toList(), "it took to where it was put")
        tick(times = 40)
        assertEquals(ground, shulker.position.y, "it went down onto the ground")

        world.set(BlockPos(10, ground.toInt() + 3, 0), block("minecraft:stone"))
        shulker.teleport(Vec3(10.5f, ground + 3, 1.5f))
        tick(times = 5)
        assertEquals(Vec3(10.5f, ground + 3, 1.5f), shulker.position, "it holds the wall where it was put")
        assertEquals(2, shulker.shell!!.face, "by its north face")
    }

    @Test
    fun `a shut shell shrugs off shots and is armoured, an open one isn't`() {
        val shulker = world.spawnMob(MobKind.SHULKER, Vec3(0.5f, ground, 0.5f))
        val news = mutableListOf<MobNews>()
        assertTrue(shulker.shellClosed)
        assertFalse(shulker.hurt(6f, news, cause = "projectile"))
        assertEquals(30f, shulker.health)
        assertTrue(shulker.hurt(10f, news))
        // 20 points of armour less what a 10 blow gets through, 10 / 2: three fifths blocked.
        assertEquals(30f - 10f * (1 - 15f / 25), shulker.health, 0.001f)
        shulker.endGrace()
        shulker.shell!!.peek = 30
        assertTrue(shulker.hurt(6f, news, cause = "projectile"), "an open one is hurt")
    }

    @Test
    fun `a shulker opens wide for a target and shoots bullets at it, on any side`() {
        val shulker = world.spawnMob(MobKind.SHULKER, Vec3(0.5f, ground, 0.5f))
        val player = Seen(1000, floatArrayOf(0.5f, ground, 8.5f))
        var widest = 0
        for (t in 0 until 200) {
            tick(listOf(player), from = t)
            widest = maxOf(widest, shulker.shell!!.peek)
        }
        assertEquals(100, widest)
        assertTrue(world.projectiles.any { it.kind == ProjectileKind.SHULKER_BULLET && it.thrower == shulker.id }, "it shot")
        assertEquals(0f, shulker.mover.yaw, "its body never turns")

        // It shoots whichever side they're on, though its body faces one way.
        for ((x, z) in listOf(0.5f to -7.5f, 8.5f to 0.5f, -7.5f to 0.5f)) {
            world.projectiles.toList().forEach { world.removeProjectile(it.id) }
            val there = Seen(1000, floatArrayOf(x, ground, z))
            for (t in 0 until 200) {
                tick(listOf(there), from = t)
                if (world.projectiles.any { it.thrower == shulker.id }) break
            }
            assertTrue(world.projectiles.any { it.thrower == shulker.id }, "it shot at them at $x, $z")
        }
    }

    @Test
    fun `a shulker's bullet goes a block at a time along one axis, and comes at its target`() {
        val shulker = world.spawnMob(MobKind.SHULKER, Vec3(0.5f, ground, 0.5f))
        val player = Seen(1000, floatArrayOf(6.5f, ground, 9.5f))
        val target = mapOf(1000L to Box.of(Vec3(6.5f, ground, 9.5f), 0.6f, 1.8f))
        var nearest = Float.MAX_VALUE
        var flying = 0
        var alongOne = 0
        for (t in 0 until 300) {
            tick(listOf(player), from = t)
            world.tickProjectiles(target, mapOf(1000L to Vec3(6.5f, ground + 1.62f, 9.5f)), random = Random(t))
            for (bullet in world.projectiles.filter { it.kind == ProjectileKind.SHULKER_BULLET }) {
                val v = bullet.velocity
                val axes = listOf(kotlin.math.abs(v.x), kotlin.math.abs(v.y), kotlin.math.abs(v.z)).sorted()
                if (axes[2] > 0.05f) {
                    flying++
                    if (axes[1] < axes[2] * 0.5f) alongOne++
                }
                val p = bullet.position
                nearest = minOf(nearest, kotlin.math.hypot(p.x - 6.5f, p.z - 9.5f))
            }
            if (nearest < 1f) break
        }
        assertTrue(nearest < 1.5f, "it came within $nearest")
        assertTrue(alongOne * 2 > flying, "mostly along one axis: $alongOne of $flying")
    }

    @Test
    fun `a breeze leaps round its target`() {
        val breeze = world.spawnMob(MobKind.BREEZE, Vec3(0.5f, ground, 0.5f))
        val player = Seen(1000, floatArrayOf(0.5f, ground, 10.5f))
        var highest = ground
        for (t in 0 until 300) {
            tick(listOf(player), from = t)
            highest = maxOf(highest, breeze.position.y)
        }
        assertTrue(highest > ground + 1.5f, "it jumped: $highest")
    }

    @Test
    fun `a breeze turns an arrow back at half its speed`() {
        val breeze = world.spawnMob(MobKind.BREEZE, Vec3(8.5f, ground, 8.5f))
        val arrow = world.spawnProjectile(ProjectileKind.ARROW, thrower = 999, Vec3(5.5f, ground + 1, 8.5f), Vec3(1f, 0f, 0f), ArrowShot(2f))
        var hits = emptyList<ProjectileHit>()
        repeat(5) { hits = hits + world.tickProjectiles(mapOf(breeze.id to breeze.box)) }
        assertTrue(hits.none { it is ProjectileHit.Entity }, "it wasn't hit")
        assertTrue(breeze.id in arrow.pierced)
        val v = arrow.velocity
        val speed = kotlin.math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
        assertTrue(v.x < 0f && speed in 0.3f..0.6f, "turned back: $v")
    }

    @Test
    fun `the nether wastes' monsters are ghasts, endermen, magma cubes, zombified piglins and piglins, and no more than two ghasts come near`() {
        val nether = FlatWorld(vanillaData.blocks, listOf(block("minecraft:netherrack")), dimension = Dimension.NETHER)
        nether.entities = vanillaData.entities
        val player = Vec3(0.5f, nether.spawn.y.toFloat(), 0.5f)
        // Ghasts stay, so their limit's tested; the rest are cleared so the ring around the player doesn't fill up.
        val spawned = (0 until 2000).flatMap { n ->
            nether.spawnMonsters(listOf(player), Random(n)).also { pack -> pack.filter { it.kind != MobKind.GHAST }.forEach { nether.removeMob(it.id) } }
        }
        assertTrue(spawned.isNotEmpty())
        val kinds = spawned.map { it.kind }.toSet()
        assertTrue(listOf(MobKind.GHAST, MobKind.MAGMA_CUBE, MobKind.ZOMBIE_PIGMAN, MobKind.PIGLIN).all { it in kinds }, "$kinds")
        assertTrue(kinds.all { it in setOf(MobKind.GHAST, MobKind.ENDERMAN, MobKind.MAGMA_CUBE, MobKind.ZOMBIE_PIGMAN, MobKind.PIGLIN) }, "$kinds")
        assertTrue(nether.mobs.count { it.kind == MobKind.GHAST } <= 2)
    }

    @Test
    fun `hoglins come in fours in the crimson forest, and striders on lava`() {
        val crimson = FlatWorld(vanillaData.blocks, listOf(block("minecraft:netherrack")), dimension = Dimension.NETHER, biome = org.koremc.storage.BIOME_IDS.getValue("crimson_forest"))
        crimson.entities = vanillaData.entities
        val player = Vec3(0.5f, crimson.spawn.y.toFloat(), 0.5f)
        val spawned = (0 until 400).flatMap { crimson.spawnMonsters(listOf(player), Random(it)) }
        assertTrue(spawned.any { it.kind == MobKind.HOGLIN }, "${spawned.map { it.kind }.toSet()}")
        assertTrue(spawned.none { it.kind == MobKind.GHAST || it.kind == MobKind.MAGMA_CUBE }, "${spawned.map { it.kind }.toSet()}")
        val lava = FlatWorld(vanillaData.blocks, listOf(block("minecraft:netherrack"), block("minecraft:lava")), dimension = Dimension.NETHER)
        lava.entities = vanillaData.entities
        val striders = (0 until 2000).flatMap { lava.spawnMonsters(listOf(Vec3(0.5f, lava.spawn.y.toFloat(), 0.5f)), Random(it)) }.filter { it.kind == MobKind.STRIDER }
        assertTrue(striders.isNotEmpty(), "striders came")
        assertTrue(striders.all { it.position.y == MIN_Y + 2f }, "on top of the lava: ${striders.map { it.position.y }.toSet()}")
    }

    @Test
    fun `a big magma cube hops high after a player, hurts them by touch, shrugs off lava, and splits when it dies`() {
        val cube = world.spawnMob(MobKind.MAGMA_CUBE, Vec3(0.5f, ground, 0.5f), random = Random(1))
        cube.runEvent("spawn_large")
        cube.health = cube.maxHealth
        assertEquals(4, cube.traits.variant)
        val player = Seen(1001, floatArrayOf(6.5f, ground, 0.5f))
        var hit = false
        var top = ground
        for (t in 0 until 300) {
            val news = world.tickMobs(items, Random(t), listOf(player))
            top = maxOf(top, cube.position.y)
            if (news.any { it.mob === cube && it.hit == 1001L }) hit = true
        }
        assertTrue(top - ground > 1.5f, "a big one hops higher than a slime: ${top - ground}")
        assertTrue(hit, "it hurt them by touch")
        assertTrue(cube.traits.fireImmune)
        assertFalse(cube.hurt(4f, mutableListOf(), cause = "lava"), "lava doesn't hurt it")
        cube.hurt(100f, mutableListOf())
        repeat(40) { world.tickMobs(items, Random(900 + it)) }
        val children = world.mobs.filter { it.kind == MobKind.MAGMA_CUBE }
        assertTrue(children.size in 2..4, "it split: ${children.size}")
        assertTrue(children.all { it.traits.variant == 2 })
    }

    @Test
    fun `a hoglin attacks a player, and out of the nether shakes and turns into a zoglin`() {
        val hoglin = world.spawnMob(MobKind.HOGLIN, Vec3(0.5f, ground, 0.5f), random = Random(1))
        hoglin.runEvent("spawn_adult")
        val player = Seen(1001, floatArrayOf(3.5f, ground, 0.5f))
        var hit = false
        var shook = false
        for (t in 0 until 400) {
            val news = world.tickMobs(items, Random(t), listOf(player))
            if (news.any { it.mob.kind == MobKind.HOGLIN && it.hit == 1001L }) hit = true
            if (hoglin.traits.flag(40)) shook = true
        }
        assertTrue(hit, "it attacked them")
        assertTrue(shook, "it shook as it turned")
        assertTrue(world.mobs.any { it.kind == MobKind.ZOGLIN }, "it became a zoglin: ${world.mobs.map { it.kind }}")
        assertTrue(world.mobs.none { it.kind == MobKind.HOGLIN })
    }

    @Test
    fun `a hoglin in the nether stays one, and runs from warped fungus`() {
        val nether = FlatWorld(vanillaData.blocks, listOf(block("minecraft:netherrack")), dimension = Dimension.NETHER)
        nether.entities = vanillaData.entities
        nether.loot = vanillaData.loot
        val floor = MIN_Y + 1f
        nether[BlockPos(2, floor.toInt(), 0)] = block("minecraft:warped_fungus")
        val hoglin = nether.spawnMob(MobKind.HOGLIN, Vec3(0.5f, floor, 0.5f), random = Random(1))
        hoglin.runEvent("spawn_adult")
        for (t in 0 until 400) nether.tickMobs(items, Random(t))
        assertEquals(MobKind.HOGLIN, nether.mobs.single().kind, "it stayed a hoglin")
        assertTrue(hoglin.position.distanceTo(Vec3(2.5f, floor, 0.5f)) > 6f, "it ran from the fungus: ${hoglin.position}")
    }

    @Test
    fun `peaceful takes monsters away and leaves the rest`() {
        val zoglin = world.spawnMob(MobKind.ZOGLIN, Vec3(0.5f, ground, 0.5f), random = Random(1))
        val cube = world.spawnMob(MobKind.MAGMA_CUBE, Vec3(5.5f, ground, 0.5f), random = Random(1))
        val hoglin = world.spawnMob(MobKind.HOGLIN, Vec3(10.5f, ground, 0.5f), random = Random(1))
        assertTrue(world.mobDefinition(MobKind.ZOGLIN).hostile && world.mobDefinition(MobKind.ZOMBIE_VILLAGER).hostile)
        assertFalse(world.mobDefinition(MobKind.HOGLIN).hostile || world.mobDefinition(MobKind.STRIDER).hostile)
        world.difficulty = org.koremc.protocol.Difficulty.PEACEFUL
        tick()
        assertEquals(listOf(hoglin), world.mobs.toList(), "${zoglin.kind} and ${cube.kind} went")
    }

    @Test
    fun `a hoglin is hit by its wider, taller hit box, which its client is told of`() {
        val hoglin = world.spawnMob(MobKind.HOGLIN, Vec3(0.5f, ground, 0.5f), random = Random(1))
        hoglin.runEvent("spawn_adult")
        val box = hoglin.hitBox
        assertEquals(-0.5, box.min[0], 1e-4)
        assertEquals((ground + 0.125).toDouble(), box.min[1], 1e-4)
        assertEquals(1.5, box.max[0], 1e-4)
        assertEquals((ground + 1.875).toDouble(), box.max[1], 1e-4)
        val data = org.koremc.hitBoxesOf(hoglin)
        assertNotNull(data)
        val boxes = data.value.getList("Hitboxes", org.cloudburstmc.nbt.NbtType.COMPOUND)
        assertEquals(1, boxes.size)
        assertEquals(2f, boxes[0].getFloat("MaxX") - boxes[0].getFloat("MinX"), 1e-4f)
        assertEquals(1f, boxes[0].getFloat("PivotY"), 1e-4f)
        // An arrow passing just over its body box, but through its hit box, hits it.
        world.spawnProjectile(ProjectileKind.ARROW, thrower = 99, Vec3(-3.5f, ground + 1.6f, 0.5f), Vec3(1f, 0f, 0f), ArrowShot(2f))
        val hits = (0 until 10).flatMap { world.tickProjectiles(mapOf(hoglin.id to hoglin.hitBox)) }
        assertTrue(hits.any { it is ProjectileHit.Entity && it.entityId == hoglin.id }, "$hits")
        assertTrue(hoglin.box.max[1] < ground + 1.6f, "over its own box")
    }

    @Test
    fun `on peaceful a hoglin leaves a player be, even one who hurts it`() {
        val nether = FlatWorld(vanillaData.blocks, listOf(block("minecraft:netherrack")), dimension = Dimension.NETHER)
        nether.entities = vanillaData.entities
        nether.loot = vanillaData.loot
        nether.difficulty = org.koremc.protocol.Difficulty.PEACEFUL
        val floor = MIN_Y + 1f
        val hoglin = nether.spawnMob(MobKind.HOGLIN, Vec3(0.5f, floor, 0.5f), random = Random(1))
        hoglin.runEvent("spawn_adult")
        val player = Seen(1001, floatArrayOf(3.5f, floor, 0.5f))
        hoglin.hurt(1f, mutableListOf(), byPlayer = true, attacker = 1001)
        for (t in 0 until 200) {
            val news = nether.tickMobs(items, Random(t), listOf(player))
            assertTrue(news.none { it.hit == 1001L }, "it went for them")
            assertEquals(null, hoglin.brain.target, "it took them as its target")
        }
        assertTrue(hoglin in nether.mobs, "peaceful leaves it")
    }

    private fun nether(): FlatWorld = FlatWorld(vanillaData.blocks, listOf(block("minecraft:netherrack")), dimension = Dimension.NETHER).also {
        it.entities = vanillaData.entities
        it.loot = vanillaData.loot
    }

    private val netherFloor = MIN_Y + 1f

    @Test
    fun `a piglin attacks a player in no gold, leaves one in a gold helmet be, but not one with a chest open`() {
        fun hits(armour: List<String>, open: Boolean): Boolean {
            val world = nether()
            val piglin = world.spawnMob(MobKind.PIGLIN, Vec3(0.5f, netherFloor, 0.5f), random = Random(1), spawnEvent = "spawn_adult_melee_no_hunting")
            val player = Seen(1001, floatArrayOf(3.5f, netherFloor, 0.5f), armour = armour, containerOpen = open)
            return (0 until 200).any { t -> world.tickMobs(items, Random(t), listOf(player)).any { it.mob === piglin && it.hit == 1001L } }
        }
        assertTrue(hits(emptyList(), open = false), "no gold")
        assertFalse(hits(listOf("minecraft:golden_helmet", "minecraft:air", "minecraft:air", "minecraft:air"), open = false), "a gold helmet")
        assertTrue(hits(listOf("minecraft:golden_helmet", "minecraft:air", "minecraft:air", "minecraft:air"), open = true), "a chest open")
    }

    @Test
    fun `a piglin picks up gold, admires it in its other hand, then throws out its barter`() {
        val world = nether()
        val piglin = world.spawnMob(MobKind.PIGLIN, Vec3(0.5f, netherFloor, 0.5f), random = Random(1), spawnEvent = "spawn_adult_melee_no_hunting")
        val gold = world.spawnItem(items.of("minecraft:gold_ingot")!!, Vec3(2.5f, netherFloor, 0.5f), Vec3(0f, 0f, 0f), pickupDelay = 0)
        var admired = false
        for (t in 0 until 120) {
            world.tickMobs(items, Random(t))
            if (piglin.offhand?.item?.name == "minecraft:gold_ingot" && 94 in piglin.shownMarkers) admired = true
            if (admired) break
        }
        assertTrue(admired, "it held the gold up: ${piglin.offhand}")
        assertTrue(world.items.none { it.id == gold.id }, "it took the gold")
        for (t in 120 until 400) world.tickMobs(items, Random(t))
        assertEquals(null, piglin.offhand, "done admiring")
        assertTrue(world.items.isNotEmpty(), "its barter was thrown out")
        assertTrue(world.items.none { it.stack.item.name == "minecraft:gold_ingot" }, "the gold was bartered")
    }

    @Test
    fun `a ranged piglin loads its crossbow before it shoots`() {
        val world = nether()
        val piglin = world.spawnMob(MobKind.PIGLIN, Vec3(0.5f, netherFloor, 0.5f), random = Random(1), spawnEvent = "spawn_adult_ranged_no_hunting")
        val player = Seen(1001, floatArrayOf(6.5f, netherFloor, 0.5f))
        var loaded = false
        var loadedBeforeShot = true
        for (t in 0 until 200) {
            val before = piglin.crossbowLoaded
            world.tickMobs(items, Random(t), listOf(player))
            if (piglin.crossbowLoaded) loaded = true
            if (world.projectiles.any { it.thrower == piglin.id && it.kind == ProjectileKind.ARROW } && !loaded) loadedBeforeShot = false
            if (world.projectiles.any { it.thrower == piglin.id }) { assertTrue(before || loaded); break }
        }
        assertEquals("minecraft:crossbow", piglin.mainhand?.item?.name)
        assertTrue(loaded, "it loaded it")
        assertTrue(loadedBeforeShot)
        assertTrue(world.projectiles.any { it.thrower == piglin.id }, "it shot")
    }

    @Test
    fun `a golden spear's charge is read from its item data`() {
        val spear = KineticWeapon.of(items.of("minecraft:golden_spear")!!.item.components)!!
        assertEquals(14, spear.delay)
        assertEquals(2f to 4.5f, spear.reach)
        assertEquals(0.25f, spear.margin)
        assertEquals(0.7f, spear.multiplier, 1e-5f)
        assertEquals(4.6f, spear.damage!!.minRelativeSpeed, 1e-5f)
        assertEquals(275, spear.damage!!.maxDuration)
        assertEquals(null, KineticWeapon.of(items.of("minecraft:golden_sword")!!.item.components))
    }

    @Test
    fun `a charge hits by how fast it closes, once every ten ticks, and runs out`() {
        val charge = KineticCharge(KineticWeapon.of(items.of("minecraft:iron_spear")!!.item.components)!!, 1f)
        assertFalse(charge.active)
        charge.ticks = charge.weapon.delay
        val fast = charge.outcome(12f, 10f, rides = true)
        assertEquals(kotlin.math.floor(charge.weapon.multiplier * 10f), fast.damage)
        assertTrue(fast.knockback && fast.dismount)
        assertFalse(charge.outcome(3f, 3f, rides = true).any, "too slow for any")
        charge.hit(7)
        charge.ticks += 10
        assertFalse(charge.mayHit(7))
        charge.ticks++
        assertTrue(charge.mayHit(7))
        charge.ticks = 10_000
        assertTrue(charge.done)
    }

    @Test
    fun `a piglin with a spear raises it, charges a player and runs past them`() {
        val world = nether()
        val piglin = world.spawnMob(MobKind.PIGLIN, Vec3(0.5f, netherFloor, 0.5f), random = Random(1), spawnEvent = "spawn_adult_melee_no_hunting")
        world.tickMobs(items, Random(0))
        piglin.hold(items.of("minecraft:golden_spear")!!)
        val player = Seen(1001, floatArrayOf(0.5f, netherFloor, 14.5f))
        var raised = false
        var speared: KineticOutcome? = null
        var hitAt = Float.NaN
        for (t in 1 until 400) {
            val news = world.tickMobs(items, Random(t), listOf(player))
            if (4 in piglin.shownMarkers) raised = true
            news.firstOrNull { it.mob === piglin && it.hit == 1001L }?.let {
                speared = it.speared
                hitAt = piglin.position.z
            }
            if (speared != null) break
        }
        assertTrue(raised, "it raised its spear")
        assertTrue(speared != null, "the charge hit")
        assertTrue(speared!!.damage != null, "fast enough to hurt: $speared")
        assertTrue(hitAt in 9f..13f, "from the spear's reach: $hitAt")
        for (t in 400 until 440) world.tickMobs(items, Random(t), listOf(player))
        assertTrue(piglin.position.z > player.feet[2] || piglin.mover.nav.done.not(), "it ran on past: ${piglin.position}")
    }

    @Test
    fun `piglins turn on a player in gold who breaks gold near them`() {
        val world = nether()
        val piglin = world.spawnMob(MobKind.PIGLIN, Vec3(0.5f, netherFloor, 0.5f), random = Random(1), spawnEvent = "spawn_adult_melee_no_hunting")
        piglin.hold(items.of("minecraft:golden_sword")!!)
        val player = Seen(1001, floatArrayOf(3.5f, netherFloor, 0.5f), armour = listOf("minecraft:golden_helmet", "minecraft:air", "minecraft:air", "minecraft:air"))
        for (t in 0 until 60) assertTrue(world.tickMobs(items, Random(t), listOf(player)).none { it.hit == 1001L }, "left be at first")
        piglin.heardBreak(Vec3(4.5f, netherFloor, 2.5f), player, "minecraft:nether_gold_ore")
        assertTrue((60 until 260).any { t -> world.tickMobs(items, Random(t), listOf(player)).any { it.mob === piglin && it.hit == 1001L } }, "it went for them")
    }

    @Test
    fun `a piglin out of the nether shakes and turns into a zombified piglin`() {
        val piglin = world.spawnMob(MobKind.PIGLIN, Vec3(0.5f, ground, 0.5f), random = Random(1), spawnEvent = "spawn_adult_melee_no_hunting")
        var shook = false
        for (t in 0 until 400) {
            tick(from = t)
            if (piglin.traits.flag(40)) shook = true
        }
        assertTrue(shook)
        assertEquals(listOf(MobKind.ZOMBIE_PIGMAN), world.mobs.map { it.kind })
    }

    @Test
    fun `piglins dance once one has killed a hoglin, and count their group`() {
        val world = nether()
        val hunter = world.spawnMob(MobKind.PIGLIN, Vec3(0.5f, netherFloor, 0.5f), random = Random(1), spawnEvent = "spawn_adult_melee")
        val friend = world.spawnMob(MobKind.PIGLIN, Vec3(3.5f, netherFloor, 0.5f), random = Random(2), spawnEvent = "spawn_adult_melee")
        val hoglin = world.spawnMob(MobKind.HOGLIN, Vec3(1.5f, netherFloor, 3.5f), random = Random(3))
        world.tickMobs(items, Random(1))
        assertEquals(2, hunter.group, "two piglins")
        hoglin.hurt(100f, mutableListOf(), attacker = hunter.id)
        world.tickMobs(items, Random(2))
        assertTrue(hunter.celebrating in setOf(93, 95) && friend.celebrating == hunter.celebrating, "they dance: ${hunter.celebrating} ${friend.celebrating}")
        assertTrue(hunter.celebrating in hunter.shownMarkers)
    }

    @Test
    fun `zombified piglins leave a player be till one's hurt, then come for them together`() {
        val world = nether()
        val one = world.spawnMob(MobKind.ZOMBIE_PIGMAN, Vec3(0.5f, netherFloor, 0.5f), random = Random(1))
        val two = world.spawnMob(MobKind.ZOMBIE_PIGMAN, Vec3(0.5f, netherFloor, 3.5f), random = Random(2))
        val player = Seen(1001, floatArrayOf(4.5f, netherFloor, 0.5f))
        for (t in 0 until 100) assertTrue(world.tickMobs(items, Random(t), listOf(player)).none { it.hit == 1001L }, "left them be")
        one.hurt(1f, mutableListOf(), byPlayer = true, attacker = 1001)
        for (t in 100 until 110) world.tickMobs(items, Random(t), listOf(player))
        assertEquals(1001L, one.brain.target)
        assertEquals(1001L, two.brain.target, "the other joined in")
    }

    @Test
    fun `a wither skeleton holds a stone sword, and fire doesn't hurt it`() {
        val skeleton = world.spawnMob(MobKind.WITHER_SKELETON, Vec3(0.5f, ground, 0.5f), random = Random(1))
        tick()
        assertEquals("minecraft:stone_sword", skeleton.mainhand?.item?.name)
        assertFalse(skeleton.hurt(4f, mutableListOf(), cause = "lava"))
        assertEquals("minecraft:wither", skeleton.traits.attack?.effect)
    }

    @Test
    fun `a zoglin attacks a player`() {
        val zoglin = world.spawnMob(MobKind.ZOGLIN, Vec3(0.5f, ground, 0.5f), random = Random(1))
        val player = Seen(1001, floatArrayOf(4.5f, ground, 0.5f))
        val hit = (0 until 200).any { t -> world.tickMobs(items, Random(t), listOf(player)).any { it.mob === zoglin && it.hit == 1001L } }
        assertTrue(hit)
    }

    @Test
    fun `a strider stands in lava at its top, unhurt, and shivers out of it`() {
        val lava = FlatWorld(vanillaData.blocks, listOf(block("minecraft:netherrack"), block("minecraft:lava"), block("minecraft:lava")), dimension = Dimension.NETHER)
        lava.entities = vanillaData.entities
        lava.loot = vanillaData.loot
        val strider = lava.spawnMob(MobKind.STRIDER, Vec3(0.5f, MIN_Y + 3f, 0.5f), random = Random(1))
        strider.runEvent("spawn_adult")
        val heights = mutableListOf<Float>()
        for (t in 0 until 200) {
            lava.tickMobs(items, Random(t))
            if (t >= 100) heights += strider.position.y
        }
        assertTrue(heights.all { it in MIN_Y + 1.8f..MIN_Y + 3f }, "it kept at the top of the lava: ${heights.min()}..${heights.max()}")
        assertEquals(strider.maxHealth, strider.health, "the lava didn't hurt it")
        assertFalse(strider.traits.flag(40), "warm in lava")
        val dry = world.spawnMob(MobKind.STRIDER, Vec3(0.5f, ground, 0.5f), random = Random(1))
        dry.runEvent("spawn_adult")
        tick(times = 5)
        assertTrue(dry.traits.flag(40), "it shivers out of lava")
    }

    @Test
    fun `a shulker's hold on its block is saved`() {
        val shulker = world.spawnMob(MobKind.SHULKER, Vec3(3.5f, ground, 3.5f))
        tick()
        shulker.shell!!.face = 2
        val tag = savedMob(shulker, 7)
        assertEquals(2.toByte(), tag.getByte("AttachFace"))
        assertEquals(listOf(3, ground.toInt(), 3), tag.getList("AttachPos", org.cloudburstmc.nbt.NbtType.INT, emptyList()))
        val back = world.restoreMob(MobKind.SHULKER, tag, Vec3(3.5f, ground, 3.5f), Vec3(0f, 0f, 0f), items)
        assertEquals(2, back.shell!!.face)
        assertEquals(listOf(3, ground.toInt(), 3), back.shell!!.attach.toList())
    }
}
