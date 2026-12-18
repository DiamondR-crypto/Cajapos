package com.example.ui.assistant

import com.example.data.local.Customer
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.local.Supplier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

@Serializable
enum class AiRuleCategory(val displayName: String) {
    INVENTORY_NAME_CORRECTION("Corrección de nombre"),
    PROFIT_MARGIN("Margen de ganancia"),
    STORE_FACT("Dato de la tienda"),
    SYNONYM("Sinónimo / Alias"),
    QUERY_PATTERN("Patrón / Pregunta repetida"),
    BILLING_USAGE("Uso de facturación")
}

@Serializable
data class AiLearnedRule(
    val id: String = UUID.randomUUID().toString(),
    val category: AiRuleCategory,
    val keywords: List<String>,
    val sourcePhrase: String,
    val learnedValue: String,
    val detailText: String,
    val hitCount: Int = 1,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class LocalPreFilterResult(
    val enrichedPromptLine: String,
    val matchedKeywords: List<String>,
    val matchedRules: List<AiLearnedRule>,
    val filteredProducts: List<Product>,
    val filteredCustomers: List<Customer>,
    val filteredSuppliers: List<Supplier>
)

/**
 * Local adaptive learning memory for the AI Assistant ("Oli").
 * Stores inventory name corrections, profit margins, store clarifications, synonyms,
 * recurring query patterns, and billing usage statistics strictly on-device.
 * Performs a local keyword pre-filter before calling Gemini so only relevant facts
 * and matched local items are attached to the prompt line, saving tokens and latency.
 */
class AiLearningMemoryManager(
    private val prefs: PreferencesManager
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()
    private val _rules = MutableStateFlow<List<AiLearnedRule>>(loadFromPrefs())
    val rules: StateFlow<List<AiLearnedRule>> = _rules.asStateFlow()

    val isEnabled: Boolean
        get() = prefs.isGeminiLearningAiEnabled

    fun deleteRulesByIds(ruleIds: Set<String>) {
        if (ruleIds.isEmpty()) return
        synchronized(lock) {
            val remaining = _rules.value.filterNot { it.id in ruleIds }
            saveToPrefs(remaining)
        }
    }

    fun clearAllMemory() {
        synchronized(lock) {
            saveToPrefs(emptyList())
        }
    }

    // --- RECORDERS / EXTRACTORS ---

    fun recordProductCorrection(
        oldName: String,
        newName: String,
        category: String = "",
        priceUsd: Double? = null
    ) {
        if (!isEnabled) return
        val cleanOld = oldName.trim()
        val cleanNew = newName.trim()
        if (cleanOld.isBlank() || cleanNew.isBlank() || cleanOld.equals(cleanNew, ignoreCase = true)) return

        val keywords = (extractKeywords(cleanOld) + extractKeywords(cleanNew) + extractKeywords(category))
            .distinct()
            .take(10)
        val priceNote = priceUsd?.takeIf { it > 0.0 }?.let { " ($${"%.2f".format(Locale.US, it)})" } ?: ""
        upsertRule(
            category = AiRuleCategory.INVENTORY_NAME_CORRECTION,
            sourcePhrase = cleanOld,
            learnedValue = cleanNew,
            keywords = keywords,
            detailText = "Nombre corregido: \"$cleanOld\" -> \"$cleanNew\"$priceNote"
        )
    }

    fun recordProfitMargin(
        enabled: Boolean,
        percent: Double,
        scopeKeyword: String = "general"
    ) {
        if (!isEnabled) return
        val cleanScope = scopeKeyword.trim().ifBlank { "general" }
        val pctLabel = "${"%.1f".format(Locale.US, percent)}%"
        val stateLabel = if (enabled) "Activo ($pctLabel)" else "Desactivado ($pctLabel ref.)"
        val keywords = (listOf("margen", "ganancia", "porcentaje", "utilidad", "precio", "costo") + extractKeywords(cleanScope))
            .distinct()
            .take(10)

        upsertRule(
            category = AiRuleCategory.PROFIT_MARGIN,
            sourcePhrase = "margen_$cleanScope",
            learnedValue = stateLabel,
            keywords = keywords,
            detailText = "Margen de ganancia ($cleanScope): $stateLabel"
        )
    }

    fun recordStoreFact(
        factKey: String,
        factValue: String,
        extraKeywords: List<String> = emptyList()
    ) {
        if (!isEnabled) return
        val cleanKey = factKey.trim()
        val cleanValue = factValue.trim()
        if (cleanKey.isBlank() || cleanValue.isBlank()) return

        val keywords = (extractKeywords(cleanKey) + extractKeywords(cleanValue) +
            extraKeywords.map { normalizeText(it) } +
            listOf("tienda", "negocio", "empresa", "sucursal", "comercio"))
            .filter { it.length >= 2 }
            .distinct()
            .take(12)

        upsertRule(
            category = AiRuleCategory.STORE_FACT,
            sourcePhrase = cleanKey,
            learnedValue = cleanValue,
            keywords = keywords,
            detailText = "$cleanKey: $cleanValue"
        )
    }

    fun recordSynonym(
        aliasPhrase: String,
        canonicalTarget: String,
        extraKeywords: List<String> = emptyList()
    ) {
        if (!isEnabled) return
        val cleanAlias = aliasPhrase.trim()
        val cleanTarget = canonicalTarget.trim()
        if (cleanAlias.length < 2 || cleanTarget.length < 2 || cleanAlias.equals(cleanTarget, ignoreCase = true)) return

        val keywords = (extractKeywords(cleanAlias) + extractKeywords(cleanTarget) + extraKeywords.map { normalizeText(it) })
            .distinct()
            .take(10)

        upsertRule(
            category = AiRuleCategory.SYNONYM,
            sourcePhrase = cleanAlias,
            learnedValue = cleanTarget,
            keywords = keywords,
            detailText = "Sinónimo: \"$cleanAlias\" equivale a \"$cleanTarget\""
        )
    }

    fun recordBillingPattern(
        customerName: String,
        totalUsd: Double,
        paymentCashUsd: Double,
        paymentMobileBs: Double,
        paymentCardBs: Double,
        paymentCreditUsd: Double,
        paymentCasheaUsd: Double,
        itemNames: List<String>
    ) {
        if (!isEnabled) return

        // 1. Dominant payment channel used in billing
        val channel = when {
            paymentCasheaUsd > 0.01 -> "Cashea"
            paymentCreditUsd > 0.01 -> "Crédito"
            paymentMobileBs > 0.01 -> "Pago Móvil"
            paymentCardBs > 0.01 -> "Punto de Venta / Tarjeta"
            paymentCashUsd > 0.01 -> "Efectivo USD"
            else -> ""
        }
        if (channel.isNotBlank()) {
            upsertRule(
                category = AiRuleCategory.BILLING_USAGE,
                sourcePhrase = "metodo_pago_$channel",
                learnedValue = channel,
                keywords = listOf("pago", "cobro", "factura", "facturacion", "venta", normalizeText(channel)),
                detailText = "Tendencia de cobro en facturación: $channel (últ. $${"%.2f".format(Locale.US, totalUsd)})"
            )
        }

        // 2. Top billed product frequency (keep top 3 items per invoice to avoid clutter)
        itemNames.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(3).forEach { prodName ->
            val kws = (listOf("venta", "factura", "facturacion", "producto", "mas", "vendido") + extractKeywords(prodName))
                .distinct()
                .take(8)
            upsertRule(
                category = AiRuleCategory.BILLING_USAGE,
                sourcePhrase = "frecuente_${normalizeText(prodName)}",
                learnedValue = prodName,
                keywords = kws,
                detailText = "Producto facturado con frecuencia: $prodName"
            )
        }

        // 3. Recurring named customer
        val cleanCustomer = customerName.trim()
        if (cleanCustomer.isNotBlank() &&
            !cleanCustomer.equals("Consumidor Final", ignoreCase = true) &&
            !cleanCustomer.equals("Cliente General", ignoreCase = true)
        ) {
            upsertRule(
                category = AiRuleCategory.BILLING_USAGE,
                sourcePhrase = "cliente_frecuente_${normalizeText(cleanCustomer)}",
                learnedValue = cleanCustomer,
                keywords = (listOf("cliente", "factura", "facturacion", "venta") + extractKeywords(cleanCustomer)).distinct().take(8),
                detailText = "Cliente recurrente en caja: $cleanCustomer"
            )
        }
    }

    /**
     * Automatically learns from natural user prompts:
     * - Explicit synonym teachings ("cuando digo X me refiero a Y", "X es sinónimo de Y", "X significa Y")
     * - Inventory name corrections ("corrige el nombre de X a Y", "no es X se llama Y")
     * - Profit margin statements ("mi margen de ganancia es 35%", "pon margen mínimo de 25%")
     * - Store clarifications ("mi tienda abre de 8 a 6", "el rif de mi negocio es...", etc.)
     * - Repetitive query patterns (tracks hit count by normalized keyword signature)
     */
    fun observeAndLearnFromUserPrompt(rawPrompt: String, products: List<Product>) {
        if (!isEnabled) return
        val clean = rawPrompt.trim()
        if (clean.length < 4) return

        // A. Explicit synonym patterns
        val synonymPatterns = listOf(
            Regex("""cuando\s+(?:digo|pido|escribo|busco)\s+["']?([^"',.;]+?)["']?\s+(?:me\s+refiero\s+a|es|significa|quiero\s+decir)\s+["']?([^"',.;]+?)["']?(?:$|[.,;])""", RegexOption.IGNORE_CASE),
            Regex("""(?:sin[oó]nimo|alias|apodo)\s+(?:de|para)\s+["']?([^"',.;]+?)["']?\s+(?:es|=)\s+["']?([^"',.;]+?)["']?(?:$|[.,;])""", RegexOption.IGNORE_CASE),
            Regex("""["']?([^"',.;]{3,35})["']?\s+(?:es\s+lo\s+mismo\s+que|equivale\s+a|significa)\s+["']?([^"',.;]{3,40})["']?(?:$|[.,;])""", RegexOption.IGNORE_CASE)
        )
        for (regex in synonymPatterns) {
            regex.find(clean)?.let { m ->
                val alias = m.groupValues[1].trim()
                val target = m.groupValues[2].trim()
                if (alias.isNotBlank() && target.isNotBlank()) {
                    val matchedProd = products.firstOrNull {
                        it.name.contains(target, ignoreCase = true) || target.contains(it.name, ignoreCase = true)
                    }
                    recordSynonym(alias, matchedProd?.name ?: target)
                }
            }
        }

        // B. Explicit inventory name corrections
        val nameFixPatterns = listOf(
            Regex("""(?:corrige|cambia|renombra)\s+(?:el\s+nombre\s+)?(?:de\s+)?["']?([^"',.;]+?)["']?\s+(?:a|por)\s+["']?([^"',.;]+?)["']?(?:$|[.,;])""", RegexOption.IGNORE_CASE),
            Regex("""no\s+(?:es|se\s+llama)\s+["']?([^"',.;]+?)["']?\s*[,;]?\s*(?:es|se\s+llama)\s+["']?([^"',.;]+?)["']?(?:$|[.,;])""", RegexOption.IGNORE_CASE)
        )
        for (regex in nameFixPatterns) {
            regex.find(clean)?.let { m ->
                val oldN = m.groupValues[1].trim()
                val newN = m.groupValues[2].trim()
                if (oldN.isNotBlank() && newN.isNotBlank() && !oldN.equals(newN, ignoreCase = true)) {
                    recordProductCorrection(oldN, newN)
                }
            }
        }

        // C. Profit margin definitions in conversation
        val marginRegex = Regex("""(?:margen|ganancia)(?:\s+(?:m[ií]nim[ao]|general|para\s+([a-záéíóúüñ0-9\s]+?)))?\s+(?:es|del?|al|a)\s*([0-9]+(?:[.,][0-9]+)?)\s*%""", RegexOption.IGNORE_CASE)
        marginRegex.find(clean)?.let { m ->
            val scope = m.groupValues[1].trim().ifBlank { "general" }
            val pct = m.groupValues[2].replace(",", ".").toDoubleOrNull()
            if (pct != null && pct in 0.5..500.0) {
                recordProfitMargin(enabled = true, percent = pct, scopeKeyword = scope)
            }
        }

        // D. Store/company clarifications
        val storePatterns = listOf(
            Pair("Horario de la tienda", Regex("""(?:mi|la)?\s*(?:tienda|negocio|local|empresa)\s+(?:abre|trabaja|atiende)\s+([^.;]{4,80})""", RegexOption.IGNORE_CASE)),
            Pair("Horario", Regex("""(?:el\s+)?horario(?:\s+de\s+(?:la\s+)?tienda)?\s+(?:es|son)\s+([^.;]{4,80})""", RegexOption.IGNORE_CASE)),
            Pair("Dirección de la tienda", Regex("""(?:mi|la)?\s*(?:tienda|negocio|local)\s+(?:queda|est[aá](?:\s+ubicad[ao])?)\s+(?:en\s+)?([^.;]{4,90})""", RegexOption.IGNORE_CASE)),
            Pair("Política / Dato de la tienda", Regex("""(?:recuerda\s+que\s+)?(?:en\s+(?:mi|la)\s+tienda|mi\s+negocio|aqu[ií]\s+en\s+la\s+tienda)\s+([^.;]{6,90})""", RegexOption.IGNORE_CASE)),
            Pair("Métodos aceptados", Regex("""(?:aceptamos|trabajamos\s+con)\s+([^.;]{4,80})""", RegexOption.IGNORE_CASE))
        )
        for ((label, regex) in storePatterns) {
            regex.find(clean)?.let { m ->
                val detail = m.groupValues[1].trim()
                if (detail.length >= 4) {
                    recordStoreFact(label, detail)
                }
            }
        }

        // E. Query pattern / repetitive question tracking
        val kws = extractKeywords(clean)
        if (kws.size >= 2 && clean.length >= 8) {
            val signature = kws.sorted().take(4).joinToString("_")
            upsertRule(
                category = AiRuleCategory.QUERY_PATTERN,
                sourcePhrase = signature,
                learnedValue = clean.take(100),
                keywords = kws.take(8),
                detailText = "Consulta frecuente: \"${clean.take(75)}\""
            )
        }
    }

    /**
     * When Gemini resolves a product tool call (e.g. queryInventory, addStock, updateProductPrice),
     * if the user prompt used wording not literally matching the canonical product name, learn the alias.
     */
    fun recordToolResolutionSynonym(userPrompt: String, resolvedProductName: String) {
        if (!isEnabled) return
        val promptKws = extractKeywords(userPrompt)
            .filterNot { it in ACTION_VERBS_STOPWORDS }
        val productKws = extractKeywords(resolvedProductName)
        if (promptKws.isEmpty() || productKws.isEmpty()) return

        // If user keywords already contain most of product keywords, no synonym needed
        val alreadyExact = promptKws.all { pk -> productKws.any { it.contains(pk) || pk.contains(it) } }
        if (alreadyExact) return

        val candidateAlias = promptKws.filter { pk -> productKws.none { it == pk } }.joinToString(" ")
        if (candidateAlias.length >= 3) {
            recordSynonym(
                aliasPhrase = candidateAlias,
                canonicalTarget = resolvedProductName,
                extraKeywords = productKws
            )
        }
    }

    // --- LOCAL PRE-FILTER & SYNONYM RESOLUTION ---

    /**
     * Expands a raw product query using learned SYNONYM and INVENTORY_NAME_CORRECTION rules
     * so local fast paths in ConversationalAssistantEngine resolve synonymous product requests offline.
     */
    fun expandProductQueryTerms(rawQuery: String): List<String> {
        val normalized = normalizeText(rawQuery)
        if (normalized.isBlank() || !isEnabled) return listOf(rawQuery)

        val candidates = linkedSetOf(rawQuery.trim())
        val currentRules = _rules.value
        currentRules.forEach { rule ->
            if (rule.category == AiRuleCategory.SYNONYM || rule.category == AiRuleCategory.INVENTORY_NAME_CORRECTION) {
                val srcNorm = normalizeText(rule.sourcePhrase)
                val targetNorm = normalizeText(rule.learnedValue)
                if (srcNorm.isNotBlank() && (normalized.contains(srcNorm) || rule.keywords.any { normalized.contains(it) })) {
                    candidates.add(rule.learnedValue)
                } else if (targetNorm.isNotBlank() && normalized.contains(targetNorm)) {
                    candidates.add(rule.sourcePhrase)
                }
            }
        }
        return candidates.toList()
    }

    /**
     * Builds a local keyword pre-filter before sending requests to Gemini.
     * - Extracts meaningful keywords from the prompt
     * - Matches learned rules (name corrections, margins, store facts, synonyms, recurring queries, billing)
     * - Filters local products, customers, and suppliers by matched keywords (expanded with synonyms)
     * - Appends matched keywords & compact local context onto the request line sent to Gemini
     */
    fun buildLocalPreFilter(
        rawPrompt: String,
        products: List<Product>,
        customers: List<Customer>,
        suppliers: List<Supplier>,
        storeName: String = "",
        storeRif: String = "",
        storePhone: String = "",
        storeAddress: String = "",
        minProfitMarginPercent: Double? = null
    ): LocalPreFilterResult {
        val cleanPrompt = rawPrompt.trim()
        val baseKeywords = extractKeywords(cleanPrompt)

        if (!isEnabled) {
            return LocalPreFilterResult(
                enrichedPromptLine = cleanPrompt,
                matchedKeywords = baseKeywords,
                matchedRules = emptyList(),
                filteredProducts = products.take(45),
                filteredCustomers = customers.take(30),
                filteredSuppliers = suppliers
            )
        }

        val normPrompt = normalizeText(cleanPrompt)
        val currentRules = _rules.value

        // 1. Score & match learned rules against prompt keywords
        val scoredRules = currentRules.mapNotNull { rule ->
            val srcNorm = normalizeText(rule.sourcePhrase)
            val valNorm = normalizeText(rule.learnedValue)
            var score = 0
            if (srcNorm.isNotBlank() && normPrompt.contains(srcNorm)) score += 6
            if (valNorm.isNotBlank() && normPrompt.contains(valNorm)) score += 4
            val kwHits = rule.keywords.count { kw ->
                baseKeywords.any { bk -> bk == kw || (bk.length >= 4 && kw.contains(bk)) || (kw.length >= 4 && bk.contains(kw)) }
            }
            score += kwHits * 3

            // Always include active profit margin or store facts if prompt asks about pricing/store/general margin
            if (rule.category == AiRuleCategory.PROFIT_MARGIN &&
                baseKeywords.any { it in listOf("precio", "costo", "margen", "ganancia", "venta", "calcula", "producto") }
            ) {
                score += 4
            }
            if (rule.category == AiRuleCategory.STORE_FACT &&
                baseKeywords.any { it in listOf("tienda", "negocio", "empresa", "rif", "direccion", "horario", "telefono", "factura", "pago") }
            ) {
                score += 4
            }
            if (score > 0) rule to (score * 10 + rule.hitCount) else null
        }.sortedByDescending { it.second }
            .map { it.first }
            .take(6)

        // 2. Expand search keywords with learned synonyms & name corrections
        val expandedKeywords = linkedSetOf<String>()
        expandedKeywords.addAll(baseKeywords)
        scoredRules.forEach { rule ->
            if (rule.category == AiRuleCategory.SYNONYM || rule.category == AiRuleCategory.INVENTORY_NAME_CORRECTION) {
                expandedKeywords.addAll(extractKeywords(rule.learnedValue))
                expandedKeywords.addAll(extractKeywords(rule.sourcePhrase))
            }
        }

        // 3. Pre-filter local inventory, customers, and suppliers using expanded keywords
        val matchedProducts = if (expandedKeywords.isNotEmpty()) {
            products.mapNotNull { p ->
                val haystack = normalizeText("${p.name} ${p.code} ${p.category}")
                val hits = expandedKeywords.count { kw -> haystack.contains(kw) }
                if (hits > 0) p to hits else null
            }.sortedByDescending { it.second }.map { it.first }.take(18)
        } else {
            emptyList()
        }
        val finalProducts = if (matchedProducts.isNotEmpty()) matchedProducts else products.take(18)

        val matchedCustomers = if (expandedKeywords.isNotEmpty()) {
            customers.filter { c ->
                val haystack = normalizeText("${c.name} ${c.documentId} ${c.phone}")
                expandedKeywords.any { kw -> haystack.contains(kw) }
            }.take(12)
        } else {
            emptyList()
        }
        val finalCustomers = if (matchedCustomers.isNotEmpty()) matchedCustomers else customers.take(12)

        val matchedSuppliers = if (expandedKeywords.isNotEmpty()) {
            suppliers.filter { s ->
                val haystack = normalizeText("${s.name} ${s.documentId}")
                expandedKeywords.any { kw -> haystack.contains(kw) }
            }.take(12)
        } else {
            emptyList()
        }
        val finalSuppliers = if (matchedSuppliers.isNotEmpty()) matchedSuppliers else suppliers.take(15)

        // 4. Build concise local pre-filter metadata attached directly on the request line
        val filterFragments = mutableListOf<String>()

        val displayKeywords = expandedKeywords.take(8).toList()
        if (displayKeywords.isNotEmpty()) {
            filterFragments.add("claves=${displayKeywords.joinToString(",")}")
        }

        if (scoredRules.isNotEmpty()) {
            val rulesSummary = scoredRules.joinToString("; ") { rule ->
                when (rule.category) {
                    AiRuleCategory.INVENTORY_NAME_CORRECTION -> "nombre(${rule.sourcePhrase}->${rule.learnedValue})"
                    AiRuleCategory.SYNONYM -> "sinonimo(${rule.sourcePhrase}=${rule.learnedValue})"
                    AiRuleCategory.PROFIT_MARGIN -> "margen(${rule.learnedValue})"
                    AiRuleCategory.STORE_FACT -> "${rule.sourcePhrase}:${rule.learnedValue}"
                    AiRuleCategory.QUERY_PATTERN -> "patron(${rule.hitCount}x)"
                    AiRuleCategory.BILLING_USAGE -> "facturacion(${rule.detailText})"
                }
            }
            filterFragments.add("reglas=[$rulesSummary]")
        }

        if (matchedProducts.isNotEmpty()) {
            val prodHint = matchedProducts.take(5).joinToString("; ") {
                "${it.name}: $${it.priceUsd} (stock ${if (it.isRecipe) "receta" else it.stock.toString()})"
            }
            filterFragments.add("productos_locales=[$prodHint]")
        }

        if (minProfitMarginPercent != null && minProfitMarginPercent > 0.0) {
            filterFragments.add("margen_min=${"%.1f".format(Locale.US, minProfitMarginPercent)}%")
        }

        if (storeName.isNotBlank() &&
            baseKeywords.any { it in listOf("tienda", "negocio", "empresa", "rif", "direccion", "telefono", "factura", "ticket") }
        ) {
            val storeSnippet = listOfNotNull(
                storeName.takeIf { it.isNotBlank() },
                storeRif.takeIf { it.isNotBlank() }?.let { "RIF $it" },
                storePhone.takeIf { it.isNotBlank() }?.let { "Tel $it" },
                storeAddress.takeIf { it.isNotBlank() }
            ).joinToString(", ")
            if (storeSnippet.isNotBlank()) {
                filterFragments.add("tienda=[$storeSnippet]")
            }
        }

        val enrichedLine = if (filterFragments.isNotEmpty()) {
            "$cleanPrompt [FILTRO_LOCAL_IA | ${filterFragments.joinToString(" | ")}]"
        } else {
            cleanPrompt
        }

        return LocalPreFilterResult(
            enrichedPromptLine = enrichedLine,
            matchedKeywords = displayKeywords,
            matchedRules = scoredRules,
            filteredProducts = finalProducts,
            filteredCustomers = finalCustomers,
            filteredSuppliers = finalSuppliers
        )
    }

    // --- INTERNAL STORAGE & TEXT NORMALIZATION ---

    private fun upsertRule(
        category: AiRuleCategory,
        sourcePhrase: String,
        learnedValue: String,
        keywords: List<String>,
        detailText: String
    ) {
        val cleanSource = sourcePhrase.trim()
        val cleanValue = learnedValue.trim()
        if (cleanSource.isBlank() || cleanValue.isBlank()) return

        val normSource = normalizeText(cleanSource)
        synchronized(lock) {
            val current = _rules.value.toMutableList()
            val existingIdx = current.indexOfFirst {
                it.category == category && normalizeText(it.sourcePhrase) == normSource
            }
            val now = System.currentTimeMillis()
            if (existingIdx >= 0) {
                val old = current[existingIdx]
                val mergedKeywords = (old.keywords + keywords).distinct().take(12)
                current[existingIdx] = old.copy(
                    keywords = mergedKeywords,
                    learnedValue = cleanValue,
                    detailText = detailText,
                    hitCount = old.hitCount + 1,
                    updatedAtMs = now
                )
            } else {
                current.add(
                    0,
                    AiLearnedRule(
                        category = category,
                        keywords = keywords.distinct().take(12),
                        sourcePhrase = cleanSource,
                        learnedValue = cleanValue,
                        detailText = detailText,
                        hitCount = 1,
                        updatedAtMs = now
                    )
                )
            }
            val sortedCapped = current
                .sortedWith(compareByDescending<AiLearnedRule> { it.updatedAtMs }.thenByDescending { it.hitCount })
                .take(MAX_RULES)
            saveToPrefs(sortedCapped)
        }
    }

    private fun loadFromPrefs(): List<AiLearnedRule> {
        val raw = prefs.aiLearningMemoryJson
        if (raw.isBlank() || raw == "[]") return emptyList()
        return try {
            json.decodeFromString<List<AiLearnedRule>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveToPrefs(list: List<AiLearnedRule>) {
        _rules.value = list
        prefs.aiLearningMemoryJson = try {
            json.encodeToString(list)
        } catch (_: Exception) {
            "[]"
        }
    }

    private fun extractKeywords(input: String): List<String> {
        val normalized = normalizeText(input)
        return normalized.split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in SPANISH_STOPWORDS }
            .distinct()
    }

    private fun normalizeText(input: String): String {
        val decomposed = Normalizer.normalize(input.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    }

    companion object {
        private const val MAX_RULES = 150

        private val SPANISH_STOPWORDS = setOf(
            "que", "como", "cual", "cuales", "cuanto", "cuanta", "cuantos", "cuantas",
            "para", "por", "con", "sin", "sobre", "entre", "desde", "hasta", "hacia",
            "los", "las", "uno", "una", "unos", "unas", "del", "al", "este", "esta",
            "estos", "estas", "ese", "esa", "esos", "esas", "pero", "porque", "donde",
            "cuando", "quien", "favor", "hola", "oli", "dime", "dame", "quiero",
            "puedes", "podrias", "tienes", "tengo", "hay", "esta", "estan", "son", "fue",
            "muy", "mas", "menos", "todo", "toda", "todos", "todas", "algo", "nada"
        )

        private val ACTION_VERBS_STOPWORDS = setOf(
            "buscar", "busca", "consultar", "consulta", "precio", "stock", "existencias",
            "cantidad", "cuanto", "cuesta", "vale", "cambia", "cambiar", "actualiza",
            "actualizar", "agrega", "agregar", "suma", "sumar", "anade", "producto",
            "productos", "inventario", "dime", "ver", "mostrar", "muestra", "pon", "ponle"
        )
    }
}
