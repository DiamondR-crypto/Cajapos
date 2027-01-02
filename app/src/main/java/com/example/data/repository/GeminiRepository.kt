package com.example.data.repository

import com.example.BuildConfig
import com.example.data.local.PreferencesManager
import com.example.data.remote.*
import com.example.ui.navigation.MapaApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Tope de salida para la lectura de facturas: una tabla larga necesita espacio para no cortarse. */
private const val INVOICE_MAX_OUTPUT_TOKENS = 3000

/** Texto devuelto por la IA al leer una factura, con el motivo de cierre de la respuesta. */
data class InvoiceExtractionResponse(
    val jsonText: String,
    val finishReason: String?
) {
    val truncated: Boolean
        get() = finishReason?.uppercase() == "MAX_TOKENS"
}

class GeminiRepository(private val prefs: PreferencesManager? = null) {
    private val service = RetrofitClient.geminiService

    private val quoteItemSchema = PropertySchema(
        type = "OBJECT",
        description = "Producto y cantidad a incluir en el presupuesto",
        properties = mapOf(
            "productName" to PropertySchema(type = "STRING", description = "Nombre o código del producto del inventario"),
            "quantity" to PropertySchema(type = "NUMBER", description = "Cantidad solicitada (por defecto 1)"),
            "customPriceUsd" to PropertySchema(type = "NUMBER", description = "Precio unitario personalizado en USD (opcional)"),
            "useWholesale" to PropertySchema(type = "BOOLEAN", description = "True si el cliente solicita precio al mayor")
        ),
        required = listOf("productName", "quantity")
    )

