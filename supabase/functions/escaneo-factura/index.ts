// Funcion de Supabase: lee una factura de compra con Gemini.
//
// La clave de Gemini vive aca, como secreto de la funcion (GEMINI_API_KEY), no en el APK.
// La app manda solo la foto y recibe el JSON ya organizado, igual que antes.
//
// Requiere sesion valida del negocio (el gateway verifica el JWT) y licencia activa en
// user_licenses. Sin internet en el telefono no hay lectura: la app lo avisa en pantalla.

const MODELO = "gemini-3.5-flash-lite";
const MAX_TOKENS_SALIDA = 3000;
const CABECERAS_CORS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function respuestaJson(cuerpo: unknown, status = 200): Response {
  return new Response(JSON.stringify(cuerpo), {
    status,
    headers: { ...CABECERAS_CORS, "Content-Type": "application/json" },
  });
}

function esquemaItem() {
  return {
    type: "OBJECT",
    description: "Un renglon de la tabla de la factura",
    properties: {
      code: { type: "STRING", description: "Codigo o referencia del articulo tal como esta impreso. Vacio si no tiene." },
      name: { type: "STRING", description: "Nombre del producto, unido en una sola frase si venia partido o repetido en dos columnas." },
      quantity: { type: "NUMBER", description: "Cantidad comprada, solo el numero (5 para '5.00 Unid.')" },
      unitCostUsd: { type: "NUMBER", description: "Precio o costo unitario en la moneda de la factura" },
      lineTotalUsd: { type: "NUMBER", description: "Subtotal del renglon (cantidad por precio unitario, menos descuento)" },
      isTaxExempt: { type: "BOOLEAN", description: "True si el renglon esta marcado como exento" },
    },
    required: ["name", "quantity", "unitCostUsd", "lineTotalUsd"],
  };
}

function esquemaFactura() {
  return {
    type: "OBJECT",
    properties: {
      supplierName: { type: "STRING", description: "Nombre o razon social del proveedor emisor, no el cliente ni el comprador" },
      supplierRif: { type: "STRING", description: "RIF del emisor (el proveedor), con guiones: J-29693692-7. Nunca el RIF del cliente" },
      customerRif: { type: "STRING", description: "RIF o C.I. del cliente o comprador, tal como esta impreso. Vacio si no aparece" },
      invoiceNumber: { type: "STRING", description: "Numero de factura o comprobante" },
      currency: { type: "STRING", description: "USD o VES segun la moneda impresa" },
      subtotalAmount: { type: "NUMBER", description: "Subtotal impreso antes de impuestos" },
      hasIva: { type: "BOOLEAN", description: "True si la factura desglosa IVA" },
      ivaPercentage: { type: "NUMBER", description: "Porcentaje de IVA impreso" },
      ivaAmount: { type: "NUMBER", description: "Monto de IVA impreso" },
      totalAmountUsd: { type: "NUMBER", description: "Total impreso, solo si la linea TOTAL se ve completa en la imagen. Si no se ve, omite este campo." },
      totalAmountPrinted: { type: "STRING", description: "El total copiado caracter por caracter como esta impreso, con sus puntos y comas, por ejemplo 242.430,80. Sin simbolo de moneda" },
      subtotalAmountPrinted: { type: "STRING", description: "El subtotal copiado caracter por caracter como esta impreso, por ejemplo 255.150,30" },
      exchangeRatePrinted: { type: "STRING", description: "La tasa BCV impresa en la factura, copiada como esta, por ejemplo 949,22. Vacio si la factura no la trae" },
      items: { type: "ARRAY", description: "Renglones de producto de la tabla", items: esquemaItem() },
      dudas: {
        type: "ARRAY",
        description: "Renglones o datos que no se pudieron leer con certeza y por eso no se incluyeron en items",
        items: { type: "STRING" },
      },
    },
    required: ["supplierName", "invoiceNumber", "currency", "items"],
  };
}

