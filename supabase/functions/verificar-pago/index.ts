// Verificación de Pago Móvil contra la API de Conciliación del Banco de Venezuela
// (manual MDU-006, enero 2024). La clave del banco es de cada negocio y vive en
// la tabla privada `verificacion_pago`: esta función la lee con la clave de
// servicio y nunca la devuelve ni la manda al navegador.
//
// POST { pedido_id, telefono? }
//   - Con la sesión del dueño (Authorization: Bearer <jwt>) verifica un pedido suyo.
//   - Sin sesión (el catálogo), exige el teléfono con el que se hizo el pedido.
// Devuelve { estado, mensaje, monto? } con estado:
//   confirmado | no_encontrado | datos_incompletos | error | sin_configuracion | esperando

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const json = (cuerpo: unknown, status = 200) =>
  new Response(JSON.stringify(cuerpo), {
    status,
    headers: { ...cors, "Content-Type": "application/json" },
  });

const soloDigitos = (v: unknown) => String(v ?? "").replace(/[^0-9]/g, "");

/** El manual pide la cédula como V27037606: letra y números, sin puntos ni guiones. */
function cedulaLimpia(v: unknown): string {
  return String(v ?? "").toUpperCase().replace(/[^A-Z0-9]/g, "");
}

/** Importe con punto decimal y dos decimales, como pide el manual (120.00). */
function importeBonito(v: unknown): string {
  const n = Number(v ?? 0);
  return (Number.isFinite(n) ? n : 0).toFixed(2);
}

