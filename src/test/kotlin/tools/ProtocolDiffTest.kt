package org.koremc.tools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProtocolDiffTest {
    @Test
    fun `Kore's packets are found in its source, sent and read`() {
        val packets = korePackets().associateBy { it.constant }
        assertEquals(KorePacket(86, "PLAY_SOUND", "src/main/kotlin/protocol/Sounds.kt:7", sent = true, read = false), packets["PLAY_SOUND"])
        assertEquals(144, packets.getValue("PLAYER_AUTH_INPUT").id)
        assertTrue(packets.getValue("PLAYER_AUTH_INPUT").read)
        val text = packets.getValue("TEXT")
        assertTrue(text.sent && text.read, "Text goes both ways")
    }

    @Test
    fun `the diff keeps a line of context around each change`() {
        val old = listOf("a", "b", "c", "d", "e", "f")
        val new = listOf("a", "b", "c", "x", "e", "f")
        assertEquals(listOf("  ...", "  c", "+ x", "- d", "  e", "  ..."), diffLines(old, new))
        assertEquals(listOf("+ a"), diffLines(emptyList(), listOf("a")))
    }

    // A packet, its payload and a type in it, in the shape of Mojang's schemas.
    private fun docs(tag: String, protocol: Int, id: Int, fields: String, extra: Map<String, String> = emptyMap()) = Schemas.parse(tag, mapOf(
        "PlaySoundPacket" to """{"title": "PlaySoundPacket", "x-protocol-version": $protocol, "${'$'}ref": "./PlaySoundPacketPayload.json", "${'$'}metaProperties": {"[cereal:packet]": $id}}""",
        "PlaySoundPacketPayload" to """{"x-protocol-version": $protocol, "description": "about it", "type": "object", "properties": {$fields}, "required": ["Name"]}""",
        "BlockPos" to """{"type": "object", "properties": {"x": {"type": "integer", "x-underlying-type": "int32", "x-ordinal-index": 0}}}""",
    ) + extra)

    private val name = """"Name": {"type": "string", "x-ordinal-index": 0}, "Position": {"${'$'}ref": "./BlockPos.json", "x-ordinal-index": 1}"""

    @Test
    fun `a field added to a packet is shown, in order, and the packet named`() {
        val old = docs("old", 1, 86, name, mapOf("PlaySoundPacketPayload" to """{"x-protocol-version": 1, "description": "other words", "type": "object", "properties": {$name}, "required": ["Name"]}"""))
        val new = docs("new", 2, 86, """$name, "Delay": {"type": "number", "x-underlying-type": "float", "x-ordinal-index": 2}""")
        val sound = KorePacket(86, "PLAY_SOUND", "Sounds.kt:7", sent = true, read = false)
        val report = diffProtocol(old, new, listOf(sound))

        assertTrue("- **PlaySound** (86, sent by Kore, Sounds.kt:7): PlaySoundPacketPayload" in report, report)
        assertTrue("  ...\n  #1 Position: BlockPos (optional)\n+ #2 Delay: float (optional)\n" in report, report)
        assertTrue("Packet IDs that moved" !in report, "only the description changed besides")
    }

    @Test
    fun `a type deep in a packet changing counts, and so does a packet's ID moving`() {
        val old = docs("old", 1, 86, name)
        val new = docs("new", 2, 90, name, mapOf("BlockPos" to """{"type": "object", "properties": {"x": {"type": "integer", "x-underlying-type": "int64", "x-ordinal-index": 0}}}"""))
        val report = diffProtocol(old, new, listOf(KorePacket(86, "PLAY_SOUND", "Sounds.kt:7", sent = true, read = false)))

        assertTrue("PLAY_SOUND = 86 (Sounds.kt:7): PlaySound is now 90" in report, report)
        assertTrue("+ #0 x: int64 (optional)\n- #0 x: int32 (optional)" in report, report)
    }

    @Test
    fun `an enum shows its values, so one renumbered shows`() {
        val enum = Schemas.parse("t", mapOf("Kind" to """{"type": "integer", "enum": ["A", "B"], "x-enum-binary-value": [0, 2], "x-underlying-type": "uint8"}""")).types.getValue("Kind")
        assertEquals(listOf("A = 0", "B = 2", "x-underlying-type: \"uint8\""), describe(enum))
    }
}