function construirPrompt(suppliersSummary: string, catalogSummary: string, ocrRawText: string): string {
  return `
Analiza la imagen de esta factura de compra.

Devuelve UNICAMENTE un objeto JSON valido con esta estructura exacta:
{"supplierName":"","supplierRif":"","customerRif":"","invoiceNumber":"","currency":"USD","subtotalAmount":0.00,"subtotalAmountPrinted":"","hasIva":false,"ivaPercentage":0.0,"ivaAmount":0.00,"totalAmountUsd":0.00,"totalAmountPrinted":"","exchangeRatePrinted":"","items":[{"code":"","name":"","quantity":1.0,"unitCostUsd":0.00,"lineTotalUsd":0.00,"isTaxExempt":false}],"dudas":[]}

REGLA DE ORO: es preferible devolver menos renglones que inventar uno. Si un renglon no se puede leer con certeza, NO lo incluyas en "items" y describelo en "dudas".

COMO LEER LA TABLA:
1. IGNORA la fila de encabezados de la tabla (Cantidad, Codigo, Bien/Servicio, Detalle, Precio, % desc, Desc, Subtotal y similares). No es un producto.
2. IGNORA los datos de la cabecera del documento: fecha, vencimiento, cliente, RIF o C.I., telefono, estado, bodega, direccion. Un dato como "Vencimiento: 0 dias" no es un producto.
3. CODIGO: la columna Codigo, Referencia o SKU va en "code", tal como esta impresa (por ejemplo 002215). Un codigo NUNCA es precio ni cantidad.
4. NOMBRE: el nombre puede venir repetido en dos columnas (Bien/Servicio y Detalle) o partido en varias lineas dentro de la misma celda. Unelo en un solo nombre, sin duplicar palabras ni repetir el nombre dos veces.
5. CANTIDAD: viene como "5.00 Unid." o "2,00 UND". Usa solo el numero.
6. PRECIO: un precio puede venir partido en dos lineas (11.000 y debajo 000). Junta las partes. Si el precio unitario multiplicado por la cantidad no da el subtotal del renglon, usa subtotal dividido entre cantidad como precio unitario.
7. COLUMNAS QUE NO SON MONTO: Ret IR, ReteFuente, % desc y Desc suelen venir vacias o en cero. Si estan vacias o en cero, ignoralas. Si traen un descuento real, resta el descuento del subtotal del renglon.
8. Cada fila de la tabla es un item. Si el mismo codigo aparece en dos filas, son dos items distintos: conservalos.
9. No metas lineas de SUBTOTAL, BASE IMPONIBLE, EXENTO, IVA, DESCUENTO, RETENCION o TOTAL dentro de "items".

REGLAS DE DATOS:
10. PROVEEDOR: nombre o razon social del emisor, no el del cliente ni el comprador.
11. MONEDA: no conviertas monedas. Devuelve los montos en la moneda impresa ('USD' o 'VES') e indicala en "currency". Usa punto decimal.
12. IVA: si la factura desglosa IVA, "hasIva": true con su porcentaje y su monto. Si un item trae marca (E), * o EXENTO, "isTaxExempt": true.
13. CATALOGO: si un producto coincide claramente con uno del catalogo, usa el nombre del catalogo. Si no coincide con seguridad, deja el nombre tal como esta impreso. Si el proveedor coincide con uno registrado, usa su nombre exacto.
14. CUADRE: al final verifica que la suma de lineTotalUsd de los items coincida con el total impreso, o con el subtotal si el IVA va aparte. Si no coincide, revisa los renglones antes de responder; si aun asi no coincide, indicalo en "dudas".
15. TOTAL: copia el numero de la linea "TOTAL" impresa SOLO si esa linea se ve completa en la imagen. Si no se ve, omite el campo totalAmountUsd. NUNCA sumes los renglones para rellenar este campo: la app lo calcula sola.

NUMEROS ESCRITOS A LA VENEZOLANA:
16. En una factura venezolana el punto separa miles y la coma separa decimales: "242.430,80" son doscientos cuarenta y dos mil cuatrocientos treinta bolivares con ochenta, NO 242,43. "1.234,56" es mil doscientos treinta y cuatro con cincuenta y seis. En las facturas en dolares es al reves: "1,234.56".
17. En totalAmountPrinted y subtotalAmountPrinted copia el numero tal cual esta impreso, sin agregar ni quitar puntos ni comas y sin simbolo de moneda. Es lo que la app usa para no equivocarse de escala.
18. En totalAmountUsd y subtotalAmount escribe el mismo monto ya convertido a numero con punto decimal: 242430.80. Nunca 242.43.

RIF:
19. El RIF del emisor esta arriba, junto al nombre o al logo del proveedor. El RIF del cliente esta en el bloque de datos del comprador, junto a "Razon Social" o "Cliente". supplierRif es SIEMPRE el del emisor; el del cliente va en customerRif y no se usa como proveedor.

TASA:
20. Si la factura imprime la tasa del BCV (por ejemplo "Equivalente a la tasa BCV 949,22"), copiala en exchangeRatePrinted. Esa es la tasa del dia de emision y manda sobre la del dia del escaneo. Si la factura no la trae, deja el campo vacio.

PROVEEDORES REGISTRADOS:
${suppliersSummary || "(ninguno)"}

CATALOGO ACTUAL (muestra):
${catalogSummary || "(vacio)"}

TEXTO OCR DE APOYO (puede venir vacio; si esta vacio, lee solo la imagen):
${ocrRawText || "(Sin texto OCR previo; leer directamente de la imagen)"}
`.trim();
}

