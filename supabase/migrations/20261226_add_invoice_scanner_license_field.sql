-- Migración Supabase (PostgREST): columnas del escáner de facturas en user_licenses
-- Ejecutar en el SQL Editor de Supabase antes de habilitar el escáner por licencia.
-- Sin esta columna el escáner queda apagado para todas las licencias.

ALTER TABLE public.user_licenses
    ADD COLUMN IF NOT EXISTS "invoiceScannerEnabled" BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS "invoiceScannerLabel" TEXT NOT NULL DEFAULT 'Escanear factura'
        CHECK (char_length("invoiceScannerLabel") BETWEEN 1 AND 40),
    ADD COLUMN IF NOT EXISTS "invoiceScannerRoles" TEXT NOT NULL DEFAULT 'ADMIN,SUPERVISOR';
