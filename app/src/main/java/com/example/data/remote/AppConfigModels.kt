package com.example.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Fila unica de `public.app_config` (id = 1): la version minima que exige el panel.
 *
 * - [versionMinima]: texto tipo "2.1.0" (1 a 3 numeros). Vacio o null = sin minimo.
 * - [publicadaEn]: cuando se publico ese minimo, en UTC. De aca corre el margen de gracia.
 * - [diasGracia]: dias de gracia (0 a 90).
 */
@Serializable
data class AppConfigRemota(
    @SerialName("version_minima") val versionMinima: String? = null,
    @SerialName("version_minima_publicada_en") val publicadaEn: String? = null,
    @SerialName("dias_gracia") val diasGracia: Int? = null
)
