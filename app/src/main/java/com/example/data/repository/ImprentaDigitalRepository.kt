package com.example.data.repository

import android.util.Log
import com.example.data.local.PreferencesManager
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.utils.ReglasFiscales
import com.example.data.remote.ImprentaAuthRequest
import com.example.data.remote.ImprentaDigitalApiService
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ImprentaSinConexion(mensaje: String) : Exception(mensaje)
class ImprentaRechazada(mensaje: String) : Exception(mensaje)
class ImprentaSinConfirmar(mensaje: String) : Exception(mensaje)
class ImprentaRechazadaFiscal(mensaje: String) : Exception(mensaje)

/** La imprenta ya tenia ese numero de documento: hay que probar con el siguiente. */
class ImprentaDocumentoDuplicado(mensaje: String) : Exception(mensaje)

/**
 * El numero de control va con el mismo ancho que el numero de documento. La imprenta lo
 * devuelve sin los ceros de mas ("00-0000021" para el documento "00000021"), asi que se
 * completa con ceros hasta el ancho del documento antes de guardarlo.
 */
fun numeroControlConAncho(control: String, numeroDocumento: String): String {
    val limpio = control.trim()
    val doc = numeroDocumento.trim()
    if (limpio.isBlank() || doc.isBlank()) return limpio
    val corte = limpio.indexOfLast { !it.isDigit() }
    val prefijo = limpio.substring(0, corte + 1)
    val cifras = limpio.substring(corte + 1)
    if (cifras.isEmpty() || cifras.length >= doc.length) return limpio
    return prefijo + cifras.padStart(doc.length, '0')
}

/** Datos del comprobante de retencion que aplico el cliente sobre una factura emitida. */
data class RetencionIva(
    val numeroComprobante: String,
    /** dd/MM/yyyy */
    val fechaComprobante: String,
    val baseImponible: Double,
    val totalIva: Double,
    val totalRetenido: Double
)

/** Datos del comprobante de retencion de ISLR. */
data class RetencionIslr(
    val numeroComprobante: String,
    /** dd/MM/yyyy */
    val fechaComprobante: String,
    val impuestoRetenido: Double,
    val rifAgenteRetencion: String,
    val porcentaje: Double,
    val codigoOperacion: String
)

/**
 * Factura que afecta una nota de credito o de debito, con los campos que pide la imprenta en
 * IdentificacionDocumento (regla 0108 del swagger: obligatorios en las notas 02 y 03).
 */
data class FacturaAfectada(
    /** Numero de CONTROL de la factura original (asi lo define el swagger), no el de documento. */
    val numeroControl: String,
    /** Fecha de emision de la factura original, dd/MM/yyyy. */
    val fechaEmision: String,
    /** Monto total de la factura original, en bolivares. */
    val montoBs: Double,
    /** Motivo de la nota. Obligatorio. */
    val motivo: String
)

/** Cuantos numeros se prueban como maximo antes de dejar la factura pendiente. */
const val MAX_INTENTOS_NUMERO_FISCAL = 10

/** Codigos de tipo de documento de la API (no los del CUFE): 02 credito, 03 debito. */
const val TIPO_FACTURA = "01"
const val TIPO_NOTA_CREDITO = "02"
const val TIPO_NOTA_DEBITO = "03"

/**
 * Como tratar la respuesta de la imprenta. Sale de la tabla de codigos del instructivo
 * IT-21-01-01 de HKA, cruzada con el swagger del demo (que solo documenta el 200, el 201 y
 * algunos usos sueltos del 205, el 206 y el 500).
 *
 * La regla de la casa: solo un rechazo definitivo del documento lo marca FALLIDA. Todo lo
 * que puede pasar solo (numero de control, procesamiento, token, servidor) queda PENDIENTE y
 * se reintenta, porque una factura que la imprenta no confirmo no esta rechazada.
 */
enum class ResultadoImprenta {
    /** La imprenta acepto el documento. */
    EMITIDO,

    /** El numero ya existia: hay que probar con el siguiente. */
    DUPLICADO,

    /** Falla pasajera: la factura queda PENDIENTE y se reintenta. */
    REINTENTABLE,

    /** Rechazo definitivo del documento: los datos no pasan, reintentar no cambia nada. */
    RECHAZADO
}

fun clasificarCodigoImprenta(codigo: String, detalle: String = ""): ResultadoImprenta {
    val limpio = codigo.trim()
    return when (limpio) {
        "", "0", "00", "200" -> ResultadoImprenta.EMITIDO
        // 99 no figura en el instructivo pero la imprenta lo usa para el documento repetido.
        "99", "201" -> ResultadoImprenta.DUPLICADO
        // 100 error de procesamiento / insercion, 202 revisar puntos de facturacion,
        // 204 error al generar el numero de control, 401 token, 500 interno.
        "100", "202", "204", "401", "500" -> ResultadoImprenta.REINTENTABLE
        // 203 rechazo por validacion de campo, 205 validaciones minimas, 400 estructura.
        "203", "205", "400" -> ResultadoImprenta.RECHAZADO
        else -> if (detalle.contains("duplicad", ignoreCase = true)) {
            ResultadoImprenta.DUPLICADO
        } else {
            // Un codigo que no conocemos no alcanza para dar la factura por rechazada.
            ResultadoImprenta.REINTENTABLE
        }
    }
}

/**
 * Numero siguiente conservando el prefijo y los ceros a la izquierda: "00000012" -> "00000013",
 * "F-0007" -> "F-0008". Si no termina en digitos, se devuelve igual.
 */
fun siguienteNumeroDocumento(numero: String): String {
    val limpio = numero.trim()
    val coincidencia = Regex("^(.*?)(\\d+)$").find(limpio) ?: return limpio
    val prefijo = coincidencia.groupValues[1]
    val digitos = coincidencia.groupValues[2]
    val siguiente = (digitos.toLongOrNull() ?: return limpio) + 1
    return prefijo + siguiente.toString().padStart(digitos.length, '0')
}

/** Copia el payload cambiando solo el numero de documento, sin tocar nada mas. */
internal fun conNumeroDocumento(valor: Any?, numero: String): Any? = when (valor) {
    is Map<*, *> -> valor.entries.associate { (clave, contenido) ->
        if (clave is String && clave.equals("NumeroDocumento", ignoreCase = true)) {
            clave to numero
        } else {
            clave to conNumeroDocumento(contenido, numero)
        }
    }
    is List<*> -> valor.map { conNumeroDocumento(it, numero) }
    else -> valor
}

/** Codigo del cuerpo de la respuesta: la imprenta contesta 200 con codigo distinto cuando rechaza. */
fun codigoDeRespuesta(resp: Map<*, *>?): String {
    if (resp == null) return ""
    val raw = resp["codigo"] ?: resp["Codigo"] ?: resp["code"]
    return when (raw) {
        is Number -> raw.toInt().toString()
        is String -> raw.trim()
        else -> ""
    }
}

fun mensajeDeValidaciones(resp: Map<*, *>?): String {
    if (resp == null) return ""
    val lista = resp["validaciones"] ?: resp["Validaciones"]
    val partes = mutableListOf<String>()
    if (lista is List<*>) {
        for (v in lista) {
            when (v) {
                is Map<*, *> -> {
                    val txt = (v["descripcion"] ?: v["Descripcion"] ?: v["mensaje"] ?: v["Mensaje"] ?: v["detalle"]) as? String
                    val cod = (v["codigo"] ?: v["Codigo"])?.toString()
                    if (!txt.isNullOrBlank()) partes.add(if (cod.isNullOrBlank()) txt.trim() else "$cod: ${txt.trim()}")
                }
                is String -> if (v.isNotBlank()) partes.add(v.trim())
            }
        }
    }
    if (partes.isEmpty()) {
        val mensaje = (resp["mensaje"] ?: resp["Mensaje"]) as? String
        if (!mensaje.isNullOrBlank()) partes.add(mensaje.trim())
    }
    return partes.joinToString(" | ").take(400)
}

