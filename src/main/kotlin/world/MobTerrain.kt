package org.koremc.world

import org.koremc.entity.BlockFacts
import org.koremc.entity.Fluid
import org.koremc.entity.Terrain
import org.koremc.registry.BlockState
import org.koremc.registry.DEFAULT_FRICTION
import org.koremc.registry.damage

/**
 * A world's blocks as moving mobs and their pathfinder read them: each
 * block state's collision boxes, friction and liquid, worked out the first
 * time it's seen and kept.
 */
class MobTerrain(private val world: FlatWorld) : Terrain {
    private val facts = HashMap<Int, BlockFacts>()

    override val bottom get() = MIN_Y

    override fun chestOpen(x: Int, y: Int, z: Int) = BlockPos(x, y, z) in world.openChests

    override fun groundItems(low: FloatArray, high: FloatArray) = world.items.mapNotNull { item ->
        val p = item.position
        val mid = p.y + ITEM_SIZE / 2
        if (p.x < low[0] || p.x > high[0] || mid < low[1] || mid > high[1] || p.z < low[2] || p.z > high[2]) null else groundItemOf(item)
    }

    override fun groundItem(id: Long) = world.items.firstOrNull { it.id == id }?.let(::groundItemOf)

    private fun groundItemOf(item: ItemEntity) = org.koremc.entity.GroundItem(
        item.id, floatArrayOf(item.position.x, item.position.y + ITEM_SIZE / 2, item.position.z), item.position.y,
        item.stack.item.name, item.stack.aux, item.stack.count, item.stack.damage, item.pickupDelay,
    )
    override val top get() = MAX_Y + 1

    private fun factsOf(state: BlockState): BlockFacts = facts.getOrPut(state.networkId) {
        val traits = world.traits
        val id = state.networkId
        BlockFacts(
            name = state.name,
            properties = state.properties,
            shape = world.collisionOf(state).map { floatArrayOf(it.minX.toFloat(), it.minY.toFloat(), it.minZ.toFloat(), it.maxX.toFloat(), it.maxY.toFloat(), it.maxZ.toFloat()) },
            friction = if (id in traits) traits[id].friction else DEFAULT_FRICTION,
            fluid = when (state.liquid) {
                Liquid.WATER -> Fluid.WATER
                Liquid.LAVA -> Fluid.LAVA
                null -> null
            },
            depth = state.liquidDepth,
        )
    }

    override fun block(x: Int, y: Int, z: Int): BlockFacts? {
        if (y !in MIN_Y..MAX_Y) return BlockFacts.AIR
        // By network ID first, which spares looking up the state of a block it's met before.
        val id = world.blockAt(BlockPos(x, y, z))
        return facts[id] ?: world.blocks[id]?.let(::factsOf) ?: BlockFacts.AIR
    }

    override fun light(x: Int, y: Int, z: Int): Int = if (y !in MIN_Y..MAX_Y) 15 else world.internalLightAt(BlockPos(x, y, z))

    override fun seesSky(x: Int, y: Int, z: Int): Boolean = y > MAX_Y || y >= MIN_Y && world.skyLightAt(BlockPos(x, y, z)) >= 15

    override fun fluid(x: Int, y: Int, z: Int): BlockFacts? {
        if (y !in MIN_Y..MAX_Y) return null
        val pos = BlockPos(x, y, z)
        world.stateAt(pos)?.let { main -> if (main.liquid != null) return factsOf(main) }
        return world.liquidAt(pos)?.takeIf { it.liquid != null }?.let(::factsOf)
    }
}
