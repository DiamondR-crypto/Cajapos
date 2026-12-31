package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.repository.AppRepository
import com.example.data.repository.CloudSyncRepository
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.GeminiRepository
import com.example.ui.PosViewModel
import com.example.ui.components.InsetsVentanaApp
import com.example.ui.components.LocalInsetsVentanaApp
import com.example.ui.pos.CheckoutDialog
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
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
 * La hoja de cobro, sin teclado y con el teclado abierto.
 *
 * El inset no se inyecta en el contenido: se pasa por el mismo canal que usa la app
 * ([LocalInsetsVentanaApp]), que en el telefono lo llena la ventana principal. Asi la prueba mide
 * el mecanismo de verdad: si la hoja no toma ese margen, la captura lo muestra.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasCobroTest {

    private lateinit var contexto: Context
    private lateinit var viewModel: PosViewModel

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
            storeAddress = "C.C. ALTA VISTA 1, PB, PUERTA 4"
            isCompanyRegistered = true
            lastBcvRate = 948.46f
        }
        val repositorio = AppRepository(base, prefs)
        runBlocking {
            repositorio.insertProductAndGetId(
                Product(code = "P-00001", name = "Cargador iPhone 14 Pro Max 25W", category = "Accesorios", priceUsd = 20.0, costPriceUsd = 12.0, stock = 12.0)
            )
            repositorio.insertProductAndGetId(
                Product(code = "P-00002", name = "AirPods Pro 2", category = "Accesorios", priceUsd = 12.0, costPriceUsd = 8.0, stock = 5.0)
            )
        }
        viewModel = PosViewModel(
            repositorio,
            GeminiRepository(prefs),
            CloudSyncRepository(repositorio),
            FirestoreSyncRepository(repositorio, contexto)
        )
        // Un producto en el carrito: la hoja de cobro necesita un total para mostrar.
        viewModel.addToCart(
            Product(
                code = "P-00001",
                name = "Cargador iPhone 14 Pro Max 25W",
                category = "Accesorios",
                priceUsd = 20.0,
                costPriceUsd = 12.0,
                stock = 12.0
            )
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `la hoja de cobro sin teclado deja los botones a la vista`() {
        capturar("cobro-sin-teclado.png", tecladoPx = 0)
    }

    @Test
    fun `la hoja de cobro con teclado sube y deja los botones a la vista`() {
        capturar("cobro-con-teclado.png", tecladoPx = 900)
    }

    private fun capturar(nombreArchivo: String, tecladoPx: Int) {
        val actividad = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val vista = ComposeView(actividad).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                MyApplicationTheme(darkTheme = false) {
                    CompositionLocalProvider(
                        LocalInsetsVentanaApp provides InsetsVentanaApp(
                            sistemaAbajoPx = 66,
                            tecladoPx = tecladoPx
                        )
                    ) {
                        CheckoutDialog(
                            viewModel = viewModel,
                            customerName = "Diana Ramirez",
                            customerDoc = "V-30275628",
                            onDismiss = {},
                            onSaleComplete = { _, _ -> }
                        )
                    }
                }
            }
        }
        actividad.setContentView(vista)
        shadowOf(Looper.getMainLooper()).idle()

        // La hoja vive en su propia ventana: hay que dibujar esa, no la de la actividad.
        val dialogo = org.robolectric.shadows.ShadowDialog.getLatestDialog()
            ?: error("la hoja de cobro tiene que abrir su ventana")
        val decor = dialogo.window?.decorView ?: error("la ventana de la hoja no tiene vista")
        val metricas = actividad.resources.displayMetrics
        val ancho = if (decor.width > 0) decor.width else metricas.widthPixels
        val alto = if (decor.height > 0) decor.height else metricas.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(ancho, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(alto, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, ancho, alto)
        shadowOf(Looper.getMainLooper()).idle()

        val mapa = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(mapa)
        canvas.drawColor(android.graphics.Color.BLACK)
        decor.draw(canvas)

        // La barra de abajo de la hoja (Cancelar / Confirmar Venta) es blanca. Si su ultima fila
        // queda arriba del teclado y de la barra del sistema, los botones estan alcanzables.
        val blanco = android.graphics.Color.WHITE
        var ultimaBlanca = -1
        for (y in 0 until alto) {
            var cuenta = 0
            for (x in 0 until ancho step 2) {
                if (mapa.getPixel(x, y) == blanco) cuenta++
            }
            // La barra de botones es una franja blanca de ancho completo, no un pixel suelto.
            if (cuenta > ancho / 2 / 2) ultimaBlanca = y
        }
        val limite = alto - tecladoPx
        assertTrue("no se encontro la barra de botones blanca de la hoja", ultimaBlanca > 0)
        assertTrue(
            "la barra de botones termina en $ultimaBlanca y el teclado empieza en $limite",
            ultimaBlanca <= limite
        )

        if (tecladoPx > 0) {
            val pincel = android.graphics.Paint()
            pincel.color = android.graphics.Color.parseColor("#334155")
            canvas.drawRect(0f, limite.toFloat(), ancho.toFloat(), alto.toFloat(), pincel)
        }

        val carpeta = File("build/reports/tests/testDebugUnitTest/capturas")
        carpeta.mkdirs()
        FileOutputStream(File(carpeta, nombreArchivo)).use { salida ->
            mapa.compress(Bitmap.CompressFormat.PNG, 100, salida)
        }
    }
}
