# Modo kiosco (punto de venta dedicado)

Dos niveles, los dos ya en la app.

- **Nivel 1** — se prueba sin computadora: la app se ofrece como pantalla de inicio y se puede
  fijar en pantalla (pinning del sistema). Se prende y se apaga en Ajustes > Modo kiosco.
- **Nivel 2** — kiosco de verdad: la app queda como **dueño del dispositivo** y entra en tarea
  bloqueada, sin salida por gestos. Necesita un paso por computadora, una sola vez por USB.

---

## Nivel 1: pasos en el teléfono

1. Instalar el APK. Si se instala por USB, usar **siempre** `adb install -r -t` (ver el aviso
   de testOnly más abajo: sin `-t` el sistema rechaza el APK con `INSTALL_FAILED_TEST_ONLY`).
2. Ajustes > Modo kiosco > prender **Activar modo kiosco**.
3. Tocar **Elegir app de inicio**. Se abre la pantalla de inicio de Android: elegir
   **SmartPOS286** y **Siempre**.
4. Volver a la app y tocar **Comprobar**: debe decir que la app es la pantalla de inicio.
5. Probar: apagar y prender el teléfono. Debe abrir la app sola.
6. Para dejarlo fijo: prender **Fijar al abrir la app**, o tocar **Fijar ahora** y confirmar el
   aviso de Android.
7. Para salir: Ajustes > Modo kiosco > **Soltar**, o mantener atrás + vista de apps.

Lo que el nivel 1 **no** hace: no impide cambiar la app de inicio en Ajustes de Android, no
impide desinstalar, y el fijado se suelta al reiniciar.

---

## Pantalla de accesos (mini lanzador)

Con la licencia habilitada aparece un botón en la barra de arriba que abre cuatro atajos grandes:
WhatsApp, calculadora, llamadas (marcador) y Wi-Fi (panel de redes; si el teléfono no lo tiene,
abre los ajustes de Wi-Fi).

- Se prende y se apaga por licencia (`accessPanelEnabled`, con roles).
- Los paquetes de esas apps se agregan a la lista permitida de la tarea bloqueada, así se abren
  sin salir del kiosco.
- Si una app no está instalada, su botón sale apagado con el motivo, no falla al tocarlo.

## Documentos (ver lo que la app generó)

Con la licencia habilitada aparece un botón de carpeta en la barra de arriba. Muestra los archivos
que la propia app generó (PDF, CSV e imágenes), los más nuevos primero, con nombre, fecha y tipo.

- Tocar uno lo abre adentro: CSV como tabla desplazable, PDF con el visor del sistema
  (`PdfRenderer`), imágenes con zoom de pellizco.
- Solo mira las carpetas de la app: no pide permiso de almacenamiento ni explora el teléfono.
- Si el archivo ya no está, avisa y refresca la lista.
- Es solo lectura: no borra ni renombra.
- Ojo: los PDF y CSV se arman primero en la carpeta cache de la app, y Android puede vaciarla
  cuando necesita espacio. Lo que ya no esté, no aparece.

## Nivel 2: dueño del dispositivo (kiosco de verdad)

### Antes de empezar (importante si el teléfono se puede devolver)

- El administrador va declarado como **testOnly** justamente para poder quitarlo **sin
  restablecer** el teléfono.
- Por eso el APK de prueba se instala con `adb install -r -t`. Sin `-t`, Android lo rechaza con
  `INSTALL_FAILED_TEST_ONLY`.
- La marca testOnly se activa solo en las compilaciones de prueba (debug). En la de producción
  queda apagada, porque Play no acepta apps marcadas como testOnly. Consecuencia: en la versión
  de producción, quitar el dueño exige restablecer el teléfono.
- Un **restablecimiento de fábrica siempre lo saca**.
- Si el teléfono ya tiene una cuenta de Google agregada, **`dpm set-device-owner` va a fallar**.
  En ese caso hay que restablecer primero y, en el asistente inicial, **no agregar ninguna
  cuenta** (se puede saltear y agregarla después de configurar el dueño).
