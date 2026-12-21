-- Migración Supabase (PostgREST): columnas del módulo SmartList286 en user_licenses
-- Ejecutar en el SQL Editor del proyecto de licencias antes de habilitar el catálogo por licencia.
-- Sin DEFAULT para que las licencias actuales queden en NULL y se interpreten como apagadas.

ALTER TABLE public.user_licenses
    ADD COLUMN IF NOT EXISTS "catalogEnabled" BOOLEAN,
    ADD COLUMN IF NOT EXISTS "catalogLabel" TEXT,
    ADD COLUMN IF NOT EXISTS "catalogRoles" TEXT;
