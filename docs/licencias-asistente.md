# Contrato de Licencias del Asistente IA (Oli)

Este documento define los **7 campos** del contrato compartido entre **Firebase Firestore** (`account_licenses`) y **Supabase PostgREST** (`user_licenses`). Cualquier panel externo o generador de licencias debe escribir exactamente estos nombres, tipos y valores en camelCase.

## Campos

| Campo | Tipo | Valores permitidos | Default (nuevas licencias) | Descripción |
|---|---|---|---|---|
| `assistantMode` | texto | `OFF`, `LOCAL`, `TEXT`, `LIVE` | `OFF` | Nivel máximo del asistente para la cuenta. |
| `assistantWebSearch` | booleano | `true`, `false` | `false` | Habilita búsqueda web (Google Search) en `TEXT` y `LIVE`. |
| `assistantDailyTurns` | entero | `0..1000000` (`0` = ilimitado) | `0` | Turnos diarios máximos de texto (incluye búsquedas web y dictado por nube). |
| `assistantDailyLiveMinutes` | entero | `0..100000` (`0` = ilimitado) | `0` | Minutos diarios máximos en modo Live (voz bidireccional). |
| `assistantTurnsPerMinute` | entero | `0..1000` (`0` = ilimitado) | `6` | Límite de consultas en ventana móvil de 60 segundos. |
| `assistantRoles` | texto CSV | Subconjunto de `ADMIN,SUPERVISOR,CASHIER` | `ADMIN,SUPERVISOR` | Roles autorizados a abrir el asistente. `ADMIN` y cuenta maestra siempre conservan acceso. |
| `assistantWhenExhausted` | texto | `LOCAL`, `BLOCK` | `LOCAL` | Comportamiento al agotar la cuota diaria: pasar al motor local o bloquear el envío. |

## Compatibilidad con licencias anteriores

Si `assistantMode` viene `null` o vacío en un documento existente:
- Con `active == true` (o `status == "ACTIVE"` en Supabase), se interpreta como **`LIVE`**.
- En cualquier otro caso, se interpreta como **`OFF`**.

Los demás campos ausentes toman los defaults de la tabla.

## Dónde se escribe cada campo

### Firebase Firestore (`account_licenses/{licenseId}`)
- Modelo: `app/src/main/java/com/example/data/remote/FirestoreModels.kt` (`FsAccountLicense`)
- Reglas de seguridad: `firestore.rules` (`isValidAccountLicense` y `match /account_licenses/{licenseId}`)
- Blueprint: `firebase-blueprint.json` (`FsAccountLicense`)
- Escritura desde el panel admin: `FirestoreSyncRepository.adminUpsertAccountLicenseByEmail(...)` y `adminApplyAssistantToAllActiveLicenses(...)`
- UI del generador: `app/src/main/java/com/example/ui/components/LicenseDialog.kt` (`FirebaseLicenseAdminCard`)

### Supabase PostgREST (`public.user_licenses`)
- Migración SQL: `supabase/migrations/20261220_add_assistant_license_fields.sql`
- Modelo: `app/src/main/java/com/example/data/local/UserLicenseRecord.kt`
- Sincronización: `CloudSyncRepository.registerOrSyncAccountLicense(...)`

### Espejo local y contadores (`PreferencesManager`)
- Campos espejo: `assistantMode`, `assistantWebSearch`, `assistantDailyTurns`, `assistantDailyLiveMinutes`, `assistantTurnsPerMinute`, `assistantRoles`, `assistantWhenExhausted`
- Contadores diarios/ventana: `assistantUsageDayKey` (`yyyy-MM-dd`), `assistantTurnsToday`, `assistantLiveSecondsToday`, `assistantMinuteWindowStartMs`, `assistantTurnsInWindow`
- Gate único: `app/src/main/java/com/example/assistant/AssistantAccess.kt` (`AssistantGate`, `AssistantUsageTracker`)
- Resolución por usuario: el nivel efectivo es el menor entre el de la licencia y `User.assistantLevel` (`NONE`, `LOCAL`, `TEXT`, `LIVE`).
