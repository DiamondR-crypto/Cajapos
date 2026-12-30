package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.Expense
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.local.PurchaseInvoice
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.local.Supplier
import com.example.data.repository.AppRepository
import com.example.data.repository.CloudSyncRepository
import com.example.data.repository.ImprentaDigitalRepository
import com.example.data.repository.ImprentaRechazada
import com.example.data.repository.ImprentaRechazadaFiscal
import com.example.data.repository.ImprentaSinConexion
import com.example.data.repository.ImprentaSinConfirmar
import com.example.data.repository.leerNumeroDeRespuesta
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SevenFixesVerificationTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var prefs: PreferencesManager
    private lateinit var repository: AppRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = PreferencesManager(context, CifradorDePrueba()).apply {
            isImprentaDigitalEnabled = true
            imprentaDigitalToken = "test-token"
            fiscalNextNumber = 0
            cloudUsername = ""
            cloudPassword = ""
            googleAccount = ""
        }
        repository = AppRepository(database, prefs)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun check1_upsertSupplierTwiceSameDocument_keepsSingleRowAndUpdates() = runBlocking {
        val first = repository.upsertSupplier(
            Supplier(name = "Distribuidora Alfa", documentId = "J-12345678-0", phone = "0414-0001111", address = "Dir 1")
        )
        val second = repository.upsertSupplier(
            Supplier(name = "Distribuidora Alfa", documentId = " j-12345678-0 ", phone = "0414-2223333", address = "Dir 2")
        )
        val all = repository.allSuppliers.first()
        assertEquals(1, all.size)
        assertEquals(first.id, second.id)
        assertEquals("0414-2223333", all.first().phone)
    }

    @Test
    fun check2_dedupeExpensesAndPurchaseInvoices_idempotent() = runBlocking {
        val exp = Expense(category = "Servicios", invoiceNumber = "F-1", amountUsd = 25.50, description = "Luz", timestamp = 1700000000000L)
        val inv = PurchaseInvoice(supplierId = 1, invoiceNumber = "COMP-001", timestamp = 1700000001000L, totalAmount = 100.0, description = "Mercancia")
        val cloudRepo = CloudSyncRepository(repository)

        val firstExpenses = cloudRepo.expensesToInsert(repository.allExpenses.first(), listOf(exp, exp))
        assertEquals(1, firstExpenses.size)
        firstExpenses.forEach { repository.insertExpense(it.copy(id = 0)) }
        val secondExpenses = cloudRepo.expensesToInsert(repository.allExpenses.first(), listOf(exp))
        assertTrue(secondExpenses.isEmpty())

        val firstPurchases = cloudRepo.purchaseInvoicesToInsert(repository.allPurchaseInvoices.first(), listOf(inv, inv))
        assertEquals(1, firstPurchases.size)
        firstPurchases.forEach { repository.insertPurchaseInvoice(it.copy(id = 0)) }
        val secondPurchases = cloudRepo.purchaseInvoicesToInsert(repository.allPurchaseInvoices.first(), listOf(inv))
        assertTrue(secondPurchases.isEmpty())

        assertEquals(1, repository.allExpenses.first().size)
        assertEquals(1, repository.allPurchaseInvoices.first().size)
    }

    @Test
    fun check3_insertImportedSale_doesNotDeductStock() = runBlocking {
        database.productDao().insertProduct(
            Product(name = "Harina PAN", code = "H01", category = "Viveres", priceUsd = 2.0, costPriceUsd = 1.0, stock = 50.0)
        )
        val pid = database.productDao().getProductByCode("H01")!!.id
        val sale = Sale(
            customerName = "Cliente",
            customerDocument = "V-12345678",
            timestamp = 1700000002000L,
            rateBcv = 40.0,
            totalUsd = 10.0,
            totalBs = 400.0,
            paymentCashUsd = 10.0,
            paymentMobileBs = 0.0,
            paymentCardBs = 0.0
        )
        val items = listOf(SaleItem(saleId = 0, productId = pid, productName = "Harina PAN", quantity = 5.0, priceUsd = 2.0))
        val savedId = repository.insertImportedSale(sale, items)
        assertTrue(savedId > 0)
        assertEquals(50.0, database.productDao().getProductById(pid)!!.stock, 0.0001)
    }

    @Test
    fun check5_masterBuildConfigEmptyAndAuthRejectsHardcodedCreds() = runBlocking {
        assertNotEquals("23390497Mano$", BuildConfig.MASTER_LICENSE_KEY)

        val cloudRepo = CloudSyncRepository(repository)
        if (BuildConfig.MASTER_USER.isBlank() && BuildConfig.MASTER_PIN.isBlank()) {
            val authResult = cloudRepo.authenticateUser("Olivtech", "Sr4K1L!")
            assertTrue(authResult.isFailure)
        }
        assertFalse(cloudRepo.checkRemoteAccountLicense("") != null)
    }

    @Test
    fun check6_and_check7_fiscalInvoiceMathBuyerPhoneAndSequentialNumbering() = runBlocking {
        val capturedBody = AtomicReference<String>("")
        val callCount = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/Emision") { exchange ->
            val req = exchange.requestBody.bufferedReader().readText()
            capturedBody.set(req)
            val count = callCount.incrementAndGet()
            val (code, respJson) = when (count) {
                1 -> 200 to """{"resultado":{"numeroDocumento":"54","numeroControl":"00-00000052"},"codigo":"200"}"""
                2 -> 200 to """{"NumeroDocumento":"00000002"}"""
                3 -> 500 to """{"error":"Imprenta caída"}"""
                4 -> 400 to """{"error":"Documento inválido"}"""
                else -> 200 to """{"resultado":{"numeroDocumento":"00000005"}}"""
            }
            val bytes = respJson.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        val estadoCount = AtomicInteger(0)
        server.createContext("/EstadoDocumento") { exchange ->
            val n = estadoCount.incrementAndGet()
            val (code, respJson) = when (n) {
                1 -> 200 to """{"resultado":{"numeroDocumento":"00000003","estado":"EMITIDO"}}"""
                2 -> 404 to """{"error":"No encontrado"}"""
                else -> 200 to """{"codigo":"200"}"""
            }
            val bytes = respJson.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val port = server.address.port
            prefs.imprentaDigitalBaseUrl = "http://127.0.0.1:$port"
            prefs.fiscalNextNumber = 1

            val repo = ImprentaDigitalRepository(prefs)
            val baseSale = Sale(
                id = 99, // Must NOT be used for NumeroDocumento!
                customerName = "Empresa Demo",
                customerDocument = "j-12345678-9",
                timestamp = 1700000003000L,
                rateBcv = 1.0,
                baseTaxableUsd = 20.0,
                baseExemptUsd = 5.0,
                ivaUsd = 3.20,
                igtfUsd = 0.85,
                igtfBs = 0.85,
                totalUsd = 29.05,
                totalBs = 29.05,
                paymentCashUsd = 29.05,
                paymentMobileBs = 0.0,
                paymentCardBs = 0.0
            )
            val items = listOf(
                SaleItem(saleId = 99, productId = 1, productName = "Gravado", quantity = 2.0, priceUsd = 11.60, isTaxExempt = false),
                SaleItem(saleId = 99, productId = 2, productName = "Exento", quantity = 1.0, priceUsd = 5.00, isTaxExempt = true)
            )

            // Blank fiscalDocNumber must fail with ImprentaRechazada without touching fiscalNextNumber
            val rBlank = repo.emitirFacturaFiscal(baseSale, items, customerEmail = "test@demo.com")
            assertTrue(rBlank.exceptionOrNull() is ImprentaRechazada)
            assertEquals(1, prefs.fiscalNextNumber)

            // Assign sequential numbers to two real sales in DB
            val id1 = repository.insertSale(baseSale.copy(id = 0, timestamp = 1700000010000L)).toInt()
            val id2 = repository.insertSale(baseSale.copy(id = 0, timestamp = 1700000020000L)).toInt()
            val numAssigned1 = repository.assignFiscalNumber(id1)
            val numAssigned2 = repository.assignFiscalNumber(id2)
            assertEquals("00000001", numAssigned1)
            assertEquals("00000002", numAssigned2)
            // Calling assignFiscalNumber again reuses the same number
            assertEquals("00000001", repository.assignFiscalNumber(id1))
            assertEquals(3, prefs.fiscalNextNumber)

            val sale1 = baseSale.copy(id = id1, fiscalDocNumber = numAssigned1)
            val sale2 = baseSale.copy(id = id2, fiscalDocNumber = numAssigned2)

            // 1st emission (empty phone, nested resultado.numeroDocumento = "54", with IGTF)
            val r1 = repo.emitirFacturaFiscal(sale1, items, customerEmail = "test@demo.com", customerPhone = "")
            assertTrue("r1 failed: ${r1.exceptionOrNull()}", r1.isSuccess)
            assertEquals("54", leerNumeroDeRespuesta(r1.getOrNull()))
            assertEquals(3, prefs.fiscalNextNumber)

            val doc1 = JSONObject(capturedBody.get()).getJSONObject("documentoElectronico")
            val header1 = doc1.getJSONObject("encabezado")
            val idDoc1 = header1.getJSONObject("identificacionDocumento")
            assertEquals("00000001", idDoc1.getString("NumeroDocumento"))
            // La imprenta pide la hora en 12 horas y en minusculas: "05:45:00 am".
            assertTrue(
                "HoraEmision inesperada: ${idDoc1.getString("HoraEmision")}",
                idDoc1.getString("HoraEmision").matches(Regex("^\\d{2}:\\d{2}:\\d{2} (am|pm)$"))
            )

            val buyer1 = header1.getJSONObject("comprador")
            assertEquals("J", buyer1.getString("TipoIdentificacion"))
            assertEquals("123456789", buyer1.getString("NumeroIdentificacion"))
            assertEquals(0, buyer1.getJSONArray("Telefono").length())

            val detalles = doc1.getJSONArray("detallesItems")
            var sumValorTotal = 0.0
            for (i in 0 until detalles.length()) {
                sumValorTotal += detalles.getJSONObject(i).getString("ValorTotalItem").toDouble()
            }
            val totales = header1.getJSONObject("totales")
            val montoTotalConIva = totales.getString("MontoTotalConIVA").toDouble()
            val totalAPagar = totales.getString("TotalAPagar").toDouble()
            val formasPago1 = totales.getJSONArray("formasPago")
            var sumFormasPago1 = 0.0
            for (i in 0 until formasPago1.length()) {
                sumFormasPago1 += formasPago1.getJSONObject(i).getString("Monto").toDouble()
            }
            assertEquals(28.20, sumValorTotal, 0.01)
            assertEquals(28.20, montoTotalConIva, 0.01)
            // TotalAPagar es lo que entrega el cliente: lo fiscal mas el IGTF.
            assertEquals(28.20 + 0.85, totalAPagar, 0.01)
            assertEquals(totalAPagar, sumFormasPago1, 0.01)

            val infoAdicional = doc1.getJSONArray("infoAdicional")
            var foundIgtf = false
            for (i in 0 until infoAdicional.length()) {
                val obj = infoAdicional.getJSONObject(i)
                if (obj.getString("Campo") == "IGTF" && obj.getString("Valor") == "0.85") {
                    foundIgtf = true
                }
            }
            assertTrue(foundIgtf)

            // 2nd emission (with phone, legacy top-level NumeroDocumento fallback)
            val r2 = repo.emitirFacturaFiscal(sale2, items, customerEmail = "test@demo.com", customerPhone = "04141234567")
            assertTrue(r2.isSuccess)
            assertEquals("00000002", leerNumeroDeRespuesta(r2.getOrNull()))

            val doc2 = JSONObject(capturedBody.get()).getJSONObject("documentoElectronico")
            assertEquals("00000002", doc2.getJSONObject("encabezado").getJSONObject("identificacionDocumento").getString("NumeroDocumento"))
            assertEquals("04141234567", doc2.getJSONObject("encabezado").getJSONObject("comprador").getJSONArray("Telefono").getString(0))

            // 3rd emission (HTTP 500) -> ImprentaSinConfirmar
            val r3 = repo.emitirFacturaFiscal(baseSale.copy(fiscalDocNumber = "00000003"), items, customerEmail = "test@demo.com")
            assertTrue(r3.exceptionOrNull() is ImprentaSinConfirmar)

            // 4th emission (HTTP 400) -> rechazo fiscal definitivo
            val r4 = repo.emitirFacturaFiscal(baseSale.copy(fiscalDocNumber = "00000004"), items, customerEmail = "test@demo.com")
            assertTrue(r4.exceptionOrNull() is ImprentaRechazadaFiscal)

            // 5th emission (sale with discount and IGTF) -> items match MontoTotalConIVA, payments match TotalAPagar
            val discountedSale = baseSale.copy(
                fiscalDocNumber = "00000005",
                baseTaxableUsd = 16.0,
                baseExemptUsd = 4.0,
                ivaUsd = 2.56,
                discountUsd = 5.0,
                igtfUsd = 0.68,
                igtfBs = 0.68,
                totalUsd = 23.24,
                totalBs = 23.24,
                paymentCashUsd = 22.56
            )
            val r5 = repo.emitirFacturaFiscal(discountedSale, items, customerEmail = "test@demo.com")
            assertTrue(r5.isSuccess)
            assertEquals("00000005", leerNumeroDeRespuesta(r5.getOrNull()))

            val doc5 = JSONObject(capturedBody.get()).getJSONObject("documentoElectronico")
            val header5 = doc5.getJSONObject("encabezado")
            assertEquals("00000005", header5.getJSONObject("identificacionDocumento").getString("NumeroDocumento"))
            val detalles5 = doc5.getJSONArray("detallesItems")
            var sumValorTotal5 = 0.0
            for (i in 0 until detalles5.length()) {
                sumValorTotal5 += detalles5.getJSONObject(i).getString("ValorTotalItem").toDouble()
            }
            val totales5 = header5.getJSONObject("totales")
            val montoTotalConIva5 = totales5.getString("MontoTotalConIVA").toDouble()
            val totalAPagar5 = totales5.getString("TotalAPagar").toDouble()
            val formasPago5 = totales5.getJSONArray("formasPago")
            var sumFormasPago5 = 0.0
            for (i in 0 until formasPago5.length()) {
                sumFormasPago5 += formasPago5.getJSONObject(i).getString("Monto").toDouble()
            }
            assertEquals(22.56, sumValorTotal5, 0.01)
            assertEquals(22.56, montoTotalConIva5, 0.01)
            assertEquals(23.24, totalAPagar5, 0.01)
            assertEquals(totalAPagar5, sumFormasPago5, 0.01)

            // Check consultarEstadoDocumento: 200+resultado -> EXISTE, 404 -> NO_EXISTE, 200 sin resultado -> NO_EXISTE
            assertEquals("EXISTE", repo.consultarEstadoDocumento("00000003").getOrNull())
            assertEquals("NO_EXISTE", repo.consultarEstadoDocumento("00000003").getOrNull())
            assertEquals("NO_EXISTE", repo.consultarEstadoDocumento("00000003").getOrNull())

            // Offline (connection refused) -> ImprentaSinConexion
            prefs.imprentaDigitalBaseUrl = "http://127.0.0.1:1"
            val rOffline = repo.emitirFacturaFiscal(baseSale.copy(fiscalDocNumber = "00000006"), items, customerEmail = "test@demo.com")
            assertTrue("Expected ImprentaSinConexion, got ${rOffline.exceptionOrNull()}", rOffline.exceptionOrNull() is ImprentaSinConexion)

            // Verify getPendingFiscalSales returns PENDIENTE ordered by timestamp ASC
            val pending = repository.getPendingFiscalSales()
            assertEquals(listOf("00000001", "00000002"), pending.map { it.fiscalDocNumber })
        } finally {
            server.stop(0)
        }
    }
}