/** Fecha del pago en Venezuela, sin barras: 2026-12-29. */
function fechaVenezuela(iso: string): string {
  const d = new Date(iso);
  const partes = new Intl.DateTimeFormat("en-CA", {
    timeZone: "America/Caracas",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(d);
  return partes; // en-CA ya viene como YYYY-MM-DD
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ estado: "error", mensaje: "Método no permitido" }, 405);

  let cuerpo: { pedido_id?: string; telefono?: string };
  try {
    cuerpo = await req.json();
  } catch {
    return json({ estado: "error", mensaje: "Cuerpo inválido" }, 400);
  }
  const pedidoId = String(cuerpo.pedido_id ?? "").trim();
  if (!pedidoId) return json({ estado: "error", mensaje: "Falta el pedido" }, 400);

  const url = Deno.env.get("SUPABASE_URL")!;
  const servicio = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const admin = createClient(url, servicio, { auth: { persistSession: false } });

  // Quién llama: dueño con sesión, o el catálogo con el teléfono del pedido.
  let duenoId: string | null = null;
  const auth = req.headers.get("Authorization") ?? "";
  const token = auth.toLowerCase().startsWith("bearer ") ? auth.slice(7).trim() : "";
  if (token) {
    const { data } = await admin.auth.getUser(token);
    if (data?.user) duenoId = data.user.id;
  }

  const { data: pedido, error: errPedido } = await admin
    .from("pedidos")
    .select("id, negocio_id, telefono, cedula, pago_referencia, pago_monto, pago_banco_origen, pago_estado, creado, pago_intentado_en")
    .eq("id", pedidoId)
    .maybeSingle();
  if (errPedido) return json({ estado: "error", mensaje: errPedido.message }, 500);
  if (!pedido) return json({ estado: "error", mensaje: "Ese pedido no existe" }, 404);

  const { data: negocio } = await admin
    .from("negocios")
    .select("id, dueno, nombre")
    .eq("id", pedido.negocio_id)
    .maybeSingle();
  if (!negocio) return json({ estado: "error", mensaje: "La tienda no existe" }, 404);

  if (duenoId) {
    if (negocio.dueno !== duenoId) {
      return json({ estado: "error", mensaje: "Ese pedido no es de tu tienda" }, 403);
    }
  } else {
    const telPedido = soloDigitos(pedido.telefono);
    const telLlamada = soloDigitos(cuerpo.telefono);
    if (!telPedido || telPedido !== telLlamada) {
      return json({ estado: "error", mensaje: "No se pudo comprobar el pedido" }, 403);
    }
  }

  if (pedido.pago_estado === "confirmado") {
    return json({ estado: "confirmado", mensaje: "Ese pago ya estaba confirmado" });
  }
  if (!pedido.pago_referencia) {
    return json({ estado: "datos_incompletos", mensaje: "El pedido no tiene número de referencia" });
  }

  const { data: config } = await admin
    .from("verificacion_pago")
    .select("endpoint, api_key, telefono_destino, activo")
    .eq("negocio_id", pedido.negocio_id)
    .maybeSingle();

  if (!config || !config.activo || !config.api_key || !config.telefono_destino) {
    return json({
      estado: "sin_configuracion",
      mensaje: "La tienda todavía no cargó su clave del banco; el pago queda por confirmar.",
    });
  }

  // Una consulta cada dos minutos por pedido, para no gastar la cuota del banco.
  const ahora = Date.now();
  const ultimo = pedido.pago_intentado_en ? new Date(pedido.pago_intentado_en).getTime() : 0;
  if (ultimo && ahora - ultimo < 120000) {
    return json({ estado: "esperando", mensaje: "Se consultó hace un momento; probá de nuevo en un rato." });
  }
  await admin.from("pedidos").update({ pago_intentado_en: new Date().toISOString() }).eq("id", pedido.id);

  const consulta = {
    cedulaPagador: cedulaLimpia(pedido.cedula),
    telefonoPagador: soloDigitos(pedido.telefono),
    telefonoDestino: soloDigitos(config.telefono_destino),
    referencia: String(pedido.pago_referencia).trim(),
    fechaPago: fechaVenezuela(pedido.creado),
    importe: importeBonito(pedido.pago_monto),
    bancoOrigen: String(pedido.pago_banco_origen ?? "0102").replace(/[^0-9]/g, "") || "0102",
  };

  const faltan = Object.entries(consulta).filter(([, v]) => !v).map(([k]) => k);
  if (faltan.length) {
    const mensaje = `Faltan datos para consultar: ${faltan.join(", ")}`;
    await admin.from("pedidos").update({ pago_estado: "por_confirmar", pago_mensaje: mensaje }).eq("id", pedido.id);
    return json({ estado: "datos_incompletos", mensaje });
  }

  let respuesta: Response;
  try {
    const control = new AbortController();
    const corte = setTimeout(() => control.abort(), 25000);
    respuesta = await fetch(config.endpoint, {
      method: "POST",
      headers: { "X-API-Key": config.api_key, "Content-Type": "application/json" },
      body: JSON.stringify(consulta),
      signal: control.signal,
    });
    clearTimeout(corte);
  } catch (e) {
    const mensaje = `No se pudo consultar al banco: ${(e as Error).message}`;
    await admin.from("pedidos").update({ pago_estado: "por_confirmar", pago_mensaje: mensaje }).eq("id", pedido.id);
    return json({ estado: "error", mensaje });
  }

  const texto = await respuesta.text();
  let datos: Record<string, unknown> | null = null;
  try {
    datos = JSON.parse(texto);
  } catch {
    datos = null;
  }

  const code = Number(datos?.code ?? 0);
  const mensajeBanco = String(datos?.message ?? texto).slice(0, 300);

  if (respuesta.ok && code === 1000) {
    const monto = (datos?.data as Record<string, unknown> | null)?.amount ?? null;
    await admin
      .from("pedidos")
      .update({
        pago_estado: "confirmado",
        estado: "cobrado",
        pago_confirmado_en: new Date().toISOString(),
        pago_confirmado_por: "api",
        pago_mensaje: mensajeBanco,
      })
      .eq("id", pedido.id);
    return json({ estado: "confirmado", mensaje: mensajeBanco, monto });
  }

  // El manual usa 1010 para dos casos distintos: el pago no existe o faltó un dato.
  const esDatosFaltantes = /mandatorio|null/i.test(mensajeBanco);
  const estado = code === 1010 && !esDatosFaltantes ? "no_encontrado" : "datos_incompletos";
  const mensaje = code === 1010 && !esDatosFaltantes
    ? "El banco no encontró ese pago móvil con esos datos."
    : mensajeBanco || `El banco rechazó la consulta (HTTP ${respuesta.status}).`;

  await admin.from("pedidos").update({ pago_estado: "por_confirmar", pago_mensaje: mensaje }).eq("id", pedido.id);
  return json({ estado, mensaje });
});
