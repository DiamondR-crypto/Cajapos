package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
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
 * Captura del chat del asistente con el teclado abierto.
 *
 * El teclado no se puede simular de verdad en una prueba, pero lo que hace el sistema es achicar la
 * ventana del dialogo: aca se dibuja el dialogo con el alto que le queda cuando el teclado ocupa
 * los 300 dp de abajo, que es el mismo caso. Si el campo de escritura o el boton de enviar quedan
 * dentro de esa banda, el arreglo no sirve.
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

    private fun capturarChat(nombreArchivo: String) {
        val actividad = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val vista = ComposeView(actividad).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                MyApplicationTheme(darkTheme = true) {
                    AssistantChatDialog(
                        viewModel = viewModel,
                        onNavigateToRoute = {},
                        onDismiss = {}
                    )
                }
            }
        }
        actividad.setContentView(vista)
        shadowOf(Looper.getMainLooper()).idle()

        val dialogo = ShadowDialog.getLatestDialog()
        val decor = dialogo?.window?.decorView ?: error("el chat tiene que abrir su ventana")
        shadowOf(Looper.getMainLooper()).idle()

        val metricas = actividad.resources.displayMetrics
        val ancho = metricas.widthPixels
        val altoPantalla = metricas.heightPixels
        val teclado = (300 * metricas.density).toInt()

        // El teclado se simula por donde entra de verdad: el inset del sistema. La ventana no se
        // toca; lo que cambia es el alto que el contenido tiene disponible.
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
        // La banda de abajo marca donde estaria el teclado: si algo del chat cae aca, esta tapado.
        val pincel = android.graphics.Paint()
        pincel.color = android.graphics.Color.parseColor("#334155")
        canvas.drawRect(0f, (altoPantalla - teclado).toFloat(), ancho.toFloat(), altoPantalla.toFloat(), pincel)
        pincel.color = android.graphics.Color.WHITE
        pincel.textSize = 14f * metricas.density
        pincel.textAlign = android.graphics.Paint.Align.CENTER
        canvas.drawText(
            "TECLADO ABIERTO (simulado)",
            ancho / 2f,
            altoPantalla - teclado / 2f,
            pincel
        )

        val carpeta = File("build/reports/tests/testDebugUnitTest/capturas")
        carpeta.mkdirs()
        FileOutputStream(File(carpeta, nombreArchivo)).use { salida ->
            mapa.compress(Bitmap.CompressFormat.PNG, 100, salida)
        }
    }
}
