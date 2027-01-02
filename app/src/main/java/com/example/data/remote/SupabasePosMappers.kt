package com.example.data.remote

import com.example.data.local.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.roundToLong

object SupabasePosMappers {

    private val compactJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    // ---- Deterministic Cloud IDs (Bloque 3 Specification) ----

    fun productCloudId(code: String, name: String): String {
        val cleanCode = code.trim().lowercase()
        return if (cleanCode.isNotBlank()) "p:$cleanCode" else "p:name:${name.trim().lowercase()}"
    }

    fun productCloudId(product: Product): String =
        productCloudId(product.code, product.name)

    fun customerCloudId(documentId: String, name: String): String {
        val doc = documentId.trim().uppercase()
        return if (doc.isNotBlank()) "c:$doc" else "c:name:${name.trim().lowercase()}"
    }

    fun customerCloudId(customer: Customer): String =
        customerCloudId(customer.documentId, customer.name)

    fun supplierCloudId(documentId: String, name: String): String {
        val doc = documentId.trim().uppercase()
        return if (doc.isNotBlank()) "sup:$doc" else "sup:name:${name.trim().lowercase()}"
    }

    fun supplierCloudId(supplier: Supplier): String =
        supplierCloudId(supplier.documentId, supplier.name)

    fun saleCloudId(sale: Sale): String {
        val cents = abs((sale.totalUsd * 100.0).roundToLong())
        return "s:${sale.timestamp}:$cents"
    }

    fun saleItemCloudId(saleCloudId: String, index: Int): String =
        "si:$saleCloudId:$index"

    fun purchaseInvoiceCloudId(invoice: PurchaseInvoice): String =
        "pi:${invoice.invoiceNumber.trim()}:${invoice.timestamp}"

    fun deliveryNoteCloudId(note: DeliveryNote): String =
        "dn:${note.noteNumber.trim()}:${note.timestamp}"

    fun deliveryNoteItemCloudId(dnCloudId: String, index: Int): String =
        "dni:$dnCloudId:$index"

    fun quoteCloudId(quote: Quote): String =
        "q:${quote.quoteNumber.trim()}:${quote.timestamp}"

    fun quoteItemCloudId(qCloudId: String, index: Int): String =
        "qi:$qCloudId:$index"

    fun expenseCloudId(expense: Expense): String {
        val cents = abs((expense.amountUsd * 100.0).roundToLong())
        return "e:${expense.timestamp}:$cents"
    }

    fun userCloudId(username: String): String =
        "u:${username.trim().lowercase()}"

    fun casheaSettlementCloudId(settlement: CasheaSettlement): String {
        val cents = abs((settlement.grossAmountUsd * 100.0).roundToLong())
        return "cs:${settlement.settlementDate}:$cents"
    }

    fun terminalRecordCloudId(record: PosTerminalRecord): String =
        "ptr:${record.transactionTimestamp}:${record.receiptNumber.trim()}"

    // ---- Combo JSON rewriting (local Int IDs <-> pos_products text IDs) ----

    fun rewriteComboItemsToCloud(
        comboItemsJson: String,
        catalogByLocalId: Map<Int, Product>,
        idMapLocalToCloud: Map<Int, String> = emptyMap()
    ): String {
        if (comboItemsJson.isBlank()) return ""
        val localComps = try {
            compactJson.decodeFromString<List<ComboComponent>>(comboItemsJson)
        } catch (_: Exception) {
            // Already cloud JSON? Keep as-is if valid CloudComboComponent list.
            return try {
                val alreadyCloud = compactJson.decodeFromString<List<CloudComboComponent>>(comboItemsJson)
                compactJson.encodeToString(alreadyCloud)
            } catch (_: Exception) {
                comboItemsJson
            }
        }
        val cloudComps = localComps.map { comp ->
            val targetProd = catalogByLocalId[comp.productId]
            val resolvedCloudId = idMapLocalToCloud[comp.productId]
                ?: targetProd?.let { productCloudId(it) }
                ?: productCloudId("", comp.productName)
            CloudComboComponent(
                productId = resolvedCloudId,
                productName = targetProd?.name ?: comp.productName,
                quantity = comp.quantity
            )
        }
        return compactJson.encodeToString(cloudComps)
    }

