package org.koremc.bench

import org.koremc.GameData
import org.koremc.ServerConfig
import org.koremc.Sessions
import org.koremc.network.NetherNetConnection
import org.koremc.registry.vanillaData
import org.koremc.world.FlatWorld
import org.koremc.world.MobKind
import org.koremc.world.Vec3
import org.koremc.world.spawnMob
import java.security.interfaces.ECPublicKey
import java.util.concurrent.Callable
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The mobs a survival server has about, in roughly the mix it has them. */
private val MOB_MIX = listOf(
    MobKind.ZOMBIE, MobKind.SKELETON, MobKind.SPIDER, MobKind.CREEPER, MobKind.COW, MobKind.SHEEP, MobKind.PIG, MobKind.CHICKEN,
)

/**
 * A server tick, as the game loop runs it, timed with players walking about
 * and mobs around them: what it leaves of the 50 ms a tick has. Their
 * connections are open to nothing, so the packets they're sent are built,
 * encoded and compressed but go nowhere: the transport is timed apart.
 */
fun tickBench() {
    println("\n== Ticks (50 ms each at most)")
    for ((players, mobs) in listOf(1 to 0, 10 to 0, 1 to 200, 10 to 200, 20 to 500, 40 to 500, 20 to 1000)) tickRun(players, mobs)
}

private fun tickRun(players: Int, mobs: Int) {
    val world = FlatWorld(vanillaData.blocks, listOf("minecraft:bedrock", "minecraft:dirt", "minecraft:dirt", "minecraft:grass_block").map { vanillaData.blocks.defaultOf(it)!! })
    world.entities = vanillaData.entities
    world.loot = vanillaData.loot
    world.rules.set("doMobSpawning", false)
    val game = GameData.of(vanillaData, world, maxPlayers = 100)
    val loop = CapturingLoop()
    val sessions = Sessions(ServerConfig(protocol = PROTOCOL, viewDistance = 8, maxPlayers = 100), game, authenticator, loop)
    val clients = (0 until players).map { i ->
        lateinit var connection: NetherNetConnection
        val client = FakeClient("Player$i") { sessions.receive(connection, it) }
        connection = NetherNetConnection("network-$i", 65536, client.key.public as ECPublicKey)
        sessions.connect(connection)
        client.logIn(0, "200$i")
        client
    }
    val ground = -60f
    val random = Random(1)
    repeat(mobs) {
        val angle = random.nextDouble(0.0, 2 * Math.PI)
        val r = random.nextDouble(4.0, 40.0)
        world.spawnMob(MOB_MIX[it % MOB_MIX.size], Vec3((cos(angle) * r).toFloat(), ground, (sin(angle) * r).toFloat()), random = random)
    }
    var tick = 0
    // Each player walks a circle of their own about the spawn, a step a tick.
    fun step() {
        clients.forEachIndexed { i, client ->
            val a = (tick + i * 37) * 0.02
            val r = 6.0 + i % 10
            val x = (cos(a) * r).toFloat()
            val z = (sin(a) * r).toFloat()
            client.moves(x, ground + 1.62f, z, yaw = (a * 57.3).toFloat(), dx = (-sin(a) * r * 0.02).toFloat(), dz = (cos(a) * r * 0.02).toFloat())
        }
        loop.runTick()
        tick++
    }
    val stats = measure(200, 400) { step() }
    val alive = world.mobs.size
    println("%2d players, %4d mobs (%4d left): %s".format(players, mobs, alive, stats))
}

/**
 * The game loop's executor, as Sessions schedules on it, run by hand: its
 * tick when the bench says, and tasks it schedules on the next tick.
 */
private class CapturingLoop : ScheduledThreadPoolExecutor(1) {
    private var tick: Runnable? = null
    private val later = ArrayList<Runnable>()

    override fun scheduleAtFixedRate(command: Runnable, initialDelay: Long, period: Long, unit: TimeUnit): ScheduledFuture<*> {
        tick = command
        return super.schedule({}, 1, TimeUnit.DAYS)
    }

    override fun schedule(command: Runnable, delay: Long, unit: TimeUnit): ScheduledFuture<*> {
        later += command
        return super.schedule({}, 1, TimeUnit.DAYS)
    }

    override fun <V> schedule(callable: Callable<V>, delay: Long, unit: TimeUnit): ScheduledFuture<V> = super.schedule(callable, 1, TimeUnit.DAYS)

    fun runTick() {
        val due = later.toList()
        later.clear()
        due.forEach(Runnable::run)
        tick?.run()
    }
}
