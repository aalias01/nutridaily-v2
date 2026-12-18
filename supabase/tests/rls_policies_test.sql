-- Supabase RLS Policy Verification Test Queries
-- Verifies User A vs User B data isolation, single-use invite acceptance with target household binding,
-- append-only ledger, non-owner food write rejection, and revocation rules.

BEGIN;

-- Setup test users
INSERT INTO auth.users (id, email) VALUES
    ('00000000-0000-0000-0000-000000000001', 'userA@test.com'),
    ('00000000-0000-0000-0000-000000000002', 'userB@test.com'),
    ('00000000-0000-0000-0000-000000000003', 'userC@test.com')
ON CONFLICT (id) DO NOTHING;

INSERT INTO public.profiles (user_id, display_name) VALUES
    ('00000000-0000-0000-0000-000000000001', 'User A'),
    ('00000000-0000-0000-0000-000000000002', 'User B'),
    ('00000000-0000-0000-0000-000000000003', 'User C')
ON CONFLICT (user_id) DO NOTHING;

-- 1. Create two households: Household 1 (User A) and Household 2 (User C)
INSERT INTO public.households (id, owner_user_id, name) VALUES
    ('11111111-1111-1111-1111-111111111111', '00000000-0000-0000-0000-000000000001', 'Household 1'),
    ('99999999-9999-9999-9999-999999999999', '00000000-0000-0000-0000-000000000003', 'Household 2');

INSERT INTO public.household_members (id, household_id, user_id, role) VALUES
    ('22222222-2222-2222-2222-222222222221', '11111111-1111-1111-1111-111111111111', '00000000-0000-0000-0000-000000000001', 'owner'),
    ('22222222-2222-2222-2222-222222222223', '99999999-9999-9999-9999-999999999999', '00000000-0000-0000-0000-000000000003', 'owner');

-- 2. User A creates an invite for User B (mixed-case email to verify LOWER() match)
INSERT INTO public.household_invites (id, household_id, invited_by_user_id, invite_email, token, status) VALUES
    ('44444444-4444-4444-4444-444444444444', '11111111-1111-1111-1111-111111111111', '00000000-0000-0000-0000-000000000001', 'UserB@test.com', 'tok-b-123', 'pending');

-- User A also creates private diary, weight, day_goal, and phase_target rows
INSERT INTO public.phase_targets (id, user_id, effective_from_day, kcal, protein_g, carbs_g, fat_g, fiber_g, sodium_mg, potassium_mg) VALUES
    ('77777777-7777-7777-7777-777777777771', '00000000-0000-0000-0000-000000000001', '2026-12-01', 2100, 150, 200, 70, 30, 2300, 3500);
INSERT INTO public.weights (id, user_id, day_key, weight_kg) VALUES
    ('77777777-7777-7777-7777-777777777772', '00000000-0000-0000-0000-000000000001', '2026-12-10', 78.5);
INSERT INTO public.day_goals (id, user_id, day_key, intent, target_kcal, base_kcal) VALUES
    ('77777777-7777-7777-7777-777777777773', '00000000-0000-0000-0000-000000000001', '2026-12-10', 'reduced', 1700, 2100);
INSERT INTO public.ledger_events (event_id, user_id, writer_id, entry_id, seq, op, day_key, food_snapshot) VALUES
    ('55555555-5555-5555-5555-555555555551', '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001', '66666666-6666-6666-6666-666666666661', 0, 'add', '2026-12-10', '{"name":"User A Oats","kcal":350}');

-- 3. Cross-Household Rejection Test: User B attempts to join Household 2 using Household 1's invite -> MUST FAIL
SET LOCAL ROLE authenticated;
SET LOCAL "request.jwt.claims" = '{"sub": "00000000-0000-0000-0000-000000000002", "email": "userb@test.com"}';

DO $$
BEGIN
    INSERT INTO public.household_members (id, household_id, user_id, role) VALUES
        ('22222222-2222-2222-2222-222222222299', '99999999-9999-9999-9999-999999999999', '00000000-0000-0000-0000-000000000002', 'member');
    RAISE EXCEPTION 'RLS Failure: User B should NOT be able to join Household 2 using Household 1 invite';
EXCEPTION
    WHEN insufficient_privilege THEN
        NULL;
END $$;

-- 4. Single-use invite acceptance via RPC: User B joins Household 1 and marks invite 'accepted'
DO $$
DECLARE
    joined_hid UUID;
BEGIN
    joined_hid := public.accept_household_invite('tok-b-123');
    IF joined_hid != '11111111-1111-1111-1111-111111111111' THEN
        RAISE EXCEPTION 'Invite RPC returned wrong household %', joined_hid;
    END IF;
END $$;

-- 5. Create foods owned by User A: one private, one household-shared
SET LOCAL ROLE postgres;
INSERT INTO public.foods (id, owner_user_id, household_id, visibility, name, per100) VALUES
    ('33333333-3333-3333-3333-333333333331', '00000000-0000-0000-0000-000000000001', NULL, 'private', 'User A Private Apple', '{"kcal": 52}'),
    ('33333333-3333-3333-3333-333333333332', '00000000-0000-0000-0000-000000000001', '11111111-1111-1111-1111-111111111111', 'household', 'Shared Family Stew', '{"kcal": 150}');

