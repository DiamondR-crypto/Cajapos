package com.example.data.remote

import com.example.data.local.*
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.roundToLong

object FirestoreMappers {

    fun safeFirestoreId(prefix: String, raw: String): String {
        val trimmed = raw.trim()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(trimmed.toByteArray(Charsets.UTF_8))
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        val slug = trimmed
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
            .take(48)
        val combined = if (slug.isNotBlank()) "${prefix}_${slug}_$hex" else "${prefix}_$hex"
        return combined.take(128)
    }

    fun canonicalProductDocId(code: String, name: String): String {
        val cleanCode = code.trim()
        if (cleanCode.isNotBlank() && cleanCode.matches(Regex("^[a-zA-Z0-9_\\-]{1,100}$"))) {
            return cleanCode
        }
        val key = if (cleanCode.isNotBlank()) cleanCode else name.trim().lowercase()
        return safeFirestoreId("p", key.ifBlank { "producto" })
    }

    fun canonicalProductDocId(product: Product): String =
        canonicalProductDocId(product.code, product.name)

    fun canonicalCustomerDocId(customer: Customer): String {
        val key = customer.documentId.trim().uppercase().ifBlank { customer.name.trim().lowercase() }
        return safeFirestoreId("cust", key.ifBlank { "cliente" })
    }

    fun canonicalSupplierDocId(supplier: Supplier): String {
        val key = supplier.documentId.trim().uppercase().ifBlank { supplier.name.trim().lowercase() }
        return safeFirestoreId("sup", key.ifBlank { "proveedor" })
    }

    fun canonicalPosUserDocId(username: String): String =
        safeFirestoreId("usr", username.trim().lowercase().ifBlank { "usuario" })

    fun canonicalSaleDocId(sale: Sale): String {
        val cents = abs((sale.totalUsd * 100.0).roundToLong())
        return "sale_${sale.timestamp}_$cents".take(128)
    }

    fun canonicalDeliveryNoteDocId(note: DeliveryNote): String {
        val cleanNum = note.noteNumber.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(32).ifBlank { "NE" }
        return "dn_${cleanNum}_${note.timestamp}".take(128)
    }

    fun canonicalPurchaseInvoiceDocId(inv: PurchaseInvoice): String {
        val cleanNum = inv.invoiceNumber.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(32).ifBlank { "FC" }
        return "pi_${cleanNum}_${inv.timestamp}".take(128)
    }

    fun canonicalQuoteDocId(quote: Quote): String {
        val cleanNum = quote.quoteNumber.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(32).ifBlank { "PRE" }
        return "qt_${cleanNum}_${quote.timestamp}".take(128)
    }

    fun canonicalOrderDocId(order: Order): String =
        "ord_${order.orderNumber}_${order.createdAtMs}".take(128)

    fun canonicalOrderItemDocId(orderCloudId: String, index: Int): String =
        "${orderCloudId}_$index".take(128)

