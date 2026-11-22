package app.finman.export

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.finman.import.ExportReadLimits
import app.finman.security.FileVault
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray

/** Records only newly-created import blob names before any of them enter vault_docs. */
internal class ImportFileJournal private constructor(
    private val context: Context,
    private val file: File,
    val names: List<String>,
) {
    fun complete() {
        // A leftover marker is harmless: recovery checks live DB references first.
        file.delete()
        active.remove(file.name)
    }

    fun rollback(database: SupportSQLiteDatabase) {
        active.remove(file.name)
        recoverOne(context, file, references(database))
    }

    companion object {
        private val active = ConcurrentHashMap.newKeySet<String>()
        private val idPattern = Regex("^[0-9a-f-]{36}$")
        @Volatile var warning: String? = null
            private set
        private fun root(context: Context) = File(context.filesDir, "import_pending")

        @Synchronized fun begin(context: Context, count: Int, database: SupportSQLiteDatabase): ImportFileJournal {
            require(count in 0..20_000)
            val directory = root(context).apply { check(mkdirs() || isDirectory) }
            val docs = FileVault.vaultDocsDir(context)
            val existing = checkNotNull(docs.list()) { "Could not inspect document storage safely." }.toSet() + references(database)
            val id = generateSequence { UUID.randomUUID().toString() }.take(10).firstOrNull { candidate ->
                !File(directory, "$candidate.pending").exists() && !File(directory, "$candidate.tmp").exists() &&
                    existing.none { it.startsWith("imp-$candidate-") }
            } ?: error("Could not reserve import storage safely.")
            val file = File(directory, "$id.pending")
            val names = List(count) { "imp-$id-${UUID.randomUUID()}.enc" }
            check(names.toSet().size == names.size) { "Could not reserve unique import files." }
            active.add(file.name)
            try {
                val temporary = File(directory, "$id.tmp")
                FileOutputStream(temporary).use {
                    it.write(JSONArray(names).toString().toByteArray(Charsets.UTF_8))
                    it.fd.sync()
                }
                check(temporary.renameTo(file)) { "Could not prepare import recovery. Check available storage." }
                return ImportFileJournal(context.applicationContext, file, names)
            } catch (failure: Throwable) {
                active.remove(file.name)
                throw failure
            }
        }

        /** Called only for the live database, after Room validates/open its schema. */
        fun recover(context: Context, database: SupportSQLiteDatabase) = recover(context) { references(database) }

        fun recover(context: Context, references: () -> Set<String>) {
            warning = null
            val referenced by lazy(references)
            root(context).listFiles()?.filter { it.name.endsWith(".pending") && it.name !in active }?.forEach {
                try { recoverOne(context, it, referenced) }
                catch (_: Exception) {
                    warning = "Interrupted import files could not be cleaned. Existing documents were kept. Check free storage and restart before importing again."
                }
            }
            root(context).listFiles()?.filter {
                it.name.endsWith(".tmp") && idPattern.matches(it.name.removeSuffix(".tmp")) &&
                    it.name.removeSuffix(".tmp") + ".pending" !in active
            }
                ?.forEach { it.delete() }
        }

        private fun references(database: SupportSQLiteDatabase): Set<String> {
            val names = mutableSetOf<String>()
            database.query("SELECT storedName FROM documents").use { cursor ->
                while (cursor.moveToNext()) names += cursor.getString(0)
            }
            return names
        }

        private fun recoverOne(context: Context, file: File, referenced: Set<String>) {
            val id = file.name.removeSuffix(".pending")
            check(idPattern.matches(id)) { "Invalid import recovery marker." }
            val bytes = file.inputStream().use { ExportReadLimits.readBytes(it, 4L * 1024 * 1024, "Import recovery marker is too large.") }
            val array = JSONArray(bytes.toString(Charsets.UTF_8))
            check(array.length() <= 20_000)
            val owned = Regex("^imp-${Regex.escape(id)}-[0-9a-f-]{36}\\.enc$")
            val names = (0 until array.length()).map { array.getString(it).also { name -> check(owned.matches(name)) } }
            val directory = FileVault.vaultDocsDir(context)
            names.filter { it !in referenced }.forEach { name ->
                val blob = File(directory, name)
                check(!blob.exists() || (blob.isFile && blob.delete())) { "Could not clean an unfinished import file." }
            }
            check(!file.exists() || file.delete()) { "Could not finish import recovery." }
        }
    }
}
