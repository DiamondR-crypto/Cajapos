-- Migración Supabase (PostgREST): columnas del asistente IA en user_licenses
-- Ejecutar en el SQL Editor de Supabase antes de activar el control remoto del asistente.

ALTER TABLE public.user_licenses
    ADD COLUMN IF NOT EXISTS "assistantMode" TEXT NOT NULL DEFAULT 'OFF'
        CHECK ("assistantMode" IN ('OFF', 'LOCAL', 'TEXT', 'LIVE')),
    ADD COLUMN IF NOT EXISTS "assistantWebSearch" BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS "assistantDailyTurns" INTEGER NOT NULL DEFAULT 0
        CHECK ("assistantDailyTurns" >= 0),
    ADD COLUMN IF NOT EXISTS "assistantDailyLiveMinutes" INTEGER NOT NULL DEFAULT 0
        CHECK ("assistantDailyLiveMinutes" >= 0),
    ADD COLUMN IF NOT EXISTS "assistantTurnsPerMinute" INTEGER NOT NULL DEFAULT 6
        CHECK ("assistantTurnsPerMinute" >= 0),
    ADD COLUMN IF NOT EXISTS "assistantRoles" TEXT NOT NULL DEFAULT 'ADMIN,SUPERVISOR',
    ADD COLUMN IF NOT EXISTS "assistantWhenExhausted" TEXT NOT NULL DEFAULT 'LOCAL'
        CHECK ("assistantWhenExhausted" IN ('LOCAL', 'BLOCK'));