- Después de un restablecimiento, si el equipo tenía una cuenta de Google, Android puede pedir
  esa cuenta al arrancar (protección de restablecimiento, FRP). Tener a mano el correo y la
  contraseña de esa cuenta antes de restablecer.

### Paso a paso

1. **En el teléfono**: Ajustes > Acerca del teléfono > tocar 7 veces "Número de compilación"
   para habilitar Opciones de desarrollador.
2. Ajustes > Opciones de desarrollador > prender **Depuración USB**.
3. **En la computadora**: instalar las herramientas de Android (adb). Con Ubuntu:
   `sudo apt install android-tools-adb`. Con Windows/Mac: Android SDK Platform Tools.
4. Conectar el teléfono por USB. En el teléfono, aceptar el aviso **"¿Permitir depuración USB?"**
   (marcar "Permitir siempre desde esta computadora").
5. En la computadora, comprobar que el teléfono aparece:
   ```
   adb devices
   ```
   Debe listar el equipo como `device` (no `unauthorized`).
6. Instalar la app (si no está instalada). Con el APK en la carpeta actual:
   ```
   adb install -r -t SmartPOS286.apk
   ```
7. Poner a la app como **dueña del dispositivo**. Ojo: el paquete instalado es
   `com.aistudio.cajapos.mqplvx` y la clase del receptor es
   `com.example.admin.CajaposDeviceAdminReceiver`. El comando correcto, con el componente
   completo, es:
   ```
   adb shell dpm set-device-owner com.aistudio.cajapos.mqplvx/com.example.admin.CajaposDeviceAdminReceiver
   ```
   Si el comando se arma con un paquete que no es el instalado, Android responde
   `IllegalArgumentException: Unknown admin`. Para ver el paquete real:
   ```
   adb shell pm list packages | grep -i cajapos
   ```
   La app también muestra el comando exacto en Ajustes > Modo kiosco.
   Si sale `Success: Device owner set to package ComponentInfo{com.example/...}`, quedó.
   Si sale un error de cuentas existentes, ver "Si el teléfono ya tiene cuenta" más abajo.
8. Abrir la app > Ajustes > Modo kiosco. Ahora el punto 3 debe decir que la app es dueña del
   teléfono. Tocar **Comprobar** si hace falta.
9. Tocar **Entrar en kiosco**. Pasan dos cosas: la app se fija como **pantalla de inicio
   persistente** (el botón Home vuelve siempre a la app, no al lanzador de fábrica) y entra en
   **tarea bloqueada** (los gestos del sistema no salen). Ajustes muestra si el inicio
   persistente está puesto.
10. Probar: intentar salir con atrás + vista de apps y con el botón de inicio. Debe quedarse en
    la app.
10b. Probar el reinicio: apagar y prender el teléfono. La app tiene que abrir sola **y volver a
    quedar bloqueada**, sin que nadie entre al kiosco a mano. Eso lo hace el receptor de arranque
    (`KioskBootReceiver`), solo si se cumplen las tres: el interruptor de kiosco está prendido,
    la app es dueña del dispositivo y la licencia está vigente. Si alguna falla, abre normal y
    no bloquea nada.
11. Para salir del kiosco (el dueño): Ajustes > Modo kiosco > **Salir del kiosco**. Eso suelta
    la tarea bloqueada **y** quita el inicio persistente, para no dejar el teléfono secuestrado:
    el botón Home vuelve a abrir el lanzador de siempre.

### Quitar el dueño del dispositivo (camino de vuelta)

Con el teléfono conectado por USB y la depuración activada:

```
adb shell dpm remove-active-admin com.aistudio.cajapos.mqplvx/com.example.admin.CajaposDeviceAdminReceiver
```

Si responde `Success`, el teléfono vuelve a ser normal: se puede desinstalar la app, cambiar la
app de inicio y demas. **Este comando solo funciona porque el administrador está declarado como
testOnly.** Si en el futuro se quita esa marca, la única forma de sacarlo es restablecer de
fábrica.

También se puede desactivar el administrador desde Ajustes > Seguridad > Aplicaciones de
administración del dispositivo (puede pedir confirmación).

### Si el teléfono ya tiene cuenta de Google

`dpm set-device-owner` falla con un mensaje de cuentas existentes. Dos caminos:

