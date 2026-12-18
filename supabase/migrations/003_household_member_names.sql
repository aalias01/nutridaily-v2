-- Incremental migration for household member display names synced across family phones.
-- Allows the household owner to assign member names (e.g., "Member A", "Member B") or a member
-- to set their own display name without permitting role or household_id tampering.
-- Safe and idempotent to run in Supabase Dashboard -> SQL Editor.

ALTER TABLE public.household_members
    ADD COLUMN IF NOT EXISTS display_name TEXT NOT NULL DEFAULT '';

CREATE OR REPLACE FUNCTION public.update_household_member_name(
    p_household_id UUID,
    p_target_user_id UUID,
    p_display_name TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_is_owner BOOLEAN;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    SELECT EXISTS (
        SELECT 1 FROM public.households h
        WHERE h.id = p_household_id AND h.owner_user_id = v_uid
    ) INTO v_is_owner;

    IF NOT v_is_owner AND v_uid <> p_target_user_id THEN
        RAISE EXCEPTION 'Only the household owner or the member themselves can update display name';
    END IF;

    UPDATE public.household_members
    SET display_name = TRIM(COALESCE(p_display_name, ''))
    WHERE household_id = p_household_id
      AND user_id = p_target_user_id;
END;
$$;
