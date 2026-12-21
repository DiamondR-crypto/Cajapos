# Prompt: app Android Cajapos con Firebase solo para el inicio de sesión y todo lo demás en Supabase

Trabaja en el repositorio `https://github.com/DiamondR-crypto/Cajapos` (Kotlin, Compose, Room, Firestore, supabase-kt 3.1.4). Antes de escribir código, lee estos archivos completos:

- `app/src/main/java/com/example/data/repository/FirestoreSyncRepository.kt` (2604 líneas, hoy es la base de datos real)
- `app/src/main/java/com/example/data/repository/CloudSyncRepository.kt` (1337 líneas, intento previo de Supabase, a medio hacer)
- `app/src/main/java/com/example/utils/SecureEncryptedBackupManager.kt` (respaldo cifrado y restauración)
- `app/src/main/java/com/example/ui/PosViewModel.kt` (5425 líneas, aquí se llama todo)
- `app/src/main/java/com/example/data/local/` (entidades Room, versión 31)

## Regla de oro

Ningún bloque puede dejar la app sin poder vender. Room sigue siendo la base local y la app tiene que funcionar con el teléfono sin señal. Supabase es el destino de la sincronización. Si Supabase no responde, se vende igual y se encola. Si un bloque no puede cumplir esto, se parte en dos.

Nada de este trabajo borra datos. El respaldo viejo de Firestore se queda donde está hasta que pase la ventana de prueba del Bloque 7.

## Lo que ya existe en Supabase y no hay que inventar

Proyecto: `https://rpldrdopicbyunuulgnh.supabase.co`. La URL y la publishable key van en `.env` como `SUPABASE_URL` y `SUPABASE_KEY` (`app/build.gradle.kts:30-40`). Ojo: `.env` está en `.gitignore`, y el workflow `.github/workflows/Build-apk.yml` no lo crea, así que un APK compilado en CI sale con los valores de `.env.example` y `isConfigured()` devuelve false (`CloudSyncRepository.kt:57`). Ese detalle se arregla en el Bloque 1.

Tablas que ya existen y quién las usa:

- `user_licenses`: la escribe el panel `masterlicenses.smart286.store`. Columnas en camelCase (`googleAccount`, `licenseKey`, `status`, `expirationDateIso`, `expiryTimestamp`, `assistantMode`, y las del archivo `supabase/migrations/20261220_add_assistant_license_fields.sql`), más `created_at`.
- `negocios`, `productos`, `pedidos`: son de la tienda web pública, en snake_case. No son del POS y no se tocan. Ojo con la trampa: `products` no es `productos`.
- `products`, `sales`, `sale_items`, `company_backups`, `devices`, `users`, `app_users`, `purchase_invoices`: las creó el código actual de `CloudSyncRepository`. Están vacías, menos `company_backups`, que tiene el respaldo JSON de la cuenta real y se queda como respaldo histórico. Se cierran al público en el Bloque 2.

Convención para todo lo nuevo: columnas en camelCase entre comillas, igual que `user_licenses`, para que el modelo Kotlin se mapee sin traducción.

---

## Bloque 0. Red de seguridad antes de tocar código

Archivo y línea de hoy: no aplica, es preparación.

1. En el equipo maestro, Ajustes, exportar el respaldo cifrado y guardar el archivo fuera del teléfono.
2. Crear la etiqueta `pre-supabase` en `main`.
3. Anotar los conteos actuales que la app muestra en el panel (productos, ventas, clientes, gastos). Van a ser el número contra el que se compara la migración.

Criterio de aceptación: el archivo de respaldo abre en la app en un teléfono de prueba, la etiqueta existe en el remoto, y los conteos quedaron escritos en el PR.

---

## Bloque 1. Sesión de Supabase con el token de Google que la app ya obtiene

Decisión tomada, no la dejes abierta: se mantiene Firebase Auth solo como identidad y el `idToken` de Google se cambia por una sesión de Supabase. Motivo en dos líneas: el panel ya entra a Supabase con Google usando el mismo client web que la app pide (`default_web_client_id`, `GoogleSignInHelper.kt:31`), así que no hay que configurar ningún proveedor nuevo, y las políticas RLS quedan con el correo de Google como llave, que es el mismo `googleAccount` que ya usa el panel.

Archivos y líneas de hoy:

- `app/src/main/java/com/example/utils/GoogleSignInHelper.kt:38` ya devuelve `GoogleSession(email, idToken)`.
- `app/src/main/java/com/example/data/repository/CloudSyncRepository.kt:173` ya hace el intercambio con `signInWith(IDToken) { provider = Google }`.
- `app/src/main/java/com/example/ui/PosViewModel.kt:299` lo llama y no espera el resultado.

Qué hacer:

1. En `PosViewModel.signInWithGoogle`, esperar el resultado de `signInWithSupabaseGoogle`. Si devuelve error, dejar la app en modo local y reintentar al abrir. Nunca bloquear el login por esto.
2. Exponer en `PosViewModel` el correo de la sesión de Supabase y el `auth.uid()` para que los repositorios no vuelvan a adivinar el dueño con `getEffectiveUserId()` (`CloudSyncRepository.kt:197`).
3. Guardar en preferencias `ownerEmail` (correo de Google, en minúsculas) y `ownerUid` (uid de Firebase, `FirebaseAuth.getInstance().currentUser.uid`). Todo lo que se escriba en Supabase lleva los dos.
4. Asegurar que el APK que se instala lleva la key real: añadir `SUPABASE_URL` y `SUPABASE_KEY` al build de CI (secretos) o al `.env` del equipo, y dejar una comprobación al arrancar que muestre en el log si `isConfigured()` es false.

Valor por defecto: si el intercambio de token falla, la app entra en modo local y reintenta al abrir. No se pide otra vez el login de Google.

Criterio de aceptación:

- Tras el login, `supabase.auth.currentSessionOrNull()` no es null y `auth.jwt() ->> 'email'` es el correo de Google.
- Cerrar y abrir la app conserva la sesión sin volver a pedir cuenta.
- En modo avión, el login de Google funciona (Firebase es local) y el POS vende y cobra normal.
- En el log de un APK compilado por CI aparece `isConfigured() = true`.

---

## Bloque 2. Tablas nuevas y RLS

Archivo y línea de hoy: `supabase/migrations/` (hoy solo tiene una migración de licencias). Crea `supabase/migrations/20261221_pos_supabase.sql` con esto.

Todas las tablas del POS llevan `ownerEmail` (texto, minúsculas), `ownerUid` (texto) y `id` de texto generado por la app, nunca el id autoincremental de Room.

