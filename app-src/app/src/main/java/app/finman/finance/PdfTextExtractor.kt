package app.finman.finance

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.InputStream

class PdfLockedException : Exception("PDF is password protected")

/**
 * On-device PDF text extraction via PdfBox-Android. Nothing leaves the phone.
 * Throws [PdfLockedException] when the PDF needs a password.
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
            throw PdfLockedException()
        }
        return try {
            PDFTextStripper().getText(doc)
        } finally {
            doc.close()
        }
    }
}
