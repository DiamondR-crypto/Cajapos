package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ComboComponent
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.remote.SupabasePosMappers
import com.example.data.remote.SupabasePosMappers.toLocalSale
import com.example.data.remote.SupabasePosMappers.toSupaSale
import com.example.data.repository.AppRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Anulacion de ventas (Tanda 3, B1): la venta no se borra, se marca ANULADA, sale de los
 * totales y devuelve al inventario exactamente lo que esa venta habia descontado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoidSaleTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AppRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("pos_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AppRepository(database, PreferencesManager(context))
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun product(id: Int, name: String, stock: Double, isCombo: Boolean = false, comboJson: String = "") = Product(
        id = id,
        code = "P$id",
        name = name,
        category = "General",
        priceUsd = 1.0,
        stock = stock,
        isCombo = isCombo,
        comboItemsJson = comboJson
    )

    private fun sale(total: Double = 10.0) = Sale(
        customerName = "Cliente",
        customerDocument = "V-1",
        timestamp = 1_700_000_000_000,
        rateBcv = 40.0,
        totalUsd = total,
        totalBs = total * 40.0,
        paymentCashUsd = total,
        paymentMobileBs = 0.0,
        paymentCardBs = 0.0
    )

    private fun item(productId: Int, qty: Double, name: String = "Prod") = SaleItem(
        saleId = 0,
        productId = productId,
        productName = name,
        quantity = qty,
        priceUsd = 1.0
    )

    @Test
    fun anularDevuelveElInventarioYMarcaLaVenta() = runBlocking {
        database.productDao().insertProduct(product(1, "Harina", 10.0))
        val saleId = repository.processSaleAndGetId(sale(6.0), listOf(item(1, 6.0))).toInt()

        assertEquals(4.0, database.productDao().getProductById(1)!!.stock, 0.0001)

        val ok = repository.voidSale(saleId, "Cliente devolvio la mercancia")
        assertTrue(ok)

        assertEquals(10.0, database.productDao().getProductById(1)!!.stock, 0.0001)
        val anulada = database.saleDao().getSaleById(saleId)!!
        assertTrue(anulada.anulada)
        assertEquals("Cliente devolvio la mercancia", anulada.anuladaMotivo)

        // Sale de los totales pero sigue visible en la lista completa.
        assertEquals(0, repository.allSales.first().size)
        assertEquals(1, repository.allSalesIncludingVoided.first().size)
    }

    @Test
    fun anularVentaQueVinoDeUnaNotaDevuelveSoloLoQueDesconto() = runBlocking {
        database.productDao().insertProduct(product(2, "Cafe", 20.0))
        // La nota de entrega ya habia descontado 8; la venta solo descuenta el delta de 2.
        val saleId = repository.processSaleAndGetId(
            sale(10.0),
            listOf(item(2, 10.0, "Cafe")),
            preDeductedQuantities = mapOf(2 to 8.0)
        ).toInt()
        assertEquals(18.0, database.productDao().getProductById(2)!!.stock, 0.0001)

        assertTrue(repository.voidSale(saleId, "Anulada"))
        // Vuelve solo lo que la venta quito (2), no los 10 completos.
        assertEquals(20.0, database.productDao().getProductById(2)!!.stock, 0.0001)
    }

    @Test
    fun anularComboDevuelveLosComponentes() = runBlocking {
        database.productDao().insertProduct(product(10, "Refresco", 5.0))
        database.productDao().insertProduct(product(11, "Pan", 5.0))
        val comboJson = Json.encodeToString(
            listOf(
                ComboComponent(productId = 10, productName = "Refresco", quantity = 1.0),
                ComboComponent(productId = 11, productName = "Pan", quantity = 2.0)
            )
        )
        database.productDao().insertProduct(product(20, "Combo Merienda", 3.0, isCombo = true, comboJson = comboJson))

        val saleId = repository.processSaleAndGetId(sale(10.0), listOf(item(20, 2.0, "Combo Merienda"))).toInt()
        assertEquals(3.0, database.productDao().getProductById(10)!!.stock, 0.0001)
        assertEquals(1.0, database.productDao().getProductById(11)!!.stock, 0.0001)

        assertTrue(repository.voidSale(saleId, "Anulada"))
        assertEquals(5.0, database.productDao().getProductById(10)!!.stock, 0.0001)
        assertEquals(5.0, database.productDao().getProductById(11)!!.stock, 0.0001)
    }

    @Test
    fun noSeAnulaDosVeces() = runBlocking {
        database.productDao().insertProduct(product(3, "Arroz", 10.0))
        val saleId = repository.processSaleAndGetId(sale(1.0), listOf(item(3, 1.0))).toInt()

        assertTrue(repository.voidSale(saleId, "Primera"))
        assertFalse(repository.voidSale(saleId, "Segunda"))
        // El inventario no se devuelve dos veces.
        assertEquals(10.0, database.productDao().getProductById(3)!!.stock, 0.0001)
    }

    @Test
    fun lasVentasAnuladasNoSeReintentanEnLaImprenta() = runBlocking {
        database.productDao().insertProduct(product(4, "Aceite", 10.0))
        val saleId = repository.processSaleAndGetId(
            sale(1.0).copy(fiscalStatus = "PENDIENTE"),
            listOf(item(4, 1.0))
        ).toInt()

        assertEquals(1, database.saleDao().getFiscalSalesToRetry().size)
        assertTrue(repository.voidSale(saleId, "Anulada"))
        assertEquals(0, database.saleDao().getFiscalSalesToRetry().size)
    }

    @Test
    fun laAnulacionViajaEnElDtoDeLaNubeYLasVentasViejasSiguenIgual() {
        val normal = sale(10.0)
        val dtoNormal = SupabasePosMappers.run { normal.toSupaSale("dueno@x.com", "uid-1", "dev-1") }
        // Una venta normal no escribe nada: la columna queda nula.
        assertNull(dtoNormal.anulada)
        assertFalse(SupabasePosMappers.run { dtoNormal.toLocalSale(7).anulada })

        val anulada = normal.copy(anulada = true)
        val dtoAnulada = SupabasePosMappers.run { anulada.toSupaSale("dueno@x.com", "uid-1", "dev-1") }
        assertEquals(true, dtoAnulada.anulada)
        assertTrue(SupabasePosMappers.run { dtoAnulada.toLocalSale(7).anulada })

        // Una fila vieja, guardada antes de que existiera la columna, se sigue leyendo igual.
        val json = Json { ignoreUnknownKeys = true }
        val dtoViejo = json.decodeFromString(
            com.example.data.remote.SupaSale.serializer(),
            """{"id":"s1","ownerEmail":"dueno@x.com","ownerUid":"uid-1","timestamp":1700000000000,"totalUsd":10.0}"""
        )
        assertNull(dtoViejo.anulada)
        assertFalse(SupabasePosMappers.run { dtoViejo.toLocalSale(9).anulada })
    }
}