    fun resolveComboItemsFromCloud(
        cloudComboJson: String,
        catalogByCloudId: Map<String, Product>,
        catalogByNameLower: Map<String, Product> = emptyMap()
    ): String {
        if (cloudComboJson.isBlank()) return ""
        // Try cloud format first (productId: String starting with "p:" or non-numeric)
        try {
            val cloudComps = compactJson.decodeFromString<List<CloudComboComponent>>(cloudComboJson)
            val localComps = cloudComps.mapNotNull { comp ->
                val target = catalogByCloudId[comp.productId]
                    ?: catalogByNameLower[comp.productName.trim().lowercase()]
                    ?: return@mapNotNull null
                ComboComponent(
                    productId = target.id,
                    productName = target.name,
                    quantity = comp.quantity
                )
            }
            return compactJson.encodeToString(localComps)
        } catch (_: Exception) {
            // Fallback: maybe it was saved as local ComboComponent list already
            return try {
                val localComps = compactJson.decodeFromString<List<ComboComponent>>(cloudComboJson)
                compactJson.encodeToString(localComps)
            } catch (_: Exception) {
                ""
            }
        }
    }

    /**
     * Expands line items into net stock deltas per `pos_products` cloud ID.
     * Same domain rule as FirestoreMappers: recipes do not deduct stock; combos expand into components.
     */
    fun expandStockDeltas(
        lineItems: List<Pair<Int, Double>>,
        catalogProducts: List<Product>,
        multiplier: Double,
        localToCloudMap: Map<Int, String> = emptyMap()
    ): List<PosStockDeltaItem> {
        val acc = linkedMapOf<String, Double>()
        for ((productId, qty) in lineItems) {
            if (qty <= 0.0) continue
            val product = catalogProducts.find { it.id == productId } ?: continue
            if (product.isRecipe) continue
            if (product.isCombo) {
                for (comp in product.getComboComponents()) {
                    val sub = catalogProducts.find { it.id == comp.productId } ?: continue
                    if (sub.isRecipe) continue
                    val cloudId = localToCloudMap[sub.id] ?: productCloudId(sub)
                    val delta = comp.quantity * qty * multiplier
                    acc[cloudId] = (acc[cloudId] ?: 0.0) + delta
                }
            } else {
                val cloudId = localToCloudMap[product.id] ?: productCloudId(product)
                val delta = qty * multiplier
                acc[cloudId] = (acc[cloudId] ?: 0.0) + delta
            }
        }
        return acc.entries.map { (pid, d) -> PosStockDeltaItem(productId = pid, delta = d) }
    }

    // ---- Entity <-> Supabase DTO conversions ----

    fun Product.toSupaProduct(
        ownerEmail: String,
        ownerUid: String,
        cloudId: String = productCloudId(this),
        cloudComboJson: String
    ): SupaProduct = SupaProduct(
        id = cloudId,
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        code = code,
        barcode = barcode,
        name = name,
        category = category.ifBlank { "General" },
        priceUsd = priceUsd,
        costPriceUsd = maxOf(0.0, costPriceUsd),
        stock = maxOf(0.0, stock),
        invoiceNumber = invoiceNumber,
        isTaxExempt = isTaxExempt,
        hasCommission = hasCommission,
        commissionPercentage = commissionPercentage,
        commissionAmountUsd = commissionAmountUsd,
        isRecipe = isRecipe,
        isCombo = isCombo,
        comboItemsJson = cloudComboJson,
        allowDecimalQuantity = allowDecimalQuantity,
        isPriceModifiable = isPriceModifiable,
        wholesalePriceUsd = wholesalePriceUsd,
        aisleNumber = aisleNumber,
        aisleQuantity = aisleQuantity,
        depotQuantity = depotQuantity,
        counterQuantity = counterQuantity,
        minStockAlertQuantity = minStockAlertQuantity,
        isLowStockAlertEnabled = isLowStockAlertEnabled
    )

