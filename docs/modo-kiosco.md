# Modo kiosco (punto de venta dedicado)

Dos niveles. El nivel 1 es lo que está construido y se prueba sin computadora. El nivel 2 está
documentado y **no** está construido todavía.

## Nivel 1 — lo que hay hoy en la app

Se prende y se apaga en **Ajustes > Modo kiosco**. Nada queda forzado para todos los equipos.

1. **Abrir sola al prender el teléfono.** La app se declara como pantalla de inicio
   (`CATEGORY_HOME` en el manifiesto, además del lanzador normal). Android no deja elegir la
   pantalla de inicio desde la app: el dueño la elige una vez en el sistema.
2. **Fijar en pantalla (screen pinning del sistema).** Se puede fijar a mano ("Fijar ahora") o
   pedir que se fije al abrir ("Fijar al abrir la app"). Android muestra su propia confirmación
   la primera vez.
3. **Salida del dueño.** El botón "Soltar" en Ajustes > Modo kiosco suelta el fijado. También
   sirve el gesto del sistema: atrás + vista de apps mantenidos.

Qué NO hace el nivel 1:

- No impide que alguien cambie la app de inicio en Ajustes de Android.
- No impide desinstalar la app ni abrir otras apps si se suelta el fijado.
- No sobrevive un reinicio: al reiniciar, el fijado se suelta solo (vuelve a fijarse si está
  activado "Fijar al abrir la app").
- El fijado no permite más de una app: mientras está fijado, el teléfono queda en esta app.

### Pasos en el teléfono (para pasar tal cual)

1. Instalar el APK.
2. Abrir Ajustes > Modo kiosco y prender **Activar modo kiosco**.
3. Tocar **Elegir app de inicio**. Se abre la pantalla de inicio de Android: elegir
   **SmartPOS286** y marcar **Siempre** (o "Usar siempre esta app").
4. Volver a la app y tocar **Comprobar** para confirmar que quedó como pantalla de inicio.
5. Probar: apagar y prender el teléfono. Debe abrir la app sola.
6. Para dejarlo fijo: prender **Fijar al abrir la app**, o tocar **Fijar ahora** y confirmar el
   aviso de Android.
7. Para salir: Ajustes > Modo kiosco > **Soltar**. O mantener atrás + vista de apps.
8. Para dejarlo como un teléfono normal: apagar **Activar modo kiosco** y, en Ajustes de
   Android > Aplicaciones > Aplicación de inicio, elegir el lanzador que tenía antes.

## Nivel 2 — kiosco de verdad (documentado, sin construir)

Lo que falta para que el equipo quede realmente bloqueado, sin depender de que nadie toque
Ajustes:

1. **Receptor de administrador de dispositivos** (`DeviceAdminReceiver`) declarado en el
   manifiesto con su política (`device_admin.xml`).
2. **Dueño del dispositivo** (`DevicePolicyManager`), que es lo que habilita bloquear de verdad:
   - `adb shell dpm set-device-owner com.example/.admin.CajaposDeviceAdminReceiver` una vez por
     USB, con el teléfono recién restablecido y sin ninguna cuenta agregada.
   - Para equipos reales, Google recomienda **enrolamiento por QR** (Android Enterprise) en vez
     del comando por USB: se genera un QR desde el panel y el teléfono se enrola solo al
     arrancar.
3. **Lock task allowlisting**: con `setLockTaskPackages` se permite que la app entre en modo
   tarea bloqueada sin que el usuario pueda salir; ahí se define qué apps quedan alcanzables
   (por ejemplo, la impresora o el teléfono, si el dueño quiere).
4. **Políticas del dueño**: impedir desinstalar, impedir agregar cuentas, impedir cambiar la app
   de inicio, y (opcional) apagar la cámara o el Bluetooth según lo que necesite la caja.

Riesgos a tener en cuenta antes de construirlo:

- Ser dueño del dispositivo es difícil de revertir en el equipo: hay que quitar el dueño antes
  de poder desinstalar o cambiar cosas.
- Si el equipo se restablece sin el dueño configurado, el modo kiosco fuerte no se puede activar
  por USB sin volver a restablecerlo.
- El modo de tarea bloqueada con allowlist puede dejar la caja sin acceso al teclado del sistema
  o a la impresora si no se listan bien las apps.