/** Convierte a texto un numero que la imprenta manda como entero o como texto. */
private fun valorComoNumero(valor: Any?): String? = when (valor) {
    is String -> valor.trim().ifBlank { null }
    is Number -> valor.toLong().toString()
    else -> null
}

fun leerNumeroDeRespuesta(resp: Map<*, *>?): String {
    if (resp == null) return ""
    val nested = valorComoNumero((resp["resultado"] as? Map<*, *>)?.get("numeroDocumento"))
    val raw = nested
        ?: valorComoNumero(resp["NumeroDocumento"])
        ?: valorComoNumero(resp["numeroDocumento"])
        ?: valorComoNumero(resp["documento"])
    // Manda el numero que asigna la imprenta. Si no devuelve ninguno, se guarda el que se uso.
    val deLaImprenta = raw?.trim().orEmpty()
    if (deLaImprenta.isNotBlank()) return deLaImprenta
    return (resp["numeroDocumentoUsado"] as? String)?.trim().orEmpty()
}

fun leerControlDeRespuesta(resp: Map<*, *>?): String {
    if (resp == null) return ""
    val resultado = resp["resultado"] as? Map<*, *>
    val raw = (resultado?.get("numeroControl") as? String)
        ?: (resultado?.get("NumeroControl") as? String)
        ?: (resp["numeroControl"] as? String)
        ?: (resp["NumeroControl"] as? String)
    return raw?.trim().orEmpty()
}

fun leerRangoAsignado(resp: Map<*, *>?): String {
    if (resp == null) return ""
    val resultado = resp["resultado"] as? Map<*, *>
    val raw = (resultado?.get("rangoAsignado") as? String)
        ?: (resultado?.get("RangoAsignado") as? String)
        ?: (resp["rangoAsignado"] as? String)
    return raw?.trim().orEmpty()
}

fun leerUrlConsulta(resp: Map<*, *>?): String {
    if (resp == null) return ""
    val resultado = resp["resultado"] as? Map<*, *>
    val raw = (resultado?.get("urlConsulta") as? String)
        ?: (resultado?.get("UrlConsulta") as? String)
        ?: (resp["urlConsulta"] as? String)
    return raw?.trim().orEmpty()
}

/**
 * La API usa camelCase solo en los nodos externos (documentoElectronico, encabezado,
 * identificacionDocumento, comprador, totales, formasPago, detallesItems, infoAdicional);
 * los campos internos van en PascalCase tal como aparecen en la documentacion oficial.
 * Antes se bajaba a minusculas TODAS las claves, lo que rompia Forma/Monto/TipoDocumento/etc.
 */
private val NODOS_EXTERNOS = setOf(
    "DocumentoElectronico", "Encabezado", "IdentificacionDocumento", "Vendedor", "Comprador",
    "Totales", "FormasPago", "DetallesItems", "InfoAdicional", "TotalesOtraMoneda"
)

private fun nodosExternosEnCamelCase(valor: Any?): Any? = when (valor) {
    is Map<*, *> -> valor.entries.associate { (k, v) ->
        val clave = k as? String
        val nueva = if (clave != null && NODOS_EXTERNOS.contains(clave)) clave.replaceFirstChar { it.lowercaseChar() } else clave
        nueva to nodosExternosEnCamelCase(v)
    }
    is List<*> -> valor.map { nodosExternosEnCamelCase(it) }
    else -> valor
}