    fun Product.toSupaProductUpsertNoStock(
        ownerEmail: String,
        ownerUid: String,
        cloudId: String = productCloudId(this),
        cloudComboJson: String
    ): SupaProductUpsertNoStock = SupaProductUpsertNoStock(
        id = cloudId,
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        code = code,
        barcode = barcode,
        name = name,
        category = category.ifBlank { "General" },
        priceUsd = priceUsd,
        costPriceUsd = maxOf(0.0, costPriceUsd),
        invoiceNumber = invoiceNumber,
        isTaxExempt = isTaxExempt,
        hasCommission = hasCommission,
        commissionPercentage = commissionPercentage,
        commissionAmountUsd = commissionAmountUsd,
        isRecipe = isRecipe,
        isCombo = isCombo,
        comboItemsJson = cloudComboJson,
        allowDecimalQuantity = allowDecimalQuantity,
        isPriceModifiable = isPriceModifiable,
        wholesalePriceUsd = wholesalePriceUsd,
        aisleNumber = aisleNumber,
        aisleQuantity = aisleQuantity,
        depotQuantity = depotQuantity,
        counterQuantity = counterQuantity,
        minStockAlertQuantity = minStockAlertQuantity,
        isLowStockAlertEnabled = isLowStockAlertEnabled
    )

    fun SupaProduct.toLocalProduct(
        existingLocal: Product? = null,
        resolvedLocalComboJson: String = ""
    ): Product = Product(
        id = existingLocal?.id ?: 0,
        code = code,
        barcode = barcode,
        name = name,
        category = category.ifBlank { "General" },
        priceUsd = priceUsd,
        stock = existingLocal?.stock ?: maxOf(0.0, stock),
        costPriceUsd = maxOf(0.0, costPriceUsd),
        invoiceNumber = invoiceNumber,
        isTaxExempt = isTaxExempt,
        hasCommission = hasCommission,
        commissionPercentage = commissionPercentage,
        commissionAmountUsd = commissionAmountUsd,
        isRecipe = isRecipe,
        isCombo = isCombo,
        comboItemsJson = resolvedLocalComboJson,
        allowDecimalQuantity = allowDecimalQuantity,
        isPriceModifiable = isPriceModifiable,
        wholesalePriceUsd = wholesalePriceUsd,
        aisleNumber = aisleNumber,
        aisleQuantity = aisleQuantity,
        depotQuantity = depotQuantity,
        counterQuantity = counterQuantity,
        minStockAlertQuantity = minStockAlertQuantity,
        isLowStockAlertEnabled = isLowStockAlertEnabled
    )

    fun Customer.toSupaCustomer(
        ownerEmail: String,
        ownerUid: String,
        cloudId: String = customerCloudId(this)
    ): SupaCustomer = SupaCustomer(
        id = cloudId,
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        name = name,
        documentId = documentId,
        address = address,
        phone = phone,
        email = email,
        clientType = clientType.ifBlank { "PERSONA_NATURAL" },
        isWithholdingAgent = isWithholdingAgent,
        ivaRetentionPercentage = ivaRetentionPercentage,
        islrRetentionPercentage = islrRetentionPercentage
    )

    fun SupaCustomer.toLocalCustomer(existingId: Int = 0): Customer = Customer(
        id = existingId,
        name = name,
        documentId = documentId,
        address = address,
        phone = phone,
        email = email,
        clientType = clientType.ifBlank { "PERSONA_NATURAL" },
        isWithholdingAgent = isWithholdingAgent,
        ivaRetentionPercentage = ivaRetentionPercentage,
        islrRetentionPercentage = islrRetentionPercentage
    )

    fun Supplier.toSupaSupplier(
        ownerEmail: String,
        ownerUid: String,
        cloudId: String = supplierCloudId(this)
    ): SupaSupplier = SupaSupplier(
        id = cloudId,
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        name = name,
        documentId = documentId,
        phone = phone,
        address = address
    )

    fun SupaSupplier.toLocalSupplier(existingId: Int = 0): Supplier = Supplier(
        id = existingId,
        name = name,
        documentId = documentId,
        phone = phone,
        address = address
    )

