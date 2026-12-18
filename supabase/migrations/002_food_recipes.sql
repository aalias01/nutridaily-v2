-- Incremental migration for existing Supabase instances created before Recipe Holder support.
-- Safe and idempotent to run in Supabase Dashboard -> SQL Editor.

ALTER TABLE public.foods
    ADD COLUMN IF NOT EXISTS recipe JSONB;