```sql
-- Perfil de empresa: una fila por cuenta
create table public."pos_company_profiles" (
  "ownerEmail" text primary key,
  "ownerUid" text not null,
  "storeName" text not null default '',
  "storeRif" text not null default '',
  "storePhone" text not null default '',
  "storeAddress" text not null default '',
  "bcvRate" numeric(14,4) not null default 1,
  "minProfitMarginEnabled" boolean not null default false,
  "minProfitMarginPercent" numeric(6,3) not null default 0,
  "cashRegisterCommissionEnabled" boolean not null default false,
  "commissionEnabledRegisters" text not null default '',
  "isCompanyRegistered" boolean not null default false,
  "companyRegisteredAt" bigint not null default 0,
  "fiscalNextNumber" integer not null default 0,
  "updatedAt" timestamptz not null default now()
);

create table public."pos_products" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "code" text not null default '',
  "name" text not null,
  "category" text not null default 'General',
  "priceUsd" numeric(14,4) not null default 0,
  "costPriceUsd" numeric(14,4) not null default 0,
  "stock" numeric(14,4) not null default 0,
  "invoiceNumber" text not null default '',
  "isTaxExempt" boolean not null default false,
  "hasCommission" boolean not null default false,
  "commissionPercentage" numeric(6,3) not null default 0,
  "commissionAmountUsd" numeric(14,4) not null default 0,
  "isRecipe" boolean not null default false,
  "isCombo" boolean not null default false,
  "comboItemsJson" text not null default '',
  "allowDecimalQuantity" boolean not null default false,
  "isPriceModifiable" boolean not null default false,
  "wholesalePriceUsd" numeric(14,4) not null default 0,
  "aisleNumber" text not null default '',
  "aisleQuantity" numeric(14,4) not null default 0,
  "depotQuantity" numeric(14,4) not null default 0,
  "counterQuantity" numeric(14,4) not null default 0,
  "minStockAlertQuantity" numeric(14,4) not null default 5,
  "isLowStockAlertEnabled" boolean not null default true,
  "createdAt" timestamptz not null default now(),
  "updatedAt" timestamptz not null default now()
);
create index "pos_products_owner" on public."pos_products" ("ownerEmail");

create table public."pos_customers" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "name" text not null,
  "documentId" text not null default '',
  "address" text not null default '',
  "phone" text not null default '',
  "email" text not null default '',
  "clientType" text not null default 'PERSONA_NATURAL',
  "isWithholdingAgent" boolean not null default false,
  "ivaRetentionPercentage" numeric(6,3) not null default 75,
  "islrRetentionPercentage" numeric(6,3) not null default 2,
  "createdAt" timestamptz not null default now(),
  "updatedAt" timestamptz not null default now()
);
create index "pos_customers_owner" on public."pos_customers" ("ownerEmail");

create table public."pos_suppliers" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "name" text not null,
  "documentId" text not null default '',
  "phone" text not null default '',
  "address" text not null default '',
  "updatedAt" timestamptz not null default now()
);

create table public."pos_sales" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "customerName" text not null default '',
  "customerDocument" text not null default '',
  "timestamp" bigint not null,
  "rateBcv" numeric(14,4) not null default 1,
  "totalUsd" numeric(14,4) not null default 0,
  "totalBs" numeric(14,4) not null default 0,
  "paymentCashUsd" numeric(14,4) not null default 0,
  "paymentMobileBs" numeric(14,4) not null default 0,
  "paymentCardBs" numeric(14,4) not null default 0,
  "paymentCreditUsd" numeric(14,4) not null default 0,
  "paymentCasheaUsd" numeric(14,4) not null default 0,
  "isCreditPaid" boolean not null default false,
  "creditPaidAmountUsd" numeric(14,4) not null default 0,
  "creditDueDate" bigint not null default 0,
  "creditNotes" text not null default '',
  "igtfUsd" numeric(14,4) not null default 0,
  "igtfBs" numeric(14,4) not null default 0,
  "baseTaxableUsd" numeric(14,4) not null default 0,
  "baseExemptUsd" numeric(14,4) not null default 0,
  "ivaUsd" numeric(14,4) not null default 0,
  "discountUsd" numeric(14,4) not null default 0,
  "cashierName" text not null default '',
  "cashRegisterNumber" text not null default '',
  "totalCommissionUsd" numeric(14,4) not null default 0,
  "retencionIvaUsd" numeric(14,4) not null default 0,
  "retencionIvaPercentage" numeric(6,3) not null default 0,
  "retencionIslrUsd" numeric(14,4) not null default 0,
  "retencionIslrPercentage" numeric(6,3) not null default 0,
  "withholdingVoucherNumber" text not null default '',
  "withholdingStatus" text not null default 'SIN_RETENCION',
  "customerEmail" text not null default '',
  "fiscalStatus" text not null default 'NO_APLICA',
  "fiscalDocNumber" text not null default '',
  "createdByDevice" text not null default '',
  "createdAt" timestamptz not null default now(),
  "updatedAt" timestamptz not null default now()
);
create index "pos_sales_owner_ts" on public."pos_sales" ("ownerEmail", "timestamp" desc);

create table public."pos_sale_items" (
  "id" text primary key,
  "ownerEmail" text not null,
  "saleId" text not null references public."pos_sales"("id") on delete cascade,
  "productId" text not null default '',
  "productName" text not null default '',
  "quantity" numeric(14,4) not null default 0,
  "priceUsd" numeric(14,4) not null default 0,
  "isTaxExempt" boolean not null default false,
  "commissionUsd" numeric(14,4) not null default 0
);
create index "pos_sale_items_sale" on public."pos_sale_items" ("saleId");

create table public."pos_purchase_invoices" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "supplierId" text not null default '',
  "invoiceNumber" text not null default '',
  "timestamp" bigint not null,
  "totalAmount" numeric(14,4) not null default 0,
  "description" text not null default '',
  "isPaid" boolean not null default false,
  "paidTimestamp" bigint not null default 0,
  "dueDate" bigint not null default 0,
  "paymentNotes" text not null default '',
  "subtotalUsd" numeric(14,4) not null default 0,
  "taxAmountUsd" numeric(14,4) not null default 0,
  "retencionIvaUsd" numeric(14,4) not null default 0,
  "retencionIvaPercentage" numeric(6,3) not null default 0,
  "retencionIslrUsd" numeric(14,4) not null default 0,
  "retencionIslrPercentage" numeric(6,3) not null default 0,
  "withholdingVoucherNumber" text not null default '',
  "withholdingStatus" text not null default 'NO_APLICA',
  "updatedAt" timestamptz not null default now()
);

create table public."pos_delivery_notes" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "noteNumber" text not null default '',
  "customerName" text not null default '',
  "customerDocument" text not null default '',
  "recipientName" text not null default '',
  "reasonOrObservation" text not null default '',
  "timestamp" bigint not null,
  "totalEstimatedUsd" numeric(14,4) not null default 0,
  "totalEstimatedBs" numeric(14,4) not null default 0,
  "rateBcv" numeric(14,4) not null default 1,
  "status" text not null default 'ENTREGADO',
  "cashierName" text not null default '',
  "cashRegisterNumber" text not null default '',
  "displayCurrency" text not null default 'USD',
  "updatedAt" timestamptz not null default now()
);

create table public."pos_delivery_note_items" (
  "id" text primary key,
  "ownerEmail" text not null,
  "deliveryNoteId" text not null references public."pos_delivery_notes"("id") on delete cascade,
  "productId" text not null default '',
  "productName" text not null default '',
  "quantity" numeric(14,4) not null default 0,
  "priceUsd" numeric(14,4) not null default 0
);

create table public."pos_expenses" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "category" text not null default '',
  "invoiceNumber" text not null default '',
  "amountUsd" numeric(14,4) not null default 0,
  "amountBs" numeric(14,4) not null default 0,
  "bcvRateUsed" numeric(14,4) not null default 1,
  "paymentMethod" text not null default '',
  "description" text not null default '',
  "timestamp" bigint not null,
  "registeredBy" text not null default '',
  "updatedAt" timestamptz not null default now()
);

create table public."pos_quotes" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "quoteNumber" text not null default '',
  "customerName" text not null default '',
  "customerDocument" text not null default '',
  "customerPhone" text not null default '',
  "timestamp" bigint not null,
  "validityDays" integer not null default 7,
  "validUntil" bigint not null default 0,
  "rateBcv" numeric(14,4) not null default 1,
  "baseTaxableUsd" numeric(14,4) not null default 0,
  "baseExemptUsd" numeric(14,4) not null default 0,
  "ivaUsd" numeric(14,4) not null default 0,
  "discountUsd" numeric(14,4) not null default 0,
  "totalUsd" numeric(14,4) not null default 0,
  "totalBs" numeric(14,4) not null default 0,
  "notesOrConditions" text not null default '',
  "status" text not null default 'VIGENTE',
  "cashierName" text not null default '',
  "cashRegisterNumber" text not null default '',
  "updatedAt" timestamptz not null default now()
);

create table public."pos_quote_items" (
  "id" text primary key,
  "ownerEmail" text not null,
  "quoteId" text not null references public."pos_quotes"("id") on delete cascade,
  "productId" text not null default '',
  "productName" text not null default '',
  "quantity" numeric(14,4) not null default 1,
  "priceUsd" numeric(14,4) not null default 0,
  "isTaxExempt" boolean not null default false
);

create table public."pos_users" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "username" text not null,
  "pin" text not null default '',
  "role" text not null default 'CASHIER',
  "avatarUrl" text not null default '',
  "canEarnCommission" boolean not null default true,
  "allowedModules" text not null default '',
  "assistantLevel" text not null default 'NONE',
  "updatedAt" timestamptz not null default now()
);

create table public."pos_cashea_settlements" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "settlementDate" bigint not null,
  "grossAmountUsd" numeric(14,4) not null default 0,
  "commissionPercentage" numeric(6,3) not null default 0,
  "commissionAmountUsd" numeric(14,4) not null default 0,
  "netReceivedUsd" numeric(14,4) not null default 0,
  "rateBcv" numeric(14,4) not null default 1,
  "notes" text not null default '',
  "registeredBy" text not null default '',
  "createdAt" timestamptz not null default now()
);

create table public."pos_terminal_records" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "transactionDateTime" text not null default '',
  "transactionTimestamp" bigint not null,
  "receiptNumber" text not null default '',
  "referenceNumber" text not null default '',
  "approvalNumber" text not null default '',
  "maskedCardNumber" text not null default '',
  "operationType" text not null default 'COMPRA',
  "totalAmount" numeric(14,4) not null default 0,
  "currency" text not null default 'VES',
  "transactionStatus" text not null default 'APROBADA',
  "bankOrTerminal" text not null default '',
  "notes" text not null default '',
  "rawOcrText" text not null default '',
  "registeredBy" text not null default '',
  "createdAt" timestamptz not null default now()
);

create table public."pos_devices" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "deviceModel" text not null default '',
  "storeName" text not null default '',
  "registeredAt" timestamptz not null default now(),
  "lastActiveAt" timestamptz not null default now()
);

-- Respaldo cifrado: una fila por cuenta, sin copias cada 1,5 segundos
create table public."pos_backups" (
  "ownerEmail" text primary key,
  "ownerUid" text not null,
  "encryptedPayload" text not null default '',
  "formatVersion" integer not null default 2,
  "productsCount" integer not null default 0,
  "salesCount" integer not null default 0,
  "customersCount" integer not null default 0,
  "deviceId" text not null default '',
  "deviceModel" text not null default '',
  "exportedAtMs" bigint not null default 0,
  "updatedAt" timestamptz not null default now()
);

-- Registro de migraciones: impide que la carga corra dos veces
create table public."pos_migrations" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "deviceId" text not null default '',
  "source" text not null default 'firestore_backup',
  "sourceExportedAt" bigint not null default 0,
  "counts" jsonb not null default '{}'::jsonb,
  "appliedAt" timestamptz not null default now()
);
```