    fun Sale.toSupaSale(
        ownerEmail: String,
        ownerUid: String,
        deviceId: String,
        cloudId: String = saleCloudId(this)
    ): SupaSale = SupaSale(
        id = cloudId,
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        customerName = customerName,
        customerDocument = customerDocument,
        timestamp = timestamp,
        rateBcv = maxOf(0.0, rateBcv),
        totalUsd = totalUsd,
        totalBs = totalBs,
        paymentCashUsd = paymentCashUsd,
        paymentMobileBs = paymentMobileBs,
        paymentCardBs = paymentCardBs,
        paymentCreditUsd = paymentCreditUsd,
        paymentCasheaUsd = paymentCasheaUsd,
        paymentBiopagoBs = paymentBiopagoBs,
        paymentCashBs = paymentCashBs,
        paymentDivisasElectronicasUsd = paymentDivisasElectronicasUsd,
        isCreditPaid = isCreditPaid,
        creditPaidAmountUsd = creditPaidAmountUsd,
        creditDueDate = creditDueDate,
        creditNotes = creditNotes,
        igtfUsd = igtfUsd,
        igtfBs = igtfBs,
        baseTaxableUsd = baseTaxableUsd,
        baseExemptUsd = baseExemptUsd,
        ivaUsd = ivaUsd,
        discountUsd = discountUsd,
        cashierName = cashierName,
        cashRegisterNumber = cashRegisterNumber,
        totalCommissionUsd = totalCommissionUsd,
        retencionIvaUsd = retencionIvaUsd,
        retencionIvaPercentage = retencionIvaPercentage,
        retencionIslrUsd = retencionIslrUsd,
        retencionIslrPercentage = retencionIslrPercentage,
        withholdingVoucherNumber = withholdingVoucherNumber,
        withholdingStatus = withholdingStatus.ifBlank { "SIN_RETENCION" },
        customerEmail = customerEmail,
        fiscalStatus = fiscalStatus.ifBlank { "NO_APLICA" },
        fiscalDocNumber = fiscalDocNumber,
        createdByDevice = deviceId,
        anulada = if (anulada) true else null
    )

    fun SupaSale.toLocalSale(existingId: Int = 0): Sale = Sale(
        id = existingId,
        customerName = customerName,
        customerDocument = customerDocument,
        timestamp = timestamp,
        rateBcv = maxOf(0.0, rateBcv),
        totalUsd = totalUsd,
        totalBs = totalBs,
        paymentCashUsd = paymentCashUsd,
        paymentMobileBs = paymentMobileBs,
        paymentCardBs = paymentCardBs,
        paymentCreditUsd = paymentCreditUsd,
        paymentCasheaUsd = paymentCasheaUsd,
        paymentBiopagoBs = paymentBiopagoBs,
        paymentCashBs = paymentCashBs,
        paymentDivisasElectronicasUsd = paymentDivisasElectronicasUsd,
        isCreditPaid = isCreditPaid,
        creditPaidAmountUsd = creditPaidAmountUsd,
        creditDueDate = creditDueDate,
        creditNotes = creditNotes,
        igtfUsd = igtfUsd,
        igtfBs = igtfBs,
        baseTaxableUsd = baseTaxableUsd,
        baseExemptUsd = baseExemptUsd,
        ivaUsd = ivaUsd,
        discountUsd = discountUsd,
        cashierName = cashierName,
        cashRegisterNumber = cashRegisterNumber,
        totalCommissionUsd = totalCommissionUsd,
        retencionIvaUsd = retencionIvaUsd,
        retencionIvaPercentage = retencionIvaPercentage,
        retencionIslrUsd = retencionIslrUsd,
        retencionIslrPercentage = retencionIslrPercentage,
        withholdingVoucherNumber = withholdingVoucherNumber,
        withholdingStatus = withholdingStatus.ifBlank { "SIN_RETENCION" },
        customerEmail = customerEmail,
        fiscalStatus = fiscalStatus.ifBlank { "NO_APLICA" },
        fiscalDocNumber = fiscalDocNumber,
        anulada = anulada == true
    )

