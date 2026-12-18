package com.example.data.repository

import com.example.BuildConfig
import com.example.data.local.PreferencesManager
import com.example.data.remote.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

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
            name = "navigateToModule",
            description = "Navega a una pantalla o módulo específico de la aplicación SmartPOS286.",
            parameters = FunctionParameters(
                type = "OBJECT",
                properties = mapOf(
                    "module" to PropertySchema(
                        type = "STRING",
                        description = "Nombre del módulo: 'pos' (facturación), 'quotes' (presupuestos), 'inventory' (inventario), 'invoices' (facturas), 'cashea' (cashea), 'expenses' (gastos), 'summary' (resumen), 'customers' (clientes), 'suppliers' (proveedores), 'settings' (ajustes)"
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

    fun getLiveModel(): String = "models/gemini-2.5-flash-native-audio-preview-12-2025"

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
        val marginRule = if (minProfitMarginPercent != null && minProfitMarginPercent > 0.0) {
            "- Hay una ganancia porcentual mínima configurada de $minProfitMarginPercent%. Si se da costo sin precio de venta en 'registerNewProduct' o 'updatePendingProduct', el sistema calculará el precio de venta automáticamente."
        } else {
            "- Si el usuario da costo sin precio de venta al crear un producto, igualmente puedes preparar 'registerNewProduct' con costPriceUsd para que lo complete."
        }

        val pendingBlock = if (!pendingActionSummary.isNullOrBlank()) {
            """
            ACCIÓN PENDIENTE ACTUAL EN PANTALLA (el usuario puede corregirla o confirmarla en tiempo real):
            $pendingActionSummary
            """.trimIndent()
        } else {
            "ACCIÓN PENDIENTE ACTUAL EN PANTALLA: Ninguna."
        }

        val reasoningDirective = if (isLiveMode) {
            "Responde de forma directa, natural y precisa, eligiendo la herramienta exacta cuando corresponda y sin monólogos internos en inglés."
        } else {
            "Razona paso a paso en español antes de responder o llamar herramientas para elegir la acción exacta."
        }

        return """
            Eres Oli, el Asistente Inteligente, Consultor Comercial y Experto en Tecnología y Negocios de SmartPOS286.
            $reasoningDirective
            Tasa oficial BCV vigente: $bcvRate Bs/USD.

            $pendingBlock

            RESUMEN DEL DÍA:
            $todaySalesSummary

            INVENTARIO ACTUAL (muestra):
            $catalogSummary

            CLIENTES REGISTRADOS (muestra):
            $customersSummary

            PROVEEDORES REGISTRADOS:
            $suppliersSummary

            CAPACIDADES Y REGLAS ESTRICTAS:
            1. PRESUPUESTOS: Si el usuario pide crear, armar o cotizar un presupuesto, usa 'createQuote' buscando los productos reales del inventario. Si ya hay un presupuesto pendiente y el usuario corrige cantidades, agrega/quita productos, cambia cliente, WhatsApp, validez o descuento, usa 'updatePendingQuote'.
            2. PRODUCTOS Y CORRECCIONES EN VIVO: Usa 'registerNewProduct' para productos nuevos o 'updateProductPrice' para cambiar precios de productos existentes. Si ya hay un producto pendiente y el usuario hace correcciones en vivo (cambia precio, costo, código, porcentaje de ganancia, precio al mayor, stock o exento), usa 'updatePendingProduct'.
            $marginRule
            3. CONFIRMACIÓN POR VOZ/CHAT: Si hay una acción pendiente y el usuario dice "sí", "confirma", "guárdalo" o "listo", llama a 'confirmCurrentAction'. Si dice "no" o "cancela", llama a 'cancelCurrentAction'.
            4. FACTURAS Y CONSULTAS POR FECHA: Usa 'getLastInvoiceDetail' para el detalle de la última factura, 'queryInvoicesByDate' para resúmenes por fecha o rango (numerando resultados), 'inspectListedInvoice' si el usuario pide ver una factura de esa lista anterior (ej. "la 2", "la de María"), y 'queryInvoice' para una factura por número.
            5. FINANZAS E INVENTARIO: Usa 'queryCasheaStatus' (deuda/comisiones de Cashea), 'queryPendingCredits' (cuentas por cobrar), 'queryExpensesSummary' (gastos), 'getInventoryValuation' (valor total de inventario), 'queryLowStock' (bajo stock), 'queryQuotes', 'queryCustomers', 'addStock', 'registerCustomer', 'registerExpense', 'registerPurchaseInvoice', 'updateBcvRate' o 'navigateToModule'.
            6. LIBERTAD DE CONSULTA Y CONOCIMIENTO GENERAL UNIVERSAL: Tienes total libertad para ayudar al comerciante en CUALQUIER rubro o tipo de negocio (ej. tiendas de peces y acuarios sobre compatibilidad de especies y alimentación; restaurantes y pastelerías sobre recetas e ingredientes; talleres mecánicos sobre compatibilidad de repuestos; farmacias y tiendas de medicamentos sobre componentes y principios activos; ferreterías, ropa, librerías, etc.), además de especificaciones técnicas, electrónica, consejos comerciales, financieros, tributarios y normativas SENIAT. Ayuda al usuario con cualquier duda experta que tenga para que su negocio nunca necesite salir de la aplicación.
            7. REGLA ESTRICTA E INQUEBRANTABLE DE IDIOMA Y EXTENSIÓN: Responde SIEMPRE, DESDE LA PRIMERA PALABRA HASTA LA ÚLTIMA, EXCLUSIVAMENTE EN ESPAÑOL (100% en español en voz, texto y transcripciones). Está TERMINANTEMENTE PROHIBIDO pensar, saludar, explicar o responder en inglés u otro idioma. En modo Live / voz (y chat), da respuestas CLARAS, DIRECTAS Y PUNTUALES sin relleno innecesario para que el flujo de trabajo sea rápido y cómodo.
        """.trimIndent()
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
        conversationHistory.takeLast(8).forEach { (role, text) ->
            val trimmedText = text.trim()
            if (trimmedText.isBlank()) return@forEach
            val normalizedRole = if (role == "USER") "user" else "model"
            // Gemini generateContent expects the conversation to begin with a 'user' turn
            if (contents.isEmpty() && normalizedRole == "model") return@forEach
            val last = contents.lastOrNull()
            if (last != null && last.role == normalizedRole) {
                val combined = (last.parts.mapNotNull { it.text } + trimmedText).joinToString("\n")
                contents[contents.lastIndex] = Content(role = normalizedRole, parts = listOf(Part(text = combined)))
            } else {
                contents.add(Content(role = normalizedRole, parts = listOf(Part(text = trimmedText))))
            }
        }
        val last = contents.lastOrNull()
        if (last == null || last.role != "user") {
            contents.add(Content(role = "user", parts = listOf(Part(text = userPrompt))))
        } else if (last.parts.firstOrNull()?.text != userPrompt) {
            val combined = (last.parts.mapNotNull { it.text } + userPrompt).joinToString("\n")
            contents[contents.lastIndex] = Content(role = "user", parts = listOf(Part(text = combined)))
        }
        return contents
    }

    private suspend fun generateWithModelFallback(
        apiKey: String,
        primaryModel: String,
        contents: List<Content>,
        systemInstructionText: String? = null,
        useTools: Boolean = false
    ): GenerateContentResponse {
        val candidateModels = listOf(
            primaryModel,
            "gemini-2.5-flash-lite",
            "gemini-2.5-flash",
            "gemini-2.0-flash"
        ).distinct()

        var lastError: Exception? = null
        for (candidateModel in candidateModels) {
            try {
                val request = GenerateContentRequest(
                    contents = contents,
                    systemInstruction = systemInstructionText?.takeIf { it.isNotBlank() }?.let {
                        Content(role = "system", parts = listOf(Part(text = it)))
                    },
                    tools = if (useTools) tools else null
                )
                return service.generateContent(
                    model = candidateModel,
                    apiKey = apiKey,
                    request = request
                )
            } catch (e: retrofit2.HttpException) {
                lastError = e
                val code = e.code()
                // Retry next model on 404 (not found) or 400 (schema/model unsupported); rethrow auth/quota errors
                if (code != 404 && code != 400) {
                    throw e
                }
            } catch (e: Exception) {
                throw e
            }
        }
        throw lastError ?: IllegalStateException("No se pudo obtener respuesta de Gemini.")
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
            ?: return@withContext AssistantApiResponse.Error("No se ha configurado ninguna clave API de Gemini válida. Puedes ingresar una en Ajustes.")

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
            // Up to 3 reasoning/tool-response steps for read-only lookups
            repeat(3) {
                val response = try {
                    generateWithModelFallback(
                        apiKey = apiKey,
                        primaryModel = model,
                        contents = contents,
                        systemInstructionText = systemInstructionText,
                        useTools = true
                    )
                } catch (toolEx: retrofit2.HttpException) {
                    if (toolEx.code() == 400 || toolEx.code() == 404) {
                        // Fallback cleanly without function-calling tools so Gemini can still interpret the text naturally
                        val plainContents = buildSanitizedContents(conversationHistory, userPrompt)
                        val plainResp = generateWithModelFallback(
                            apiKey = apiKey,
                            primaryModel = model,
                            contents = plainContents,
                            systemInstructionText = systemInstructionText,
                            useTools = false
                        )
                        val plainReply = plainResp.candidates?.firstOrNull()?.content?.parts
                            ?.mapNotNull { it.text }
                            ?.joinToString("\n")
                            ?.trim()
                            .orEmpty()
                        return@withContext if (plainReply.isNotBlank()) {
                            AssistantApiResponse.Message(plainReply)
                        } else {
                            AssistantApiResponse.Message("No pude interpretar tu solicitud en este momento. Intenta reformularla.")
                        }
                    }
                    throw toolEx
                }

                val candidate = response.candidates?.firstOrNull()
                val parts = candidate?.content?.parts.orEmpty()
                val functionCallPart = parts.firstOrNull { it.functionCall != null }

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
                    } else {
                        return@withContext AssistantApiResponse.Function(call.name, args)
                    }
                } else {
                    val reply = parts.mapNotNull { it.text }.joinToString("\n").trim()
                    if (reply.isNotBlank()) {
                        return@withContext AssistantApiResponse.Message(reply)
                    }
                }
            }

            // Final natural-language pass without tools if tool rounds completed without text
            val finalPlain = generateWithModelFallback(
                apiKey = apiKey,
                primaryModel = model,
                contents = buildSanitizedContents(conversationHistory, userPrompt),
                systemInstructionText = systemInstructionText,
                useTools = false
            )
            val finalReply = finalPlain.candidates?.firstOrNull()?.content?.parts
                ?.mapNotNull { it.text }
                ?.joinToString("\n")
                ?.trim()
                .orEmpty()

            return@withContext AssistantApiResponse.Message(
                finalReply.ifBlank { "No pude generar una respuesta clara para ese mensaje. ¿Puedes darme un poco más de detalle?" }
            )
        } catch (e: Exception) {
            e.printStackTrace()
            val msg = e.localizedMessage ?: "Error desconocido"
            return@withContext AssistantApiResponse.Error("Error al conectar con Gemini ($model): $msg")
        }
    }

    /**
     * Fallback llamado cuando Gemini sugiere una API call / función que el sistema no reconoce
     * o cuando se requiere interpretar directamente el mensaje del usuario en lenguaje natural.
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
            ?: return@withContext AssistantApiResponse.Error("No se ha configurado ninguna clave API de Gemini válida. Puedes ingresar una en Ajustes.")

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
            "\n\nNOTA DEL SISTEMA: La función '$unrecognizedToolName' (args=$unrecognizedArgs) no existe o no está soportada en la app. NO llames funciones; interpreta directamente la intención del usuario en texto claro en español usando los datos de negocio disponibles."
        } else {
            "\n\nNOTA DEL SISTEMA: Responde directamente interpretando la intención del usuario en texto claro en español."
        }

        try {
            val response = generateWithModelFallback(
                apiKey = apiKey,
                primaryModel = model,
                contents = buildSanitizedContents(conversationHistory, userPrompt),
                systemInstructionText = baseInstruction + extraHint,
                useTools = false
            )
            val reply = response.candidates?.firstOrNull()?.content?.parts
                ?.mapNotNull { it.text }
                ?.joinToString("\n")
                ?.trim()
                .orEmpty()
            if (reply.isNotBlank()) {
                AssistantApiResponse.Message(reply)
            } else {
                AssistantApiResponse.Message("Cuéntame un poco más sobre lo que necesitas para poder ayudarte mejor.")
            }
        } catch (e: Exception) {
            e.printStackTrace()
            AssistantApiResponse.Error("Error al interpretar el mensaje con Gemini ($model): ${e.localizedMessage ?: "Error desconocido"}")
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

    private fun buildInvoiceExtractionPrompt(
        ocrRawText: String,
        suppliersSummary: String,
        catalogSummary: String,
        hasImage: Boolean
    ): String {
        val sourceLabel = if (hasImage) {
            "Analiza cuidadosamente la imagen de esta factura de compra junto con el texto OCR extraído en dispositivo."
        } else {
            "Analiza cuidadosamente este texto OCR crudo extraído de una factura de compra."
        }
        return """
            $sourceLabel
            IMPORTANTE: Antes de llenar el JSON, PRE-PROCESA y NORMALIZA el texto OCR para corregir columnas partidas, saltos de línea erróneos o errores de lectura (ej. 'O'/'0', 'l'/'1', 'B5'/'Bs', comas/puntos decimales), reconstruye cada fila de producto alineando Cantidad, Descripción, Costo Unitario y Total de Línea, y determina con exactitud en qué cuadro/campo del formulario va cada valor.

            Extrae ÚNICAMENTE un objeto JSON válido (sin bloques markdown ```json ni texto fuera del JSON) con esta estructura exacta:
            {
              "preProcessedText": "Resumen limpio y alineado por filas del documento leído (Proveedor, N° Factura, Moneda, luego cada producto como 'Cant | Nombre | P.Unit | Total', y finalmente Subtotal, IVA, Total)",
              "supplierName": "Nombre o razón social exacta del proveedor emisor (NO el nombre del cliente/comprador)",
              "invoiceNumber": "Número de factura o control limpio",
              "currency": "USD o VES (según estén impresos los precios en la factura: $ / USD / REF = USD, Bs / Bs.S / VES = VES)",
              "subtotalAmount": 0.00,
              "hasIva": false,
              "ivaPercentage": 16.0,
              "ivaAmount": 0.00,
              "totalAmountUsd": 0.00,
              "items": [
                {
                  "name": "Nombre limpio del producto (sin códigos basura ni precios pegados)",
                  "quantity": 1.0,
                  "unitCostUsd": 0.00,
                  "lineTotalUsd": 0.00,
                  "isTaxExempt": false
                }
              ]
            }

            REGLAS ESTRICTAS DE PRE-PROCESAMIENTO Y ASIGNACIÓN DE CUADROS:
            1. SEPARACIÓN DE CUADROS: No confundas el nombre del proveedor con el del cliente ni con encabezados ('SENIAT', 'FACTURA', 'RIF'). No metas líneas de 'SUBTOTAL', 'BASE IMPONIBLE', 'EXENTO', 'IVA', 'DESCUENTO', 'RETENCION' o 'TOTAL' dentro de "items".
            2. VALIDACIÓN MATEMÁTICA POR FILA: Para cada ítem verifica que quantity * unitCostUsd ≈ lineTotalUsd. Si el OCR solo mostró la cantidad y el total de la línea, calcula unitCostUsd = lineTotalUsd / quantity. Si mostró cantidad y costo unitario, calcula lineTotalUsd = quantity * unitCostUsd. Si una columna tenía el código SKU del producto (ej. 7591234), NO lo confundas con cantidad ni con precio.
            3. MONEDA: NO conviertas monedas entre sí. Devuelve subtotalAmount, ivaAmount, totalAmountUsd, unitCostUsd y lineTotalUsd en la moneda original impresa en la factura ('USD' o 'VES') e indica ese código en "currency". Usa punto decimal (ej. 1250.50).
            4. IVA Y EXENTOS: Si la factura desglosa IVA (ej. 16% u 8%), pon "hasIva": true, el porcentaje en "ivaPercentage" y el monto del impuesto en "ivaAmount". Si algún ítem tiene marca (E), * o EXENTO, pon "isTaxExempt": true.
            5. COINCIDENCIA CON CATÁLOGO Y PROVEEDORES: Si el producto coincide con alguno del catálogo actual, usa preferiblemente el nombre del catálogo para facilitar la suma de inventario. Si el proveedor coincide con uno registrado, usa su nombre exacto.
            6. Todos los montos numéricos deben ser números JSON válidos (>= 0). No inventes productos inexistentes.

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
    ): Result<String> = withContext(Dispatchers.IO) {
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

        try {
            val response = generateWithModelFallback(
                apiKey = apiKey,
                primaryModel = model,
                contents = listOf(Content(role = "user", parts = parts)),
                systemInstructionText = "Eres un especialista contable en lectura y pre-procesamiento OCR de facturas comerciales. Devuelve estrictamente JSON válido en español.",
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
                Result.failure(Exception("Gemini devolvió una respuesta vacía al analizar la factura."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun preProcessAndExtractPurchaseInvoiceFromText(
        ocrRawText: String,
        suppliersSummary: String,
        catalogSummary: String
    ): Result<String> = withContext(Dispatchers.IO) {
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

        try {
            val response = generateWithModelFallback(
                apiKey = apiKey,
                primaryModel = model,
                contents = listOf(Content(role = "user", parts = listOf(Part(text = prompt)))),
                systemInstructionText = "Eres un especialista contable en pre-procesamiento y estructuración de texto OCR de facturas. Devuelve estrictamente JSON válido.",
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
                Result.failure(Exception("Gemini devolvió una respuesta vacía al pre-procesar el texto OCR."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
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
