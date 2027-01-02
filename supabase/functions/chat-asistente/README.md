# chat-asistente

El asistente "Oli" de NOMA Chat. Recibe `{ pregunta }` con la sesión del usuario, consulta
`pos_sales`, `pos_sale_items` y `pos_products` **con el JWT del usuario** (la RLS devuelve solo sus
filas), calcula los totales en la función y le pide a Gemini que redacte la respuesta.

## Reglas que garantiza la función, no el prompt

1. Ningún número sale del modelo: los totales se calculan acá con las filas leídas.
2. Si la consulta falla, contesta "no pude consultar" sin llamar al modelo. Un error nunca se
   convierte en un cero.
3. Un cero que se muestra es real: la consulta anduvo y no había movimientos.

## Secreto

| secreto | qué es |
|---|---|
| `GEMINI_API_KEY` | llave de la API de Gemini |

## Desplegar

`supabase functions deploy chat-asistente`, o desde el panel (Edge Functions).