    fun SaleItem.toSupaSaleItem(
        ownerEmail: String,
        saleCloudId: String,
        index: Int,
        productCloudId: String
    ): SupaSaleItem = SupaSaleItem(
        id = saleItemCloudId(saleCloudId, index),
        ownerEmail = ownerEmail.trim().lowercase(),
        saleId = saleCloudId,
        productId = productCloudId,
        productName = productName,
        quantity = quantity,
        priceUsd = priceUsd,
        isTaxExempt = isTaxExempt,
        commissionUsd = commissionUsd
    )

    fun SupaSaleItem.toLocalSaleItem(localSaleId: Int, localProductId: Int): SaleItem = SaleItem(
        id = 0,
        saleId = localSaleId,
        productId = localProductId,
        productName = productName,
        quantity = quantity,
        priceUsd = priceUsd,
        isTaxExempt = isTaxExempt,
        commissionUsd = commissionUsd
    )

    fun PurchaseInvoice.toSupaPurchaseInvoice(
        ownerEmail: String,
        ownerUid: String,
        supplierCloudId: String,
        cloudId: String = purchaseInvoiceCloudId(this)
    ): SupaPurchaseInvoice = SupaPurchaseInvoice(
        id = cloudId,
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        supplierId = supplierCloudId,
        invoiceNumber = invoiceNumber,
        timestamp = timestamp,
        totalAmount = totalAmount,
        description = description,
        isPaid = isPaid,
        paidTimestamp = paidTimestamp,
        dueDate = dueDate,
        paymentNotes = paymentNotes,
        subtotalUsd = subtotalUsd,
        taxAmountUsd = taxAmountUsd,
        retencionIvaUsd = retencionIvaUsd,
        retencionIvaPercentage = retencionIvaPercentage,
        retencionIslrUsd = retencionIslrUsd,
        retencionIslrPercentage = retencionIslrPercentage,
        withholdingVoucherNumber = withholdingVoucherNumber,
        withholdingStatus = withholdingStatus.ifBlank { "NO_APLICA" }
    )

    fun SupaPurchaseInvoice.toLocalPurchaseInvoice(existingId: Int = 0, localSupplierId: Int): PurchaseInvoice =
        PurchaseInvoice(
            id = existingId,
            supplierId = localSupplierId,
            invoiceNumber = invoiceNumber,
            timestamp = timestamp,
            totalAmount = totalAmount,
            description = description,
            isPaid = isPaid,
            paidTimestamp = paidTimestamp,
            dueDate = dueDate,
            paymentNotes = paymentNotes,
            subtotalUsd = subtotalUsd,
            taxAmountUsd = taxAmountUsd,
            retencionIvaUsd = retencionIvaUsd,
            retencionIvaPercentage = retencionIvaPercentage,
            retencionIslrUsd = retencionIslrUsd,
            retencionIslrPercentage = retencionIslrPercentage,
            withholdingVoucherNumber = withholdingVoucherNumber,
            withholdingStatus = withholdingStatus.ifBlank { "NO_APLICA" }
        )

    fun DeliveryNote.toSupaDeliveryNote(
        ownerEmail: String,
        ownerUid: String,
        cloudId: String = deliveryNoteCloudId(this)
    ): SupaDeliveryNote = SupaDeliveryNote(
        id = cloudId,
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        noteNumber = noteNumber,
        customerName = customerName,
        customerDocument = customerDocument,
        recipientName = recipientName,
        reasonOrObservation = reasonOrObservation,
        timestamp = timestamp,
        totalEstimatedUsd = totalEstimatedUsd,
        totalEstimatedBs = totalEstimatedBs,
        rateBcv = maxOf(0.0, rateBcv),
        status = status.ifBlank { "ENTREGADO" },
        cashierName = cashierName,
        cashRegisterNumber = cashRegisterNumber,
        displayCurrency = displayCurrency.ifBlank { "USD" }
    )

