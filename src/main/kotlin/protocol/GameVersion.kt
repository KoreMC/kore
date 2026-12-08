package org.koremc.protocol

/**
 * The versions of the game Kore speaks, oldest first, each by its protocol
 * number. A client on any of them can join, and Kore writes and reads its
 * packets as its version lays them out, as Mojang's protocol schemas for
 * each have them: https://github.com/Mojang/bedrock-protocol-docs
 *
 * [baseGameVersion] is the release whose vanilla packs every client on the
 * protocol has, for them to build on. Hotfixes speak their release's
 * protocol and add no packs, so it can be older than [title].
 */
enum class GameVersion(val protocol: Int, val title: String, val baseGameVersion: String) {
    V1_26_70(2259, "1.26.70", baseGameVersion = "1.26.70"),
    ;

    companion object {
        val OLDEST = entries.first()
        val NEWEST = entries.last()

        /** The version that speaks [protocol], if Kore speaks it. */
        fun of(protocol: Int) = entries.find { it.protocol == protocol }
    }
}