- **Sacar las cuentas** (si el equipo es de uno): Ajustes > Cuentas > elegir la cuenta > Quitar
  cuenta, y repetir para todas. Después reintentar el comando del paso 7.
- **Restablecer de fábrica** (lo más seguro): Ajustes > Sistema > Opciones de restablecimiento >
  Borrar todos los datos. Al arrancar, en el asistente **saltear** la cuenta de Google, volver a
  activar la depuración USB, instalar la app y correr el comando del paso 7.

### Advertencias

- Ser dueño del dispositivo es difícil de revertir si el equipo se restablece sin haberlo
  quitado antes: hay que volver a restablecer y repetir el procedimiento.
- Con la tarea bloqueada activa, el teléfono queda en esta app. Si el dueño quiere dejar
  alcanzable otra app (por ejemplo la impresora), hay que agregarla a la lista permitida.
- Si el teléfono se reinicia, el kiosco de verdad se vuelve a activar solo: el receptor de
  arranque vuelve a entrar en kiosco si el interruptor está prendido, la app es dueña y la
  licencia está vigente. El nivel 1 (fijado simple) sí se suelta al reiniciar.
- La salida del dueño sigue existiendo siempre: Ajustes > Modo kiosco > Salir del kiosco.
- Para devolver el teléfono por garantía: correr `dpm remove-active-admin`, desinstalar la app y,
  si se quiere dejar limpio, restablecer de fábrica.

## Accesos en ventana flotante

Con el interruptor de kiosco prendido, los accesos del panel (WhatsApp, calculadora y llamadas)
piden la ventana flotante: quedan encima de la caja, chicos y movibles, para atender un cliente
sin salir del punto de venta. El tamaño lo fija la app (`AccesosKiosco`): 72% del ancho y 62% del
alto de la pantalla, con 8 dp de margen arriba a la izquierda. Wi-Fi queda a pantalla completa
porque es un panel del sistema, no una app.

Se pide con `ActivityOptions.setLaunchBounds` más el modo de ventana flotante (`WINDOWING_MODE_FREEFORM`,
que no está en el SDK público y va por reflexión). Si el equipo la acepta, abre flotando; si no,
abre a pantalla completa. **El resultado es el mismo en cada toque del mismo teléfono**: no alterna.

### De qué depende

El sistema solo acepta la ventana flotante si el equipo declara soporte de ventanas flotantes
(`config_freeformWindowManagement` del sistema, o el ajuste global `enable_freeform_support`
prendido y reiniciado). Es una decisión del teléfono, no de la app: el dueño de dispositivo no
puede prenderla por sí solo, porque `WRITE_SECURE_SETTINGS` no es un permiso que se pueda
conceder desde la app.

Para prenderla hace falta una vez por equipo, por USB:

```
adb shell settings put global enable_freeform_support 1
adb shell settings put global force_resizable_activities 1
adb reboot
```

Después de reiniciar, el panel de Accesos agrega "ventana flotante" al detalle de cada acceso.
Si el equipo no la soporta, dice "pantalla completa" y muestra el comando en la misma pantalla,
así no hay que adivinar.

### La barra de la ventana

La barra con la X la dibuja el sistema, no la app: depende de cada ROM. En MIUI (Redmi) no
aparece, así que la ventana se cierra desde Recientes. En un Android con ventanas libres de
fábrica (por ejemplo el Daewoo Neon con la opción de desarrollador prendida) sale la barra
completa. Si no hay barra, la app no puede dibujarla: es la ventana de otra app.

Para comprobar qué pasó de verdad, con el teléfono conectado y la ventana abierta:

```
adb shell dumpsys window windows | grep -iE "whatsapp|windowingMode|frame="
```

Si dice `mWindowingMode=freeform` y el `frame` mide más o menos el 72% del ancho de la pantalla,
la ventana flotante abrió con el tamaño que fija la app.

### Paquete

Se prueban dos: `com.whatsapp.w4b` (WhatsApp Business, el de la tienda) y `com.whatsapp`. Si están
los dos instalados gana Business; si solo está el común, ese. El paquete que resuelve se agrega a
la lista permitida de la tarea bloqueada.
