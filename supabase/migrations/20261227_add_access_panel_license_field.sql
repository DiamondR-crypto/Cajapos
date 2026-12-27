-- Migración Supabase (PostgREST): columnas de la pantalla de accesos del kiosco en user_licenses
-- Ejecutar en el SQL Editor de Supabase antes de habilitar los accesos por licencia.
-- Sin esta columna la pantalla de accesos queda apagada para todas las licencias.

ALTER TABLE public.user_licenses
    ADD COLUMN IF NOT EXISTS "accessPanelEnabled" BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS "accessPanelLabel" TEXT NOT NULL DEFAULT 'Accesos'
        CHECK (char_length("accessPanelLabel") BETWEEN 1 AND 40),
    ADD COLUMN IF NOT EXISTS "accessPanelRoles" TEXT NOT NULL DEFAULT 'ADMIN,SUPERVISOR,CASHIER';
