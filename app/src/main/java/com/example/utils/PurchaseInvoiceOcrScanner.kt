package com.example.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import com.example.data.local.Product
import com.example.data.local.Supplier
import com.example.data.repository.GeminiRepository
import com.example.ui.assistant.ConversationalAssistantEngine
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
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

    suspend fun scanAndExtractInvoice(
        context: Context,
        imageUri: Uri,
        geminiRepository: GeminiRepository,
        existingProducts: List<Product>,
        existingSuppliers: List<Supplier>
    ): Result<ParsedInvoiceOcrResult> = withContext(Dispatchers.IO) {
        try {
            // 1. Reconocimiento de texto en dispositivo con ML Kit + reconstrucción espacial de filas/columnas
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val inputImage = InputImage.fromFilePath(context, imageUri)
            val visionText = try {
                recognizer.process(inputImage).await()
            } finally {
                recognizer.close()
            }
            val rawOcrText = buildStructuredOcrText(visionText)

            // 2. Pre-procesamiento inteligente con Gemini (Imagen + texto OCR alineado, o texto OCR solo si falla imagen)
            if (geminiRepository.hasValidApiKey()) {
                val suppliersSummary = ConversationalAssistantEngine.buildSuppliersSummary(existingSuppliers)
                val catalogSummary = ConversationalAssistantEngine.buildCatalogSummary(existingProducts)
                val base64Image = encodeUriToJpegBase64(context, imageUri)

                if (base64Image.isNotBlank() || rawOcrText.isNotBlank()) {
                    val aiImageJson = geminiRepository.extractPurchaseInvoiceFromImage(
                        imageBase64 = base64Image,
                        ocrRawText = rawOcrText,
                        suppliersSummary = suppliersSummary,
                        catalogSummary = catalogSummary
                    ).getOrNull()

                    val parsedFromImage = aiImageJson?.let {
                        PurchaseInvoiceOcrParser.parseFromGeminiJson(
                            jsonText = it,
                            rawOcrText = rawOcrText,
                            existingProducts = existingProducts,
                            existingSuppliers = existingSuppliers
                        )
                    }
                    if (parsedFromImage != null && hasUsefulExtraction(parsedFromImage)) {
                        return@withContext Result.success(parsedFromImage)
                    }

                    // Segundo intento: pre-procesar exclusivamente el texto OCR si la imagen falló o no devolvió ítems
                    if (rawOcrText.isNotBlank()) {
                        val aiTextJson = geminiRepository.preProcessAndExtractPurchaseInvoiceFromText(
                            ocrRawText = rawOcrText,
                            suppliersSummary = suppliersSummary,
                            catalogSummary = catalogSummary
                        ).getOrNull()

                        val parsedFromText = aiTextJson?.let {
                            PurchaseInvoiceOcrParser.parseFromGeminiJson(
                                jsonText = it,
                                rawOcrText = rawOcrText,
                                existingProducts = existingProducts,
                                existingSuppliers = existingSuppliers
                            )
                        }
                        if (parsedFromText != null && hasUsefulExtraction(parsedFromText)) {
                            return@withContext Result.success(parsedFromText)
                        }
                    }
                }
            }

            // 3. Fallback determinista 100% local a partir del texto alineado por filas
            val parsedLocal = PurchaseInvoiceOcrParser.parseFromRawText(
                rawText = rawOcrText,
                existingProducts = existingProducts,
                existingSuppliers = existingSuppliers
            )
            Result.success(parsedLocal)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun hasUsefulExtraction(parsed: ParsedInvoiceOcrResult): Boolean {
        return parsed.items.isNotEmpty() ||
            parsed.supplierName.isNotBlank() ||
            parsed.invoiceNumber.isNotBlank() ||
            parsed.totalAmountUsd > 0.0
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

    private fun encodeUriToJpegBase64(context: Context, uri: Uri): String {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val maxDim = 1600
            var sampleSize = 1
            val w = boundsOpts.outWidth
            val h = boundsOpts.outHeight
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
            } ?: return ""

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

            try {
                val out = ByteArrayOutputStream()
                orientedBitmap.compress(Bitmap.CompressFormat.JPEG, 84, out)
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } finally {
                orientedBitmap.recycle()
            }
        } catch (_: Exception) {
            ""
        }
    }
}