RLS, un patrón para todas, y `ownerEmail` en todas para no necesitar políticas con joins:

```sql
do $$
declare t text;
begin
  foreach t in array array[
    'pos_company_profiles','pos_products','pos_customers','pos_suppliers','pos_sales',
    'pos_sale_items','pos_purchase_invoices','pos_delivery_notes','pos_delivery_note_items',
    'pos_expenses','pos_quotes','pos_quote_items','pos_users','pos_cashea_settlements',
    'pos_terminal_records','pos_devices','pos_backups','pos_migrations'
  ]
  loop
    execute format('alter table public.%I enable row level security', t);
    execute format('revoke all on public.%I from anon', t);
    execute format($f$
      create policy "dueno_lee_y_escribe" on public.%I
        for all to authenticated
        using (lower("ownerEmail") = lower(auth.jwt() ->> 'email'))
        with check (lower("ownerEmail") = lower(auth.jwt() ->> 'email'))
    $f$, t);
  end loop;
end $$;
```

Dos funciones, y ninguna hace falta que sea `security definer` (con `security invoker` la RLS del que llama se aplica sola).

Regla del payload, importante: `jsonb_populate_record` rellena con NULL las columnas que no vengan en el JSON, no con el valor por defecto de la tabla. Por eso `p_sale` y `p_items` tienen que llevar todas las columnas del modelo Kotlin (serializa con `encodeDefaults = true`), y las dos de fecha se ponen en la función para que nunca lleguen nulas.