    fun Order.toFsOrder(uid: String): FsOrder = FsOrder(
        userId = uid,
        orderNumber = orderNumber,
        saleCloudId = saleCloudId,
        saleLocalId = saleLocalId,
        customerName = customerName,
        customerDocument = customerDocument,
        tableLabel = tableLabel,
        origin = origin,
        status = status,
        paymentStatus = paymentStatus,
        linesCount = linesCount,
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

    fun OrderItem.toFsOrderItem(uid: String, resolvedOrderCloudId: String): FsOrderItem = FsOrderItem(
        userId = uid,
        orderCloudId = resolvedOrderCloudId,
        productCloudId = productCloudId,
        productName = productName,
        quantity = quantity,
        priceUsd = priceUsd,
        taxExempt = taxExempt,
        notes = notes,
        position = position
    )

    fun FsOrder.toLocalOrder(existingLocalId: Int = 0): Order = Order(
        id = existingLocalId,
        cloudId = id,
        orderNumber = orderNumber,
        saleCloudId = saleCloudId,
        saleLocalId = saleLocalId,
        customerName = customerName,
        customerDocument = customerDocument,
        tableLabel = tableLabel,
        origin = origin,
        status = status,
        paymentStatus = paymentStatus,
        linesCount = linesCount,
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

    fun FsOrderItem.toLocalOrderItem(orderLocalId: Int, resolvedOrderCloudId: String): OrderItem = OrderItem(
        id = 0,
        cloudId = id,
        orderLocalId = orderLocalId,
        orderCloudId = resolvedOrderCloudId,
        productCloudId = productCloudId,
        productName = productName,
        quantity = quantity,
        priceUsd = priceUsd,
        taxExempt = taxExempt,
        notes = notes,
        position = position
    )

    fun canonicalExpenseDocId(expense: Expense): String {
        val cents = abs((expense.amountUsd * 100.0).roundToLong())
        return "exp_${expense.timestamp}_$cents".take(128)
    }

    /**
     * Expands sale or delivery-note line items into net stock deltas per canonical Firestore product doc ID.
     * Expands combo items into their component products and skips service/recipe items.
     */
    fun expandStockDeltas(
        lineItems: List<Pair<Int, Double>>,
        catalogProducts: List<Product>,
        multiplier: Double
    ): Map<String, Pair<Double, Product>> {
        val acc = linkedMapOf<String, Pair<Double, Product>>()
        for ((productId, qty) in lineItems) {
            if (qty <= 0.0) continue
            val product = catalogProducts.find { it.id == productId } ?: continue
            if (product.isRecipe) continue
            if (product.isCombo) {
                for (comp in product.getComboComponents()) {
                    val sub = catalogProducts.find { it.id == comp.productId } ?: continue
                    if (sub.isRecipe) continue
                    val docId = canonicalProductDocId(sub)
                    val delta = comp.quantity * qty * multiplier
                    val existingDelta = acc[docId]?.first ?: 0.0
                    acc[docId] = (existingDelta + delta) to sub
                }
            } else {
                val docId = canonicalProductDocId(product)
                val delta = qty * multiplier
                val existingDelta = acc[docId]?.first ?: 0.0
                acc[docId] = (existingDelta + delta) to product
            }
        }
        return acc
    }

    fun Product.toFsProduct(uid: String, overrideStock: Double = stock, overrideCost: Double = costPriceUsd): FsProduct =
        FsProduct(
            userId = uid,
            code = code,
            name = name,
            category = category,
            priceUsd = priceUsd,
            stock = maxOf(0.0, overrideStock),
            costPriceUsd = maxOf(0.0, overrideCost),
            invoiceNumber = invoiceNumber,
            taxExempt = isTaxExempt,
            hasCommission = hasCommission,
            commissionPercentage = commissionPercentage,
            commissionAmountUsd = commissionAmountUsd,
            recipe = isRecipe,
            combo = isCombo,
            comboItemsJson = comboItemsJson,
            allowDecimalQuantity = allowDecimalQuantity,
            priceModifiable = isPriceModifiable,
            wholesalePriceUsd = wholesalePriceUsd,
            aisleNumber = aisleNumber,
            aisleQuantity = aisleQuantity,
            depotQuantity = depotQuantity,
            counterQuantity = counterQuantity,
            minStockAlertQuantity = minStockAlertQuantity,
            lowStockAlertEnabled = isLowStockAlertEnabled
        )

    fun FsProduct.toLocalProduct(existingId: Int = 0): Product =
        Product(
            id = existingId,
            code = code,
            name = name,
            category = category.ifBlank { "General" },
            priceUsd = priceUsd,
            stock = maxOf(0.0, stock),
            costPriceUsd = maxOf(0.0, costPriceUsd),
            invoiceNumber = invoiceNumber,
            isTaxExempt = taxExempt,
            hasCommission = hasCommission,
            commissionPercentage = commissionPercentage,
            commissionAmountUsd = commissionAmountUsd,
            isRecipe = recipe,
            isCombo = combo,
            comboItemsJson = comboItemsJson,
            allowDecimalQuantity = allowDecimalQuantity,
            isPriceModifiable = priceModifiable,
            wholesalePriceUsd = wholesalePriceUsd,
            aisleNumber = aisleNumber,
            aisleQuantity = aisleQuantity,
            depotQuantity = depotQuantity,
            counterQuantity = counterQuantity,
            minStockAlertQuantity = minStockAlertQuantity,
            isLowStockAlertEnabled = lowStockAlertEnabled
        )

    fun Sale.toFsSale(uid: String, deviceId: String): FsSale = FsSale(
        userId = uid,
        customerName = customerName,
        customerDocument = customerDocument,
        timestampMs = timestamp,
        rateBcv = maxOf(1.0, rateBcv),
        totalUsd = totalUsd,
        totalBs = totalBs,
        paymentCashUsd = paymentCashUsd,
        paymentMobileBs = paymentMobileBs,
        paymentCardBs = paymentCardBs,
        paymentCreditUsd = paymentCreditUsd,
        paymentCasheaUsd = paymentCasheaUsd,
        creditPaid = isCreditPaid,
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
        withholdingStatus = withholdingStatus,
        deviceId = deviceId
    )

    fun FsSale.toLocalSale(existingId: Int = 0): Sale = Sale(
        id = existingId,
        customerName = customerName,
        customerDocument = customerDocument,
        timestamp = timestampMs,
        rateBcv = rateBcv,
        totalUsd = totalUsd,
        totalBs = totalBs,
        paymentCashUsd = paymentCashUsd,
        paymentMobileBs = paymentMobileBs,
        paymentCardBs = paymentCardBs,
        paymentCreditUsd = paymentCreditUsd,
        paymentCasheaUsd = paymentCasheaUsd,
        isCreditPaid = creditPaid,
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
        withholdingStatus = withholdingStatus
    )

    fun DeliveryNote.toFsDeliveryNote(uid: String): FsDeliveryNote = FsDeliveryNote(
        userId = uid,
        noteNumber = noteNumber,
        customerName = customerName,
        customerDocument = customerDocument,
        recipientName = recipientName,
        reasonOrObservation = reasonOrObservation,
        timestampMs = timestamp,
        totalEstimatedUsd = totalEstimatedUsd,
        totalEstimatedBs = totalEstimatedBs,
        rateBcv = maxOf(1.0, rateBcv),
        status = status,
        cashierName = cashierName,
        cashRegisterNumber = cashRegisterNumber,
        displayCurrency = displayCurrency
    )

    fun FsDeliveryNote.toLocalDeliveryNote(existingId: Int = 0): DeliveryNote = DeliveryNote(
        id = existingId,
        noteNumber = noteNumber,
        customerName = customerName,
        customerDocument = customerDocument,
        recipientName = recipientName,
        reasonOrObservation = reasonOrObservation,
        timestamp = timestampMs,
        totalEstimatedUsd = totalEstimatedUsd,
        totalEstimatedBs = totalEstimatedBs,
        rateBcv = rateBcv,
        status = status,
        cashierName = cashierName,
        cashRegisterNumber = cashRegisterNumber,
        displayCurrency = displayCurrency.ifBlank { "USD" }
    )

    fun Customer.toFsCustomer(uid: String): FsCustomer = FsCustomer(
        userId = uid,
        name = name,
        documentId = documentId,
        address = address,
        phone = phone,
        clientType = clientType,
        withholdingAgent = isWithholdingAgent,
        ivaRetentionPercentage = ivaRetentionPercentage,
        islrRetentionPercentage = islrRetentionPercentage
    )

    fun FsCustomer.toLocalCustomer(existingId: Int = 0): Customer = Customer(
        id = existingId,
        name = name,
        documentId = documentId,
        address = address,
        phone = phone,
        clientType = clientType.ifBlank { "PERSONA_NATURAL" },
        isWithholdingAgent = withholdingAgent,
        ivaRetentionPercentage = ivaRetentionPercentage,
        islrRetentionPercentage = islrRetentionPercentage
    )

    fun Supplier.toFsSupplier(uid: String): FsSupplier = FsSupplier(
        userId = uid,
        name = name,
        documentId = documentId,
        phone = phone,
        address = address
    )

    fun FsSupplier.toLocalSupplier(existingId: Int = 0): Supplier = Supplier(
        id = existingId,
        name = name,
        documentId = documentId,
        phone = phone,
        address = address
    )

    fun PurchaseInvoice.toFsPurchaseInvoice(uid: String, supplierCloudId: String): FsPurchaseInvoice = FsPurchaseInvoice(
        userId = uid,
        supplierCloudId = supplierCloudId,
        invoiceNumber = invoiceNumber,
        timestampMs = timestamp,
        totalAmount = totalAmount,
        description = description,
        paid = isPaid,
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
        withholdingStatus = withholdingStatus
    )

    fun Quote.toFsQuote(uid: String): FsQuote = FsQuote(
        userId = uid,
        quoteNumber = quoteNumber,
        customerName = customerName,
        customerDocument = customerDocument,
        customerPhone = customerPhone,
        timestampMs = timestamp,
        validityDays = validityDays,
        validUntil = validUntil,
        rateBcv = maxOf(1.0, rateBcv),
        baseTaxableUsd = baseTaxableUsd,
        baseExemptUsd = baseExemptUsd,
        ivaUsd = ivaUsd,
        discountUsd = discountUsd,
        totalUsd = totalUsd,
        totalBs = totalBs,
        notesOrConditions = notesOrConditions,
        status = status,
        cashierName = cashierName,
        cashRegisterNumber = cashRegisterNumber
    )

    fun Expense.toFsExpense(uid: String): FsExpense = FsExpense(
        userId = uid,
        category = category,
        invoiceNumber = invoiceNumber,
        amountUsd = amountUsd,
        amountBs = amountBs,
        bcvRateUsed = maxOf(1.0, bcvRateUsed),
        paymentMethod = paymentMethod,
        description = description,
        timestampMs = timestamp,
        registeredBy = registeredBy
    )

    fun User.toFsPosUser(uid: String): FsPosUser = FsPosUser(
        userId = uid,
        username = username,
        pin = pin,
        role = role,
        avatarUrl = avatarUrl,
        earnCommission = canEarnCommission,
        allowedModules = allowedModules,
        assistantLevel = assistantLevel
    )
}
