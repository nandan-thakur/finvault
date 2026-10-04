package app.finman.finance

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.InputStream

class PdfLockedException : Exception("PDF is password protected")
class PdfWrongPasswordException : Exception("That password didn't open the PDF. Check for typos or extra spaces and try again.")

/**
 * On-device PDF text extraction via PdfBox-Android. Nothing leaves the phone.
 * Throws [PdfLockedException] when the PDF needs a password and none was given,
 * [PdfWrongPasswordException] when the given password didn't work.
 */
object PdfTextExtractor {
    @Volatile
    private var inited = false

    fun extract(context: Context, input: InputStream, password: String? = null): String {
        if (!inited) {
            PDFBoxResourceLoader.init(context.applicationContext)
            inited = true
        }
        val doc = try {
            if (password.isNullOrEmpty()) PDDocument.load(input) else PDDocument.load(input, password)
        } catch (e: InvalidPasswordException) {
            throw if (password.isNullOrEmpty()) PdfLockedException() else PdfWrongPasswordException()
        } catch (e: java.io.IOException) {
            // Some encrypted PDFs fail with a plain IOException rather than
            // InvalidPasswordException; treat password/decrypt failures the same way.
            val msg = e.message.orEmpty()
            if (msg.contains("password", ignoreCase = true) || msg.contains("decrypt", ignoreCase = true)) {
                throw if (password.isNullOrEmpty()) PdfLockedException() else PdfWrongPasswordException()
            }
            throw e
        }
        return try {
            PDFTextStripper().getText(doc)
        } finally {
            doc.close()
        }
    }
}
