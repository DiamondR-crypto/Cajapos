package com.example

import android.util.Base64
import com.example.data.local.SecretosCifrados

/**
 * Cifrador para las pruebas: reversible y con marca, sin depender del Keystore del equipo.
 * Los tests corren en la maquina virtual de Java, donde no hay AndroidKeyStore.
 */
class CifradorDePrueba : SecretosCifrados.Cifrador {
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
