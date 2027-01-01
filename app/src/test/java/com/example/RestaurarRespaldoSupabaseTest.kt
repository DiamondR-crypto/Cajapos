package com.example

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.Customer
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.repository.AppRepository
import com.example.data.repository.SupabaseMigrationHelper
import com.example.utils.SecureEncryptedBackupManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Restauracion de un respaldo guardado en Supabase, sin Supabase de por medio.
 *
 * Hace el mismo camino que el boton "Restaurar desde Supabase": toma el texto cifrado tal como se
 * guarda en pos_backups, lo descifra y lo aplica al telefono. La unica parte que no se prueba aca
 * es la consulta a la nube, que necesita red y sesion.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RestaurarRespaldoSupabaseTest {

    private val clave = "clave-de-prueba"

    private fun nuevaBase(nombre: String): AppDatabase =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    private fun nuevasPreferencias(context: Context): PreferencesManager =
        PreferencesManager(context, CifradorDePrueba()).apply {
            storeName = "C.C.C. ALTA VISTA 1"
            storeRif = "J-29520165-5"
            isCompanyRegistered = true
        }

    @Test
    fun `el respaldo guardado en Supabase se restaura y suma sin borrar lo local`() = runBlocking {
        val contexto = ApplicationProvider.getApplicationContext<Context>()

        // --- Telefono de origen: tiene dos productos, un cliente y una venta ---
        val dbOrigen = nuevaBase("origen")
        val repoOrigen = AppRepository(dbOrigen, nuevasPreferencias(contexto))
        val idCargador = repoOrigen.insertProductAndGetId(
            Product(code = "P-00001", name = "Cargador iPhone 14", category = "Accesorios", priceUsd = 20.0, stock = 12.0)
        )
        repoOrigen.insertProductAndGetId(
            Product(code = "P-00002", name = "Harina PAN 1kg", category = "Víveres", priceUsd = 1.2, stock = 40.0)
        )
        repoOrigen.insertCustomer(
            Customer(
                name = "Diana Ramirez",
                documentId = "V-30275628",
                address = "Av. Principal de Alta Vista, Casa 12",
                phone = "0414-1234567"
            )
        )
        val idVenta = dbOrigen.saleDao().insertSale(
            Sale(
                customerName = "Diana Ramirez",
                customerDocument = "V-30275628",
                timestamp = 1_700_000_000_000L,
                rateBcv = 950.77,
                totalUsd = 20.0,
                totalBs = 19015.41,
                paymentCashUsd = 20.0,
                paymentMobileBs = 0.0,
                paymentCardBs = 0.0
            )
        )
        dbOrigen.saleDao().insertSaleItems(
            listOf(
                SaleItem(
                    saleId = idVenta.toInt(),
                    productId = idCargador.toInt(),
                    productName = "Cargador iPhone 14",
                    quantity = 1.0,
                    priceUsd = 20.0
                )
            )
        )

        // --- Se exporta y se guarda igual que en pos_backups: bytes cifrados en base64 ---
        val gestorOrigen = SecureEncryptedBackupManager(contexto, dbOrigen)
        val paquete = gestorOrigen.exportEncryptedBytes(
            storeName = "C.C.C. ALTA VISTA 1",
            storeRif = "J-29520165-5",
            prefs = repoOrigen.prefs,
            customPassphrase = clave
        ).getOrThrow()
        val comoSeGuardaEnSupabase = Base64.encodeToString(paquete.encryptedBytes, Base64.NO_WRAP)
        assertTrue("el respaldo tiene que tener contenido", comoSeGuardaEnSupabase.length > 100)

        // --- Telefono de destino: instalacion limpia con un solo producto propio ---
        val dbDestino = nuevaBase("destino")
        val repoDestino = AppRepository(dbDestino, nuevasPreferencias(contexto))
        repoDestino.insertProductAndGetId(
            Product(code = "P-99999", name = "Producto que ya estaba", category = "General", priceUsd = 5.0, stock = 3.0)
        )

        // --- Restauracion: mismo camino que usa el boton ---
        val bytes = Base64.decode(comoSeGuardaEnSupabase, Base64.NO_WRAP)
        val gestorDestino = SecureEncryptedBackupManager(contexto, dbDestino)
        // El telefono nuevo tiene la contraseña de respaldo de la cuenta, como cuando el dueño la
        // configura. El repositorio prueba esa clave y, si no abre, la clave vieja del sistema.
        repoDestino.prefs.backupPassphrase = clave
        val descifrado = gestorDestino
            .decryptBackupPackage(bytes, repoDestino.prefs.backupPassphrase)
            .getOrThrow()
        SupabaseMigrationHelper.restorePackageIntoRoomWithoutTouchingStock(
            pkg = descifrado,
            localRepository = repoDestino,
            ownerEmail = "dueno@ejemplo.com",
            ownerUid = "uid-1"
        )

        val productos = repoDestino.allProducts.first()
        val nombres = productos.map { it.name }
        assertTrue("tiene que volver el cargador del respaldo", nombres.any { it.contains("Cargador iPhone 14") })
        assertTrue("tiene que volver la harina del respaldo", nombres.any { it.contains("Harina PAN") })
        assertTrue("lo que ya estaba en el telefono no se borra", nombres.any { it.contains("Producto que ya estaba") })

        val ventas = dbDestino.saleDao().getAllSales().first()
        assertEquals("la venta del respaldo tiene que estar", 1, ventas.size)
        assertEquals(20.0, ventas.first().totalUsd, 0.01)

        val clientes = dbDestino.customerDao().getAllCustomers().first()
        assertTrue("el cliente del respaldo tiene que estar", clientes.any { it.name.contains("Diana Ramirez") })
    }
}
