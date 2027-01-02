package com.example.ui.navigation

/**
 * Catalogo de lo que la app sabe hacer, pantalla por pantalla.
 *
 * Es la unica fuente del mapa que recibe Oli: [MapaApp] se arma de esta lista y de
 * [Screen.allSubModules], no de un texto escrito a mano. Si se agrega una pantalla y no se registra
 * aca, la prueba `MapaAppTest` falla, asi el mapa no queda viejo.
 *
 * Los tipos dicen que puede hacer Oli con cada accion:
 * - [TipoAccion.NAVEGAR]: puede abrir la pantalla.
 * - [TipoAccion.CONSULTAR]: puede leer el dato y contestarlo.
 * - [TipoAccion.EJECUTAR]: puede dispararla (las que cambian datos piden confirmacion antes).
 * - [TipoAccion.INFORMATIVA]: existe, pero Oli solo la explica: necesita camara, un archivo, la
 *   impresora o una seleccion en pantalla.
 */
enum class TipoAccion {
    NAVEGAR,
    CONSULTAR,
    EJECUTAR,
    INFORMATIVA
}

/**
 * Una accion concreta de la app.
 *
 * [donde] es la ubicacion en el codigo, para que se pueda comprobar que existe y para que el mapa
 * no invente. [frases] son las formas en que una persona la pediria hablando. [funcion] es la
 * funcion de Oli que ya hace la accion cuando no la resuelve [EjecutorAcciones].
 */
data class AccionApp(
    val id: String,
    val pantalla: Screen,
    val titulo: String,
    val tipo: TipoAccion,
    val frases: List<String> = emptyList(),
    val donde: String = "",
    val funcion: String? = null
)

object AccionesApp {

