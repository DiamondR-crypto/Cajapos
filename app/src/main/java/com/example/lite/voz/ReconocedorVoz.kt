package com.example.lite.voz

/**
 * Lo que el motor de comandos necesita del reconocedor de voz, y nada mas.
 *
 * El motor de comandos no sabe si atras hay Vosk local o el reconocedor de Android: por eso se
 * puede cambiar de uno a otro tocando una sola pieza, y se puede probar con un reconocedor falso
 * que devuelve frases escritas.
 */
interface ReconocedorVoz {

    /** Si el reconocedor puede usarse en este equipo (modelo presente, permiso, etc.). */
    fun disponible(): Boolean

    /** Empieza a escuchar una frase corta. [alEscuchar] recibe el texto ya reconocido. */
    fun escuchar(alEscuchar: (String) -> Unit, alFallar: (String) -> Unit)

    /** Corta la escucha en curso, si hay una. */
    fun detener()

    /** Suelta el modelo y la memoria que tenga tomada. */
    fun liberar()
}
