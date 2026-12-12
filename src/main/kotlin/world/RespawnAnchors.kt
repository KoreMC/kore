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

/** What using a respawn anchor did: charged it, with what to show for it, or set it off, as a blast. */
sealed interface AnchorUse {
    data class Charged(val used: ItemUsedOn) : AnchorUse

    data class Exploded(val blast: Blast, val changed: List<BlockPos>) : AnchorUse
}

/**
 * Uses [held] on the respawn anchor [state] at [pos], as BDS's
 * RespawnAnchorBlock does: glowstone charges one that isn't full, with its
 * sound, used up. A charged one sets a player's spawn in the Nether, which
 * Kore doesn't do yet, and anywhere else it goes off instead, if [explodes],
 * which the caller gives as the respawnBlocksExplode rule outside the Nether: it's gone, and a blast of power
 * 5 that starts fires goes off at its middle, breaking nothing if two or
 * more of its sides are water. Null for an empty anchor clicked with
 * anything but glowstone, which leaves the click to the item.
 */
fun FlatWorld.useAnchor(pos: BlockPos, state: BlockState, held: ItemStack?, explodes: Boolean): AnchorUse? {
    val charge = state.properties[ANCHOR_CHARGE] as? Int ?: 0
    if (held?.item?.name == GLOWSTONE && charge < MAX_ANCHOR_CHARGE) {
        set(pos, blocks.find(state.name, state.properties + (ANCHOR_CHARGE to charge + 1)) ?: return null)
        return AnchorUse.Charged(ItemUsedOn(listOf(pos), BlockSound(pos, "respawn_anchor.charge", -1), HeldAfter.USED_UP))
    }
    if (charge <= 0) return null
    if (!explodes) return AnchorUse.Charged(ItemUsedOn(emptyList()))
    val water = Face.entries.count { isWet(pos.side(it)) }
    set(pos, blocks.stateOf(AIR))
    return AnchorUse.Exploded(Blast(pos.centre, ANCHOR_BLAST, fire = true, breaks = water < WATER_TO_CALM, byBlock = true), listOf(pos))
}
