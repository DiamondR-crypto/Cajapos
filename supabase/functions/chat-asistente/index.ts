// Funcion de Supabase: el asistente "Oli" de NOMA Chat.
//
// Recibe la pregunta del usuario y el hilo, consulta los datos del negocio CON LA SESION DEL
// USUARIO (asi la RLS le devuelve solo sus filas) y le pide a Gemini que la conteste.
//
// Reglas que se cumplen aca, no solo en el prompt:
//   1. Ningun numero sale del modelo: los totales los calcula esta funcion con las filas leidas.
//   2. Si la consulta falla, se devuelve "no pude consultar" sin llamar al modelo. Un error nunca
//      se convierte en un cero.
//   3. Los ceros que se muestran son reales: la consulta anduvo y no habia movimientos.
//
// Secretos: GEMINI_API_KEY (la llave de Gemini, del lado del servidor).

const MODELO = "gemini-3.5-flash-lite";

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

interface Respuesta {
  respuesta: string;
  datos?: unknown;
  error?: string;
}

function json(cuerpo: Respuesta, estado = 200) {
  return new Response(JSON.stringify(cuerpo), {
    status: estado,
    headers: { "Content-Type": "application/json", ...CORS },
  });
}

function redondear(n: number): number {
  return Math.round(n * 100) / 100;
}

function dia(ms: number): string {
  return new Date(ms).toISOString().slice(0, 10);
}

