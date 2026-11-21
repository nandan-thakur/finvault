package app.finman.data

/**
 * A secure note has one title and one or more body blocks, each copyable on
 * its own. Blocks live inside the existing `body` column so there is no schema
 * change: old single-text notes read back as one block, and backup/restore
 * carries the structure with the column. A multi-block body starts with
 * [MARKER] and separates blocks with [SEP] (control characters the editor
 * cannot type). Exports and search use [plain].
 */
object NoteBlocks {
    private const val MARKER = "\u0001FVB1\u0001"
    private const val SEP = "\u0002"

    /** Blocks of a stored body. Always at least one entry. */
    fun decode(body: String): List<String> =
        if (body.startsWith(MARKER)) body.removePrefix(MARKER).split(SEP) else listOf(body)

    /** Stored form of [blocks]. One block stays plain text, same as before. */
    fun encode(blocks: List<String>): String =
        if (blocks.size <= 1) blocks.firstOrNull().orEmpty() else MARKER + blocks.joinToString(SEP)

    /** Readable text for CSV export and search: blocks separated by a blank line. */
    fun plain(body: String): String = decode(body).joinToString("\n\n")
}
