package com.example.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import com.example.utils.Garantia
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.local.DeliveryNote
import com.example.data.local.DeliveryNoteItem
import com.example.data.local.PreferencesManager
import com.example.data.local.Quote
import com.example.data.local.QuoteItem
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import android.widget.Toast
import com.example.utils.ExportGate
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TicketUtils {

    /**
     * Genera el bitmap del ticket de venta adaptado dinámicamente al ancho del papel térmico:
     * - 58 mm: 384 px de ancho (portátil / BLE Fun Print / mini)
     * - 80 mm: 576 px de ancho (mostrador / USB / POS estándar)
     */
    /** Cantidad como se lee en un ticket: 1x, 2x, 1.5x (nunca 1.0x). */
    private fun cantidadTicket(cantidad: Double): String {
        return if (cantidad == cantidad.toInt().toDouble()) {
            cantidad.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", cantidad).trimEnd('0').trimEnd('.')
        }
    }

    fun generateTicketBitmap(
        context: Context,
        prefs: PreferencesManager,
        sale: Sale,
        items: List<SaleItem>,
        customWidthPx: Int? = null
    ): Bitmap {
        val is80mm = customWidthPx == 576 || (customWidthPx == null && prefs.printerPaperWidth.contains("80"))
        val width = if (is80mm) 576 else 384
        val baseLineHeight = if (is80mm) 30 else 24
        val height = (if (is80mm) 950 else 800) + (items.size * baseLineHeight)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val paint = Paint().apply {
            color = Color.BLACK
            textSize = if (is80mm) 18f else 15f
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
        }

        var y = if (is80mm) 48f else 38f
        val xCenter = width / 2f
        val xLeft = if (is80mm) 28f else 18f
        val xRight = width - (if (is80mm) 28f else 18f)

        // Header - Fiscal vs. Internal Control Notice
        paint.isFakeBoldText = true
        // La leyenda fiscal y el numero de comprobante solo van cuando una impresora fiscal
        // confirmo la emision y devolvio el numero de control. Antes se ponia por tener la casilla
        // activada, con el id de la venta como numero: un comprobante fiscal inventado.
        val controlConfirmado = sale.fiscalControlNumber.trim()
        if (controlConfirmado.isNotBlank()) {
            paint.textSize = if (is80mm) 16f else 13f
            // El origen importa: no es lo mismo la impresora fiscal que la imprenta digital.
            val brand = if (prefs.isFiscalPrinter) prefs.fiscalPrinterBrand.ifBlank { "FISCAL" } else "IMPRENTA DIGITAL"
            canvas.drawText("SENIAT - FACTURA FISCAL ($brand)", xCenter, y, paint)
            y += if (is80mm) 20f else 16f
            canvas.drawText("COMPROBANTE FISCAL N°: $controlConfirmado", xCenter, y, paint)
            y += if (is80mm) 22f else 18f
        } else {
            paint.textSize = if (is80mm) 14f else 11f
            canvas.drawText("SOLO PARA USO INTERNO - CONTROL DE VENTAS.", xCenter, y, paint)
            y += if (is80mm) 18f else 15f
            canvas.drawText("NO VÁLIDO COMO FACTURA FISCAL", xCenter, y, paint)
            y += if (is80mm) 22f else 18f
        }
        paint.isFakeBoldText = false

        // Header - Store Info
        paint.textSize = if (is80mm) 25f else 19f
        paint.isFakeBoldText = true
        canvas.drawText(prefs.storeName.ifBlank { "MI COMERCIO POS" }, xCenter, y, paint)
        y += if (is80mm) 30f else 24f

        paint.textSize = if (is80mm) 16f else 13f
        paint.isFakeBoldText = false
        canvas.drawText("RIF: ${prefs.storeRif.ifBlank { "J-00000000-0" }}", xCenter, y, paint)
        y += if (is80mm) 22f else 18f
        if (prefs.storeAddress.isNotBlank()) {
            canvas.drawText(prefs.storeAddress, xCenter, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (prefs.storePhone.isNotBlank()) {
            canvas.drawText("Telf: ${prefs.storePhone}", xCenter, y, paint)
            y += if (is80mm) 24f else 18f
        }
        y += if (is80mm) 10f else 6f

        // Document Info
        paint.textAlign = Paint.Align.LEFT
        // Con segundos: dos ventas en el mismo minuto tienen que poder distinguirse.
        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
        canvas.drawText("Fecha: ${sdf.format(Date(sale.timestamp))}", xLeft, y, paint)
        y += if (is80mm) 22f else 18f

        paint.isFakeBoldText = true
        canvas.drawText("Ticket N°: ${sale.id}", xLeft, y, paint)
        paint.isFakeBoldText = false
        y += if (is80mm) 22f else 18f

        val cashierDisplay = sale.cashierName.ifBlank { "Cajero" }
        val registerDisplay = sale.cashRegisterNumber.ifBlank { prefs.cashRegisterNumber.ifBlank { "01" } }
        canvas.drawText("Caja: $registerDisplay  •  Cajero(a): $cashierDisplay", xLeft, y, paint)
        y += if (is80mm) 22f else 18f

        canvas.drawText("Cliente: ${sale.customerName.ifBlank { "Consumidor Final" }}", xLeft, y, paint)
        y += if (is80mm) 22f else 18f

        canvas.drawText("CI/RIF: ${sale.customerDocument.ifBlank { "V-00000000" }}", xLeft, y, paint)
        y += if (is80mm) 26f else 22f

        val rate = if (sale.rateBcv > 0.001) sale.rateBcv else 1.0

        // Column Titles
        paint.isFakeBoldText = true
        paint.textSize = if (is80mm) 16f else 13f
        canvas.drawText("Cant / Descripción", xLeft, y, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Total Bs.", xRight, y, paint)
        paint.textAlign = Paint.Align.LEFT
        y += if (is80mm) 10f else 8f
        paint.isFakeBoldText = false
        canvas.drawLine(xLeft, y, xRight, y, paint)
        y += if (is80mm) 24f else 19f

        // Product Items Detail (Strictly in Bolívares)
        for (item in items) {
            val exemptTag = if (item.isTaxExempt) " (E)" else ""
            val line = "${cantidadTicket(item.quantity)}x ${item.productName}$exemptTag"
            canvas.drawText(line, xLeft, y, paint)
            paint.textAlign = Paint.Align.RIGHT
            val itemTotalBs = item.priceUsd * rate * item.quantity
            canvas.drawText(String.format("Bs. %.2f", itemTotalBs), xRight, y, paint)
            paint.textAlign = Paint.Align.LEFT
            y += if (is80mm) 24f else 19f

            // Garantia del renglon, debajo del producto. Si no tiene, no se imprime nada.
            val garantia = Garantia.textoImpreso(item.garantiaValor, item.garantiaUnidad, item.garantiaVencimiento)
            if (garantia != null) {
                canvas.drawText(garantia, xLeft + 10f, y, paint)
                y += if (is80mm) 22f else 18f
            }
        }

        y += if (is80mm) 8f else 6f
        canvas.drawLine(xLeft, y, xRight, y, paint)
        y += if (is80mm) 24f else 19f

        paint.textAlign = Paint.Align.RIGHT
        paint.textSize = if (is80mm) 16f else 13f

        val baseTaxableBs = sale.baseTaxableUsd * rate
        val baseExemptBs = sale.baseExemptUsd * rate
        val ivaBs = sale.ivaUsd * rate
        val igtfBs = if (sale.igtfBs > 0.001) sale.igtfBs else sale.igtfUsd * rate
        val totalBsCalculated = if (sale.totalBs > 0.001) sale.totalBs else sale.totalUsd * rate

        canvas.drawText("Tasa BCV del Día: Bs. ${String.format("%.2f", rate)}", xRight, y, paint)
        y += if (is80mm) 22f else 18f
        canvas.drawText("Base Imponible (16%): Bs. ${String.format("%.2f", baseTaxableBs)}", xRight, y, paint)
        y += if (is80mm) 22f else 18f
        if (sale.discountUsd > 0.001) {
            val discountBs = sale.discountUsd * rate
            canvas.drawText("Descuento (pre-IVA): -Bs. ${String.format("%.2f", discountBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (baseExemptBs > 0.001) {
            canvas.drawText("Monto Exento (0%): Bs. ${String.format("%.2f", baseExemptBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        canvas.drawText("IVA (16%): Bs. ${String.format("%.2f", ivaBs)}", xRight, y, paint)
        y += if (is80mm) 22f else 18f
        if (sale.divisasDiscountUsd > 0.001) {
            val descBs = sale.divisasDiscountUsd * rate
            canvas.drawText("Descuento pago divisas (${String.format("%.0f", sale.divisasDiscountPct)}%): -Bs. ${String.format("%.2f", descBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (igtfBs > 0.001) {
            canvas.drawText("IGTF (3% Divisas, impuesto): Bs. ${String.format("%.2f", igtfBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (sale.retencionIvaUsd > 0.001) {
            val retIvaBs = sale.retencionIvaUsd * rate
            canvas.drawText("Retención IVA: -Bs. ${String.format("%.2f", retIvaBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (sale.retencionIslrUsd > 0.001) {
            val retIslrBs = sale.retencionIslrUsd * rate
            canvas.drawText("Retención ISLR: -Bs. ${String.format("%.2f", retIslrBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        y += if (is80mm) 6f else 4f

        paint.textSize = if (is80mm) 20f else 16f
        paint.isFakeBoldText = true
        canvas.drawText("TOTAL: Bs. ${String.format("%.2f", totalBsCalculated)}", xRight, y, paint)
        y += if (is80mm) 28f else 24f

        paint.isFakeBoldText = false
        paint.textSize = if (is80mm) 16f else 13f
        if (sale.paymentCashUsd > 0.001) {
            val cashBs = sale.paymentCashUsd * rate
            canvas.drawText("Efectivo Recibido: Bs. ${String.format("%.2f", cashBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (sale.paymentCashBs > 0) {
            canvas.drawText("Efectivo Bs: Bs. ${String.format("%.2f", sale.paymentCashBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (sale.paymentMobileBs > 0) {
            canvas.drawText("Pago Móvil: Bs. ${String.format("%.2f", sale.paymentMobileBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (sale.paymentCardBs > 0) {
            canvas.drawText("Punto / Tarjeta: Bs. ${String.format("%.2f", sale.paymentCardBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (sale.paymentBiopagoBs > 0) {
            canvas.drawText("Biopago: Bs. ${String.format("%.2f", sale.paymentBiopagoBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (sale.paymentDivisasElectronicasUsd > 0.001) {
            val divisasElecBs = sale.paymentDivisasElectronicasUsd * rate
            canvas.drawText("Divisas Electrónicas: Bs. ${String.format("%.2f", divisasElecBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (sale.paymentCasheaUsd > 0.001) {
            val casheaBs = sale.paymentCasheaUsd * rate
            canvas.drawText("Cashea: Bs. ${String.format("%.2f", casheaBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (sale.paymentCreditUsd > 0.001) {
            val creditBs = sale.paymentCreditUsd * rate
            val creditStatus = if (sale.isCreditPaid) "PAGADO" else "PENDIENTE POR COBRAR"
            val pendingCreditBs = (sale.paymentCreditUsd - sale.creditPaidAmountUsd).coerceAtLeast(0.0) * rate
            canvas.drawText("Crédito Concedido: Bs. ${String.format("%.2f", creditBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
            paint.isFakeBoldText = true
            canvas.drawText("Estado Crédito: $creditStatus", xRight, y, paint)
            paint.isFakeBoldText = false
            y += if (is80mm) 22f else 18f
            if (!sale.isCreditPaid) {
                canvas.drawText("Saldo Pendiente: Bs. ${String.format("%.2f", pendingCreditBs)}", xRight, y, paint)
                y += if (is80mm) 22f else 18f
            }
        }

        y += if (is80mm) 26f else 20f
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = if (is80mm) 16f else 13f
        canvas.drawText("¡Gracias por su compra!", xCenter, y, paint)

        // Espacio en blanco al final: sin esto el ticket siguiente arranca pegado y el corte
        // se come la primera linea.
        return Bitmap.createBitmap(bitmap, 0, 0, width, (y + 90).toInt())
    }

    /**
     * Genera el bitmap de la Nota de Entrega adaptado dinámicamente al ancho térmico (58mm o 80mm).
     * Cumple con SENIAT: "NOTA DE ENTREGA • NO VÁLIDO PARA CRÉDITO FISCAL", sin desglose de IVA,
     * reflejando los montos en USD o Bolívares según note.displayCurrency.
     */
    fun generateDeliveryNoteBitmap(
        context: Context,
        prefs: PreferencesManager,
        note: DeliveryNote,
        items: List<DeliveryNoteItem>,
        customWidthPx: Int? = null
    ): Bitmap {
        val is80mm = customWidthPx == 576 || (customWidthPx == null && prefs.printerPaperWidth.contains("80"))
        val width = if (is80mm) 576 else 384
        val baseLineHeight = if (is80mm) 28 else 22
        val height = (if (is80mm) 960 else 820) + (items.size * baseLineHeight)
        val useBs = note.displayCurrency.equals("BS", ignoreCase = true)
        val rate = if (note.rateBcv > 0.001) note.rateBcv else 1.0

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val paint = Paint().apply {
            color = Color.BLACK
            textSize = if (is80mm) 18f else 15f
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
        }

        var y = if (is80mm) 44f else 36f
        val xCenter = width / 2f
        val xLeft = if (is80mm) 28f else 18f
        val xRight = width - (if (is80mm) 28f else 18f)

        // Header
        paint.textSize = if (is80mm) 24f else 19f
        paint.isFakeBoldText = true
        canvas.drawText(prefs.storeName.ifBlank { "MI COMERCIO POS" }, xCenter, y, paint)
        y += if (is80mm) 28f else 22f

        paint.textSize = if (is80mm) 16f else 13f
        paint.isFakeBoldText = false
        canvas.drawText("RIF: ${prefs.storeRif.ifBlank { "J-00000000-0" }}", xCenter, y, paint)
        y += if (is80mm) 22f else 18f
        if (prefs.storeAddress.isNotBlank()) {
            canvas.drawText(prefs.storeAddress, xCenter, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (prefs.storePhone.isNotBlank()) {
            canvas.drawText("Telf: ${prefs.storePhone}", xCenter, y, paint)
            y += if (is80mm) 24f else 18f
        }
        y += if (is80mm) 10f else 6f

        // Document Banner (SENIAT compliant)
        paint.color = Color.BLACK
        paint.textSize = if (is80mm) 18f else 14f
        paint.isFakeBoldText = true
        canvas.drawText("NOTA DE ENTREGA", xCenter, y, paint)
        y += if (is80mm) 22f else 18f
        paint.color = Color.DKGRAY
        paint.textSize = if (is80mm) 14f else 11f
        canvas.drawText("NO VÁLIDO PARA CRÉDITO FISCAL", xCenter, y, paint)
        paint.color = Color.BLACK
        paint.isFakeBoldText = false
        y += if (is80mm) 28f else 22f

        paint.textAlign = Paint.Align.LEFT
        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        canvas.drawText("Fecha: ${sdf.format(Date(note.timestamp))}", xLeft, y, paint)
        y += if (is80mm) 22f else 18f

        paint.isFakeBoldText = true
        canvas.drawText("N° Nota: ${note.noteNumber.ifBlank { "NE-${note.id}" }}", xLeft, y, paint)
        paint.isFakeBoldText = false
        y += if (is80mm) 22f else 18f

        val noteCashier = note.cashierName.ifBlank { "Cajero" }
        val noteRegister = note.cashRegisterNumber.ifBlank { prefs.cashRegisterNumber.ifBlank { "01" } }
        canvas.drawText("Caja: $noteRegister  •  Emite: $noteCashier", xLeft, y, paint)
        y += if (is80mm) 22f else 18f

        canvas.drawText("Cliente: ${note.customerName.ifBlank { "Cliente General" }}", xLeft, y, paint)
        y += if (is80mm) 22f else 18f

        canvas.drawText("CI/RIF: ${note.customerDocument.ifBlank { "V-00000000" }}", xLeft, y, paint)
        y += if (is80mm) 22f else 18f

        if (note.recipientName.isNotBlank()) {
            canvas.drawText("Receptor: ${note.recipientName}", xLeft, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (note.reasonOrObservation.isNotBlank()) {
            canvas.drawText("Obs.: ${note.reasonOrObservation}", xLeft, y, paint)
            y += if (is80mm) 22f else 18f
        }
        y += if (is80mm) 10f else 6f

        // Column Titles
        paint.isFakeBoldText = true
        paint.textSize = if (is80mm) 16f else 13f
        canvas.drawText("Cant. / Descripción", xLeft, y, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(if (useBs) "Total Bs." else "Total USD", xRight, y, paint)
        paint.textAlign = Paint.Align.LEFT
        y += if (is80mm) 10f else 8f
        paint.isFakeBoldText = false
        canvas.drawLine(xLeft, y, xRight, y, paint)
        y += if (is80mm) 24f else 19f

        // Items (no IVA breakdown)
        for (item in items) {
            val qtyLabel = if (item.quantity % 1.0 == 0.0) item.quantity.toInt().toString() else String.format(Locale.US, "%.2f", item.quantity)
            val lineTotalUsd = item.priceUsd * item.quantity
            val unitDisplay = if (useBs) "Bs. ${String.format(Locale.US, "%.2f", item.priceUsd * rate)}" else "\$${String.format(Locale.US, "%.2f", item.priceUsd)}"
            val line = "${qtyLabel}x ${item.productName} ($unitDisplay)"
            canvas.drawText(line.take(if (is80mm) 36 else 26), xLeft, y, paint)
            paint.textAlign = Paint.Align.RIGHT
            val lineTotalStr = if (useBs) {
                "Bs.${String.format(Locale.US, "%.2f", lineTotalUsd * rate)}"
            } else {
                "\$${String.format(Locale.US, "%.2f", lineTotalUsd)}"
            }
            canvas.drawText(lineTotalStr, xRight, y, paint)
            paint.textAlign = Paint.Align.LEFT
            y += if (is80mm) 24f else 19f
        }

        y += if (is80mm) 8f else 6f
        canvas.drawLine(xLeft, y, xRight, y, paint)
        y += if (is80mm) 26f else 20f

        // Totals in selected currency ONLY (no IVA)
        val totalBs = if (note.totalEstimatedBs > 0.001) note.totalEstimatedBs else note.totalEstimatedUsd * rate
        paint.textAlign = Paint.Align.RIGHT
        paint.isFakeBoldText = true
        paint.textSize = if (is80mm) 20f else 15f
        if (useBs) {
            canvas.drawText("TOTAL NOTA: Bs. ${String.format(Locale.US, "%.2f", totalBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
            paint.textSize = if (is80mm) 14f else 11f
            paint.isFakeBoldText = false
            canvas.drawText("Tasa BCV ref.: Bs. ${String.format(Locale.US, "%.2f", rate)}", xRight, y, paint)
        } else {
            canvas.drawText("TOTAL NOTA: \$${String.format(Locale.US, "%.2f", note.totalEstimatedUsd)} USD", xRight, y, paint)
            y += if (is80mm) 22f else 18f
            paint.textSize = if (is80mm) 14f else 11f
            paint.isFakeBoldText = false
            canvas.drawText("Moneda: Dólares (USD)", xRight, y, paint)
        }
        y += if (is80mm) 38f else 30f

        // Signatures area
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = if (is80mm) 14f else 11f
        val sigLineLeft = xLeft + 15f
        val sigLineRight = xCenter - 10f
        val sig2LineLeft = xCenter + 10f
        val sig2LineRight = xRight - 15f

        canvas.drawLine(sigLineLeft, y, sigLineRight, y, paint)
        canvas.drawLine(sig2LineLeft, y, sig2LineRight, y, paint)
        y += if (is80mm) 20f else 16f
        canvas.drawText("Entregado Por", (sigLineLeft + sigLineRight) / 2f, y, paint)
        canvas.drawText("Recibido Conforme", (sig2LineLeft + sig2LineRight) / 2f, y, paint)
        y += if (is80mm) 28f else 22f

        paint.textSize = if (is80mm) 13f else 10f
        canvas.drawText("Nota de entrega • No válido para crédito fiscal.", xCenter, y, paint)

        return Bitmap.createBitmap(bitmap, 0, 0, width, (y + 35).toInt())
    }

    private fun formatMoney(value: Double): String = String.format(Locale.US, "%,.2f", value)

    private fun formatRate(value: Double): String = String.format(Locale.US, "%,.4f", value)

    private fun formatIssueDate(timestamp: Long): String {
        val sdf = SimpleDateFormat("dd-MM-yyyy", Locale.US)
        return sdf.format(Date(timestamp))
    }

    private fun formatIssueTimeSeconds(timestamp: Long): String {
        val sdf = SimpleDateFormat("hh:mm:ss a", Locale.US)
        return sdf.format(Date(timestamp))
            .replace("AM", "am")
            .replace("PM", "pm")
    }

    private fun formatQty(qty: Double): String {
        return String.format(Locale.US, "%,.2f", qty)
    }

    private fun wrapTextLines(text: String, paint: Paint, maxWidth: Float, maxLines: Int = 3): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return listOf("")
        val words = clean.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = ""

        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) {
                    lines.add(current)
                    if (lines.size >= maxLines) {
                        val last = lines.last()
                        lines[lines.lastIndex] = truncateToWidth("$last...", paint, maxWidth)
                        return lines
                    }
                    current = word
                } else {
                    lines.add(truncateToWidth(word, paint, maxWidth))
                    if (lines.size >= maxLines) return lines
                    current = ""
                }
                if (paint.measureText(current) > maxWidth) {
                    current = truncateToWidth(current, paint, maxWidth)
                }
            }
        }
        if (current.isNotEmpty() && lines.size < maxLines) {
            lines.add(current)
        }
        return if (lines.isEmpty()) listOf("") else lines
    }

    private fun truncateToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }

    private fun drawStoreLogoOrMonogram(
        canvas: Canvas,
        prefs: PreferencesManager,
        left: Float,
        top: Float,
        boxWidth: Float,
        boxHeight: Float
    ) {
        var hasLogo = false
        if (prefs.storeLogoPath.isNotBlank()) {
            try {
                val logoFile = File(prefs.storeLogoPath)
                if (logoFile.exists()) {
                    val originalBitmap = android.graphics.BitmapFactory.decodeFile(logoFile.absolutePath)
                    if (originalBitmap != null && originalBitmap.width > 0 && originalBitmap.height > 0) {
                        val scale = minOf(boxWidth / originalBitmap.width.toFloat(), boxHeight / originalBitmap.height.toFloat())
                        val drawW = (originalBitmap.width * scale).toInt().coerceAtLeast(1)
                        val drawH = (originalBitmap.height * scale).toInt().coerceAtLeast(1)
                        val scaled = Bitmap.createScaledBitmap(originalBitmap, drawW, drawH, true)
                        val drawX = left + (boxWidth - drawW) / 2f
                        val drawY = top + (boxHeight - drawH) / 2f
                        canvas.drawBitmap(scaled, drawX, drawY, null)
                        hasLogo = true
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        if (!hasLogo) {
            val bgPaint = Paint().apply {
                color = Color.parseColor("#EBF3FB")
                style = Paint.Style.FILL
                isAntiAlias = true
            }
            val borderPaint = Paint().apply {
                color = Color.parseColor("#2F7AC1")
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                isAntiAlias = true
            }
            val rectRight = left + boxWidth
            val rectBottom = top + boxHeight
            canvas.drawRoundRect(left, top, rectRight, rectBottom, 12f, 12f, bgPaint)
            canvas.drawRoundRect(left, top, rectRight, rectBottom, 12f, 12f, borderPaint)

            val storeLabel = prefs.storeName.trim().ifBlank { "MC" }
            val initials = storeLabel.split(Regex("\\s+"))
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercaseChar().toString() }
                .ifBlank { "MC" }

            val p = Paint().apply {
                isAntiAlias = true
                color = Color.parseColor("#1D5B99")
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = 42f
            }
            canvas.drawText(initials, left + boxWidth / 2f, top + boxHeight / 2f + 10f, p)

            p.textSize = 13f
            p.color = Color.parseColor("#475569")
            p.typeface = Typeface.DEFAULT
            canvas.drawText(truncateToWidth(storeLabel, p, boxWidth - 20f), left + boxWidth / 2f, top + boxHeight / 2f + 36f, p)
        }
    }

    private fun drawCorporateHeader(
        canvas: Canvas,
        prefs: PreferencesManager,
        padX: Float,
        rightEdge: Float,
        topY: Float,
        docTitle: String,
        docNumber: String,
        controlNumber: String?,
        controlIsRed: Boolean,
        issueTimestamp: Long,
        dueTimestamp: Long,
        operationCode: String,
        cashierName: String = ""
    ): Float {
        val textPaint = Paint().apply {
            isAntiAlias = true
            color = Color.parseColor("#111827")
        }

        // Left: registered company logo
        val logoBoxW = 240f
        val logoBoxH = 128f
        drawStoreLogoOrMonogram(canvas, prefs, padX, topY, logoBoxW, logoBoxH)

        // Center: registered company info
        val centerX = padX + logoBoxW + 28f
        val centerMaxW = 468f
        var cy = topY + 22f

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 23f
        textPaint.color = Color.parseColor("#111827")
        val nameLines = wrapTextLines(prefs.storeName.ifBlank { "MI COMERCIO" }, textPaint, centerMaxW, maxLines = 2)
        for (line in nameLines) {
            canvas.drawText(line, centerX, cy, textPaint)
            cy += 27f
        }

        textPaint.textSize = 18f
        canvas.drawText(prefs.storeRif.ifBlank { "J-00000000-0" }, centerX, cy, textPaint)
        cy += 24f

        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = 15.5f
        textPaint.color = Color.parseColor("#1F2937")
        val addrText = "Domicilio Fiscal: ${prefs.storeAddress.ifBlank { "No registrado" }}"
        val addrLines = wrapTextLines(addrText, textPaint, centerMaxW, maxLines = 2)
        for (line in addrLines) {
            canvas.drawText(line, centerX, cy, textPaint)
            cy += 21f
        }
        if (prefs.storePhone.isNotBlank()) {
            canvas.drawText("Telf: ${prefs.storePhone}", centerX, cy, textPaint)
            cy += 21f
        }
        val opLine = buildString {
            append("Cod. Operación: ${operationCode.ifBlank { "01" }}")
            if (cashierName.isNotBlank()) {
                append(" • Cajero: ${cashierName.take(18)}")
            }
        }
        canvas.drawText(truncateToWidth(opLine, textPaint, centerMaxW), centerX, cy, textPaint)
        cy += 10f

        // Right: document metadata
        val metaX = 824f
        var ry = topY + 22f

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 22f
        textPaint.color = Color.parseColor("#111827")
        canvas.drawText(docTitle, metaX, ry, textPaint)
        ry += 24f

        fun drawMetaPair(label: String, value: String, valueBold: Boolean = false, valueColor: Int = Color.parseColor("#111827"), fontSize: Float = 15.5f) {
            textPaint.textSize = fontSize
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textPaint.color = Color.parseColor("#111827")
            val labelText = "$label "
            canvas.drawText(labelText, metaX, ry, textPaint)
            val labelW = textPaint.measureText(labelText)
            textPaint.typeface = if (valueBold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            textPaint.color = valueColor
            canvas.drawText(truncateToWidth(value, textPaint, (rightEdge - metaX) - labelW), metaX + labelW, ry, textPaint)
            ry += 21f
        }

        drawMetaPair("N° de Documento:", docNumber, valueBold = true)
        drawMetaPair("Fecha de Emisión:", formatIssueDate(issueTimestamp))
        drawMetaPair("Hora de Emisión:", formatIssueTimeSeconds(issueTimestamp))
        drawMetaPair("Fecha de Vencimiento:", formatIssueDate(dueTimestamp))
        if (!controlNumber.isNullOrBlank()) {
            drawMetaPair(
                "N° de Control:",
                controlNumber,
                valueBold = true,
                valueColor = if (controlIsRed) Color.parseColor("#DC2626") else Color.parseColor("#334155"),
                fontSize = if (controlIsRed) 17f else 15f
            )
        }
        drawMetaPair("Fecha de Asignación:", formatIssueDate(issueTimestamp))

        return maxOf(topY + logoBoxH, cy, ry) + 18f
    }

    private fun drawReceptorBox(
        canvas: Canvas,
        padX: Float,
        rightEdge: Float,
        topY: Float,
        customerName: String,
        customerDocument: String,
        customerAddress: String,
        customerEmail: String,
        customerPhone: String,
        paymentCondition: String,
        conditionLabel: String = "Condición de Pago:"
    ): Float {
        val leftColX = padX + 14f
        val rightColX = 635f
        val leftValMaxW = (rightColX - 24f) - leftColX
        val rightValMaxW = (rightEdge - 14f) - rightColX

        val paint = Paint().apply {
            isAntiAlias = true
            textSize = 15f
        }
        val addrPrefix = "Dirección: "
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        val addrPrefixW = paint.measureText(addrPrefix)
        paint.typeface = Typeface.DEFAULT
        val addrLines = wrapTextLines(customerAddress.ifBlank { "No especificada" }, paint, leftValMaxW - addrPrefixW, maxLines = 2)
        val boxHeight = 112f + ((addrLines.size - 1).coerceAtLeast(0) * 20f)

        val borderPaint = Paint().apply {
            color = Color.parseColor("#334155")
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            isAntiAlias = true
        }
        canvas.drawRect(padX, topY, rightEdge, topY + boxHeight, borderPaint)

        // Header line inside box matching PDF "Datos de Receptor:"
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 15.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.color = Color.parseColor("#111827")
        val titleText = "Datos de Receptor:"
        canvas.drawText(titleText, leftColX, topY + 23f, paint)
        val titleW = paint.measureText(titleText)
        canvas.drawLine(leftColX, topY + 26f, leftColX + titleW, topY + 26f, Paint().apply {
            color = Color.parseColor("#111827")
            strokeWidth = 1.5f
        })

        // Left column
        var ly = topY + 50f
        paint.textSize = 15f
        fun drawField(x: Float, y: Float, maxW: Float, label: String, value: String) {
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.color = Color.parseColor("#111827")
            val lbl = "$label "
            canvas.drawText(lbl, x, y, paint)
            val lw = paint.measureText(lbl)
            paint.typeface = Typeface.DEFAULT
            paint.color = Color.parseColor("#1F2937")
            canvas.drawText(truncateToWidth(value, paint, (maxW - lw).coerceAtLeast(40f)), x + lw, y, paint)
        }

        drawField(leftColX, ly, leftValMaxW, "Razón Social:", customerName.ifBlank { "Consumidor Final" })
        ly += 22f

        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.color = Color.parseColor("#111827")
        canvas.drawText(addrPrefix, leftColX, ly, paint)
        paint.typeface = Typeface.DEFAULT
        paint.color = Color.parseColor("#1F2937")
        for ((idx, line) in addrLines.withIndex()) {
            canvas.drawText(line, leftColX + addrPrefixW, ly + (idx * 20f), paint)
        }
        ly += 22f + ((addrLines.size - 1).coerceAtLeast(0) * 20f)
        drawField(leftColX, ly, leftValMaxW, conditionLabel, paymentCondition)

        // Right column
        var ry = topY + 50f
        drawField(rightColX, ry, rightValMaxW, "RIF:", customerDocument.ifBlank { "V-00000000" })
        ry += 22f
        drawField(rightColX, ry, rightValMaxW, "Correo:", customerEmail.ifBlank { "—" })
        ry += 22f
        drawField(rightColX, ry, rightValMaxW, "Teléfono:", customerPhone.ifBlank { "—" })

        return topY + boxHeight + 18f
    }

    private fun drawDualTotalsBlock(
        canvas: Canvas,
        startX: Float,
        endX: Float,
        topY: Float,
        blueColor: Int,
        subtotalUsd: Double,
        discountUsd: Double,
        exemptUsd: Double,
        baseTaxableUsd: Double,
        ivaUsd: Double,
        igtfUsd: Double,
        igtfBs: Double,
        totalUsd: Double,
        totalBs: Double,
        rate: Double,
        divisasDiscountUsd: Double = 0.0,
        divisasDiscountPct: Double = 0.0
    ): Float {
        val gap = 18f
        val halfW = (endX - startX - gap) / 2f
        val usdX = startX
        val bsX = startX + halfW + gap

        val subtotalBs = subtotalUsd * rate
        val discountBs = discountUsd * rate
        val subMinusDiscUsd = (subtotalUsd - discountUsd).coerceAtLeast(0.0)
        val subMinusDiscBs = (subtotalBs - discountBs).coerceAtLeast(0.0)
        val exemptBs = exemptUsd * rate
        val baseTaxableBs = baseTaxableUsd * rate
        val ivaBs = ivaUsd * rate

        data class TotalRow(val label: String, val usdVal: String, val bsVal: String, val bold: Boolean = false)

        val rows = mutableListOf(
            TotalRow("Subtotal:", formatMoney(subtotalUsd), formatMoney(subtotalBs)),
            TotalRow("Descuento:", formatMoney(discountUsd), formatMoney(discountBs)),
            TotalRow("Subtotal - Descuento:", formatMoney(subMinusDiscUsd), formatMoney(subMinusDiscBs)),
            TotalRow("Exento:", formatMoney(exemptUsd), formatMoney(exemptBs)),
            TotalRow("Base Imponible (G):", formatMoney(baseTaxableUsd), formatMoney(baseTaxableBs)),
            TotalRow("Alícuota I.V.A. (16.00%):", formatMoney(ivaUsd), formatMoney(ivaBs))
        )
        if (divisasDiscountUsd > 0.001) {
            rows.add(TotalRow(
                "Descuento divisas (${String.format("%.0f", divisasDiscountPct)}%):",
                "-" + formatMoney(divisasDiscountUsd),
                "-" + formatMoney(divisasDiscountUsd * rate)
            ))
        }
        if (igtfUsd > 0.001 || igtfBs > 0.001) {
            rows.add(TotalRow("IGTF (3.00% impuesto):", formatMoney(igtfUsd), formatMoney(igtfBs)))
        }
        rows.add(TotalRow("Total:", formatMoney(totalUsd), formatMoney(totalBs)))

        val rowH = 26f
        val totalBarH = 38f
        val bodyH = rows.size * rowH + 10f

        val bgPaint = Paint().apply {
            color = Color.parseColor("#F8FAFC")
            style = Paint.Style.FILL
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 1f
        }
        canvas.drawRect(usdX, topY, usdX + halfW, topY + bodyH, bgPaint)
        canvas.drawRect(bsX, topY, bsX + halfW, topY + bodyH, bgPaint)

        val paint = Paint().apply {
            isAntiAlias = true
            textSize = 14.5f
        }

        var y = topY + 21f
        for (row in rows) {
            // USD column
            paint.textAlign = Paint.Align.LEFT
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.color = Color.parseColor("#111827")
            canvas.drawText(row.label, usdX + 10f, y, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText("USD", usdX + halfW - 96f, y, paint)
            canvas.drawText(row.usdVal, usdX + halfW - 10f, y, paint)

            // Bs column
            paint.textAlign = Paint.Align.LEFT
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(row.label, bsX + 10f, y, paint)

            paint.typeface = Typeface.DEFAULT
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Bs.", bsX + halfW - 108f, y, paint)
            canvas.drawText(row.bsVal, bsX + halfW - 10f, y, paint)

            y += rowH
        }

        canvas.drawLine(usdX, topY + bodyH, usdX + halfW, topY + bodyH, linePaint)
        canvas.drawLine(bsX, topY + bodyH, bsX + halfW, topY + bodyH, linePaint)

        // Highlighted blue "Total a Pagar:" bar
        val barTop = topY + bodyH + 6f
        val barPaint = Paint().apply {
            color = blueColor
            style = Paint.Style.FILL
        }
        canvas.drawRect(usdX, barTop, usdX + halfW, barTop + totalBarH, barPaint)
        canvas.drawRect(bsX, barTop, bsX + halfW, barTop + totalBarH, barPaint)

        paint.color = Color.WHITE
        paint.textSize = 15.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("Total a Pagar:", usdX + 10f, barTop + 25f, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("USD", usdX + halfW - 96f, barTop + 25f, paint)
        canvas.drawText(formatMoney(totalUsd), usdX + halfW - 10f, barTop + 25f, paint)

        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("Total a Pagar:", bsX + 10f, barTop + 25f, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Bs.", bsX + halfW - 108f, barTop + 25f, paint)
        canvas.drawText(formatMoney(totalBs), bsX + halfW - 10f, barTop + 25f, paint)

        return barTop + totalBarH
    }

    private fun drawBcvLegalFooter(
        canvas: Canvas,
        prefs: PreferencesManager,
        padX: Float,
        rightEdge: Float,
        topY: Float,
        rate: Double,
        issueTimestamp: Long,
        headlineNotice: String,
        extraLegalText: String
    ): Float {
        val paint = Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.LEFT
        }
        var y = topY + 20f

        paint.textSize = 14.5f
        paint.color = Color.parseColor("#111827")
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("Tasa de Cambio B.C.V. a la fecha de Emisión Bs. ${formatRate(rate)}", padX, y, paint)
        y += 24f

        paint.textSize = 12.8f
        paint.color = Color.parseColor("#334155")
        val maxW = rightEdge - padX
        val legalLines = wrapTextLines(extraLegalText, paint, maxW, maxLines = 4)
        for (line in legalLines) {
            canvas.drawText(line, padX, y, paint)
            y += 18f
        }

        y += 8f
        canvas.drawLine(padX, y, rightEdge, y, Paint().apply {
            color = Color.parseColor("#111827")
            strokeWidth = 1.6f
        })
        y += 20f

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 12.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.color = Color.parseColor("#111827")
        canvas.drawText(headlineNotice, (padX + rightEdge) / 2f, y, paint)
        y += 18f

        paint.textSize = 11.8f
        paint.typeface = Typeface.DEFAULT
        paint.color = Color.parseColor("#475569")
        val companyFooter = buildString {
            append(prefs.storeName.ifBlank { "MI COMERCIO" })
            append(" • RIF: ")
            append(prefs.storeRif.ifBlank { "J-00000000-0" })
            if (prefs.storeAddress.isNotBlank()) {
                append(" • ")
                append(prefs.storeAddress)
            }
            if (prefs.storePhone.isNotBlank()) {
                append(" • Telf: ")
                append(prefs.storePhone)
            }
            append(" • Generado el ")
            append(formatIssueDate(issueTimestamp))
            append(" ")
            append(formatIssueTimeSeconds(issueTimestamp))
        }
        val footerLines = wrapTextLines(companyFooter, paint, maxW, maxLines = 2)
        for (line in footerLines) {
            canvas.drawText(line, (padX + rightEdge) / 2f, y, paint)
            y += 16f
        }

        return y + 18f
    }

    /**
     * Genera un comprobante estructurado de Nota de Entrega con el formato PDF corporativo
     * usando el logo y datos fiscales registrados de la empresa.
     * - Sin desglose de IVA (solo precio unitario y total)
     * - Fecha de emisión, vencimiento y hora en hh:mm:ss a
     */
    fun generateWhatsAppDeliveryNoteBitmap(
        context: Context,
        prefs: PreferencesManager,
        note: DeliveryNote,
        items: List<DeliveryNoteItem>,
        customerPhone: String = "",
        customerAddress: String = "",
        customerEmail: String = ""
    ): Bitmap {
        val width = 1200
        val padX = 44f
        val rightEdge = width - padX
        val blueColor = Color.parseColor("#2F7AC1")
        val rate = if (note.rateBcv > 0.001) note.rateBcv else 1.0

        val descPaintMeasure = Paint().apply { isAntiAlias = true; textSize = 14.5f }
        val estimatedItemRowsH = items.sumOf {
            val lines = wrapTextLines(it.productName, descPaintMeasure, 370f, maxLines = 2)
            (maxOf(1, lines.size) * 20 + 20)
        }
        val estimatedHeight = (1000 + estimatedItemRowsH).coerceAtLeast(980)

        val bitmap = Bitmap.createBitmap(width, estimatedHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val noteCode = note.noteNumber.ifBlank { String.format(Locale.US, "NE-%06d", note.id) }
        var y = drawCorporateHeader(
            canvas = canvas,
            prefs = prefs,
            padX = padX,
            rightEdge = rightEdge,
            topY = 38f,
            docTitle = "NOTA DE ENTREGA",
            docNumber = noteCode,
            controlNumber = "No Fiscal",
            controlIsRed = true,
            issueTimestamp = note.timestamp,
            dueTimestamp = note.timestamp,
            operationCode = note.cashRegisterNumber.ifBlank { prefs.cashRegisterNumber.ifBlank { "01" } },
            cashierName = note.cashierName
        )

        val conditionText = buildString {
            append(note.status.ifBlank { "ENTREGADO" })
            if (note.recipientName.isNotBlank()) append(" • Recibe: ${note.recipientName.take(24)}")
        }
        y = drawReceptorBox(
            canvas = canvas,
            padX = padX,
            rightEdge = rightEdge,
            topY = y,
            customerName = note.customerName.ifBlank { "Cliente General" },
            customerDocument = note.customerDocument.ifBlank { "V-00000000" },
            customerAddress = customerAddress,
            customerEmail = customerEmail,
            customerPhone = customerPhone,
            paymentCondition = conditionText,
            conditionLabel = "Estado / Entrega:"
        )

        // Table Header (No IVA column)
        val tableHeaderH = 48f
        canvas.drawRect(padX, y, rightEdge, y + tableHeaderH, Paint().apply {
            color = blueColor
            style = Paint.Style.FILL
        })

        val paint = Paint().apply {
            isAntiAlias = true
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val colCodeX = padX + 10f
        val colDescX = 148f
        val colQtyCenter = 595f
        val colUnitRight = 835f
        val colTotalRight = rightEdge - 12f

        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("Código", colCodeX, y + 30f, paint)
        canvas.drawText("Descripción", colDescX, y + 30f, paint)
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("Cant.", colQtyCenter, y + 30f, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Precio Unitario", colUnitRight, y + 30f, paint)
        canvas.drawText("Total Item", colTotalRight, y + 30f, paint)

        y += tableHeaderH + 4f

        val rowDivider = Paint().apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 1f
        }
        val zebraPaint = Paint().apply {
            color = Color.parseColor("#F8FAFC")
            style = Paint.Style.FILL
        }

        val useBs = note.displayCurrency.equals("BS", ignoreCase = true)
        for ((idx, item) in items.withIndex()) {
            paint.textSize = 14.5f
            paint.typeface = Typeface.DEFAULT
            val descLines = wrapTextLines(item.productName, paint, 390f, maxLines = 2)
            val rowH = maxOf(38f, descLines.size * 20f + 16f)
            if (idx % 2 == 1) {
                canvas.drawRect(padX, y, rightEdge, y + rowH, zebraPaint)
            }

            paint.color = Color.parseColor("#111827")
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(if (item.productId > 0) item.productId.toString() else (idx + 1).toString(), colCodeX, y + 25f, paint)
            for ((li, line) in descLines.withIndex()) {
                canvas.drawText(line, colDescX, y + 25f + (li * 20f), paint)
            }

            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(formatQty(item.quantity), colQtyCenter, y + 25f, paint)

            val unitUsd = item.priceUsd
            val lineUsd = unitUsd * item.quantity
            paint.textAlign = Paint.Align.RIGHT
            if (useBs) {
                canvas.drawText("Bs. ${formatMoney(unitUsd * rate)}", colUnitRight, y + 25f, paint)
                canvas.drawText("Bs. ${formatMoney(lineUsd * rate)}", colTotalRight, y + 25f, paint)
            } else {
                canvas.drawText("USD ${formatMoney(unitUsd)}", colUnitRight, y + 25f, paint)
                canvas.drawText("USD ${formatMoney(lineUsd)}", colTotalRight, y + 25f, paint)
            }

            y += rowH
            canvas.drawLine(padX, y, rightEdge, y, rowDivider)
        }

        val totalUsd = note.totalEstimatedUsd
        val totalBs = if (note.totalEstimatedBs > 0.001) note.totalEstimatedBs else totalUsd * rate

        val bottomStartY = y + 34f

        // Left block: observation & signatures
        var ly = bottomStartY
        val leftBlockEnd = 442f
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 15f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.color = Color.parseColor("#111827")
        canvas.drawText("Observaciones / Despacho:", padX, ly, paint)
        canvas.drawLine(padX, ly + 8f, leftBlockEnd, ly + 8f, Paint().apply {
            color = blueColor
            strokeWidth = 2.5f
        })
        ly += 28f

        paint.typeface = Typeface.DEFAULT
        paint.textSize = 14f
        paint.color = Color.parseColor("#1F2937")
        val obsText = note.reasonOrObservation.ifBlank { "Despacho de mercancía sin factura fiscal." }
        for (line in wrapTextLines(obsText, paint, leftBlockEnd - padX, maxLines = 3)) {
            canvas.drawText(line, padX, ly, paint)
            ly += 20f
        }
        ly += 42f
        val sigLine = Paint().apply { color = Color.parseColor("#64748B"); strokeWidth = 1.4f }
        canvas.drawLine(padX + 4f, ly, padX + 180f, ly, sigLine)
        canvas.drawLine(padX + 206f, ly, leftBlockEnd - 4f, ly, sigLine)
        ly += 17f
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 12.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Entregado Por", padX + 92f, ly, paint)
        canvas.drawText("Recibido Conforme", (padX + 206f + leftBlockEnd - 4f) / 2f, ly, paint)

        // Right block: dual USD / Bs totals (without IVA breakdown)
        val totalsStartX = 468f
        val gap = 18f
        val halfW = (rightEdge - totalsStartX - gap) / 2f
        val usdX = totalsStartX
        val bsX = totalsStartX + halfW + gap
        val barPaint = Paint().apply { color = blueColor; style = Paint.Style.FILL }
        canvas.drawRect(usdX, bottomStartY + 12f, usdX + halfW, bottomStartY + 54f, barPaint)
        canvas.drawRect(bsX, bottomStartY + 12f, bsX + halfW, bottomStartY + 54f, barPaint)

        paint.color = Color.WHITE
        paint.textSize = 15.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("Total Estimado:", usdX + 10f, bottomStartY + 39f, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("USD ${formatMoney(totalUsd)}", usdX + halfW - 10f, bottomStartY + 39f, paint)

        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("Total Estimado:", bsX + 10f, bottomStartY + 39f, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Bs. ${formatMoney(totalBs)}", bsX + halfW - 10f, bottomStartY + 39f, paint)

        val endTotalsY = bottomStartY + 66f
        val footerTopY = maxOf(ly + 16f, endTotalsY + 18f)
        val finalY = drawBcvLegalFooter(
            canvas = canvas,
            prefs = prefs,
            padX = padX,
            rightEdge = rightEdge,
            topY = footerTopY,
            rate = rate,
            issueTimestamp = note.timestamp,
            headlineNotice = "NOTA DE ENTREGA • NO VÁLIDO PARA CRÉDITO FISCAL",
            extraLegalText = "Documento de control de inventario y despacho. Los montos se expresan en Bolívares con su equivalente en Dólares Americanos según la tasa de cambio B.C.V. vigente a la fecha de emisión."
        )

        return Bitmap.createBitmap(bitmap, 0, 0, width, finalY.toInt().coerceIn(500, estimatedHeight))
    }

    fun saveDeliveryNoteBitmapToFile(context: Context, bitmap: Bitmap, noteId: Int): File? {
        return try {
            val file = File(context.cacheDir, "nota_entrega_$noteId.png")
            val out = FileOutputStream(file)
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.flush()
            out.close()
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Genera un ticket en formato de imagen cuadrada perfectamente estructurada para enviar por WhatsApp:
     * - Encabezado destacado: "DOCUMENTO NO VÁLIDO COMO FACTURA FISCAL"
     * - Información de la empresa (Nombre, RIF, Teléfono, Dirección)
     * - Logo de la empresa en la esquina paralela si fue cargado por el usuario
     * - Tabla organizada: Producto | Cant. | P. Unit (Sin IVA) | Total Bs.
     * - Resumen de Totales: Subtotal sin IVA, Descuento, Base Imponible, IVA (16%), Total a pagar con IVA.
     */
    fun generateWhatsAppSquareTicketBitmap(
        context: Context,
        prefs: PreferencesManager,
        sale: Sale,
        items: List<SaleItem>,
        customerPhone: String = "",
        customerAddress: String = ""
    ): Bitmap {
        val width = 1200
        val padX = 44f
        val rightEdge = width - padX
        val blueColor = Color.parseColor("#2F7AC1")
        val rate = if (sale.rateBcv > 0.001) sale.rateBcv else 1.0

        val descPaintMeasure = Paint().apply { isAntiAlias = true; textSize = 14f }
        val estimatedItemRowsH = items.sumOf {
            val lines = wrapTextLines(it.productName, descPaintMeasure, 248f, maxLines = 2)
            (maxOf(1, lines.size) * 19 + 20)
        }
        val estimatedPaymentEntries = listOf(
            sale.paymentCashUsd > 0.001,
            sale.paymentMobileBs > 0.001,
            sale.paymentCardBs > 0.001,
            sale.paymentCasheaUsd > 0.001,
            sale.paymentCreditUsd > 0.001
        ).count { it }.coerceAtLeast(1)
        val estimatedHeight = (1080 + estimatedItemRowsH + (estimatedPaymentEntries * 74)).coerceAtLeast(1060)

        val bitmap = Bitmap.createBitmap(width, estimatedHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val isFiscal = sale.fiscalDocNumber.isNotBlank() || prefs.isImprentaDigitalEnabled || prefs.isFiscalPrinter
        val docNumber = if (sale.fiscalDocNumber.isNotBlank()) {
            sale.fiscalDocNumber
        } else {
            String.format(Locale.US, "%08d", sale.id)
        }
        val controlNumber = if (sale.fiscalControlNumber.isNotBlank()) {
            sale.fiscalControlNumber
        } else if (sale.fiscalDocNumber.isNotBlank()) {
            if (sale.fiscalDocNumber.contains("-")) sale.fiscalDocNumber else "00-${sale.fiscalDocNumber.padStart(8, '0')}"
        } else {
            "No Fiscal"
        }
        val dueTimestamp = if (sale.creditDueDate > 0L) sale.creditDueDate else sale.timestamp

        var y = drawCorporateHeader(
            canvas = canvas,
            prefs = prefs,
            padX = padX,
            rightEdge = rightEdge,
            topY = 38f,
            docTitle = "FACTURA",
            docNumber = docNumber,
            controlNumber = controlNumber,
            controlIsRed = sale.fiscalControlNumber.isBlank() && sale.fiscalDocNumber.isBlank(),
            issueTimestamp = sale.timestamp,
            dueTimestamp = dueTimestamp,
            operationCode = sale.cashRegisterNumber.ifBlank { prefs.cashRegisterNumber.ifBlank { "01" } },
            cashierName = sale.cashierName
        )

        val paymentCondition = if (sale.paymentCreditUsd > 0.001) {
            if (sale.isCreditPaid) "Crédito (Pagado)" else "Crédito"
        } else {
            "Inmediato"
        }

        y = drawReceptorBox(
            canvas = canvas,
            padX = padX,
            rightEdge = rightEdge,
            topY = y,
            customerName = sale.customerName.ifBlank { "Consumidor Final" },
            customerDocument = sale.customerDocument.ifBlank { "V-00000000" },
            customerAddress = customerAddress,
            customerEmail = sale.customerEmail,
            customerPhone = customerPhone,
            paymentCondition = paymentCondition
        )

        // Corporate Blue 9-column Table Header matching PDF
        val tableHeaderH = 54f
        canvas.drawRect(padX, y, rightEdge, y + tableHeaderH, Paint().apply {
            color = blueColor
            style = Paint.Style.FILL
        })

        val paint = Paint().apply {
            isAntiAlias = true
            color = Color.WHITE
            textSize = 14.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val colCodeX = padX + 10f
        val colDescX = 128f
        val colQtyCenter = 420f
        val colUnitRight = 574f
        val colRecargoRight = 670f
        val colSubRight = 798f
        val colDiscRight = 910f
        val colIvaCenter = 955f
        val colTotalRight = rightEdge - 10f

        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("Código", colCodeX, y + 32f, paint)
        canvas.drawText("Descripción", colDescX, y + 32f, paint)
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("Cant.", colQtyCenter, y + 32f, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Precio", colUnitRight, y + 23f, paint)
        canvas.drawText("Unitario", colUnitRight, y + 42f, paint)
        canvas.drawText("Recargo", colRecargoRight, y + 32f, paint)
        canvas.drawText("SubTotal", colSubRight, y + 23f, paint)
        canvas.drawText("Item", colSubRight, y + 42f, paint)
        canvas.drawText("Descuento", colDiscRight, y + 32f, paint)
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("Alícuota", colIvaCenter, y + 23f, paint)
        canvas.drawText("IVA", colIvaCenter, y + 42f, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Total", colTotalRight, y + 23f, paint)
        canvas.drawText("Item", colTotalRight, y + 42f, paint)

        y += tableHeaderH + 4f

        val rowDivider = Paint().apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 1f
        }
        val zebraPaint = Paint().apply {
            color = Color.parseColor("#F8FAFC")
            style = Paint.Style.FILL
        }

        // Compute gross pre-IVA amounts for accurate discount proration
        val itemSubtotalsNoTaxUsd = items.map { item ->
            val unitNoTax = if (!item.isTaxExempt) item.priceUsd / 1.16 else item.priceUsd
            unitNoTax * item.quantity
        }
        val grossSubtotalNoTaxUsd = itemSubtotalsNoTaxUsd.sum()
        val effectiveDiscountUsd = sale.discountUsd.coerceAtLeast(0.0)

        for ((idx, item) in items.withIndex()) {
            val unitNoTaxUsd = if (!item.isTaxExempt) item.priceUsd / 1.16 else item.priceUsd
            val unitNoTaxBs = unitNoTaxUsd * rate
            val subtotalItemUsd = itemSubtotalsNoTaxUsd[idx]
            val subtotalItemBs = subtotalItemUsd * rate
            val itemDiscUsd = if (grossSubtotalNoTaxUsd > 0.0001 && effectiveDiscountUsd > 0.0001) {
                effectiveDiscountUsd * (subtotalItemUsd / grossSubtotalNoTaxUsd)
            } else 0.0
            val itemDiscBs = itemDiscUsd * rate
            val totalItemBs = (subtotalItemBs - itemDiscBs).coerceAtLeast(0.0)

            paint.textSize = 13.8f
            paint.typeface = Typeface.DEFAULT
            val descLines = wrapTextLines(item.productName, paint, 250f, maxLines = 2)
            val rowH = maxOf(38f, descLines.size * 19f + 16f)

            if (idx % 2 == 1) {
                canvas.drawRect(padX, y, rightEdge, y + rowH, zebraPaint)
            }

            paint.color = Color.parseColor("#111827")
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(if (item.productId > 0) item.productId.toString() else (idx + 1).toString(), colCodeX, y + 24f, paint)
            for ((li, line) in descLines.withIndex()) {
                canvas.drawText(line, colDescX, y + 24f + (li * 19f), paint)
            }

            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(formatQty(item.quantity), colQtyCenter, y + 24f, paint)

            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Bs. ${formatMoney(unitNoTaxBs)}", colUnitRight, y + 24f, paint)
            canvas.drawText("Bs. 0.00", colRecargoRight, y + 24f, paint)
            canvas.drawText("Bs. ${formatMoney(subtotalItemBs)}", colSubRight, y + 24f, paint)
            canvas.drawText("Bs. ${formatMoney(itemDiscBs)}", colDiscRight, y + 24f, paint)

            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(if (item.isTaxExempt) "(E)" else "(G)", colIvaCenter, y + 24f, paint)

            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Bs. ${formatMoney(totalItemBs)}", colTotalRight, y + 24f, paint)

            y += rowH
            canvas.drawLine(padX, y, rightEdge, y, rowDivider)
        }

        val bottomStartY = y + 34f

        // Left: Formas de Pago breakdown
        var ly = bottomStartY
        val leftBlockEnd = 436f

        data class PaymentLine(val description: String, val amount: Double, val currency: String)
        val paymentLines = mutableListOf<PaymentLine>()
        if (sale.paymentCashUsd > 0.001) {
            paymentLines.add(PaymentLine("Efectivo Divisa", sale.paymentCashUsd, "USD"))
        }
        if (sale.paymentMobileBs > 0.001) {
            paymentLines.add(PaymentLine("Pago Movil", sale.paymentMobileBs, "VES"))
        }
        if (sale.paymentCardBs > 0.001) {
            paymentLines.add(PaymentLine("Tarjeta de Credito / Debito", sale.paymentCardBs, "VES"))
        }
        if (sale.paymentCasheaUsd > 0.001) {
            paymentLines.add(PaymentLine("Cashea", sale.paymentCasheaUsd, "USD"))
        }
        if (sale.paymentCreditUsd > 0.001) {
            val creditLabel = if (sale.isCreditPaid) "Crédito (Pagado)" else "Crédito"
            paymentLines.add(PaymentLine(creditLabel, sale.paymentCreditUsd, "USD"))
        }
        val totalBs = if (sale.totalBs > 0.001) sale.totalBs else sale.totalUsd * rate
        if (paymentLines.isEmpty()) {
            paymentLines.add(PaymentLine("Contado", totalBs, "VES"))
        }

        // Push payment header down slightly to align with bottom area like the PDF
        ly += 8f
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 15.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.color = Color.parseColor("#111827")
        canvas.drawText("Formas de Pago:", padX, ly, paint)
        canvas.drawLine(padX, ly + 8f, leftBlockEnd, ly + 8f, Paint().apply {
            color = blueColor
            strokeWidth = 2.5f
        })
        ly += 29f

        for ((pIdx, pLine) in paymentLines.withIndex()) {
            paint.textSize = 14f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.color = Color.parseColor("#111827")
            canvas.drawText("Descripción:", padX, ly, paint)
            val dW = paint.measureText("Descripción: ")
            paint.typeface = Typeface.DEFAULT
            canvas.drawText(truncateToWidth(pLine.description, paint, leftBlockEnd - padX - dW), padX + dW, ly, paint)
            ly += 19f

            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("Monto:", padX, ly, paint)
            val mW = paint.measureText("Monto: ")
            paint.typeface = Typeface.DEFAULT
            canvas.drawText(formatMoney(pLine.amount), padX + mW, ly, paint)
            ly += 19f

            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("Moneda:", padX, ly, paint)
            val cW = paint.measureText("Moneda: ")
            paint.typeface = Typeface.DEFAULT
            canvas.drawText(pLine.currency, padX + cW, ly, paint)
            ly += 24f

            if (pIdx < paymentLines.lastIndex) {
                canvas.drawLine(padX, ly - 10f, leftBlockEnd, ly - 10f, rowDivider)
            }
        }

        if (sale.divisasDiscountUsd > 0.001) {
            paint.textSize = 13f
            paint.color = Color.parseColor("#047857")
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("Descuento pago divisas (${String.format("%.0f", sale.divisasDiscountPct)}%): -USD ${formatMoney(sale.divisasDiscountUsd)} (Bs. ${formatMoney(sale.divisasDiscountUsd * sale.rateBcv)})", padX, ly, paint)
            ly += 19f
        }
        if (sale.igtfUsd > 0.001 || sale.igtfBs > 0.001) {
            paint.textSize = 13f
            paint.color = Color.parseColor("#334155")
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("IGTF (3% Divisas): USD ${formatMoney(sale.igtfUsd)} (Bs. ${formatMoney(sale.igtfBs)})", padX, ly, paint)
            ly += 19f
        }
        if (sale.retencionIvaUsd > 0.001) {
            paint.textSize = 13f
            paint.color = Color.parseColor("#334155")
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("Ret. IVA (${formatMoney(sale.retencionIvaPercentage)}%): USD ${formatMoney(sale.retencionIvaUsd)}", padX, ly, paint)
            ly += 18f
        }
        if (sale.retencionIslrUsd > 0.001) {
            paint.textSize = 13f
            paint.color = Color.parseColor("#334155")
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("Ret. ISLR (${formatMoney(sale.retencionIslrPercentage)}%): USD ${formatMoney(sale.retencionIslrUsd)}", padX, ly, paint)
            ly += 18f
        }

        // Right: dual USD + Bs totals table
        val baseTaxableUsd = if (sale.baseTaxableUsd > 0.0001 || sale.baseExemptUsd > 0.0001) {
            sale.baseTaxableUsd
        } else {
            items.filter { !it.isTaxExempt }.sumOf { (it.priceUsd / 1.16) * it.quantity }
        }
        val baseExemptUsd = if (sale.baseTaxableUsd > 0.0001 || sale.baseExemptUsd > 0.0001) {
            sale.baseExemptUsd
        } else {
            items.filter { it.isTaxExempt }.sumOf { it.priceUsd * it.quantity }
        }
        val subtotalPreDiscountUsd = baseTaxableUsd + baseExemptUsd + effectiveDiscountUsd
        val ivaUsd = if (sale.ivaUsd > 0.0001) sale.ivaUsd else baseTaxableUsd * 0.16

        val endTotalsY = drawDualTotalsBlock(
            canvas = canvas,
            startX = 460f,
            endX = rightEdge,
            topY = bottomStartY,
            blueColor = blueColor,
            subtotalUsd = subtotalPreDiscountUsd,
            discountUsd = effectiveDiscountUsd,
            exemptUsd = baseExemptUsd,
            baseTaxableUsd = baseTaxableUsd,
            ivaUsd = ivaUsd,
            igtfUsd = sale.igtfUsd,
            igtfBs = sale.igtfBs,
            totalUsd = sale.totalUsd,
            totalBs = totalBs,
            rate = rate,
            divisasDiscountUsd = sale.divisasDiscountUsd,
            divisasDiscountPct = sale.divisasDiscountPct
        )

        val footerTopY = maxOf(ly + 10f, endTotalsY + 14f)
        val headline = if (isFiscal) {
            "DOCUMENTO EMITIDO SEGÚN INFORMACIÓN FISCAL REGISTRADA"
        } else {
            "COMPROBANTE DE VENTA • DOCUMENTO NO VÁLIDO COMO FACTURA FISCAL"
        }
        val legalParagraph = "Este documento se expresa en Bolívares con su equivalente en Dólares Americanos al tipo de cambio corriente del mercado a la fecha de su emisión, según lo establecido en el artículo 13 numeral 14 de la Providencia Administrativa SNAT/2024/000071 en concordancia con el artículo 128 de la Ley del Banco Central de Venezuela (BCV), artículo 25 de la Ley que establece el Impuesto al Valor Agregado (IVA) y 38 del Reglamento General de la Ley que establece el Impuesto al Valor Agregado (RLIVA)."

        val finalY = drawBcvLegalFooter(
            canvas = canvas,
            prefs = prefs,
            padX = padX,
            rightEdge = rightEdge,
            topY = footerTopY,
            rate = rate,
            issueTimestamp = sale.timestamp,
            headlineNotice = headline,
            extraLegalText = legalParagraph
        )

        return Bitmap.createBitmap(bitmap, 0, 0, width, finalY.toInt().coerceIn(500, estimatedHeight))
    }

    fun saveBitmapToFile(context: Context, bitmap: Bitmap, saleId: Int): File? {
        return try {
            val file = File(context.cacheDir, "ticket_$saleId.png")
            val out = FileOutputStream(file)
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.flush()
            out.close()
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Genera el bitmap térmico de Presupuesto / Cotización (58mm o 80mm).
     */
    fun generateQuoteTicketBitmap(
        context: Context,
        prefs: PreferencesManager,
        quote: Quote,
        items: List<QuoteItem>,
        customWidthPx: Int? = null
    ): Bitmap {
        val is80mm = customWidthPx == 576 || (customWidthPx == null && prefs.printerPaperWidth.contains("80"))
        val width = if (is80mm) 576 else 384
        val baseLineHeight = if (is80mm) 30 else 24
        val notesLines = if (quote.notesOrConditions.isNotBlank()) 3 else 0
        val height = (if (is80mm) 980 else 820) + ((items.size + notesLines) * baseLineHeight)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val paint = Paint().apply {
            color = Color.BLACK
            textSize = if (is80mm) 18f else 15f
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
        }

        var y = if (is80mm) 44f else 36f
        val xCenter = width / 2f
        val xLeft = if (is80mm) 28f else 18f
        val xRight = width - (if (is80mm) 28f else 18f)

        // Banner - Quote Non-Fiscal Header
        paint.isFakeBoldText = true
        paint.textSize = if (is80mm) 18f else 14f
        canvas.drawText("--- PRESUPUESTO / COTIZACIÓN ---", xCenter, y, paint)
        y += if (is80mm) 20f else 16f
        paint.textSize = if (is80mm) 13f else 10.5f
        paint.isFakeBoldText = false
        canvas.drawText("DOCUMENTO NO VÁLIDO COMO FACTURA FISCAL", xCenter, y, paint)
        y += if (is80mm) 24f else 18f

        // Store Info
        paint.textSize = if (is80mm) 24f else 19f
        paint.isFakeBoldText = true
        canvas.drawText(prefs.storeName.ifBlank { "MI COMERCIO POS" }, xCenter, y, paint)
        y += if (is80mm) 28f else 22f

        paint.textSize = if (is80mm) 16f else 13f
        paint.isFakeBoldText = false
        canvas.drawText("RIF: ${prefs.storeRif.ifBlank { "J-00000000-0" }}", xCenter, y, paint)
        y += if (is80mm) 22f else 18f
        if (prefs.storeAddress.isNotBlank()) {
            canvas.drawText(prefs.storeAddress, xCenter, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (prefs.storePhone.isNotBlank()) {
            canvas.drawText("Telf: ${prefs.storePhone}", xCenter, y, paint)
            y += if (is80mm) 24f else 18f
        }
        y += if (is80mm) 10f else 6f

        // Document Info
        paint.textAlign = Paint.Align.LEFT
        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val sdfDate = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        canvas.drawText("Emisión: ${sdf.format(Date(quote.timestamp))}", xLeft, y, paint)
        y += if (is80mm) 22f else 18f

        if (quote.validUntil > 0L) {
            canvas.drawText("Válido hasta: ${sdfDate.format(Date(quote.validUntil))} (${quote.validityDays} días)", xLeft, y, paint)
            y += if (is80mm) 22f else 18f
        }

        paint.isFakeBoldText = true
        canvas.drawText("Presupuesto N°: ${quote.quoteNumber.ifBlank { "PRE-${quote.id}" }}", xLeft, y, paint)
        paint.isFakeBoldText = false
        y += if (is80mm) 22f else 18f

        val cashierDisplay = quote.cashierName.ifBlank { "Cajero" }
        val registerDisplay = quote.cashRegisterNumber.ifBlank { prefs.cashRegisterNumber.ifBlank { "01" } }
        canvas.drawText("Caja: $registerDisplay  •  Atendido por: $cashierDisplay", xLeft, y, paint)
        y += if (is80mm) 22f else 18f

        canvas.drawText("Cliente: ${quote.customerName.ifBlank { "Consumidor Final" }}", xLeft, y, paint)
        y += if (is80mm) 22f else 18f
        canvas.drawText("CI/RIF: ${quote.customerDocument.ifBlank { "V-00000000" }}", xLeft, y, paint)
        y += if (is80mm) 24f else 20f

        val rate = if (quote.rateBcv > 0.001) quote.rateBcv else 1.0

        // Column Titles
        paint.isFakeBoldText = true
        paint.textSize = if (is80mm) 16f else 13f
        canvas.drawText("Cant / Descripción", xLeft, y, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Total Bs.", xRight, y, paint)
        paint.textAlign = Paint.Align.LEFT
        y += if (is80mm) 10f else 8f
        paint.isFakeBoldText = false
        canvas.drawLine(xLeft, y, xRight, y, paint)
        y += if (is80mm) 24f else 19f

        for (item in items) {
            val exemptTag = if (item.isTaxExempt) " (E)" else ""
            val line = "${item.quantity}x ${item.productName}$exemptTag"
            canvas.drawText(line, xLeft, y, paint)
            paint.textAlign = Paint.Align.RIGHT
            val itemTotalBs = item.priceUsd * rate * item.quantity
            canvas.drawText(String.format("Bs. %.2f", itemTotalBs), xRight, y, paint)
            paint.textAlign = Paint.Align.LEFT
            y += if (is80mm) 24f else 19f
        }

        y += if (is80mm) 8f else 6f
        canvas.drawLine(xLeft, y, xRight, y, paint)
        y += if (is80mm) 24f else 19f

        paint.textAlign = Paint.Align.RIGHT
        paint.textSize = if (is80mm) 16f else 13f

        val baseTaxableBs = quote.baseTaxableUsd * rate
        val baseExemptBs = quote.baseExemptUsd * rate
        val ivaBs = quote.ivaUsd * rate
        val totalBsCalculated = if (quote.totalBs > 0.001) quote.totalBs else quote.totalUsd * rate

        canvas.drawText("Tasa BCV del Día: Bs. ${String.format("%.2f", rate)}", xRight, y, paint)
        y += if (is80mm) 22f else 18f
        canvas.drawText("Base Imponible (16%): Bs. ${String.format("%.2f", baseTaxableBs)}", xRight, y, paint)
        y += if (is80mm) 22f else 18f
        if (quote.discountUsd > 0.001) {
            val discountBs = quote.discountUsd * rate
            canvas.drawText("Descuento (pre-IVA): -Bs. ${String.format("%.2f", discountBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        if (baseExemptBs > 0.001) {
            canvas.drawText("Monto Exento (0%): Bs. ${String.format("%.2f", baseExemptBs)}", xRight, y, paint)
            y += if (is80mm) 22f else 18f
        }
        canvas.drawText("IVA (16%): Bs. ${String.format("%.2f", ivaBs)}", xRight, y, paint)
        y += if (is80mm) 26f else 20f

        paint.textSize = if (is80mm) 20f else 16f
        paint.isFakeBoldText = true
        canvas.drawText("TOTAL PRESUPUESTO: Bs. ${String.format("%.2f", totalBsCalculated)}", xRight, y, paint)
        y += if (is80mm) 24f else 20f

        paint.textSize = if (is80mm) 16f else 13f
        paint.isFakeBoldText = false
        canvas.drawText("Equivalente USD: \$${String.format("%.2f", quote.totalUsd)}", xRight, y, paint)
        y += if (is80mm) 24f else 20f

        if (quote.notesOrConditions.isNotBlank()) {
            paint.textAlign = Paint.Align.LEFT
            paint.textSize = if (is80mm) 14f else 11.5f
            canvas.drawText("Obs: ${quote.notesOrConditions.take(45)}", xLeft, y, paint)
            y += if (is80mm) 22f else 18f
        }

        y += if (is80mm) 14f else 10f
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = if (is80mm) 14f else 11.5f
        canvas.drawText("Precios referenciales sujetos a disponibilidad", xCenter, y, paint)
        y += if (is80mm) 20f else 16f
        canvas.drawText("y variación de tasa BCV al momento de compra.", xCenter, y, paint)

        return Bitmap.createBitmap(bitmap, 0, 0, width, (y + 35).toInt())
    }

    /**
     * Genera la imagen cuadrada de Presupuesto lista para compartir por WhatsApp.
     */
    fun generateWhatsAppSquareQuoteBitmap(
        context: Context,
        prefs: PreferencesManager,
        quote: Quote,
        items: List<QuoteItem>,
        customerAddress: String = "",
        customerEmail: String = ""
    ): Bitmap {
        val width = 1200
        val padX = 44f
        val rightEdge = width - padX
        val blueColor = Color.parseColor("#2F7AC1")
        val rate = if (quote.rateBcv > 0.001) quote.rateBcv else 1.0

        val descPaintMeasure = Paint().apply { isAntiAlias = true; textSize = 14f }
        val estimatedItemRowsH = items.sumOf {
            val lines = wrapTextLines(it.productName, descPaintMeasure, 248f, maxLines = 2)
            (maxOf(1, lines.size) * 19 + 20)
        }
        val estimatedHeight = (1080 + estimatedItemRowsH).coerceAtLeast(1060)

        val bitmap = Bitmap.createBitmap(width, estimatedHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val quoteNumber = quote.quoteNumber.ifBlank { String.format(Locale.US, "PRE-%06d", quote.id) }
        val dueTimestamp = if (quote.validUntil > 0L) {
            quote.validUntil
        } else {
            quote.timestamp + (quote.validityDays.coerceAtLeast(0) * 86_400_000L)
        }

        var y = drawCorporateHeader(
            canvas = canvas,
            prefs = prefs,
            padX = padX,
            rightEdge = rightEdge,
            topY = 38f,
            docTitle = "PRESUPUESTO",
            docNumber = quoteNumber,
            controlNumber = "No Fiscal",
            controlIsRed = true,
            issueTimestamp = quote.timestamp,
            dueTimestamp = dueTimestamp,
            operationCode = quote.cashRegisterNumber.ifBlank { prefs.cashRegisterNumber.ifBlank { "01" } },
            cashierName = quote.cashierName
        )

        y = drawReceptorBox(
            canvas = canvas,
            padX = padX,
            rightEdge = rightEdge,
            topY = y,
            customerName = quote.customerName.ifBlank { "Consumidor Final" },
            customerDocument = quote.customerDocument.ifBlank { "V-00000000" },
            customerAddress = customerAddress,
            customerEmail = customerEmail,
            customerPhone = quote.customerPhone,
            paymentCondition = "Vigencia: ${quote.validityDays} días"
        )

        // Corporate Blue 9-column Table Header matching PDF
        val tableHeaderH = 54f
        canvas.drawRect(padX, y, rightEdge, y + tableHeaderH, Paint().apply {
            color = blueColor
            style = Paint.Style.FILL
        })

        val paint = Paint().apply {
            isAntiAlias = true
            color = Color.WHITE
            textSize = 14.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val colCodeX = padX + 10f
        val colDescX = 128f
        val colQtyCenter = 420f
        val colUnitRight = 574f
        val colRecargoRight = 670f
        val colSubRight = 798f
        val colDiscRight = 910f
        val colIvaCenter = 955f
        val colTotalRight = rightEdge - 10f

        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("Código", colCodeX, y + 32f, paint)
        canvas.drawText("Descripción", colDescX, y + 32f, paint)
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("Cant.", colQtyCenter, y + 32f, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Precio", colUnitRight, y + 23f, paint)
        canvas.drawText("Unitario", colUnitRight, y + 42f, paint)
        canvas.drawText("Recargo", colRecargoRight, y + 32f, paint)
        canvas.drawText("SubTotal", colSubRight, y + 23f, paint)
        canvas.drawText("Item", colSubRight, y + 42f, paint)
        canvas.drawText("Descuento", colDiscRight, y + 32f, paint)
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("Alícuota", colIvaCenter, y + 23f, paint)
        canvas.drawText("IVA", colIvaCenter, y + 42f, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Total", colTotalRight, y + 23f, paint)
        canvas.drawText("Item", colTotalRight, y + 42f, paint)

        y += tableHeaderH + 4f

        val rowDivider = Paint().apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 1f
        }
        val zebraPaint = Paint().apply {
            color = Color.parseColor("#F8FAFC")
            style = Paint.Style.FILL
        }

        val itemSubtotalsNoTaxUsd = items.map { item ->
            val unitNoTax = if (!item.isTaxExempt) item.priceUsd / 1.16 else item.priceUsd
            unitNoTax * item.quantity
        }
        val grossSubtotalNoTaxUsd = itemSubtotalsNoTaxUsd.sum()
        val effectiveDiscountUsd = quote.discountUsd.coerceAtLeast(0.0)

        for ((idx, item) in items.withIndex()) {
            val unitNoTaxUsd = if (!item.isTaxExempt) item.priceUsd / 1.16 else item.priceUsd
            val unitNoTaxBs = unitNoTaxUsd * rate
            val subtotalItemUsd = itemSubtotalsNoTaxUsd[idx]
            val subtotalItemBs = subtotalItemUsd * rate
            val itemDiscUsd = if (grossSubtotalNoTaxUsd > 0.0001 && effectiveDiscountUsd > 0.0001) {
                effectiveDiscountUsd * (subtotalItemUsd / grossSubtotalNoTaxUsd)
            } else 0.0
            val itemDiscBs = itemDiscUsd * rate
            val totalItemBs = (subtotalItemBs - itemDiscBs).coerceAtLeast(0.0)

            paint.textSize = 13.8f
            paint.typeface = Typeface.DEFAULT
            val descLines = wrapTextLines(item.productName, paint, 250f, maxLines = 2)
            val rowH = maxOf(38f, descLines.size * 19f + 16f)

            if (idx % 2 == 1) {
                canvas.drawRect(padX, y, rightEdge, y + rowH, zebraPaint)
            }

            paint.color = Color.parseColor("#111827")
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(if (item.productId > 0) item.productId.toString() else (idx + 1).toString(), colCodeX, y + 24f, paint)
            for ((li, line) in descLines.withIndex()) {
                canvas.drawText(line, colDescX, y + 24f + (li * 19f), paint)
            }

            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(formatQty(item.quantity), colQtyCenter, y + 24f, paint)

            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Bs. ${formatMoney(unitNoTaxBs)}", colUnitRight, y + 24f, paint)
            canvas.drawText("Bs. 0.00", colRecargoRight, y + 24f, paint)
            canvas.drawText("Bs. ${formatMoney(subtotalItemBs)}", colSubRight, y + 24f, paint)
            canvas.drawText("Bs. ${formatMoney(itemDiscBs)}", colDiscRight, y + 24f, paint)

            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(if (item.isTaxExempt) "(E)" else "(G)", colIvaCenter, y + 24f, paint)

            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Bs. ${formatMoney(totalItemBs)}", colTotalRight, y + 24f, paint)

            y += rowH
            canvas.drawLine(padX, y, rightEdge, y, rowDivider)
        }

        val bottomStartY = y + 34f
        var ly = bottomStartY + 8f
        val leftBlockEnd = 436f

        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 15.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.color = Color.parseColor("#111827")
        canvas.drawText("Condiciones / Observaciones:", padX, ly, paint)
        canvas.drawLine(padX, ly + 8f, leftBlockEnd, ly + 8f, Paint().apply {
            color = blueColor
            strokeWidth = 2.5f
        })
        ly += 29f

        paint.typeface = Typeface.DEFAULT
        paint.textSize = 14f
        paint.color = Color.parseColor("#1F2937")
        val notesText = quote.notesOrConditions.ifBlank {
            "Precios referenciales válidos hasta la fecha de vencimiento indicada."
        }
        for (line in wrapTextLines(notesText, paint, leftBlockEnd - padX, maxLines = 4)) {
            canvas.drawText(line, padX, ly, paint)
            ly += 20f
        }
        ly += 10f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Estado: ${quote.status.ifBlank { "VIGENTE" }}", padX, ly, paint)
        ly += 20f

        val baseTaxableUsd = if (quote.baseTaxableUsd > 0.0001 || quote.baseExemptUsd > 0.0001) {
            quote.baseTaxableUsd
        } else {
            items.filter { !it.isTaxExempt }.sumOf { (it.priceUsd / 1.16) * it.quantity }
        }
        val baseExemptUsd = if (quote.baseTaxableUsd > 0.0001 || quote.baseExemptUsd > 0.0001) {
            quote.baseExemptUsd
        } else {
            items.filter { it.isTaxExempt }.sumOf { it.priceUsd * it.quantity }
        }
        val subtotalPreDiscountUsd = baseTaxableUsd + baseExemptUsd + effectiveDiscountUsd
        val ivaUsd = if (quote.ivaUsd > 0.0001) quote.ivaUsd else baseTaxableUsd * 0.16
        val totalBs = if (quote.totalBs > 0.001) quote.totalBs else quote.totalUsd * rate

        val endTotalsY = drawDualTotalsBlock(
            canvas = canvas,
            startX = 460f,
            endX = rightEdge,
            topY = bottomStartY,
            blueColor = blueColor,
            subtotalUsd = subtotalPreDiscountUsd,
            discountUsd = effectiveDiscountUsd,
            exemptUsd = baseExemptUsd,
            baseTaxableUsd = baseTaxableUsd,
            ivaUsd = ivaUsd,
            igtfUsd = 0.0,
            igtfBs = 0.0,
            totalUsd = quote.totalUsd,
            totalBs = totalBs,
            rate = rate
        )

        val footerTopY = maxOf(ly + 12f, endTotalsY + 14f)
        val finalY = drawBcvLegalFooter(
            canvas = canvas,
            prefs = prefs,
            padX = padX,
            rightEdge = rightEdge,
            topY = footerTopY,
            rate = rate,
            issueTimestamp = quote.timestamp,
            headlineNotice = "PRESUPUESTO / COTIZACIÓN • NO VÁLIDO COMO FACTURA FISCAL",
            extraLegalText = "Este presupuesto se expresa en Bolívares con su equivalente en Dólares Americanos al tipo de cambio B.C.V. vigente a la fecha de su emisión. Precios sujetos a cambio después de la fecha de vencimiento."
        )

        return Bitmap.createBitmap(bitmap, 0, 0, width, finalY.toInt().coerceIn(500, estimatedHeight))
    }

    fun saveQuoteBitmapToFile(context: Context, bitmap: Bitmap, quoteId: Int): File? {
        return try {
            val file = File(context.cacheDir, "presupuesto_$quoteId.png")
            val out = FileOutputStream(file)
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.flush()
            out.close()
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun getUriForFile(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
    }

    fun shareFile(
        context: Context,
        file: File,
        mimeType: String,
        packageName: String? = null,
        caption: String? = null
    ) {
        if (ExportGate.isTrialExpired(context)) {
            Toast.makeText(context, ExportGate.MESSAGE, Toast.LENGTH_LONG).show()
            return
        }
        val uri = getUriForFile(context, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            if (!caption.isNullOrBlank()) putExtra(Intent.EXTRA_TEXT, caption)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            packageName?.let { setPackage(it) }
        }
        try {
            val chooser = Intent.createChooser(intent, "Compartir archivo").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            val fallbackChooser = Intent.createChooser(intent.apply { setPackage(null) }, "Compartir archivo").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(fallbackChooser)
        }
    }

    /**
     * Revisa si el cliente tiene un número telefónico registrado en la aplicación.
     * De tenerlo, abre directamente WhatsApp enviando la imagen del ticket a dicho destinatario.
     * Si no tiene número o falla la integración directa, abre el selector habitual de WhatsApp.
     */
    fun shareWhatsAppFile(
        context: Context,
        file: File,
        phone: String? = null,
        captionText: String = "Comprobante de venta"
    ) {
        if (ExportGate.isTrialExpired(context)) {
            Toast.makeText(context, ExportGate.MESSAGE, Toast.LENGTH_LONG).show()
            return
        }
        val uri = getUriForFile(context, file)
        val cleanPhone = phone?.replace(Regex("[^0-9]"), "") ?: ""
        val formattedPhone = when {
            cleanPhone.startsWith("58") -> cleanPhone
            cleanPhone.startsWith("0") -> "58" + cleanPhone.substring(1)
            cleanPhone.length == 10 -> "58" + cleanPhone
            cleanPhone.isNotBlank() -> "58" + cleanPhone
            else -> ""
        }

        // El numero del cliente va en el texto: asi se puede crear un grupo de control,
        // mandar ahi la imagen y abrir el chat del cliente desde el propio mensaje.
        val finalCaption = captionConTelefono(captionText, formattedPhone)

        if (formattedPhone.isNotBlank()) {
            val jid = "$formattedPhone@s.whatsapp.net"
            var sent = false
            // 1. Intentar WhatsApp Estándar con JID directo
            try {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra("jid", jid)
                    putExtra(Intent.EXTRA_TEXT, finalCaption)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    setPackage("com.whatsapp")
                }
                context.startActivity(intent)
                sent = true
            } catch (e: Exception) {
                // 2. Intentar WhatsApp Business con JID directo
                try {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra("jid", jid)
                        putExtra(Intent.EXTRA_TEXT, finalCaption)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        setPackage("com.whatsapp.w4b")
                    }
                    context.startActivity(intent)
                    sent = true
                } catch (e2: Exception) {
                    sent = false
                }
            }

            if (sent) {
                android.widget.Toast.makeText(context, "Enviando ticket directo a WhatsApp ($formattedPhone)", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                shareFile(context, file, "image/png", "com.whatsapp", caption = finalCaption)
            }
        } else {
            // Sin telefono cargado: se comparte igual, con el texto sin la linea del numero.
            shareFile(context, file, "image/png", "com.whatsapp", caption = finalCaption)
        }
    }

    /**
     * Agrega al texto que acompaña la imagen el telefono del cliente, en formato internacional
     * y con un enlace wa.me para poder tocarlo. Si no hay telefono, devuelve el texto tal cual.
     */
    private fun captionConTelefono(captionText: String, formattedPhone: String): String {
        if (formattedPhone.isBlank()) return captionText
        val legible = if (formattedPhone.length == 12 && formattedPhone.startsWith("58")) {
            "+58 ${formattedPhone.substring(2, 5)}-${formattedPhone.substring(5, 8)}-${formattedPhone.substring(8)}"
        } else {
            "+$formattedPhone"
        }
        val linea = "Teléfono: $legible · https://wa.me/$formattedPhone"
        return if (captionText.isBlank()) linea else captionText.trimEnd() + "\n" + linea
    }
}