/** Pide una tabla con el JWT del usuario: la RLS decide que filas ve. */
async function leer(
  url: string,
  apikey: string,
  jwt: string,
  tabla: string,
  consulta: string
): Promise<unknown[]> {
  // `apikey` va con la clave publica del proyecto; la sesion del usuario va en Authorization.
  // Con el JWT en las dos, PostgREST contesta "Invalid API key".
  const r = await fetch(`${url}/rest/v1/${tabla}?${consulta}`, {
    headers: { apikey, Authorization: `Bearer ${jwt}`, Accept: "application/json" },
  });
  if (!r.ok) {
    const detalle = (await r.text()).slice(0, 200);
    throw new Error(`${tabla}: ${r.status} ${detalle}`);
  }
  return await r.json() as unknown[];
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });
  if (req.method !== "POST") return json({ respuesta: "", error: "Metodo no permitido" }, 405);

  const jwt = (req.headers.get("Authorization") ?? "").replace(/^Bearer\s+/i, "").trim();
  if (!jwt) return json({ respuesta: "", error: "Falta la sesion." }, 401);

  const url = (Deno.env.get("SUPABASE_URL") ?? "").trim().replace(/\/$/, "");
  const apikey = (Deno.env.get("SUPABASE_ANON_KEY") ?? "").trim();
  const llave = (Deno.env.get("GEMINI_API_KEY") ?? "").trim();
  if (!url || !apikey || !llave) return json({ respuesta: "", error: "Falta configurar la funcion." }, 500);

  let pregunta = "";
  try {
    const cuerpo = await req.json();
    pregunta = String(cuerpo?.pregunta ?? "").trim().slice(0, 1000);
  } catch {
    return json({ respuesta: "", error: "El cuerpo no es JSON." }, 400);
  }
  if (!pregunta) return json({ respuesta: "", error: "Falta la pregunta." }, 400);

  const ahora = Date.now();
  const desde30 = ahora - 30 * 24 * 60 * 60 * 1000;
  const desde7 = ahora - 7 * 24 * 60 * 60 * 1000;
  const inicioMes = new Date(new Date(ahora).getFullYear(), new Date(ahora).getMonth(), 1).getTime();

  let ventas: any[] = [];
  let productos: any[] = [];
  let items: any[] = [];
  try {
    ventas = await leer(url, apikey, jwt, "pos_sales",
      `select=timestamp,totalUsd,totalBs,customerName,paymentCreditUsd,paymentCasheaUsd&timestamp=gte.${desde30}&order=timestamp.desc&limit=2000`);
    productos = await leer(url, apikey, jwt, "pos_products",
      `select=name,stock,priceUsd,costPriceUsd&limit=2000`);
    items = await leer(url, apikey, jwt, "pos_sale_items",
      `select=saleId,productName,quantity,priceUsd&limit=5000`);
  } catch (t) {
    // No se pudo consultar: se dice, no se inventa un cero.
    return json({
      respuesta:
        "No pude consultar los datos del negocio en este momento, así que no te doy números. " +
        "Probá de nuevo en un rato.",
      error: (t as Error).message,
    });
  }

  const sumar = (filas: any[], desde: number) =>
    filas.filter((f) => Number(f.timestamp) >= desde);
  const total = (filas: any[], campo: string) =>
    redondear(filas.reduce((s, f) => s + (Number(f[campo]) || 0), 0));

  const hoyInicio = new Date(new Date(ahora).getFullYear(), new Date(ahora).getMonth(), new Date(ahora).getDate()).getTime();
  const deHoy = sumar(ventas, hoyInicio);
  const de7 = sumar(ventas, desde7);
  const delMes = sumar(ventas, inicioMes);

  const bajoStock = productos
    .filter((p) => Number(p.stock) <= 3)
    .slice(0, 15)
    .map((p) => ({ nombre: p.name, stock: Number(p.stock) }));

  const ventasPorId = new Map<string, any>(ventas.map((v) => [String(v.timestamp), v]));
  const porProducto = new Map<string, { nombre: string; cantidad: number; total_usd: number }>();
  for (const it of items) {
    const venta = ventasPorId.get(String(it.saleId)) ?? null;
    if (!venta && !items.length) continue;
    const clave = String(it.productName ?? "");
    if (!clave) continue;
    const previo = porProducto.get(clave) ?? { nombre: clave, cantidad: 0, total_usd: 0 };
    previo.cantidad += Number(it.quantity) || 0;
    previo.total_usd += (Number(it.quantity) || 0) * (Number(it.priceUsd) || 0);
    porProducto.set(clave, previo);
  }
  const topProductos = [...porProducto.values()]
    .sort((a, b) => b.cantidad - a.cantidad)
    .slice(0, 10)
    .map((p) => ({ ...p, total_usd: redondear(p.total_usd) }));

  const conCredito = ventas.filter((v) => (Number(v.paymentCreditUsd) || 0) > 0.009);
  const creditos = {
    facturas: conCredito.length,
    total_usd: total(conCredito, "paymentCreditUsd"),
    clientes: conCredito.slice(0, 10).map((v) => ({
      cliente: v.customerName || "Consumidor Final",
      monto_usd: redondear(Number(v.paymentCreditUsd) || 0),
      fecha: dia(Number(v.timestamp) || ahora),
    })),
  };

  const datos = {
    fecha_de_hoy: dia(ahora),
    hoy: { facturas: deHoy.length, total_usd: total(deHoy, "totalUsd"), total_bs: total(deHoy, "totalBs") },
    ultimos_7_dias: { facturas: de7.length, total_usd: total(de7, "totalUsd") },
    mes_actual: { facturas: delMes.length, total_usd: total(delMes, "totalUsd") },
    ultimos_30_dias: { facturas: ventas.length, total_usd: total(ventas, "totalUsd") },
    productos_bajo_stock: bajoStock,
    productos_mas_vendidos_30_dias: topProductos,
    creditos_pendientes: creditos,
    productos_en_catalogo: productos.length,
  };

  const sistema = `Sos Oli, el asistente de un negocio que usa el sistema NOMA Suite.
Contestás en español, corto: dos o tres frases, con el número exacto y el período.

Reglas que no podés romper:
1. Solo podés dar números que estén en DATOS. Si el dato no está, decí que no lo tenés y ofrecé lo que sí podés ver.
2. Si una lista viene vacía, es "no hay movimientos en ese período". Si DATOS no llegó, es "no pude consultar". Nunca los mezcles ni inventes un cero.
3. Los totales en dólares y en bolívares salen de DATOS tal cual. No conviertas ni recalcules.
4. Si la pregunta no es sobre el negocio, decí que solo podés ayudar con los datos de la tienda.

DATOS (últimos 30 días, calculados de la base):
${JSON.stringify(datos, null, 1)}`;

  try {
    const r = await fetch(
      `https://generativelanguage.googleapis.com/v1beta/models/${MODELO}:generateContent?key=${llave}`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          systemInstruction: { parts: [{ text: sistema }] },
          contents: [{ role: "user", parts: [{ text: pregunta }] }],
          generationConfig: { temperature: 0.2, maxOutputTokens: 400 },
        }),
      }
    );
    if (!r.ok) {
      const detalle = (await r.text()).slice(0, 200);
      return json({
        respuesta: "No pude consultar al asistente en este momento. Probá de nuevo en un rato.",
        error: `Gemini ${r.status}: ${detalle}`,
      });
    }
    const cuerpo = await r.json();
    const texto = (cuerpo?.candidates?.[0]?.content?.parts ?? [])
      .map((p: any) => String(p?.text ?? ""))
      .join("")
      .trim();
    return json({
      respuesta: texto || "No pude armar la respuesta. Probá de nuevo.",
      datos,
    });
  } catch (t) {
    return json({
      respuesta: "No pude consultar al asistente en este momento. Probá de nuevo en un rato.",
      error: (t as Error).message,
    });
  }
});
