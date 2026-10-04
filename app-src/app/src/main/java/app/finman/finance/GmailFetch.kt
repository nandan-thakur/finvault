package app.finman.finance

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.google.api.client.extensions.android.http.AndroidHttp
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.gmail.Gmail
import com.google.api.services.gmail.GmailScopes
import com.google.api.services.gmail.model.MessagePart
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Gmail statement fetch (read-only). Same Google account as Drive backup, but
 * a separate sign-in scope ([GmailScopes.GMAIL_READONLY] — restricted).
 *
 * REQUIRES: the Gmail API enabled for the Cloud project + the user added as a
 * test user while the consent screen is in testing mode (same as Drive).
 * API errors are surfaced raw so they're diagnosable.
 */
object GmailFetch {
    const val SCOPE = GmailScopes.GMAIL_READONLY

    fun signInOptions(): GoogleSignInOptions =
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(SCOPE))
            .build()

    fun client(context: Context): GoogleSignInClient =
        GoogleSignIn.getClient(context, signInOptions())

    fun signInIntent(context: Context): Intent = client(context).signInIntent

    /** Last account that actually granted the Gmail scope (null → sign in). */
    fun signedInAccount(context: Context): GoogleSignInAccount? =
        GoogleSignIn.getLastSignedInAccount(context)?.takeIf {
            GoogleSignIn.hasPermissions(it, Scope(SCOPE))
        }

    private fun service(context: Context, account: GoogleSignInAccount): Gmail {
        val credential = GoogleAccountCredential.usingOAuth2(context, listOf(SCOPE))
        credential.selectedAccount = account.account
        return Gmail.Builder(
            AndroidHttp.newCompatibleTransport(),
            GsonFactory.getDefaultInstance(),
            credential,
        ).setApplicationName("FinMan").build()
    }

    data class FoundMessage(val id: String, val subject: String?)

    data class PdfAttachment(
        val messageId: String,
        val attachmentId: String,
        val filename: String,
        val subject: String?,
    )

    private val gmailDate = DateTimeFormatter.ofPattern("yyyy/MM/dd")

    /**
     * Statement emails from one sender in [from]..[to] (email received date,
     * inclusive start, exclusive end — Gmail's after:/before: semantics).
     */
    fun search(
        context: Context,
        account: GoogleSignInAccount,
        sender: String,
        from: LocalDate,
        to: LocalDate,
    ): List<FoundMessage> {
        val q = "from:$sender has:attachment after:${from.format(gmailDate)} before:${to.format(gmailDate)}"
        val gmail = service(context, account)
        val out = mutableListOf<FoundMessage>()
        var pageToken: String? = null
        do {
            val resp = gmail.users().messages().list("me")
                .setQ(q)
                .setMaxResults(50L)
                .setPageToken(pageToken)
                .execute()
            for (m in resp.messages.orEmpty()) {
                val full = gmail.users().messages().get("me", m.id)
                    .setFormat("metadata")
                    .setMetadataHeaders(listOf("Subject"))
                    .execute()
                val subject = full.payload?.headers
                    ?.firstOrNull { it.name.equals("Subject", ignoreCase = true) }?.value
                out += FoundMessage(m.id, subject)
            }
            pageToken = resp.nextPageToken
        } while (pageToken != null)
        return out
    }

    /** PDF attachments of one message (with the message subject attached). */
    fun pdfAttachments(
        context: Context,
        account: GoogleSignInAccount,
        message: FoundMessage,
    ): List<PdfAttachment> {
        val gmail = service(context, account)
        val msg = gmail.users().messages().get("me", message.id).setFormat("full").execute()
        val out = mutableListOf<PdfAttachment>()
        fun walk(parts: List<MessagePart>?) {
            for (p in parts.orEmpty()) {
                val filename = p.filename.orEmpty()
                val attachId = p.body?.attachmentId
                if (filename.endsWith(".pdf", ignoreCase = true) && attachId != null) {
                    out += PdfAttachment(message.id, attachId, filename, message.subject)
                }
                walk(p.parts)
            }
        }
        walk(msg.payload?.parts)
        return out
    }

    fun download(
        context: Context,
        account: GoogleSignInAccount,
        attachment: PdfAttachment,
    ): ByteArray {
        val gmail = service(context, account)
        val resp = gmail.users().messages().attachments()
            .get("me", attachment.messageId, attachment.attachmentId)
            .execute()
        // Gmail returns base64url.
        return android.util.Base64.decode(resp.data, android.util.Base64.URL_SAFE)
    }

    /**
     * Card nickname hint from the statement email subject, e.g. "Regalia".
     * Subjects carry the product name for most banks (verified 2026-10-04).
     */
    fun nicknameFromSubject(bankId: String, subject: String?): String? {
        if (subject.isNullOrBlank()) return null
        val s = subject.trim()
        val raw: String? = when (bankId) {
            "hdfc_cc" ->
                Regex("""Your HDFC Bank - (.+?) (?:HDFC Bank )?Credit Card Statement""").find(s)
                    ?.groupValues?.get(1)
            "axis_cc" ->
                Regex("""Your (.+?) Credit Card Statement ending""").find(s)
                    ?.groupValues?.get(1)
                    ?.removePrefix("Axis Bank ")?.removeSuffix(" Axis Bank")
                    ?.substringBefore(" Axis Bank")?.trim()
            "hsbc_cc" ->
                Regex("""\((.+?)\)""").find(s)?.groupValues?.get(1)
                    ?.replace("HSBC", "", ignoreCase = true)
                    ?.replace("Credit Card", "", ignoreCase = true)?.trim()
            "sbi_card" ->
                Regex("""Your (.+?) Monthly Statement""").find(s)?.groupValues?.get(1)
                    ?.removeSuffix(" SBI Card")?.trim()
            "icici_cc" ->
                Regex("""^(.+?) ICICI Bank Credit Card Statement""").find(s)?.groupValues?.get(1)
            else -> null
        }
        return raw?.takeIf { it.isNotBlank() }?.let { titleCase(it) }
    }

    private fun titleCase(s: String): String =
        s.split(" ").joinToString(" ") { w ->
            w.replaceFirstChar { it.uppercase() } + w.drop(1).lowercase()
        }
}