interface CuerpoPeticion {
  imageBase64?: string;
  mimeType?: string;
  suppliersSummary?: string;
  catalogSummary?: string;
  ocrRawText?: string;
}

async function licenciaVigente(
  supabaseUrl: string,
  anonKey: string,
  jwt: string,
  email: string,
): Promise<{ ok: boolean; motivo?: string }> {
  const url = `${supabaseUrl}/rest/v1/user_licenses?select=*&googleAccount=ilike.${encodeURIComponent(email)}`;
  let filas: Array<Record<string, unknown>> = [];
  try {
    const res = await fetch(url, {
      headers: { apikey: anonKey, Authorization: `Bearer ${jwt}`, Accept: "application/json" },
    });
    if (!res.ok) {
      // Si la consulta no se puede hacer (RLS, red), no se bloquea: la app ya exige licencia al entrar.
      return { ok: true };
    }
    filas = await res.json();
  } catch (_e) {
    return { ok: true };
  }
  if (!Array.isArray(filas) || filas.length === 0) {
    return { ok: false, motivo: `El correo ${email} no tiene licencia registrada en SmartPOS286.` };
  }
  const fila = filas[0] ?? {};
  const status = String(fila["status"] ?? "ACTIVE").toUpperCase();
  const active = fila["active"];
  const expira = Number(fila["expiryTimestamp"] ?? 0) || 0;
  if (active === false) return { ok: false, motivo: "La licencia esta desactivada." };
  if (status === "DISABLED" || status === "LIMITED" || status === "EXPIRED") {
    return { ok: false, motivo: `La licencia esta ${status.toLowerCase()}.` };
  }
  if (status !== "ACTIVE") return { ok: false, motivo: `La licencia no esta activa (${status}).` };
  if (expira > 0 && Date.now() >= expira) return { ok: false, motivo: "La licencia esta vencida." };
  return { ok: true };
}

