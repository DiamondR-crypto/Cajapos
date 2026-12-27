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
        val tamano: Long,
        /** true si es una copia fija (no la cache, que Android puede vaciar). */
        val esFija: Boolean = false
    )

    private val EXTENSIONES = setOf("csv", "pdf", "png", "jpg", "jpeg", "json", "txt")

    /** Carpeta fija de documentos de la app. */
    fun carpetaDocumentos(context: Context): File = File(context.filesDir, "documentos")

    /** Carpetas propias de la app que se revisan: primero las fijas, al final la cache. */
    fun carpetas(context: Context): List<File> {
        val fijas = mutableListOf<File>()
        fijas.add(carpetaDocumentos(context))
        context.getExternalFilesDir(null)?.let { fijas.add(it) }
        val todas = fijas.toMutableList()
        todas.add(context.cacheDir)
        return todas.filter { it.exists() && it.isDirectory }
    }

    /**
     * Guarda una copia fija del documento en la carpeta de documentos de la app.
     * Aditivo: no toca el destino que eligio el usuario. Si el nombre ya existe, agrega un
     * numero al final para no pisar el anterior.
     */
    fun guardarCopia(context: Context, nombre: String, bytes: ByteArray): File? {
        return try {
            val carpeta = carpetaDocumentos(context)
            if (!carpeta.exists()) carpeta.mkdirs()
            val limpio = nombre.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "documento" }
            var destino = File(carpeta, limpio)
            if (destino.exists()) {
                val punto = limpio.lastIndexOf('.')
                val base = if (punto > 0) limpio.substring(0, punto) else limpio
                val extension = if (punto > 0) limpio.substring(punto) else ""
                var n = 2
                while (destino.exists() && n < 100) {
                    destino = File(carpeta, "$base ($n)$extension")
                    n++
                }
            }
            destino.writeBytes(bytes)
            destino
        } catch (_: Exception) {
            null
        }
    }

    /** Copia un archivo ya generado (por ejemplo el PDF de la cache) a la carpeta fija. */
    fun guardarCopiaDeArchivo(context: Context, archivo: File): File? {
        return try {
            if (!archivo.exists() || !archivo.isFile) return null
            guardarCopia(context, archivo.name, archivo.readBytes())
        } catch (_: Exception) {
            null
        }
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
            val esCarpetaFija = carpeta.absolutePath != context.cacheDir.absolutePath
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
                        tamano = archivo.length(),
                        esFija = esCarpetaFija
                    )
                )
            }
        }
        // Primero las copias fijas, despues la cache; dentro de cada grupo, lo mas nuevo arriba.
        return encontrados
            .sortedWith(compareByDescending<Documento> { it.esFija }.thenByDescending { it.fecha })
            .take(limite)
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
