package com.example.data.local

import android.content.Context
import android.content.SharedPreferences

class PreferencesManager(
    context: Context,
    cifradorSecretos: SecretosCifrados.Cifrador = SecretosCifrados.CifradorKeystore()
) {
    val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences = context.getSharedPreferences("pos_prefs", Context.MODE_PRIVATE)

    /** Clave de Gemini, API key del pago movil y clave de la imprenta: cifradas, nunca en texto plano. */
    private val secretos = SecretosCifrados(context, cifradorSecretos)

    /**
     * Lee un secreto. Si viene de una version anterior en texto plano, lo cifra, borra el texto
     * plano y devuelve el valor: la migracion pasa sola la primera vez que se usa.
     */
    private fun leerSecreto(nombre: String): String {
        val cifrado = secretos.leer(nombre)
        if (cifrado.isNotBlank()) return cifrado
        val plano = prefs.getString(nombre, null)
        if (plano.isNullOrBlank()) return ""
        secretos.guardar(nombre, plano)
        prefs.edit().remove(nombre).apply()
        return plano
    }

    private fun guardarSecreto(nombre: String, valor: String) {
        secretos.guardar(nombre, valor)
        // Aunque el valor venga de una version anterior, no queda copia en texto plano.
        if (prefs.contains(nombre)) prefs.edit().remove(nombre).apply()
    }

    // --- Actualizaciones ---
    /** Ultima version minima que fijo el panel de licencias (texto tal cual vino). */
    var versionMinimaRemota: String
        get() = prefs.getString("versionMinimaRemota", "") ?: ""
        set(value) = prefs.edit().putString("versionMinimaRemota", value.trim().take(40)).apply()

    /** Cuando el panel publico ese minimo (UTC, en ms). De aca corre el margen de gracia. */
    var versionMinimaPublicadaEn: Long
        get() = prefs.getLong("versionMinimaPublicadaEn", 0L)
        set(value) = prefs.edit().putLong("versionMinimaPublicadaEn", value).apply()

    /** Dias de gracia que fija el panel (0 a 90). */
    var versionMinimaDiasGracia: Int
        get() = prefs.getInt("versionMinimaDiasGracia", 7)
        set(value) = prefs.edit().putInt("versionMinimaDiasGracia", value.coerceIn(0, 90)).apply()

    /** Ultima lectura buena de app_config. Si es 0, la app nunca pudo leer el minimo. */
    var versionMinimaConsultadaEn: Long
        get() = prefs.getLong("versionMinimaConsultadaEn", 0L)
        set(value) = prefs.edit().putLong("versionMinimaConsultadaEn", value).apply()

    /** Ultima vez que se busco una version nueva, con exito o sin el. */
    var ultimaRevisionActualizaciones: Long
        get() = prefs.getLong("ultimaRevisionActualizaciones", 0L)
        set(value) = prefs.edit().putLong("ultimaRevisionActualizaciones", value).apply()

    /** Resultado de la ultima busqueda, en texto, para mostrarlo en Ajustes. */
    /** Fecha de publicacion de la ultima version que ya se aviso por notificacion. */
    var ultimaActualizacionAvisadaMs: Long
        get() = prefs.getLong("ultimaActualizacionAvisadaMs", 0L)
        set(value) = prefs.edit().putLong("ultimaActualizacionAvisadaMs", value).apply()

    var ultimoResultadoActualizaciones: String
        get() = prefs.getString("ultimoResultadoActualizaciones", "") ?: ""
        set(value) = prefs.edit().putString("ultimoResultadoActualizaciones", value.take(200)).apply()

    // Metodos de pago del cobro. Todos prendidos de fabrica: quien ya venia cobrando no
    // encuentra nada apagado, y quien no usa uno lo apaga una vez.
    var pagoDivisasHabilitado: Boolean
        get() = prefs.getBoolean("pagoDivisasHabilitado", true)
        set(value) = prefs.edit().putBoolean("pagoDivisasHabilitado", value).apply()

    var pagoPuntoHabilitado: Boolean
        get() = prefs.getBoolean("pagoPuntoHabilitado", true)
        set(value) = prefs.edit().putBoolean("pagoPuntoHabilitado", value).apply()

    var pagoPagoMovilHabilitado: Boolean
        get() = prefs.getBoolean("pagoPagoMovilHabilitado", true)
        set(value) = prefs.edit().putBoolean("pagoPagoMovilHabilitado", value).apply()

    var pagoEfectivoBsHabilitado: Boolean
        get() = prefs.getBoolean("pagoEfectivoBsHabilitado", true)
        set(value) = prefs.edit().putBoolean("pagoEfectivoBsHabilitado", value).apply()

    var pagoDivisasElectronicasHabilitado: Boolean
        get() = prefs.getBoolean("pagoDivisasElectronicasHabilitado", true)
        set(value) = prefs.edit().putBoolean("pagoDivisasElectronicasHabilitado", value).apply()

    var pagoBiopagoHabilitado: Boolean
        get() = prefs.getBoolean("pagoBiopagoHabilitado", true)
        set(value) = prefs.edit().putBoolean("pagoBiopagoHabilitado", value).apply()

    var pagoCasheaHabilitado: Boolean
        get() = prefs.getBoolean("pagoCasheaHabilitado", true)
        set(value) = prefs.edit().putBoolean("pagoCasheaHabilitado", value).apply()

    var pagoCreditoHabilitado: Boolean
        get() = prefs.getBoolean("pagoCreditoHabilitado", true)
        set(value) = prefs.edit().putBoolean("pagoCreditoHabilitado", value).apply()

    /** Ofrecer garantia al cobrar: si esta apagado, el cobro no muestra nada de garantia. */
    var ofrecerGarantia: Boolean
        get() = prefs.getBoolean("ofrecerGarantia", false)
        set(value) = prefs.edit().putBoolean("ofrecerGarantia", value).apply()

    /** Interfaz ligera: apaga las animaciones propias de la app en telefonos flojos. */
    var sinAnimaciones: Boolean
        get() = prefs.getBoolean("sinAnimaciones", false)
        set(value) = prefs.edit().putBoolean("sinAnimaciones", value).apply()

    var storeName: String
        get() = prefs.getString("storeName", "Mi Tienda") ?: "Mi Tienda"
        set(value) = prefs.edit().putString("storeName", value).apply()

    /** Contraseña de respaldo definida por el dueño. Vive solo en este teléfono. */
    var backupPassphrase: String
        get() = prefs.getString("backupPassphrase", "") ?: ""
        set(value) = prefs.edit().putString("backupPassphrase", value).apply()

    var storeRif: String
        get() = prefs.getString("storeRif", "J-00000000-0") ?: "J-00000000-0"
        set(value) = prefs.edit().putString("storeRif", value).apply()

    var storeAddress: String
        get() = prefs.getString("storeAddress", "Dirección") ?: "Dirección"
        set(value) = prefs.edit().putString("storeAddress", value).apply()

    var storePhone: String
        get() = prefs.getString("storePhone", "0000-0000000") ?: "0000-0000000"
        set(value) = prefs.edit().putString("storePhone", value).apply()

    var storeLogoPath: String
        get() = prefs.getString("storeLogoPath", "") ?: ""
        set(value) = prefs.edit().putString("storeLogoPath", value).apply()

    /** Logo de la tienda como data URL, para compartirlo con la web por la cuenta. */
    var storeLogoDataUrl: String
        get() = prefs.getString("storeLogoDataUrl", "") ?: ""
        set(value) = prefs.edit().putString("storeLogoDataUrl", value).apply()

    /** Cuando se cambio el logo en este equipo; se usa para no pisar el de otro dispositivo. */
    var storeLogoUpdatedAtMs: Long
        get() = prefs.getLong("storeLogoUpdatedAtMs", 0L)
        set(value) = prefs.edit().putLong("storeLogoUpdatedAtMs", value).apply()

    /** Ultima URL del logo publicada en la tienda web; evita subirlo de nuevo sin cambios. */
    var catalogoLogoUrl: String
        get() = prefs.getString("catalogoLogoUrl", "") ?: ""
        set(value) = prefs.edit().putString("catalogoLogoUrl", value).apply()

    var cashRegisterNumber: String
        get() = prefs.getString("cashRegisterNumber", "01") ?: "01"
        set(value) = prefs.edit().putString("cashRegisterNumber", value).apply()

    var isCashRegisterCommissionEnabled: Boolean
        get() = prefs.getBoolean("isCashRegisterCommissionEnabled", true)
        set(value) = prefs.edit().putBoolean("isCashRegisterCommissionEnabled", value).apply()

    var commissionEnabledRegisters: String
        get() = prefs.getString("commissionEnabledRegisters", "") ?: ""
        set(value) = prefs.edit().putString("commissionEnabledRegisters", value).apply()

    var paymentMobileData: String
        get() = prefs.getString("paymentMobileData", "Banco / Telf / Cédula") ?: "Banco / Telf / Cédula"
        set(value) = prefs.edit().putString("paymentMobileData", value).apply()

    /**
     * La ultima tasa BCV conocida. Arranca en 0 (sin tasa): antes arrancaba en 1,0 y un equipo sin
     * red mostraba 1 Bs por dolar como si fuera la tasa del BCV.
     */
    var lastBcvRate: Float
        get() = prefs.getFloat("lastBcvRate", 0f)
        set(value) = prefs.edit().putFloat("lastBcvRate", value).apply()

    /** Fecha de valor de esa tasa (aaaa-mm-dd), tal como la publica el BCV. */
    var lastBcvRateDate: String
        get() = prefs.getString("lastBcvRateDate", "") ?: ""
        set(value) = prefs.edit().putString("lastBcvRateDate", value).apply()

    /** Si la ultima actualizacion vino de la red. Si es false, la tasa que se muestra es vieja. */
    var lastBcvRateFromNetwork: Boolean
        get() = prefs.getBoolean("lastBcvRateFromNetwork", false)
        set(value) = prefs.edit().putBoolean("lastBcvRateFromNetwork", value).apply()

    /** Cuando se obtuvo la tasa que hay guardada (ms). Sirve para saber si esta vencida. */
    var lastBcvRateAt: Long
        get() = prefs.getLong("lastBcvRateAt", 0L)
        set(value) = prefs.edit().putLong("lastBcvRateAt", value).apply()

    /**
     * La tasa la escribio el dueno a mano. Una tasa pedida a mano vale hasta que se pueda
     * consultar de nuevo: el dueno la puso a proposito.
     */
    var lastBcvRateManual: Boolean
        get() = prefs.getBoolean("lastBcvRateManual", false)
        set(value) = prefs.edit().putBoolean("lastBcvRateManual", value).apply()

    var appTheme: String
        get() = prefs.getString("appTheme", "DARK") ?: "DARK"
        set(value) = prefs.edit().putString("appTheme", value).apply()

    var backupMode: String
        get() = prefs.getString("backupMode", "") ?: ""
        set(value) = prefs.edit().putString("backupMode", value).apply()

    var backupModeByAccount: String
        get() = prefs.getString("backupModeByAccount", "") ?: ""
        set(value) = prefs.edit().putString("backupModeByAccount", value).apply()

    fun backupModeFor(email: String): String {
        if (email.isBlank()) return ""
        val pairs = backupModeByAccount.split(";")
        for (pair in pairs) {
            val parts = pair.split("=")
            if (parts.size == 2 && parts[0].trim().equals(email.trim(), ignoreCase = true)) {
                return parts[1].trim()
            }
        }
        return ""
    }

    fun setBackupModeFor(email: String, mode: String) {
        if (email.isBlank()) return
        val cleanEmail = email.trim()
        val cleanMode = mode.trim()
        val pairs = backupModeByAccount.split(";").toMutableList()
        val filtered = pairs.filter { it.isNotBlank() && !it.startsWith("$cleanEmail=", ignoreCase = true) }.toMutableList()
        filtered.add("$cleanEmail=$cleanMode")
        backupModeByAccount = filtered.joinToString(";")
    }

    /** Ultima seccion de Ajustes que el usuario abrio, para reabrirla al volver. */
    var settingsOpenSection: String
        get() = prefs.getString("settingsOpenSection", "") ?: ""
        set(value) = prefs.edit().putString("settingsOpenSection", value).apply()

    /** Modo de busqueda elegido por cuenta: LIVE (con pausa corta), SUBMIT o BUTTON. */
    var searchModeByAccount: String
        get() = prefs.getString("searchModeByAccount", "") ?: ""
        set(value) = prefs.edit().putString("searchModeByAccount", value).apply()

    fun searchModeFor(email: String): String {
        if (email.isBlank()) return ""
        for (pair in searchModeByAccount.split(";")) {
            val parts = pair.split("=")
            if (parts.size == 2 && parts[0].trim().equals(email.trim(), ignoreCase = true)) {
                return parts[1].trim()
            }
        }
        return ""
    }

    fun setSearchModeFor(email: String, mode: String) {
        if (email.isBlank()) return
        val cleanEmail = email.trim()
        val cleanMode = mode.trim()
        val pairs = searchModeByAccount.split(";").toMutableList()
        val filtered = pairs
            .filter { it.isNotBlank() && !it.startsWith("$cleanEmail=", ignoreCase = true) }
            .toMutableList()
        filtered.add("$cleanEmail=$cleanMode")
        searchModeByAccount = filtered.joinToString(";")
    }

    var googleAccount: String
        get() = prefs.getString("googleAccount", "") ?: ""
        set(value) = prefs.edit().putString("googleAccount", value).apply()

    var ownerEmail: String
        get() = (prefs.getString("ownerEmail", "") ?: "").trim().lowercase()
        set(value) = prefs.edit().putString("ownerEmail", value.trim().lowercase()).apply()

    var ownerUid: String
        get() = (prefs.getString("ownerUid", "") ?: "").trim()
        set(value) = prefs.edit().putString("ownerUid", value.trim()).apply()

    // --- COMPANY PROFILE (REGISTRO ÚNICO) ---

    var isCompanyRegistered: Boolean
        get() = prefs.getBoolean("isCompanyRegistered", false)
        set(value) = prefs.edit().putBoolean("isCompanyRegistered", value).apply()

    var companyGoogleAccount: String
        get() = prefs.getString("companyGoogleAccount", "") ?: ""
        set(value) = prefs.edit().putString("companyGoogleAccount", value).apply()

    var companyRegisteredAt: Long
        get() = prefs.getLong("companyRegisteredAt", 0L)
        set(value) = prefs.edit().putLong("companyRegisteredAt", value).apply()

    // --- LICENSE AND USAGE LIMITS ---

    var isLicensed: Boolean
        get() = prefs.getBoolean("isLicensed", false)
        set(value) = prefs.edit().putBoolean("isLicensed", value).apply()

    var licenseKey: String
        get() = prefs.getString("licenseKey", "") ?: ""
        set(value) = prefs.edit().putString("licenseKey", value).apply()

    var licenseAdminUser: String
        get() = prefs.getString("licenseAdminUser", "") ?: ""
        set(value) = prefs.edit().putString("licenseAdminUser", value).apply()

    var licenseGoogleAccount: String
        get() = prefs.getString("licenseGoogleAccount", "") ?: ""
        set(value) = prefs.edit().putString("licenseGoogleAccount", value).apply()

    var licenseActivatedAt: Long
        get() = prefs.getLong("licenseActivatedAt", 0L)
        set(value) = prefs.edit().putLong("licenseActivatedAt", value).apply()

    var isUnlimitedInventory: Boolean
        get() = prefs.getBoolean("isUnlimitedInventory", true)
        set(value) = prefs.edit().putBoolean("isUnlimitedInventory", value).apply()

    var customProductLimit: Int
        get() = prefs.getInt("customProductLimit", 50)
        set(value) = prefs.edit().putInt("customProductLimit", value).apply()

    var isUnlimitedDailyInvoices: Boolean
        get() = prefs.getBoolean("isUnlimitedDailyInvoices", true)
        set(value) = prefs.edit().putBoolean("isUnlimitedDailyInvoices", value).apply()

    var customDailyInvoiceLimit: Int
        get() = prefs.getInt("customDailyInvoiceLimit", 30)
        set(value) = prefs.edit().putInt("customDailyInvoiceLimit", value).apply()

    var maxDevices: Int
        get() = prefs.getInt("maxDevices", 3)
        set(value) = prefs.edit().putInt("maxDevices", value).apply()

    /** Tope de productos publicados en el catálogo (0 = sin límite). */
    var catalogProductLimit: Int
        get() = prefs.getInt("catalogProductLimit", 0)
        set(value) = prefs.edit().putInt("catalogProductLimit", value).apply()

    var isFullTimeLicense: Boolean
        get() = prefs.getBoolean("isFullTimeLicense", false)
        set(value) = prefs.edit().putBoolean("isFullTimeLicense", value).apply()

    var hasUsedTrialCode12345678: Boolean
        get() = prefs.getBoolean("hasUsedTrialCode12345678", false)
        set(value) = prefs.edit().putBoolean("hasUsedTrialCode12345678", value).apply()

    var licenseExpiryTimestamp: Long
        get() = prefs.getLong("licenseExpiryTimestamp", 0L)
        set(value) = prefs.edit().putLong("licenseExpiryTimestamp", value).apply()

    var licenseStatus: String
        get() = prefs.getString("licenseStatus", "LIMITED") ?: "LIMITED"
        set(value) = prefs.edit().putString("licenseStatus", value).apply()

    var lastLicenseServerCheck: Long
        get() = prefs.getLong("lastLicenseServerCheck", 0L)
        set(value) = prefs.edit().putLong("lastLicenseServerCheck", value).apply()

    var lastBcvAutoUpdateTimestamp: Long
        get() = prefs.getLong("lastBcvAutoUpdateTimestamp", 0L)
        set(value) = prefs.edit().putLong("lastBcvAutoUpdateTimestamp", value).apply()

    var firstLaunchAt: Long
        get() = prefs.getLong("firstLaunchAt", 0L)
        set(value) = prefs.edit().putLong("firstLaunchAt", value).apply()

    var lastSupabasePullTimestamp: Long
        get() = prefs.getLong("lastSupabasePullTimestamp", 0L)
        set(value) = prefs.edit().putLong("lastSupabasePullTimestamp", value).apply()

    var hasAcceptedTerms: Boolean
        get() = prefs.getBoolean("hasAcceptedTerms", false)
        set(value) = prefs.edit().putBoolean("hasAcceptedTerms", value).apply()

    var isRequirePinToRemoveProduct: Boolean
        get() = prefs.getBoolean("isRequirePinToRemoveProduct", false)
        set(value) = prefs.edit().putBoolean("isRequirePinToRemoveProduct", value).apply()

    var licensePlanCode: String
        get() = prefs.getString("licensePlanCode", "NONE") ?: "NONE"
        set(value) = prefs.edit().putString("licensePlanCode", value).apply()

    var licensePlanLabel: String
        get() = prefs.getString("licensePlanLabel", "Sin Licencia") ?: "Sin Licencia"
        set(value) = prefs.edit().putString("licensePlanLabel", value).apply()

    // --- ASSISTANT LICENSE MIRROR & USAGE COUNTERS ---

    /** Descuento (0-100) por pagar en divisas. Se resta del total; el IGTF se suma aparte. */
    var divisasDiscountPct: Double
        get() = prefs.getFloat("divisasDiscountPct", 0f).toDouble()
        set(value) = prefs.edit().putFloat("divisasDiscountPct", value.toFloat()).apply()

    var assistantMode: String
        get() = prefs.getString("assistantMode", "OFF") ?: "OFF"
        set(value) = prefs.edit().putString("assistantMode", value).apply()

    var assistantWebSearch: Boolean
        get() = prefs.getBoolean("assistantWebSearch", false)
        set(value) = prefs.edit().putBoolean("assistantWebSearch", value).apply()

    var assistantDailyTurns: Int
        get() = prefs.getInt("assistantDailyTurns", 0)
        set(value) = prefs.edit().putInt("assistantDailyTurns", value).apply()

    var assistantDailyLiveMinutes: Int
        get() = prefs.getInt("assistantDailyLiveMinutes", 0)
        set(value) = prefs.edit().putInt("assistantDailyLiveMinutes", value).apply()

    var assistantTurnsPerMinute: Int
        get() = prefs.getInt("assistantTurnsPerMinute", 6)
        set(value) = prefs.edit().putInt("assistantTurnsPerMinute", value).apply()

    var assistantRoles: String
        get() = prefs.getString("assistantRoles", "ADMIN,SUPERVISOR") ?: "ADMIN,SUPERVISOR"
        set(value) = prefs.edit().putString("assistantRoles", value).apply()

    var assistantWhenExhausted: String
        get() = prefs.getString("assistantWhenExhausted", "LOCAL") ?: "LOCAL"
        set(value) = prefs.edit().putString("assistantWhenExhausted", value).apply()

    var assistantUsageDayKey: String
        get() = prefs.getString("assistantUsageDayKey", "") ?: ""
        set(value) = prefs.edit().putString("assistantUsageDayKey", value).apply()

    var assistantTurnsToday: Int
        get() = prefs.getInt("assistantTurnsToday", 0)
        set(value) = prefs.edit().putInt("assistantTurnsToday", value).apply()

    var assistantLiveSecondsToday: Int
        get() = prefs.getInt("assistantLiveSecondsToday", 0)
        set(value) = prefs.edit().putInt("assistantLiveSecondsToday", value).apply()

    var assistantMinuteWindowStartMs: Long
        get() = prefs.getLong("assistantMinuteWindowStartMs", 0L)
        set(value) = prefs.edit().putLong("assistantMinuteWindowStartMs", value).apply()

    var assistantTurnsInWindow: Int
        get() = prefs.getInt("assistantTurnsInWindow", 0)
        set(value) = prefs.edit().putInt("assistantTurnsInWindow", value).apply()

    var assistantExhaustedNoticeDayKey: String
        get() = prefs.getString("assistantExhaustedNoticeDayKey", "") ?: ""
        set(value) = prefs.edit().putString("assistantExhaustedNoticeDayKey", value).apply()

    // --- ORDERS LICENSE MIRROR ---

    var ordersEnabled: Boolean
        get() = prefs.getBoolean("ordersEnabled", false)
        set(value) = prefs.edit().putBoolean("ordersEnabled", value).apply()

    var ordersLabel: String
        get() = prefs.getString("ordersLabel", "Pedidos")?.takeIf { it.isNotBlank() } ?: "Pedidos"
        set(value) = prefs.edit().putString("ordersLabel", value.trim().take(40).ifBlank { "Pedidos" }).apply()

    var ordersRoles: String
        get() = prefs.getString("ordersRoles", "ADMIN,SUPERVISOR,CASHIER")?.takeIf { it.isNotBlank() } ?: "ADMIN,SUPERVISOR,CASHIER"
        set(value) = prefs.edit().putString("ordersRoles", value.trim().ifBlank { "ADMIN,SUPERVISOR,CASHIER" }).apply()

    // --- SMARTLIST286 CATALOG LICENSE MIRROR & LOCAL STATE ---

    var catalogEnabled: Boolean
        get() = prefs.getBoolean("catalogEnabled", false)
        set(value) = prefs.edit().putBoolean("catalogEnabled", value).apply()

    var catalogLabel: String
        get() = prefs.getString("catalogLabel", "SmartList286")?.takeIf { it.isNotBlank() } ?: "SmartList286"
        set(value) = prefs.edit().putString("catalogLabel", value.trim().take(40).ifBlank { "SmartList286" }).apply()

    var catalogRoles: String
        get() = prefs.getString("catalogRoles", "ADMIN,SUPERVISOR")?.takeIf { it.isNotBlank() } ?: "ADMIN,SUPERVISOR"
        set(value) = prefs.edit().putString("catalogRoles", value.trim().take(100).ifBlank { "ADMIN,SUPERVISOR" }).apply()

    // --- ESCANER DE FACTURAS (LICENCIA) ---

    var invoiceScannerEnabled: Boolean
        get() = prefs.getBoolean("invoiceScannerEnabled", false)
        set(value) = prefs.edit().putBoolean("invoiceScannerEnabled", value).apply()

    var invoiceScannerLabel: String
        get() = prefs.getString("invoiceScannerLabel", "Escanear factura")?.takeIf { it.isNotBlank() } ?: "Escanear factura"
        set(value) = prefs.edit().putString("invoiceScannerLabel", value.trim().take(40).ifBlank { "Escanear factura" }).apply()

    var invoiceScannerRoles: String
        get() = prefs.getString("invoiceScannerRoles", "ADMIN,SUPERVISOR")?.takeIf { it.isNotBlank() } ?: "ADMIN,SUPERVISOR"
        set(value) = prefs.edit().putString("invoiceScannerRoles", value.trim().ifBlank { "ADMIN,SUPERVISOR" }).apply()

    var catalogoNegocioId: String
        get() = prefs.getString("catalogoNegocioId", "") ?: ""
        set(value) = prefs.edit().putString("catalogoNegocioId", value).apply()

    var catalogoSlug: String
        get() = prefs.getString("catalogoSlug", "") ?: ""
        set(value) = prefs.edit().putString("catalogoSlug", value).apply()

    var catalogoBorrador: String
        get() = prefs.getString("catalogoBorrador", "{}") ?: "{}"
        set(value) = prefs.edit().putString("catalogoBorrador", value).apply()

    var catalogoFotosPendientes: String
        get() = prefs.getString("catalogoFotosPendientes", "{}") ?: "{}"
        set(value) = prefs.edit().putString("catalogoFotosPendientes", value).apply()

    var catalogoPendientes: String
        get() = prefs.getString("catalogoPendientes", "{}") ?: "{}"
        set(value) = prefs.edit().putString("catalogoPendientes", value).apply()

    var catalogoBcvPromptShown: Boolean
        get() = prefs.getBoolean("catalogoBcvPromptShown", false)
        set(value) = prefs.edit().putBoolean("catalogoBcvPromptShown", value).apply()

    // --- BLUETOOTH & USB THERMAL PRINTER ---

    var printerConnectionType: String
        get() = prefs.getString("printerConnectionType", "BLE_FUNPRINT") ?: "BLE_FUNPRINT"
        set(value) = prefs.edit().putString("printerConnectionType", value).apply()

    var printerPaperWidth: String
        get() = prefs.getString("printerPaperWidth", "58mm") ?: "58mm"
        set(value) = prefs.edit().putString("printerPaperWidth", value).apply()

    var printerMacAddress: String
        get() = prefs.getString("printerMacAddress", "") ?: ""
        set(value) = prefs.edit().putString("printerMacAddress", value).apply()

    var printerName: String
        get() = prefs.getString("printerName", "") ?: ""
        set(value) = prefs.edit().putString("printerName", value).apply()

    /**
     * Los numeros de medio de pago de la impresora fiscal, en el orden de MediosPagoHka.orden
     * ("01,02,03,..."). Vacio = los de fabrica. Se edita desde Ajustes porque depende de como este
     * programada cada impresora.
     */
    var fiscalMediosPago: String
        get() = prefs.getString("fiscalMediosPago", "") ?: ""
        set(value) = prefs.edit().putString("fiscalMediosPago", value).apply()

    var printerUsbVendorId: Int
        get() = prefs.getInt("printerUsbVendorId", -1)
        set(value) = prefs.edit().putInt("printerUsbVendorId", value).apply()

    var printerUsbProductId: Int
        get() = prefs.getInt("printerUsbProductId", -1)
        set(value) = prefs.edit().putInt("printerUsbProductId", value).apply()

    var printerUsbDeviceName: String
        get() = prefs.getString("printerUsbDeviceName", "") ?: ""
        set(value) = prefs.edit().putString("printerUsbDeviceName", value).apply()

    // --- FISCAL PRINTER SETTINGS (VENEZUELA: The Factory HKA / Bixolon / Dascom) ---

    var isFiscalPrinter: Boolean
        get() = prefs.getBoolean("isFiscalPrinter", false)
        set(value) = prefs.edit().putBoolean("isFiscalPrinter", value).apply()

    var fiscalPrinterBrand: String
        get() = prefs.getString("fiscalPrinterBrand", "The Factory HKA") ?: "The Factory HKA"
        set(value) = prefs.edit().putString("fiscalPrinterBrand", value).apply()

    var fiscalNextNumber: Int
        get() = prefs.getInt("fiscalNextNumber", 0)
        set(value) = prefs.edit().putInt("fiscalNextNumber", value).apply()

    // --- IMPRENTA DIGITAL API (PRIMARY FISCAL INVOICING OPTION) ---

    var isImprentaDigitalEnabled: Boolean
        get() = prefs.getBoolean("isImprentaDigitalEnabled", true)
        set(value) = prefs.edit().putBoolean("isImprentaDigitalEnabled", value).apply()

    var imprentaDigitalBaseUrl: String
        get() = prefs.getString("imprentaDigitalBaseUrl", "") ?: ""
        set(value) = prefs.edit().putString("imprentaDigitalBaseUrl", value).apply()

    var imprentaFallbackEmail: String
        get() = prefs.getString("imprentaFallbackEmail", "") ?: ""
        set(value) = prefs.edit().putString("imprentaFallbackEmail", value).apply()

    /** Numero de documento desde el que se quiere intentar emitir. Vacio = desde UltimoDocumento. */
    var imprentaNumeroDesde: String
        get() = prefs.getString("imprentaNumeroDesde", "") ?: ""
        set(value) = prefs.edit().putString("imprentaNumeroDesde", value.trim().take(20)).apply()

    /**
     * Si el numero de arranque lo cargo el usuario a mano. Mientras sea false, el campo sigue
     * solo al ultimo documento que informa la imprenta.
     */
    var imprentaNumeroDesdeManual: Boolean
        get() = prefs.getBoolean("imprentaNumeroDesdeManual", false)
        set(value) = prefs.edit().putBoolean("imprentaNumeroDesdeManual", value).apply()

    /** Codigo de sucursal con el que se emite. Va en el payload de Emision, campo sucursal. */
    var imprentaSucursal: String
        get() = prefs.getString("imprentaSucursal", "0001") ?: "0001"
        set(value) = prefs.edit().putString("imprentaSucursal", value.trim().take(10)).apply()

    var imprentaDigitalUser: String
        get() = prefs.getString("imprentaDigitalUser", "") ?: ""
        set(value) = prefs.edit().putString("imprentaDigitalUser", value).apply()

    var imprentaDigitalPassword: String
        get() = leerSecreto("imprentaDigitalPassword")
        set(value) = guardarSecreto("imprentaDigitalPassword", value)

    var imprentaDigitalToken: String
        get() = leerSecreto("imprentaDigitalToken")
        set(value) = guardarSecreto("imprentaDigitalToken", value)

    /** Hay configuracion de imprenta escrita en este dispositivo que vale la pena respaldar en la cuenta. */
    fun hasLocalImprentaSettings(): Boolean =
        imprentaDigitalBaseUrl.isNotBlank() || imprentaDigitalUser.isNotBlank() || imprentaDigitalPassword.isNotBlank()

    // --- PANEL FLOTANTE DEL ASISTENTE (tablet) ---
    // -1 significa "todavia no se movio": se abre a la derecha, centrado.

    var assistantPanelX: Float
        get() = prefs.getFloat("assistantPanelX", -1f)
        set(value) = prefs.edit().putFloat("assistantPanelX", value).apply()

    var assistantPanelY: Float
        get() = prefs.getFloat("assistantPanelY", -1f)
        set(value) = prefs.edit().putFloat("assistantPanelY", value).apply()

    // --- VERIFICACION DE PAGO MOVIL (API Conciliacion del BDV) ---
    // Opcional y por cliente: apagada por defecto y sin valores cargados.

    var isPagoMovilVerificacionEnabled: Boolean
        get() = prefs.getBoolean("pagoMovilVerificacionEnabled", false)
        set(value) = prefs.edit().putBoolean("pagoMovilVerificacionEnabled", value).apply()

    /** URL completa del servicio, por ejemplo https://host:444/getMovement */
    var pagoMovilEndpoint: String
        get() = prefs.getString("pagoMovilEndpoint", "") ?: ""
        set(value) = prefs.edit().putString("pagoMovilEndpoint", value).apply()

    var pagoMovilApiKey: String
        get() = leerSecreto("pagoMovilApiKey")
        set(value) = guardarSecreto("pagoMovilApiKey", value)

    /** Telefono del comercio (el que recibe el pago movil). */
    var pagoMovilTelefonoDestino: String
        get() = prefs.getString("pagoMovilTelefonoDestino", "") ?: ""
        set(value) = prefs.edit().putString("pagoMovilTelefonoDestino", value).apply()

    /** Codigo del banco de origen por defecto (0102 = Banco de Venezuela). */
    var pagoMovilBanco: String
        get() = prefs.getString("pagoMovilBanco", "") ?: ""
        set(value) = prefs.edit().putString("pagoMovilBanco", value).apply()

    /** Una escritura local de la configuracion quedo pendiente de subir a la cuenta. */
    var imprentaSettingsPendingPush: Boolean
        get() = prefs.getBoolean("imprentaSettingsPendingPush", false)
        set(value) = prefs.edit().putBoolean("imprentaSettingsPendingPush", value).apply()

    // --- DEVICE REGISTRATION & PERIODIC BACKUP ---

    /**
     * Quien usa este equipo. Se pregunta la primera vez que abre la app y queda guardado; vacio
     * significa que todavia no se pregunto.
     */
    var deviceUser: String
        get() = prefs.getString("deviceUser", "") ?: ""
        set(value) = prefs.edit().putString("deviceUser", value.trim().take(60)).apply()

    var deviceUniqueId: String
        get() {
            var id = prefs.getString("deviceUniqueId", "") ?: ""
            if (id.isBlank()) {
                id = java.util.UUID.randomUUID().toString()
                prefs.edit().putString("deviceUniqueId", id).apply()
            }
            return id
        }
        set(value) = prefs.edit().putString("deviceUniqueId", value).apply()

    var isDeviceLimitBlocked: Boolean
        get() = prefs.getBoolean("isDeviceLimitBlocked", false)
        set(value) = prefs.edit().putBoolean("isDeviceLimitBlocked", value).apply()

    var lastPartialBackupTimestamp: Long
        get() = prefs.getLong("lastPartialBackupTimestamp", 0L)
        set(value) = prefs.edit().putLong("lastPartialBackupTimestamp", value).apply()

    var lastFirebaseEncryptedBackupTimestamp: Long
        get() = prefs.getLong("lastFirebaseEncryptedBackupTimestamp", 0L)
        set(value) = prefs.edit().putLong("lastFirebaseEncryptedBackupTimestamp", value).apply()

    var lastMergedRemoteBackupExportedAtMs: Long
        get() = prefs.getLong("lastMergedRemoteBackupExportedAtMs", 0L)
        set(value) = prefs.edit().putLong("lastMergedRemoteBackupExportedAtMs", value).apply()

    var lastFirebaseEncryptedBackupSummary: String
        get() = prefs.getString("lastFirebaseEncryptedBackupSummary", "") ?: ""
        set(value) = prefs.edit().putString("lastFirebaseEncryptedBackupSummary", value).apply()

    var isForceLiveStreaming: Boolean
        get() = prefs.getBoolean("isForceLiveStreaming", true)
        set(value) = prefs.edit().putBoolean("isForceLiveStreaming", value).apply()

    // --- GEMINI AI ASSISTANT SETTINGS ---
    var isGeminiLearningAiEnabled: Boolean
        get() = prefs.getBoolean("isGeminiLearningAiEnabled", false)
        set(value) = prefs.edit().putBoolean("isGeminiLearningAiEnabled", value).apply()

    var aiLearningMemoryJson: String
        get() = prefs.getString("aiLearningMemoryJson", "[]") ?: "[]"
        set(value) = prefs.edit().putString("aiLearningMemoryJson", value).apply()

    var geminiCustomApiKey: String
        get() = leerSecreto("geminiCustomApiKey")
        set(value) = guardarSecreto("geminiCustomApiKey", value)

    var geminiSelectedModel: String
        get() {
            val saved = prefs.getString("geminiSelectedModel", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
            return if (saved == "gemini-3.5-flash" || saved == "gemini-2.5-flash" || saved.isBlank()) {
                "gemini-3.5-flash-lite"
            } else {
                saved
            }
        }
        set(value) = prefs.edit().putString("geminiSelectedModel", value).apply()

    // --- SUPABASE / CLOUD NETWORK CREDENTIALS ---
    var cloudUsername: String
        get() = prefs.getString("cloudUsername", "") ?: ""
        set(value) = prefs.edit().putString("cloudUsername", value).apply()

    var cloudPassword: String
        get() = prefs.getString("cloudPassword", "") ?: ""
        set(value) = prefs.edit().putString("cloudPassword", value).apply()

    var isCloudConnected: Boolean
        get() = prefs.getBoolean("isCloudConnected", false)
        set(value) = prefs.edit().putBoolean("isCloudConnected", value).apply()

    // --- AUTOMATIC MINIMUM PROFIT MARGIN (OPTIONAL) ---
    var isMinProfitMarginEnabled: Boolean
        get() = prefs.getBoolean("isMinProfitMarginEnabled", false)
        set(value) = prefs.edit().putBoolean("isMinProfitMarginEnabled", value).apply()

    var minProfitMarginPercent: Float
        get() = prefs.getFloat("minProfitMarginPercent", 30.0f)
        set(value) = prefs.edit().putFloat("minProfitMarginPercent", value).apply()

    var isWelcomeSetupCompleted: Boolean
        get() = prefs.getBoolean("isWelcomeSetupCompleted", false)
        set(value) = prefs.edit().putBoolean("isWelcomeSetupCompleted", value).apply()

    // --- SUPABASE-ONLY MIGRATION & BACKUP TRACKING (BLOQUES 3, 4, 7) ---
    var supabaseOnly: Boolean
        get() = prefs.getBoolean("supabaseOnly", true)
        set(value) = prefs.edit().putBoolean("supabaseOnly", value).apply()

    var lastSupabaseBackupTimestamp: Long
        get() = prefs.getLong("lastSupabaseBackupTimestamp", 0L)
        set(value) = prefs.edit().putLong("lastSupabaseBackupTimestamp", value).apply()

    var lastSupabaseMigrationId: String
        get() = prefs.getString("lastSupabaseMigrationId", "") ?: ""
        set(value) = prefs.edit().putString("lastSupabaseMigrationId", value).apply()
}