```sql
create or replace function public.pos_apply_sale(
  p_sale jsonb, p_items jsonb, p_deltas jsonb
) returns jsonb
language plpgsql
set search_path = public
as $$
declare
  v_owner text := lower(auth.jwt() ->> 'email');
begin
  if v_owner is null or v_owner = '' then
    raise exception 'sin sesión de Supabase';
  end if;

  if lower(p_sale ->> 'ownerEmail') <> v_owner then
    raise exception 'la venta no es de la cuenta de la sesión';
  end if;

  insert into public."pos_sales"
  select * from jsonb_populate_record(
    null::public."pos_sales",
    jsonb_build_object('createdAt', now(), 'updatedAt', now()) || p_sale
  )
  on conflict ("id") do nothing;

  if not found then
    return jsonb_build_object('applied', false);
  end if;

  insert into public."pos_sale_items"
  select * from jsonb_populate_recordset(null::public."pos_sale_items", p_items)
  on conflict ("id") do nothing;

  update public."pos_products" p
     set "stock" = greatest(0, p."stock" + d.delta), "updatedAt" = now()
    from (
      select (e ->> 'productId') as pid, sum((e ->> 'delta')::numeric) as delta
        from jsonb_array_elements(p_deltas) e
       group by 1
    ) d
   where p."id" = d.pid and lower(p."ownerEmail") = v_owner;

  return jsonb_build_object('applied', true);
end $$;

create or replace function public.pos_apply_stock_delta(
  p_product_id text, p_delta numeric
) returns numeric
language plpgsql
set search_path = public
as $$
declare
  v_stock numeric;
begin
  update public."pos_products"
     set "stock" = greatest(0, "stock" + p_delta), "updatedAt" = now()
   where "id" = p_product_id
     and lower("ownerEmail") = lower(auth.jwt() ->> 'email')
  returning "stock" into v_stock;
  return v_stock;
end $$;

revoke all on function public.pos_apply_sale(jsonb, jsonb, jsonb) from anon;
revoke all on function public.pos_apply_stock_delta(text, numeric) from anon;
```

Cierre del acceso público a lo viejo. Esto va en la misma migración y es urgente: hoy la publishable key que viaja dentro del APK y en `masterlicenses.smart286.store/config.js` puede leer y escribir `user_licenses` y `company_backups` sin sesión (comprobado: `PATCH` con filtro inexistente devuelve 204). Nadie debería poder regalarse una licencia ni leer el negocio de otro.

```sql
alter table public."user_licenses" enable row level security;

create policy "dueno_lee_su_licencia" on public."user_licenses"
  for select to authenticated
  using (lower("googleAccount") = lower(auth.jwt() ->> 'email'));

create policy "maestra_todo" on public."user_licenses"
  for all to authenticated
  using (lower(auth.jwt() ->> 'email') = 'leornardcano@gmail.com')
  with check (lower(auth.jwt() ->> 'email') = 'leornardcano@gmail.com');

revoke all on public."user_licenses" from anon;

-- Las tablas del intento anterior quedan cerradas y de solo lectura para el dueño
do $$
declare t text;
begin
  foreach t in array array['company_backups','devices','products','sales','sale_items','users','app_users','purchase_invoices']
  loop
    execute format('alter table public.%I enable row level security', t);
    execute format('revoke all on public.%I from anon', t);
  end loop;
end $$;
```

No toques `negocios`, `productos` ni `pedidos`: son la tienda pública y sus visitantes entran sin sesión.

Valor por defecto: si el panel de licencias deja de poder escribir después de activar RLS, no lo arregles dándole permisos a `anon`. El panel ya entra con Supabase Auth (`client.auth.signInWithOAuth`, `config.js` sin claves privadas), así que la política de la cuenta maestra es la que lo mantiene funcionando.

