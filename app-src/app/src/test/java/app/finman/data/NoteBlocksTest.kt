package app.finman.data

import org.junit.Assert.assertEquals
import org.junit.Test

class NoteBlocksTest {
    @Test fun oldPlainBodyIsOneBlock() {
        assertEquals(listOf("hello\nworld"), NoteBlocks.decode("hello\nworld"))
        assertEquals(listOf(""), NoteBlocks.decode(""))
    }

    @Test fun singleBlockStaysPlainText() {
        assertEquals("only", NoteBlocks.encode(listOf("only")))
    }

    @Test fun multiBlockRoundTripsIncludingEmptyAndMultiline() {
        val blocks = listOf("first\nline", "", "third")
        assertEquals(blocks, NoteBlocks.decode(NoteBlocks.encode(blocks)))
    }

    @Test fun plainJoinsWithBlankLine() {
        assertEquals("a\n\nb", NoteBlocks.plain(NoteBlocks.encode(listOf("a", "b"))))
        assertEquals("legacy", NoteBlocks.plain("legacy"))
    }
}
