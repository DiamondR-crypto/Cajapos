-- Migración Supabase (PostgREST): columnas de la pantalla de Documentos en user_licenses
-- Ejecutar en el SQL Editor de Supabase antes de habilitar Documentos por licencia.
-- Sin esta columna Documentos queda apagado para todas las licencias.

ALTER TABLE public.user_licenses
    ADD COLUMN IF NOT EXISTS "documentsPanelEnabled" BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS "documentsPanelLabel" TEXT NOT NULL DEFAULT 'Documentos'
        CHECK (char_length("documentsPanelLabel") BETWEEN 1 AND 40),
    ADD COLUMN IF NOT EXISTS "documentsPanelRoles" TEXT NOT NULL DEFAULT 'ADMIN,SUPERVISOR,CASHIER';
