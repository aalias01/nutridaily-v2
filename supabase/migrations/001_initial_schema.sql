-- NutriDaily v2.0 Initial Schema Migration
-- Standard user_id + household_id isolation with Row Level Security (RLS)

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- =============================================================================
-- 1. TABLES
-- =============================================================================

-- PROFILES
CREATE TABLE IF NOT EXISTS public.profiles (
    user_id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    display_name TEXT NOT NULL DEFAULT '',
    units TEXT NOT NULL DEFAULT 'g_kg' CHECK (units IN ('g_kg', 'oz_lb')),
    health_connect_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    gemini_tier TEXT NOT NULL DEFAULT 'free' CHECK (gemini_tier IN ('free', 'paid')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- PHASE TARGETS
CREATE TABLE IF NOT EXISTS public.phase_targets (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    effective_from_day TEXT NOT NULL, -- YYYY-MM-DD
    kcal DOUBLE PRECISION NOT NULL CHECK (kcal >= 800 AND kcal <= 6000),
    protein_g DOUBLE PRECISION NOT NULL CHECK (protein_g >= 0),
    carbs_g DOUBLE PRECISION NOT NULL CHECK (carbs_g >= 0),
    fat_g DOUBLE PRECISION NOT NULL CHECK (fat_g >= 0),
    fiber_g DOUBLE PRECISION NOT NULL CHECK (fiber_g >= 0),
    sodium_mg DOUBLE PRECISION NOT NULL CHECK (sodium_mg >= 0),
    potassium_mg DOUBLE PRECISION NOT NULL CHECK (potassium_mg >= 0),
    na_k_ratio DOUBLE PRECISION CHECK (na_k_ratio IS NULL OR na_k_ratio > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_phase_targets_user_day ON public.phase_targets(user_id, effective_from_day);

-- HOUSEHOLDS
CREATE TABLE IF NOT EXISTS public.households (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    owner_user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    name TEXT NOT NULL DEFAULT 'My Household',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- HOUSEHOLD MEMBERS
CREATE TABLE IF NOT EXISTS public.household_members (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    household_id UUID NOT NULL REFERENCES public.households(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    role TEXT NOT NULL DEFAULT 'member' CHECK (role IN ('owner', 'member')),
    joined_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (household_id, user_id)
);

-- HOUSEHOLD INVITES
CREATE TABLE IF NOT EXISTS public.household_invites (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    household_id UUID NOT NULL REFERENCES public.households(id) ON DELETE CASCADE,
    invited_by_user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    invite_email TEXT NOT NULL,
    token TEXT NOT NULL UNIQUE,
    status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'accepted', 'revoked')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ NOT NULL DEFAULT (NOW() + INTERVAL '7 days')
);

-- FOODS
CREATE TABLE IF NOT EXISTS public.foods (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    owner_user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    household_id UUID REFERENCES public.households(id) ON DELETE SET NULL,
    visibility TEXT NOT NULL DEFAULT 'private' CHECK (visibility IN ('private', 'household')),
    name TEXT NOT NULL,
    brand TEXT,
    version INT NOT NULL DEFAULT 1,
    per100 JSONB NOT NULL,
    units JSONB NOT NULL DEFAULT '[]'::jsonb,
    aliases JSONB NOT NULL DEFAULT '[]'::jsonb,
    recipe JSONB,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    deleted_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_foods_owner ON public.foods(owner_user_id);
CREATE INDEX IF NOT EXISTS idx_foods_household ON public.foods(household_id) WHERE visibility = 'household';

-- LEDGER EVENTS (STRICTLY APPEND-ONLY FOR AUTHENTICATED USERS)
CREATE TABLE IF NOT EXISTS public.ledger_events (
    event_id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    writer_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    entry_id UUID NOT NULL,
    seq INT NOT NULL CHECK (seq >= 0),
    parent_event_id UUID,
    op TEXT NOT NULL CHECK (op IN ('add', 'amend', 'remove')),
    day_key TEXT NOT NULL, -- YYYY-MM-DD
    meal TEXT NOT NULL DEFAULT 'snack' CHECK (meal IN ('breakfast', 'lunch', 'dinner', 'snack')),
    food_snapshot JSONB NOT NULL,
    target_id UUID REFERENCES public.phase_targets(id) ON DELETE SET NULL,
    base_kcal_snapshot DOUBLE PRECISION,
    source TEXT NOT NULL DEFAULT 'library' CHECK (source IN ('library', 'once', 'quick')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ledger_user_day ON public.ledger_events(user_id, day_key);
CREATE INDEX IF NOT EXISTS idx_ledger_entry ON public.ledger_events(user_id, entry_id);

-- WEIGHTS
CREATE TABLE IF NOT EXISTS public.weights (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    day_key TEXT NOT NULL, -- YYYY-MM-DD
    weight_kg DOUBLE PRECISION NOT NULL CHECK (weight_kg > 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    deleted_at TIMESTAMPTZ,
    UNIQUE (user_id, day_key)
);

CREATE INDEX IF NOT EXISTS idx_weights_user_day ON public.weights(user_id, day_key);

-- DAY GOALS
CREATE TABLE IF NOT EXISTS public.day_goals (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    day_key TEXT NOT NULL, -- YYYY-MM-DD
    intent TEXT CHECK (intent IS NULL OR intent IN ('reduced', 'fast')),
    target_kcal DOUBLE PRECISION CHECK (target_kcal IS NULL OR target_kcal = 0 OR (target_kcal >= 200 AND target_kcal <= 6000)),
    base_kcal DOUBLE PRECISION,
    plan_cleared_at TIMESTAMPTZ,
    plan_updated_at TIMESTAMPTZ,
    incomplete BOOLEAN NOT NULL DEFAULT FALSE,
    incomplete_source TEXT CHECK (incomplete_source IS NULL OR incomplete_source IN ('auto', 'user')),
    incomplete_override TEXT CHECK (incomplete_override IS NULL OR incomplete_override IN ('include')),
    incomplete_updated_at TIMESTAMPTZ,
    UNIQUE (user_id, day_key)
);

CREATE INDEX IF NOT EXISTS idx_day_goals_user_day ON public.day_goals(user_id, day_key);


-- =============================================================================
-- 2. HELPER FUNCTIONS & RPCs
-- =============================================================================

CREATE OR REPLACE FUNCTION public.is_household_member(h_id UUID, u_id UUID)
RETURNS BOOLEAN
LANGUAGE sql
SECURITY DEFINER
SET search_path = public, auth
AS $$
    SELECT EXISTS (
        SELECT 1 FROM public.household_members
        WHERE household_id = h_id AND user_id = u_id
    );
$$;

CREATE OR REPLACE FUNCTION public.get_auth_email()
RETURNS TEXT
LANGUAGE sql
SECURITY DEFINER
SET search_path = public, auth
AS $$
    SELECT COALESCE(
        NULLIF(current_setting('request.jwt.claim.email', true), ''),
        (SELECT email FROM auth.users WHERE id = auth.uid())
    );
$$;

-- Single-use invite acceptance RPC: atomically joins household and marks invite 'accepted'
-- so a revoked member can never re-join using an already-accepted invite.
CREATE OR REPLACE FUNCTION public.accept_household_invite(invite_token TEXT)
RETURNS UUID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
DECLARE
    v_invite public.household_invites%ROWTYPE;
    v_uid UUID := auth.uid();
    v_email TEXT := LOWER(COALESCE(public.get_auth_email(), ''));
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    SELECT * INTO v_invite
    FROM public.household_invites
    WHERE token = invite_token
      AND status = 'pending'
      AND expires_at > NOW()
      AND LOWER(invite_email) = v_email
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Invalid, expired, or already used household invite'
            USING ERRCODE = '42501';
    END IF;

    INSERT INTO public.household_members (household_id, user_id, role)
    VALUES (v_invite.household_id, v_uid, 'member')
    ON CONFLICT (household_id, user_id) DO NOTHING;

    UPDATE public.household_invites
    SET status = 'accepted'
    WHERE id = v_invite.id;

    RETURN v_invite.household_id;
END;
$$;


-- =============================================================================
-- 3. ROW LEVEL SECURITY (RLS) POLICIES
-- =============================================================================

-- PROFILES
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;

CREATE POLICY profiles_owner_policy ON public.profiles
    FOR ALL
    USING (auth.uid() = user_id)
    WITH CHECK (auth.uid() = user_id);

-- PHASE TARGETS
ALTER TABLE public.phase_targets ENABLE ROW LEVEL SECURITY;

CREATE POLICY phase_targets_owner_policy ON public.phase_targets
    FOR ALL
    USING (auth.uid() = user_id)
    WITH CHECK (auth.uid() = user_id);

-- HOUSEHOLDS
ALTER TABLE public.households ENABLE ROW LEVEL SECURITY;

CREATE POLICY households_member_select ON public.households
    FOR SELECT
    USING (public.is_household_member(id, auth.uid()) OR owner_user_id = auth.uid());

CREATE POLICY households_owner_all ON public.households
    FOR ALL
    USING (owner_user_id = auth.uid())
    WITH CHECK (owner_user_id = auth.uid());

-- HOUSEHOLD MEMBERS
ALTER TABLE public.household_members ENABLE ROW LEVEL SECURITY;

CREATE POLICY household_members_select ON public.household_members
    FOR SELECT
    USING (public.is_household_member(household_id, auth.uid()) OR user_id = auth.uid());

CREATE POLICY household_members_owner_all ON public.household_members
    FOR ALL
    USING (
        EXISTS (
            SELECT 1 FROM public.households h
            WHERE h.id = household_id AND h.owner_user_id = auth.uid()
        )
    )
    WITH CHECK (
        EXISTS (
            SELECT 1 FROM public.households h
            WHERE h.id = household_id AND h.owner_user_id = auth.uid()
        )
    );

-- Invitee insert requires an active 'pending' invite with case-insensitive email match.
-- Prefer calling public.accept_household_invite(token) so status flips to 'accepted'.
CREATE POLICY household_members_invitee_insert ON public.household_members
    FOR INSERT
    WITH CHECK (
        user_id = auth.uid()
        AND EXISTS (
            SELECT 1 FROM public.household_invites i
            WHERE i.household_id = public.household_members.household_id
              AND LOWER(i.invite_email) = LOWER(public.get_auth_email())
              AND i.status = 'pending'
              AND i.expires_at > NOW()
        )
    );

CREATE POLICY household_members_self_delete ON public.household_members
    FOR DELETE
    USING (user_id = auth.uid());

-- HOUSEHOLD INVITES
ALTER TABLE public.household_invites ENABLE ROW LEVEL SECURITY;

CREATE POLICY household_invites_owner_policy ON public.household_invites
    FOR ALL
    USING (
        EXISTS (
            SELECT 1 FROM public.households h
            WHERE h.id = household_id AND h.owner_user_id = auth.uid()
        )
    );

CREATE POLICY household_invites_invitee_select ON public.household_invites
    FOR SELECT
    USING (
        LOWER(invite_email) = LOWER(public.get_auth_email())
    );

-- FOODS
ALTER TABLE public.foods ENABLE ROW LEVEL SECURITY;

CREATE POLICY foods_owner_all ON public.foods
    FOR ALL
    USING (owner_user_id = auth.uid())
    WITH CHECK (owner_user_id = auth.uid());

CREATE POLICY foods_household_select ON public.foods
    FOR SELECT
    USING (
        visibility = 'household'
        AND household_id IS NOT NULL
        AND public.is_household_member(household_id, auth.uid())
        AND deleted_at IS NULL
    );

-- LEDGER EVENTS (STRICTLY APPEND-ONLY FOR AUTHENTICATED USERS)
ALTER TABLE public.ledger_events ENABLE ROW LEVEL SECURITY;

CREATE POLICY ledger_events_owner_select ON public.ledger_events
    FOR SELECT
    USING (user_id = auth.uid());

CREATE POLICY ledger_events_owner_insert ON public.ledger_events
    FOR INSERT
    WITH CHECK (user_id = auth.uid() AND writer_id = auth.uid());

-- WEIGHTS
ALTER TABLE public.weights ENABLE ROW LEVEL SECURITY;

CREATE POLICY weights_owner_policy ON public.weights
    FOR ALL
    USING (auth.uid() = user_id)
    WITH CHECK (auth.uid() = user_id);

-- DAY GOALS
ALTER TABLE public.day_goals ENABLE ROW LEVEL SECURITY;

CREATE POLICY day_goals_owner_policy ON public.day_goals
    FOR ALL
    USING (auth.uid() = user_id)
    WITH CHECK (auth.uid() = user_id);
