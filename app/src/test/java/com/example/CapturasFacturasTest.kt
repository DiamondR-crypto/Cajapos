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
import com.example.data.local.PreferencesManager
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.repository.AppRepository
import com.example.data.repository.CloudSyncRepository
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.GeminiRepository
import com.example.ui.FondoDeApp
import com.example.ui.PosViewModel
import com.example.ui.invoices.InvoicesScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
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
 * Capturas de la pantalla de Facturas con el buscador y la pestaña de Imprenta.
 *
 * Existen para mirar los pixeles: que el buscador se vea, que la pestaña diga cuantas hay de cada
 * una y que la factura fallida muestre el motivo del ultimo intento, sin nada encimado ni cortado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasFacturasTest {

    private lateinit var contexto: Context
    private lateinit var viewModel: PosViewModel
    private var calentador: Job? = null

    @After
    fun apagar() {
        calentador?.cancel()
    }

    @Before
    fun preparar() {
        contexto = ApplicationProvider.getApplicationContext()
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
        val ahora = System.currentTimeMillis()
        runBlocking {
            // Una emitida, una pendiente de subir y una que fallo: lo que tiene que distinguir la
            // pestaña de Imprenta.
            repositorio.insertSale(
                Sale(
                    customerName = "Diana Ramirez", customerDocument = "V-30275628",
                    timestamp = ahora - 3_600_000L, rateBcv = 948.46,
                    totalUsd = 20.0, totalBs = 18969.20, paymentCashUsd = 20.0,
                    paymentMobileBs = 0.0, paymentCardBs = 0.0,
                    fiscalStatus = "EMITIDA", fiscalDocNumber = "00000123",
                    fiscalControlNumber = "00-00000123"
                )
            )
            repositorio.insertSale(
                Sale(
                    customerName = "Carlos Ruiz", customerDocument = "V-22222222",
                    timestamp = ahora - 1_800_000L, rateBcv = 948.46,
                    totalUsd = 12.5, totalBs = 11855.75, paymentCashUsd = 0.0,
                    paymentMobileBs = 11855.75, paymentCardBs = 0.0,
                    fiscalStatus = "PENDIENTE", fiscalDocNumber = "00000124"
                )
            )
            repositorio.insertSale(
                Sale(
                    customerName = "María López", customerDocument = "V-11111111",
                    timestamp = ahora - 600_000L, rateBcv = 948.46,
                    totalUsd = 45.0, totalBs = 42680.70, paymentCashUsd = 0.0,
                    paymentMobileBs = 4268.09, paymentCardBs = 0.0,
                    fiscalStatus = "FALLIDA", fiscalDocNumber = "00000125",
                    fiscalErrorMessage = "La imprenta rechazó el documento: RIF del comprador inválido"
                )
            )
            repositorio.insertSaleItems(
                listOf(
                    SaleItem(saleId = 1, productId = 1, productName = "Cargador iPhone 14 Pro Max", quantity = 1.0, priceUsd = 20.0),
                    SaleItem(saleId = 2, productId = 2, productName = "AirPods Pro 2", quantity = 1.0, priceUsd = 12.5),
                    SaleItem(saleId = 3, productId = 3, productName = "Harina PAN 1kg", quantity = 45.0, priceUsd = 1.0)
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

        // Deja el estado del ViewModel caliente: la pantalla lee un StateFlow que arranca vacio y
        // solo se llena cuando alguien lo observa y Room emite en el hilo principal.
        calentador = CoroutineScope(Dispatchers.Default).launch {
            viewModel.allSalesIncludingVoided.collect { }
        }
        esperarVentas()
    }

    /**
     * Room emite en un hilo de fondo y el ViewModel publica en el hilo principal. Aca no se puede
     * esperar con runBlocking: el test corre en el hilo principal y lo dejaria bloqueado, sin que
     * la emision llegue nunca. Se bombea el looper hasta que las tres ventas esten en el estado.
     */
    private fun esperarVentas(cantidad: Int = 3) {
        var intentos = 0
        while (viewModel.allSalesIncludingVoided.value.size < cantidad) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(25)
            intentos++
            check(intentos < 400) { "La base de prueba no emitio las ventas" }
        }
    }

    private fun capturar(nombre: String, contenido: @Composable () -> Unit) {
        val actividad = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val vista = ComposeView(actividad).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                MyApplicationTheme(darkTheme = false) {
                    FondoDeApp(isDark = false) { contenido() }
                }
            }
        }
        actividad.setContentView(vista)
        // Robolectric no avanza solo: se bombean varios cuadros para que los LaunchedEffect de la
        // pantalla (abrir la pestaña de imprenta, aplicar la busqueda inicial) corran antes de la foto.
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(16)
        }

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
    fun `captura facturas con la pestana de imprenta abierta`() {
        capturar("facturas-imprenta.png") {
            InvoicesScreen(viewModel = viewModel, abrirImprenta = true)
        }
    }

    @Test
    fun `captura facturas con el buscador aplicado`() {
        capturar("facturas-busqueda.png") {
            InvoicesScreen(viewModel = viewModel, busquedaInicial = "Diana")
        }
    }
}
