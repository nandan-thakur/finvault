package app.finman.backup

import java.io.File
import java.io.FileOutputStream

/** Recoverable two-part file transaction. The journal is synced before any live file is moved.
 * Interrupted installs roll back on the next launch, before Room or document access. */
internal object RestoreSwap {
    private fun journal(db: File) = File(db.path + ".restore-pending")
    private fun safety(file: File) = File(file.path + ".pre-restore")
    private fun remove(file: File): Boolean = !file.exists() || if (file.isDirectory) file.deleteRecursively() else file.delete()
    private fun sidecars(db: File) { listOf("-wal", "-shm", "-journal").forEach { check(remove(File(db.path + it))) } }

    fun recover(db: File, docs: File) {
        val mark = journal(db)
        if (!mark.exists()) return
        val flags = mark.readText().split(',')
        check(flags.size == 2 && flags.all { it == "true" || it == "false" }) {
            "Restore recovery needs attention. Safety copies have been kept."
        }
        sidecars(db)
        listOf(db, docs).forEachIndexed { index, live ->
            val pre = safety(live)
            if (flags[index].toBoolean()) {
                if (pre.exists()) {
                    check(remove(live) && pre.renameTo(live)) { "Could not recover the previous vault. Safety copies have been kept." }
                } else {
                    check(live.exists()) { "Previous vault is missing. Safety copies have been kept." }
                }
            } else {
                check(remove(live)) { "Could not remove an incomplete restore." }
            }
        }
        check(mark.delete()) { "Could not finish restore recovery." }
    }

    fun install(db: File, docs: File, stagedDb: File, stagedDocs: File,
        move: (File, File) -> Boolean = { from, to -> from.renameTo(to) }) {
        recover(db, docs)
        require(stagedDb.isFile && stagedDocs.isDirectory) { "Restored files are incomplete." }
        val targets = listOf(db, docs)
        // Never overwrite safety copies while a pending transaction needs them.
        targets.forEach { check(remove(safety(it))) { "Could not prepare a safety copy." } }
        db.parentFile?.mkdirs()
        val mark = journal(db)
        FileOutputStream(mark).use {
            it.write(targets.joinToString(",") { target -> target.exists().toString() }.toByteArray())
            it.fd.sync()
        }
        try {
            sidecars(db)
            targets.forEach { if (it.exists()) check(move(it, safety(it))) { "Could not stage the safety copy." } }
            check(move(stagedDb, db)) { "Could not install the restored vault." }
            check(move(stagedDocs, docs)) { "Could not install restored documents." }
            check(mark.delete()) { "Could not finish installing the restore." }
        } catch (error: Exception) {
            try {
                recover(db, docs)
            } catch (recovery: Exception) {
                throw IllegalStateException("Restore interrupted. Safety copies were kept; recovery must finish before opening the vault.", recovery)
            }
            throw IllegalStateException("Restore failed while installing. Your previous vault and documents were kept.", error)
        }
    }
}
