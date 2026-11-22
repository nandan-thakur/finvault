package app.finman.backup

import java.io.File
import java.util.UUID

/** Old FMB1 payloads are still installation-bound encrypted DB bytes. Validate
 * a staged copy with the current installation's key before touching live data.
 * Existing document files are retained; absent referenced files fail closed. */
internal object LegacyRestore {
    fun install(db: File, docs: File, payload: ByteArray,
        validate: (File) -> List<String>, beforeSwap: () -> Unit) = BackupOperations.exclusive {
        val root = File(db.parentFile, ".legacy_restore/${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val staged = File(root, "vault.db").apply { writeBytes(payload) }
            val references = validate(staged)
            require(references.all { it.matches(Regex("^[A-Za-z0-9._-]{1,128}$")) && it != "." && it != ".." }) {
                "This older backup contains an invalid document reference. Your vault has not changed."
            }
            val missing = references.filter { !File(docs, it).isFile }
            require(missing.isEmpty()) {
                "This older backup references ${missing.size} missing document file(s). No data was replaced. Restore on its original installation with those files, then export a fresh full backup."
            }
            val stagedDocs = File(root, "docs").apply { mkdirs() }
            if (docs.exists()) check(docs.copyRecursively(stagedDocs, overwrite = false)) {
                "Could not stage existing documents. Your vault has not changed."
            }
            beforeSwap()
            RestoreSwap.install(db, docs, staged, stagedDocs)
        } finally { root.deleteRecursively() }
    }
}