    private val functionDeclarations: List<FunctionDeclaration> = listOf(
        FunctionDeclaration(
            name = "queryInventory",
            description = "Consulta la información de stock, precios en USD/Bs, precio al mayor y detalles de productos en el inventario.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "productName" to PropertySchema(type = "STRING", description = "Nombre o palabra clave del producto a consultar")
                ),
                required = listOf("productName")
            )
        ),
        FunctionDeclaration(
            name = "queryLowStock",
            description = "Lista los productos que tienen existencias bajas o agotadas (stock <= 5).",
            parameters = null
        ),
        FunctionDeclaration(
            name = "registerNewProduct",
            description = "Prepara el registro de un nuevo producto en el inventario.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "name" to PropertySchema(type = "STRING", description = "Nombre descriptivo del producto"),
                    "code" to PropertySchema(type = "STRING", description = "Código o SKU del producto (opcional)"),
                    "category" to PropertySchema(type = "STRING", description = "Categoría del producto"),
                    "stock" to PropertySchema(type = "NUMBER", description = "Cantidad de existencias"),
                    "costPriceUsd" to PropertySchema(type = "NUMBER", description = "Precio de costo en dólares"),
                    "profitPercentage" to PropertySchema(type = "NUMBER", description = "Porcentaje de ganancia sobre el costo (opcional, ej. 30)"),
                    "priceUsd" to PropertySchema(type = "NUMBER", description = "Precio de venta al detal en dólares"),
                    "wholesalePriceUsd" to PropertySchema(type = "NUMBER", description = "Precio de venta al mayor en dólares (opcional)"),
                    "isRecipe" to PropertySchema(type = "BOOLEAN", description = "True si es receta o servicio"),
                    "isTaxExempt" to PropertySchema(type = "BOOLEAN", description = "True si el producto está exento de IVA")
                ),
                required = listOf("name")
            )
        ),
        FunctionDeclaration(
            name = "updatePendingProduct",
            description = "Modifica o corrige en tiempo real cualquier campo del producto pendiente que se está preparando actualmente.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "name" to PropertySchema(type = "STRING", description = "Nuevo nombre del producto si cambia"),
                    "code" to PropertySchema(type = "STRING", description = "Nuevo código/SKU si cambia"),
                    "category" to PropertySchema(type = "STRING", description = "Nueva categoría si cambia"),
                    "stock" to PropertySchema(type = "NUMBER", description = "Nueva cantidad de existencias"),
                    "costPriceUsd" to PropertySchema(type = "NUMBER", description = "Nuevo precio de costo en USD"),
                    "profitPercentage" to PropertySchema(type = "NUMBER", description = "Nuevo porcentaje de ganancia"),
                    "priceUsd" to PropertySchema(type = "NUMBER", description = "Nuevo precio de venta al detal en USD"),
                    "wholesalePriceUsd" to PropertySchema(type = "NUMBER", description = "Nuevo precio al mayor en USD"),
                    "isRecipe" to PropertySchema(type = "BOOLEAN", description = "Si es receta o servicio"),
                    "isTaxExempt" to PropertySchema(type = "BOOLEAN", description = "Si es exento de IVA")
                )
            )
        ),
        FunctionDeclaration(
            name = "addStock",
            description = "Prepara la adición de existencias a un producto existente en el inventario.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "productName" to PropertySchema(type = "STRING", description = "Nombre del producto"),
                    "quantity" to PropertySchema(type = "NUMBER", description = "Cantidad a sumar"),
                    "costPriceUsd" to PropertySchema(type = "NUMBER", description = "Nuevo precio de costo opcional")
                ),
                required = listOf("productName", "quantity")
            )
        ),
        FunctionDeclaration(
            name = "deleteProduct",
            description = "Prepara la eliminación de un producto del inventario.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "productName" to PropertySchema(type = "STRING", description = "Nombre del producto a eliminar")
                ),
                required = listOf("productName")
            )
        ),
        FunctionDeclaration(
            name = "createQuote",
            description = "Prepara y calcula un presupuesto (cotización) para un cliente con uno o más productos del inventario, sin descontar stock. Permite indicar validez, descuento y teléfono WhatsApp.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "customerName" to PropertySchema(type = "STRING", description = "Nombre del cliente (o 'Consumidor Final')"),
                    "customerDocument" to PropertySchema(type = "STRING", description = "Cédula o RIF del cliente (opcional)"),
                    "customerPhone" to PropertySchema(type = "STRING", description = "Teléfono o WhatsApp del cliente (opcional)"),
                    "items" to PropertySchema(
                        type = "ARRAY",
                        description = "Lista de productos y cantidades para el presupuesto",
                        items = quoteItemSchema
                    ),
                    "validityDays" to PropertySchema(type = "INTEGER", description = "Días de validez del presupuesto (por defecto 7)"),
                    "discountUsd" to PropertySchema(type = "NUMBER", description = "Descuento total en dólares (opcional)"),
                    "notesOrConditions" to PropertySchema(type = "STRING", description = "Observaciones o condiciones del presupuesto")
                ),
                required = listOf("items")
            )
        ),
        FunctionDeclaration(
            name = "updatePendingQuote",
            description = "Modifica o corrige en tiempo real el presupuesto pendiente actual: cambia cliente, teléfono, días de validez, descuento, notas, o agrega/reemplaza/quita productos.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "customerName" to PropertySchema(type = "STRING", description = "Nuevo nombre de cliente"),
                    "customerDocument" to PropertySchema(type = "STRING", description = "Nueva cédula o RIF"),
                    "customerPhone" to PropertySchema(type = "STRING", description = "Nuevo teléfono WhatsApp"),
                    "validityDays" to PropertySchema(type = "INTEGER", description = "Nuevos días de validez"),
                    "discountUsd" to PropertySchema(type = "NUMBER", description = "Nuevo descuento en USD"),
                    "notesOrConditions" to PropertySchema(type = "STRING", description = "Nuevas observaciones o condiciones"),
                    "addItems" to PropertySchema(type = "ARRAY", description = "Productos a agregar o sumar al presupuesto pendiente", items = quoteItemSchema),
                    "replaceItems" to PropertySchema(type = "ARRAY", description = "Lista completa que reemplaza los productos del presupuesto pendiente", items = quoteItemSchema),
                    "removeProductName" to PropertySchema(type = "STRING", description = "Nombre de un producto a quitar del presupuesto")
                )
            )
        ),
        FunctionDeclaration(
            name = "queryQuotes",
            description = "Consulta los presupuestos guardados (por número PRE-XXXXX, cliente o estado) para informar al usuario o abrir su ticket.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "query" to PropertySchema(type = "STRING", description = "Número de presupuesto, nombre del cliente o vacío para listar los últimos")
                )
            )
        ),
        FunctionDeclaration(
            name = "registerCustomer",
            description = "Prepara el registro de un nuevo cliente en el sistema.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "name" to PropertySchema(type = "STRING", description = "Nombre completo del cliente"),
                    "documentId" to PropertySchema(type = "STRING", description = "Cédula o RIF del cliente"),
                    "phone" to PropertySchema(type = "STRING", description = "Número de teléfono / WhatsApp"),
                    "address" to PropertySchema(type = "STRING", description = "Dirección")
                ),
                required = listOf("name")
            )
        ),
        FunctionDeclaration(
            name = "queryCustomers",
            description = "Busca clientes registrados por nombre o cédula/RIF para ver su teléfono y datos.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "query" to PropertySchema(type = "STRING", description = "Nombre o cédula/RIF a buscar")
                ),
                required = listOf("query")
            )
        ),
        FunctionDeclaration(
            name = "queryInvoice",
            description = "Consulta el detalle completo de una factura de venta por su número, incluyendo todos los productos vendidos, cliente y métodos de pago.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "invoiceNumber" to PropertySchema(type = "STRING", description = "Número de la factura a consultar")
                ),
                required = listOf("invoiceNumber")
            )
        ),
        FunctionDeclaration(
            name = "getLastInvoiceDetail",
            description = "Obtiene el detalle completo de la última factura de venta registrada (productos vendidos, cantidades, montos, cliente y método de pago).",
            parameters = null
        ),
        FunctionDeclaration(
            name = "queryInvoicesByDate",
            description = "Consulta y resume las facturas emitidas en una fecha o rango de fechas (ej: 'hoy', 'ayer', 'semana', 'mes', '15/11/2026', o startDate + endDate). Numerará las facturas para poder consultar alguna luego.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "period" to PropertySchema(type = "STRING", description = "Período o fecha: 'hoy', 'ayer', 'semana', 'mes' o fecha dd/MM/yyyy"),
                    "startDate" to PropertySchema(type = "STRING", description = "Fecha inicial dd/MM/yyyy (opcional)"),
                    "endDate" to PropertySchema(type = "STRING", description = "Fecha final dd/MM/yyyy (opcional)")
                )
            )
        ),
        FunctionDeclaration(
            name = "inspectListedInvoice",
            description = "Muestra el detalle completo de productos de una factura específica de la lista devuelta anteriormente (por su posición 1, 2, 3..., número de factura o nombre del cliente).",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "reference" to PropertySchema(type = "STRING", description = "Posición en la lista (ej. '1', '2', 'primera'), número #id o nombre del cliente")
                ),
                required = listOf("reference")
            )
        ),
        FunctionDeclaration(
            name = "queryCasheaStatus",
            description = "Consulta el estado de Cashea: total vendido por Cashea, abonos liquidados, deuda pendiente de Cashea y comisiones descontadas (ingresos no recibidos).",
            parameters = null
        ),
        FunctionDeclaration(
            name = "queryPendingCredits",
            description = "Consulta las cuentas por cobrar / créditos pendientes de clientes con sus saldos adeudados.",
            parameters = null
        ),
        FunctionDeclaration(
            name = "queryExpensesSummary",
            description = "Consulta el resumen de gastos operativos registrados ('hoy', 'mes' o 'todos') agrupados por categoría.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "period" to PropertySchema(type = "STRING", description = "Período: 'hoy', 'mes' o 'todos'")
                )
            )
        ),
        FunctionDeclaration(
            name = "getInventoryValuation",
            description = "Calcula el capital invertido al costo, el valor total de venta del inventario actual, ganancia proyectada y conteo de productos agotados o con bajo stock.",
            parameters = null
        ),
        FunctionDeclaration(
            name = "updateProductPrice",
            description = "Prepara la actualización rápida del precio de venta (y opcionalmente precio al mayor) de un producto existente en el inventario.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "productName" to PropertySchema(type = "STRING", description = "Nombre o código del producto"),
                    "newPriceUsd" to PropertySchema(type = "NUMBER", description = "Nuevo precio de venta al detal en USD"),
                    "newWholesaleUsd" to PropertySchema(type = "NUMBER", description = "Nuevo precio al mayor en USD (opcional)")
                ),
                required = listOf("productName", "newPriceUsd")
            )
        ),
        FunctionDeclaration(
            name = "registerPurchaseInvoice",
            description = "Prepara el registro de una factura de compra a un proveedor.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "supplierName" to PropertySchema(type = "STRING", description = "Nombre del proveedor"),
                    "invoiceNumber" to PropertySchema(type = "STRING", description = "Número de factura del proveedor"),
                    "totalAmount" to PropertySchema(type = "NUMBER", description = "Monto total de la factura en USD"),
                    "description" to PropertySchema(type = "STRING", description = "Detalle breve de la compra")
                ),
                required = listOf("supplierName", "invoiceNumber", "totalAmount")
            )
        ),
        FunctionDeclaration(
            name = "registerExpense",
            description = "Prepara el registro de un gasto operativo del negocio en USD.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "description" to PropertySchema(type = "STRING", description = "Concepto o descripción del gasto"),
                    "amountUsd" to PropertySchema(type = "NUMBER", description = "Monto del gasto en USD"),
                    "category" to PropertySchema(type = "STRING", description = "Categoría del gasto (ej. Servicios, Nómina, Alquiler, Operativo)")
                ),
                required = listOf("description", "amountUsd")
            )
        ),
        FunctionDeclaration(
            name = "updateBcvRate",
            description = "Prepara la actualización manual de la tasa oficial del BCV en Bolívares por Dólar.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "rateBs" to PropertySchema(type = "NUMBER", description = "Nueva tasa BCV en Bolívares por 1 USD")
                ),
                required = listOf("rateBs")
            )
        ),
        FunctionDeclaration(
            name = "checkBcvRate",
            description = "Consulta la tasa de cambio oficial actual del BCV (Bolívares por Dólar).",
            parameters = null
        ),
        FunctionDeclaration(
            name = "getDailySummary",
            description = "Consulta el resumen financiero de ventas, gastos y balance del día actual.",
            parameters = null
        ),
        FunctionDeclaration(
            name = "confirmCurrentAction",
            description = "Confirma y guarda definitivamente en la base de datos la acción pendiente actual (producto, presupuesto, stock, cliente, gasto, factura o tasa) cuando el usuario dice 'sí', 'confirma', 'guárdalo' o 'listo'.",
            parameters = null
        ),
        FunctionDeclaration(
            name = "cancelCurrentAction",
            description = "Cancela y descarta la acción pendiente actual cuando el usuario dice 'no', 'cancela' o 'descarta'.",
            parameters = null
        ),
        FunctionDeclaration(
            name = "buscarEnInternet",
            description = "Busca en internet cuando no tenés el dato: compatibilidades, medidas, especificaciones, precios de mercado, normativas o noticias. Usala una sola vez y solo si la pregunta no es sobre la app ni sobre los datos de la tienda.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "consulta" to PropertySchema(type = "STRING", description = "La consulta concreta, corta, en español")
                ),
                required = listOf("consulta")
            )
        ),
        FunctionDeclaration(
            name = "navigateToModule",
            description = "Navega a una pantalla o módulo específico de la aplicación NOMA Suite.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "module" to PropertySchema(
                        type = "STRING",
                        description = "Pantalla a abrir, por su nombre o su ruta. Pantallas que existen: " +
                            MapaApp.rutas().joinToString(", ") + ". Si piden otra cosa, no existe."
                    )
                ),
                required = listOf("module")
            )
        )
    )

    private val tools = listOf(Tool(functionDeclarations = functionDeclarations))

    fun getEffectiveApiKey(): String {
        val customKey = prefs?.geminiCustomApiKey?.trim().orEmpty()
        if (customKey.isNotBlank()) return customKey
        return BuildConfig.GEMINI_API_KEY.trim()
    }

    fun getEffectiveApiKeyOrNull(): String? {
        val key = getEffectiveApiKey()
        if (key.isBlank() || key.equals("demo", ignoreCase = true) || key.equals("YOUR_API_KEY", ignoreCase = true)) {
            return null
        }
        return key
    }

    fun hasValidApiKey(): Boolean = getEffectiveApiKeyOrNull() != null

    fun getEffectiveModel(): String {
        return "gemini-3.5-flash-lite"
    }

    fun getLiveModel(): String = "models/gemini-live-1"

    fun buildSystemInstruction(
        catalogSummary: String,
        suppliersSummary: String,
        customersSummary: String,
        bcvRate: Double,
        todaySalesSummary: String,
        minProfitMarginPercent: Double? = null,
        pendingActionSummary: String? = null,
        isLiveMode: Boolean = false
    ): String {
        // Stable prefix first (identical across turns to maximize prefix caching)
        val brevityRule = if (isLiveMode) {
            "Responde en máximo 2 oraciones cortas (máximo 25 palabras). Sin listas largas ni formato markdown hablado."
        } else {
            "Responde en máximo 3 oraciones cortas (máximo 40 palabras), salvo que el usuario pida detalle."
        }
        val marginRule = if (minProfitMarginPercent != null && minProfitMarginPercent > 0.0) {
            "- Hay una ganancia mínima configurada de $minProfitMarginPercent%. Si dan costo sin precio de venta en 'registerNewProduct' o 'updatePendingProduct', el sistema lo calcula."
        } else {
            "- Si dan costo sin precio de venta al crear un producto, puedes preparar 'registerNewProduct' con costPriceUsd."
        }
        val staticPrefix = """
            Eres Oli, el asistente comercial de NOMA Suite.
            Responde SIEMPRE 100% en español, directo y sin relleno ni razonamientos en inglés.
            $brevityRule

            REGLAS:
            1. Presupuestos: usa 'createQuote' o 'updatePendingQuote' para cambios.
            2. Productos: usa 'registerNewProduct', 'updateProductPrice' o 'updatePendingProduct'.
            $marginRule
            3. Confirmaciones: "sí/confirma/guárdalo" -> 'confirmCurrentAction'; "no/cancela" -> 'cancelCurrentAction'.
            4. Facturas: 'getLastInvoiceDetail', 'queryInvoicesByDate', 'inspectListedInvoice', 'queryInvoice'.
            5. Finanzas/Inventario: 'queryCasheaStatus', 'queryPendingCredits', 'queryExpensesSummary', 'getInventoryValuation', 'queryLowStock', 'queryInventory', 'queryQuotes', 'queryCustomers', 'addStock', 'registerCustomer', 'registerExpense', 'registerPurchaseInvoice', 'updateBcvRate', 'navigateToModule'.
            6. Pantallas: 'navigateToModule' abre cualquiera de las pantallas del MAPA DE LA APP que va abajo.
            7. Lo que no esta en el mapa no existe: no lo inventes ni lo niegues, deci que no lo encontras y ofrece lo parecido que si este. Nunca mandes al navegador, al menu de Android ni a otro sistema.
            8. Lo que no sabes no lo afirmas: nada de compatibilidades, medidas ni especificaciones de productos sin respaldo. Si no tenes el dato, decilo en una linea y ofrece buscar o preguntar, en vez de suponer.
            9. Si ya diste un dato y despues resulta que no lo tenias, decilo claro en la misma respuesta y explica por que te corregis. Nunca cambies una respuesta a mitad de conversacion sin decir que estas corrigiendo lo anterior.
            10. Si no tenes el dato y la pregunta no es de la app ni de los datos de la tienda, usa 'buscarEnInternet' una vez y responde con lo que encuentres. Si la busqueda tampoco lo resuelve, decilo en una linea.
            11. NUNCA inventes un numero del negocio. Ventas, facturas, totales, stock, clientes y deudas se contestan solo con lo que devuelva una consulta. Si no consultaste, no hay numero: deci que no podes verlo.
            12. Si la consulta devuelve cero, distingui "no hay movimientos en ese periodo" de "no pude consultar". Nunca digas cero cuando en realidad no pudiste leer la base.
            13. Los totales van con su periodo y su moneda, en dolares y en bolivares, como los muestra la pantalla de Facturas.
        """.trimIndent()

        // Dynamic block ALWAYS at the end
        val pendingBlock = if (!pendingActionSummary.isNullOrBlank()) {
            "ACCIÓN PENDIENTE: $pendingActionSummary"
        } else {
            "ACCIÓN PENDIENTE: Ninguna."
        }

        val dynamicTail = buildString {
            appendLine()
            appendLine("CONTEXTO ACTUAL:")
            appendLine("Tasa BCV: $bcvRate Bs/USD")
            appendLine(pendingBlock)
            if (todaySalesSummary.isNotBlank()) appendLine("Resumen día: $todaySalesSummary")
            if (catalogSummary.isNotBlank()) {
                appendLine("Inventario relevante:")
                appendLine(catalogSummary)
            }
            if (customersSummary.isNotBlank()) {
                appendLine("Clientes:")
                appendLine(customersSummary)
            }
            if (suppliersSummary.isNotBlank()) {
                appendLine("Proveedores:")
                appendLine(suppliersSummary)
            }
        }.trimEnd()

        // El mapa se arma del codigo (pantallas + catalogo de acciones) y es igual entre turnos, asi
        // que va pegado al prefijo estable y no rompe el cache.
        return staticPrefix + "\n" + MapaApp.texto() + "\n" + dynamicTail
    }

    fun getToolDeclarationsJson(): JSONArray {
        val arr = JSONArray()
        functionDeclarations.forEach { decl ->
            val fnJson = JSONObject().apply {
                put("name", decl.name)
                put("description", decl.description)
                decl.parameters?.let { params ->
                    put("parameters", functionParametersToJson(params))
                }
            }
            arr.put(fnJson)
        }
        return arr
    }

    private fun functionParametersToJson(params: FunctionParameters): JSONObject {
        val obj = JSONObject()
        obj.put("type", params.type)
        val propsObj = JSONObject()
        params.properties?.forEach { (k, schema) ->
            propsObj.put(k, propertySchemaToJson(schema))
        }
        obj.put("properties", propsObj)
        if (!params.required.isNullOrEmpty()) {
            obj.put("required", JSONArray(params.required))
        }
        return obj
    }

    private fun propertySchemaToJson(schema: PropertySchema): JSONObject {
        val obj = JSONObject()
        obj.put("type", schema.type)
        schema.description?.let { obj.put("description", it) }
        schema.items?.let { obj.put("items", propertySchemaToJson(it)) }
        schema.properties?.let { nestedProps ->
            val nestedObj = JSONObject()
            nestedProps.forEach { (k, v) -> nestedObj.put(k, propertySchemaToJson(v)) }
            obj.put("properties", nestedObj)
        }
        if (!schema.required.isNullOrEmpty()) {
            obj.put("required", JSONArray(schema.required))
        }
        return obj
    }

    private fun buildSanitizedContents(
        conversationHistory: List<Pair<String, String>>,
        userPrompt: String
    ): MutableList<Content> {
        val contents = mutableListOf<Content>()
        conversationHistory.takeLast(4).forEach { (role, text) ->
            val trimmedText = text.trim().take(240)
            if (trimmedText.isBlank()) return@forEach
            val normalizedRole = if (role == "USER") "user" else "model"
            if (contents.isEmpty() && normalizedRole == "model") return@forEach
            val last = contents.lastOrNull()
            if (last != null && last.role == normalizedRole) {
                val combined = (last.parts.mapNotNull { it.text } + trimmedText).joinToString("\n").take(480)
                contents[contents.lastIndex] = Content(role = normalizedRole, parts = listOf(Part(text = combined)))
            } else {
                contents.add(Content(role = normalizedRole, parts = listOf(Part(text = trimmedText))))
            }
        }
        val cleanPrompt = userPrompt.trim()
        val last = contents.lastOrNull()
        if (last == null || last.role != "user") {
            contents.add(Content(role = "user", parts = listOf(Part(text = cleanPrompt))))
        } else if (last.parts.firstOrNull()?.text != cleanPrompt) {
            val combined = (last.parts.mapNotNull { it.text } + cleanPrompt).joinToString("\n")
            contents[contents.lastIndex] = Content(role = "user", parts = listOf(Part(text = combined)))
        }
        return contents
    }

    private fun toFriendlySpanishError(e: Exception): String {
        return when (e) {
            is retrofit2.HttpException -> when (e.code()) {
                429 -> "El servicio de IA está ocupado en este momento. Intenta en unos segundos."
                401, 403 -> "No se pudo validar el acceso al asistente en línea."
                503, 502, 504 -> "El servicio de IA no responde temporalmente. Puedes seguir usando el modo local."
                else -> "No pude completar tu consulta en línea. Puedes intentar de nuevo."
            }
            is java.net.UnknownHostException,
            is java.net.ConnectException,
            is java.net.SocketTimeoutException -> "Sin conexión al asistente en línea. Modo local disponible."
            else -> "No pude completar tu consulta en este momento. Intenta nuevamente."
        }
    }

    private suspend fun generateWithModelFallback(
        apiKey: String,
        primaryModel: String,
        contents: List<Content>,
        systemInstructionText: String? = null,
        useTools: Boolean = false,
        customTools: List<Tool>? = null,
        maxOutputTokens: Int = 220,
        temperature: Double = 0.2,
        responseMimeType: String? = null,
        responseSchema: PropertySchema? = null
    ): GenerateContentResponse {
        val model = getEffectiveModel()
        val requestTools = customTools ?: if (useTools) tools else null
        val request = GenerateContentRequest(
            contents = contents,
            systemInstruction = systemInstructionText?.takeIf { it.isNotBlank() }?.let {
                Content(role = "system", parts = listOf(Part(text = it)))
            },
            tools = requestTools,
            generationConfig = GenerationConfig(
                maxOutputTokens = maxOutputTokens,
                temperature = temperature,
                responseMimeType = responseMimeType,
                responseSchema = responseSchema
            )
        )
        return try {
            service.generateContent(
                model = model,
                apiKey = apiKey,
                request = request
            )
        } catch (e: retrofit2.HttpException) {
            if (e.code() == 429 || e.code() == 503) {
                delay(800L)
                service.generateContent(
                    model = model,
                    apiKey = apiKey,
                    request = request
                )
            } else {
                throw e
            }
        }
    }

    suspend fun searchWeb(
        userPrompt: String,
        bcvRate: Double
    ): AssistantApiResponse = withContext(Dispatchers.IO) {
        val apiKey = getEffectiveApiKeyOrNull()
            ?: return@withContext AssistantApiResponse.Error("El asistente en línea no está configurado en este equipo.")

        val systemInstructionText = "Eres Oli, asistente de NOMA Suite. Responde en español en máximo 3 oraciones cortas (40 palabras). Tasa BCV: $bcvRate Bs/USD. Usa información actualizada de la búsqueda web e indica la fuente de forma breve."
        val contents = listOf(Content(role = "user", parts = listOf(Part(text = userPrompt.trim()))))

        try {
            val response = generateWithModelFallback(
                apiKey = apiKey,
                primaryModel = getEffectiveModel(),
                contents = contents,
                systemInstructionText = systemInstructionText,
                useTools = false,
                customTools = listOf(Tool(functionDeclarations = null, googleSearch = emptyMap())),
                maxOutputTokens = 220,
                temperature = 0.2
            )
            val candidate = response.candidates?.firstOrNull()
            val reply = candidate?.content?.parts
                ?.mapNotNull { it.text }
                ?.joinToString("\n")
                ?.trim()
                .orEmpty()
            val sources = candidate?.groundingMetadata?.groundingChunks
                .orEmpty()
                .mapNotNull { it.web }
                .filter { !it.uri.isNullOrBlank() }
                .distinctBy { it.uri }
                .take(3)
            val sourcesSuffix = if (sources.isNotEmpty()) {
                "\n\nFuentes: " + sources.joinToString(" • ") { s ->
                    val label = s.title?.takeIf { it.isNotBlank() } ?: "Ver enlace"
                    "$label (${s.uri})"
                }
            } else ""
            if (reply.isNotBlank()) {
                AssistantApiResponse.Message(reply + sourcesSuffix)
            } else {
                AssistantApiResponse.Message("No encontré resultados claros en la web para esa consulta.")
            }
        } catch (e: Exception) {
            AssistantApiResponse.Error(toFriendlySpanishError(e))
        }
    }

    suspend fun processAssistantPrompt(
        userPrompt: String,
        catalogSummary: String,
        suppliersSummary: String,
        customersSummary: String = "",
        bcvRate: Double,
        todaySalesSummary: String = "",
        minProfitMarginPercent: Double? = null,
        pendingActionSummary: String? = null,
        conversationHistory: List<Pair<String, String>> = emptyList(),
        onReadOnlyToolCall: (suspend (name: String, args: Map<String, Any>) -> Map<String, Any>?)? = null
    ): AssistantApiResponse = withContext(Dispatchers.IO) {
        val apiKey = getEffectiveApiKeyOrNull()
            ?: return@withContext AssistantApiResponse.Error("El asistente en línea no está configurado en este equipo.")

        val model = getEffectiveModel()
        val systemInstructionText = buildSystemInstruction(
            catalogSummary = catalogSummary,
            suppliersSummary = suppliersSummary,
            customersSummary = customersSummary,
            bcvRate = bcvRate,
            todaySalesSummary = todaySalesSummary,
            minProfitMarginPercent = minProfitMarginPercent,
            pendingActionSummary = pendingActionSummary
        )

        val contents = buildSanitizedContents(conversationHistory, userPrompt)

        try {
            // Hard cap: max 2 calls per turn (1 with tools + optional 1 with read-only function response)
            val firstResponse = generateWithModelFallback(
                apiKey = apiKey,
                primaryModel = model,
                contents = contents,
                systemInstructionText = systemInstructionText,
                useTools = true,
                maxOutputTokens = 220,
                temperature = 0.2
            )

            val firstParts = firstResponse.candidates?.firstOrNull()?.content?.parts.orEmpty()
            val functionCallPart = firstParts.firstOrNull { it.functionCall != null }

            if (functionCallPart?.functionCall != null) {
                val call = functionCallPart.functionCall
                val args = call.args ?: emptyMap()
                val readResult = onReadOnlyToolCall?.invoke(call.name, args)
                if (readResult != null) {
                    contents.add(Content(role = "model", parts = listOf(Part(functionCall = call))))
                    contents.add(
                        Content(
                            role = "user",
                            parts = listOf(
                                Part(
                                    functionResponse = FunctionResponse(
                                        name = call.name,
                                        response = readResult
                                    )
                                )
                            )
                        )
                    )
                    val secondResponse = generateWithModelFallback(
                        apiKey = apiKey,
                        primaryModel = model,
                        contents = contents,
                        systemInstructionText = systemInstructionText,
                        useTools = false,
                        maxOutputTokens = 220,
                        temperature = 0.2
                    )
                    val secondReply = secondResponse.candidates?.firstOrNull()?.content?.parts
                        ?.mapNotNull { it.text }
                        ?.joinToString("\n")
                        ?.trim()
                        .orEmpty()
                    return@withContext AssistantApiResponse.Message(
                        secondReply.ifBlank { "No pude resumir el resultado. Intenta reformular tu consulta." }
                    )
                } else {
                    return@withContext AssistantApiResponse.Function(call.name, args)
                }
            } else {
                val reply = firstParts.mapNotNull { it.text }.joinToString("\n").trim()
                return@withContext AssistantApiResponse.Message(
                    reply.ifBlank { "No pude generar una respuesta clara. ¿Puedes darme más detalle?" }
                )
            }
        } catch (e: Exception) {
            return@withContext AssistantApiResponse.Error(toFriendlySpanishError(e))
        }
    }

    /**
     * Fallback llamado cuando Gemini sugiere una función que el sistema no reconoce.
     */
    suspend fun interpretUserMessageFallback(
        userPrompt: String,
        unrecognizedToolName: String? = null,
        unrecognizedArgs: Map<String, Any> = emptyMap(),
        catalogSummary: String,
        suppliersSummary: String,
        customersSummary: String = "",
        bcvRate: Double,
        todaySalesSummary: String = "",
        minProfitMarginPercent: Double? = null,
        pendingActionSummary: String? = null,
        conversationHistory: List<Pair<String, String>> = emptyList()
    ): AssistantApiResponse = withContext(Dispatchers.IO) {
        val apiKey = getEffectiveApiKeyOrNull()
            ?: return@withContext AssistantApiResponse.Error("El asistente en línea no está configurado en este equipo.")

        val model = getEffectiveModel()
        val baseInstruction = buildSystemInstruction(
            catalogSummary = catalogSummary,
            suppliersSummary = suppliersSummary,
            customersSummary = customersSummary,
            bcvRate = bcvRate,
            todaySalesSummary = todaySalesSummary,
            minProfitMarginPercent = minProfitMarginPercent,
            pendingActionSummary = pendingActionSummary
        )
        val extraHint = if (!unrecognizedToolName.isNullOrBlank()) {
            "\n\nNOTA: Responde directamente en texto corto en español usando los datos disponibles."
        } else {
            "\n\nNOTA: Responde directamente en texto corto en español."
        }

        try {
            val response = generateWithModelFallback(
                apiKey = apiKey,
                primaryModel = model,
                contents = buildSanitizedContents(conversationHistory, userPrompt),
                systemInstructionText = baseInstruction + extraHint,
                useTools = false,
                maxOutputTokens = 220,
                temperature = 0.2
            )
            val reply = response.candidates?.firstOrNull()?.content?.parts
                ?.mapNotNull { it.text }
                ?.joinToString("\n")
                ?.trim()
                .orEmpty()
            if (reply.isNotBlank()) {
                AssistantApiResponse.Message(reply)
            } else {
                AssistantApiResponse.Message("Cuéntame un poco más sobre lo que necesitas para poder ayudarte.")
            }
        } catch (e: Exception) {
            AssistantApiResponse.Error(toFriendlySpanishError(e))
        }
    }

    suspend fun testGeminiConnection(apiKey: String, model: String): Result<String> = withContext(Dispatchers.IO) {
        val keyToTest = apiKey.ifBlank { BuildConfig.GEMINI_API_KEY.trim() }
        if (keyToTest.isBlank() || keyToTest.equals("demo", ignoreCase = true)) {
            return@withContext Result.failure(Exception("Clave API de Gemini vacía o de demostración."))
        }

        val request = GenerateContentRequest(
            contents = listOf(
                Content(role = "user", parts = listOf(Part(text = "Di exactamente 'OK_GEMINI_ONLINE' si estás activo.")))
            )
        )

        try {
            val response = service.generateContent(
                model = model.ifBlank { "gemini-3.5-flash-lite" },
                apiKey = keyToTest,
                request = request
            )
            val text = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text.orEmpty()
            if (text.isNotBlank()) {
                Result.success("Conexión exitosa con $model.")
            } else {
                Result.failure(Exception("Respuesta vacía de Gemini."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private val invoiceItemSchema = PropertySchema(
        type = "OBJECT",
        description = "Un renglón de la tabla de la factura",
        properties = mapOf(
            "code" to PropertySchema(type = "STRING", description = "Código o referencia del artículo tal como está impreso. Vacío si no tiene."),
            "name" to PropertySchema(type = "STRING", description = "Nombre del producto, unido en una sola frase si venía partido o repetido en dos columnas."),
            "quantity" to PropertySchema(type = "NUMBER", description = "Cantidad comprada, solo el número (5 para '5.00 Unid.')"),
            "unitCostUsd" to PropertySchema(type = "NUMBER", description = "Precio o costo unitario en la moneda de la factura"),
            "lineTotalUsd" to PropertySchema(type = "NUMBER", description = "Subtotal del renglón (cantidad por precio unitario, menos descuento)"),
            "isTaxExempt" to PropertySchema(type = "BOOLEAN", description = "True si el renglón está marcado como exento")
        ),
        required = listOf("name", "quantity", "unitCostUsd", "lineTotalUsd")
    )

    private val invoiceExtractionSchema = PropertySchema(
        type = "OBJECT",
        properties = mapOf(
            "supplierName" to PropertySchema(type = "STRING", description = "Nombre o razón social del proveedor emisor, no el cliente ni el comprador"),
            "supplierRif" to PropertySchema(type = "STRING", description = "RIF del emisor (el proveedor), con guiones: J-29693692-7. Nunca el RIF del cliente"),
            "customerRif" to PropertySchema(type = "STRING", description = "RIF o C.I. del cliente o comprador, tal como está impreso. Vacío si no aparece"),
            "invoiceNumber" to PropertySchema(type = "STRING", description = "Número de factura o comprobante"),
            "currency" to PropertySchema(type = "STRING", description = "USD o VES según la moneda impresa"),
            "subtotalAmount" to PropertySchema(type = "NUMBER", description = "Subtotal impreso antes de impuestos"),
            "hasIva" to PropertySchema(type = "BOOLEAN", description = "True si la factura desglosa IVA"),
            "ivaPercentage" to PropertySchema(type = "NUMBER", description = "Porcentaje de IVA impreso"),
            "ivaAmount" to PropertySchema(type = "NUMBER", description = "Monto de IVA impreso"),
            "totalAmountUsd" to PropertySchema(type = "NUMBER", description = "Total impreso, solo si la línea TOTAL se ve completa en la imagen. Si no se ve, omite este campo."),
            "totalAmountPrinted" to PropertySchema(type = "STRING", description = "El total copiado carácter por carácter como está impreso, con sus puntos y comas, por ejemplo 242.430,80. Sin símbolo de moneda"),
            "subtotalAmountPrinted" to PropertySchema(type = "STRING", description = "El subtotal copiado carácter por carácter como está impreso, por ejemplo 255.150,30"),
            "exchangeRatePrinted" to PropertySchema(type = "STRING", description = "La tasa BCV impresa en la factura, copiada como está, por ejemplo 949,22. Vacío si la factura no la trae"),
            "items" to PropertySchema(type = "ARRAY", description = "Renglones de producto de la tabla", items = invoiceItemSchema),
            "dudas" to PropertySchema(
                type = "ARRAY",
                description = "Renglones o datos que no se pudieron leer con certeza y por eso no se incluyeron en items",
                items = PropertySchema(type = "STRING")
            )
        ),
        required = listOf("supplierName", "invoiceNumber", "currency", "items")
    )

    private fun buildInvoiceExtractionPrompt(
        ocrRawText: String,
        suppliersSummary: String,
        catalogSummary: String,
        hasImage: Boolean
    ): String {
        val sourceLabel = if (hasImage) {
            "Analiza la imagen de esta factura de compra junto con el texto OCR extraído en dispositivo."
        } else {
            "Analiza este texto OCR extraído de una factura de compra."
        }
        return """
            $sourceLabel

            Devuelve ÚNICAMENTE un objeto JSON válido con esta estructura exacta:
            {"supplierName":"","invoiceNumber":"","currency":"USD","subtotalAmount":0.00,"hasIva":false,"ivaPercentage":0.0,"ivaAmount":0.00,"totalAmountUsd":0.00,"items":[{"code":"","name":"","quantity":1.0,"unitCostUsd":0.00,"lineTotalUsd":0.00,"isTaxExempt":false}],"dudas":[]}

            REGLA DE ORO: es preferible devolver menos renglones que inventar uno. Si un renglón no se puede leer con certeza, NO lo incluyas en "items" y descríbelo en "dudas".

            CÓMO LEER LA TABLA:
            1. IGNORA la fila de encabezados de la tabla (Cantidad, Código, Bien/Servicio, Detalle, Precio, % desc, Desc, Subtotal y similares). No es un producto.
            2. IGNORA los datos de la cabecera del documento: fecha, vencimiento, cliente, RIF o C.I., teléfono, estado, bodega, dirección. Un dato como "Vencimiento: 0 días" no es un producto.
            3. CÓDIGO: la columna Código, Referencia o SKU va en "code", tal como está impresa (por ejemplo 002215). Un código NUNCA es precio ni cantidad.
            4. NOMBRE: el nombre puede venir repetido en dos columnas (Bien/Servicio y Detalle) o partido en varias líneas dentro de la misma celda. Únelo en un solo nombre, sin duplicar palabras ni repetir el nombre dos veces.
            5. CANTIDAD: viene como "5.00 Unid." o "2,00 UND". Usa solo el número.
            6. PRECIO: un precio puede venir partido en dos líneas (11.000 y debajo 000). Junta las partes. Si el precio unitario multiplicado por la cantidad no da el subtotal del renglón, usa subtotal dividido entre cantidad como precio unitario.
            7. COLUMNAS QUE NO SON MONTO: Ret IR, ReteFuente, % desc y Desc suelen venir vacías o en cero. Si están vacías o en cero, ignóralas. Si traen un descuento real, resta el descuento del subtotal del renglón.
            8. Cada fila de la tabla es un ítem. Si el mismo código aparece en dos filas, son dos ítems distintos: consérvalos.
            9. No metas líneas de SUBTOTAL, BASE IMPONIBLE, EXENTO, IVA, DESCUENTO, RETENCIÓN o TOTAL dentro de "items".

            REGLAS DE DATOS:
            10. PROVEEDOR: nombre o razón social del emisor, no el del cliente ni el comprador.
            11. MONEDA: no conviertas monedas. Devuelve los montos en la moneda impresa ('USD' o 'VES') e indícala en "currency". Usa punto decimal.
            12. IVA: si la factura desglosa IVA, "hasIva": true con su porcentaje y su monto. Si un ítem trae marca (E), * o EXENTO, "isTaxExempt": true.
            13. CATÁLOGO: si un producto coincide claramente con uno del catálogo, usa el nombre del catálogo. Si no coincide con seguridad, deja el nombre tal como está impreso. Si el proveedor coincide con uno registrado, usa su nombre exacto.
            14. CUADRE: al final verifica que la suma de lineTotalUsd de los ítems coincida con el total impreso, o con el subtotal si el IVA va aparte. Si no coincide, revisa los renglones antes de responder; si aun así no coincide, indícalo en "dudas".
            15. TOTAL: copia el número de la línea "TOTAL" impresa SOLO si esa línea se ve completa en la imagen. Si no se ve, omite el campo totalAmountUsd. NUNCA sumes los renglones para rellenar este campo: la app lo calcula sola.

            NÚMEROS ESCRITOS A LA VENEZOLANA:
            16. En una factura venezolana el punto separa miles y la coma separa decimales: "242.430,80" son doscientos cuarenta y dos mil cuatrocientos treinta bolívares con ochenta, NO 242,43. "1.234,56" es mil doscientos treinta y cuatro con cincuenta y seis. En las facturas en dólares es al revés: "1,234.56".
            17. En totalAmountPrinted y subtotalAmountPrinted copia el número tal cual está impreso, sin agregar ni quitar puntos ni comas y sin símbolo de moneda. Es lo que la app usa para no equivocarse de escala.
            18. En totalAmountUsd y subtotalAmount escribe el mismo monto ya convertido a número con punto decimal: 242430.80. Nunca 242.43.

            RIF:
            19. El RIF del emisor está arriba, junto al nombre o al logo del proveedor. El RIF del cliente está en el bloque de datos del comprador, junto a "Razón Social" o "Cliente". supplierRif es SIEMPRE el del emisor; el del cliente va en customerRif y no se usa como proveedor.

            TASA:
            20. Si la factura imprime la tasa del BCV (por ejemplo "Equivalente a la tasa BCV 949,22"), cópiala en exchangeRatePrinted. Esa es la tasa del día de emisión y manda sobre la del día del escaneo. Si la factura no la trae, deja el campo vacío.

            PROVEEDORES REGISTRADOS:
            $suppliersSummary

            CATÁLOGO ACTUAL (muestra):
            $catalogSummary

            TEXTO OCR DETECTADO EN DISPOSITIVO:
            ${ocrRawText.ifBlank { "(Sin texto OCR previo; leer directamente de la imagen)" }}
        """.trimIndent()
    }

    suspend fun extractPurchaseInvoiceFromImage(
        imageBase64: String,
        ocrRawText: String,
        suppliersSummary: String,
        catalogSummary: String
    ): Result<InvoiceExtractionResponse> = withContext(Dispatchers.IO) {
        val apiKey = getEffectiveApiKeyOrNull()
            ?: return@withContext Result.failure(Exception("No hay clave API de Gemini configurada."))

        val model = getEffectiveModel()
        val prompt = buildInvoiceExtractionPrompt(
            ocrRawText = ocrRawText,
            suppliersSummary = suppliersSummary,
            catalogSummary = catalogSummary,
            hasImage = imageBase64.isNotBlank()
        )

        val parts = mutableListOf(Part(text = prompt))
        if (imageBase64.isNotBlank()) {
            parts.add(Part(inlineData = InlineData(mimeType = "image/jpeg", data = imageBase64)))
        }
        val systemText = "Eres un especialista contable en lectura de facturas comerciales. Devuelve estrictamente el JSON pedido, en español."

        try {
            val response = requestInvoiceExtraction(
                apiKey = apiKey,
                model = model,
                parts = parts,
                systemText = systemText
            )
            Result.success(response)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun preProcessAndExtractPurchaseInvoiceFromText(
        ocrRawText: String,
        suppliersSummary: String,
        catalogSummary: String
    ): Result<InvoiceExtractionResponse> = withContext(Dispatchers.IO) {
        val apiKey = getEffectiveApiKeyOrNull()
            ?: return@withContext Result.failure(Exception("No hay clave API de Gemini configurada."))
        if (ocrRawText.isBlank()) {
            return@withContext Result.failure(Exception("El texto OCR está vacío."))
        }

        val model = getEffectiveModel()
        val prompt = buildInvoiceExtractionPrompt(
            ocrRawText = ocrRawText,
            suppliersSummary = suppliersSummary,
            catalogSummary = catalogSummary,
            hasImage = false
        )
        val systemText = "Eres un especialista contable en lectura de facturas comerciales. Devuelve estrictamente el JSON pedido, en español."

        try {
            val response = requestInvoiceExtraction(
                apiKey = apiKey,
                model = model,
                parts = listOf(Part(text = prompt)),
                systemText = systemText
            )
            Result.success(response)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Pide la lectura de la factura con salida JSON estructurada y un tope de tokens suficiente
     * para una tabla larga. Si el modelo rechaza el esquema, reintenta una vez sin él.
     * Devuelve el texto y el motivo de cierre (finishReason) para detectar respuestas cortadas.
     */
    private suspend fun requestInvoiceExtraction(
        apiKey: String,
        model: String,
        parts: List<Part>,
        systemText: String
    ): InvoiceExtractionResponse {
        val contents = listOf(Content(role = "user", parts = parts))
        val response = try {
            generateWithModelFallback(
                apiKey = apiKey,
                primaryModel = model,
                contents = contents,
                systemInstructionText = systemText,
                useTools = false,
                maxOutputTokens = INVOICE_MAX_OUTPUT_TOKENS,
                temperature = 0.1,
                responseMimeType = "application/json",
                responseSchema = invoiceExtractionSchema
            )
        } catch (e: retrofit2.HttpException) {
            if (e.code() == 400) {
                generateWithModelFallback(
                    apiKey = apiKey,
                    primaryModel = model,
                    contents = contents,
                    systemInstructionText = systemText,
                    useTools = false,
                    maxOutputTokens = INVOICE_MAX_OUTPUT_TOKENS,
                    temperature = 0.1
                )
            } else {
                throw e
            }
        }

        val candidate = response.candidates?.firstOrNull()
        val text = candidate?.content?.parts
            ?.mapNotNull { it.text }
            ?.joinToString("\n")
            ?.trim()
            .orEmpty()
        val finishReason = candidate?.finishReason
        if (text.isBlank()) {
            throw Exception("La IA no devolvió contenido al leer la factura (motivo: ${finishReason ?: "desconocido"}).")
        }
        return InvoiceExtractionResponse(jsonText = text, finishReason = finishReason)
    }

    private fun buildPosTicketExtractionPrompt(ocrRawText: String, hasImage: Boolean): String {
        val intro = if (hasImage) {
            "Analiza la imagen de este ticket/voucher de punto de venta (POS bancario) y pre-procesa primero el texto OCR de apoyo para asignar con exactitud qué dato va en cada campo."
        } else {
            "Pre-procesa este texto OCR crudo de un ticket/voucher de punto de venta (POS bancario) y asigna con exactitud qué dato va en cada campo."
        }
        return """
            $intro
            Extrae ÚNICAMENTE un objeto JSON válido (sin markdown ni texto adicional) con esta estructura exacta:
            {
              "transactionDateTime": "dd/MM/yyyy HH:mm (fecha y hora impresa en el ticket)",
              "receiptNumber": "Número de recibo o ticket (ej. 000123)",
              "referenceNumber": "Número de referencia / trace / STAN (ej. 004512)",
              "approvalNumber": "Número de aprobación / autorización (ej. 849201)",
              "maskedCardNumber": "Número de tarjeta enmascarado tal como aparece (ej. 4512********8901 o **** 8901)",
              "operationType": "Tipo de operación (COMPRA, COMPRA DÉBITO, COMPRA CRÉDITO, ANULACIÓN, DEVOLUCIÓN)",
              "totalAmount": 0.00,
              "currency": "VES o USD (VES si está en Bs./Bs.S/Bolívares, USD si está en $ o Dólares)",
              "transactionStatus": "APROBADA, RECHAZADA, ANULADA o PENDIENTE",
              "bankOrTerminal": "Nombre del banco / adquirente o ID del terminal si aparece"
            }

            REGLAS DE PRE-PROCESAMIENTO:
            1. Corrige errores comunes de OCR entre dígitos y letras (O/0, l/1, B/8) y distingue claramente Recibo vs Referencia/Trace vs Aprobación vs ID de Terminal vs Monto.
            2. Si algún campo no es visible en el ticket, devuelve cadena vacía "" (o 0.0 para totalAmount).
            3. En "maskedCardNumber", conserva el enmascaramiento y los últimos 4 dígitos visibles.
            4. En "totalAmount", devuelve únicamente el número decimal positivo del monto total (con punto decimal).
            5. En "transactionStatus", normaliza estrictamente a uno de: APROBADA, RECHAZADA, ANULADA, PENDIENTE.

            TEXTO OCR DETECTADO EN DISPOSITIVO:
            ${ocrRawText.ifBlank { "(Sin texto OCR previo; leer directamente de la imagen)" }}
        """.trimIndent()
    }

    suspend fun extractPosTicketFromImage(
        imageBase64: String,
        ocrRawText: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = getEffectiveApiKeyOrNull()
            ?: return@withContext Result.failure(Exception("No hay clave API de Gemini configurada."))

        val model = getEffectiveModel()
        val prompt = buildPosTicketExtractionPrompt(ocrRawText, hasImage = imageBase64.isNotBlank())

        val parts = mutableListOf(Part(text = prompt))
        if (imageBase64.isNotBlank()) {
            parts.add(Part(inlineData = InlineData(mimeType = "image/jpeg", data = imageBase64)))
        }

        try {
            val response = generateWithModelFallback(
                apiKey = apiKey,
                primaryModel = model,
                contents = listOf(Content(role = "user", parts = parts)),
                systemInstructionText = "Eres un especialista en pre-procesamiento OCR de comprobantes bancarios POS. Devuelve estrictamente JSON válido.",
                useTools = false
            )
            val text = response.candidates?.firstOrNull()?.content?.parts
                ?.mapNotNull { it.text }
                ?.joinToString("\n")
                ?.trim()
                .orEmpty()
            if (text.isNotBlank()) {
                Result.success(text)
            } else {
                Result.failure(Exception("Gemini devolvió una respuesta vacía al analizar el ticket."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun preProcessAndExtractPosTicketFromText(
        ocrRawText: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = getEffectiveApiKeyOrNull()
            ?: return@withContext Result.failure(Exception("No hay clave API de Gemini configurada."))
        if (ocrRawText.isBlank()) {
            return@withContext Result.failure(Exception("El texto OCR del ticket está vacío."))
        }
        val model = getEffectiveModel()
        val prompt = buildPosTicketExtractionPrompt(ocrRawText, hasImage = false)
        try {
            val response = generateWithModelFallback(
                apiKey = apiKey,
                primaryModel = model,
                contents = listOf(Content(role = "user", parts = listOf(Part(text = prompt)))),
                systemInstructionText = "Eres un especialista en pre-procesamiento OCR de comprobantes bancarios POS. Devuelve estrictamente JSON válido.",
                useTools = false
            )
            val text = response.candidates?.firstOrNull()?.content?.parts
                ?.mapNotNull { it.text }
                ?.joinToString("\n")
                ?.trim()
                .orEmpty()
            if (text.isNotBlank()) {
                Result.success(text)
            } else {
                Result.failure(Exception("Gemini devolvió una respuesta vacía al procesar el ticket."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun smartOrganizeInventoryProducts(
        productsJsonList: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = getEffectiveApiKeyOrNull()
            ?: return@withContext Result.failure(Exception("No se ha configurado ninguna clave API de Gemini válida."))
        val model = getEffectiveModel()

        val prompt = """
            Eres un experto en gestión de inventarios y organización comercial para cualquier tipo de negocio (comercio, ferretería, farmacia, restaurante, tienda de mascotas, taller, etc.).
            Analiza la siguiente lista JSON de productos actuales del inventario.
            Para CADA producto en la lista, debes:
            1. Asignarle una CATEGORÍA comercial profesional, limpia y adecuada basada en su nombre (ej. "Víveres", "Bebidas", "Limpieza", "Electrónica", "Acuario", "Repuestos", "Medicamentos", "Lácteos", "Carnes", "Herramientas", "Alimentos", etc.).
            2. Si el producto no tiene código (code está vacío, en blanco o es "S/N"), generarle un CÓDIGO ÚNICO alfanumérico limpio y profesional (ej. "PRD-001", "CAT-05", etc.). Si ya tiene un código válido, consérvalo.

            Devuelve la respuesta ÚNICAMENTE en formato JSON válido como un arreglo de objetos JSON con esta estructura exacta (sin texto adicional ni formato markdown):
            [
              {
                "id": 1,
                "category": "Víveres",
                "code": "HAR-001"
              },
              {
                "id": 2,
                "category": "Bebidas",
                "code": "REF-002"
              }
            ]

            Lista de productos actuales:
            $productsJsonList
        """.trimIndent()

        try {
            val response = generateWithModelFallback(
                apiKey = apiKey,
                primaryModel = model,
                contents = listOf(Content(role = "user", parts = listOf(Part(text = prompt)))),
                systemInstructionText = "Eres un asistente experto en organización de inventarios. Devuelve estrictamente JSON válido.",
                useTools = false
            )
            val text = response.candidates?.firstOrNull()?.content?.parts
                ?.mapNotNull { it.text }
                ?.joinToString("\n")
                ?.trim()
                .orEmpty()
            if (text.isNotBlank()) {
                Result.success(text)
            } else {
                Result.failure(Exception("Respuesta vacía de IA."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

sealed class AssistantApiResponse {
    data class Message(val text: String) : AssistantApiResponse()
    data class Function(val functionName: String, val args: Map<String, Any>) : AssistantApiResponse()
    data class Error(val errorMessage: String) : AssistantApiResponse()
}
