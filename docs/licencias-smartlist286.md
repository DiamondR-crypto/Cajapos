# Contrato de Licencia del Módulo SmartList286

Este documento define los **3 campos** del contrato compartido entre **Firebase Firestore** (`account_licenses`) y **Supabase PostgREST** (`user_licenses`). Cualquier panel externo o generador de licencias debe escribir exactamente estos nombres, tipos y valores en camelCase.

## Campos

| Campo | Tipo | Valores permitidos | Default | Descripción |
|---|---|---|---|---|
| `catalogEnabled` | booleano o `null` | `true`, `false`, `null` | `false` (`null` se lee como apagado) | Habilita el módulo SmartList286 en menú, tarjetas de Inicio y ruta `smartlist`. |
| `catalogLabel` | texto o `null` | 1 a 40 caracteres | `SmartList286` | Nombre visible del módulo en menú, tarjetas de Inicio y encabezado (ej. `Catálogo`, `Tienda`, `Lista de precios`). |
| `catalogRoles` | texto CSV o `null` | Subconjunto de `ADMIN,SUPERVISOR,CASHIER` | `ADMIN,SUPERVISOR` | Roles que pueden acceder al módulo. `ADMIN` y la cuenta maestra siempre conservan acceso cuando `catalogEnabled` es `true`. |

## Regla de compatibilidad

Si cualquiera de los campos viene ausente o `null` en un documento existente:
- `catalogEnabled` se resuelve como `false` (el módulo permanece oculto y la ruta `smartlist` no abre).
- `catalogLabel` se resuelve como `"SmartList286"`.
- `catalogRoles` se resuelve como `"ADMIN,SUPERVISOR"`.

En `firestore.rules` los tres campos son **opcionales** (no están incluidos en `hasAll`), para no romper escritores existentes ni el panel web ya publicado.

## Dónde se escribe y refleja cada campo

### Firebase Firestore (`account_licenses/{licenseId}`)
- Modelo: `app/src/main/java/com/example/data/remote/FirestoreModels.kt` (`FsAccountLicense`)
- Reglas de seguridad: `firestore.rules` (`isValidAccountLicense` y `match /account_licenses/{licenseId}`)
- Blueprint: `firebase-blueprint.json` (`FsAccountLicense`)
- Escritura desde el panel admin: `FirestoreSyncRepository.adminUpsertAccountLicenseByEmail(...)` y `adminApplyAssistantToAllActiveLicenses(...)`
- UI del generador: `app/src/main/java/com/example/ui/components/LicenseDialog.kt` (`FirebaseLicenseAdminCard`)

### Índice del catálogo en Firestore (`users/{uid}/catalog/state`)
- Documento pequeño (`v`, `slug`, `negocioId`, `pub`, `createdAt`, `updatedAt`) con tope de 400 entradas en `pub`.
- Sin nombres, sin precios, sin URLs, sin base64 y sin stock.

### Supabase PostgREST (`public.user_licenses`)
- Migración SQL: `supabase/migrations/20261221_add_catalog_license_fields.sql`
- Modelo: `app/src/main/java/com/example/data/local/UserLicenseRecord.kt`
- Sincronización: `CloudSyncRepository.registerOrSyncAccountLicense(...)`

### Espejo local (`PreferencesManager`)
- `catalogEnabled` (`Boolean`, default `false`)
- `catalogLabel` (`String`, default `"SmartList286"`)
- `catalogRoles` (`String`, default `"ADMIN,SUPERVISOR"`)
