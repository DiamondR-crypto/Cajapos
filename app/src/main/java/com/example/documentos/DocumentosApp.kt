package com.example.documentos

import android.content.Context
import java.io.File

/**
 * Documentos que genera la propia app.
 *
 * No es un explorador del telefono: solo mira las carpetas de la app (cache, archivos internos y
 * la carpeta externa propia), sin pedir permiso de almacenamiento amplio.
 *
 * Los PDF y CSV que la app exporta se arman primero en la carpeta cache, y las imagenes de
 * tickets tambien. Ojo: Android puede vaciar la cache cuando necesita espacio, asi que esta
 * pantalla muestra lo que siga estando.
 */
object DocumentosApp {

    enum class Tipo { CSV, PDF, IMAGEN, OTRO }

    data class Documento(
        val archivo: File,
        val nombre: String,
        val tipo: Tipo,
        val extension: String,
        val fecha: Long,
        val tamano: Long
    )

    private val EXTENSIONES = setOf("csv", "pdf", "png", "jpg", "jpeg", "json", "txt")

    /** Carpetas propias de la app que se revisan. */
    fun carpetas(context: Context): List<File> {
        val lista = mutableListOf<File>()
        lista.add(File(context.filesDir, "documentos"))
        context.getExternalFilesDir(null)?.let { lista.add(it) }
        lista.add(context.cacheDir)
        return lista.filter { it.exists() && it.isDirectory }
    }

    /** Archivos de la app, los mas nuevos primero. */
    fun listar(context: Context, limite: Int = 300): List<Documento> {
        val encontrados = mutableListOf<Documento>()
        carpetas(context).forEach { carpeta ->
            val archivos = try {
                carpeta.listFiles()
            } catch (_: Exception) {
                null
            } ?: return@forEach
            archivos.forEach { archivo ->
                if (!archivo.isFile) return@forEach
                val extension = archivo.extension.lowercase()
                if (extension !in EXTENSIONES) return@forEach
                val tipo = when (extension) {
                    "csv" -> Tipo.CSV
                    "pdf" -> Tipo.PDF
                    "png", "jpg", "jpeg" -> Tipo.IMAGEN
                    else -> Tipo.OTRO
                }
                encontrados.add(
                    Documento(
                        archivo = archivo,
                        nombre = archivo.name,
                        tipo = tipo,
                        extension = extension,
                        fecha = archivo.lastModified(),
                        tamano = archivo.length()
                    )
                )
            }
        }
        return encontrados.sortedByDescending { it.fecha }.take(limite)
    }

    /** Texto de un CSV (le saca el BOM si lo tiene). Devuelve null si ya no existe. */
    fun leerCsv(archivo: File): String? {
        if (!archivo.exists() || !archivo.isFile) return null
        return try {
            archivo.readText(Charsets.UTF_8).removePrefix("\uFEFF")
        } catch (_: Exception) {
            null
        }
    }

    /** Tamaño legible: 12 KB, 3,4 MB. */
    fun tamanoLegible(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(java.util.Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }
}