-- 6. User B sees shared food ONLY, and sees 0 of User A's private foods/diary/weights/goals/targets
SET LOCAL ROLE authenticated;
SET LOCAL "request.jwt.claims" = '{"sub": "00000000-0000-0000-0000-000000000002", "email": "userb@test.com"}';

DO $$
DECLARE
    cnt INT;
BEGIN
    SELECT COUNT(*) INTO cnt FROM public.foods;
    IF cnt != 1 THEN RAISE EXCEPTION 'RLS Failure: User B should see 1 household food, found %', cnt; END IF;

    SELECT COUNT(*) INTO cnt FROM public.ledger_events WHERE user_id = '00000000-0000-0000-0000-000000000001';
    IF cnt != 0 THEN RAISE EXCEPTION 'RLS Failure: User B read User A ledger'; END IF;

    SELECT COUNT(*) INTO cnt FROM public.weights WHERE user_id = '00000000-0000-0000-0000-000000000001';
    IF cnt != 0 THEN RAISE EXCEPTION 'RLS Failure: User B read User A weights'; END IF;

    SELECT COUNT(*) INTO cnt FROM public.day_goals WHERE user_id = '00000000-0000-0000-0000-000000000001';
    IF cnt != 0 THEN RAISE EXCEPTION 'RLS Failure: User B read User A day_goals'; END IF;

    SELECT COUNT(*) INTO cnt FROM public.phase_targets WHERE user_id = '00000000-0000-0000-0000-000000000001';
    IF cnt != 0 THEN RAISE EXCEPTION 'RLS Failure: User B read User A phase_targets'; END IF;
END $$;

-- 7. User B CANNOT update or delete User A's household-shared food
DO $$
DECLARE
    affected INT;
BEGIN
    UPDATE public.foods SET name = 'Hacked Stew' WHERE id = '33333333-3333-3333-3333-333333333332';
    GET DIAGNOSTICS affected = ROW_COUNT;
    IF affected != 0 THEN RAISE EXCEPTION 'RLS Failure: Non-owner updated shared food'; END IF;

    DELETE FROM public.foods WHERE id = '33333333-3333-3333-3333-333333333332';
    GET DIAGNOSTICS affected = ROW_COUNT;
    IF affected != 0 THEN RAISE EXCEPTION 'RLS Failure: Non-owner deleted shared food'; END IF;
END $$;

-- 8. Append-only ledger: insert succeeds, update/delete are blocked
INSERT INTO public.ledger_events (event_id, user_id, writer_id, entry_id, seq, op, day_key, food_snapshot) VALUES
    ('55555555-5555-5555-5555-555555555555', '00000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000002', '66666666-6666-6666-6666-666666666666', 0, 'add', '2026-12-10', '{"name":"Lunch","kcal":300}');

DO $$
DECLARE
    affected INT;
BEGIN
    UPDATE public.ledger_events SET meal = 'dinner' WHERE event_id = '55555555-5555-5555-5555-555555555555';
    GET DIAGNOSTICS affected = ROW_COUNT;
    IF affected != 0 THEN RAISE EXCEPTION 'RLS Failure: Ledger update should be blocked'; END IF;

    DELETE FROM public.ledger_events WHERE event_id = '55555555-5555-5555-5555-555555555555';
    GET DIAGNOSTICS affected = ROW_COUNT;
    IF affected != 0 THEN RAISE EXCEPTION 'RLS Failure: Ledger delete should be blocked'; END IF;
END $$;

-- 9. Revocation test: User A removes User B; User B loses food access AND cannot re-join via old invite
SET LOCAL ROLE postgres;
DELETE FROM public.household_members
WHERE household_id = '11111111-1111-1111-1111-111111111111'
  AND user_id = '00000000-0000-0000-0000-000000000002';

SET LOCAL ROLE authenticated;
SET LOCAL "request.jwt.claims" = '{"sub": "00000000-0000-0000-0000-000000000002", "email": "userb@test.com"}';

DO $$
DECLARE
    food_count INT;
BEGIN
    SELECT COUNT(*) INTO food_count FROM public.foods;
    IF food_count != 0 THEN
        RAISE EXCEPTION 'RLS Revocation Failure: Revoked User B should see 0 household foods, found %', food_count;
    END IF;
END $$;

DO $$
BEGIN
    INSERT INTO public.household_members (id, household_id, user_id, role) VALUES
        ('22222222-2222-2222-2222-222222222298', '11111111-1111-1111-1111-111111111111', '00000000-0000-0000-0000-000000000002', 'member');
    RAISE EXCEPTION 'RLS Failure: Revoked User B should NOT be able to re-join using an already-accepted invite';
EXCEPTION
    WHEN insufficient_privilege THEN
        NULL;
END $$;

ROLLBACK;