    val todas: List<AccionApp> = listOf(
        // INICIO
        AccionApp("abrir_inicio", Screen.Home, "Abrir el inicio con los accesos a los modulos", TipoAccion.NAVEGAR, listOf("inicio", "menu principal", "home"), "ui/home/HomeModulesScreen.kt"),

        // VENTAS
        AccionApp("abrir_facturacion", Screen.Pos, "Abrir Facturacion para cobrar", TipoAccion.NAVEGAR, listOf("facturar", "cobrar", "punto de venta", "caja"), "ui/pos/PosScreen.kt"),
        AccionApp("cobrar_venta", Screen.Pos, "Cobrar y facturar el carrito (pago movil, punto, efectivo, Cashea)", TipoAccion.INFORMATIVA, listOf("cobrar", "facturar el carrito"), "ui/pos/PosScreen.kt"),
        AccionApp("carrito_en_espera", Screen.Pos, "Dejar el carrito en espera y retomarlo despues", TipoAccion.INFORMATIVA, listOf("carrito en espera"), "ui/pos/HeldCartDialogs.kt"),
        AccionApp("cliente_nuevo_en_caja", Screen.Pos, "Registrar un cliente nuevo sin salir de la caja", TipoAccion.INFORMATIVA, listOf("cliente nuevo en la caja"), "ui/pos/PosScreen.kt"),

        AccionApp("abrir_presupuestos", Screen.Quotes, "Abrir Presupuestos", TipoAccion.NAVEGAR, listOf("presupuestos", "cotizacion", "cotizaciones"), "ui/quotes/QuotesScreen.kt"),
        AccionApp("crear_presupuesto", Screen.Quotes, "Crear o editar un presupuesto", TipoAccion.EJECUTAR, listOf("hacer un presupuesto", "crear presupuesto"), "GeminiRepository: createQuote / updatePendingQuote", funcion = "createQuote"),
        AccionApp("pdf_presupuesto", Screen.Quotes, "Imprimir o compartir un presupuesto en PDF", TipoAccion.INFORMATIVA, listOf("pdf del presupuesto"), "ui/components/QuoteTicketDialog.kt:418"),

        AccionApp("abrir_notas_entrega", Screen.DeliveryNotes, "Abrir Notas de Entrega", TipoAccion.NAVEGAR, listOf("notas de entrega", "nota de entrega"), "ui/delivery/DeliveryNotesScreen.kt"),
        AccionApp("anular_nota_entrega", Screen.DeliveryNotes, "Anular una nota de entrega y devolver el stock", TipoAccion.INFORMATIVA, listOf("anular la nota de entrega"), "ui/delivery/DeliveryNotesScreen.kt"),
        AccionApp("pdf_nota_entrega", Screen.DeliveryNotes, "Imprimir o compartir una nota de entrega en PDF", TipoAccion.INFORMATIVA, listOf("pdf de la nota de entrega"), "ui/components/DeliveryNoteDialog.kt:386"),

        AccionApp("abrir_pedidos", Screen.Orders, "Abrir Pedidos por cobrar", TipoAccion.NAVEGAR, listOf("pedidos", "pedido por cobrar"), "ui/orders/OrdersScreen.kt"),
        AccionApp("crear_pedido", Screen.Orders, "Crear un pedido por cobrar y despues cobrarlo", TipoAccion.INFORMATIVA, listOf("crear un pedido"), "ui/orders/OrdersScreen.kt"),

        AccionApp("abrir_facturas", Screen.Invoices, "Abrir Facturas", TipoAccion.NAVEGAR, listOf("facturas", "historial de ventas"), "ui/invoices/InvoicesScreen.kt"),
        AccionApp("buscar_factura", Screen.Invoices, "Buscar una factura por nombre de cliente o numero", TipoAccion.EJECUTAR, listOf("buscar la factura", "buscar por cliente"), "ui/invoices/InvoicesScreen.kt (buscador)"),
        AccionApp("filtro_imprenta", Screen.Invoices, "Ver las facturas pendientes de subir a la imprenta y las que fallaron", TipoAccion.EJECUTAR, listOf("pendientes de imprenta", "facturas fallidas"), "ui/invoices/InvoicesScreen.kt (pestana Imprenta)"),
        AccionApp("reporte_ventas_pdf", Screen.Invoices, "Exportar el reporte de ventas del periodo a PDF", TipoAccion.INFORMATIVA, listOf("reporte de ventas", "pdf de ventas"), "ui/invoices/InvoicesScreen.kt:1262"),
        AccionApp("pdf_factura", Screen.Invoices, "Imprimir o compartir una factura concreta", TipoAccion.INFORMATIVA, listOf("pdf de la factura"), "ui/invoices/InvoicesScreen.kt:1227"),
        AccionApp("anular_venta", Screen.Invoices, "Anular una venta ya emitida", TipoAccion.INFORMATIVA, listOf("anular la venta"), "ui/invoices/InvoicesScreen.kt"),
        AccionApp("ultima_factura", Screen.Invoices, "Consultar la ultima factura y su detalle", TipoAccion.CONSULTAR, listOf("ultima factura"), "GeminiRepository: getLastInvoiceDetail"),

        // ADMINISTRATIVO
        AccionApp("abrir_inventario", Screen.Inventory, "Abrir Inventario", TipoAccion.NAVEGAR, listOf("inventario", "productos"), "ui/inventory/InventoryScreen.kt"),
        AccionApp("consultar_stock", Screen.Inventory, "Consultar stock y precio de un producto", TipoAccion.CONSULTAR, listOf("cuanto hay de", "stock de"), "GeminiRepository: queryInventory"),
        AccionApp("bajo_stock", Screen.Inventory, "Listar los productos con stock bajo o agotados", TipoAccion.CONSULTAR, listOf("bajo stock", "agotados"), "GeminiRepository: queryLowStock"),
        AccionApp("exportar_inventario_pdf", Screen.Inventory, "Exportar el inventario a PDF", TipoAccion.INFORMATIVA, listOf("pdf del inventario", "exportar inventario"), "ui/inventory/InventoryScreen.kt:700"),
        AccionApp("escanear_codigo", Screen.Inventory, "Escanear un codigo de barras con la camara", TipoAccion.INFORMATIVA, listOf("escanear el codigo"), "ui/inventory/BarcodeScanDialog.kt"),
        AccionApp("importar_csv_inventario", Screen.Inventory, "Importar productos desde un archivo CSV", TipoAccion.INFORMATIVA, listOf("importar csv"), "ui/inventory/CsvInventoryImportDialog.kt"),
        AccionApp("alertas_inventario", Screen.Inventory, "Ver y ajustar los minimos de stock", TipoAccion.INFORMATIVA, listOf("alertas de stock"), "ui/inventory/InventoryAlertsDialog.kt"),

        AccionApp("abrir_retenciones", Screen.Withholdings, "Abrir Retenciones", TipoAccion.NAVEGAR, listOf("retenciones"), "ui/withholding/WithholdingsScreen.kt"),

        AccionApp("abrir_proveedores", Screen.Suppliers, "Abrir Proveedores", TipoAccion.NAVEGAR, listOf("proveedores"), "ui/suppliers/SuppliersScreen.kt"),
        AccionApp("consultar_proveedores", Screen.Suppliers, "Consultar proveedores y sus datos", TipoAccion.CONSULTAR, listOf("quien es el proveedor"), "GeminiRepository: consulta de proveedores"),
        AccionApp("registrar_factura_compra", Screen.Suppliers, "Registrar una factura de compra de un proveedor", TipoAccion.EJECUTAR, listOf("registrar factura de compra"), "GeminiRepository: registerPurchaseInvoice", funcion = "registerPurchaseInvoice"),
        AccionApp("ocr_factura_proveedor", Screen.Suppliers, "Leer una factura de proveedor con la camara", TipoAccion.INFORMATIVA, listOf("escanear la factura del proveedor"), "ui/assistant/InvoiceOcrImportDialog.kt"),

        AccionApp("abrir_clientes", Screen.Customers, "Abrir Clientes", TipoAccion.NAVEGAR, listOf("clientes"), "ui/customers/CustomersScreen.kt"),
        AccionApp("consultar_clientes", Screen.Customers, "Consultar los datos de un cliente", TipoAccion.CONSULTAR, listOf("datos del cliente"), "GeminiRepository: queryCustomers"),
        AccionApp("registrar_cliente", Screen.Customers, "Registrar un cliente nuevo con cedula o RIF", TipoAccion.EJECUTAR, listOf("registrar un cliente"), "GeminiRepository: registerCustomer", funcion = "registerCustomer"),
        AccionApp("deuda_cliente", Screen.Customers, "Ver la deuda de un cliente y registrar un abono", TipoAccion.CONSULTAR, listOf("cuanto debe"), "ui/components/DebtsAndRemindersDialog.kt"),

        AccionApp("abrir_puntos_venta", Screen.PosTerminals, "Abrir Puntos de Venta", TipoAccion.NAVEGAR, listOf("puntos de venta", "punto de venta"), "ui/posterminal/PosTerminalRecordsScreen.kt"),
        AccionApp("exportar_puntos_venta_pdf", Screen.PosTerminals, "Exportar los registros de puntos de venta a PDF", TipoAccion.INFORMATIVA, listOf("pdf de los puntos de venta"), "ui/posterminal/PosTerminalExportDialog.kt:357"),

        AccionApp("abrir_gastos", Screen.Expenses, "Abrir Gastos", TipoAccion.NAVEGAR, listOf("gastos"), "ui/expenses/ExpensesScreen.kt"),
        AccionApp("registrar_gasto", Screen.Expenses, "Registrar un gasto operativo", TipoAccion.EJECUTAR, listOf("registrar un gasto"), "GeminiRepository: registerExpense", funcion = "registerExpense"),
        AccionApp("resumen_gastos", Screen.Expenses, "Resumir los gastos de un periodo", TipoAccion.CONSULTAR, listOf("cuanto gaste"), "GeminiRepository: queryExpensesSummary"),

        AccionApp("abrir_catalogo", Screen.SmartList, "Abrir SmartList286 (catalogo web)", TipoAccion.NAVEGAR, listOf("catalogo web", "smartlist"), "ui/catalog/CatalogScreen.kt"),

        // INFO GENERAL
        AccionApp("abrir_cashea", Screen.Cashea, "Abrir Cashea", TipoAccion.NAVEGAR, listOf("cashea"), "ui/cashea/CasheaScreen.kt"),
        AccionApp("consultar_cashea", Screen.Cashea, "Consultar el estado de Cashea y las comisiones", TipoAccion.CONSULTAR, listOf("como va cashea"), "GeminiRepository: queryCasheaStatus"),
        AccionApp("registrar_pago_cashea", Screen.Cashea, "Registrar un pago de Cashea", TipoAccion.INFORMATIVA, listOf("registrar pago de cashea"), "ui/cashea/CasheaScreen.kt"),

        AccionApp("abrir_dashboard", Screen.Dashboard, "Abrir el Dashboard", TipoAccion.NAVEGAR, listOf("dashboard", "tablero"), "ui/dashboard/DashboardScreen.kt"),
        AccionApp("exportar_dashboard_pdf", Screen.Dashboard, "Exportar el reporte gerencial del Dashboard a PDF", TipoAccion.EJECUTAR, listOf("exportar el dashboard", "pdf del dashboard", "reporte gerencial"), "ui/dashboard/DashboardScreen.kt:601"),

        AccionApp("abrir_resumen", Screen.Summary, "Abrir Resumen", TipoAccion.NAVEGAR, listOf("resumen"), "ui/summary/SummaryScreen.kt"),
        AccionApp("exportar_resumen_pdf", Screen.Summary, "Exportar el resumen de ventas a PDF", TipoAccion.EJECUTAR, listOf("pdf del resumen", "exportar el resumen"), "ui/summary/SummaryScreen.kt:314"),
        AccionApp("cierre_caja", Screen.Summary, "Hacer el cierre de caja del dia", TipoAccion.INFORMATIVA, listOf("cierre de caja"), "ui/summary/CashRegisterClosureDialog.kt"),

        // CONFIG
        AccionApp("abrir_usuarios", Screen.Users, "Abrir Usuarios", TipoAccion.NAVEGAR, listOf("usuarios"), "ui/users/UsersScreen.kt"),
        AccionApp("abrir_ajustes", Screen.Settings, "Abrir Ajustes", TipoAccion.NAVEGAR, listOf("ajustes", "configuracion"), "ui/settings/SettingsScreen.kt"),
        AccionApp("restaurar_respaldo", Screen.Settings, "Restaurar un respaldo (desde Supabase o desde un archivo)", TipoAccion.INFORMATIVA, listOf("restaurar un respaldo"), "ui/settings/SettingsScreen.kt (restaurar_desde_supabase)"),
        AccionApp("tasa_bcv", Screen.Settings, "Consultar o actualizar la tasa BCV", TipoAccion.CONSULTAR, listOf("tasa bcv", "a cuanto esta el dolar"), "GeminiRepository: updateBcvRate")
    )

    /** Las acciones de una pantalla, en el orden del catalogo. */
    fun dePantalla(pantalla: Screen): List<AccionApp> = todas.filter { it.pantalla == pantalla }

    /** Las que Oli puede disparar sin ayuda de la persona. */
    fun ejecutables(): List<AccionApp> = todas.filter { it.tipo == TipoAccion.EJECUTAR }

    fun porId(id: String): AccionApp? = todas.firstOrNull { it.id == id }
}
