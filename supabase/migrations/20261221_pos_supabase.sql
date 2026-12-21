-- Migración Supabase POS Cajapos / SmartPOS286 (Bloque 2)
-- Todas las columnas en camelCase entre comillas para mapeo 1:1 con Kotlin.
-- NO modifica negocios, productos ni pedidos (tienda web pública).

-- Perfil de empresa: una fila por cuenta
create table if not exists public."pos_company_profiles" (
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

create table if not exists public."pos_products" (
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
create index if not exists "pos_products_owner" on public."pos_products" ("ownerEmail");

create table if not exists public."pos_customers" (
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
create index if not exists "pos_customers_owner" on public."pos_customers" ("ownerEmail");

create table if not exists public."pos_suppliers" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "name" text not null,
  "documentId" text not null default '',
  "phone" text not null default '',
  "address" text not null default '',
  "updatedAt" timestamptz not null default now()
);

create table if not exists public."pos_sales" (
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
create index if not exists "pos_sales_owner_ts" on public."pos_sales" ("ownerEmail", "timestamp" desc);

create table if not exists public."pos_sale_items" (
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
create index if not exists "pos_sale_items_sale" on public."pos_sale_items" ("saleId");

create table if not exists public."pos_purchase_invoices" (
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

create table if not exists public."pos_delivery_notes" (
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

create table if not exists public."pos_delivery_note_items" (
  "id" text primary key,
  "ownerEmail" text not null,
  "deliveryNoteId" text not null references public."pos_delivery_notes"("id") on delete cascade,
  "productId" text not null default '',
  "productName" text not null default '',
  "quantity" numeric(14,4) not null default 0,
  "priceUsd" numeric(14,4) not null default 0
);

create table if not exists public."pos_expenses" (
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

create table if not exists public."pos_quotes" (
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

create table if not exists public."pos_quote_items" (
  "id" text primary key,
  "ownerEmail" text not null,
  "quoteId" text not null references public."pos_quotes"("id") on delete cascade,
  "productId" text not null default '',
  "productName" text not null default '',
  "quantity" numeric(14,4) not null default 1,
  "priceUsd" numeric(14,4) not null default 0,
  "isTaxExempt" boolean not null default false
);

create table if not exists public."pos_users" (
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

create table if not exists public."pos_cashea_settlements" (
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

create table if not exists public."pos_terminal_records" (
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

create table if not exists public."pos_devices" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "deviceModel" text not null default '',
  "storeName" text not null default '',
  "registeredAt" timestamptz not null default now(),
  "lastActiveAt" timestamptz not null default now()
);

-- Respaldo cifrado: una fila por cuenta, sin copias cada 1,5 segundos
create table if not exists public."pos_backups" (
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
create table if not exists public."pos_migrations" (
  "id" text primary key,
  "ownerEmail" text not null,
  "ownerUid" text not null,
  "deviceId" text not null default '',
  "source" text not null default 'firestore_backup',
  "sourceExportedAt" bigint not null default 0,
  "counts" jsonb not null default '{}'::jsonb,
  "appliedAt" timestamptz not null default now()
);

-- RLS para las 18 tablas del POS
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
    execute format('drop policy if exists "dueno_lee_y_escribe" on public.%I', t);
    execute format($f$
      create policy "dueno_lee_y_escribe" on public.%I
        for all to authenticated
        using (lower("ownerEmail") = lower(auth.jwt() ->> 'email'))
        with check (lower("ownerEmail") = lower(auth.jwt() ->> 'email'))
    $f$, t);
  end loop;
end $$;

-- RPCs (security invoker)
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

-- Cierre de acceso público en user_licenses y tablas heredadas
alter table public."user_licenses" enable row level security;

drop policy if exists "dueno_lee_su_licencia" on public."user_licenses";
create policy "dueno_lee_su_licencia" on public."user_licenses"
  for select to authenticated
  using (lower("googleAccount") = lower(auth.jwt() ->> 'email'));

drop policy if exists "maestra_todo" on public."user_licenses";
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
    if to_regclass(format('public.%I', t)) is not null then
      execute format('alter table public.%I enable row level security', t);
      execute format('revoke all on public.%I from anon', t);
    end if;
  end loop;
end $$;

-- Habilitar publicación Realtime en tablas de sincronización POS (sin tocar tienda web)
do $$
declare t text;
begin
  foreach t in array array[
    'pos_company_profiles','pos_products','pos_customers','pos_suppliers','pos_sales',
    'pos_sale_items','pos_purchase_invoices','pos_delivery_notes','pos_delivery_note_items',
    'pos_expenses','pos_quotes','pos_quote_items','pos_users','pos_cashea_settlements',
    'pos_terminal_records','pos_devices'
  ]
  loop
    begin
      execute format('alter publication supabase_realtime add table public.%I', t);
    exception when duplicate_object or undefined_object then
      null;
    end;
  end loop;
end $$;
