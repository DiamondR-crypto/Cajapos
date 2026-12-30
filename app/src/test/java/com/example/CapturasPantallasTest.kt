package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.Customer
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.repository.AppRepository
import com.example.data.repository.CloudSyncRepository
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.GeminiRepository
import com.example.ui.FondoDeApp
import com.example.ui.PosViewModel
import com.example.ui.customers.CustomersScreen
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.inventory.InventoryScreen
import com.example.ui.pos.PosScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Capturas de las cinco pantallas principales, en tema claro y oscuro, con datos de ejemplo.
 *
 * Existen para revisar el contraste y los cortes de texto mirando los pixeles: si algo queda
 * encimado o cortado, se ve acá antes de que lo vea el usuario.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasPantallasTest {

    private lateinit var contexto: Context
    private lateinit var viewModel: PosViewModel

    @Before
    fun preparar() {
        contexto = ApplicationProvider.getApplicationContext()
        // FirestoreSyncRepository pide Firebase en el constructor. En la prueba alcanza con una
        // app de mentira: no se habla con la nube, solo se dibujan las pantallas.
        if (com.google.firebase.FirebaseApp.getApps(contexto).isEmpty()) {
            com.google.firebase.FirebaseApp.initializeApp(
                contexto,
                com.google.firebase.FirebaseOptions.Builder()
                    .setApplicationId("1:123456789:android:prueba")
                    .setApiKey("clave-de-prueba")
                    .setProjectId("cajapos-prueba")
                    .build()
            )
        }
        val base = Room.inMemoryDatabaseBuilder(contexto, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefs = PreferencesManager(contexto, CifradorDePrueba()).apply {
            storeName = "C.C.C. ALTA VISTA 1"
            storeRif = "J-29520165-5"
            storeAddress = "C.C. ALTA VISTA 1, PB, PUERTA 4 GALERIA KATTEGAT"
            storePhone = "04249512007"
            isCompanyRegistered = true
            lastBcvRate = 948.46f
        }
        val repositorio = AppRepository(base, prefs)
        runBlocking {
            listOf(
                Product(code = "P-00001", barcode = "7591234567890", name = "Cargador iPhone 14 Pro Max 25W", category = "Accesorios", priceUsd = 20.0, costPriceUsd = 12.0, stock = 12.0),
                Product(code = "P-00002", barcode = "7591234567891", name = "AirPods Pro 2 con estuche de carga MagSafe", category = "Accesorios", priceUsd = 12.5, costPriceUsd = 8.0, stock = 5.0),
                Product(code = "P-00003", barcode = "7591234567892", name = "Harina PAN 1kg", category = "Víveres", priceUsd = 1.2, stock = 40.0, isTaxExempt = true)
            ).forEach { repositorio.insertProductAndGetId(it) }
            repositorio.insertCustomer(
                Customer(
                    name = "Diana Ramirez", documentId = "V-30275628",
                    address = "Av. Principal de Alta Vista, Casa 12, Puerto Ordaz",
                    phone = "0414-1234567"
                )
            )
        }
        viewModel = PosViewModel(
            repositorio,
            GeminiRepository(prefs),
            CloudSyncRepository(repositorio),
            FirestoreSyncRepository(repositorio, contexto)
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun capturar(nombre: String, oscuro: Boolean, contenido: @Composable () -> Unit) {
        val actividad = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val vista = ComposeView(actividad).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                MyApplicationTheme(darkTheme = oscuro) {
                    // Mismo fondo que usa la app de verdad: las pantallas son transparentes.
                    FondoDeApp(isDark = oscuro) { contenido() }
                }
            }
        }
        actividad.setContentView(vista)
        shadowOf(Looper.getMainLooper()).idle()

        val decor = actividad.window.decorView
        val metricas = actividad.resources.displayMetrics
        val ancho = if (decor.width > 0) decor.width else metricas.widthPixels
        val alto = if (decor.height > 0) decor.height else metricas.heightPixels
        if (decor.width <= 0 || decor.height <= 0) {
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(ancho, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(alto, View.MeasureSpec.EXACTLY)
            )
            decor.layout(0, 0, ancho, alto)
        }
        shadowOf(Looper.getMainLooper()).idle()

        val mapa = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(mapa))

        val carpeta = File("build/reports/tests/testDebugUnitTest/capturas")
        carpeta.mkdirs()
        FileOutputStream(File(carpeta, nombre)).use { salida ->
            mapa.compress(Bitmap.CompressFormat.PNG, 100, salida)
        }
    }

    @Test
    fun `captura las cinco pantallas en los dos temas`() {
        for (oscuro in listOf(false, true)) {
            val tema = if (oscuro) "oscuro" else "claro"
            capturar("pantalla-cobro-$tema.png", oscuro) { PosScreen(viewModel) }
            capturar("pantalla-inventario-$tema.png", oscuro) { InventoryScreen(viewModel) }
            capturar("pantalla-inicio-$tema.png", oscuro) { DashboardScreen(viewModel) }
            capturar("pantalla-clientes-$tema.png", oscuro) { CustomersScreen(viewModel) }
            capturar("pantalla-ajustes-$tema.png", oscuro) { SettingsScreen(viewModel) }
        }
    }
}