    fun SupaDeliveryNote.toLocalDeliveryNote(existingId: Int = 0): DeliveryNote = DeliveryNote(
        id = existingId,
        noteNumber = noteNumber,
        customerName = customerName,
        customerDocument = customerDocument,
        recipientName = recipientName,
        reasonOrObservation = reasonOrObservation,
        timestamp = timestamp,
        totalEstimatedUsd = totalEstimatedUsd,
        totalEstimatedBs = totalEstimatedBs,
        rateBcv = maxOf(0.0, rateBcv),
        status = status.ifBlank { "ENTREGADO" },
        cashierName = cashierName,
        cashRegisterNumber = cashRegisterNumber,
        displayCurrency = displayCurrency.ifBlank { "USD" }
    )

    fun DeliveryNoteItem.toSupaDeliveryNoteItem(
        ownerEmail: String,
        dnCloudId: String,
        index: Int,
        productCloudId: String
    ): SupaDeliveryNoteItem = SupaDeliveryNoteItem(
        id = deliveryNoteItemCloudId(dnCloudId, index),
        ownerEmail = ownerEmail.trim().lowercase(),
        deliveryNoteId = dnCloudId,
        productId = productCloudId,
        productName = productName,
        quantity = quantity,
        priceUsd = priceUsd
    )

    fun SupaDeliveryNoteItem.toLocalDeliveryNoteItem(localDnId: Int, localProductId: Int): DeliveryNoteItem =
        DeliveryNoteItem(
            id = 0,
            deliveryNoteId = localDnId,
            productId = localProductId,
            productName = productName,
            quantity = quantity,
            priceUsd = priceUsd
        )

    fun Expense.toSupaExpense(
        ownerEmail: String,
        ownerUid: String,
        cloudId: String = expenseCloudId(this)
    ): SupaExpense = SupaExpense(
        id = cloudId,
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        category = category,
        invoiceNumber = invoiceNumber,
        amountUsd = amountUsd,
        amountBs = amountBs,
        bcvRateUsed = maxOf(0.0, bcvRateUsed),
        paymentMethod = paymentMethod,
        description = description,
        timestamp = timestamp,
        registeredBy = registeredBy
    )

    fun SupaExpense.toLocalExpense(existingId: Int = 0): Expense = Expense(
        id = existingId,
        category = category,
        invoiceNumber = invoiceNumber,
        amountUsd = amountUsd,
        amountBs = amountBs,
        bcvRateUsed = maxOf(0.0, bcvRateUsed),
        paymentMethod = paymentMethod,
        description = description,
        timestamp = timestamp,
        registeredBy = registeredBy
    )

    fun Quote.toSupaQuote(
        ownerEmail: String,
        ownerUid: String,
        cloudId: String = quoteCloudId(this)
    ): SupaQuote = SupaQuote(
        id = cloudId,
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        quoteNumber = quoteNumber,
        customerName = customerName,
        customerDocument = customerDocument,
        customerPhone = customerPhone,
        timestamp = timestamp,
        validityDays = validityDays,
        validUntil = validUntil,
        rateBcv = maxOf(0.0, rateBcv),
        baseTaxableUsd = baseTaxableUsd,
        baseExemptUsd = baseExemptUsd,
        ivaUsd = ivaUsd,
        discountUsd = discountUsd,
        totalUsd = totalUsd,
        totalBs = totalBs,
        notesOrConditions = notesOrConditions,
        status = status.ifBlank { "VIGENTE" },
        cashierName = cashierName,
        cashRegisterNumber = cashRegisterNumber
    )

    fun SupaQuote.toLocalQuote(existingId: Int = 0): Quote = Quote(
        id = existingId,
        quoteNumber = quoteNumber,
        customerName = customerName,
        customerDocument = customerDocument,
        customerPhone = customerPhone,
        timestamp = timestamp,
        validityDays = validityDays,
        validUntil = validUntil,
        rateBcv = maxOf(0.0, rateBcv),
        baseTaxableUsd = baseTaxableUsd,
        baseExemptUsd = baseExemptUsd,
        ivaUsd = ivaUsd,
        discountUsd = discountUsd,
        totalUsd = totalUsd,
        totalBs = totalBs,
        notesOrConditions = notesOrConditions,
        status = status.ifBlank { "VIGENTE" },
        cashierName = cashierName,
        cashRegisterNumber = cashRegisterNumber
    )

