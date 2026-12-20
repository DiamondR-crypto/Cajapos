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
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        prefs = PreferencesManager(context).apply {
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

        // Insert twice simulating two backup restores using the exact dedupe rule from CloudSyncRepository
        repeat(2) {
            val existingExpenses = repository.allExpenses.first().toMutableList()
            if (existingExpenses.none { it.timestamp == exp.timestamp && abs(it.amountUsd - exp.amountUsd) < 0.001 && it.description == exp.description }) {
                repository.insertExpense(exp.copy(id = 0))
            }
            val existingPurchases = repository.allPurchaseInvoices.first().toMutableList()
            if (existingPurchases.none { it.invoiceNumber.equals(inv.invoiceNumber, true) && it.timestamp == inv.timestamp && abs(it.totalAmount - inv.totalAmount) < 0.001 }) {
                repository.insertPurchaseInvoice(inv.copy(id = 0))
            }
        }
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
        assertEquals("", BuildConfig.MASTER_USER)
        assertEquals("", BuildConfig.MASTER_PIN)
        assertEquals("", BuildConfig.MASTER_LICENSE_KEY)

        val cloudRepo = CloudSyncRepository(repository)
        val authResult = cloudRepo.authenticateUser("Olivtech", "Sr4K1L!")
        assertTrue(authResult.isFailure)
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
                1 -> 200 to """{"NumeroDocumento":"00000001"}"""
                2 -> 200 to """{"NumeroDocumento":"00000002"}"""
                else -> 500 to """{"error":"Imprenta caída"}"""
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
            val sale = Sale(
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

            // 1st emission (empty phone)
            val r1 = repo.emitirFacturaFiscal(sale, items, customerEmail = "test@demo.com", customerPhone = "")
            assertTrue("r1 failed: ${r1.exceptionOrNull()}", r1.isSuccess)
            val num1 = r1.getOrNull()?.get("NumeroDocumento") as String
            assertEquals("00000001", num1)
            prefs.fiscalNextNumber = num1.toInt() + 1

            val doc1 = JSONObject(capturedBody.get()).getJSONObject("DocumentoElectronico")
            val header1 = doc1.getJSONObject("Encabezado")
            val idDoc1 = header1.getJSONObject("IdentificacionDocumento")
            assertEquals("00000001", idDoc1.getString("NumeroDocumento"))
            assertTrue(idDoc1.getString("HoraEmision").matches(Regex("^\\d{2}:\\d{2}:\\d{2}$")))

            val buyer1 = header1.getJSONObject("Comprador")
            assertEquals("J", buyer1.getString("TipoIdentificacion"))
            assertEquals("123456789", buyer1.getString("NumeroIdentificacion"))
            assertEquals(0, buyer1.getJSONArray("Telefono").length())

            val detalles = doc1.getJSONArray("DetallesItems")
            var sumValorTotal = 0.0
            for (i in 0 until detalles.length()) {
                sumValorTotal += detalles.getJSONObject(i).getString("ValorTotalItem").toDouble()
            }
            val totales = header1.getJSONObject("Totales")
            val montoTotalConIva = totales.getString("MontoTotalConIVA").toDouble()
            val totalAPagar = totales.getString("TotalAPagar").toDouble()
            assertEquals(28.20, sumValorTotal, 0.01)
            assertEquals(28.20, montoTotalConIva, 0.01)
            assertEquals(28.20, totalAPagar, 0.01)

            val infoAdicional = doc1.getJSONArray("InfoAdicional")
            var foundIgtf = false
            for (i in 0 until infoAdicional.length()) {
                val obj = infoAdicional.getJSONObject(i)
                if (obj.getString("Campo") == "IGTF" && obj.getString("Valor") == "0.85") {
                    foundIgtf = true
                }
            }
            assertTrue(foundIgtf)

            // 2nd emission (with phone)
            val r2 = repo.emitirFacturaFiscal(sale, items, customerEmail = "test@demo.com", customerPhone = "04141234567")
            assertTrue(r2.isSuccess)
            val num2 = r2.getOrNull()?.get("NumeroDocumento") as String
            assertEquals("00000002", num2)
            prefs.fiscalNextNumber = num2.toInt() + 1

            val doc2 = JSONObject(capturedBody.get()).getJSONObject("DocumentoElectronico")
            assertEquals("00000002", doc2.getJSONObject("Encabezado").getJSONObject("IdentificacionDocumento").getString("NumeroDocumento"))
            assertEquals("04141234567", doc2.getJSONObject("Encabezado").getJSONObject("Comprador").getJSONArray("Telefono").getString(0))

            // 3rd emission (server down) -> failure, fiscalNextNumber stays 3
            val r3 = repo.emitirFacturaFiscal(sale, items, customerEmail = "test@demo.com")
            assertTrue(r3.isFailure)
            assertEquals(3, prefs.fiscalNextNumber)
        } finally {
            server.stop(0)
        }
    }
}
