package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Guarda los secretos de Ajustes cifrados con una clave que vive en el Keystore del equipo.
 *
 * Antes la clave de Gemini, la API key del pago movil y la clave de la imprenta quedaban en
 * texto plano en las preferencias, legibles para cualquiera con acceso a los datos de la app y
 * viajando en los respaldos del equipo. Aca van cifradas con AES-GCM y una clave que no sale
 * del Keystore: el archivo copiado a otro equipo no se puede abrir.
 *
 * Si el equipo no puede cifrar, el valor no se guarda: es preferible que la pantalla avise que
 * falta la clave a que una credencial bancaria quede en texto plano.
 */
class SecretosCifrados(
    context: Context,
    private val cifrador: Cifrador = CifradorKeystore()
) {

    interface Cifrador {
        /** Devuelve el valor cifrado, o null si no se pudo cifrar. */
        fun cifrar(texto: String): String?

        /** Devuelve el valor original, o null si no se pudo leer. */
        fun descifrar(guardado: String): String?
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)

    /** Ultimo valor que no se pudo guardar cifrado. La pantalla puede avisarlo si quiere. */
    var ultimoGuardadoFallido: Boolean = false
        private set

    fun leer(nombre: String): String {
        val guardado = prefs.getString(nombre, null) ?: return ""
        return cifrador.descifrar(guardado).orEmpty()
    }

    /** Guarda el secreto cifrado. Con un valor vacio borra la entrada. */
    fun guardar(nombre: String, valor: String) {
        if (valor.isBlank()) {
            prefs.edit().remove(nombre).apply()
            return
        }
        val cifrado = cifrador.cifrar(valor)
        if (cifrado == null) {
            ultimoGuardadoFallido = true
            return
        }
        ultimoGuardadoFallido = false
        prefs.edit().putString(nombre, cifrado).apply()
    }

    /** Clave AES-GCM del Keystore del equipo, creada la primera vez que hace falta. */
    class CifradorKeystore : Cifrador {

        override fun cifrar(texto: String): String? = try {
            val cipher = Cipher.getInstance(TRANSFORMACION)
            cipher.init(Cipher.ENCRYPT_MODE, clave())
            val iv = cipher.iv
            val datos = cipher.doFinal(texto.toByteArray(Charsets.UTF_8))
            Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(datos, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }

        override fun descifrar(guardado: String): String? = try {
            val partes = guardado.split(":")
            if (partes.size != 2) {
                null
            } else {
                val iv = Base64.decode(partes[0], Base64.NO_WRAP)
                val datos = Base64.decode(partes[1], Base64.NO_WRAP)
                val cipher = Cipher.getInstance(TRANSFORMACION)
                cipher.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(128, iv))
                String(cipher.doFinal(datos), Charsets.UTF_8)
            }
        } catch (_: Exception) {
            null
        }

        private fun clave(): SecretKey {
            val almacen = KeyStore.getInstance(ALMACEN).apply { load(null) }
            (almacen.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
            val generador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ALMACEN)
            generador.init(
                KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            return generador.generateKey()
        }

        companion object {
            private const val ALMACEN = "AndroidKeyStore"
            private const val ALIAS = "cajapos_secretos_v1"
            private const val TRANSFORMACION = "AES/GCM/NoPadding"
        }
    }

    companion object {
        /** Archivo aparte: lo cifrado no se mezcla con las preferencias normales. */
        const val ARCHIVO = "pos_secretos"
    }
}
