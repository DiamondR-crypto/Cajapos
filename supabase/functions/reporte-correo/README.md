# reporte-correo

Manda por correo los reportes de error y sugerencias que el dueño manda desde Ajustes.

## Cómo se dispara

Webhook de base de datos sobre la tabla `pos_reportes`, evento INSERT, apuntando a esta función.
Se configura en el panel de Supabase (Database > Webhooks). El reporte ya está guardado en la tabla
aunque el correo falle, así que nada se pierde.

## Secretos

| secreto | qué es |
|---|---|
| `BREVO_API_KEY` | clave de Brevo (plan gratis, sin tarjeta) |
| `REPORTE_DESTINO` | a qué correo llegan los reportes |
| `REPORTE_REMITENTE` | desde qué correo salen, validado en Brevo |

## Desplegar

Desde el panel de Supabase (Edge Functions) o con la CLI: `supabase functions deploy reporte-correo`.
