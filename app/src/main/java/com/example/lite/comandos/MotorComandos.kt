package com.example.lite.comandos

import java.text.Normalizer

/**
 * Motor de comandos por voz del perfil lite.
 *
 * Es Kotlin puro: recibe lo que se dijo (texto) y una lista de nombres conocidos, y devuelve que
 * hay que hacer. No habla, no escucha y no toca la base: asi se puede probar con frases escritas,
 * sin microfono, sin Vosk y sin telefono.
 *
 * Cuando el nombre que se dijo se parece a mas de uno, no elige: devuelve los candidatos para que
 * la pantalla pregunte "quiza te refieres a...".
 */
enum class TipoComando {
    CARGAR_INVENTARIO,
    CONSULTAR_STOCK,
    INVENTARIO_BAJO,
    AGOTADOS,
    VENTAS_DIA,
    VENTAS_SEMANA,
    VENTAS_MES,
    CLIENTE,
    DEUDA_CLIENTE,
    COMPRAS_CLIENTE,
    ULTIMA_FACTURA,
    REPETIR,
    CANCELAR,
    AYUDA,
    DESCONOCIDO
}

/**
 * Resultado de interpretar una frase.
 *
 * [nombre] es el nombre ya resuelto cuando hubo una sola coincidencia. [candidatos] viene con dos
 * o tres opciones cuando hay que repreguntar, y en ese caso [nombre] queda en null.
 */
data class Comando(
    val tipo: TipoComando,
    val nombre: String? = null,
    val candidatos: List<String> = emptyList(),
    val textoOriginal: String = ""
) {
    val esAmbiguo: Boolean get() = candidatos.isNotEmpty() && nombre == null
}

object MotorComandos {

    /** Cuantas opciones se ofrecen como maximo cuando hay que repreguntar. */
    const val MAXIMO_CANDIDATOS = 3

    fun interpretar(texto: String, productos: List<String> = emptyList(), clientes: List<String> = emptyList()): Comando {
        val limpio = normalizar(texto)
        if (limpio.isBlank()) return Comando(TipoComando.DESCONOCIDO, textoOriginal = texto)

        // El orden importa: lo mas especifico primero. "deuda de juan" no es "cliente juan".
        cuando(limpio, "cancelar", "cancela", "salir", "abortar", "dejalo")?.let {
            return Comando(TipoComando.CANCELAR, textoOriginal = texto)
        }
        cuando(limpio, "repetir", "repeti", "otra vez", "de nuevo", "que dijiste")?.let {
            return Comando(TipoComando.REPETIR, textoOriginal = texto)
        }
        cuando(limpio, "ayuda", "que puedo decir", "que comandos", "opciones")?.let {
            return Comando(TipoComando.AYUDA, textoOriginal = texto)
        }

        // Carga de inventario: es el comando largo, va antes que cualquier consulta de stock.
        if (contieneAlguno(limpio, "cargar inventario", "cargar producto", "cargar un producto",
                "agregar producto", "agregar un producto", "nuevo producto", "cargar stock",
                "dar de alta", "dale de alta", "de alta un producto")) {
            return Comando(TipoComando.CARGAR_INVENTARIO, textoOriginal = texto)
        }

        if (contieneAlguno(limpio, "ultima factura", "ultimo comprobante", "ultima venta facturada")) {
            return Comando(TipoComando.ULTIMA_FACTURA, textoOriginal = texto)
        }

        if (contieneAlguno(limpio, "agotado", "agotados", "sin stock", "se acabo", "no queda")) {
            return Comando(TipoComando.AGOTADOS, textoOriginal = texto)
        }

        if (contieneAlguno(limpio, "inventario bajo", "stock bajo", "bajo minimo", "bajo el minimo",
                "por debajo del minimo")) {
            return Comando(TipoComando.INVENTARIO_BAJO, textoOriginal = texto)
        }

        // Ventas por periodo.
        if (contieneAlguno(limpio, "vendi hoy", "ventas de hoy", "ventas del dia", "venta del dia",
                "cuanto vendi hoy", "total de hoy")) {
            return Comando(TipoComando.VENTAS_DIA, textoOriginal = texto)
        }
        if (contieneAlguno(limpio, "vendi esta semana", "ventas de la semana", "ventas de esta semana",
                "cuanto vendi esta semana", "total de la semana")) {
            return Comando(TipoComando.VENTAS_SEMANA, textoOriginal = texto)
        }
        if (contieneAlguno(limpio, "vendi este mes", "ventas del mes", "ventas de este mes",
                "cuanto vendi este mes", "total del mes")) {
            return Comando(TipoComando.VENTAS_MES, textoOriginal = texto)
        }

        // Clientes: deuda y compras antes que los datos sueltos.
        extraerDespuesDe(limpio, listOf("deuda de", "cuanto debe", "debe ", "saldo de"))?.let { dicho ->
            return resolver(dicho, clientes, TipoComando.DEUDA_CLIENTE, texto)
        }
        extraerDespuesDe(limpio, listOf("compras de", "compro", "que compro", "historial de"))?.let { dicho ->
            return resolver(dicho, clientes, TipoComando.COMPRAS_CLIENTE, texto)
        }
        extraerDespuesDe(limpio, listOf("cliente ", "datos de", "datos del cliente", "ficha de"))?.let { dicho ->
            return resolver(dicho, clientes, TipoComando.CLIENTE, texto)
        }

        // Consulta de stock: la forma mas comun de hablar.
        extraerDespuesDe(limpio, listOf("stock de", "stock del", "cuanto hay de", "cuantas unidades de",
                "cuantos hay de", "hay ", "existencia de", "existencias de", "buscar "))?.let { dicho ->
            return resolver(dicho, productos, TipoComando.CONSULTAR_STOCK, texto)
        }

        // Si dijo solo un nombre, y ese nombre esta en el inventario, es una consulta de stock.
        // Si no coincide con nada conocido, no se adivina: queda como desconocido y quien llama
        // decide si lo manda a Gemini.
        if (productos.isNotEmpty()) {
            val soloNombre = resolver(limpio, productos, TipoComando.CONSULTAR_STOCK, texto)
            val coincideConElInventario = soloNombre.esAmbiguo ||
                soloNombre.nombre?.let { n -> productos.any { normalizar(it) == normalizar(n) } } == true
            if (soloNombre.tipo == TipoComando.CONSULTAR_STOCK && coincideConElInventario) {
                return soloNombre
            }
        }

        return Comando(TipoComando.DESCONOCIDO, textoOriginal = texto)
    }

