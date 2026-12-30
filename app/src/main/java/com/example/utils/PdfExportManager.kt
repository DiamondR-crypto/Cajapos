package com.example.utils

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import com.example.data.local.CasheaSettlement
import com.example.data.local.DeliveryNote
import com.example.data.local.DeliveryNoteItem
import com.example.data.local.Expense
import com.example.data.local.PosTerminalRecord
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.local.PurchaseInvoice
import com.example.data.local.Quote
import com.example.data.local.QuoteItem
import com.example.data.local.Sale
import com.example.utils.Garantia
import com.example.data.local.SaleItem
import com.example.data.local.Supplier
import com.example.ui.components.TicketUtils
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfExportManager {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val LEFT_MARGIN = 34f
    private const val RIGHT_MARGIN = PAGE_WIDTH - 34f
    private const val CONTENT_WIDTH = RIGHT_MARGIN - LEFT_MARGIN
    private const val BOTTOM_LIMIT = PAGE_HEIGHT - 38f

    /** Hoja de medicion: mas alta que cualquier documento real de una sola hoja. */
    private const val ALTO_MEDICION = 12000

    /** Alto minimo de una hoja ajustada, para que un ticket corto no quede como una tirilla. */
    private const val ALTO_MINIMO = 240

    /** Alto de la hoja unica cuando el documento se dibuja a imagen (pruebas de regresion visual). */
    private const val ALTO_IMAGEN = 1700

    /**
     * Escala tipografica unica de los documentos: factura, presupuesto, nota de entrega y reporte.
     * Todos usan estos tamanos y la misma familia, asi un documento no se ve distinto del otro.
     */
    private const val TEXTO_MINI = 7.5f
    private const val TEXTO_CHICO = 8f
    private const val TEXTO_BASE = 8.5f
    private const val TEXTO_MEDIO = 9f
    private const val TEXTO_DESTACADO = 9.5f
    private const val TITULO_SECCION = 11f
    private const val TITULO = 12f
    private const val TITULO_GRANDE = 14.5f

    private val COLOR_NAVY = Color.parseColor("#0F172A")
    private val COLOR_INDIGO = Color.parseColor("#1E3A8A")
    private val COLOR_TEXT_DARK = Color.parseColor("#0F172A")
    private val COLOR_TEXT_MUTED = Color.parseColor("#64748B")
    private val COLOR_BORDER = Color.parseColor("#CBD5E1")
    private val COLOR_ROW_ALT = Color.parseColor("#F8FAFC")
    private val COLOR_HEADER_BG = Color.parseColor("#E2E8F0")
    private val COLOR_EMERALD = Color.parseColor("#059669")
    private val COLOR_EMERALD_BG = Color.parseColor("#ECFDF5")
    private val COLOR_RED = Color.parseColor("#DC2626")
    private val COLOR_RED_BG = Color.parseColor("#FEF2F2")
    private val COLOR_AMBER = Color.parseColor("#B45309")
    private val COLOR_AMBER_BG = Color.parseColor("#FFFBEB")

    fun copyFileToUri(context: Context, sourceFile: File, targetUri: Uri): Boolean {
        return try {
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
                out.flush()
            } ?: return false
            // Copia fija en la carpeta de documentos de la app, ademas del destino elegido.
            // El PDF se arma en la cache, que Android puede vaciar; esta copia queda.
            try {
                com.example.documentos.DocumentosApp.guardarCopiaDeArchivo(context, sourceFile)
            } catch (_: Exception) {
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun sharePdfFile(
        context: Context,
        file: File,
        subject: String = file.nameWithoutExtension
    ) {
        try {
            val uri = TicketUtils.getUriForFile(context, file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, subject)
                clipData = android.content.ClipData.newUri(context.contentResolver, file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Compartir PDF").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "No se pudo compartir el archivo PDF", Toast.LENGTH_SHORT).show()
        }
    }

    fun openPdfFile(context: Context, file: File) {
        try {
            val uri = TicketUtils.getUriForFile(context, file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Abrir PDF").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            e.printStackTrace()
            sharePdfFile(context, file)
        }
    }

    /** Un renglon del detalle de pagos: importe en dolares, en bolivares, o un texto suelto. */
    private class PagoLinea(
        val etiqueta: String,
        var usd: Double?,
        var bs: Double,
        val libre: String? = null
    )

    private class PagedPdfCanvas(
        private val storeName: String,
        private val runningHeaderTitle: String,
        private val footerLeftLabel: String,
        /** Alto de la hoja. Se puede achicar para que el documento termine donde termina el contenido. */
        private val alturaPagina: Int = PAGE_HEIGHT,
        /**
         * Dibuja sobre un bitmap en vez de un PDF. Es el mismo dibujo y el mismo builder: solo
         * cambia donde se pinta, para poder revisar los documentos como imagen en las pruebas.
         */
        private val aImagen: Boolean = false
    ) {
        /** Limite inferior del contenido en esta hoja. */
        private val limiteInferior: Float = alturaPagina - 38f

        val pdfDocument = PdfDocument()
        private var bitmap: Bitmap? = if (aImagen) {
            Bitmap.createBitmap(PAGE_WIDTH, alturaPagina, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawColor(Color.WHITE)
            }
        } else {
            null
        }
        var pageNumber = 1
            private set
        var currentPage: PdfDocument.Page? = if (aImagen) {
            null
        } else {
            pdfDocument.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, alturaPagina, pageNumber).create())
        }
            private set
        var canvas: Canvas = bitmap?.let { Canvas(it) } ?: currentPage!!.canvas
            private set
        var y: Float = 26f

        private val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = TEXTO_CHICO
        }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            strokeWidth = 0.6f
        }

        fun ensureSpace(neededHeight: Float, onNewPage: ((Canvas) -> Unit)? = null): Boolean {
            if (y + neededHeight <= limiteInferior) return false
            // En modo imagen la hoja es una sola y alta: no se corta el contenido.
            if (aImagen) return false
            drawFooter()
            currentPage?.let { pdfDocument.finishPage(it) }
            pageNumber++
            currentPage = pdfDocument.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, alturaPagina, pageNumber).create()
            )
            canvas = currentPage!!.canvas

            // Running header
            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_DARK
                textSize = TEXTO_BASE
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(
                "${storeName.ifBlank { "MI COMERCIO" }} • $runningHeaderTitle",
                LEFT_MARGIN,
                24f,
                headerPaint
            )
            canvas.drawLine(LEFT_MARGIN, 30f, RIGHT_MARGIN, 30f, linePaint)
            y = 42f
            onNewPage?.invoke(canvas)
            return true
        }

        /**
         * Pie de pagina. En la ultima hoja de un documento de una sola pagina no se numera:
         * "Pagina 1" solo tiene sentido cuando hay mas de una.
         */
        fun drawFooter(esUltima: Boolean = false) {
            footerPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(footerLeftLabel, LEFT_MARGIN, alturaPagina - 18f, footerPaint)
            if (esUltima && pageNumber == 1) return
            footerPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Página $pageNumber", RIGHT_MARGIN, alturaPagina - 18f, footerPaint)
        }

        /** Cierra la hoja de medicion sin escribir nada. */
        fun descartar() {
            try {
                pdfDocument.close()
            } catch (_: Exception) {
            }
            bitmap?.recycle()
        }

        /** Donde termino el contenido: sirve para saber cuanto ocupa el documento. */
        val altoContenido: Float get() = y

        fun finishAndSave(outputFile: File): File? {
            if (aImagen) {
                return try {
                    drawFooter(esUltima = true)
                    FileOutputStream(outputFile).use { salida ->
                        bitmap!!.compress(Bitmap.CompressFormat.PNG, 100, salida)
                        salida.flush()
                    }
                    outputFile
                } catch (e: Exception) {
                    e.printStackTrace()
                    null
                }
            }
            return try {
                drawFooter(esUltima = true)
                currentPage?.let { pdfDocument.finishPage(it) }
                FileOutputStream(outputFile).use { fos ->
                    pdfDocument.writeTo(fos)
                    fos.flush()
                }
                pdfDocument.close()
                outputFile
            } catch (e: Exception) {
                e.printStackTrace()
                try {
                    pdfDocument.close()
                } catch (_: Exception) {
                }
                null
            }
        }
    }

    /**
     * Dibuja el documento dos veces: la primera en una hoja alta para medir cuanto ocupa, la
     * segunda en una hoja del alto justo. Asi una factura corta no sale con media hoja en blanco.
     * Si el contenido no entra en una hoja normal, se usa la hoja normal y pagina como siempre.
     */
    private fun renderAjustado(
        outFile: File,
        construir: (Int) -> PagedPdfCanvas,
        dibujar: (PagedPdfCanvas) -> Unit,
        aImagen: Boolean = false
    ): File? {
        if (aImagen) {
            // Igual que el PDF: primero se mide en una hoja alta y despues se dibuja en una hoja
            // del alto justo, para que la imagen muestre el mismo recorte que el documento real.
            val medidor = construir(ALTO_IMAGEN)
            dibujar(medidor)
            val altoContenido = medidor.altoContenido
            medidor.descartar()
            val alto = (altoContenido + 34f).toInt().coerceAtLeast(ALTO_MINIMO)
            val paged = construir(alto)
            dibujar(paged)
            return paged.finishAndSave(outFile)
        }
        val medidor = construir(ALTO_MEDICION)
        dibujar(medidor)
        val altoContenido = medidor.altoContenido
        medidor.descartar()
        val alto = if (altoContenido + 34f <= PAGE_HEIGHT) {
            (altoContenido + 34f).toInt().coerceAtLeast(ALTO_MINIMO)
        } else {
            PAGE_HEIGHT
        }
        val paged = construir(alto)
        dibujar(paged)
        return paged.finishAndSave(outFile)
    }

    private fun loadStoreLogo(prefs: PreferencesManager): Bitmap? {
        val path = prefs.storeLogoPath
        if (path.isNotBlank()) {
            try {
                val file = File(path)
                if (file.exists()) {
                    BitmapFactory.decodeFile(file.absolutePath)?.let { return it }
                }
            } catch (_: Exception) {
            }
        }
        // La app tambien guarda el logo como data URL para sincronizarlo entre cajas: si no hay
        // archivo, se usa ese, para que el documento salga con logo igual.
        val dataUrl = prefs.storeLogoDataUrl
        if (dataUrl.startsWith("data:", ignoreCase = true)) {
            return try {
                val base64 = dataUrl.substringAfter(",", "")
                if (base64.isBlank()) null else {
                    val bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            } catch (_: Exception) {
                null
            }
        }
        return null
    }

    /** Momento real de la emision: el que informo la imprenta al asignar, o el de la venta. */
    private fun fechaDeEmision(sale: Sale): Date {
        val texto = sale.fiscalAssignedAt.trim()
        if (texto.isNotEmpty()) {
            val formatos = listOf(
                "dd/MM/yyyy hh:mm:ss a", "dd/MM/yyyy HH:mm:ss", "dd/MM/yyyy hh:mm a",
                "dd/MM/yyyy HH:mm", "dd/MM/yyyy"
            )
            for (formato in formatos) {
                try {
                    val sdf = SimpleDateFormat(formato, Locale.getDefault())
                    sdf.isLenient = true
                    sdf.parse(texto)?.let { return it }
                } catch (_: Exception) {
                }
            }
        }
        return Date(sale.timestamp)
    }

    /**
     * Encabezado de todos los documentos: logo y datos del emisor a la izquierda, y el bloque del
     * documento a la derecha. Es el mismo dibujo para factura, presupuesto, nota de entrega y
     * reportes, para que todos se vean de la misma familia.
     */
    private fun drawStoreHeaderBanner(
        canvas: Canvas,
        prefs: PreferencesManager,
        documentTitle: String,
        documentRightPrimary: String,
        documentRightSecondary: String
    ): Float {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val arriba = 30f
        val logoBitmap = loadStoreLogo(prefs)
        val logoAncho = if (logoBitmap != null) 64f else 0f
        if (logoBitmap != null) {
            canvas.drawBitmap(
                logoBitmap, null,
                RectF(LEFT_MARGIN, arriba, LEFT_MARGIN + logoAncho, arriba + 42f), paint
            )
            logoBitmap.recycle()
        }
        val textoX = LEFT_MARGIN + if (logoBitmap != null) logoAncho + 14f else 0f
        val anchoEmisor = RIGHT_MARGIN - 190f - textoX

        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.parseColor("#1F3864")
        paint.textSize = TITULO_GRANDE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(
            ellipsizeText(prefs.storeName.ifBlank { "MI COMERCIO" }, paint, anchoEmisor),
            textoX, arriba + 12f, paint
        )

        paint.textSize = TEXTO_BASE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paint.color = COLOR_TEXT_DARK
        canvas.drawText("RIF: ${prefs.storeRif.ifBlank { "—" }}", textoX, arriba + 25f, paint)

        paint.textSize = TEXTO_CHICO
        val domicilio = createStaticLayout(
            "Domicilio Fiscal: ${prefs.storeAddress.ifBlank { "—" }}",
            TextPaint(paint), anchoEmisor.toInt()
        )
        canvas.save()
        canvas.translate(textoX, arriba + 29f)
        domicilio.draw(canvas)
        canvas.restore()
        val emisorY = arriba + 29f + domicilio.height + 2f
        canvas.drawText("Tel: ${prefs.storePhone.ifBlank { "—" }}", textoX, emisorY + 8f, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.parseColor("#1F3864")
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        // Si el titulo no entra al lado del emisor, se achica: nunca se monta encima.
        val anchoTitulo = RIGHT_MARGIN - (textoX + anchoEmisor + 12f)
        var tamanoTitulo = TITULO_GRANDE
        paint.textSize = tamanoTitulo
        while (paint.measureText(documentTitle) > anchoTitulo && tamanoTitulo > TEXTO_CHICO) {
            tamanoTitulo -= 0.5f
            paint.textSize = tamanoTitulo
        }
        canvas.drawText(ellipsizeText(documentTitle, paint, anchoTitulo), RIGHT_MARGIN, arriba + 12f, paint)

        paint.textSize = TEXTO_CHICO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paint.color = COLOR_TEXT_DARK
        canvas.drawText(documentRightPrimary, RIGHT_MARGIN, arriba + 26f, paint)
        canvas.drawText(documentRightSecondary, RIGHT_MARGIN, arriba + 37f, paint)

        val abajo = maxOf(emisorY + 14f, arriba + 44f)
        paint.color = COLOR_BORDER
        paint.strokeWidth = 0.8f
        canvas.drawLine(LEFT_MARGIN, abajo, RIGHT_MARGIN, abajo, paint)
        return abajo + 12f
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "...") > maxWidth) {
            end--
        }
        return if (end <= 1) text.take(1) else text.substring(0, end) + "..."
    }

    private fun createStaticLayout(
        text: String,
        textPaint: TextPaint,
        width: Int
    ): StaticLayout {
        return StaticLayout.Builder.obtain(text, 0, text.length, textPaint, width.coerceAtLeast(10))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(1.5f, 1.0f)
            .setIncludePad(false)
            .build()
    }

    private fun fmtUsd(amount: Double): String = String.format(Locale.US, "$%.2f", amount)
    private fun fmtBs(amount: Double): String = String.format(Locale.US, "Bs. %.2f", amount)
    private fun fmtQty(qty: Double): String {
        return if (qty % 1.0 == 0.0) qty.toInt().toString() else String.format(Locale.US, "%.2f", qty)
    }

    // ==================== 1. COMPROBANTE / FACTURA INDIVIDUAL ====================

    fun generateSaleInvoicePdf(
        context: Context,
        prefs: PreferencesManager,
        sale: Sale,
        items: List<SaleItem>,
        customerPhone: String = "",
        customerAddress: String = "",
        /** Dibuja a imagen en vez de PDF, para revisar el documento en las pruebas. */
        paraImagen: Boolean = false
    ): File? {
        val sdfDateTime = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val sdfDateOnly = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        val rate = if (sale.rateBcv > 0.001) sale.rateBcv else 1.0
        val storeLabel = prefs.storeName.ifBlank { "Mi Tienda" }

        fun construir(alturaPagina: Int): PagedPdfCanvas = PagedPdfCanvas(
            storeName = storeLabel,
            runningHeaderTitle = "Factura #${sale.id}",
            footerLeftLabel = if (prefs.isFiscalPrinter) {
                "Comprobante Fiscal N° ${String.format(Locale.getDefault(), "%08d", sale.id)} • $storeLabel"
            } else {
                "Documento de Control Interno • No válido como factura fiscal"
            },
            alturaPagina = alturaPagina,
            aImagen = paraImagen
        )
        val dibujar: (PagedPdfCanvas) -> Unit = { paged ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val azulHka = Color.parseColor("#2E75B6")
        val grisBorde = Color.parseColor("#B6C2CE")
        val logo = loadStoreLogo(prefs)
        val hayFiscal = sale.fiscalDocNumber.isNotBlank()
        val sdfHora = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())
        val totalBs = if (sale.totalBs > 0.001) sale.totalBs else sale.totalUsd * rate

        // ---------- Encabezado: emisor a la izquierda, bloque del documento a la derecha ----------
        val arriba = 34f
        val logoAncho = if (logo != null) 64f else 0f
        if (logo != null) {
            paged.canvas.drawBitmap(
                logo, null,
                RectF(LEFT_MARGIN, arriba, LEFT_MARGIN + logoAncho, arriba + 42f), paint
            )
        }
        val textoX = LEFT_MARGIN + if (logo != null) logoAncho + 14f else 0f
        val anchoEmisor = RIGHT_MARGIN - 190f - textoX

        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.parseColor("#1F3864")
        paint.textSize = TITULO_GRANDE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText(ellipsizeText(storeLabel, paint, anchoEmisor), textoX, arriba + 12f, paint)

        paint.textSize = TEXTO_BASE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paged.canvas.drawText("RIF: ${prefs.storeRif.ifBlank { "—" }}", textoX, arriba + 25f, paint)

        paint.textSize = TEXTO_CHICO
        val domicilio = createStaticLayout(
            "Domicilio Fiscal: ${prefs.storeAddress.ifBlank { "—" }}",
            TextPaint(paint), anchoEmisor.toInt()
        )
        paged.canvas.save()
        paged.canvas.translate(textoX, arriba + 29f)
        domicilio.draw(paged.canvas)
        paged.canvas.restore()
        var emisorY = arriba + 29f + domicilio.height + 2f
        paged.canvas.drawText("Tel: ${prefs.storePhone.ifBlank { "—" }}", textoX, emisorY + 8f, paint)
        emisorY += 19f
        paged.canvas.drawText(
            "Cod. Operación: ${sale.cashRegisterNumber.ifBlank { "01" }} • Cajero: ${sale.cashierName.ifBlank { "Cajero" }}",
            textoX, emisorY, paint
        )

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.parseColor("#1F3864")
        paint.textSize = TITULO_GRANDE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText(if (hayFiscal) "FACTURA" else "COMPROBANTE", RIGHT_MARGIN, arriba + 12f, paint)

        paint.color = COLOR_TEXT_DARK
        paint.textSize = TEXTO_CHICO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        var derechaY = arriba + 26f
        fun lineaDerecha(texto: String) {
            paged.canvas.drawText(texto, RIGHT_MARGIN, derechaY, paint)
            derechaY += 11f
        }
        lineaDerecha("N° de Documento: ${if (hayFiscal) sale.fiscalDocNumber else "—"}")
        val fechaEmision = fechaDeEmision(sale)
        lineaDerecha("Fecha de Emisión: ${sdfDateOnly.format(fechaEmision)}")
        lineaDerecha("Hora de Emisión: ${sdfHora.format(fechaEmision)}")
        lineaDerecha("Fecha de Vencimiento: ${sdfDateOnly.format(fechaEmision)}")
        lineaDerecha("N° de Control: ${if (hayFiscal) sale.fiscalControlNumber.ifBlank { "—" } else "—"}")
        lineaDerecha("Fecha de Asignación: ${if (hayFiscal) sale.fiscalAssignedAt.ifBlank { "—" } else "—"}")

        paged.y = maxOf(emisorY + 8f, derechaY + 2f)
        paint.color = grisBorde
        paint.strokeWidth = 0.8f
        paged.canvas.drawLine(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y, paint)
        paged.y += 10f

        // Sin emisión fiscal el documento no puede presentarse como factura.
        if (!hayFiscal) {
            val avisoRect = RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 16f)
            paint.color = COLOR_AMBER_BG
            paged.canvas.drawRect(avisoRect, paint)
            paint.color = COLOR_AMBER
            paint.textSize = TEXTO_CHICO
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.CENTER
            paged.canvas.drawText(
                "SOLO PARA USO INTERNO • CONTROL DE VENTAS • NO VÁLIDO COMO FACTURA FISCAL",
                PAGE_WIDTH / 2f, paged.y + 11f, paint
            )
            paged.y += 22f
        }

        // ---------- Datos del receptor ----------
        val cajaAlto = 56f
        val cajaRect = RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + cajaAlto)
        paint.color = grisBorde
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.8f
        paged.canvas.drawRect(cajaRect, paint)
        paint.style = Paint.Style.FILL

        paint.textAlign = Paint.Align.LEFT
        paint.color = COLOR_TEXT_DARK
        paint.textSize = TEXTO_CHICO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText("Datos de Receptor:", LEFT_MARGIN + 6f, paged.y + 11f, paint)

        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        val colDerX = LEFT_MARGIN + 262f
        var filaY = paged.y + 24f
        paged.canvas.drawText(
            ellipsizeText("Razón Social: ${sale.customerName.ifBlank { "Consumidor Final" }}", paint, 250f),
            LEFT_MARGIN + 6f, filaY, paint
        )
        paged.canvas.drawText("RIF: ${sale.customerDocument.ifBlank { "—" }}", colDerX, filaY, paint)
        filaY += 11f
        paged.canvas.drawText(
            ellipsizeText("Dirección: ${customerAddress.ifBlank { "No especificada" }}", paint, 250f),
            LEFT_MARGIN + 6f, filaY, paint
        )
        paged.canvas.drawText(
            ellipsizeText("Correo: ${sale.customerEmail.ifBlank { customerPhone.ifBlank { "—" } }}", paint, 250f),
            colDerX, filaY, paint
        )
        filaY += 11f
        paged.canvas.drawText("Condición de Pago: ${if (sale.paymentCreditUsd > 0.001) "Crédito" else "Inmediato"}", LEFT_MARGIN + 6f, filaY, paint)
        paged.canvas.drawText("Teléfono: ${customerPhone.ifBlank { "—" }}", colDerX, filaY, paint)

        paged.y += cajaAlto + 12f

        // ---------- Tabla de renglones ----------
        val colCodigo = LEFT_MARGIN
        val colDesc = LEFT_MARGIN + 44f
        val colCant = LEFT_MARGIN + 236f
        val colPrecio = LEFT_MARGIN + 296f
        val colRecargo = LEFT_MARGIN + 344f
        val colSubtotal = LEFT_MARGIN + 392f
        val colDescuento = LEFT_MARGIN + 440f
        val colAlicuota = LEFT_MARGIN + 478f

        fun dibujarEncabezadoTabla(c: Canvas) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = azulHka
            c.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 24f, p)
            p.color = Color.WHITE
            p.textSize = TEXTO_MINI
            p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            p.textAlign = Paint.Align.LEFT
            c.drawText("Código", colCodigo + 3f, paged.y + 15f, p)
            c.drawText("Descripción", colDesc + 3f, paged.y + 15f, p)
            p.textAlign = Paint.Align.RIGHT
            c.drawText("Cant.", colCant, paged.y + 15f, p)
            c.drawText("Precio", colPrecio, paged.y + 10f, p)
            c.drawText("Unitario", colPrecio, paged.y + 19f, p)
            c.drawText("Recargo", colRecargo, paged.y + 15f, p)
            c.drawText("SubTotal", colSubtotal, paged.y + 10f, p)
            c.drawText("Item", colSubtotal, paged.y + 19f, p)
            c.drawText("Descuento", colDescuento, paged.y + 15f, p)
            c.drawText("Alícuota", colAlicuota, paged.y + 10f, p)
            c.drawText("IVA", colAlicuota, paged.y + 19f, p)
            c.drawText("Total Item", RIGHT_MARGIN - 3f, paged.y + 15f, p)
            paged.y += 24f
        }

        dibujarEncabezadoTabla(paged.canvas)

        paint.textSize = TEXTO_MINI
        items.forEach { item ->
            paged.ensureSpace(18f) { dibujarEncabezadoTabla(it) }
            val lineaUsd = item.priceUsd * item.quantity
            val lineaBs = lineaUsd * rate
            paint.color = COLOR_TEXT_DARK
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText(item.productId.toString(), colCodigo + 3f, paged.y + 11f, paint)
            paged.canvas.drawText(
                ellipsizeText(item.productName.ifBlank { "Producto" }, paint, 180f),
                colDesc + 3f, paged.y + 11f, paint
            )
            paint.textAlign = Paint.Align.RIGHT
            paged.canvas.drawText(fmtQty(item.quantity), colCant, paged.y + 11f, paint)
            paged.canvas.drawText(fmtBs(item.priceUsd), colPrecio, paged.y + 11f, paint)
            paged.canvas.drawText(fmtBs(0.0), colRecargo, paged.y + 11f, paint)
            paged.canvas.drawText(fmtBs(lineaBs), colSubtotal, paged.y + 11f, paint)
            paged.canvas.drawText(fmtBs(0.0), colDescuento, paged.y + 11f, paint)
            paged.canvas.drawText(if (item.isTaxExempt) "(E)" else "(G)", colAlicuota, paged.y + 11f, paint)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paged.canvas.drawText(fmtBs(lineaBs), RIGHT_MARGIN - 3f, paged.y + 11f, paint)
            paged.y += 16f
            paint.color = grisBorde
            paint.strokeWidth = 0.5f
            paged.canvas.drawLine(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y, paint)
        }
        paged.y += 12f

        // ---------- Formas de pago y totales ----------
        val bloqueY = paged.y
        val anchoFormas = 190f
        val xTotUsd = LEFT_MARGIN + anchoFormas + 10f
        val xTotBs = RIGHT_MARGIN - 168f

        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.parseColor("#1F3864")
        paint.textSize = TEXTO_BASE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText("Formas de Pago:", LEFT_MARGIN, bloqueY + 9f, paint)
        paint.color = azulHka
        paged.canvas.drawLine(LEFT_MARGIN, bloqueY + 13f, LEFT_MARGIN + anchoFormas, bloqueY + 13f, paint)

        val filasPago = mutableListOf<Triple<String, Double, String>>()
        if (sale.paymentCashUsd > 0.001) filasPago.add(Triple("Efectivo Divisas", sale.paymentCashUsd, "USD"))
        if (sale.paymentMobileBs > 0.001) filasPago.add(Triple("Pago Movil", sale.paymentMobileBs, "VES"))
        if (sale.paymentCardBs > 0.001) filasPago.add(Triple("Punto de Venta", sale.paymentCardBs, "VES"))
        if (sale.paymentBiopagoBs > 0.001) filasPago.add(Triple("Biopago", sale.paymentBiopagoBs, "VES"))
        if (sale.paymentCashBs > 0.001) filasPago.add(Triple("Efectivo Bolivares", sale.paymentCashBs, "VES"))
        if (sale.paymentDivisasElectronicasUsd > 0.001) filasPago.add(Triple("Divisas Electronicas", sale.paymentDivisasElectronicasUsd, "USD"))
        if (sale.paymentCasheaUsd > 0.001) filasPago.add(Triple("Cashea", sale.paymentCasheaUsd, "USD"))
        if (sale.paymentCreditUsd > 0.001) filasPago.add(Triple("Credito", sale.paymentCreditUsd, "USD"))
        val igtfMostrar = if (sale.igtfBs > 0.001) sale.igtfBs else sale.igtfUsd * rate
        if (igtfMostrar > 0.001) filasPago.add(Triple("IGTF (3% Divisas)", igtfMostrar, "VES"))
        if (filasPago.isEmpty()) filasPago.add(Triple("Contado", totalBs, "VES"))

        var pagoY = bloqueY + 28f
        paint.textSize = TEXTO_MINI
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        filasPago.forEach { (descripcion, monto, moneda) ->
            paint.color = COLOR_TEXT_DARK
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText(ellipsizeText("Descripción: $descripcion", paint, anchoFormas), LEFT_MARGIN, pagoY, paint)
            pagoY += 10f
            paged.canvas.drawText(
                "Monto: ${String.format(Locale.US, "%.2f", monto)}",
                LEFT_MARGIN, pagoY, paint
            )
            paged.canvas.drawText("Moneda: $moneda", LEFT_MARGIN + 92f, pagoY, paint)
            pagoY += 14f
        }

        // Dos columnas de totales: dolares y bolivares, cada una con su Total a Pagar destacado.
        val subtotalUsd = sale.baseTaxableUsd + sale.baseExemptUsd
        val subtotalBs = subtotalUsd * rate
        val descuentoUsd = sale.discountUsd
        val descuentoBs = descuentoUsd * rate
        val exentoUsd = sale.baseExemptUsd
        val exentoBs = exentoUsd * rate
        val baseUsd = sale.baseTaxableUsd
        val baseBs = baseUsd * rate
        val ivaUsd = sale.ivaUsd
        val ivaBs = ivaUsd * rate
        val totalUsdDoc = if (sale.totalUsd > 0.001) sale.totalUsd else totalBs / rate

        fun dibujarColumnaTotales(x: Float, ancho: Float, enBolivares: Boolean, totalAPagar: Double) {
            var y = bloqueY + 4f
            val filas = listOf(
                "Subtotal:" to (if (enBolivares) subtotalBs else subtotalUsd),
                "Descuento:" to (if (enBolivares) descuentoBs else descuentoUsd),
                "Subtotal - Descuento:" to (if (enBolivares) subtotalBs - descuentoBs else subtotalUsd - descuentoUsd),
                "Exento:" to (if (enBolivares) exentoBs else exentoUsd),
                "Base Imponible (G):" to (if (enBolivares) baseBs else baseUsd),
                "Alícuota I.V.A.:" to (if (enBolivares) ivaBs else ivaUsd),
                "Total:" to (if (enBolivares) totalBs else totalUsdDoc)
            )
            paint.textSize = TEXTO_MINI
            filas.forEach { (etiqueta, valor) ->
                paint.color = COLOR_TEXT_DARK
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paint.textAlign = Paint.Align.LEFT
                paged.canvas.drawText(etiqueta, x + 4f, y + 9f, paint)
                paint.textAlign = Paint.Align.RIGHT
                paged.canvas.drawText(String.format(Locale.US, "%.2f", valor), x + ancho - 30f, y + 9f, paint)
                paint.color = COLOR_TEXT_MUTED
                paint.textAlign = Paint.Align.RIGHT
                paged.canvas.drawText(if (enBolivares) "Bs." else "USD", x + ancho - 3f, y + 9f, paint)
                y += 12f
            }
            val barra = RectF(x, y + 3f, x + ancho, y + 21f)
            paint.color = azulHka
            paged.canvas.drawRect(barra, paint)
            paint.color = Color.WHITE
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = TEXTO_CHICO
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText("Total a Pagar:", x + 4f, barra.centerY() + 3f, paint)
            paint.textAlign = Paint.Align.RIGHT
            paged.canvas.drawText(String.format(Locale.US, "%.2f", totalAPagar), x + ancho - 30f, barra.centerY() + 3f, paint)
            paint.textSize = TEXTO_MINI
            paged.canvas.drawText(if (enBolivares) "Bs." else "USD", x + ancho - 3f, barra.centerY() + 3f, paint)
        }

        dibujarColumnaTotales(xTotUsd, 152f, false, totalUsdDoc)
        dibujarColumnaTotales(xTotBs, 168f, true, totalBs)

        paged.y = maxOf(pagoY, bloqueY + 4f + 7 * 12f + 24f) + 12f

        // ---------- Tasa, texto legal y pie ----------
        paint.textAlign = Paint.Align.LEFT
        paint.color = COLOR_TEXT_DARK
        paint.textSize = TEXTO_CHICO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText(
            "Tasa de Cambio B.C.V. a la fecha de Emisión Bs. ${String.format(Locale.US, "%.4f", rate)}",
            LEFT_MARGIN, paged.y, paint
        )
        paged.y += 8f

        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paint.textSize = TEXTO_MINI
        paint.color = Color.parseColor("#334155")
        val legal = createStaticLayout(
            "Este documento se expresa en Bolívares con su equivalente en Dólares Americanos al tipo de cambio " +
                "corriente del mercado a la fecha de su emisión, según lo establecido en el artículo 13 numeral 14 de " +
                "la Providencia Administrativa SNAT/2024/000071 en concordancia con el artículo 128 de la Ley del " +
                "Banco Central de Venezuela (BCV), artículo 25 de la Ley que establece el Impuesto al Valor Agregado " +
                "(IVA) y 38 del Reglamento General de la Ley que establece el Impuesto al Valor Agregado (RLIVA).",
            TextPaint(paint), CONTENT_WIDTH.toInt()
        )
        paged.canvas.save()
        paged.canvas.translate(LEFT_MARGIN, paged.y)
        legal.draw(paged.canvas)
        paged.canvas.restore()
        paged.y += legal.height + 8f

        paint.color = Color.parseColor("#1F3864")
        paint.strokeWidth = 0.8f
        paged.canvas.drawLine(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y, paint)
        paged.y += 9f
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.parseColor("#1F3864")
        paint.textSize = TEXTO_CHICO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText(
            if (hayFiscal) "DOCUMENTO EMITIDO SEGÚN INFORMACIÓN FISCAL REGISTRADA"
            else "DOCUMENTO DE CONTROL INTERNO • NO VÁLIDO COMO FACTURA FISCAL",
            PAGE_WIDTH / 2f, paged.y, paint
        )
        paged.y += 10f
        paint.color = Color.parseColor("#334155")
        paint.textSize = TEXTO_MINI
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        val pie = "$storeLabel • RIF: ${prefs.storeRif} • ${prefs.storeAddress} • Tel: ${prefs.storePhone} • " +
            "Generado el ${sdfDateTime.format(Date())}"
        paged.canvas.drawText(ellipsizeText(pie, paint, CONTENT_WIDTH), PAGE_WIDTH / 2f, paged.y, paint)
        paged.y += 6f
        logo?.recycle()

        }
        val outFile = File(context.cacheDir, "Factura_${sale.id}.pdf")
        return renderAjustado(outFile, { alto -> construir(alto) }, dibujar, paraImagen)
    }

    // ==================== 2. PRESUPUESTO / COTIZACIÓN PDF ====================

    fun generateQuotePdf(
        context: Context,
        prefs: PreferencesManager,
        quote: Quote,
        items: List<QuoteItem>,
        paraImagen: Boolean = false
    ): File? {
        val sdfDateTime = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val sdfDateOnly = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        val rate = if (quote.rateBcv > 0.001) quote.rateBcv else 1.0
        val quoteCode = quote.quoteNumber.ifBlank { "PRE-${quote.id}" }
        val storeLabel = prefs.storeName.ifBlank { "Mi Tienda" }

        fun construir(alturaPagina: Int): PagedPdfCanvas = PagedPdfCanvas(
            storeName = storeLabel,
            runningHeaderTitle = "Presupuesto $quoteCode",
            footerLeftLabel = "Presupuesto / Cotización $quoteCode • No válido como factura fiscal",
            alturaPagina = alturaPagina,
            aImagen = paraImagen
        )
        val dibujar: (PagedPdfCanvas) -> Unit = { paged ->

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paged.y = drawStoreHeaderBanner(
            canvas = paged.canvas,
            prefs = prefs,
            documentTitle = "PRESUPUESTO",
            documentRightPrimary = quoteCode,
            documentRightSecondary = "Emisión: ${sdfDateTime.format(Date(quote.timestamp))}"
        )

        // Two Meta Boxes
        val boxGap = 10f
        val boxW = (CONTENT_WIDTH - boxGap) / 2f
        val metaH = 68f
        val leftBox = RectF(LEFT_MARGIN, paged.y, LEFT_MARGIN + boxW, paged.y + metaH)
        val rightBox = RectF(LEFT_MARGIN + boxW + boxGap, paged.y, RIGHT_MARGIN, paged.y + metaH)

        for (rect in listOf(leftBox, rightBox)) {
            paint.style = Paint.Style.FILL
            paint.color = COLOR_ROW_ALT
            paged.canvas.drawRoundRect(rect, 6f, 6f, paint)
            paint.style = Paint.Style.STROKE
            paint.color = COLOR_BORDER
            paint.strokeWidth = 0.8f
            paged.canvas.drawRoundRect(rect, 6f, 6f, paint)
        }
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT

        paint.color = COLOR_INDIGO
        paint.textSize = TEXTO_BASE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText("DETALLES DEL PRESUPUESTO", leftBox.left + 10f, leftBox.top + 14f, paint)

        paint.color = COLOR_TEXT_DARK
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        val validStr = if (quote.validUntil > 0L) {
            "${sdfDateOnly.format(Date(quote.validUntil))} (${quote.validityDays} días)"
        } else {
            "${quote.validityDays} días"
        }
        paged.canvas.drawText("Válido hasta: $validStr", leftBox.left + 10f, leftBox.top + 28f, paint)
        paged.canvas.drawText("Estado: ${quote.status}  •  Tasa BCV: Bs. ${String.format(Locale.US, "%.2f", rate)}", leftBox.left + 10f, leftBox.top + 41f, paint)
        paged.canvas.drawText("Atendido por: ${quote.cashierName.ifBlank { "Cajero" }}", leftBox.left + 10f, leftBox.top + 54f, paint)

        paint.color = COLOR_INDIGO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText("CLIENTE DESTINATARIO", rightBox.left + 10f, rightBox.top + 14f, paint)

        paint.color = COLOR_TEXT_DARK
        paged.canvas.drawText(ellipsizeText(quote.customerName.ifBlank { "Consumidor Final" }, paint, boxW - 20f), rightBox.left + 10f, rightBox.top + 28f, paint)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paged.canvas.drawText("CI/RIF: ${quote.customerDocument.ifBlank { "V-00000000" }}", rightBox.left + 10f, rightBox.top + 41f, paint)
        if (quote.customerPhone.isNotBlank()) {
            paged.canvas.drawText("Teléfono: ${quote.customerPhone}", rightBox.left + 10f, rightBox.top + 54f, paint)
        }

        paged.y += metaH + 14f

        fun drawItemsHeader(c: Canvas) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = Color.parseColor("#2E75B6")
            c.drawRoundRect(RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 20f), 4f, 4f, p)
            p.color = Color.WHITE
            p.textSize = TEXTO_BASE
            p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            p.textAlign = Paint.Align.CENTER
            c.drawText("Cant.", LEFT_MARGIN + 22f, paged.y + 13f, p)
            p.textAlign = Paint.Align.LEFT
            c.drawText("Descripción", LEFT_MARGIN + 48f, paged.y + 13f, p)
            p.textAlign = Paint.Align.CENTER
            c.drawText("Imp.", LEFT_MARGIN + 318f, paged.y + 13f, p)
            p.textAlign = Paint.Align.RIGHT
            c.drawText("P. Unit ($)", LEFT_MARGIN + 392f, paged.y + 13f, p)
            c.drawText("Total ($)", LEFT_MARGIN + 455f, paged.y + 13f, p)
            c.drawText("Total (Bs.)", RIGHT_MARGIN - 8f, paged.y + 13f, p)
            paged.y += 22f
        }

        drawItemsHeader(paged.canvas)

        val itemTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = TEXTO_BASE
        }

        items.forEachIndexed { index, item ->
            val descLayout = createStaticLayout(item.productName.ifBlank { "Producto" }, itemTextPaint, 240)
            val rowH = maxOf(18f, descLayout.height + 8f)
            paged.ensureSpace(rowH + 6f) { drawItemsHeader(it) }

            if (index % 2 == 1) {
                paint.color = COLOR_ROW_ALT
                paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + rowH, paint)
            }

            val baseLine = paged.y + 12f
            paint.color = COLOR_TEXT_DARK
            paint.textSize = TEXTO_BASE
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.CENTER
            paged.canvas.drawText(fmtQty(item.quantity), LEFT_MARGIN + 22f, baseLine, paint)

            paged.canvas.save()
            paged.canvas.translate(LEFT_MARGIN + 48f, paged.y + 4f)
            descLayout.draw(paged.canvas)
            paged.canvas.restore()

            paint.textAlign = Paint.Align.CENTER
            paint.textSize = TEXTO_MINI
            paint.color = if (item.isTaxExempt) COLOR_EMERALD else COLOR_TEXT_MUTED
            paint.typeface = Typeface.create(Typeface.DEFAULT, if (item.isTaxExempt) Typeface.BOLD else Typeface.NORMAL)
            paged.canvas.drawText(if (item.isTaxExempt) "Exento" else "IVA 16%", LEFT_MARGIN + 318f, baseLine, paint)

            val lineUsd = item.priceUsd * item.quantity
            val lineBs = lineUsd * rate
            paint.color = COLOR_TEXT_DARK
            paint.textSize = TEXTO_BASE
            paint.textAlign = Paint.Align.RIGHT
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paged.canvas.drawText(fmtUsd(item.priceUsd), LEFT_MARGIN + 392f, baseLine, paint)
            paged.canvas.drawText(fmtUsd(lineUsd), LEFT_MARGIN + 455f, baseLine, paint)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paged.canvas.drawText(fmtBs(lineBs), RIGHT_MARGIN - 8f, baseLine, paint)

            paged.y += rowH
            paint.color = COLOR_HEADER_BG
            paint.strokeWidth = 0.5f
            paged.canvas.drawLine(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y, paint)
        }

        paged.y += 14f
        paged.ensureSpace(145f)

        // Totals right-aligned
        val totX = RIGHT_MARGIN - 265f
        val baseTaxBs = quote.baseTaxableUsd * rate
        val baseExBs = quote.baseExemptUsd * rate
        val discBs = quote.discountUsd * rate
        val ivaBs = quote.ivaUsd * rate
        val totalBs = if (quote.totalBs > 0.001) quote.totalBs else quote.totalUsd * rate

        fun drawQuoteLine(label: String, usdStr: String, bsStr: String, color: Int = COLOR_TEXT_DARK) {
            paint.textAlign = Paint.Align.LEFT
            paint.textSize = TEXTO_BASE
            paint.color = COLOR_TEXT_MUTED
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paged.canvas.drawText(label, totX, paged.y + 10f, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.color = color
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paged.canvas.drawText("$usdStr  |  $bsStr", RIGHT_MARGIN - 4f, paged.y + 10f, paint)
            paged.y += 16f
        }

        drawQuoteLine("Base Imponible (16%):", fmtUsd(quote.baseTaxableUsd), fmtBs(baseTaxBs))
        if (quote.baseExemptUsd > 0.001) {
            drawQuoteLine("Monto Exento (0%):", fmtUsd(quote.baseExemptUsd), fmtBs(baseExBs), COLOR_EMERALD)
        }
        if (quote.discountUsd > 0.001) {
            drawQuoteLine("Descuento (pre-IVA):", "-${fmtUsd(quote.discountUsd)}", "-${fmtBs(discBs)}", COLOR_RED)
        }
        drawQuoteLine("IVA (16%):", fmtUsd(quote.ivaUsd), fmtBs(ivaBs), COLOR_INDIGO)

        paged.y += 4f
        val totalRect = RectF(totX - 6f, paged.y, RIGHT_MARGIN, paged.y + 42f)
        paint.color = COLOR_INDIGO
        paged.canvas.drawRoundRect(totalRect, 6f, 6f, paint)

        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = TEXTO_DESTACADO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText("TOTAL PRESUPUESTO", totX + 6f, paged.y + 18f, paint)
        paint.textSize = TEXTO_CHICO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paint.color = Color.parseColor("#DBEAFE")
        paged.canvas.drawText("Tasa BCV: Bs. ${String.format(Locale.US, "%.2f", rate)}", totX + 6f, paged.y + 32f, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.WHITE
        paint.textSize = TITULO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText(fmtBs(totalBs), RIGHT_MARGIN - 10f, paged.y + 19f, paint)
        paint.textSize = TEXTO_MEDIO
        paint.color = Color.parseColor("#93C5FD")
        paged.canvas.drawText("${fmtUsd(quote.totalUsd)} USD", RIGHT_MARGIN - 10f, paged.y + 33f, paint)

        paged.y = totalRect.bottom + 14f

        if (quote.notesOrConditions.isNotBlank()) {
            val notesLayout = createStaticLayout("Condiciones / Observaciones: ${quote.notesOrConditions}", itemTextPaint, CONTENT_WIDTH.toInt())
            paged.ensureSpace(notesLayout.height + 16f)
            paged.canvas.save()
            paged.canvas.translate(LEFT_MARGIN, paged.y)
            notesLayout.draw(paged.canvas)
            paged.canvas.restore()
            paged.y += notesLayout.height + 12f
        }

        paint.textAlign = Paint.Align.CENTER
        paint.color = COLOR_TEXT_MUTED
        paint.textSize = TEXTO_CHICO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        paged.canvas.drawText("Precios referenciales sujetos a disponibilidad y variación de tasa BCV al momento de compra.", PAGE_WIDTH / 2f, paged.y + 4f, paint)

        }
        val safeCode = quoteCode.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outFile = File(context.cacheDir, "Presupuesto_$safeCode.pdf")
        return renderAjustado(outFile, { alto -> construir(alto) }, dibujar, paraImagen)
    }

    // ==================== 3. NOTA DE ENTREGA PDF ====================

    fun generateDeliveryNotePdf(
        context: Context,
        prefs: PreferencesManager,
        note: DeliveryNote,
        items: List<DeliveryNoteItem>,
        paraImagen: Boolean = false
    ): File? {
        val sdfDateTime = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val rate = if (note.rateBcv > 0.001) note.rateBcv else 1.0
        val useBs = note.displayCurrency.equals("BS", ignoreCase = true)
        val noteCode = note.noteNumber.ifBlank { "NE-${note.id}" }
        val storeLabel = prefs.storeName.ifBlank { "Mi Tienda" }

        fun construir(alturaPagina: Int): PagedPdfCanvas = PagedPdfCanvas(
            storeName = storeLabel,
            runningHeaderTitle = "Nota de Entrega $noteCode",
            footerLeftLabel = "Nota de Entrega $noteCode • No válido para crédito fiscal",
            alturaPagina = alturaPagina,
            aImagen = paraImagen
        )
        val dibujar: (PagedPdfCanvas) -> Unit = { paged ->

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paged.y = drawStoreHeaderBanner(
            canvas = paged.canvas,
            prefs = prefs,
            documentTitle = "NOTA DE ENTREGA",
            documentRightPrimary = noteCode,
            documentRightSecondary = "Fecha: ${sdfDateTime.format(Date(note.timestamp))}"
        )

        // Legal Notice strip (SENIAT)
        paint.color = COLOR_AMBER_BG
        paged.canvas.drawRoundRect(RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 20f), 4f, 4f, paint)
        paint.color = COLOR_AMBER
        paint.textSize = TEXTO_CHICO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textAlign = Paint.Align.CENTER
        val legalStrip = if (useBs) {
            "NOTA DE ENTREGA • NO VÁLIDO PARA CRÉDITO FISCAL • MONEDA: BOLÍVARES (Bs.) • TASA BCV: Bs. ${String.format(Locale.US, "%.2f", rate)}"
        } else {
            "NOTA DE ENTREGA • NO VÁLIDO PARA CRÉDITO FISCAL • MONEDA: DÓLARES ($ USD)"
        }
        paged.canvas.drawText(legalStrip, PAGE_WIDTH / 2f, paged.y + 13f, paint)
        paged.y += 28f

        val boxGap = 10f
        val boxW = (CONTENT_WIDTH - boxGap) / 2f
        val metaH = 68f
        val leftBox = RectF(LEFT_MARGIN, paged.y, LEFT_MARGIN + boxW, paged.y + metaH)
        val rightBox = RectF(LEFT_MARGIN + boxW + boxGap, paged.y, RIGHT_MARGIN, paged.y + metaH)

        for (rect in listOf(leftBox, rightBox)) {
            paint.style = Paint.Style.FILL
            paint.color = COLOR_ROW_ALT
            paged.canvas.drawRoundRect(rect, 6f, 6f, paint)
            paint.style = Paint.Style.STROKE
            paint.color = COLOR_BORDER
            paint.strokeWidth = 0.8f
            paged.canvas.drawRoundRect(rect, 6f, 6f, paint)
        }
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT

        paint.color = COLOR_INDIGO
        paint.textSize = TEXTO_BASE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText("DATOS DE DESPACHO", leftBox.left + 10f, leftBox.top + 14f, paint)
        paint.color = COLOR_TEXT_DARK
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paged.canvas.drawText("Estado: ${note.status} • Caja: ${note.cashRegisterNumber.ifBlank { "01" }}", leftBox.left + 10f, leftBox.top + 28f, paint)
        paged.canvas.drawText("Despachado por: ${note.cashierName.ifBlank { "Cajero" }}", leftBox.left + 10f, leftBox.top + 41f, paint)
        paged.canvas.drawText(ellipsizeText("Motivo: ${note.reasonOrObservation}", paint, boxW - 20f), leftBox.left + 10f, leftBox.top + 54f, paint)

        paint.color = COLOR_INDIGO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText("CLIENTE / RECEPTOR", rightBox.left + 10f, rightBox.top + 14f, paint)
        paint.color = COLOR_TEXT_DARK
        paged.canvas.drawText(ellipsizeText(note.customerName.ifBlank { "Cliente General" }, paint, boxW - 20f), rightBox.left + 10f, rightBox.top + 28f, paint)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paged.canvas.drawText("CI/RIF: ${note.customerDocument.ifBlank { "V-00000000" }}", rightBox.left + 10f, rightBox.top + 41f, paint)
        if (note.recipientName.isNotBlank()) {
            paged.canvas.drawText(ellipsizeText("Recibe: ${note.recipientName}", paint, boxW - 20f), rightBox.left + 10f, rightBox.top + 54f, paint)
        }

        paged.y += metaH + 14f

        fun drawItemsHeader(c: Canvas) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = Color.parseColor("#2E75B6")
            c.drawRoundRect(RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 20f), 4f, 4f, p)
            p.color = Color.WHITE
            p.textSize = TEXTO_BASE
            p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            p.textAlign = Paint.Align.CENTER
            c.drawText("Cant.", LEFT_MARGIN + 22f, paged.y + 13f, p)
            p.textAlign = Paint.Align.LEFT
            c.drawText("Descripción de Mercancía", LEFT_MARGIN + 48f, paged.y + 13f, p)
            p.textAlign = Paint.Align.RIGHT
            c.drawText(if (useBs) "P. Venta (Bs.)" else "P. Venta ($)", LEFT_MARGIN + 425f, paged.y + 13f, p)
            c.drawText(if (useBs) "Total (Bs.)" else "Total ($)", RIGHT_MARGIN - 8f, paged.y + 13f, p)
            paged.y += 22f
        }

        drawItemsHeader(paged.canvas)

        val itemTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = TEXTO_BASE
        }

        items.forEachIndexed { index, item ->
            val descLayout = createStaticLayout(item.productName.ifBlank { "Producto" }, itemTextPaint, 290)
            val rowH = maxOf(18f, descLayout.height + 8f)
            paged.ensureSpace(rowH + 6f) { drawItemsHeader(it) }

            if (index % 2 == 1) {
                paint.color = COLOR_ROW_ALT
                paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + rowH, paint)
            }

            val baseLine = paged.y + 12f
            paint.color = COLOR_TEXT_DARK
            paint.textSize = TEXTO_BASE
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.CENTER
            paged.canvas.drawText(fmtQty(item.quantity), LEFT_MARGIN + 22f, baseLine, paint)

            paged.canvas.save()
            paged.canvas.translate(LEFT_MARGIN + 48f, paged.y + 4f)
            descLayout.draw(paged.canvas)
            paged.canvas.restore()

            val lineUsd = item.priceUsd * item.quantity
            val lineBs = lineUsd * rate
            paint.textAlign = Paint.Align.RIGHT
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            if (useBs) {
                paged.canvas.drawText(fmtBs(item.priceUsd * rate), LEFT_MARGIN + 425f, baseLine, paint)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paged.canvas.drawText(fmtBs(lineBs), RIGHT_MARGIN - 8f, baseLine, paint)
            } else {
                paged.canvas.drawText(fmtUsd(item.priceUsd), LEFT_MARGIN + 425f, baseLine, paint)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paged.canvas.drawText(fmtUsd(lineUsd), RIGHT_MARGIN - 8f, baseLine, paint)
            }

            paged.y += rowH
            paint.color = COLOR_HEADER_BG
            paint.strokeWidth = 0.5f
            paged.canvas.drawLine(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y, paint)
        }

        paged.y += 14f
        paged.ensureSpace(125f)

        val totalRect = RectF(RIGHT_MARGIN - 260f, paged.y, RIGHT_MARGIN, paged.y + 42f)
        paint.color = COLOR_NAVY
        paged.canvas.drawRoundRect(totalRect, 6f, 6f, paint)

        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = TEXTO_MEDIO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText("TOTAL NOTA DE ENTREGA", totalRect.left + 10f, totalRect.top + 17f, paint)
        paint.textSize = TEXTO_CHICO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paint.color = Color.parseColor("#CBD5E1")
        paged.canvas.drawText(
            if (useBs) "Tasa BCV: Bs. ${String.format(Locale.US, "%.2f", rate)}" else "No válido para crédito fiscal",
            totalRect.left + 10f,
            totalRect.top + 32f,
            paint
        )

        val estBs = if (note.totalEstimatedBs > 0.001) note.totalEstimatedBs else note.totalEstimatedUsd * rate
        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.WHITE
        paint.textSize = TITULO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        if (useBs) {
            paged.canvas.drawText(fmtBs(estBs), RIGHT_MARGIN - 10f, totalRect.top + 25f, paint)
        } else {
            paged.canvas.drawText("${fmtUsd(note.totalEstimatedUsd)} USD", RIGHT_MARGIN - 10f, totalRect.top + 25f, paint)
        }

        paged.y = totalRect.bottom + 24f

        // Signature Box
        val sigBox = RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 62f)
        paint.color = COLOR_ROW_ALT
        paged.canvas.drawRoundRect(sigBox, 6f, 6f, paint)
        paint.style = Paint.Style.STROKE
        paint.color = COLOR_BORDER
        paint.strokeWidth = 0.8f
        paged.canvas.drawRoundRect(sigBox, 6f, 6f, paint)
        paint.style = Paint.Style.FILL

        val sig1X = LEFT_MARGIN + 115f
        val sig2X = RIGHT_MARGIN - 115f
        val sigLineY = sigBox.top + 38f
        paint.color = COLOR_TEXT_MUTED
        paint.strokeWidth = 0.9f
        paged.canvas.drawLine(sig1X - 75f, sigLineY, sig1X + 75f, sigLineY, paint)
        paged.canvas.drawLine(sig2X - 75f, sigLineY, sig2X + 75f, sigLineY, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = TEXTO_BASE
        paint.color = COLOR_TEXT_DARK
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText("Entregado Por", sig1X, sigLineY + 12f, paint)
        paged.canvas.drawText("Recibido Conforme (Firma / C.I.)", sig2X, sigLineY + 12f, paint)

        }
        val safeCode = noteCode.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outFile = File(context.cacheDir, "Nota_Entrega_$safeCode.pdf")
        return renderAjustado(outFile, { alto -> construir(alto) }, dibujar, paraImagen)
    }

    // ==================== 4. REPORTE DE VENTAS Y CONTABILIDAD PDF ====================

    fun generateSalesReportPdf(
        context: Context,
        prefs: PreferencesManager,
        periodLabel: String,
        generatedBy: String,
        effectiveRate: Double,
        sales: List<Sale>,
        saleItems: List<SaleItem>,
        expenses: List<Expense> = emptyList(),
        casheaSettlements: List<CasheaSettlement> = emptyList(),
        purchaseInvoices: List<PurchaseInvoice> = emptyList(),
        suppliers: List<Supplier> = emptyList(),
        products: List<Product> = emptyList(),
        includeAccountingSections: Boolean = true,
        efectivoContadoUsd: Double? = null,
        paraImagen: Boolean = false
    ): File? {
        val rate = if (effectiveRate > 0.001) effectiveRate else 1.0
        val sdfDateTime = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val sdfFile = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault())
        val storeLabel = prefs.storeName.ifBlank { "Mi Tienda" }

        fun construir(alturaPagina: Int): PagedPdfCanvas = PagedPdfCanvas(
            storeName = storeLabel,
            runningHeaderTitle = "Reporte de Ventas ($periodLabel)",
            footerLeftLabel = "Control Contable y de Ventas • $storeLabel • No válido como factura fiscal",
            alturaPagina = alturaPagina,
            aImagen = paraImagen
        )
        val dibujar: (PagedPdfCanvas) -> Unit = { paged ->

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paged.y = drawStoreHeaderBanner(
            canvas = paged.canvas,
            prefs = prefs,
            documentTitle = "REPORTE DE VENTAS Y REGISTRO CONTABLE",
            documentRightPrimary = "${sales.size} FACTURA(S)",
            documentRightSecondary = "Emitido: ${sdfDateTime.format(Date())}"
        )

        // Period + Rate + Operator strip
        paint.color = COLOR_ROW_ALT
        val infoRect = RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 32f)
        paged.canvas.drawRoundRect(infoRect, 6f, 6f, paint)
        paint.style = Paint.Style.STROKE
        paint.color = COLOR_BORDER
        paint.strokeWidth = 0.8f
        paged.canvas.drawRoundRect(infoRect, 6f, 6f, paint)
        paint.style = Paint.Style.FILL

        val colW3 = CONTENT_WIDTH / 3f
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = TEXTO_MINI
        paint.color = COLOR_TEXT_MUTED
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paged.canvas.drawText("PERÍODO CONSULTADO:", LEFT_MARGIN + 10f, paged.y + 12f, paint)
        paged.canvas.drawText("GENERADO POR:", LEFT_MARGIN + colW3 + 10f, paged.y + 12f, paint)
        paged.canvas.drawText("TASA BCV REFERENCIAL:", LEFT_MARGIN + (colW3 * 2) + 10f, paged.y + 12f, paint)

        paint.textSize = TEXTO_BASE
        paint.color = COLOR_TEXT_DARK
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText(ellipsizeText(periodLabel, paint, colW3 - 18f), LEFT_MARGIN + 10f, paged.y + 24f, paint)
        paged.canvas.drawText(ellipsizeText(generatedBy.ifBlank { "Operador" }, paint, colW3 - 18f), LEFT_MARGIN + colW3 + 10f, paged.y + 24f, paint)
        paged.canvas.drawText("Bs. ${String.format(Locale.US, "%.2f", rate)}", LEFT_MARGIN + (colW3 * 2) + 10f, paged.y + 24f, paint)
        paged.y += 42f

        // Financial Calculations
        val grossSalesUsd = sales.sumOf { it.totalUsd }
        val grossSalesBs = sales.sumOf { if (it.totalBs > 0.001) it.totalBs else it.totalUsd * rate }
        val casheaCommissionUsd = casheaSettlements.sumOf { it.commissionAmountUsd }
        val realIncomeUsd = grossSalesUsd - casheaCommissionUsd
        val realIncomeBs = realIncomeUsd * rate
        val expensesUsd = expenses.sumOf { it.amountUsd }
        val expensesBs = expenses.sumOf { if (it.amountBs > 0.001) it.amountBs else it.amountUsd * rate }
        val netBalanceUsd = realIncomeUsd - expensesUsd
        val netBalanceBs = netBalanceUsd * rate

        val productMap = products.associateBy { it.id }
        val estimatedCogsUsd = if (products.isNotEmpty()) {
            saleItems.sumOf { item -> (productMap[item.productId]?.costPriceUsd ?: 0.0) * item.quantity }
        } else 0.0
        val estimatedGrossProfitUsd = realIncomeUsd - estimatedCogsUsd

        // --- SECTION 1: RESUMEN EJECUTIVO ---
        fun drawSectionTitle(title: String) {
            // Un poco de aire antes del titulo: sin esto la seccion se pega a la tabla anterior.
            paged.y += 6f
            paint.color = COLOR_NAVY
            paint.textSize = TITULO_SECCION
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText(title, LEFT_MARGIN, paged.y, paint)
            paged.y += 7f
            paint.color = COLOR_BORDER
            paint.strokeWidth = 0.8f
            paged.canvas.drawLine(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y, paint)
            paged.y += 11f
        }

        drawSectionTitle("1. RESUMEN EJECUTIVO FINANCIERO")

        val kpiGap = 8f
        val kpiCount = if (includeAccountingSections) 4 else 3
        val kpiW = (CONTENT_WIDTH - kpiGap * (kpiCount - 1)) / kpiCount
        // Cuadros del resumen mas bajos y sin relleno de color: el dato manda, el color solo
        // distingue el concepto en el texto y en el borde.
        val kpiH = 38f

        fun drawKpiBox(x: Float, title: String, primary: String, secondary: String, fgColor: Int, bgColor: Int) {
            val rect = RectF(x, paged.y, x + kpiW, paged.y + kpiH)
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            paged.canvas.drawRoundRect(rect, 6f, 6f, paint)
            paint.style = Paint.Style.STROKE
            paint.color = fgColor
            paint.strokeWidth = 0.6f
            paged.canvas.drawRoundRect(rect, 6f, 6f, paint)
            paint.style = Paint.Style.FILL

            paint.textAlign = Paint.Align.LEFT
            paint.color = fgColor
            paint.textSize = TEXTO_MINI
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paged.canvas.drawText(ellipsizeText(title, paint, kpiW - 12f), x + 7f, paged.y + 11f, paint)

            paint.textSize = TITULO_SECCION
            paged.canvas.drawText(ellipsizeText(primary, paint, kpiW - 12f), x + 7f, paged.y + 23f, paint)

            paint.textSize = TEXTO_MINI
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paged.canvas.drawText(ellipsizeText(secondary, paint, kpiW - 12f), x + 7f, paged.y + 33f, paint)
        }

        drawKpiBox(
            LEFT_MARGIN,
            "VENTAS BRUTAS",
            "${fmtUsd(grossSalesUsd)} USD",
            "${fmtBs(grossSalesBs)} (${sales.size} fac.)",
            COLOR_EMERALD,
            COLOR_EMERALD_BG
        )
        drawKpiBox(
            LEFT_MARGIN + (kpiW + kpiGap),
            "INGRESOS REALES",
            "${fmtUsd(realIncomeUsd)} USD",
            fmtBs(realIncomeBs),
            COLOR_INDIGO,
            Color.parseColor("#EFF6FF")
        )
        if (includeAccountingSections) {
            drawKpiBox(
                LEFT_MARGIN + (kpiW + kpiGap) * 2,
                "GASTOS OPERATIVOS",
                "-${fmtUsd(expensesUsd)} USD",
                "-${fmtBs(expensesBs)} (${expenses.size} reg.)",
                COLOR_RED,
                COLOR_RED_BG
            )
            drawKpiBox(
                LEFT_MARGIN + (kpiW + kpiGap) * 3,
                "BALANCE NETO",
                "${fmtUsd(netBalanceUsd)} USD",
                fmtBs(netBalanceBs),
                if (netBalanceUsd >= 0) COLOR_EMERALD else COLOR_RED,
                if (netBalanceUsd >= 0) COLOR_EMERALD_BG else COLOR_RED_BG
            )
        } else {
            val marginPct = if (realIncomeUsd > 0.001) (estimatedGrossProfitUsd / realIncomeUsd) * 100.0 else 0.0
            drawKpiBox(
                LEFT_MARGIN + (kpiW + kpiGap) * 2,
                "UTILIDAD BRUTA EST.",
                "${fmtUsd(estimatedGrossProfitUsd)} USD",
                "Margen: ${String.format(Locale.US, "%.1f%%", marginPct)}",
                COLOR_AMBER,
                COLOR_AMBER_BG
            )
        }

        paged.y += kpiH + 16f

        if (casheaCommissionUsd > 0.001) {
            paint.color = COLOR_AMBER_BG
            paged.canvas.drawRoundRect(RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 20f), 5f, 5f, paint)
            paint.color = COLOR_AMBER
            paint.textSize = TEXTO_CHICO
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText(
                "Ingresos no recibidos (Comisiones Cashea en ${casheaSettlements.size} liquidación(es)): -${fmtUsd(casheaCommissionUsd)} USD (-${fmtBs(casheaCommissionUsd * rate)})",
                LEFT_MARGIN + 10f,
                paged.y + 13f,
                paint
            )
            paged.y += 26f
        }

        // --- SECTION 2: MÉTODOS DE PAGO ---
        paged.ensureSpace(135f)
        drawSectionTitle("2. DESGLOSE DE INGRESOS POR MÉTODO DE PAGO")

        paint.color = Color.parseColor("#EDE9FE")
        paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 18f, paint)
        paint.color = Color.parseColor("#3730A3")
        paint.textSize = TEXTO_CHICO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textAlign = Paint.Align.LEFT
        paged.canvas.drawText("Método de Pago", LEFT_MARGIN + 8f, paged.y + 12f, paint)
        paged.canvas.drawText("Operaciones", LEFT_MARGIN + 205f, paged.y + 12f, paint)
        paint.textAlign = Paint.Align.RIGHT
        paged.canvas.drawText("Total ($ USD)", RIGHT_MARGIN - 125f, paged.y + 12f, paint)
        paged.canvas.drawText("Total (Bs.)", RIGHT_MARGIN - 8f, paged.y + 12f, paint)
        paged.y += 18f

        val totalCashUsd = sales.sumOf { it.paymentCashUsd }
        val totalMobileBs = sales.sumOf { it.paymentMobileBs }
        val totalCardBs = sales.sumOf { it.paymentCardBs }
        val totalCasheaUsd = sales.sumOf { it.paymentCasheaUsd }
        val totalCreditUsd = sales.sumOf { it.paymentCreditUsd }

        data class PaymentSummaryRow(val name: String, val count: Int, val usd: Double, val bs: Double)
        val paymentRows = listOf(
            PaymentSummaryRow("Efectivo Divisas ($ USD)", sales.count { it.paymentCashUsd > 0.001 }, totalCashUsd, totalCashUsd * rate),
            PaymentSummaryRow("Pago Móvil (Bs.)", sales.count { it.paymentMobileBs > 0.001 }, totalMobileBs / rate, totalMobileBs),
            PaymentSummaryRow("Punto de Venta / Débito (Bs.)", sales.count { it.paymentCardBs > 0.001 }, totalCardBs / rate, totalCardBs),
            PaymentSummaryRow("Cashea ($ USD)", sales.count { it.paymentCasheaUsd > 0.001 }, totalCasheaUsd, totalCasheaUsd * rate),
            PaymentSummaryRow("Ventas a Crédito ($ USD)", sales.count { it.paymentCreditUsd > 0.001 }, totalCreditUsd, totalCreditUsd * rate)
        )

        paymentRows.forEachIndexed { idx, row ->
            if (idx % 2 == 1) {
                paint.color = COLOR_ROW_ALT
                paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 16f, paint)
            }
            paint.color = COLOR_TEXT_DARK
            paint.textSize = TEXTO_CHICO
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText(row.name, LEFT_MARGIN + 8f, paged.y + 11f, paint)
            paged.canvas.drawText("${row.count} fac.", LEFT_MARGIN + 205f, paged.y + 11f, paint)
            paint.textAlign = Paint.Align.RIGHT
            paged.canvas.drawText(fmtUsd(row.usd), RIGHT_MARGIN - 125f, paged.y + 11f, paint)
            paged.canvas.drawText(fmtBs(row.bs), RIGHT_MARGIN - 8f, paged.y + 11f, paint)
            paged.y += 16f
        }

        paint.color = COLOR_NAVY
        paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 18f, paint)
        paint.color = Color.WHITE
        paint.textSize = TEXTO_BASE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textAlign = Paint.Align.LEFT
        paged.canvas.drawText("TOTAL FACTURADO EN EL PERÍODO", LEFT_MARGIN + 8f, paged.y + 12f, paint)
        paint.textAlign = Paint.Align.RIGHT
        paged.canvas.drawText("${fmtUsd(grossSalesUsd)} USD", RIGHT_MARGIN - 125f, paged.y + 12f, paint)
        paged.canvas.drawText(fmtBs(grossSalesBs), RIGHT_MARGIN - 8f, paged.y + 12f, paint)
        paged.y += 26f

        // --- CUADRE DE EFECTIVO (solo si el cajero conto la caja) ---
        if (efectivoContadoUsd != null) {
            val diferencia = efectivoContadoUsd - totalCashUsd
            val cuadra = kotlin.math.abs(diferencia) < 0.005
            paged.ensureSpace(60f)
            paint.color = when {
                cuadra -> Color.parseColor("#DCFCE7")
                diferencia > 0 -> Color.parseColor("#DBEAFE")
                else -> Color.parseColor("#FEE2E2")
            }
            paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 44f, paint)
            paint.color = when {
                cuadra -> Color.parseColor("#166534")
                diferencia > 0 -> Color.parseColor("#1E40AF")
                else -> Color.parseColor("#991B1B")
            }
            paint.textSize = TEXTO_BASE
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText("CUADRE DE EFECTIVO EN DIVISAS", LEFT_MARGIN + 8f, paged.y + 13f, paint)
            paint.textAlign = Paint.Align.RIGHT
            paged.canvas.drawText(
                if (cuadra) "CUADRA EXACTO" else if (diferencia > 0) "SOBRANTE ${fmtUsd(diferencia)}" else "FALTANTE ${fmtUsd(-diferencia)}",
                RIGHT_MARGIN - 8f, paged.y + 13f, paint
            )
            paint.textSize = TEXTO_CHICO
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText("Esperado en caja: ${fmtUsd(totalCashUsd)}", LEFT_MARGIN + 8f, paged.y + 30f, paint)
            paint.textAlign = Paint.Align.RIGHT
            paged.canvas.drawText("Contado fisicamente: ${fmtUsd(efectivoContadoUsd)}", RIGHT_MARGIN - 8f, paged.y + 30f, paint)
            paged.y += 52f
        }

        // --- SECTION 3: DESGLOSE FISCAL (SENIAT) ---
        paged.ensureSpace(140f)
        drawSectionTitle("3. RESUMEN FISCAL Y TRIBUTARIO (SENIAT)")

        val totalBaseTaxUsd = sales.sumOf { it.baseTaxableUsd }
        val totalBaseExemptUsd = sales.sumOf { it.baseExemptUsd }
        val totalDiscountUsd = sales.sumOf { it.discountUsd }
        val totalIvaUsd = sales.sumOf { it.ivaUsd }
        val totalIgtfUsd = sales.sumOf { it.igtfUsd }
        val totalIgtfBs = sales.sumOf { if (it.igtfBs > 0.001) it.igtfBs else it.igtfUsd * rate }
        val totalRetIvaClientUsd = sales.sumOf { it.retencionIvaUsd }
        val totalRetIslrClientUsd = sales.sumOf { it.retencionIslrUsd }

        paint.color = COLOR_ROW_ALT
        paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 18f, paint)
        paint.color = COLOR_TEXT_MUTED
        paint.textSize = TEXTO_CHICO
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textAlign = Paint.Align.LEFT
        paged.canvas.drawText("Concepto Tributario", LEFT_MARGIN + 8f, paged.y + 12f, paint)
        paint.textAlign = Paint.Align.RIGHT
        paged.canvas.drawText("Monto ($ USD)", RIGHT_MARGIN - 125f, paged.y + 12f, paint)
        paged.canvas.drawText("Monto (Bs.)", RIGHT_MARGIN - 8f, paged.y + 12f, paint)
        paged.y += 18f

        val taxLines = mutableListOf(
            Triple("Base Imponible Gravable (IVA 16%)", totalBaseTaxUsd, totalBaseTaxUsd * rate),
            Triple("Ventas Exentas de Impuesto (IVA 0%)", totalBaseExemptUsd, totalBaseExemptUsd * rate)
        )
        if (totalDiscountUsd > 0.001) {
            taxLines.add(Triple("Descuentos Otorgados (pre-IVA)", -totalDiscountUsd, -totalDiscountUsd * rate))
        }
        taxLines.add(Triple("IVA Débito Fiscal Recaudado (16%)", totalIvaUsd, totalIvaUsd * rate))
        if (totalIgtfUsd > 0.001 || totalIgtfBs > 0.001) {
            taxLines.add(Triple("IGTF Percibido Divisas (3%)", totalIgtfUsd, totalIgtfBs))
        }
        if (totalRetIvaClientUsd > 0.001) {
            taxLines.add(Triple("Retenciones IVA de Clientes", totalRetIvaClientUsd, totalRetIvaClientUsd * rate))
        }
        if (totalRetIslrClientUsd > 0.001) {
            taxLines.add(Triple("Retenciones ISLR de Clientes", totalRetIslrClientUsd, totalRetIslrClientUsd * rate))
        }
        if (includeAccountingSections && purchaseInvoices.isNotEmpty()) {
            val purchasesTotalUsd = purchaseInvoices.sumOf { it.totalAmount }
            val purchasesIvaUsd = purchaseInvoices.sumOf { it.taxAmountUsd }
            taxLines.add(Triple("Compras a Proveedores (${purchaseInvoices.size} fac.)", purchasesTotalUsd, purchasesTotalUsd * rate))
            taxLines.add(Triple("IVA Crédito Fiscal Pagado a Proveedores", purchasesIvaUsd, purchasesIvaUsd * rate))
        }

        taxLines.forEachIndexed { idx, row ->
            paged.ensureSpace(18f)
            if (idx % 2 == 1) {
                paint.color = COLOR_ROW_ALT
                paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 16f, paint)
            }
            paint.color = COLOR_TEXT_DARK
            paint.textSize = TEXTO_CHICO
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText(row.first, LEFT_MARGIN + 8f, paged.y + 11f, paint)
            paint.textAlign = Paint.Align.RIGHT
            paged.canvas.drawText(fmtUsd(row.second), RIGHT_MARGIN - 125f, paged.y + 11f, paint)
            paged.canvas.drawText(fmtBs(row.third), RIGHT_MARGIN - 8f, paged.y + 11f, paint)
            paged.y += 16f
        }
        paged.y += 18f

        // --- SECTION 4: PRODUCTOS VENDIDOS ---
        data class GroupedProd(val name: String, val exempt: Boolean, val qty: Double, val totalUsd: Double)
        val groupedProducts = saleItems.groupBy { it.productName }.map { (name, pList) ->
            GroupedProd(
                name = name,
                exempt = pList.any { it.isTaxExempt },
                qty = pList.sumOf { it.quantity },
                totalUsd = pList.sumOf { it.priceUsd * it.quantity }
            )
        }.sortedByDescending { it.qty }

        if (groupedProducts.isNotEmpty()) {
            paged.ensureSpace(75f)
            drawSectionTitle("4. CONSOLIDADO DE PRODUCTOS VENDIDOS (${groupedProducts.size} ítems)")

            fun drawProdHeader(c: Canvas) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.color = Color.parseColor("#E0F2FE")
                c.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 18f, p)
                p.color = Color.parseColor("#0369A1")
                p.textSize = TEXTO_CHICO
                p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                p.textAlign = Paint.Align.LEFT
                c.drawText("#  Producto", LEFT_MARGIN + 8f, paged.y + 12f, p)
                c.drawText("Condición", LEFT_MARGIN + 260f, paged.y + 12f, p)
                p.textAlign = Paint.Align.CENTER
                c.drawText("Cant.", LEFT_MARGIN + 340f, paged.y + 12f, p)
                p.textAlign = Paint.Align.RIGHT
                c.drawText("Total ($ USD)", RIGHT_MARGIN - 98f, paged.y + 12f, p)
                c.drawText("Total (Bs.)", RIGHT_MARGIN - 8f, paged.y + 12f, p)
                paged.y += 18f
            }

            drawProdHeader(paged.canvas)

            groupedProducts.take(40).forEachIndexed { idx, prod ->
                paged.ensureSpace(18f) { drawProdHeader(it) }
                if (idx % 2 == 1) {
                    paint.color = COLOR_ROW_ALT
                    paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 16f, paint)
                }
                paint.color = COLOR_TEXT_DARK
                paint.textSize = TEXTO_CHICO
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paint.textAlign = Paint.Align.LEFT
                val label = "${idx + 1}. ${prod.name}"
                paged.canvas.drawText(ellipsizeText(label, paint, 240f), LEFT_MARGIN + 8f, paged.y + 11f, paint)

                paint.color = if (prod.exempt) COLOR_EMERALD else COLOR_TEXT_MUTED
                paint.typeface = Typeface.create(Typeface.DEFAULT, if (prod.exempt) Typeface.BOLD else Typeface.NORMAL)
                paged.canvas.drawText(if (prod.exempt) "Exento" else "IVA 16%", LEFT_MARGIN + 260f, paged.y + 11f, paint)

                paint.color = COLOR_TEXT_DARK
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textAlign = Paint.Align.CENTER
                paged.canvas.drawText(fmtQty(prod.qty), LEFT_MARGIN + 340f, paged.y + 11f, paint)

                paint.textAlign = Paint.Align.RIGHT
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paged.canvas.drawText(fmtUsd(prod.totalUsd), RIGHT_MARGIN - 98f, paged.y + 11f, paint)
                paged.canvas.drawText(fmtBs(prod.totalUsd * rate), RIGHT_MARGIN - 8f, paged.y + 11f, paint)
                paged.y += 16f
            }
            paged.y += 18f
        }

        // --- SECTION 5: RELACIÓN DETALLADA DE FACTURAS ---
        paged.ensureSpace(75f)
        drawSectionTitle("5. RELACIÓN DETALLADA DE FACTURAS EMITIDAS (${sales.size})")

        fun drawSalesTableHeader(c: Canvas) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = COLOR_ROW_ALT
            c.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 18f, p)
            p.color = COLOR_TEXT_MUTED
            p.textSize = TEXTO_CHICO
            p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            p.textAlign = Paint.Align.LEFT
            c.drawText("Fac.", LEFT_MARGIN + 6f, paged.y + 12f, p)
            c.drawText("Fecha/Hora", LEFT_MARGIN + 42f, paged.y + 12f, p)
            c.drawText("Cliente (CI/RIF)", LEFT_MARGIN + 118f, paged.y + 12f, p)
            c.drawText("Pago", LEFT_MARGIN + 286f, paged.y + 12f, p)
            p.textAlign = Paint.Align.RIGHT
            c.drawText("IVA ($)", RIGHT_MARGIN - 148f, paged.y + 12f, p)
            c.drawText("Total ($)", RIGHT_MARGIN - 84f, paged.y + 12f, p)
            c.drawText("Total (Bs.)", RIGHT_MARGIN - 6f, paged.y + 12f, p)
            paged.y += 18f
        }

        drawSalesTableHeader(paged.canvas)

        if (sales.isEmpty()) {
            paint.color = COLOR_TEXT_MUTED
            paint.textSize = TEXTO_BASE
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText("No se registraron facturas en este período.", LEFT_MARGIN + 8f, paged.y + 13f, paint)
            paged.y += 22f
        } else {
            val saleDateFmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
            sales.forEachIndexed { idx, sale ->
                paged.ensureSpace(18f) { drawSalesTableHeader(it) }
                if (idx % 2 == 1) {
                    paint.color = COLOR_ROW_ALT
                    paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 16f, paint)
                }

                paint.color = COLOR_TEXT_DARK
                paint.textSize = TEXTO_MINI
                paint.textAlign = Paint.Align.LEFT
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paged.canvas.drawText("#${sale.id}", LEFT_MARGIN + 6f, paged.y + 11f, paint)

                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paged.canvas.drawText(saleDateFmt.format(Date(sale.timestamp)), LEFT_MARGIN + 42f, paged.y + 11f, paint)

                val clientLabel = "${sale.customerName.ifBlank { "Consumidor Final" }} (${sale.customerDocument.ifBlank { "S/D" }})"
                paged.canvas.drawText(ellipsizeText(clientLabel, paint, 162f), LEFT_MARGIN + 118f, paged.y + 11f, paint)

                val methods = listOfNotNull(
                    if (sale.paymentCashUsd > 0.001) "Efec.$" else null,
                    if (sale.paymentMobileBs > 0.001) "P.Móvil" else null,
                    if (sale.paymentCardBs > 0.001) "Punto" else null,
                    if (sale.paymentCasheaUsd > 0.001) "Cashea" else null,
                    if (sale.paymentCreditUsd > 0.001) "Crédito" else null
                )
                val payStr = when {
                    methods.size > 1 -> "Mixto"
                    methods.size == 1 -> methods.first()
                    else -> "Contado"
                }
                paged.canvas.drawText(payStr, LEFT_MARGIN + 286f, paged.y + 11f, paint)

                val saleBs = if (sale.totalBs > 0.001) sale.totalBs else sale.totalUsd * (if (sale.rateBcv > 0.001) sale.rateBcv else rate)
                paint.textAlign = Paint.Align.RIGHT
                paged.canvas.drawText(fmtUsd(sale.ivaUsd), RIGHT_MARGIN - 148f, paged.y + 11f, paint)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paged.canvas.drawText(fmtUsd(sale.totalUsd), RIGHT_MARGIN - 84f, paged.y + 11f, paint)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paged.canvas.drawText(fmtBs(saleBs), RIGHT_MARGIN - 6f, paged.y + 11f, paint)

                paged.y += 16f
            }

            // Summary Row
            paged.ensureSpace(22f)
            paint.color = COLOR_NAVY
            paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 18f, paint)
            paint.color = Color.WHITE
            paint.textSize = TEXTO_CHICO
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText("TOTALES (${sales.size} FACTURAS)", LEFT_MARGIN + 6f, paged.y + 12f, paint)
            paint.textAlign = Paint.Align.RIGHT
            paged.canvas.drawText(fmtUsd(totalIvaUsd), RIGHT_MARGIN - 148f, paged.y + 12f, paint)
            paged.canvas.drawText(fmtUsd(grossSalesUsd), RIGHT_MARGIN - 84f, paged.y + 12f, paint)
            paged.canvas.drawText(fmtBs(grossSalesBs), RIGHT_MARGIN - 6f, paged.y + 12f, paint)
            paged.y += 30f
        }

        // --- SECTION 6: GASTOS Y LIQUIDACIONES CASHEA (if accounting sections enabled) ---
        if (includeAccountingSections && (expenses.isNotEmpty() || casheaSettlements.isNotEmpty())) {
            paged.ensureSpace(70f)
            drawSectionTitle("6. EGRESOS OPERATIVOS Y COMISIONES CASHEA (${expenses.size + casheaSettlements.size})")

            val expDateFmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
            casheaSettlements.forEach { cs ->
                paged.ensureSpace(18f)
                paint.color = COLOR_AMBER
                paint.textSize = TEXTO_CHICO
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textAlign = Paint.Align.LEFT
                paged.canvas.drawText(
                    "[Cashea] ${expDateFmt.format(Date(cs.settlementDate))} • Liquidado: ${fmtUsd(cs.grossAmountUsd)} (${String.format(Locale.US, "%.1f%%", cs.commissionPercentage)} com.)",
                    LEFT_MARGIN + 6f,
                    paged.y + 11f,
                    paint
                )
                paint.textAlign = Paint.Align.RIGHT
                paged.canvas.drawText("-${fmtUsd(cs.commissionAmountUsd)}", RIGHT_MARGIN - 6f, paged.y + 11f, paint)
                paged.y += 16f
            }

            expenses.forEach { exp ->
                paged.ensureSpace(18f)
                paint.color = COLOR_RED
                paint.textSize = TEXTO_CHICO
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paint.textAlign = Paint.Align.LEFT
                val desc = "[${exp.category}] ${expDateFmt.format(Date(exp.timestamp))} • ${exp.description.ifBlank { exp.paymentMethod }}"
                paged.canvas.drawText(ellipsizeText(desc, paint, 415f), LEFT_MARGIN + 6f, paged.y + 11f, paint)
                paint.textAlign = Paint.Align.RIGHT
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paged.canvas.drawText("-${fmtUsd(exp.amountUsd)}", RIGHT_MARGIN - 6f, paged.y + 11f, paint)
                paged.y += 16f
            }
            paged.y += 18f
        }

        // --- SECTION 7: FIRMAS CONTABLES ---
        paged.ensureSpace(75f)
        val sigBox = RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 62f)
        paint.color = COLOR_ROW_ALT
        paged.canvas.drawRoundRect(sigBox, 6f, 6f, paint)
        paint.style = Paint.Style.STROKE
        paint.color = COLOR_BORDER
        paint.strokeWidth = 0.8f
        paged.canvas.drawRoundRect(sigBox, 6f, 6f, paint)
        paint.style = Paint.Style.FILL

        val sig1X = LEFT_MARGIN + 115f
        val sig2X = RIGHT_MARGIN - 115f
        val sigLineY = sigBox.top + 38f
        paint.color = COLOR_TEXT_MUTED
        paint.strokeWidth = 0.9f
        paged.canvas.drawLine(sig1X - 75f, sigLineY, sig1X + 75f, sigLineY, paint)
        paged.canvas.drawLine(sig2X - 75f, sigLineY, sig2X + 75f, sigLineY, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = TEXTO_BASE
        paint.color = COLOR_TEXT_DARK
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paged.canvas.drawText("Elaborado Por ($generatedBy)", sig1X, sigLineY + 12f, paint)
        paged.canvas.drawText("Revisado / Contabilidad", sig2X, sigLineY + 12f, paint)
        // Sin esto el alto del contenido terminaba arriba de las firmas y el recorte las cortaba.
        paged.y = sigBox.bottom + 6f

        }
        val safePeriod = periodLabel.replace(Regex("[^A-Za-z0-9_-]"), "_").take(28)
        val outFile = File(context.cacheDir, "Reporte_Ventas_${safePeriod}_${sdfFile.format(Date())}.pdf")
        return renderAjustado(outFile, { alto -> construir(alto) }, dibujar, paraImagen)
    }

    // ==================== 5. REPORTE DE INVENTARIO (PDF) ====================

    fun generateInventoryPdf(
        context: Context,
        prefs: PreferencesManager,
        products: List<Product>,
        allProducts: List<Product> = products,
        effectiveRate: Double,
        filterLabel: String = "Todo el inventario",
        generatedBy: String = ""
    ): File? {
        val sdfDateTime = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val sdfFile = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
        val rate = if (effectiveRate > 0.001) effectiveRate else 1.0
        val storeLabel = prefs.storeName.ifBlank { "Mi Tienda" }
        val nowStr = sdfDateTime.format(Date())

        val paged = PagedPdfCanvas(
            storeName = storeLabel,
            runningHeaderTitle = "Inventario ($nowStr)",
            footerLeftLabel = "$storeLabel • Reporte de Inventario • Tasa BCV: ${String.format(Locale.US, "%.2f", rate)} Bs/$"
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paged.y = drawStoreHeaderBanner(
            canvas = paged.canvas,
            prefs = prefs,
            documentTitle = "REPORTE GENERAL DE INVENTARIO Y VALORACIÓN",
            documentRightPrimary = "${products.size} ÍTEMS",
            documentRightSecondary = nowStr
        )

        // Info strip
        val infoBox = RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 24f)
        paint.color = COLOR_ROW_ALT
        paged.canvas.drawRoundRect(infoBox, 5f, 5f, paint)
        paint.style = Paint.Style.STROKE
        paint.color = COLOR_BORDER
        paint.strokeWidth = 0.7f
        paged.canvas.drawRoundRect(infoBox, 5f, 5f, paint)
        paint.style = Paint.Style.FILL

        paint.textAlign = Paint.Align.LEFT
        paint.color = COLOR_TEXT_DARK
        paint.textSize = 8.2f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        val userPart = if (generatedBy.isNotBlank()) " • Usuario: $generatedBy" else ""
        paged.canvas.drawText(
            ellipsizeText("Filtro: $filterLabel$userPart", paint, 355f),
            LEFT_MARGIN + 8f,
            paged.y + 15f,
            paint
        )
        paint.textAlign = Paint.Align.RIGHT
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.color = COLOR_INDIGO
        paged.canvas.drawText(
            "Tasa BCV: ${String.format(Locale.US, "%.2f", rate)} Bs./$",
            RIGHT_MARGIN - 8f,
            paged.y + 15f,
            paint
        )
        paged.y += 34f

        // Inventory valuation metrics (physical items hold actual stock to avoid double-counting combos)
        val physicalProducts = products.filter { !it.isRecipe && !it.isCombo }
        val totalUnits = physicalProducts.sumOf { it.stock.coerceAtLeast(0.0) }
        val totalCostUsd = physicalProducts.sumOf { it.costPriceUsd.coerceAtLeast(0.0) * it.stock.coerceAtLeast(0.0) }
        val totalRetailUsd = physicalProducts.sumOf { it.priceUsd.coerceAtLeast(0.0) * it.stock.coerceAtLeast(0.0) }
        val outOfStockCount = physicalProducts.count { it.stock <= 0.001 }
        val lowStockCount = physicalProducts.count {
            it.isLowStockAlertEnabled && it.stock > 0.001 && it.stock <= (it.minStockAlertQuantity + 1e-6)
        }

        // Section 1: Summary KPIs
        fun drawInvSectionTitle(title: String) {
            paint.color = COLOR_NAVY
            paint.textSize = TITULO_SECCION
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText(title, LEFT_MARGIN, paged.y, paint)
            paged.y += 6f
            paint.color = COLOR_BORDER
            paint.strokeWidth = 0.8f
            paged.canvas.drawLine(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y, paint)
            paged.y += 8f
        }

        drawInvSectionTitle("1. RESUMEN DE EXISTENCIAS Y VALORACIÓN")

        val kpiGap = 8f
        val kpiW = (CONTENT_WIDTH - kpiGap * 3) / 4f
        val kpiH = 48f

        fun drawInvKpiBox(x: Float, title: String, primary: String, secondary: String, fgColor: Int, bgColor: Int) {
            val rect = RectF(x, paged.y, x + kpiW, paged.y + kpiH)
            paint.style = Paint.Style.FILL
            paint.color = bgColor
            paged.canvas.drawRoundRect(rect, 6f, 6f, paint)
            paint.style = Paint.Style.STROKE
            paint.color = fgColor
            paint.strokeWidth = 0.8f
            paged.canvas.drawRoundRect(rect, 6f, 6f, paint)
            paint.style = Paint.Style.FILL

            paint.textAlign = Paint.Align.LEFT
            paint.color = fgColor
            paint.textSize = 7.3f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paged.canvas.drawText(ellipsizeText(title, paint, kpiW - 12f), x + 7f, paged.y + 13f, paint)

            paint.textSize = TITULO_SECCION
            paged.canvas.drawText(ellipsizeText(primary, paint, kpiW - 12f), x + 7f, paged.y + 28f, paint)

            paint.textSize = 7.3f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paged.canvas.drawText(ellipsizeText(secondary, paint, kpiW - 12f), x + 7f, paged.y + 40f, paint)
        }

        drawInvKpiBox(
            x = LEFT_MARGIN,
            title = "CATÁLOGO TOTAL",
            primary = "${products.size} ítems",
            secondary = "$outOfStockCount agot. • $lowStockCount bajo",
            fgColor = COLOR_INDIGO,
            bgColor = Color.parseColor("#EFF6FF")
        )
        drawInvKpiBox(
            x = LEFT_MARGIN + (kpiW + kpiGap),
            title = "UNIDADES EN STOCK",
            primary = "${fmtQty(totalUnits)} u.",
            secondary = "${physicalProducts.size} prod. físicos",
            fgColor = if (outOfStockCount > 0) COLOR_AMBER else COLOR_EMERALD,
            bgColor = if (outOfStockCount > 0) COLOR_AMBER_BG else COLOR_EMERALD_BG
        )
        drawInvKpiBox(
            x = LEFT_MARGIN + (kpiW + kpiGap) * 2,
            title = "COSTO INVENTARIO",
            primary = "${fmtUsd(totalCostUsd)} USD",
            secondary = fmtBs(totalCostUsd * rate),
            fgColor = Color.parseColor("#475569"),
            bgColor = Color.parseColor("#F1F5F9")
        )
        drawInvKpiBox(
            x = LEFT_MARGIN + (kpiW + kpiGap) * 3,
            title = "VALOR DE VENTA",
            primary = "${fmtUsd(totalRetailUsd)} USD",
            secondary = fmtBs(totalRetailUsd * rate),
            fgColor = COLOR_EMERALD,
            bgColor = COLOR_EMERALD_BG
        )

        paged.y += kpiH + 14f

        // Section 2: Detailed Inventory Table
        drawInvSectionTitle("2. DETALLE DE PRODUCTOS EN INVENTARIO (${products.size})")

        fun drawInventoryTableHeader(c: Canvas) {
            val hPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            hPaint.color = COLOR_HEADER_BG
            c.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 19f, hPaint)
            hPaint.color = COLOR_TEXT_DARK
            hPaint.textSize = TEXTO_CHICO
            hPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            hPaint.textAlign = Paint.Align.LEFT
            c.drawText("Código", LEFT_MARGIN + 6f, paged.y + 13f, hPaint)
            c.drawText("Producto / Categoría", LEFT_MARGIN + 76f, paged.y + 13f, hPaint)
            hPaint.textAlign = Paint.Align.RIGHT
            c.drawText("Stock", RIGHT_MARGIN - 196f, paged.y + 13f, hPaint)
            c.drawText("Costo ($)", RIGHT_MARGIN - 134f, paged.y + 13f, hPaint)
            c.drawText("Venta ($)", RIGHT_MARGIN - 72f, paged.y + 13f, hPaint)
            c.drawText("Venta (Bs.)", RIGHT_MARGIN - 6f, paged.y + 13f, hPaint)
            paged.y += 19f
        }

        drawInventoryTableHeader(paged.canvas)

        if (products.isEmpty()) {
            paint.color = COLOR_TEXT_MUTED
            paint.textSize = TEXTO_MEDIO
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText("No hay productos registrados en el inventario.", LEFT_MARGIN + 8f, paged.y + 14f, paint)
            paged.y += 24f
        } else {
            val nameTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_DARK
                textSize = 8.2f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_MUTED
                textSize = 7.1f
            }

            products.forEachIndexed { idx, product ->
                val catLabel = product.category.ifBlank { "General" }
                val ivaTag = if (product.isTaxExempt) "Exento" else "IVA 16%"
                val typeTag = when {
                    product.isRecipe -> " • Receta"
                    product.isCombo -> " • Combo"
                    else -> ""
                }
                val aisleTag = if (product.aisleNumber.isNotBlank()) " • Pasillo ${product.aisleNumber}" else ""
                val subtitleStr = "$catLabel • $ivaTag$typeTag$aisleTag"

                val nameLayout = createStaticLayout(product.name.ifBlank { "Producto sin nombre" }, nameTextPaint, 200)
                val subLayout = createStaticLayout(subtitleStr, subTextPaint, 200)
                val rowHeight = maxOf(22f, nameLayout.height + subLayout.height + 8f)

                paged.ensureSpace(rowHeight + 4f) { drawInventoryTableHeader(it) }

                if (idx % 2 == 1) {
                    paint.color = COLOR_ROW_ALT
                    paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + rowHeight, paint)
                }

                // Code
                paint.color = COLOR_TEXT_MUTED
                paint.textSize = 7.6f
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paint.textAlign = Paint.Align.LEFT
                val codeText = product.code.ifBlank { "S/C" }
                paged.canvas.drawText(ellipsizeText(codeText, paint, 64f), LEFT_MARGIN + 6f, paged.y + 12f, paint)

                // Product name + subtitle
                paged.canvas.save()
                paged.canvas.translate(LEFT_MARGIN + 76f, paged.y + 4f)
                nameLayout.draw(paged.canvas)
                paged.canvas.translate(0f, nameLayout.height.toFloat() + 1f)
                subLayout.draw(paged.canvas)
                paged.canvas.restore()

                // Stock (color-coded)
                val effectiveStock = if (product.isCombo) {
                    product.calculateAvailableComboStock(allProducts)
                } else {
                    product.stock
                }
                val stockText = when {
                    product.isRecipe -> "Receta"
                    product.isCombo -> "${fmtQty(effectiveStock)} (C)"
                    else -> fmtQty(effectiveStock)
                }
                paint.textAlign = Paint.Align.RIGHT
                paint.textSize = TEXTO_CHICO
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.color = when {
                    product.isRecipe -> COLOR_AMBER
                    effectiveStock <= 0.001 -> COLOR_RED
                    effectiveStock <= 5.0 -> COLOR_AMBER
                    else -> COLOR_EMERALD
                }
                paged.canvas.drawText(stockText, RIGHT_MARGIN - 196f, paged.y + 13f, paint)

                // Cost USD
                val effectiveCost = if (product.isCombo) {
                    product.calculateCalculatedCostFromComponents(allProducts)
                } else {
                    product.costPriceUsd
                }
                paint.color = COLOR_TEXT_MUTED
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paged.canvas.drawText(
                    if (product.isRecipe) "—" else fmtUsd(effectiveCost),
                    RIGHT_MARGIN - 134f,
                    paged.y + 13f,
                    paint
                )

                // Price USD & Bs
                paint.color = COLOR_TEXT_DARK
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paged.canvas.drawText(fmtUsd(product.priceUsd), RIGHT_MARGIN - 72f, paged.y + 13f, paint)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paged.canvas.drawText(fmtBs(product.priceUsd * rate), RIGHT_MARGIN - 6f, paged.y + 13f, paint)

                // Row separator
                paint.color = COLOR_BORDER
                paint.strokeWidth = 0.4f
                paged.canvas.drawLine(LEFT_MARGIN, paged.y + rowHeight, RIGHT_MARGIN, paged.y + rowHeight, paint)

                paged.y += rowHeight
            }

            // Summary totals bar
            paged.ensureSpace(26f)
            paint.color = COLOR_NAVY
            paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 20f, paint)
            paint.color = Color.WHITE
            paint.textSize = TEXTO_CHICO
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText("TOTALES (${products.size} ÍTEMS)", LEFT_MARGIN + 6f, paged.y + 13f, paint)
            paint.textAlign = Paint.Align.RIGHT
            paged.canvas.drawText("${fmtQty(totalUnits)} u.", RIGHT_MARGIN - 196f, paged.y + 13f, paint)
            paged.canvas.drawText(fmtUsd(totalCostUsd), RIGHT_MARGIN - 134f, paged.y + 13f, paint)
            paged.canvas.drawText(fmtUsd(totalRetailUsd), RIGHT_MARGIN - 72f, paged.y + 13f, paint)
            paged.canvas.drawText(fmtBs(totalRetailUsd * rate), RIGHT_MARGIN - 6f, paged.y + 13f, paint)
            paged.y += 28f
        }

        // Signature / audit footer box
        paged.ensureSpace(68f)
        val sigBox = RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 56f)
        paint.color = COLOR_ROW_ALT
        paged.canvas.drawRoundRect(sigBox, 6f, 6f, paint)
        paint.style = Paint.Style.STROKE
        paint.color = COLOR_BORDER
        paint.strokeWidth = 0.8f
        paged.canvas.drawRoundRect(sigBox, 6f, 6f, paint)
        paint.style = Paint.Style.FILL

        val sig1X = LEFT_MARGIN + 120f
        val sig2X = RIGHT_MARGIN - 120f
        val sigLineY = sigBox.top + 34f
        paint.color = COLOR_TEXT_MUTED
        paint.strokeWidth = 0.9f
        paged.canvas.drawLine(sig1X - 75f, sigLineY, sig1X + 75f, sigLineY, paint)
        paged.canvas.drawLine(sig2X - 75f, sigLineY, sig2X + 75f, sigLineY, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 8.2f
        paint.color = COLOR_TEXT_DARK
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        val authorLabel = if (generatedBy.isNotBlank()) "Generado por ($generatedBy)" else "Responsable de Inventario"
        paged.canvas.drawText(authorLabel, sig1X, sigLineY + 12f, paint)
        paged.canvas.drawText("Verificado / Administración", sig2X, sigLineY + 12f, paint)

        val outFile = File(context.cacheDir, "Inventario_${sdfFile.format(Date())}.pdf")
        return paged.finishAndSave(outFile)
    }

    // ==================== 6. REPORTE DE REGISTROS DE PUNTOS DE VENTA (PDF) ====================

    fun generatePosTerminalRecordsPdf(
        context: Context,
        prefs: PreferencesManager,
        records: List<PosTerminalRecord>,
        filterLabel: String = "Todos los registros",
        generatedBy: String = ""
    ): File? {
        val sdfDateTime = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val sdfFile = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
        val storeLabel = prefs.storeName.ifBlank { "Mi Tienda" }
        val nowStr = sdfDateTime.format(Date())

        val paged = PagedPdfCanvas(
            storeName = storeLabel,
            runningHeaderTitle = "Puntos de Venta ($nowStr)",
            footerLeftLabel = "$storeLabel • Registro de Puntos de Venta (${records.size} tickets)"
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paged.y = drawStoreHeaderBanner(
            canvas = paged.canvas,
            prefs = prefs,
            documentTitle = "REGISTRO DE TICKETS Y TRANSACCIONES DE PUNTOS DE VENTA",
            documentRightPrimary = "${records.size} TICKETS",
            documentRightSecondary = nowStr
        )

        // Info strip
        val infoBox = RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 24f)
        paint.color = COLOR_ROW_ALT
        paged.canvas.drawRoundRect(infoBox, 5f, 5f, paint)
        paint.style = Paint.Style.STROKE
        paint.color = COLOR_BORDER
        paint.strokeWidth = 0.7f
        paged.canvas.drawRoundRect(infoBox, 5f, 5f, paint)
        paint.style = Paint.Style.FILL

        paint.textAlign = Paint.Align.LEFT
        paint.color = COLOR_TEXT_DARK
        paint.textSize = 8.2f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        val userPart = if (generatedBy.isNotBlank()) " • Usuario: $generatedBy" else ""
        paged.canvas.drawText(
            ellipsizeText("Filtro: $filterLabel$userPart", paint, 380f),
            LEFT_MARGIN + 8f,
            paged.y + 15f,
            paint
        )
        paint.textAlign = Paint.Align.RIGHT
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.color = COLOR_INDIGO
        paged.canvas.drawText(
            "Emitido: $nowStr",
            RIGHT_MARGIN - 8f,
            paged.y + 15f,
            paint
        )
        paged.y += 34f

        val approved = records.filter { it.transactionStatus.equals("APROBADA", ignoreCase = true) }
        val rejected = records.filter { it.transactionStatus.equals("RECHAZADA", ignoreCase = true) }
        val voided = records.filter { it.transactionStatus.equals("ANULADA", ignoreCase = true) }

        val approvedBs = approved.filter { !it.currency.equals("USD", ignoreCase = true) }.sumOf { it.totalAmount }
        val approvedUsd = approved.filter { it.currency.equals("USD", ignoreCase = true) }.sumOf { it.totalAmount }

        fun drawPosSecTitle(title: String) {
            paint.color = COLOR_NAVY
            paint.textSize = TITULO_SECCION
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText(title, LEFT_MARGIN, paged.y, paint)
            paged.y += 6f
            paint.color = COLOR_BORDER
            paint.strokeWidth = 0.8f
            paged.canvas.drawLine(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y, paint)
            paged.y += 8f
        }

        drawPosSecTitle("1. RESUMEN DE OPERACIONES DE PUNTO DE VENTA")

        val kpiGap = 8f
        val kpiW = (CONTENT_WIDTH - kpiGap * 3) / 4f
        val kpiH = 48f

        fun drawPosKpi(x: Float, title: String, primary: String, secondary: String, fgColor: Int, bgColor: Int) {
            val rect = RectF(x, paged.y, x + kpiW, paged.y + kpiH)
            paint.style = Paint.Style.FILL
            paint.color = bgColor
            paged.canvas.drawRoundRect(rect, 6f, 6f, paint)
            paint.style = Paint.Style.STROKE
            paint.color = fgColor
            paint.strokeWidth = 0.8f
            paged.canvas.drawRoundRect(rect, 6f, 6f, paint)
            paint.style = Paint.Style.FILL

            paint.textAlign = Paint.Align.LEFT
            paint.color = fgColor
            paint.textSize = 7.3f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paged.canvas.drawText(ellipsizeText(title, paint, kpiW - 12f), x + 7f, paged.y + 13f, paint)

            paint.textSize = TITULO_SECCION
            paged.canvas.drawText(ellipsizeText(primary, paint, kpiW - 12f), x + 7f, paged.y + 28f, paint)

            paint.textSize = 7.3f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paged.canvas.drawText(ellipsizeText(secondary, paint, kpiW - 12f), x + 7f, paged.y + 40f, paint)
        }

        drawPosKpi(
            x = LEFT_MARGIN,
            title = "TOTAL TICKETS",
            primary = "${records.size} reg.",
            secondary = "${approved.size} aprobadas",
            fgColor = COLOR_INDIGO,
            bgColor = Color.parseColor("#EFF6FF")
        )
        drawPosKpi(
            x = LEFT_MARGIN + (kpiW + kpiGap),
            title = "APROBADO EN BS.",
            primary = fmtBs(approvedBs),
            secondary = "${approved.count { !it.currency.equals("USD", true) }} vouchers Bs.",
            fgColor = COLOR_EMERALD,
            bgColor = COLOR_EMERALD_BG
        )
        drawPosKpi(
            x = LEFT_MARGIN + (kpiW + kpiGap) * 2,
            title = "APROBADO EN USD",
            primary = fmtUsd(approvedUsd),
            secondary = "${approved.count { it.currency.equals("USD", true) }} vouchers $",
            fgColor = Color.parseColor("#0F766E"),
            bgColor = Color.parseColor("#F0FDFA")
        )
        drawPosKpi(
            x = LEFT_MARGIN + (kpiW + kpiGap) * 3,
            title = "RECHAZ. / ANUL.",
            primary = "${rejected.size + voided.size}",
            secondary = "${rejected.size} rech. • ${voided.size} anul.",
            fgColor = if (rejected.isNotEmpty() || voided.isNotEmpty()) COLOR_RED else Color.parseColor("#475569"),
            bgColor = if (rejected.isNotEmpty() || voided.isNotEmpty()) COLOR_RED_BG else Color.parseColor("#F1F5F9")
        )

        paged.y += kpiH + 14f

        drawPosSecTitle("2. DETALLE DE TRANSACCIONES (${records.size})")

        fun drawPosTableHeader(c: Canvas) {
            val hPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            hPaint.color = COLOR_HEADER_BG
            c.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 19f, hPaint)
            hPaint.color = COLOR_TEXT_DARK
            hPaint.textSize = TEXTO_MINI
            hPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            hPaint.textAlign = Paint.Align.LEFT
            c.drawText("Fecha / Hora", LEFT_MARGIN + 6f, paged.y + 13f, hPaint)
            c.drawText("Recibo / Ref. / Aprob.", LEFT_MARGIN + 90f, paged.y + 13f, hPaint)
            c.drawText("Tarjeta / Terminal", LEFT_MARGIN + 206f, paged.y + 13f, hPaint)
            c.drawText("Operación", LEFT_MARGIN + 322f, paged.y + 13f, hPaint)
            c.drawText("Estado", LEFT_MARGIN + 398f, paged.y + 13f, hPaint)
            hPaint.textAlign = Paint.Align.RIGHT
            c.drawText("Monto Total", RIGHT_MARGIN - 6f, paged.y + 13f, hPaint)
            paged.y += 19f
        }

        drawPosTableHeader(paged.canvas)

        if (records.isEmpty()) {
            paint.color = COLOR_TEXT_MUTED
            paint.textSize = TEXTO_MEDIO
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText("No hay registros de puntos de venta en este filtro.", LEFT_MARGIN + 8f, paged.y + 14f, paint)
            paged.y += 24f
        } else {
            val boldBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_DARK
                textSize = 7.6f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val mutedBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_MUTED
                textSize = 7.0f
            }

            records.forEachIndexed { idx, rec ->
                val dateLabel = rec.transactionDateTime.ifBlank { sdfDateTime.format(Date(rec.transactionTimestamp)) }
                val codesStr = buildList {
                    if (rec.receiptNumber.isNotBlank()) add("Rec: ${rec.receiptNumber}")
                    if (rec.referenceNumber.isNotBlank()) add("Ref: ${rec.referenceNumber}")
                    if (rec.approvalNumber.isNotBlank()) add("Aprob: ${rec.approvalNumber}")
                }.joinToString("\n").ifBlank { "Sin códigos" }

                val cardLine = rec.maskedCardNumber.ifBlank { "Tarjeta S/N" }
                val bankLine = rec.bankOrTerminal.ifBlank { "POS Bancario" }

                val codesLayout = createStaticLayout(codesStr, boldBodyPaint, 110)
                val cardLayout = createStaticLayout(cardLine, boldBodyPaint, 110)
                val bankLayout = createStaticLayout(bankLine, mutedBodyPaint, 110)

                val rowHeight = maxOf(
                    24f,
                    codesLayout.height + 8f,
                    cardLayout.height + bankLayout.height + 9f
                )

                paged.ensureSpace(rowHeight + 4f) { drawPosTableHeader(it) }

                if (idx % 2 == 1) {
                    paint.color = COLOR_ROW_ALT
                    paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + rowHeight, paint)
                }

                // Fecha / Hora
                paint.color = COLOR_TEXT_DARK
                paint.textSize = TEXTO_MINI
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paint.textAlign = Paint.Align.LEFT
                paged.canvas.drawText(ellipsizeText(dateLabel, paint, 80f), LEFT_MARGIN + 6f, paged.y + 12f, paint)

                // Recibo / Ref / Aprob
                paged.canvas.save()
                paged.canvas.translate(LEFT_MARGIN + 90f, paged.y + 4f)
                codesLayout.draw(paged.canvas)
                paged.canvas.restore()

                // Tarjeta + Banco
                paged.canvas.save()
                paged.canvas.translate(LEFT_MARGIN + 206f, paged.y + 4f)
                cardLayout.draw(paged.canvas)
                paged.canvas.translate(0f, cardLayout.height.toFloat() + 1f)
                bankLayout.draw(paged.canvas)
                paged.canvas.restore()

                // Tipo de Operación
                paint.color = COLOR_TEXT_DARK
                paint.textSize = TEXTO_MINI
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paint.textAlign = Paint.Align.LEFT
                paged.canvas.drawText(ellipsizeText(rec.operationType.ifBlank { "COMPRA" }, paint, 70f), LEFT_MARGIN + 322f, paged.y + 12f, paint)

                // Estado
                val upperStatus = rec.transactionStatus.uppercase(Locale.ROOT)
                paint.color = when (upperStatus) {
                    "APROBADA" -> COLOR_EMERALD
                    "RECHAZADA" -> COLOR_RED
                    "ANULADA" -> COLOR_AMBER
                    else -> COLOR_TEXT_MUTED
                }
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paged.canvas.drawText(ellipsizeText(upperStatus, paint, 58f), LEFT_MARGIN + 398f, paged.y + 12f, paint)

                // Monto
                val amountStr = if (rec.currency.equals("USD", ignoreCase = true)) {
                    "${fmtUsd(rec.totalAmount)} USD"
                } else {
                    fmtBs(rec.totalAmount)
                }
                paint.color = COLOR_TEXT_DARK
                paint.textAlign = Paint.Align.RIGHT
                paint.textSize = TEXTO_CHICO
                paged.canvas.drawText(amountStr, RIGHT_MARGIN - 6f, paged.y + 12f, paint)

                paint.color = COLOR_BORDER
                paint.strokeWidth = 0.4f
                paged.canvas.drawLine(LEFT_MARGIN, paged.y + rowHeight, RIGHT_MARGIN, paged.y + rowHeight, paint)
                paged.y += rowHeight
            }

            // Totals Row
            paged.ensureSpace(24f)
            paint.color = COLOR_NAVY
            paged.canvas.drawRect(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 20f, paint)
            paint.color = Color.WHITE
            paint.textSize = TEXTO_CHICO
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.LEFT
            paged.canvas.drawText("TOTAL APROBADO (${approved.size} / ${records.size} TICKETS)", LEFT_MARGIN + 6f, paged.y + 13f, paint)
            paint.textAlign = Paint.Align.RIGHT
            val totalsSummary = buildList {
                if (approvedBs > 0.0 || approvedUsd <= 0.0) add(fmtBs(approvedBs))
                if (approvedUsd > 0.0) add("${fmtUsd(approvedUsd)} USD")
            }.joinToString("  |  ")
            paged.canvas.drawText(totalsSummary, RIGHT_MARGIN - 6f, paged.y + 13f, paint)
            paged.y += 28f
        }

        // Signature / audit box
        paged.ensureSpace(68f)
        val sigBox = RectF(LEFT_MARGIN, paged.y, RIGHT_MARGIN, paged.y + 56f)
        paint.color = COLOR_ROW_ALT
        paged.canvas.drawRoundRect(sigBox, 6f, 6f, paint)
        paint.style = Paint.Style.STROKE
        paint.color = COLOR_BORDER
        paint.strokeWidth = 0.8f
        paged.canvas.drawRoundRect(sigBox, 6f, 6f, paint)
        paint.style = Paint.Style.FILL

        val sig1X = LEFT_MARGIN + 120f
        val sig2X = RIGHT_MARGIN - 120f
        val sigLineY = sigBox.top + 34f
        paint.color = COLOR_TEXT_MUTED
        paint.strokeWidth = 0.9f
        paged.canvas.drawLine(sig1X - 75f, sigLineY, sig1X + 75f, sigLineY, paint)
        paged.canvas.drawLine(sig2X - 75f, sigLineY, sig2X + 75f, sigLineY, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 8.2f
        paint.color = COLOR_TEXT_DARK
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        val authorLabel = if (generatedBy.isNotBlank()) "Elaborado por ($generatedBy)" else "Responsable de Caja"
        paged.canvas.drawText(authorLabel, sig1X, sigLineY + 12f, paint)
        paged.canvas.drawText("Conciliación / Administración", sig2X, sigLineY + 12f, paint)

        val outFile = File(context.cacheDir, "PuntosDeVenta_${sdfFile.format(Date())}.pdf")
        return paged.finishAndSave(outFile)
    }
}
