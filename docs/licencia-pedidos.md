# Contrato de Licencia del Módulo de Pedidos

Este documento define los **3 campos** del contrato compartido entre **Firebase Firestore** (`account_licenses`) y **Supabase PostgREST** (`user_licenses`). Cualquier panel externo o generador de licencias debe escribir exactamente estos nombres, tipos y valores en camelCase.

## Campos

| Campo | Tipo | Valores permitidos | Default | Descripción |
|---|---|---|---|---|
| `ordersEnabled` | booleano | `true`, `false` | `false` | Habilita el módulo de Pedidos, el botón "Generar pedido" en el ticket y la creación/inicio de sesión del rol `ORDERS`. |
| `ordersLabel` | texto | 1 a 40 caracteres | `Pedidos` | Nombre visible del módulo y del rol `ORDERS` en navegación, menú, encabezado y usuarios (ej. `Cocina`, `Depósito`, `Taller`). |
| `ordersRoles` | texto CSV | Subconjunto de `ADMIN,SUPERVISOR,CASHIER` | `ADMIN,SUPERVISOR,CASHIER` | Roles que pueden ver y operar el módulo desde caja/administración. `ADMIN` siempre conserva acceso cuando `ordersEnabled` es `true`. |

## Regla de compatibilidad

Si cualquiera de los campos viene ausente o `null` en un documento existente:
- `ordersEnabled` se resuelve como `false` (el módulo, el botón y el rol permanecen ocultos/bloqueados).
- `ordersLabel` se resuelve como `"Pedidos"`.
- `ordersRoles` se resuelve como `"ADMIN,SUPERVISOR,CASHIER"`.

## Dónde se escribe y refleja cada campo

### Firebase Firestore (`account_licenses/{licenseId}`)
- Modelo: `app/src/main/java/com/example/data/remote/FirestoreModels.kt` (`FsAccountLicense`)
- Reglas de seguridad: `firestore.rules` (`isValidAccountLicense` y `match /account_licenses/{licenseId}`)
- Blueprint: `firebase-blueprint.json` (`FsAccountLicense`)
- Escritura desde el panel admin: `FirestoreSyncRepository.adminUpsertAccountLicenseByEmail(...)` y `adminApplyAssistantToAllActiveLicenses(...)`
- UI del generador: `app/src/main/java/com/example/ui/components/LicenseDialog.kt` (`FirebaseLicenseAdminCard`)

### Supabase PostgREST (`public.user_licenses`)
- Migración SQL: `supabase/migrations/20261221_add_orders_license_fields.sql`
- Modelo: `app/src/main/java/com/example/data/local/UserLicenseRecord.kt`
- Sincronización: `CloudSyncRepository.registerOrSyncAccountLicense(...)`

### Espejo local (`PreferencesManager`)
- `ordersEnabled` (`Boolean`, default `false`)
- `ordersLabel` (`String`, default `"Pedidos"`)
- `ordersRoles` (`String`, default `"ADMIN,SUPERVISOR,CASHIER"`)