Criterio de aceptación:

- Con la publishable key y sin sesión, `GET` y `PATCH` a `pos_products`, `user_licenses` y `company_backups` devuelven 401 o 403.
- Con sesión de la cuenta A, `select * from pos_sales` no devuelve filas de la cuenta B.
- El panel `masterlicenses.smart286.store` sigue listando, creando y editando licencias con la cuenta maestra, y su `licencias_resumen` sigue devolviendo números.
- `pos_apply_sale` llamado dos veces con el mismo `p_sale->>'id'` devuelve `applied: false` la segunda y no mueve el stock.

---

## Bloque 3. Migración de los datos que ya tienen los clientes

Archivo y línea de hoy: la restauración vive en `SecureEncryptedBackupManager.importAndProcessEncryptedBytes` (`SecureEncryptedBackupManager.kt:279`) y en `CloudSyncRepository.checkAndRestoreRemoteAccountBackup` (`CloudSyncRepository.kt:1066`).

No reescribas el cifrado. Usa `SecureEncryptedBackupManager` para descifrar y obtener el `EncryptedPosBackupPackage`, y de ahí sube a Supabase.

Fuentes, en este orden:

1. La base Room del equipo (es la autoridad, tiene lo último que se vendió).
2. El respaldo cifrado de Firestore `users/{uid}/encrypted_backups/latest` (`FirestoreSyncRepository.kt:1797`), para el equipo que se instala nuevo y no trae datos.

Ids deterministas, los mismos que ya usa `FirestoreMappers.kt:24-75`, para que la migración y la sincronización en vivo coincidan y nada se duplique:

| Tabla | id |
|---|---|
| `pos_products` | `p:` + código normalizado; si no hay código, `p:name:` + nombre en minúsculas |
| `pos_customers` | `c:` + documento en mayúsculas; si no hay, `c:name:` + nombre |
| `pos_suppliers` | `sup:` + documento; si no hay, `sup:name:` + nombre |
| `pos_sales` | `s:<timestampMs>:<totalUsd en centavos>` |
| `pos_sale_items` | `si:<id de venta>:<índice>` |
| `pos_purchase_invoices` | `pi:<numeroFactura>:<timestamp>` |
| `pos_delivery_notes` | `dn:<noteNumber>:<timestamp>` y sus ítems `dni:<id>:<índice>` |
| `pos_quotes` | `q:<quoteNumber>:<timestamp>` y sus ítems `qi:<id>:<índice>` |
| `pos_expenses` | `e:<timestamp>:<centavos>` |
| `pos_users` | `u:<username en minúsculas>` |
| `pos_cashea_settlements` | `cs:<settlementDate>:<centavos>` |
| `pos_terminal_records` | `ptr:<transactionTimestamp>:<receiptNumber>` |

Reglas de la carga:

1. Todo se inserta con `on conflict ("id") do nothing`. La migración nunca sobrescribe lo que ya está en el servidor.
2. El stock se copia tal cual está en Room y no se recalcula ni se ajusta por ventas históricas. Las ventas se insertan sin tocar `pos_products."stock"`.
3. `comboItemsJson` guarda hoy ids de Room (`ComboComponent.productId` es el id autoincremental, `Product.kt:16`). Hay que reescribirlo a los ids de texto de `pos_products` antes de subir, o los combos dejan de expandirse en otro equipo.
4. Los `productId` de `pos_sale_items`, `pos_quote_items` y `pos_delivery_note_items` también pasan de id de Room a id de texto.
5. Al final, escribir la fila de `pos_migrations` con `id = 'firestore_backup:<deviceId>:<exportedAtMs>'` y los conteos. Si esa fila existe, la carga no se repite para esa foto.
6. Si cualquier paso falla, no se escribe la fila de `pos_migrations`, la app sigue en modo local y no se borra nada.

Criterio de aceptación:

- En un equipo con datos, después de la carga: productos, ventas, clientes, gastos y compras en Supabase coinciden con los conteos del Bloque 0.
- Correr la carga una segunda vez deja 0 filas nuevas y los mismos conteos.
- El stock de cada producto antes y después de la carga es idéntico.
- Un combo creado en el equipo A se expande a sus componentes en el equipo B.
- La suma de `totalUsd` de `pos_sales` es igual a la que muestra el resumen de la app.

---

## Bloque 4. Escrituras por evento, sin respaldo completo en bucle

Archivo y línea de hoy, todo esto se reemplaza:

- `CloudSyncRepository.kt:752` `pushProduct` (sube el producto entero con stock absoluto y con el id de Room).
- `CloudSyncRepository.kt:767` `pushSale`.
- `CloudSyncRepository.kt:380` `syncInstantBackend` (sube el negocio completo a un JSON cada vez que algo cambia).
- `FirestoreSyncRepository.kt:209` `scheduleEncryptedBackupSync` y el bucle de 20 minutos en `FirestoreSyncRepository.kt:160-180`, que además se dispara cada 1,5 segundos.

