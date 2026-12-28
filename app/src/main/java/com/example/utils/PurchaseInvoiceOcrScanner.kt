package com.example.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Base64
import com.example.data.local.Product
import com.example.data.local.Supplier
import com.example.data.remote.EscaneoFacturaNube
import com.example.ui.assistant.ConversationalAssistantEngine
import com.google.mlkit.vision.text.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object PurchaseInvoiceOcrScanner {

    fun createTempCameraImageFile(context: Context): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(context.cacheDir, "invoice_ocr_$timeStamp.jpg")
    }

    /**
     * Lee la factura en la nube: la foto va a la funcion de Supabase, que guarda la clave de
     * Gemini y devuelve el JSON ya organizado. En el telefono no se hace OCR ni se carga ML Kit.
     * Sin internet o sin sesion no hay lectura: se devuelve SIN_CONEXION con el motivo, para que
     * la pantalla lo diga claro en vez de fallar en silencio.
     */
    suspend fun scanAndExtractInvoice(
        context: Context,
        imageUri: Uri,
        accessToken: String?,
        existingProducts: List<Product>,
        existingSuppliers: List<Supplier>
    ): Result<ParsedInvoiceOcrResult> = withContext(Dispatchers.IO) {
        try {
            if (!hayInternet(context)) {
                return@withContext Result.success(
                    sinConexionResult(
                        "Sin internet. La lectura de facturas ahora se hace en la nube: conéctate y vuelve a intentar, o agrega los renglones a mano."
                    )
                )
            }
            if (accessToken.isNullOrBlank()) {
                return@withContext Result.success(
                    sinConexionResult(
                        "Sin sesión del negocio. Entra con el correo y la contraseña para leer facturas en la nube, o agrega los renglones a mano."
                    )
                )
            }

            val base64Image = encodeUriToJpegBase64(context, imageUri)
            if (base64Image.isBlank()) {
                return@withContext Result.failure(
                    Exception("No se pudo abrir la foto de la factura. Tómala otra vez.")
                )
            }

            val suppliersSummary = ConversationalAssistantEngine.buildSuppliersSummary(existingSuppliers)
            val catalogSummary = ConversationalAssistantEngine.buildCatalogSummary(existingProducts)

            val lectura = EscaneoFacturaNube.leerFactura(
                accessToken = accessToken,
                imageBase64 = base64Image,
                suppliersSummary = suppliersSummary,
                catalogSummary = catalogSummary
            )

            val error = lectura.exceptionOrNull()
            if (error != null) {
                val mensaje = error.localizedMessage ?: "No se pudo leer la factura en la nube."
                return@withContext if (error is EscaneoFacturaNube.ErrorNube && error.sinConexion) {
                    Result.success(sinConexionResult(mensaje))
                } else {
                    Result.success(
                        aiFailedResult(
                            "No se pudo leer la factura con IA. $mensaje Agrega los renglones a mano."
                        )
                    )
                }
            }

            val respuesta = lectura.getOrThrow()
            val parsed = PurchaseInvoiceOcrParser.parseFromGeminiJson(
                jsonText = respuesta.jsonText,
                rawOcrText = "",
                existingProducts = existingProducts,
                existingSuppliers = existingSuppliers
            )
            if (parsed != null && parsed.items.isNotEmpty()) {
                return@withContext Result.success(parsed)
            }

            val motivo = if (respuesta.truncated) {
                "La respuesta de la IA se cortó por longitud."
            } else {
                "La IA respondió pero no devolvió renglones."
            }
            Result.success(
                aiFailedResult("No se pudo leer la factura con IA. Motivo: $motivo Agrega los renglones a mano.")
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Lectura local por expresiones regulares. Solo se ejecuta cuando el usuario la pide
     * con el botón explícito de la pantalla; nunca de forma automática.
     */
    suspend fun extractInvoiceLocally(
        rawOcrText: String,
        existingProducts: List<Product>,
        existingSuppliers: List<Supplier>
    ): Result<ParsedInvoiceOcrResult> = withContext(Dispatchers.IO) {
        try {
            if (rawOcrText.isBlank()) {
                Result.failure(Exception("No hay texto OCR para leer. Toma la foto otra vez o agrega los renglones a mano."))
            } else {
                Result.success(
                    PurchaseInvoiceOcrParser.parseFromRawText(
                        rawText = rawOcrText,
                        existingProducts = existingProducts,
                        existingSuppliers = existingSuppliers
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun sinConexionResult(message: String) = ParsedInvoiceOcrResult(
        supplierName = "",
        invoiceNumber = "",
        totalAmountUsd = 0.0,
        items = emptyList(),
        rawText = "",
        preProcessedText = "",
        usedGeminiVision = false,
        readStatus = InvoiceReadStatus.SIN_CONEXION,
        readMessage = message
    )

    private fun aiFailedResult(message: String) = ParsedInvoiceOcrResult(
        supplierName = "",
        invoiceNumber = "",
        totalAmountUsd = 0.0,
        items = emptyList(),
        rawText = "",
        preProcessedText = "",
        usedGeminiVision = false,
        readStatus = InvoiceReadStatus.AI_FAILED,
        readMessage = message
    )

    /** Conexion con internet disponible ahora mismo. */
    private fun hayInternet(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val red = cm.activeNetwork ?: return false
            val capacidades = cm.getNetworkCapabilities(red) ?: return false
            capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    /**
     * Reconstruye filas visuales ordenando las líneas de ML Kit por su coordenada vertical (Y)
     * y agrupando columnas horizontales de izquierda a derecha separadas por " | ".
     */
    internal fun buildStructuredOcrText(visionText: Text): String {
        val allLines = visionText.textBlocks
            .flatMap { it.lines }
            .filter { it.text.isNotBlank() && it.boundingBox != null }

        if (allLines.isEmpty()) {
            return visionText.text.trim()
        }

        val sortedByY = allLines.sortedBy { it.boundingBox!!.centerY() }
        val rows = mutableListOf<MutableList<Text.Line>>()

        for (line in sortedByY) {
            val box = line.boundingBox!!
            val lineCenterY = box.centerY()
            val lineHeight = box.height().coerceAtLeast(12)

            val matchingRow = rows.lastOrNull()?.takeIf { currentRow ->
                val refBox = currentRow.first().boundingBox!!
                val rowCenterY = currentRow.map { it.boundingBox!!.centerY() }.average()
                val tolerance = maxOf(lineHeight, refBox.height(), 14) * 0.55
                abs(lineCenterY - rowCenterY) <= tolerance
            }

            if (matchingRow != null) {
                matchingRow.add(line)
            } else {
                rows.add(mutableListOf(line))
            }
        }

        val reconstructed = rows.joinToString("\n") { row ->
            row.sortedBy { it.boundingBox!!.left }
                .joinToString("  |  ") { it.text.trim() }
        }.trim()

        return reconstructed.ifBlank { visionText.text.trim() }
    }

    internal fun decodeOrientedBitmap(context: Context, uri: Uri, maxDim: Int = 1600): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            var sampleSize = 1
            val w = boundsOpts.outWidth
            val h = boundsOpts.outHeight
            if (w <= 0 || h <= 0) return null
            if (w > maxDim || h > maxDim) {
                val halfW = w / 2
                val halfH = h / 2
                while ((halfW / sampleSize) >= maxDim || (halfH / sampleSize) >= maxDim) {
                    sampleSize *= 2
                }
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decodedBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val rotationDegrees = try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (_: Exception) {
                0f
            }

            val orientedBitmap = if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                Bitmap.createBitmap(decodedBitmap, 0, 0, decodedBitmap.width, decodedBitmap.height, matrix, true)
                    .also { if (it !== decodedBitmap) decodedBitmap.recycle() }
            } else {
                decodedBitmap
            }

            val maxCurrent = maxOf(orientedBitmap.width, orientedBitmap.height)
            if (maxCurrent > maxDim && maxDim > 0) {
                val scale = maxDim.toFloat() / maxCurrent.toFloat()
                val targetW = (orientedBitmap.width * scale).toInt().coerceAtLeast(1)
                val targetH = (orientedBitmap.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(orientedBitmap, targetW, targetH, true)
                    .also { if (it !== orientedBitmap) orientedBitmap.recycle() }
            } else {
                orientedBitmap
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun compressBitmapToJpegBytes(
        bitmap: Bitmap,
        quality: Int = 85,
        targetMaxBytes: Int = 0
    ): ByteArray {
        var currentQuality = quality.coerceIn(30, 95)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, currentQuality, out)
        if (targetMaxBytes > 0) {
            while (out.size() > targetMaxBytes && currentQuality > 50) {
                out.reset()
                currentQuality -= 10
                bitmap.compress(Bitmap.CompressFormat.JPEG, currentQuality, out)
            }
        }
        return out.toByteArray()
    }

    private fun encodeUriToJpegBase64(context: Context, uri: Uri): String {
        val orientedBitmap = decodeOrientedBitmap(context, uri, maxDim = 1600) ?: return ""
        return try {
            val bytes = compressBitmapToJpegBytes(orientedBitmap, quality = 84)
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        } finally {
            orientedBitmap.recycle()
        }
    }
}
