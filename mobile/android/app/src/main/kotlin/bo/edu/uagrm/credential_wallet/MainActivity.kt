package bo.edu.uagrm.credential_wallet

import android.app.Activity
import android.content.Intent
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    private var pending: MethodChannel.Result? = null
    private var pendingBytes: ByteArray? = null
    private val saveRequest = 4107
    private val pickRequest = 4108

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "bo.edu.uagrm.credentials/documents")
            .setMethodCallHandler { call, result ->
                if (call.method == "pickFile") {
                    if (pending != null) {
                        result.error("BUSY", "Ya hay una selección pendiente.", null)
                        return@setMethodCallHandler
                    }
                    val images = call.argument<Boolean>("images") == true
                    pending = result
                    try {
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = if (images) "image/*" else "*/*"
                            putExtra(Intent.EXTRA_MIME_TYPES, if (images)
                                arrayOf("image/jpeg", "image/png") else
                                arrayOf("application/pdf", "image/jpeg", "image/png"))
                        }, pickRequest)
                    } catch (_: Exception) {
                        pending = null
                        result.error("PICK_UNAVAILABLE", "No se pudo abrir el selector de archivos.", null)
                    }
                    return@setMethodCallHandler
                }
                if (call.method != "savePdf") {
                    result.notImplemented()
                } else if (pending != null) {
                    result.error("BUSY", "Ya hay un guardado pendiente.", null)
                } else {
                    val bytes = call.argument<ByteArray>("bytes")
                    if (bytes == null || bytes.size < 5 || bytes.size > 11 * 1024 * 1024 ||
                        String(bytes.copyOfRange(0, 4), Charsets.US_ASCII) != "%PDF") {
                        result.error("INVALID_PDF", "El archivo no es un PDF válido.", null)
                        return@setMethodCallHandler
                    }
                    val name = (call.argument<String>("name") ?: "credencial.pdf")
                        .replace("/", "_").replace("\\", "_").take(120)
                    pending = result
                    pendingBytes = bytes
                    try {
                        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_TITLE, name)
                        }, saveRequest)
                    } catch (_: Exception) {
                        pending = null
                        pendingBytes = null
                        result.error("SAVE_UNAVAILABLE", "No se pudo abrir el selector de archivos.", null)
                    }
                }
            }
    }

    @Deprecated("Used by the Android document picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == pickRequest) {
            val reply = pending
            pending = null
            val uri = data?.data
            if (resultCode != Activity.RESULT_OK || uri == null) {
                reply?.success(null)
                return
            }
            Thread {
                try {
                    var name = "documento"
                    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) name = it.getString(0) ?: name
                    }
                    val limit = 5 * 1024 * 1024
                    val output = ByteArrayOutputStream()
                    contentResolver.openInputStream(uri)?.use { stream ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = stream.read(buffer)
                            if (count == -1) break
                            if (output.size() + count > limit) throw IllegalArgumentException("FILE_TOO_LARGE")
                            output.write(buffer, 0, count)
                        }
                    } ?: throw java.io.IOException("No input stream")
                    val bytes = output.toByteArray()
                    if (bytes.isEmpty()) throw IllegalArgumentException("EMPTY_FILE")
                    val safeName = name.replace("/", "_").replace("\\", "_").take(120)
                    val type = contentResolver.getType(uri) ?: "application/octet-stream"
                    runOnUiThread { reply?.success(mapOf("name" to safeName, "bytes" to bytes, "contentType" to type)) }
                } catch (_: Exception) {
                    runOnUiThread { reply?.error("PICK_FAILED", "Selecciona un PDF, JPEG o PNG de hasta 5 MiB.", null) }
                }
            }.start()
            return
        }
        if (requestCode != saveRequest) {
            super.onActivityResult(requestCode, resultCode, data)
            return
        }
        val reply = pending
        val bytes = pendingBytes
        pending = null
        pendingBytes = null
        val uri = data?.data
        if (resultCode != Activity.RESULT_OK || uri == null || bytes == null) {
            reply?.success(false)
            return
        }
        try {
            val stream = contentResolver.openOutputStream(uri)
                ?: throw java.io.IOException("No output stream")
            stream.use { it.write(bytes) }
            reply?.success(true)
        } catch (_: Exception) {
            reply?.error("SAVE_FAILED", "No se pudo guardar el PDF.", null)
        }
    }
}
