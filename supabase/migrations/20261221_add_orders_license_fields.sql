-- Migración Supabase (PostgREST): columnas del módulo de Pedidos en user_licenses
-- Ejecutar en el SQL Editor de Supabase antes de habilitar el módulo de Pedidos por licencia.

ALTER TABLE public.user_licenses
    ADD COLUMN IF NOT EXISTS "ordersEnabled" BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS "ordersLabel" TEXT NOT NULL DEFAULT 'Pedidos'
        CHECK (char_length("ordersLabel") BETWEEN 1 AND 40),
    ADD COLUMN IF NOT EXISTS "ordersRoles" TEXT NOT NULL DEFAULT 'ADMIN,SUPERVISOR,CASHIER';
