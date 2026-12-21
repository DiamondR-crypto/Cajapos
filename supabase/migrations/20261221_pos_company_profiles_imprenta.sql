-- Configuracion de la Imprenta Digital respaldada con la cuenta.
-- Vive en pos_company_profiles (una fila por cuenta); la politica dueno_lee_y_escribe
-- que ya tiene la tabla la limita a la sesion del dueno.

alter table public."pos_company_profiles"
  add column if not exists "imprentaEnabled" boolean not null default false,
  add column if not exists "imprentaBaseUrl" text not null default '',
  add column if not exists "imprentaUsuario" text not null default '',
  add column if not exists "imprentaClave" text not null default '',
  add column if not exists "imprentaSerie" text not null default '',
  add column if not exists "imprentaAmbiente" text not null default 'DEMO',
  add column if not exists "imprentaFallbackEmail" text not null default '',
  add column if not exists "imprentaUpdatedAt" timestamp with time zone,
  add column if not exists "imprentaUpdatedByDevice" text not null default '';