Qué hacer:

1. Venta: una llamada a `pos_apply_sale` con la cabecera, los ítems y los deltas ya expandidos (misma regla que `FirestoreMappers.expandStockDeltas`, `FirestoreMappers.kt:81`: recetas no descuentan, combos se expanden a sus componentes). Un solo viaje, atómico, idempotente.
2. Producto: `upsert` de los datos del producto sin tocar `stock`, y si hubo cambio de existencias, `pos_apply_stock_delta` con el delta. Nunca el stock absoluto.
3. Clientes, proveedores, gastos, compras, notas de entrega, presupuestos, usuarios de caja, cashea y registros de punto: un `upsert` por documento, con su id determinista.
4. Cola de salida: tabla Room nueva `pending_writes` (id, tabla, operación, payload jsonb, intentos, creado). Toda escritura pasa por la cola. Si no hay red, queda ahí y se reintenta con backoff. Se borra solo cuando Supabase confirma.
5. El respaldo cifrado completo deja de subirse en cada cambio: pasa a una vez al día y a mano desde Ajustes, a `pos_backups`.

Criterio de aceptación:

- Una venta de 3 líneas produce 1 fila en `pos_sales`, 3 en `pos_sale_items` y un solo movimiento de stock.
- Vender en modo avión, cerrar la app y abrirla con red sube la venta una sola vez.
- Dos equipos venden el mismo producto a la vez y el stock final es el inicial menos las dos ventas, sin importar el orden.
- 24 horas de uso normal: no hay escrituras repetidas del negocio completo. Se comprueba contando filas tocadas en el log de Supabase.

---

## Bloque 5. Lecturas y varios equipos

Archivo y línea de hoy: `CloudSyncRepository.kt:667` `startSync` y `CloudSyncRepository.kt:876` `pullLiveStreamingUpdates` (consulta tablas enteras cada 5 segundos).

Qué hacer:

1. Una sola suscripción por tabla, filtrada por `ownerEmail`, con `Realtime` (ya está instalado: `supabase-realtime` en `build.gradle.kts`).
2. El servidor nunca sobrescribe el stock local. Esa regla ya existe (`CloudSyncRepository.kt:581`, `stock = existing?.stock ?: remote.stock`) y se mantiene: el stock que manda es el del equipo que vendió.
3. Un solo camino de restauración. Hoy hay tres (`PosViewModel.kt:309`, `:1715`, `:1978`). Se queda uno, el del Bloque 3, y los otros se borran.
4. Un `pull` completo solo al abrir la app y al recuperar la conexión, no cada 5 segundos.

Criterio de aceptación:

- Una venta en el equipo A aparece en el equipo B en menos de 5 segundos sin recargar.
- El stock del equipo B no salta hacia atrás después de sincronizar.
- Con dos equipos conectados, la base no recibe más de una consulta por minuto y por equipo fuera de los eventos.

---

## Bloque 6. Licencias en un solo sitio

Archivo y línea de hoy:

- Firestore: `FirestoreSyncRepository.kt:2205` `verifyCurrentAccountLicenseNow`, `:1031` listener de `account_licenses`, `:2075` `checkIsLicenseAdmin`, `:2363` `adminUpsertAccountLicenseByEmail`, `:2537` `adminSetAccountLicenseActive`.
- Supabase: `CloudSyncRepository.kt:1034` `checkRemoteAccountLicense`, `UserLicenseRecord.kt:6`, activación en `PosViewModel.kt:1166` y `:1276`.

Hoy la app valida contra `account_licenses` (Firestore) al arrancar y contra `user_licenses` (Supabase) al activar. Son dos registros distintos y ya se desincronizan.

Qué hacer:

1. `user_licenses` es la única fuente. El panel es el único que escribe.
2. Quitar la lectura de `account_licenses` y todo el bloque de administración de licencias que vive en la app (el panel ya lo hace).
3. Dejar una sola función de verificación, que corre al abrir y al activar, con la sesión de Supabase.
4. Si la verificación falla por red, se mantiene el último estado conocido y la app sigue vendiendo. Pasados 30 días sin poder verificar, se muestra un aviso visible en Ajustes, no se bloquea el cobro.
5. Borrar `registerOrSyncAccountLicense` (`CloudSyncRepository.kt:1011`): hoy no lo llama nadie y escribe un registro paralelo.

Valor por defecto: sin red no se vence una licencia. Un POS que deja de cobrar por un corte de internet le cuesta dinero al cliente.

Criterio de aceptación:

- Activar con un código creado en el panel funciona en un equipo nuevo.
- Cambiar el plan o la expiración en el panel se refleja al abrir la app.
- Con el teléfono en modo avión, la app sigue vendiendo con el último estado de licencia.
- No queda ninguna consulta a `account_licenses` en el código.

---

## Bloque 7. Apagar Firestore como base de datos, sin borrar nada

Archivo y línea de hoy: `FirestoreSyncRepository.kt:138` `startSync`, `:1268` `recordSaleAtomically`, `:1161` `syncProductDeltaOrUpsert`, y sus llamadas en `PosViewModel.kt:2852-2868`, `:2093-2152`, `:2189-2406`.

Qué hacer:

1. Una bandera `SUPABASE_ONLY` en preferencias, encendida por defecto en el APK nuevo y apagable para volver atrás una semana.
2. Con la bandera encendida, la app no escribe en Firestore. Solo usa Firebase para el login.
3. No se borra nada de Firestore: `encrypted_backups/latest` y `account_licenses` se quedan como están hasta que pasen dos semanas sin incidentes.
4. Al final, y solo entonces, quitar del build `FirestoreSyncRepository` y las dependencias que queden sin uso. No antes: es la vuelta atrás.

Criterio de aceptación:

- 24 horas de uso normal con la bandera encendida: cero escrituras a Firestore, comprobado en la consola de Firebase.
- Apagar la bandera devuelve el comportamiento anterior sin perder lo que se vendió en Supabase.
- El respaldo viejo de Firestore sigue descargándose y abriéndose.

---

## Errores que ya existen y que el código nuevo no puede heredar

| Error | Dónde está hoy | Cómo lo cierra este trabajo | Prueba |
|---|---|---|---|
| La restauración vuelve a insertar clientes y gastos en cada arranque | `CloudSyncRepository.kt:1164` (clientes) y `:1175` (gastos), llamada desde `PosViewModel.kt:309`, `:1715` y `:1978`. La deduplicación es débil: clientes por documento o nombre, gastos por timestamp más monto más descripción | Bloque 3: un solo camino, id determinista, `on conflict do nothing`, y la fila de `pos_migrations` que impide repetir | Abrir la app 5 veces y contar: clientes y gastos iguales |
| Las ventas históricas vuelven a descontar stock al restaurar | `AppRepository.kt:132` `processSaleAndGetId` descuenta; `:159` `insertImportedSale` no. Cualquier restauración que pase por el primero descuenta de nuevo. Además `SecureEncryptedBackupManager.kt:365` suma existencias (`existing.stock + p.stock`) cuando restaura en modo agregar | Bloque 3: restaurar nunca escribe stock. Bloque 4: el stock solo cambia por `pos_apply_sale` o por un ajuste explícito | Restaurar dos veces seguidas y comparar stock antes y después |
| `pushProduct` manda stock absoluto en vez de delta | `CloudSyncRepository.kt:752-759` | Bloque 4: `upsert` sin stock y delta aparte con `pos_apply_stock_delta` | Dos equipos venden a la vez y el stock coincide |
| `products` usa la clave local de Room | `Product.kt:20` (`id` autoGenerate) y `SupabaseSyncModels.kt:9`, que viajan a la nube como id | Bloque 2 y 3: id de texto determinista por código o nombre, y una tabla de correspondencia local en Room | El producto 7 del equipo A y el producto 7 del equipo B no son el mismo registro |

Los tests que ya cubren parte de esto (`app/src/test/java/com/example/SevenFixesVerificationTest.kt:86` y `:108`) se mantienen y se amplían con un caso por fila de esta tabla.

## Pruebas de regresión que hay que dejar escritas

1. `migration_is_idempotent`: cargar dos veces el mismo paquete y verificar conteos y stock.
2. `restore_does_not_touch_stock`: restaurar sobre una base con ventas y comparar existencias.
3. `sale_rpc_is_idempotent`: `pos_apply_sale` dos veces con el mismo id.
4. `stock_delta_converges`: dos ventas simultáneas sobre el mismo producto.
5. `license_single_source`: ninguna referencia a `account_licenses`.
6. `offline_sale_queues`: vender sin red, sincronizar, y una sola fila.

## Cómo se compila y se verifica

```
./gradlew assembleDebug testDebugUnitTest
```

El APK de CI necesita `SUPABASE_URL` y `SUPABASE_KEY` como secretos del repositorio, o el build sale con los valores de ejemplo y Supabase queda apagado.

## Lo que no se hace en este trabajo

- No se toca `negocios`, `productos` ni `pedidos`, que son la tienda web pública.
- No se cambia de plan en Firebase ni se activa facturación.
- No se borra nada de Firestore ni del teléfono.
- No se migra la tienda web al catálogo del POS. Si algún día hace falta, `productos.origen_id` ya existe y apuntaría a `pos_products.id`.
- Las ventas en espera (`held_sales`) siguen siendo locales: son carritos, no historia.