    /**
     * Busca el nombre dicho dentro de la lista conocida.
     *
     * Si hay una sola coincidencia la devuelve resuelta. Si hay dos o tres, devuelve los candidatos
     * para repreguntar. Si no hay ninguna, devuelve el texto tal cual como nombre: puede ser un
     * producto que todavia no esta en el inventario, y de eso decide quien llama.
     */
    fun resolver(dicho: String, conocidos: List<String>, tipo: TipoComando, textoOriginal: String): Comando {
        val buscado = normalizar(dicho)
        if (buscado.isBlank()) return Comando(TipoComando.DESCONOCIDO, textoOriginal = textoOriginal)

        val exactos = conocidos.filter { normalizar(it) == buscado }
        if (exactos.size == 1) {
            return Comando(tipo, nombre = exactos.first(), textoOriginal = textoOriginal)
        }

        val parecidos = conocidos
            .map { it to parecido(buscado, normalizar(it)) }
            .filter { it.second > 0.0 }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinct()

        return when {
            parecidos.isEmpty() -> Comando(tipo, nombre = dicho.trim(), textoOriginal = textoOriginal)
            parecidos.size == 1 -> Comando(tipo, nombre = parecidos.first(), textoOriginal = textoOriginal)
            else -> Comando(
                tipo,
                nombre = null,
                candidatos = parecidos.take(MAXIMO_CANDIDATOS),
                textoOriginal = textoOriginal
            )
        }
    }

    /**
     * Puntaje de parecido entre lo que se dijo y un nombre conocido, de 0 a 1.
     *
     * Cuenta palabras en comun (parciales, para que "cargador" encuentre "cargador iphone") y
     * tolera errores de reconocimiento con una distancia de edicion chica.
     */
    fun parecido(dicho: String, conocido: String): Double {
        if (dicho.isBlank() || conocido.isBlank()) return 0.0
        if (conocido == dicho) return 1.0
        if (conocido.contains(dicho) || dicho.contains(conocido)) return 0.9

        val palabrasDichas = dicho.split(' ').filter { it.length >= 3 }
        val palabrasConocidas = conocido.split(' ').filter { it.length >= 3 }
        if (palabrasDichas.isEmpty() || palabrasConocidas.isEmpty()) return 0.0

        var coincidencias = 0
        for (pd in palabrasDichas) {
            if (palabrasConocidas.any { pc -> pc == pd || pc.contains(pd) || pd.contains(pc) || distancia(pd, pc) <= 1 }) {
                coincidencias++
            }
        }
        val proporcion = coincidencias.toDouble() / palabrasDichas.size
        return if (coincidencias == 0) 0.0 else 0.5 + 0.4 * proporcion
    }

    /** Distancia de edicion, para tolerar una letra cambiada por el reconocimiento. */
    fun distancia(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var anterior = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val actual = IntArray(b.length + 1)
            actual[0] = i + 1
            for (j in b.indices) {
                val costo = if (a[i] == b[j]) 0 else 1
                actual[j + 1] = minOf(actual[j] + 1, anterior[j + 1] + 1, anterior[j] + costo)
            }
            anterior = actual
        }
        return anterior[b.length]
    }

    /** Minusculas, sin acentos y con espacios simples: asi se compara lo que dijo el reconocedor. */
    fun normalizar(texto: String): String {
        val sinAcentos = Normalizer.normalize(texto, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return sinAcentos.lowercase()
            .replace(Regex("[^a-z0-9ñ ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun cuando(texto: String, vararg frases: String): Boolean? =
        if (frases.any { texto == it || texto.startsWith("$it ") }) true else null

    private fun contieneAlguno(texto: String, vararg frases: String): Boolean =
        frases.any { texto.contains(it) }

    /** Toma lo que sigue a la frase clave ("stock de X" devuelve "X"). */
    private fun extraerDespuesDe(texto: String, claves: List<String>): String? {
        for (clave in claves) {
            val i = texto.indexOf(clave)
            if (i >= 0) {
                val resto = texto.substring(i + clave.length).trim()
                if (resto.isNotEmpty()) return resto
            }
        }
        return null
    }
}