    fun QuoteItem.toSupaQuoteItem(
        ownerEmail: String,
        qCloudId: String,
        index: Int,
        productCloudId: String
    ): SupaQuoteItem = SupaQuoteItem(
        id = quoteItemCloudId(qCloudId, index),
        ownerEmail = ownerEmail.trim().lowercase(),
        quoteId = qCloudId,
        productId = productCloudId,
        productName = productName,
        quantity = quantity,
        priceUsd = priceUsd,
        isTaxExempt = isTaxExempt
    )

    fun SupaQuoteItem.toLocalQuoteItem(localQuoteId: Int, localProductId: Int): QuoteItem = QuoteItem(
        id = 0,
        quoteId = localQuoteId,
        productId = localProductId,
        productName = productName,
        quantity = quantity,
        priceUsd = priceUsd,
        isTaxExempt = isTaxExempt
    )

    fun User.toSupaUser(
        ownerEmail: String,
        ownerUid: String,
        cloudId: String = userCloudId(username)
    ): SupaPosUser = SupaPosUser(
        id = cloudId,
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        username = username,
        pin = pin,
        role = role,
        avatarUrl = avatarUrl,
        canEarnCommission = canEarnCommission,
        allowedModules = allowedModules,
        assistantLevel = assistantLevel
    )

    fun SupaPosUser.toLocalUser(existingId: Int = 0): User = User(
        id = existingId,
        username = username,
        pin = pin,
        role = role,
        avatarUrl = avatarUrl,
        canEarnCommission = canEarnCommission,
        allowedModules = allowedModules,
        assistantLevel = assistantLevel.ifBlank { "NONE" }
    )

    fun CasheaSettlement.toSupaCasheaSettlement(
        ownerEmail: String,
        ownerUid: String,
        cloudId: String = casheaSettlementCloudId(this)
    ): SupaCasheaSettlement = SupaCasheaSettlement(
        id = cloudId,
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        settlementDate = settlementDate,
        grossAmountUsd = grossAmountUsd,
        commissionPercentage = commissionPercentage,
        commissionAmountUsd = commissionAmountUsd,
        netReceivedUsd = netReceivedUsd,
        rateBcv = maxOf(0.0, rateBcv),
        notes = notes,
        registeredBy = registeredBy
    )

    fun SupaCasheaSettlement.toLocalCasheaSettlement(existingId: Int = 0): CasheaSettlement =
        CasheaSettlement(
            id = existingId,
            settlementDate = settlementDate,
            grossAmountUsd = grossAmountUsd,
            commissionPercentage = commissionPercentage,
            commissionAmountUsd = commissionAmountUsd,
            netReceivedUsd = netReceivedUsd,
            rateBcv = maxOf(0.0, rateBcv),
            notes = notes,
            registeredBy = registeredBy
        )

    fun PosTerminalRecord.toSupaTerminalRecord(
        ownerEmail: String,
        ownerUid: String,
        cloudId: String = terminalRecordCloudId(this)
    ): SupaTerminalRecord = SupaTerminalRecord(
        id = cloudId,
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        transactionDateTime = transactionDateTime,
        transactionTimestamp = transactionTimestamp,
        receiptNumber = receiptNumber,
        referenceNumber = referenceNumber,
        approvalNumber = approvalNumber,
        maskedCardNumber = maskedCardNumber,
        operationType = operationType,
        totalAmount = totalAmount,
        currency = currency,
        transactionStatus = transactionStatus,
        bankOrTerminal = bankOrTerminal,
        notes = notes,
        rawOcrText = rawOcrText,
        registeredBy = registeredBy
    )

    fun SupaTerminalRecord.toLocalTerminalRecord(existingId: Int = 0): PosTerminalRecord =
        PosTerminalRecord(
            id = existingId,
            transactionDateTime = transactionDateTime,
            transactionTimestamp = transactionTimestamp,
            receiptNumber = receiptNumber,
            referenceNumber = referenceNumber,
            approvalNumber = approvalNumber,
            maskedCardNumber = maskedCardNumber,
            operationType = operationType,
            totalAmount = totalAmount,
            currency = currency,
            transactionStatus = transactionStatus,
            bankOrTerminal = bankOrTerminal,
            notes = notes,
            rawOcrText = rawOcrText,
            registeredBy = registeredBy
        )

