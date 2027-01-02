// Funcion de Supabase: manda por correo los reportes de error y sugerencias de la app.
//
// Se dispara con un webhook de base de datos sobre `pos_reportes` (INSERT). La clave del servicio
// de correo vive aca, como secreto de la funcion (BREVO_API_KEY), no en el APK.
//
// Secretos que necesita:
//   BREVO_API_KEY      clave de Brevo (plan gratis, sin tarjeta).
//   REPORTE_DESTINO    a que correo llegan los reportes.
//   REPORTE_REMITENTE  desde que correo salen (tiene que estar validado en Brevo).
//
// Si el correo falla, el reporte ya esta guardado en la tabla: no se pierde nada.

const BREVO = "https://api.brevo.com/v3/smtp/email";

interface Reporte {
  id?: string;
  ownerEmail?: string;
  tipo?: string;
  mensaje?: string;
  appVersion?: string;
  deviceId?: string;
  deviceModel?: string;
  usuario?: string;
  capturaPath?: string | null;
  createdAt?: string;
}

function respuesta(cuerpo: unknown, estado = 200) {
  return new Response(JSON.stringify(cuerpo), {
    status: estado,
    headers: { "Content-Type": "application/json" },
  });
}

function escapar(texto: string): string {
  return texto
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;");
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return respuesta({ error: "Metodo no permitido" }, 405);

  const clave = (Deno.env.get("BREVO_API_KEY") ?? "").trim();
  const destino = (Deno.env.get("REPORTE_DESTINO") ?? "").trim();
  const remitente = (Deno.env.get("REPORTE_REMITENTE") ?? "").trim();
  if (!clave || !destino || !remitente) {
    return respuesta({ error: "Faltan secretos: BREVO_API_KEY, REPORTE_DESTINO o REPORTE_REMITENTE." }, 500);
  }

  let reporte: Reporte;
  try {
    const cuerpo = await req.json();
    reporte = (cuerpo?.record ?? cuerpo) as Reporte;
  } catch {
    return respuesta({ error: "El cuerpo no es JSON." }, 400);
  }

  const mensaje = (reporte.mensaje ?? "").trim();
  if (!mensaje) return respuesta({ error: "El reporte viene sin mensaje." }, 400);

  const tipo = reporte.tipo === "sugerencia" ? "Sugerencia" : "Error";
  const asunto = `[NOMA Suite] ${tipo} de ${reporte.ownerEmail ?? "un negocio"}`;
  const filas: string[] = [
    ["Tipo", tipo],
    ["Mensaje", mensaje],
    ["Negocio", reporte.ownerEmail ?? ""],
    ["Usuario", reporte.usuario ?? ""],
    ["Version de la app", reporte.appVersion ?? ""],
    ["Equipo", reporte.deviceModel ?? ""],
    ["Id del equipo", reporte.deviceId ?? ""],
    ["Captura", reporte.capturaPath ? `bucket privado reportes: ${reporte.capturaPath}` : "sin captura"],
    ["Fecha", reporte.createdAt ?? ""],
  ].map(([k, v]) => `<tr><td style="padding:4px 10px 4px 0;color:#555">${k}</td><td style="padding:4px 0">${escapar(String(v))}</td></tr>`);

  const html = `<h2 style="font-family:sans-serif">${tipo} desde la app</h2>
    <table style="font-family:sans-serif;font-size:14px">${filas.join("")}</table>`;

  try {
    const r = await fetch(BREVO, {
      method: "POST",
      headers: {
        "api-key": clave,
        "Content-Type": "application/json",
        "Accept": "application/json",
      },
      body: JSON.stringify({
        sender: { email: remitente, name: "NOMA Suite" },
        to: [{ email: destino }],
        subject: asunto,
        htmlContent: html,
      }),
    });
    if (!r.ok) {
      const detalle = (await r.text()).slice(0, 300);
      return respuesta({ error: `Brevo respondio ${r.status}: ${detalle}` }, 502);
    }
    return respuesta({ enviado: true });
  } catch (t) {
    return respuesta({ error: `No se pudo enviar: ${(t as Error).message}` }, 502);
  }
});
