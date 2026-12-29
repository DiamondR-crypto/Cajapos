package com.example

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.data.local.SecretosCifrados
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Los secretos de Ajustes (clave de Gemini, API key del pago movil y clave de la imprenta) no
 * pueden quedar en texto plano en las preferencias ni viajar legibles en un respaldo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SecretosPreferenciasTest {

    /** Cifrador de prueba: reversible y con marca, para no depender del Keystore en el test. */
    private class CifradorDePrueba : SecretosCifrados.Cifrador {
        override fun cifrar(texto: String): String =
            "cifrado:" + Base64.encodeToString(texto.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        override fun descifrar(guardado: String): String? {
            if (!guardado.startsWith("cifrado:")) return null
            return String(
                Base64.decode(guardado.removePrefix("cifrado:"), Base64.NO_WRAP),
                Charsets.UTF_8
            )
        }
    }

    private val contexto: Context = ApplicationProvider.getApplicationContext()
    private val prefsNormales by lazy { contexto.getSharedPreferences("pos_prefs", Context.MODE_PRIVATE) }
    private val prefsSecretas by lazy { contexto.getSharedPreferences(SecretosCifrados.ARCHIVO, Context.MODE_PRIVATE) }
    private val prefs by lazy { PreferencesManager(contexto, CifradorDePrueba()) }

    @Test
    fun `la clave de gemini no queda en texto plano`() {
        val clave = "AIzaSyCLAVE-secreta-123"
        prefs.geminiCustomApiKey = clave

        assertNull("no puede quedar en las preferencias normales", prefsNormales.getString("geminiCustomApiKey", null))
        val guardado = prefsSecretas.getString("geminiCustomApiKey", null)
        assertTrue("tiene que estar en el archivo cifrado", !guardado.isNullOrBlank())
        assertFalse("el archivo cifrado no puede contener el valor legible", guardado!!.contains(clave))
        assertEquals(clave, prefs.geminiCustomApiKey)
    }

    @Test
    fun `la api key del pago movil y la clave de la imprenta tambien van cifradas`() {
        prefs.pagoMovilApiKey = "clave-bdv-999"
        prefs.imprentaDigitalPassword = "clave-imprenta-77"
        prefs.imprentaDigitalToken = "token-imprenta-88"

        assertNull(prefsNormales.getString("pagoMovilApiKey", null))
        assertNull(prefsNormales.getString("imprentaDigitalPassword", null))
        assertNull(prefsNormales.getString("imprentaDigitalToken", null))
        assertTrue(prefsSecretas.getString("pagoMovilApiKey", "").orEmpty().isNotBlank())
        assertFalse(prefsSecretas.getString("pagoMovilApiKey", "").orEmpty().contains("clave-bdv-999"))
        assertEquals("clave-bdv-999", prefs.pagoMovilApiKey)
        assertEquals("clave-imprenta-77", prefs.imprentaDigitalPassword)
        assertEquals("token-imprenta-88", prefs.imprentaDigitalToken)
    }

    @Test
    fun `una clave vieja en texto plano se cifra y se borra del archivo comun`() {
        prefsNormales.edit().putString("geminiCustomApiKey", "clave-vieja-plana").apply()

        assertEquals("clave-vieja-plana", prefs.geminiCustomApiKey)

        assertNull("el texto plano tiene que desaparecer", prefsNormales.getString("geminiCustomApiKey", null))
        val guardado = prefsSecretas.getString("geminiCustomApiKey", "").orEmpty()
        assertTrue(guardado.isNotBlank())
        assertFalse(guardado.contains("clave-vieja-plana"))
        assertEquals("clave-vieja-plana", prefs.geminiCustomApiKey)
    }

    @Test
    fun `borrar la clave la saca de los dos archivos`() {
        prefs.pagoMovilApiKey = "clave-temporal"
        assertEquals("clave-temporal", prefs.pagoMovilApiKey)

        prefs.pagoMovilApiKey = ""

        assertEquals("", prefs.pagoMovilApiKey)
        assertNull(prefsSecretas.getString("pagoMovilApiKey", null))
        assertNull(prefsNormales.getString("pagoMovilApiKey", null))
    }

    @Test
    fun `si el equipo no puede cifrar el secreto no se guarda en claro`() {
        val sinCifrado = object : SecretosCifrados.Cifrador {
            override fun cifrar(texto: String): String? = null
            override fun descifrar(guardado: String): String? = null
        }
        val prefsSin = PreferencesManager(contexto, sinCifrado)

        prefsSin.geminiCustomApiKey = "no-debe-quedar"

        assertNull(prefsNormales.getString("geminiCustomApiKey", null))
        assertNull(prefsSecretas.getString("geminiCustomApiKey", null))
        assertEquals("", prefsSin.geminiCustomApiKey)
    }
}
