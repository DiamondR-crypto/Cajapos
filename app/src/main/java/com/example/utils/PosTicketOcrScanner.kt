package com.example.utils

import android.content.Context
import com.example.data.repository.GeminiRepository
import java.io.File

/**
 * Lectura automatica de tickets del punto de venta.
 *
 * Estaba hecha con ML Kit, que metia 41 MB de modelos y librerias nativas en el APK. Se saco: en
 * esta version los datos del ticket se cargan a mano en el dialogo, que ya tiene todos los campos.
 * La clase queda con la utilidad de archivo temporal, que la usa el dialogo para la camara.
 */
object PosTicketOcrScanner {

    /** La lectura automatica no esta en esta version: la interfaz esconde los botones de foto. */
    const val disponible = false

    fun createTempCameraImageFile(context: Context): File {
        val carpeta = File(context.cacheDir, "tickets").apply { if (!exists()) mkdirs() }
        return File(carpeta, "ticket_${System.currentTimeMillis()}.jpg")
    }

    suspend fun scanAndExtractTicket(
        context: Context,
        imageUri: android.net.Uri,
        geminiRepository: GeminiRepository
    ): Result<ParsedPosTicketResult> = Result.failure(
        IllegalStateException(
            "La lectura automática de tickets no está en esta versión. Cargá los datos a mano."
        )
    )
}
