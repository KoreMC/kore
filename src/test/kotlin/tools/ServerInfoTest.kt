package org.koremc.tools

import org.koremc.network.JoinInfo
import org.koremc.network.serverData
import kotlin.test.Test
import kotlin.test.assertEquals

class ServerInfoTest {
    @Test
    fun `what a server says of itself on the local network reads back`() {
        val info = JoinInfo("Kore", protocol = 2259, version = "1.26.70", level = "world", players = 2, maxPlayers = 10, gameType = 0)
        val read = readServerData(serverData(info, onlineMode = true, advertisement = "x"))
        assertEquals(mapOf<String, Any>("format" to 7, "name" to "Kore", "protocol" to 2259, "version" to "1.26.70", "level" to "world", "players" to 2, "most players" to 10), read)
    }
}