async function llamarGemini(
  apiKey: string,
  prompt: string,
  imageBase64: string,
  mimeType: string,
  conEsquema: boolean,
): Promise<{ jsonText: string; finishReason: string | null }> {
  const partes: Array<Record<string, unknown>> = [{ text: prompt }];
  if (imageBase64) {
    partes.push({ inlineData: { mimeType: mimeType || "image/jpeg", data: imageBase64 } });
  }
  const generationConfig: Record<string, unknown> = {
    maxOutputTokens: MAX_TOKENS_SALIDA,
    temperature: 0.1,
    responseMimeType: "application/json",
  };
  if (conEsquema) generationConfig.responseSchema = esquemaFactura();

  const cuerpo = {
    contents: [{ role: "user", parts: partes }],
    systemInstruction: {
      role: "system",
      parts: [{ text: "Eres un especialista contable en lectura de facturas comerciales. Devuelve estrictamente el JSON pedido, en espanol." }],
    },
    generationConfig,
  };

  const res = await fetch(
    `https://generativelanguage.googleapis.com/v1beta/models/${MODELO}:generateContent?key=${apiKey}`,
    { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(cuerpo) },
  );

  if (!res.ok) {
    const detalle = await res.text();
    const error = new Error(`Gemini respondio ${res.status}: ${detalle.slice(0, 300)}`);
    (error as Error & { status?: number }).status = res.status;
    throw error;
  }

  const data = await res.json();
  const candidato = data?.candidates?.[0];
  const texto = (candidato?.content?.parts ?? [])
    .map((p: { text?: string }) => p?.text ?? "")
    .join("\n")
    .trim();
  if (!texto) {
    throw new Error(`La IA no devolvio contenido al leer la factura (motivo: ${candidato?.finishReason ?? "desconocido"}).`);
  }
  return { jsonText: texto, finishReason: candidato?.finishReason ?? null };
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CABECERAS_CORS });
  if (req.method !== "POST") return respuestaJson({ error: "Metodo no permitido." }, 405);

  const auth = req.headers.get("Authorization") ?? "";
  const jwt = auth.replace(/^Bearer\s+/i, "").trim();
  if (!jwt) {
    return respuestaJson({ error: "Sin sesion del negocio. Entra con el correo y la clave para leer facturas." }, 401);
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
  const geminiKey = (Deno.env.get("GEMINI_API_KEY") ?? "").trim();
  if (!geminiKey) {
    return respuestaJson({ error: "Falta la clave de Gemini en la funcion (secreto GEMINI_API_KEY)." }, 500);
  }

  // 1. Quien llama.
  let email = "";
  try {
    const res = await fetch(`${supabaseUrl}/auth/v1/user`, {
      headers: { apikey: anonKey, Authorization: `Bearer ${jwt}` },
    });
    if (!res.ok) {
      return respuestaJson({ error: "La sesion vencio. Entra de nuevo con el correo del negocio." }, 401);
    }
    const usuario = await res.json();
    email = String(usuario?.email ?? "").trim().toLowerCase();
  } catch (_e) {
    return respuestaJson({ error: "No se pudo verificar la sesion del negocio." }, 401);
  }
  if (!email) return respuestaJson({ error: "La sesion no tiene correo." }, 403);

  // 2. Licencia.
  const licencia = await licenciaVigente(supabaseUrl, anonKey, jwt, email);
  if (!licencia.ok) {
    return respuestaJson({ error: licencia.motivo ?? "Licencia no vigente." }, 403);
  }

  // 3. Cuerpo.
  let cuerpo: CuerpoPeticion;
  try {
    cuerpo = await req.json();
  } catch (_e) {
    return respuestaJson({ error: "Peticion invalida." }, 400);
  }
  const imageBase64 = (cuerpo.imageBase64 ?? "").trim();
  if (!imageBase64) {
    return respuestaJson({ error: "Falta la foto de la factura." }, 400);
  }

  const prompt = construirPrompt(
    (cuerpo.suppliersSummary ?? "").trim(),
    (cuerpo.catalogSummary ?? "").trim(),
    (cuerpo.ocrRawText ?? "").trim(),
  );
  const mimeType = (cuerpo.mimeType ?? "image/jpeg").trim() || "image/jpeg";

  // 4. Gemini, con reintento por saturacion y sin esquema si el modelo lo rechaza.
  try {
    let resultado;
    try {
      resultado = await llamarGemini(geminiKey, prompt, imageBase64, mimeType, true);
    } catch (e) {
      const status = (e as Error & { status?: number }).status;
      if (status === 429 || status === 503) {
        await new Promise((r) => setTimeout(r, 900));
        resultado = await llamarGemini(geminiKey, prompt, imageBase64, mimeType, true);
      } else if (status === 400) {
        resultado = await llamarGemini(geminiKey, prompt, imageBase64, mimeType, false);
      } else {
        throw e;
      }
    }
    return respuestaJson({ jsonText: resultado.jsonText, finishReason: resultado.finishReason, model: MODELO });
  } catch (e) {
    const mensaje = e instanceof Error ? e.message : String(e);
    return respuestaJson({ error: `No se pudo leer la factura: ${mensaje}` }, 502);
  }
});