private fun numeroALetras(valor: Long): String {
    if (valor == 0L) return "cero"
    val unidades = arrayOf(
        "", "un", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve",
        "diez", "once", "doce", "trece", "catorce", "quince", "dieciseis", "diecisiete",
        "dieciocho", "diecinueve", "veinte", "veintiun", "veintidos", "veintitres",
        "veinticuatro", "veinticinco", "veintiseis", "veintisiete", "veintiocho", "veintinueve"
    )
    val decenas = arrayOf("", "", "", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta", "noventa")
    val centenas = arrayOf(
        "", "ciento", "doscientos", "trescientos", "cuatrocientos", "quinientos",
        "seiscientos", "setecientos", "ochocientos", "novecientos"
    )

    fun menorMil(x: Int): String {
        if (x == 0) return ""
        if (x == 100) return "cien"
        val sb = StringBuilder()
        val c = x / 100
        val resto = x % 100
        if (c > 0) sb.append(centenas[c])
        if (resto > 0) {
            if (sb.isNotEmpty()) sb.append(" ")
            if (resto < 30) {
                sb.append(unidades[resto])
            } else {
                sb.append(decenas[resto / 10])
                if (resto % 10 > 0) sb.append(" y ").append(unidades[resto % 10])
            }
        }
        return sb.toString()
    }

    fun menorMillon(x: Int): String {
        if (x == 0) return ""
        val miles = x / 1000
        val resto = x % 1000
        val sb = StringBuilder()
        if (miles > 0) sb.append(if (miles == 1) "mil" else "${menorMil(miles)} mil")
        if (resto > 0) {
            if (sb.isNotEmpty()) sb.append(" ")
            sb.append(menorMil(resto))
        }
        return sb.toString()
    }

    return when {
        valor < 1000L -> menorMil(valor.toInt())
        valor < 1_000_000L -> menorMillon(valor.toInt())
        else -> {
            val millones = (valor / 1_000_000L).toInt()
            val resto = (valor % 1_000_000L).toInt()
            val sb = StringBuilder()
            sb.append(if (millones == 1) "un millon" else "${menorMillon(millones)} millones")
            if (resto > 0) sb.append(" ").append(menorMillon(resto))
            sb.toString()
        }
    }
}

/** Monto en letras como lo pide la imprenta: "veintinueve mil ... bolivares con noventa y seis centimos". */
fun montoEnLetras(monto: Double, moneda: String): String {
    val entero = monto.toLong()
    val centimos = Math.round((monto - entero) * 100).toInt().coerceIn(0, 99)
    val letras = numeroALetras(entero)
    val cent = if (centimos == 0) "cero centimos" else "${numeroALetras(centimos.toLong())} centimos"
    return "$letras $moneda con $cent"
}

/** Un renglon de FormasPago mientras se arma: el IGTF se le suma a la linea que lo genera. */
private class LineaFormaPago(
    val descripcion: String,
    val forma: String,
    var montoBs: Double,
    val tipoCambio: String,
    val enDivisa: Boolean
)

/**
 * Arma las FormasPago del documento fiscal y devuelve tambien el total a pagar.
 *
 * El IGTF se cobra al cliente, asi que viaja sumado al renglon de la forma de pago que lo genera
 * (las que vienen en divisas). La suma de las formas de pago tiene que dar exactamente el total:
 * hasta un bolivar lo absorbe el ultimo renglon, y si falta mas se devuelve error para no mandar
 * a la imprenta un documento que va a rechazar con 1016.
 */
internal fun construirFormasPagoFiscal(
    sale: Sale,
    fechaStr: String,
    totalFiscalBs: Double
): Result<Pair<List<Map<String, Any>>, Double>> {
    val igtfBs = if (sale.igtfBs > 0.001) sale.igtfBs else sale.igtfUsd * sale.rateBcv
    val totalAPagarBs = totalFiscalBs + igtfBs
    val tasa = String.format(Locale.US, "%.4f", sale.rateBcv)

    // Codigos del catalogo del proveedor (IT-21-01-01 V02, "Formas de Pago"): 02 Pago Movil,
    // 03 Transferencia de fondos, 05 Tarjeta de Debito, 08 Efectivo Moneda Curso Legal,
    // 09 Efectivo Divisas y 99 Otros medios de pago para Cashea. Biopago no tiene codigo propio:
    // es un debito con huella por el punto, va como 05 con su descriptor.
    val lineas = mutableListOf<LineaFormaPago>()
    if (sale.paymentCashUsd > 0.001) {
        lineas.add(LineaFormaPago("Efectivo Divisas", "09", sale.paymentCashUsd * sale.rateBcv, tasa, true))
    }
    if (sale.paymentMobileBs > 0.001) {
        lineas.add(LineaFormaPago("Pago Movil", "02", sale.paymentMobileBs, "0.0000", false))
    }
    if (sale.paymentCardBs > 0.001) {
        lineas.add(LineaFormaPago("Tarjeta de Debito", "05", sale.paymentCardBs, "0.0000", false))
    }
    if (sale.paymentCashBs > 0.001) {
        lineas.add(LineaFormaPago("Efectivo Bolivares", "08", sale.paymentCashBs, "0.0000", false))
    }
    if (sale.paymentBiopagoBs > 0.001) {
        lineas.add(LineaFormaPago("Biopago", "05", sale.paymentBiopagoBs, "0.0000", false))
    }
    if (sale.paymentDivisasElectronicasUsd > 0.001) {
        lineas.add(
            LineaFormaPago("Divisas Electronicas", "03", sale.paymentDivisasElectronicasUsd * sale.rateBcv, tasa, true)
        )
    }
    if (sale.paymentCasheaUsd > 0.001) {
        lineas.add(LineaFormaPago("Cashea", "99", sale.paymentCasheaUsd * sale.rateBcv, tasa, true))
    }
    // La venta a credito tambien tiene que quedar cubierta en FormasPago: va como "Otros medios
    // de pago" con su descriptor, igual que Cashea, si no la suma queda corta y la imprenta rechaza.
    if (sale.paymentCreditUsd > 0.001) {
        lineas.add(LineaFormaPago("Credito", "99", sale.paymentCreditUsd * sale.rateBcv, tasa, false))
    }
    if (lineas.isEmpty()) {
        lineas.add(LineaFormaPago("Inmediato", "01", totalAPagarBs, tasa, false))
    }

    if (igtfBs > 0.001) {
        val enDivisa = lineas.filter { it.enDivisa }
        val baseDivisa = enDivisa.sumOf { it.montoBs }
        if (baseDivisa > 0.001) {
            var repartido = 0.0
            enDivisa.forEachIndexed { i, linea ->
                val parte = if (i == enDivisa.lastIndex) {
                    igtfBs - repartido
                } else {
                    Math.round(igtfBs * linea.montoBs / baseDivisa * 100.0) / 100.0
                }
                linea.montoBs += parte
                repartido += parte
            }
        } else {
            // Se cobro IGTF pero ningun renglon viene en divisas: lo paga el ultimo renglon.
            lineas.last().montoBs += igtfBs
        }
    }

    lineas.forEach { it.montoBs = Math.round(it.montoBs * 100.0) / 100.0 }
    val suma = lineas.sumOf { it.montoBs }
    val diferencia = Math.round((totalAPagarBs - suma) * 100.0) / 100.0
    if (Math.abs(diferencia) > 1.0) {
        val falta = if (diferencia > 0) "faltan" else "sobran"
        return Result.failure(
            Exception(
                "Las formas de pago no cierran con el total: $falta Bs. " +
                    String.format(Locale.US, "%.2f", Math.abs(diferencia)) +
                    ". No se emite hasta corregir el cobro."
            )
        )
    }
    if (Math.abs(diferencia) > 0.0001) {
        lineas.last().montoBs = Math.round((lineas.last().montoBs + diferencia) * 100.0) / 100.0
    }

    val formasPago = lineas.map { linea ->
        mapOf(
            "Descripcion" to linea.descripcion,
            "Fecha" to fechaStr,
            "Forma" to linea.forma,
            "Monto" to String.format(Locale.US, "%.2f", linea.montoBs),
            "Moneda" to "VES",
            "TipoCambio" to linea.tipoCambio
        )
    }
    return Result.success(formasPago to lineas.sumOf { it.montoBs })
}

class ImprentaDigitalRepository(
    private val prefs: PreferencesManager,
    /**
     * Contador compartido entre cajas. Si esta y contesta, el numero sale de la nube;
     * si no, la emision sigue con UltimoDocumento o el numero configurado.
     */
    private val reservaNumero: ReservaNumeroControl? = null
) {
    companion object {
        private const val TAG = "ImprentaDigitalRepo"
    }

    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private fun getService(): ImprentaDigitalApiService {
        val baseUrl = prefs.imprentaDigitalBaseUrl.trim()
        if (baseUrl.isBlank()) {
            throw IllegalStateException("Configura la URL de la imprenta en Ajustes (por ejemplo https://mi-imprenta.com/api).")
        }
        val cleanUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        return Retrofit.Builder()
            .baseUrl(cleanUrl)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(ImprentaDigitalApiService::class.java)
    }

    /** Que falta configurar para poder emitir, o null si esta todo. */
    fun faltaConfiguracion(): String? = ReglasFiscales.faltaConfiguracion(
        prefs.imprentaDigitalBaseUrl,
        prefs.imprentaDigitalUser,
        prefs.imprentaDigitalPassword
    )

    /** Direccion base ya normalizada (sin barra final), para mostrarla en Ajustes. */
    fun direccionBase(): String = ReglasFiscales.normalizarUrl(prefs.imprentaDigitalBaseUrl)

    suspend fun authenticate(): Result<String> = withContext(Dispatchers.IO) {
        val user = prefs.imprentaDigitalUser.trim()
        val clave = prefs.imprentaDigitalPassword.trim()
        if (user.isBlank() || clave.isBlank()) {
            return@withContext Result.failure(Exception("Configura el usuario y clave de la Imprenta Digital API en Ajustes."))
        }
        try {
            val service = getService()
            val response = service.autenticar(ImprentaAuthRequest(user, clave))
            if (response.isSuccessful) {
                val body = response.body()
                val token = body?.get("token") as? String
                    ?: body?.get("accessToken") as? String
                    ?: body?.get("access_token") as? String
                    ?: body?.get("access-token") as? String

                if (!token.isNullOrBlank()) {
                    prefs.imprentaDigitalToken = token
                    Log.i(TAG, "Autenticación exitosa en Imprenta Digital API")
                    Result.success(token)
                } else {
                    Result.failure(Exception("La API respondió exitosamente pero no se encontró el token de acceso."))
                }
            } else {
                val errorBody = response.errorBody()?.string() ?: "Error ${response.code()}"
                Result.failure(Exception("Error de autenticación Imprenta Digital: $errorBody"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error autenticando en Imprenta Digital", e)
            Result.failure(e)
        }
    }

    suspend fun emitirFacturaFiscal(
        sale: Sale,
        items: List<SaleItem>,
        customerEmail: String = "",
        customerPhone: String = "",
        customerAddress: String = "",
        /** 01 factura, 02 nota de credito, 03 nota de debito (codigos de la API). */
        tipoDocumento: String = "01",
        /** Solo para notas 02 y 03: la factura que se acredita o debita. */
        afectada: FacturaAfectada? = null
    ): Result<Map<String, Any>> = withContext(Dispatchers.IO) {
        if (!prefs.isImprentaDigitalEnabled) {
            return@withContext Result.failure(Exception("La integración con Imprenta Digital API está desactivada."))
        }
        if (prefs.imprentaDigitalBaseUrl.isBlank()) {
            return@withContext Result.failure(
                ImprentaRechazada("Configura la URL de la imprenta en Ajustes (por ejemplo https://mi-imprenta.com/api). La emisión queda en espera hasta que la escribas.")
            )
        }

        var token = prefs.imprentaDigitalToken.trim()
        if (token.isBlank()) {
            val authResult = authenticate()
            if (authResult.isFailure) {
                return@withContext Result.failure(authResult.exceptionOrNull() ?: Exception("No se pudo autenticar en Imprenta Digital API"))
            }
            token = prefs.imprentaDigitalToken.trim()
        }

        try {
            val service = getService()
            val authHeader = if (token.startsWith("Bearer ", true)) token else "Bearer $token"

            val dateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.US)
            val timeFormat = SimpleDateFormat("hh:mm:ss a", Locale.US)
            val now = Date(sale.timestamp)
            val fechaStr = dateFormat.format(now)
            // La imprenta exige la hora en 12 horas y en minusculas: "05:45:00 am"
            val horaStr = timeFormat.format(now).lowercase(Locale.US)

            val numeroDoc = sale.fiscalDocNumber.trim()
            if (numeroDoc.isBlank()) {
                return@withContext Result.failure(ImprentaRechazada("La venta no tiene número fiscal asignado."))
            }

            // Nunca se inventa un correo: si el cliente no tiene, la API recibe la lista vacia.
            val finalEmail = customerEmail.trim().ifBlank { sale.customerEmail.trim() }

            val baseTotal = items.sumOf { if (it.isTaxExempt) it.priceUsd * it.quantity else (it.priceUsd / 1.16) * it.quantity }
            val descuento = sale.discountUsd.coerceIn(0.0, baseTotal)
            val factorDescuento = if (baseTotal > 0.0001) ((baseTotal - descuento) / baseTotal).coerceIn(0.0, 1.0) else 1.0

            var baseGravadaBs = 0.0
            var baseExentaBs = 0.0
            var ivaTotalBs = 0.0
            var totalLineasBs = 0.0
            val itemsList = items.mapIndexed { idx, item ->
                val lineNum = (idx + 1).toString()
                val isExempt = item.isTaxExempt
                val taxCode = if (isExempt) "E" else "G"
                val tasaIva = if (isExempt) "0" else "16"
                val baseUnitaria = if (isExempt) item.priceUsd else item.priceUsd / 1.16
                val baseLinea = baseUnitaria * item.quantity
                val baseNeta = baseLinea * factorDescuento
                val descuentoLinea = baseLinea - baseNeta
                val valorIva = if (isExempt) 0.0 else baseNeta * 0.16
                val totalItem = baseNeta + valorIva

                // La imprenta exige los renglones en bolivares, igual que los totales del encabezado.
                val tasa = sale.rateBcv
                val baseUnitariaBs = baseUnitaria * tasa
                val baseLineaBs = baseLinea * tasa
                val baseNetaBs = baseNeta * tasa
                val descuentoLineaBs = descuentoLinea * tasa
                val valorIvaBs = valorIva * tasa
                val totalItemBs = totalItem * tasa
                if (isExempt) baseExentaBs += baseNetaBs else baseGravadaBs += baseNetaBs
                ivaTotalBs += valorIvaBs
                totalLineasBs += totalItemBs

                mapOf(
                    "NumeroLinea" to lineNum,
                    "CodigoCIIU" to "0000",
                    "CodigoPLU" to "PLU${item.productId}",
                    "IndicadorBienoServicio" to "1",
                    "Descripcion" to item.productName.take(200),
                    "Cantidad" to item.quantity.toString(),
                    "UnidadMedida" to "UND",
                    "PrecioUnitario" to String.format(Locale.US, "%.4f", baseUnitariaBs),
                    "DescuentoMonto" to String.format(Locale.US, "%.2f", descuentoLineaBs),
                    "RecargoMonto" to "0.00",
                    "PrecioItem" to String.format(Locale.US, "%.2f", baseNetaBs),
                    "PrecioAntesDescuento" to String.format(Locale.US, "%.2f", baseLineaBs),
                    "CodigoImpuesto" to taxCode,
                    "TasaIVA" to tasaIva,
                    "ValorIVA" to String.format(Locale.US, "%.2f", valorIvaBs),
                    "ValorTotalItem" to String.format(Locale.US, "%.2f", totalItemBs),
                    "InfoAdicionalItem" to emptyList<Any>()
                )
            }

            val totalFiscalBs = totalLineasBs

            // El IGTF va sumado al renglon que lo genera y la suma tiene que dar el total a pagar.
            val armadoFormasPago = construirFormasPagoFiscal(sale, fechaStr, totalFiscalBs)
            if (armadoFormasPago.isFailure) {
                return@withContext Result.failure(
                    armadoFormasPago.exceptionOrNull() ?: Exception("Las formas de pago no cierran con el total.")
                )
            }
            val formasPago = armadoFormasPago.getOrThrow().first
            val totalFormasPagoBs = armadoFormasPago.getOrThrow().second

            val rawDoc = sale.customerDocument.trim()
            val firstChar = rawDoc.firstOrNull()?.uppercaseChar()?.toString().orEmpty()
            val tipoIdentificacion = if (firstChar in listOf("V", "E", "J", "G", "P")) firstChar else "V"
            val numeroIdentificacion = rawDoc.filter { it.isDigit() }.ifBlank { "12345678" }
            val cleanPhone = customerPhone.trim()

            val payload = mapOf(
                "DocumentoElectronico" to mapOf(
                    "Encabezado" to mapOf(
                        "IdentificacionDocumento" to buildMap {
                            put("TipoDocumento", tipoDocumento)
                            put("TipoTransaccion", "01")
                            put("NumeroDocumento", numeroDoc)
                            put("FechaEmision", fechaStr)
                            put("FechaVencimiento", fechaStr)
                            put("HoraEmision", horaStr)
                            put("TipoDePago", "Inmediato")
                            put("Serie", "")
                            put("Sucursal", prefs.imprentaSucursal.ifBlank { "0001" })
                            put("TipoDeVenta", "Interna")
                            put("Moneda", "VES")
                            // Campos del documento afectado: obligatorios en las notas 02 y 03.
                            if (afectada != null) {
                                put("SerieFacturaAfectada", "")
                                put("NumeroFacturaAfectada", afectada.numeroControl)
                                put("FechaFacturaAfectada", afectada.fechaEmision)
                                put("MontoFacturaAfectada", String.format(Locale.US, "%.2f", afectada.montoBs))
                                put("ComentarioFacturaAfectada", afectada.motivo.take(255))
                            }
                        },
                        "Vendedor" to mapOf(
                            "Codigo" to "001",
                            "Nombre" to sale.cashierName.ifBlank { "Cajero" },
                            "NumCajero" to sale.cashRegisterNumber.ifBlank { "01" }
                        ),
                        "Comprador" to mapOf(
                            "TipoIdentificacion" to tipoIdentificacion,
                            "NumeroIdentificacion" to numeroIdentificacion,
                            "RazonSocial" to sale.customerName.ifBlank { "Cliente Consumidor Final" },
                            "Direccion" to customerAddress.trim().ifBlank { "Dirección del Cliente" },
                            "Pais" to "VE",
                            "Notificar" to "Si",
                            "Telefono" to if (cleanPhone.isNotBlank()) listOf(cleanPhone) else emptyList<String>(),
                            "Correo" to if (finalEmail.isBlank()) emptyList<String>() else listOf(finalEmail)
                        ),
                        "Totales" to mapOf(
                            "NroItems" to items.size.toString(),
                            "MontoGravadoTotal" to String.format(Locale.US, "%.2f", baseGravadaBs),
                            "MontoExentoTotal" to String.format(Locale.US, "%.2f", baseExentaBs),
                            "MontoPercibidoTotal" to "0.00",
                            "SubtotalAntesDescuento" to String.format(Locale.US, "%.2f", baseGravadaBs + baseExentaBs),
                            "Subtotal" to String.format(Locale.US, "%.2f", baseGravadaBs + baseExentaBs),
                            "TotalIVA" to String.format(Locale.US, "%.2f", ivaTotalBs),
                            "MontoTotalConIVA" to String.format(Locale.US, "%.2f", totalFiscalBs),
                            "TotalAPagar" to String.format(Locale.US, "%.2f", totalFormasPagoBs),
                            "MontoEnLetras" to montoEnLetras(totalFormasPagoBs, "bolivares"),
                            "ImpuestosSubtotal" to buildList {
                                add(mapOf(
                                    "CodigoTotalImp" to "G",
                                    "AlicuotaImp" to "16.00",
                                    "BaseImponibleImp" to String.format(Locale.US, "%.2f", baseGravadaBs),
                                    "ValorTotalImp" to String.format(Locale.US, "%.2f", ivaTotalBs)
                                ))
                                if (baseExentaBs > 0.004) {
                                    add(mapOf(
                                        "CodigoTotalImp" to "E",
                                        "AlicuotaImp" to "00.00",
                                        "BaseImponibleImp" to String.format(Locale.US, "%.2f", baseExentaBs),
                                        "ValorTotalImp" to "0.00"
                                    ))
                                }
                            },
                            "FormasPago" to formasPago
                        )
                    ),
                    "DetallesItems" to itemsList,
                    "InfoAdicional" to listOf(
                        mapOf("Campo" to "Caja", "Valor" to sale.cashRegisterNumber),
                        mapOf("Campo" to "TasaBCV", "Valor" to sale.rateBcv.toString()),
                        mapOf("Campo" to "IGTF", "Valor" to String.format(Locale.US, "%.2f", sale.igtfBs))
                    )
                )
            )

            @Suppress("UNCHECKED_CAST")
            val payloadFinal = nodosExternosEnCamelCase(payload) as Map<String, Any>

            // Un solo intento de emision con un numero concreto.
            suspend fun emitirConNumero(numero: String): Result<Map<String, Any>> {
                val cuerpoIntento = conNumeroDocumento(payloadFinal, numero) as Map<String, Any>
                var intento = service.emitirDocumento(authHeader, cuerpoIntento)
                if (intento.code() == 401 || intento.code() == 403) {
                    // Token vencido: se pide uno nuevo y se reintenta una sola vez.
                    prefs.imprentaDigitalToken = ""
                    if (authenticate().isSuccess) {
                        val nuevoToken = prefs.imprentaDigitalToken.trim()
                        val nuevoHeader = if (nuevoToken.startsWith("Bearer ", true)) nuevoToken else "Bearer $nuevoToken"
                        intento = service.emitirDocumento(nuevoHeader, cuerpoIntento)
                    }
                }
                val response = intento
                val endpoint = "${prefs.imprentaDigitalBaseUrl.trimEnd('/')}/Emision"
                Log.i(TAG, "Emision numero=$numero endpoint=$endpoint http=${response.code()}")
                if (!response.isSuccessful) {
                    val cuerpoError = response.errorBody()?.string().orEmpty()
                    Log.w(TAG, "Respuesta de error numero=$numero http=${response.code()} cuerpo=$cuerpoError")
                    return@emitirConNumero respuestaFallida(response, cuerpoError)
                }
                val body = response.body() ?: emptyMap()
                Log.i(TAG, "Respuesta numero=$numero http=${response.code()} cuerpo=$body")
                val codigo = codigoDeRespuesta(body)
                val detalle = mensajeDeValidaciones(body)
                return when (clasificarCodigoImprenta(codigo, detalle)) {
                    ResultadoImprenta.DUPLICADO -> {
                        Log.w(TAG, "El numero $numero ya estaba usado (codigo $codigo): $detalle")
                        Result.failure(ImprentaDocumentoDuplicado("El numero $numero ya estaba usado: $detalle"))
                    }
                    ResultadoImprenta.RECHAZADO -> {
                        Log.w(TAG, "La imprenta rechazo el documento con codigo $codigo: $detalle")
                        Result.failure(ImprentaRechazadaFiscal("La imprenta rechazo el documento (codigo $codigo): $detalle"))
                    }
                    ResultadoImprenta.REINTENTABLE -> {
                        Log.w(TAG, "La imprenta no confirmo el documento con codigo $codigo: $detalle")
                        Result.failure(
                            ImprentaSinConfirmar(
                                "La imprenta no confirmo el documento (codigo $codigo): $detalle. Queda pendiente para reintentar."
                            )
                        )
                    }
                    ResultadoImprenta.EMITIDO -> {
                        Log.i(TAG, "Documento fiscal emitido con el numero $numero: $body")
                        Result.success(body)
                    }
                }
            }

            // Se prueban numeros hasta encontrar uno libre. Los intentos fallidos no consumen
            // numero: el numero usado es el que queda guardado en la venta.
            val numerosProbados = mutableListOf<String>()
            var numeroActual = numeroDoc
            if (tipoDocumento != "01") {
                // Las notas llevan su propia numeracion: arrancan en su primer numero, no en el
                // de la factura que afectan. UltimoDocumento y la reserva corrigen el arranque.
                numeroActual = "00000001"
            }

            // Primer numero a probar: el mayor entre el de la venta, el que se configuro en
            // Ajustes y el siguiente al ultimo que emitio la imprenta. Se calcula antes de
            // reservar para pedirle a la nube un numero que no este ya usado: si se pide uno
            // usado, la imprenta lo rechaza por duplicado y el numero queda quemado.
            prefs.imprentaNumeroDesde.trim().let { desde ->
                val cifras = Regex("(\\d+)$").find(numeroActual)?.groupValues?.get(1).orEmpty()
                val desdeNum = Regex("(\\d+)$").find(desde)?.groupValues?.get(1)?.toLongOrNull()
                val actualNum = cifras.toLongOrNull()
                // El campo guarda el ultimo numero conocido, asi que se empieza en el siguiente.
                val desdeSiguiente = desdeNum?.plus(1)
                if (desdeSiguiente != null && actualNum != null && desdeSiguiente > actualNum) {
                    numeroActual = desdeSiguiente.toString().padStart(cifras.length, '0')
                    Log.i(TAG, "Numero de arranque configurado: $numeroActual")
                }
            }
            ultimoNumeroEmitido(tipoDocumento).getOrNull()?.let { ultimo ->
                val cifras = Regex("(\\d+)$").find(numeroActual)?.groupValues?.get(1).orEmpty()
                val ultimoNum = Regex("(\\d+)$").find(ultimo.trim())?.groupValues?.get(1)?.toLongOrNull()
                val actualNum = cifras.toLongOrNull()
                if (ultimoNum != null && actualNum != null && ultimoNum >= actualNum) {
                    val siguiente = (ultimoNum + 1).toString().padStart(cifras.length, '0')
                    Log.i(TAG, "La imprenta va por $ultimo: se arranca en $siguiente")
                    numeroActual = siguiente
                }
            }

            // Con varias cajas el numero se pide a la nube antes de emitir: el contador es
            // compartido y cada reserva es atomica, asi dos cajas no sacan el mismo numero.
            // Se pide "el siguiente despues del ultimo que conocemos", no el numero en si, para
            // que la nube devuelva el mayor entre su contador y este.
            // La emision va sin serie (el documento manda "Serie": ""), asi que el contador
            // compartido se lleva por cuenta + sucursal + tipo de documento.
            val serieFiscal = ""
            val sucursalFiscal = prefs.imprentaSucursal.trim()
            val tipoFiscal = tipoDocumento
            var numeroDeLaNube: Long? = null
            reservaNumero?.let { reserva ->
                val primero = Regex("(\\d+)$").find(numeroActual)?.groupValues?.get(1)?.toLongOrNull() ?: 1L
                val desde = (primero - 1L).coerceAtLeast(0L)
                val reservado = reserva.reservar(serieFiscal, sucursalFiscal, tipoFiscal, desde)
                val numero = reservado.getOrNull()
                if (numero != null) {
                    numeroDeLaNube = numero
                    numeroActual = numeroReservadoComoDocumento(numero, numeroActual)
                    Log.i(TAG, "Se emite con el numero $numeroActual reservado en la nube (pedido desde $desde)")
                } else {
                    Log.w(
                        TAG,
                        "La nube no dio numero (${reservado.exceptionOrNull()?.message}): se sigue con el camino local"
                    )
                }
            }

            var ultimoMotivo = ""
            var resultado: Result<Map<String, Any>>? = null
            try {
            while (numerosProbados.size < MAX_INTENTOS_NUMERO_FISCAL) {
                numerosProbados.add(numeroActual)
                val intentoResultado = emitirConNumero(numeroActual)
                val error = intentoResultado.exceptionOrNull()
                if (intentoResultado.isSuccess) {
                    // El contador local no puede quedar detras del numero que se uso, o la
                    // proxima venta vuelve a chocar.
                    val usadoNum = Regex("(\\d+)$").find(numeroActual)?.groupValues?.get(1)?.toIntOrNull()
                    if (usadoNum != null && usadoNum >= prefs.fiscalNextNumber) {
                        prefs.fiscalNextNumber = usadoNum + 1
                    }
                    // El numero reservado ya se uso: se confirma en la nube para que ninguna
                    // otra caja lo vuelva a pedir.
                    numeroDeLaNube?.let { numero ->
                        reservaNumero?.confirmar(numero, serieFiscal, sucursalFiscal, tipoFiscal)
                    }
                    resultado = Result.success(
                        intentoResultado.getOrThrow() + mapOf(
                            "numeroDocumentoUsado" to numeroActual,
                            "numerosProbados" to numerosProbados.toList()
                        )
                    )
                    break
                }
                if (error is ImprentaDocumentoDuplicado) {
                    ultimoMotivo = error.message.orEmpty()
                    // Con contador en la nube se pide el siguiente en vez de sumar a mano:
                    // otra caja pudo haber reservado justo ese.
                    val reserva = reservaNumero
                    val siguienteEnNube = if (reserva != null) {
                        val desde = Regex("(\\d+)$").find(numeroActual)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                        // Se pasa el numero que acaba de fallar: la nube devuelve el
                        // siguiente libre que ella conozca, no el que sumariamos a mano.
                        val otro = reserva.reservar(serieFiscal, sucursalFiscal, tipoFiscal, desde)
                        otro.getOrNull()
                    } else {
                        null
                    }
                    if (siguienteEnNube != null) {
                        numeroDeLaNube = siguienteEnNube
                        numeroActual = numeroReservadoComoDocumento(siguienteEnNube, numeroActual)
                    } else {
                        numeroActual = siguienteNumeroDocumento(numeroActual)
                    }
                    Log.w(TAG, "Se pasa al numero $numeroActual (probados: ${numerosProbados.joinToString()})")
                    continue
                }
                // Fallo que no fue duplicado: el numero reservado no se emitio, se suelta.
                numeroDeLaNube?.let { numero ->
                    reservaNumero?.devolver(numero, serieFiscal, sucursalFiscal, tipoFiscal)
                }
                resultado = intentoResultado
                break
            }
            } catch (t: Throwable) {
                // Si la emision se corta por red o por timeout, el numero reservado no se uso:
                // se suelta para que la proxima venta lo pueda tomar.
                numeroDeLaNube?.let { numero ->
                    reservaNumero?.devolver(numero, serieFiscal, sucursalFiscal, tipoFiscal)
                }
                throw t
            }
            if (resultado == null) {
                numeroDeLaNube?.let { numero ->
                    reservaNumero?.devolver(numero, serieFiscal, sucursalFiscal, tipoFiscal)
                }
                Result.failure(
                    ImprentaSinConfirmar(
                        "Se probaron ${numerosProbados.joinToString()} numeros de documento y todos estaban usados. " +
                            "La factura queda pendiente para reintentar. Ultimo motivo: $ultimoMotivo"
                    )
                )
            } else {
                resultado!!
            }
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Sin conexión con Imprenta Digital", e)
            Result.failure(ImprentaSinConexion(e.message ?: "Sin conexión con la Imprenta Digital."))
        } catch (e: ConnectException) {
            Log.e(TAG, "No se pudo conectar a Imprenta Digital", e)
            Result.failure(ImprentaSinConexion(e.message ?: "No se pudo conectar con la Imprenta Digital."))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Tiempo de espera agotado en Imprenta Digital", e)
            Result.failure(ImprentaSinConfirmar(e.message ?: "Tiempo de espera agotado."))
        } catch (e: IOException) {
            Log.e(TAG, "Error de E/S en Imprenta Digital", e)
            Result.failure(ImprentaSinConfirmar(e.message ?: "Error de comunicación con la Imprenta Digital."))
        } catch (e: Exception) {
            Log.e(TAG, "Excepción emitiendo factura fiscal en Imprenta Digital", e)
            Result.failure(e)
        }
    }

    /**
     * Emite una nota de credito (02) o de debito (03) sobre una factura ya emitida.
     *
     * Va por el mismo endpoint de emision y con los cinco campos del documento afectado que
     * define el swagger. El numero de la nota sale de su propia numeracion, no del de la factura.
     */
    suspend fun emitirNotaFiscal(
        sale: Sale,
        items: List<SaleItem>,
        tipo: String,
        motivo: String,
        customerEmail: String = "",
        customerPhone: String = "",
        customerAddress: String = ""
    ): Result<Map<String, Any>> {
        if (tipo != TIPO_NOTA_CREDITO && tipo != TIPO_NOTA_DEBITO) {
            return Result.failure(ImprentaRechazada("Tipo de nota inválido: $tipo"))
        }
        if (sale.fiscalControlNumber.isBlank()) {
            return Result.failure(
                ImprentaRechazada(
                    "La factura #${sale.id} no tiene número de control. Primero hay que emitirla: " +
                        "una nota necesita la factura que afecta."
                )
            )
        }
        if (motivo.isBlank()) {
            return Result.failure(ImprentaRechazada("La nota necesita un motivo."))
        }
        val afectada = FacturaAfectada(
            numeroControl = sale.fiscalControlNumber.trim(),
            fechaEmision = fechaDeLaFactura(sale),
            montoBs = if (sale.totalBs > 0.001) sale.totalBs else sale.totalUsd * sale.rateBcv,
            motivo = motivo.trim()
        )
        return emitirFacturaFiscal(
            sale = sale,
            items = items,
            customerEmail = customerEmail,
            customerPhone = customerPhone,
            customerAddress = customerAddress,
            tipoDocumento = tipo,
            afectada = afectada
        )
    }

    /**
     * Registra la retencion de IVA que el cliente aplico sobre una factura ya emitida
     * (POST /api/AplicarRetencion). No emite un documento nuevo.
     */
    suspend fun aplicarRetencionIva(sale: Sale, retencion: RetencionIva): Result<Map<String, Any>> =
        aplicarRetencionDocumento(
            sale = sale,
            endpoint = "AplicarRetencion",
            cuerpoExtra = mapOf(
                "totalRetencion" to mapOf(
                    "totalBaseImponible" to String.format(Locale.US, "%.2f", retencion.baseImponible),
                    "numeroCompRetencion" to retencion.numeroComprobante.trim(),
                    "fechaEmisionCR" to retencion.fechaComprobante.trim(),
                    "totalIVA" to String.format(Locale.US, "%.2f", retencion.totalIva),
                    "totalRetenido" to String.format(Locale.US, "%.2f", retencion.totalRetenido)
                )
            )
        )

    /**
     * Registra la retencion de ISLR que el cliente aplico sobre una factura ya emitida
     * (POST /api/AplicarRetencionISLR).
     */
    suspend fun aplicarRetencionIslr(sale: Sale, retencion: RetencionIslr): Result<Map<String, Any>> =
        aplicarRetencionDocumento(
            sale = sale,
            endpoint = "AplicarRetencionISLR",
            cuerpoExtra = mapOf(
                "detallesRetencionISLR" to mapOf(
                    "numeroCompRetencion" to retencion.numeroComprobante.trim(),
                    "fechaEmisionCR" to retencion.fechaComprobante.trim(),
                    "impuestoRetenido" to String.format(Locale.US, "%.2f", retencion.impuestoRetenido),
                    "rifAgenteRetencion" to retencion.rifAgenteRetencion.trim(),
                    "porcentaje" to String.format(Locale.US, "%.2f", retencion.porcentaje),
                    "codigoOperacion" to retencion.codigoOperacion.trim()
                )
            )
        )

    /** Arma el cuerpo comun de las dos retenciones y llama al endpoint que corresponda. */
    private suspend fun aplicarRetencionDocumento(
        sale: Sale,
        endpoint: String,
        cuerpoExtra: Map<String, Any>
    ): Result<Map<String, Any>> = withContext(Dispatchers.IO) {
        if (!prefs.isImprentaDigitalEnabled) {
            return@withContext Result.failure(Exception("La integración con Imprenta Digital API está desactivada."))
        }
        if (prefs.imprentaDigitalBaseUrl.isBlank()) {
            return@withContext Result.failure(ImprentaRechazada("Configura la URL de la imprenta en Ajustes."))
        }
        val numero = sale.fiscalDocNumber.filter { it.isDigit() }
        if (numero.isBlank() || sale.fiscalControlNumber.isBlank()) {
            return@withContext Result.failure(
                ImprentaRechazada("La factura necesita número de documento y de control para registrar la retención.")
            )
        }
        var token = prefs.imprentaDigitalToken.trim()
        if (token.isBlank()) {
            val auth = authenticate()
            if (auth.isFailure) {
                return@withContext Result.failure(auth.exceptionOrNull() ?: Exception("No se pudo autenticar en Imprenta Digital API"))
            }
            token = prefs.imprentaDigitalToken.trim()
        }
        try {
            val service = getService()
            val header = if (token.startsWith("Bearer ", true)) token else "Bearer $token"
            val cuerpo = buildMap<String, Any> {
                put("serie", "")
                put("tipoDocumento", TIPO_FACTURA)
                put("numeroDocumento", numero)
                put("numeroControl", sale.fiscalControlNumber.trim())
                putAll(cuerpoExtra)
            }
            val response = when (endpoint) {
                "AplicarRetencion" -> service.aplicarRetencion(header, cuerpo)
                else -> service.aplicarRetencionIslr(header, cuerpo)
            }
            Log.i(TAG, "$endpoint numero=$numero http=${response.code()}")
            if (!response.isSuccessful) {
                val errorBody = response.errorBody()?.string().orEmpty()
                Log.w(TAG, "$endpoint rechazado numero=$numero http=${response.code()} cuerpo=$errorBody")
                return@withContext respuestaFallida(response, errorBody)
            }
            val body = response.body() ?: emptyMap()
            val codigo = codigoDeRespuesta(body)
            val detalle = mensajeDeValidaciones(body)
            Log.i(TAG, "$endpoint numero=$numero codigo=$codigo detalle=$detalle")
            if (codigo.isBlank() || codigo == "200" || codigo == "0" || codigo == "00") {
                Result.success(body)
            } else {
                Result.failure(
                    ImprentaRechazadaFiscal("La imprenta no registró la retención (codigo $codigo): $detalle")
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error registrando la retencion", e)
            Result.failure(ImprentaSinConfirmar(e.message ?: "No se pudo confirmar la retención."))
        }
    }

    /**
     * Anula el documento en la imprenta: POST /api/Anular con serie, tipo, numero de documento,
     * motivo, fecha y hora, como los pide el instructivo.
     *
     * Ojo: esto NO reemplaza la nota de credito. El orden documentado es primero la nota y
     * despues la anulacion; el que llama tiene que respetarlo.
     */
    suspend fun anularDocumentoFiscal(sale: Sale, motivo: String): Result<Map<String, Any>> =
        withContext(Dispatchers.IO) {
            if (!prefs.isImprentaDigitalEnabled) {
                return@withContext Result.failure(Exception("La integración con Imprenta Digital API está desactivada."))
            }
            if (prefs.imprentaDigitalBaseUrl.isBlank()) {
                return@withContext Result.failure(ImprentaRechazada("Configura la URL de la imprenta en Ajustes."))
            }
            val numero = sale.fiscalDocNumber.filter { it.isDigit() }
            if (numero.isBlank()) {
                return@withContext Result.failure(ImprentaRechazada("La factura no tiene número de documento fiscal."))
            }
            if (motivo.isBlank()) {
                return@withContext Result.failure(ImprentaRechazada("La anulación necesita un motivo."))
            }
            var token = prefs.imprentaDigitalToken.trim()
            if (token.isBlank()) {
                val auth = authenticate()
                if (auth.isFailure) {
                    return@withContext Result.failure(auth.exceptionOrNull() ?: Exception("No se pudo autenticar en Imprenta Digital API"))
                }
                token = prefs.imprentaDigitalToken.trim()
            }
            try {
                val service = getService()
                val header = if (token.startsWith("Bearer ", true)) token else "Bearer $token"
                val ahora = Date()
                val fecha = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(ahora)
                val hora = SimpleDateFormat("hh:mm:ss a", Locale.US).format(ahora).lowercase(Locale.US)
                val cuerpo = mapOf(
                    "serie" to "",
                    "tipoDocumento" to TIPO_FACTURA,
                    "numeroDocumento" to numero,
                    "motivoAnulacion" to motivo.trim().take(255),
                    "fechaAnulacion" to fecha,
                    "horaAnulacion" to hora
                )
                val response = service.anularDocumento(header, cuerpo)
                val endpoint = "${prefs.imprentaDigitalBaseUrl.trimEnd('/')}/Anular"
                Log.i(TAG, "Anular numero=$numero endpoint=$endpoint http=${response.code()}")
                if (!response.isSuccessful) {
                    val errorBody = response.errorBody()?.string().orEmpty()
                    Log.w(TAG, "Anular rechazado numero=$numero http=${response.code()} cuerpo=$errorBody")
                    return@withContext respuestaFallida(response, errorBody)
                }
                val body = response.body() ?: emptyMap()
                val codigo = codigoDeRespuesta(body)
                val detalle = mensajeDeValidaciones(body)
                Log.i(TAG, "Anular numero=$numero codigo=$codigo detalle=$detalle")
                if (codigo.isBlank() || codigo == "200" || codigo == "0" || codigo == "00") {
                    Result.success(body)
                } else {
                    Result.failure(
                        ImprentaRechazadaFiscal("La imprenta no anuló el documento (codigo $codigo): $detalle")
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error anulando documento fiscal", e)
                Result.failure(ImprentaSinConfirmar(e.message ?: "No se pudo confirmar la anulación."))
            }
        }

    /** Fecha de la factura en dd/MM/yyyy: la que informo la imprenta o, si falta, la de la venta. */
    private fun fechaDeLaFactura(sale: Sale): String {
        val asignada = sale.fiscalAssignedAt.trim()
        val partes = Regex("^(\\d{2}/\\d{2}/\\d{4})").find(asignada)?.groupValues?.get(1)
        if (partes != null) return partes
        return SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(sale.timestamp))
    }

    /**
     * Ultimo documento que la imprenta emitio para la serie y el tipo. Sirve para arrancar la
     * numeracion donde va la imprenta y no desde el numero viejo que tenga guardado la venta.
     */
    /**
     * Deja el contador compartido en [numero] para que la proxima emision arranque ahi.
     * Sirve cuando el contador quedo adelante de la imprenta por pruebas o reservas sin usar.
     */
    suspend fun reiniciarContadorCompartido(numero: Long): Result<Long> = withContext(Dispatchers.IO) {
        val reserva = reservaNumero
            ?: return@withContext Result.failure(Exception("No hay sesión de Supabase para el contador compartido."))
        reserva.reiniciar(numero, "", prefs.imprentaSucursal.trim(), "01")
    }

    suspend fun ultimoNumeroEmitido(tipoDocumento: String = "01"): Result<String> = withContext(Dispatchers.IO) {
        if (!prefs.isImprentaDigitalEnabled) {
            return@withContext Result.failure(Exception("La integración con Imprenta Digital API está desactivada."))
        }
        if (prefs.imprentaDigitalBaseUrl.isBlank()) {
            return@withContext Result.failure(ImprentaRechazada("Configura la URL de la imprenta en Ajustes."))
        }
        var token = prefs.imprentaDigitalToken.trim()
        if (token.isBlank()) {
            val authResult = authenticate()
            if (authResult.isFailure) {
                return@withContext Result.failure(authResult.exceptionOrNull() ?: Exception("No se pudo autenticar en Imprenta Digital API"))
            }
            token = prefs.imprentaDigitalToken.trim()
        }
        try {
            val service = getService()
            val authHeader = if (token.startsWith("Bearer ", true)) token else "Bearer $token"
            val response = service.ultimoDocumento(
                authHeader,
                mapOf("serie" to "", "tipoDocumento" to tipoDocumento)
            )
            Log.i(TAG, "UltimoDocumento http=${response.code()} cuerpo=${response.body() ?: response.errorBody()?.string()}")
            if (!response.isSuccessful) {
                return@withContext Result.failure(Exception("UltimoDocumento respondio HTTP ${response.code()}"))
            }
            val cuerpo = response.body() ?: emptyMap()
            val numero = leerNumeroDeRespuesta(cuerpo)
            if (numero.isBlank()) {
                Result.failure(Exception("UltimoDocumento no devolvio un numero de documento."))
            } else {
                Result.success(numero)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error consultando el ultimo documento emitido", e)
            Result.failure(e)
        }
    }

    /**
     * Busca el primer numero de documento que la imprenta no tenga usado, sin emitir nada.
     * Devuelve el numero libre y la lista de los que se consultaron.
     */
    suspend fun proximoNumeroDisponible(
        desde: String = String.format(Locale.US, "%08d", prefs.fiscalNextNumber.takeIf { it > 0 } ?: 1),
        maxIntentos: Int = MAX_INTENTOS_NUMERO_FISCAL
    ): Result<Pair<String, List<String>>> = withContext(Dispatchers.IO) {
        val consultados = mutableListOf<String>()
        var numero = desde.trim()
        if (numero.isBlank()) {
            return@withContext Result.failure(ImprentaRechazada("No hay numero de documento desde donde empezar."))
        }
        while (consultados.size < maxIntentos) {
            consultados.add(numero)
            val estado = consultarEstadoDocumento(numero)
            if (estado.isFailure) {
                val motivo = estado.exceptionOrNull()?.message.orEmpty()
                return@withContext Result.failure(
                    ImprentaSinConfirmar("No se pudo consultar el numero $numero: $motivo")
                )
            }
            if (estado.getOrNull() == "NO_EXISTE") {
                Log.i(TAG, "Numero disponible: $numero (consultados: ${consultados.joinToString()})")
                return@withContext Result.success(numero to consultados.toList())
            }
            numero = siguienteNumeroDocumento(numero)
        }
        Result.failure(
            ImprentaSinConfirmar(
                "Se consultaron ${consultados.joinToString()} y todos figuran usados en la imprenta."
            )
        )
    }

    /** Traduce una respuesta HTTP fallida de la imprenta al error que corresponde. */
    private fun respuestaFallida(
        response: Response<Map<String, Any>>,
        cuerpoLeido: String? = null
    ): Result<Map<String, Any>> {
        val errorBody = cuerpoLeido ?: response.errorBody()?.string() ?: "Error ${response.code()}"
        Log.w(TAG, "Error emitiendo documento fiscal en Imprenta Digital (${response.code()}): $errorBody")
        return when (response.code()) {
            // Credenciales: no es un rechazo del documento, asi que la factura queda pendiente.
            401, 403 -> Result.failure(
                ImprentaSinConfirmar("La imprenta rechazo las credenciales (HTTP ${response.code()}): $errorBody")
            )
            429 -> Result.failure(
                ImprentaSinConfirmar("La imprenta esta limitando las peticiones (HTTP 429). Se reintentara: $errorBody")
            )
            in 500..599 -> Result.failure(
                ImprentaSinConfirmar("Error del servidor de la imprenta (HTTP ${response.code()}). Se reintentara: $errorBody")
            )
            else -> Result.failure(
                ImprentaRechazadaFiscal("La imprenta rechazo el documento (HTTP ${response.code()}): $errorBody")
            )
        }
    }

    suspend fun consultarEstadoDocumento(
        numeroDocumento: String,
        tipoDocumentoEstado: String = "01"
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!prefs.isImprentaDigitalEnabled) {
            return@withContext Result.failure(Exception("La integración con Imprenta Digital API está desactivada."))
        }
        if (prefs.imprentaDigitalBaseUrl.isBlank()) {
            return@withContext Result.failure(Exception("Configura la URL de la imprenta en Ajustes (por ejemplo https://mi-imprenta.com/api)."))
        }
        val cleanNumber = numeroDocumento.trim()
        if (cleanNumber.isBlank()) {
            return@withContext Result.failure(ImprentaRechazada("La venta no tiene número fiscal asignado."))
        }
        var token = prefs.imprentaDigitalToken.trim()
        if (token.isBlank()) {
            val authResult = authenticate()
            if (authResult.isFailure) {
                return@withContext Result.failure(authResult.exceptionOrNull() ?: Exception("No se pudo autenticar en Imprenta Digital API"))
            }
            token = prefs.imprentaDigitalToken.trim()
        }
        try {
            val service = getService()
            val authHeader = if (token.startsWith("Bearer ", true)) token else "Bearer $token"
            // La API identifica el documento por el numero sin ceros a la izquierda: el ejemplo
            // de la coleccion manda "8" y no "00000008". Con ceros, la consulta no lo encuentra
            // y responde que el numero esta libre aunque este usado.
            val numeroSinCeros = cleanNumber.trimStart('0').ifBlank { "0" }
            val body = mapOf<String, Any>(
                "serie" to "",
                "tipoDocumento" to tipoDocumentoEstado,
                "numeroDocumento" to numeroSinCeros
            )
            val response = service.consultarEstado(authHeader, body)
            when {
                response.isSuccessful -> {
                    val resultado = response.body()?.get("resultado")
                    if (resultado is Map<*, *>) {
                        Result.success("EXISTE")
                    } else {
                        Result.success("NO_EXISTE")
                    }
                }
                response.code() == 400 || response.code() == 404 -> Result.success("NO_EXISTE")
                else -> {
                    val errorBody = response.errorBody()?.string() ?: "Error ${response.code()}"
                    Result.failure(Exception(errorBody))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error consultando estado del documento fiscal $cleanNumber", e)
            Result.failure(e)
        }
    }
}
