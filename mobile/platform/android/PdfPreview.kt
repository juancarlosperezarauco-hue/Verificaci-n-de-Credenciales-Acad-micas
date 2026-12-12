package bo.edu.uagrm.credential_wallet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.min
import kotlin.math.roundToInt

/** One private, bounded PDF preview at a time; no URLs, WebView or exported files. */
class PdfPreview(context: Context) {
    private val cache = context.cacheDir
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var disposed = false
    private data class Document(val id: String, val file: File, val renderer: PdfRenderer)
    private var document: Document? = null

    init {
        // Recover only our own temporary files after a previous process termination.
        cache.listFiles { file -> file.name.startsWith("credential-preview-") && file.name.endsWith(".pdf") }
            ?.forEach { it.delete() }
    }

    fun handle(call: MethodCall, reply: MethodChannel.Result): Boolean {
        if (call.method !in setOf("openPdfPreview", "renderPdfPage", "closePdfPreview")) return false
        if (disposed) {
            reply.error("PDF_UNAVAILABLE", "La vista previa se cerró.", null)
            return true
        }
        executor.execute {
            try {
                check(!disposed)
                val value: Any? = when (call.method) {
                    "openPdfPreview" -> open(call.argument<ByteArray>("bytes"))
                    "renderPdfPage" -> render(call)
                    else -> {
                        if (call.argument<String>("handle") == document?.id) release()
                        null
                    }
                }
                main.post { if (!disposed) reply.success(value) }
            } catch (_: Exception) {
                main.post { if (!disposed) reply.error("PDF_UNAVAILABLE", "No se pudo mostrar el PDF. Puedes reintentar o descargarlo.", null) }
            }
        }
        return true
    }

    private fun open(bytes: ByteArray?): Map<String, Any> {
        require(bytes != null && bytes.size in 5..(11 * 1024 * 1024))
        require(String(bytes.copyOfRange(0, 4), Charsets.US_ASCII) == "%PDF")
        release()
        val file = File.createTempFile("credential-preview-", ".pdf", cache)
        var descriptor: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            file.writeBytes(bytes)
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            descriptor = fd
            val opened = PdfRenderer(fd)
            renderer = opened
            require(opened.pageCount in 1..30)
            val current = Document(UUID.randomUUID().toString(), file, opened)
            document = current
            return mapOf("handle" to current.id, "pages" to opened.pageCount)
        } catch (error: Exception) {
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
            file.delete()
            throw error
        } finally {
            bytes.fill(0)
        }
    }

    private fun render(call: MethodCall): ByteArray {
        val current = document ?: error("Closed preview")
        require(call.argument<String>("handle") == current.id)
        val index = call.argument<Int>("page") ?: -1
        require(index in 0 until current.renderer.pageCount)
        current.renderer.openPage(index).use { page ->
            val scale = min(1600.0 / page.width, 2000.0 / page.height)
            val width = (page.width * scale).roundToInt().coerceAtLeast(1)
            val height = (page.height * scale).roundToInt().coerceAtLeast(1)
            require(width.toLong() * height <= 3_200_000)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val output = ByteArrayOutputStream()
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output))
                require(output.size() <= 8 * 1024 * 1024)
                return output.toByteArray()
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun release() {
        val previous = document
        document = null
        try { previous?.renderer?.close() } finally { previous?.file?.delete() }
    }

    fun dispose() {
        disposed = true
        executor.execute { runCatching { release() } }
        executor.shutdown()
    }
}
