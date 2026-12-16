package org.koremc

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.LoggingEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class LoggingTest {
    private fun event(logger: String, level: Level = Level.INFO, message: String = "") = LoggingEvent().apply {
        loggerName = logger
        this.level = level
        this.message = message
    }

    @Test
    fun `each line is tagged by how much it matters, or by what a player did`() {
        assertEquals("INF", tagOf(event("Kore")))
        assertEquals("WRN", tagOf(event("Kore", Level.WARN)))
        assertEquals("ERR", tagOf(event("Kore", Level.ERROR)))
        assertEquals("DBG", tagOf(event("org.koremc.Session", Level.DEBUG)))
        assertEquals("CHT", tagOf(event("Chat")))
        assertEquals("CMD", tagOf(event("Commands")))
        assertEquals("\u001B[95mCMD\u001B[0m", ColouredTagConverter().convert(event("Commands")))
        assertEquals("\u001B[38;2;154;92;198mINF\u001B[0m", ColouredTagConverter().convert(event("Kore")), "in the game's amethyst")
    }

    @Test
    fun `lines are the game's grey in the console, words in backticks its amethyst, plain in the file, but never in what players typed`() {
        val started = event("Kore", message = "Type `help` for commands")
        assertEquals("\u001B[38;2;170;170;170mType \u001B[38;2;154;92;198mhelp\u001B[38;2;170;170;170m for commands\u001B[0m", HighlightedMessageConverter().convert(started))
        assertEquals("Type help for commands", PlainMessageConverter().convert(started))
        val said = event("Chat", message = "Steve said look at `this`")
        assertEquals("\u001B[38;2;170;170;170mSteve said look at `this`\u001B[0m", HighlightedMessageConverter().convert(said))
        assertEquals("Steve said look at `this`", PlainMessageConverter().convert(said))
    }

    @Test
    fun `the game's colours are drawn in the console as they look in the game, and left out of the file`() {
        val said = event("Chat", message = "Steve said look at my §r§dSuper Swatter§r")
        // Each §r goes back to the line's grey.
        assertEquals("\u001B[38;2;170;170;170mSteve said look at my \u001B[0m\u001B[38;2;170;170;170m\u001B[38;2;255;85;255mSuper Swatter\u001B[0m\u001B[38;2;170;170;170m\u001B[0m", HighlightedMessageConverter().convert(said))
        assertEquals("Steve said look at my Super Swatter", PlainMessageConverter().convert(said))
        // Bedrock's own: §m is redstone's colour, not strikethrough. Bold and italic are as they are, and scrambled text is plain.
        assertEquals("\u001B[38;2;151;22;7m\u001B[1mred\u001B[0m", gameColoured("§m§lred"))
        assertEquals("\u001B[3mleaning\u001B[0m and plain\u001B[0m", gameColoured("§oleaning§r and §kplain"))
        assertEquals("nothing to draw", gameColoured("nothing to draw"))
    }
}
