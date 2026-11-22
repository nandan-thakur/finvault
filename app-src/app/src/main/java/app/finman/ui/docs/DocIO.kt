package app.finman.ui.docs

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.FileProvider
import app.finman.data.DocumentEntry
import app.finman.security.FileVault
import java.io.File

/**
 * Document file IO + picker plumbing, extracted from the old
 * DocumentScreens.kt during the fresh-UI rebuild. Behaviour unchanged.
 */

/**
 * Registry so a FAB/row far from the picker host can launch it.
 *
 * Fixed fragility: the old version kept a single global lambda that the last
 * host to compose overwrote, and never unregistered it — with two hosts
 * composed at once (e.g. Home's quick-add host and an attachment host) the
 * first host's launcher was orphaned, and a disposed host's launcher could
 * still be invoked. This version keeps a stack: [register] returns an
 * unregister callback (called from DisposableEffect), and [pick] invokes the
 * most recently registered — i.e. the host on the visible screen.
 */
object PickTriggerRegistry {
    private val triggers = ArrayDeque<() -> Unit>()

    /** Registers a host; returns an unregister callback for onDispose. */
    fun register(launcher: ActivityResultLauncher<String>): () -> Unit = register { launcher.launch("*/*") }

    fun register(trigger: () -> Unit): () -> Unit {
        triggers.addLast(trigger)
        return { triggers.remove(trigger) }
    }

    /** Launches the picker of the most recently registered (visible) host. */
    fun pick() {
        triggers.lastOrNull()?.invoke()
    }
}

fun queryFileMeta(context: android.content.Context, uri: Uri): Triple<String, Long, String> {
    var name = "document"
    var size = -1L
    var mime = context.contentResolver.getType(uri) ?: ""
    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let {
                name = c.getString(it) ?: name
            }
            c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let {
                size = c.getLong(it)
            }
        }
    }
    return Triple(name, size, mime)
}

/**
 * Decrypts to private cache and opens with the system viewer.
 * Returns an error message when opening fails instead of swallowing it —
 * callers surface it (Snackbar on Home/Vault, Toast on detail screens).
 * Returns null on success.
 */
fun openDocument(context: android.content.Context, doc: DocumentEntry): String? {
    return try {
        val tmp = FileVault.decryptToCache(context, doc.storedName, doc.name)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tmp)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, doc.mimeType.ifEmpty { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Open ${doc.name}"))
        } catch (_: ActivityNotFoundException) {
            return "No app on this phone can open “${doc.name}”."
        }
        null
    } catch (e: Exception) {
        "Couldn’t open “${doc.name}”: ${e.message ?: "decryption failed"}"
    }
}

/**
 * Decrypts to private cache and hands the file to another app via the system
 * share sheet. Returns an error message when sharing fails instead of
 * swallowing it — callers surface it (Snackbar on Home/Vault, Toast on
 * detail screens). Returns null on success.
 *
 * No extra confirmation: the share sheet itself is the confirmation — the
 * file only leaves the vault to the app the user picks there.
 *
 * The decrypted temp file is deliberately NOT deleted here: the receiving app
 * reads it asynchronously, after this call returns. It is cleaned up by
 * [FileVault.wipeCache], called on lock, like the view-temp files.
 */
fun shareDocument(context: android.content.Context, doc: DocumentEntry): String? {
    return try {
        val tmp = FileVault.decryptToCache(context, doc.storedName, doc.name)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tmp)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = doc.mimeType.ifEmpty { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, doc.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Share ${doc.name}"))
        } catch (_: ActivityNotFoundException) {
            return "No app on this phone can share “${doc.name}”."
        }
        null
    } catch (e: Exception) {
        "Couldn’t share “${doc.name}”: ${e.message ?: "decryption failed"}"
    }
}

/**
 * Exports a decrypted copy of [doc] to the user-chosen [uri] (from the
 * system save picker). Returns a message for the caller to surface —
 * success or failure. The decrypted temp file is deleted immediately in
 * [finally]: the user chose a permanent location, so no temp copy may linger.
 */
fun saveDocumentToUri(context: android.content.Context, doc: DocumentEntry, uri: Uri): String {
    var tmp: File? = null
    return try {
        tmp = FileVault.decryptToCache(context, doc.storedName, doc.name)
        val out = context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("couldn’t open the chosen location")
        out.use { sink -> tmp.inputStream().use { it.copyTo(sink) } }
        "Saved “${doc.name}”."
    } catch (e: Exception) {
        "Couldn’t save “${doc.name}”: ${e.message ?: "export failed"}"
    } finally {
        tmp?.delete()
    }
}

