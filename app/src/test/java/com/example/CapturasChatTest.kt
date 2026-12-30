package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.repository.AppRepository
import com.example.data.repository.CloudSyncRepository
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.GeminiRepository
import com.example.ui.PosViewModel
import com.example.ui.assistant.AssistantChatDialog
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream

/**
 * El chat del asistente con el teclado abierto.
 *
 * La prueba anterior daba un falso positivo: inyectaba el inset del teclado en el contenido del
 * dialogo, o sea daba por hecho que la ventana del dialogo recibe ese inset. En el telefono no lo
 * recibe, y por eso el campo de escritura quedaba tapado. Ahora se comprueba lo que importa:
 *
 *  1. El chat NO se dibuja en una ventana aparte (ningun Dialog), porque esa ventana no se achica
 *     con el teclado.
 *  2. El inset del teclado se despacha a la ventana de la actividad, que es de donde sale en el
 *     telefono, y con eso el panel entero tiene que terminar arriba de la banda del teclado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasChatTest {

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
            isCompanyRegistered = true
        }
        val repositorio = AppRepository(base, prefs)
        viewModel = PosViewModel(
            repositorio,
            GeminiRepository(prefs),
            CloudSyncRepository(repositorio),
            FirestoreSyncRepository(repositorio, contexto)
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `el chat deja el campo de escritura arriba del teclado`() {
        capturarChat("chat-con-teclado.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-xhdpi")
    fun `el chat en tablet deja el campo de escritura arriba del teclado`() {
        capturarChat("chat-tablet-con-teclado.png")
    }

    private fun ultimaFilaConColor(mapa: Bitmap, ancho: Int, alto: Int, buscado: Int): Int {
        var ultima = -1
        for (y in 0 until alto) {
            for (x in 0 until ancho step 2) {
                if (mapa.getPixel(x, y) == buscado) {
                    ultima = y
                    break
                }
            }
        }
        return ultima
    }

    private fun capturarChat(nombreArchivo: String) {
        val actividad = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val vista = ComposeView(actividad).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                MyApplicationTheme(darkTheme = true) {
                    // Asi lo dibuja MainApp: una capa dentro de la pantalla, no una ventana.
                    Box(modifier = Modifier.fillMaxSize()) {
                        AssistantChatDialog(
                            viewModel = viewModel,
                            onNavigateToRoute = {},
                            onDismiss = {}
                        )
                    }
                }
            }
        }
        actividad.setContentView(vista)
        shadowOf(Looper.getMainLooper()).idle()

        assertNull(
            "el chat no puede abrir una ventana aparte: esa ventana no se achica con el teclado",
            ShadowDialog.getLatestDialog()
        )

        val decor = actividad.window.decorView
        val metricas = actividad.resources.displayMetrics
        val ancho = if (decor.width > 0) decor.width else metricas.widthPixels
        val altoPantalla = if (decor.height > 0) decor.height else metricas.heightPixels
        val teclado = (300 * metricas.density).toInt()

        decor.measure(
            View.MeasureSpec.makeMeasureSpec(ancho, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(altoPantalla, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, ancho, altoPantalla)
        shadowOf(Looper.getMainLooper()).idle()

        // El teclado entra por donde entra de verdad en el telefono: el inset de la ventana de la
        // actividad. La ventana no se redimensiona a mano; se despacha el inset y listo.
        val insets = androidx.core.view.WindowInsetsCompat.Builder()
            .setInsets(
                androidx.core.view.WindowInsetsCompat.Type.ime(),
                androidx.core.graphics.Insets.of(0, 0, 0, teclado)
            )
            .build()
        androidx.core.view.ViewCompat.dispatchApplyWindowInsets(decor, insets)
        shadowOf(Looper.getMainLooper()).idle()

        decor.measure(
            View.MeasureSpec.makeMeasureSpec(ancho, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(altoPantalla, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, ancho, altoPantalla)
        shadowOf(Looper.getMainLooper()).idle()

        val mapa = Bitmap.createBitmap(ancho, altoPantalla, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(mapa)
        canvas.drawColor(android.graphics.Color.BLACK)
        decor.draw(canvas)

        // El campo de escritura se pinta con #1E293B liso (el fondo de la ventana no lo usa), asi
        // que su ultima fila marca donde termina el renglon para escribir. Si esa fila queda arriba
        // de la banda del teclado, el campo quedo a la vista. Con la version anterior (ventana de
        // dialogo) el inset de la actividad no llegaba al contenido y esta comprobacion fallaba.
        val inicioTeclado = altoPantalla - teclado
        val finCampo = ultimaFilaConColor(mapa, ancho, altoPantalla, android.graphics.Color.rgb(0x1E, 0x29, 0x3B))
        assertTrue("no se encontro el campo de escritura del chat en la captura", finCampo > 0)
        assertTrue(
            "el campo de escritura termina en la fila $finCampo y el teclado empieza en $inicioTeclado",
            finCampo < inicioTeclado
        )

        val pincel = android.graphics.Paint()
        pincel.color = android.graphics.Color.parseColor("#334155")
        canvas.drawRect(0f, inicioTeclado.toFloat(), ancho.toFloat(), altoPantalla.toFloat(), pincel)
        pincel.color = android.graphics.Color.WHITE
        pincel.textSize = 14f * metricas.density
        pincel.textAlign = android.graphics.Paint.Align.CENTER
        canvas.drawText("TECLADO ABIERTO (simulado)", ancho / 2f, altoPantalla - teclado / 2f, pincel)

        val carpeta = File("build/reports/tests/testDebugUnitTest/capturas")
        carpeta.mkdirs()
        FileOutputStream(File(carpeta, nombreArchivo)).use { salida ->
            mapa.compress(Bitmap.CompressFormat.PNG, 100, salida)
        }
    }
}