    // ---- Pedidos de la caja ----

    fun orderCloudId(order: Order): String =
        order.cloudId.ifBlank { canonicalOrderDocId(order) }

    private fun canonicalOrderDocId(order: Order): String {
        val base = "order_${order.orderNumber}_${order.createdAtMs}_${order.customerDocument}"
        return base.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
    }

    fun Order.toSupaOrder(ownerEmail: String, ownerUid: String, deviceId: String): SupaOrder = SupaOrder(
        id = orderCloudId(this),
        ownerEmail = ownerEmail.trim().lowercase(),
        ownerUid = ownerUid,
        orderNumber = orderNumber.toLong(),
        saleCloudId = saleCloudId,
        customerName = customerName,
        customerDocument = customerDocument,
        tableLabel = tableLabel,
        origin = origin,
        status = status,
        paymentStatus = paymentStatus,
        linesCount = linesCount.toLong(),
        totalUsd = totalUsd,
        notes = notes,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        createdByUsername = createdByUsername,
        createdByRole = createdByRole,
        statusChangedAtMs = statusChangedAtMs,
        statusChangedBy = statusChangedBy,
        deliveredAtMs = deliveredAtMs,
        cancelledAtMs = cancelledAtMs,
        cancelledBy = cancelledBy,
        cancelReason = cancelReason,
        chargedAtMs = chargedAtMs,
        chargedBy = chargedBy,
        stockShortageAtCharge = stockShortageAtCharge,
        readyNotifiedAtMs = readyNotifiedAtMs,
        createdByDevice = deviceId
    )

    fun OrderItem.toSupaOrderItem(ownerEmail: String, orderId: String, position: Int, deviceId: String): SupaOrderItem =
        SupaOrderItem(
            id = cloudId.ifBlank { "${orderId}_item_$position" }.take(128),
            ownerEmail = ownerEmail.trim().lowercase(),
            orderId = orderId,
            productId = productCloudId,
            productName = productName,
            quantity = quantity,
            priceUsd = priceUsd,
            taxExempt = taxExempt,
            notes = notes,
            position = position.toLong(),
            createdByDevice = deviceId
        )


    fun SupaOrder.toLocalOrder(localId: Int): Order = Order(
        id = localId,
        cloudId = id,
        orderNumber = orderNumber.toInt(),
        saleCloudId = saleCloudId,
        saleLocalId = 0,
        customerName = customerName,
        customerDocument = customerDocument,
        tableLabel = tableLabel,
        origin = origin.ifBlank { OrderOrigin.CAJA },
        status = status.ifBlank { OrderStatus.PENDIENTE },
        paymentStatus = paymentStatus.ifBlank { OrderPaymentStatus.POR_COBRAR },
        linesCount = linesCount.toInt(),
        totalUsd = totalUsd,
        notes = notes,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        createdByUsername = createdByUsername,
        createdByRole = createdByRole,
        statusChangedAtMs = statusChangedAtMs,
        statusChangedBy = statusChangedBy,
        deliveredAtMs = deliveredAtMs,
        cancelledAtMs = cancelledAtMs,
        cancelledBy = cancelledBy,
        cancelReason = cancelReason,
        chargedAtMs = chargedAtMs,
        chargedBy = chargedBy,
        stockShortageAtCharge = stockShortageAtCharge,
        readyNotifiedAtMs = readyNotifiedAtMs
    )

    fun SupaOrderItem.toLocalOrderItem(orderLocalId: Int, orderCloudId: String, localProductId: Int): OrderItem = OrderItem(
        cloudId = id,
        orderLocalId = orderLocalId,
        orderCloudId = orderCloudId,
        productCloudId = productId,
        productName = productName,
        quantity = quantity,
        priceUsd = priceUsd,
        taxExempt = taxExempt,
        notes = notes,
        position = position.toInt()
    )

}
