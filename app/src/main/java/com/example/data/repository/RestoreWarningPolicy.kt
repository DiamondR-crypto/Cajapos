package com.example.data.repository

/**
 * Aviso previo a restaurar un respaldo.
 *
 * Restaurar agrega lo que falta y nunca borra ni pisa, pero un respaldo viejo todavia tiene lo
 * que se borro despues de su fecha. Al subirlo a la nube eso vuelve a aparecer, y los demas
 * equipos lo reciben en vivo. Por eso, cuando el equipo ya tiene datos y el respaldo es mas
 * viejo que el registro mas nuevo, hay que avisarlo y pedir confirmacion explicita.
 */
object RestoreWarningPolicy {

    fun needsWarning(
        hasLocalData: Boolean,
        backupExportedAtMs: Long,
        newestLocalRecordAtMs: Long
    ): Boolean {
        if (!hasLocalData) return false
        if (backupExportedAtMs <= 0L) return false
        if (newestLocalRecordAtMs <= 0L) return false
        return backupExportedAtMs < newestLocalRecordAtMs
    }
}

/** Datos que se muestran en el aviso previo a restaurar. */
data class RestorePreview(
    val backupExportedAtMs: Long,
    val newestLocalRecordAtMs: Long,
    val hasLocalData: Boolean
) {
    val needsWarning: Boolean
        get() = RestoreWarningPolicy.needsWarning(hasLocalData, backupExportedAtMs, newestLocalRecordAtMs)
}
