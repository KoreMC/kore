package org.koremc.world

import org.koremc.registry.AIR
import org.koremc.registry.BlockState
import org.koremc.registry.ItemStack

internal const val RESPAWN_ANCHOR = "minecraft:respawn_anchor"
internal const val ANCHOR_CHARGE = "respawn_anchor_charge"

/** The most charges a respawn anchor holds, one per glowstone. */
internal const val MAX_ANCHOR_CHARGE = 4

/** How strong a respawn anchor's blast is, used outside the Nether: a bed's, a little stronger than TNT. */
internal const val ANCHOR_BLAST = 5f

/** How many of its sides must be water to keep the blocks around an anchor that goes off. */
private const val WATER_TO_CALM = 2

private const val GLOWSTONE = "minecraft:glowstone"

/** What using a respawn anchor did: charged it, with what to show for it, set it off, as a blast, or set the player's spawn at it, in the Nether. */
sealed interface AnchorUse {
    data class Charged(val used: ItemUsedOn) : AnchorUse

    data class Exploded(val blast: Blast, val changed: List<BlockPos>) : AnchorUse

    data object SetsSpawn : AnchorUse
}

/** The place search for a spot to respawn at an anchor: x and z from one less to two more than where the player stood, as BDS looks. */
private const val SEARCH_FROM = -1
private const val SEARCH_TO = 2

/**
 * Uses [held] on the respawn anchor [state] at [pos], as BDS's
 * RespawnAnchorBlock does: glowstone charges one that isn't full, with its
 * sound, used up. A charged one sets a player's spawn in the Nether, where
 * [setsSpawn], and anywhere else it goes off instead, if [explodes], the
 * respawnBlocksExplode rule, says so: it's gone, and a blast of power
 * 5 that starts fires goes off at its middle, breaking nothing if two or
 * more of its sides are water. Null for an empty anchor clicked with
 * anything but glowstone, which leaves the click to the item.
 */
fun FlatWorld.useAnchor(pos: BlockPos, state: BlockState, held: ItemStack?, explodes: Boolean, setsSpawn: Boolean = false): AnchorUse? {
    val charge = state.properties[ANCHOR_CHARGE] as? Int ?: 0
    if (held?.item?.name == GLOWSTONE && charge < MAX_ANCHOR_CHARGE) {
        set(pos, blocks.find(state.name, state.properties + (ANCHOR_CHARGE to charge + 1)) ?: return null)
        return AnchorUse.Charged(ItemUsedOn(listOf(pos), BlockSound(pos, "respawn_anchor.charge", -1), HeldAfter.USED_UP))
    }
    if (charge <= 0) return null
    if (setsSpawn) return AnchorUse.SetsSpawn
    if (!explodes) return AnchorUse.Charged(ItemUsedOn(emptyList()))
    val water = Face.entries.count { isWet(pos.side(it)) }
    set(pos, blocks.stateOf(AIR))
    return AnchorUse.Exploded(Blast(pos.centre, ANCHOR_BLAST, fire = true, breaks = water < WATER_TO_CALM, byBlock = true), listOf(pos))
}

/** Where a player whose spawn is a respawn anchor comes back: at its feet, with what changed taking the charge, or nowhere, the anchor gone, or empty or blocked. */
sealed interface AnchorRespawn {
    data class At(val feet: Vec3, val changes: Changes) : AnchorRespawn
    data object Blocked : AnchorRespawn
    data object Gone : AnchorRespawn
}

/**
 * Where a player respawns at the respawn anchor at [anchor], as BDS's:
 * where they stood as they set it, [stand], if they still can, or the
 * block below, else the first spot of the place search around it, each
 * with something to stand on and nothing in the way at the feet or head.
 * A charge is taken, with the deplete sound. An anchor gone is [AnchorRespawn.Gone];
 * one out of charges, or with nowhere to stand, [AnchorRespawn.Blocked].
 */
fun FlatWorld.anchorRespawn(anchor: BlockPos, stand: BlockPos): AnchorRespawn {
    val state = stateAt(anchor)?.takeIf { it.name == RESPAWN_ANCHOR } ?: return AnchorRespawn.Gone
    val charge = state.properties[ANCHOR_CHARGE] as? Int ?: 0
    if (charge <= 0) return AnchorRespawn.Blocked
    val below = BlockPos(stand.x, stand.y - 1, stand.z)
    val around = (SEARCH_FROM..SEARCH_TO).flatMap { dx -> (SEARCH_FROM..SEARCH_TO).map { dz -> BlockPos(stand.x + dx, stand.y, stand.z + dz) } }
    val spot = (listOf(stand, below) + around).firstOrNull(::canStandAt) ?: return AnchorRespawn.Blocked
    set(anchor, blocks.find(state.name, state.properties + (ANCHOR_CHARGE to charge - 1)) ?: return AnchorRespawn.Blocked)
    val changes = Changes(emptyMap(), listOf(anchor), listOf(BlockSound(anchor, "respawn_anchor.deplete", -1)))
    return AnchorRespawn.At(Vec3(spot.x + 0.5f, spot.y.toFloat(), spot.z + 0.5f), changes)
}

/** Whether a player could stand at [at]: on something, with nothing in the way where their feet and head go. */
private fun FlatWorld.canStandAt(at: BlockPos): Boolean =
    collisionAt(BlockPos(at.x, at.y - 1, at.z)).isNotEmpty() && collisionAt(at).isEmpty() && collisionAt(BlockPos(at.x, at.y + 1, at.z)).isEmpty()

