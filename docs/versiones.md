# Versiones de NOMA Suite

## Esquema

- `versionName` es `MAJOR.MINOR.PATCH`, sin letras ni sufijos.
- `versionCode` es un entero que se calcula siempre igual:
  `MAJOR * 10000 + MINOR * 100 + PATCH`.

| versionName | versionCode |
| --- | --- |
| 2.0.0 | 20000 |
| 2.0.1 | 20001 |
| 2.1.0 | 20100 |
| 3.0.0 | 30000 |

Así el `versionCode` sube solo, nunca hay dos publicaciones con el mismo número y se puede leer la
versión a ojo en la ficha de la tienda.

## Cuándo sube cada número

- **MAJOR**: cambio de marca o cambio que obliga a reconfigurar el equipo (por ejemplo, la marca
  nueva: 2.0.0).
- **MINOR**: función nueva que el cliente ve (kiosco, escaneo de facturas, documentos).
- **PATCH**: arreglos y correcciones sin función nueva.

## Historial

| Fecha | Versión | Qué cambió |
| --- | --- | --- |
| 2026-12-28 | 2.0.0 | Cambio de marca a NOMA Suite: nombre, ícono, arranque y textos. Mismo paquete `com.aistudio.cajapos.mqplvx`, así que no hay que reinstalar ni volver a registrar la licencia y nadie pierde datos. |

Antes de esta tabla la app venía con `1.0.1 BETA` y `versionCode 2`.

## Regla al publicar

Cada publicación importante sube el número según la tabla de arriba y queda anotada en el
historial. La app todavía no avisa cuando hay una versión nueva; cuando se agregue, va a comparar
su `versionCode` contra el de la última publicación.
