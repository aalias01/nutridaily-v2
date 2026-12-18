package com.alvinalias.nutridaily

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.alvinalias.nutridaily.data.keystore.KeystoreManager
import com.alvinalias.nutridaily.data.local.NutriDailyDatabase
import com.alvinalias.nutridaily.data.local.entity.DayGoalEntity
import com.alvinalias.nutridaily.data.local.entity.FoodEntity
import com.alvinalias.nutridaily.data.local.entity.LedgerEventEntity
import com.alvinalias.nutridaily.data.local.entity.PhaseTargetEntity
import com.alvinalias.nutridaily.data.local.entity.WeightEntity
import com.alvinalias.nutridaily.data.repository.DiaryRepository
import com.alvinalias.nutridaily.data.repository.FoodRepository
import com.alvinalias.nutridaily.data.repository.ReferenceFoods
import com.alvinalias.nutridaily.data.supabase.AuthRepository
import com.alvinalias.nutridaily.data.supabase.HouseholdRepository
import com.alvinalias.nutridaily.data.supabase.SupabaseClientManager
import com.alvinalias.nutridaily.data.sync.CausalLedgerMaterializer
import com.alvinalias.nutridaily.data.sync.FakeHealthConnectClient
import com.alvinalias.nutridaily.data.sync.HealthConnectExportQueueWorker
import com.alvinalias.nutridaily.data.sync.PaginatedSnapshotSyncClient
import com.alvinalias.nutridaily.data.sync.RealHealthConnectClientAdapter
import com.alvinalias.nutridaily.data.sync.SyncRemoteTransport
import com.alvinalias.nutridaily.data.sync.TestHealthConnectClient
import com.alvinalias.nutridaily.data.sync.dto.DayGoalDto
import com.alvinalias.nutridaily.data.sync.dto.FoodDto
import com.alvinalias.nutridaily.data.sync.dto.LedgerEventDto
import com.alvinalias.nutridaily.data.sync.dto.PhaseTargetDto
import com.alvinalias.nutridaily.data.sync.dto.WeightDto
import com.alvinalias.nutridaily.domain.model.DayStatus
import com.alvinalias.nutridaily.domain.model.DiaryEntry
import com.alvinalias.nutridaily.domain.model.FoodRecipe
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import com.alvinalias.nutridaily.domain.model.Per100
import com.alvinalias.nutridaily.domain.util.TimeUtil
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class Phase1HardeningTest {

    private lateinit var context: Context
    private lateinit var roomDb: NutriDailyDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        roomDb = Room.inMemoryDatabaseBuilder(context, NutriDailyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        roomDb.close()
    }

    @Test
    fun testRealRoomUniqueConstraintsAndCoexistence() = runBlocking {
        // 1. Verify DayGoalEntity enforces UNIQUE(userId, dayKey) via REPLACE without duplicates
        val repo = DiaryRepository(roomDb)
        repo.setCaloriePlan("user-1", "2026-12-13", "reduced", 1650.0)
        repo.setDayIncomplete("user-1", "2026-12-13", incomplete = true)

        val goals = roomDb.goalDao().getDayGoalsForUser("user-1")
        assertEquals(1, goals.size)
        assertEquals("reduced", goals[0].intent)
        assertEquals(1650.0, goals[0].targetKcal ?: 0.0, 0.01)
        assertTrue(goals[0].incomplete)

        // Clearing calorie plan preserves incomplete=true
        repo.clearCaloriePlan("user-1", "2026-12-13")
        val afterClearPlan = roomDb.goalDao().getDayGoal("user-1", "2026-12-13")
        assertNotNull(afterClearPlan)
        assertNull(afterClearPlan?.intent)
        assertTrue(afterClearPlan?.incomplete == true)

        // Setting reduced target > 1800 still classifies as DayStatus.REDUCED (not hardcoded < 1800)
        val today = TimeUtil.todayLocalDayKey()
        repo.setCaloriePlan("user-1", today, "reduced", 1950.0)
        val reducedSummary = repo.getDaySummary("user-1", today)
        assertEquals(DayStatus.REDUCED, reducedSummary.status)

        // 2. Verify WeightEntity unique index rejects conflicting INSERT OR ABORT if different IDs share (userId, dayKey)
        roomDb.weightDao().upsertWeight(
            WeightEntity("w1", "user-1", "2026-12-13", 75.0, "2026-12-13T10:00:00Z", null)
        )
        roomDb.weightDao().upsertWeight(
            WeightEntity("w2", "user-1", "2026-12-13", 74.8, "2026-12-13T11:00:00Z", null)
        )
        assertEquals(1, roomDb.weightDao().getWeightsForUser("user-1").size)
        assertEquals(74.8, roomDb.weightDao().getWeightsForUser("user-1")[0].weightKg, 0.01)

        // Direct SQLite constraint check
        var caughtUniqueError = false
        try {
            roomDb.openHelper.writableDatabase.execSQL(
                "INSERT INTO weights (id, userId, dayKey, weightKg, updatedAt, synced) VALUES ('w3', 'user-1', '2026-12-13', 70.0, '2026-12-13T12:00:00Z', 0)"
            )
        } catch (_: SQLiteConstraintException) {
            caughtUniqueError = true
        }
        assertTrue("Real SQLite must enforce UNIQUE(userId, dayKey) on weights", caughtUniqueError)
    }

    @Test
    fun testPaginatedSyncClientPaginationRollbackRevocationAndHcDelta() = runBlocking {
        val fakePrefs = FakeSharedPreferences()
        val keystoreManager = KeystoreManager(context, fakePrefs)
        keystoreManager.saveHealthConnectOptIn(true)
        val fakeHc = TestHealthConnectClient()
        val hcWorker = HealthConnectExportQueueWorker(roomDb, fakeHc, keystoreManager)

        val transport = MockSyncRemoteTransport()
        // Seed > 1,000 remote events across 2 pages + 1 household food owned by partner
        val totalRemote = 1005
        for (i in 1..totalRemote) {
            transport.remoteEvents.add(
                LedgerEventDto(
                    eventId = "rem-evt-$i",
                    userId = "user-B",
                    writerId = "phone-2",
                    entryId = "rem-entry-$i",
                    seq = 0,
                    op = "add",
                    dayKey = "2026-12-13",
                    meal = "lunch",
                    foodSnapshot = kotlinx.serialization.json.Json.parseToJsonElement("""{"name":"Item $i","kcal":10.0}"""),
                    createdAt = "2026-12-13T12:00:${String.format(java.util.Locale.US, "%02d", i % 60)}Z"
                )
            )
        }

        // Pre-seed User B Room with: (a) partner's cached household food (now revoked), (b) User B's own unpushed household food
        roomDb.foodDao().upsertFoods(
            listOf(
                FoodEntity("revoked-partner-food", "user-A", "hh-1", "household", "Partner Soup", null, 1, """{"kcal":100}""", "[]", "[]", "2026-12-10T00:00:00Z", null, synced = true),
                FoodEntity("own-unpushed-food", "user-B", "hh-1", "household", "My Shared Dal", null, 1, """{"kcal":120}""", "[]", "[]", "2026-12-13T00:00:00Z", null, synced = false)
            )
        )

        val syncClient = PaginatedSnapshotSyncClient(
            db = roomDb,
            keystoreManager = keystoreManager,
            hcWorker = hcWorker,
            transportOverride = transport,
            pageSize = 500L
        )

        // 1. Mid-pull failure must NOT partially truncate or purge Room
        transport.failOnPageOffset = 500L
        val failedResult = syncClient.syncAllResult("user-B")
        assertTrue(failedResult.isFailure)
        assertNotNull("Revoked food must remain until full snapshot succeeds", roomDb.foodDao().getFoodById("revoked-partner-food"))

        // 2. Retry succeeds across 3 pages (>1,000 rows), pushes own food, purges ONLY partner's revoked food, and queues HC export
        transport.failOnPageOffset = null
        val successResult = syncClient.syncAllResult("user-B")
        assertTrue(successResult.isSuccess)
        val report = successResult.getOrNull()!!
        assertEquals(totalRemote, report.pulledEvents)
        assertEquals(1, report.revokedFoodsPurged)
        assertNull(roomDb.foodDao().getFoodById("revoked-partner-food"))
        assertNotNull("Owner's own household food must NOT be purged", roomDb.foodDao().getFoodById("own-unpushed-food"))
        assertTrue("Own unpushed food must push to remote", transport.remoteFoods.any { it.id == "own-unpushed-food" })
        assertEquals(totalRemote, roomDb.ledgerDao().getAllEventsForUser("user-B").size)
        assertEquals(totalRemote, fakeHc.getStoredRecords().size)
    }

    @Test
    fun testPausedInFlightHealthConnectUpsertCannotRecreateDeletedMealAndCrossUserIsolated() = runBlocking {
        kotlinx.coroutines.withTimeout(5000) {
        val fakePrefs = FakeSharedPreferences()
        val keystoreManager = KeystoreManager(context, fakePrefs)
        keystoreManager.saveHealthConnectOptIn(true)

        val upsertStarted = CompletableDeferred<Unit>()
        val allowUpsertFinish = CompletableDeferred<Unit>()
        val records = mutableMapOf<String, Pair<Long, String>>()

        val pausingHcClient = object : FakeHealthConnectClient {
            override suspend fun upsertRecord(clientRecordId: String, clientRecordVersion: Long, entry: DiaryEntry) {
                upsertStarted.complete(Unit)
                allowUpsertFinish.await()
                records[clientRecordId] = clientRecordVersion to entry.foodSnapshot.name
            }

            override suspend fun deleteRecord(clientRecordId: String) {
                records.remove(clientRecordId)
            }

            override fun getStoredRecords(): Map<String, Long> = records.mapValues { it.value.first }
        }

        val worker = HealthConnectExportQueueWorker(roomDb, pausingHcClient, keystoreManager)
        val entry = DiaryEntry(
            entryId = "race-entry-1",
            userId = "user-A",
            writerId = "user-A",
            dayKey = "2026-12-13",
            meal = "lunch",
            foodSnapshot = FoodSnapshot(name = "Soup", kcal = 250.0),
            createdAt = TimeUtil.nowUtcIso()
        )

        // Enqueue user-B pending delete to verify user-A queue run does NOT touch user-B
        worker.enqueueChange("other-user-entry", userId = "user-B", isDelete = true)
        worker.enqueueChange("race-entry-1", userId = "user-A", isDelete = false)

        val inFlightJob = async { worker.processPendingItems("user-A", mapOf("race-entry-1" to entry)) }
        upsertStarted.await()

        // While upsert is paused mid-flight, delete arrives and bumps hcExportVersion
        worker.enqueueChange("race-entry-1", userId = "user-A", isDelete = true)
        allowUpsertFinish.complete(Unit)
        inFlightJob.await()

        // Stale upsert MUST NOT have marked pending_delete as synced
        val queueAfterStale = roomDb.hcSyncDao().getQueueItem("race-entry-1")
        assertEquals("pending_delete", queueAfterStale?.hcSyncState)

        // Next drain executes deleteRecord so meal ends up deleted; user-B item remains untouched
        worker.processPendingItems("user-A", emptyMap())
        assertFalse(records.containsKey("nutridaily:race-entry-1"))
        assertEquals("pending_delete", roomDb.hcSyncDao().getQueueItem("other-user-entry")?.hcSyncState)
        }
    }

    @Test
    fun testRealHealthConnectAdapterFailsClosedWhenSdkUnavailable() = runBlocking {
        // Under Robolectric without Health Connect APK, SDK_AVAILABLE is false -> must throw, never succeed silently
        val adapter = RealHealthConnectClientAdapter(context)
        var threw = false
        try {
            adapter.upsertRecord(
                "nutridaily:test",
                1L,
                DiaryEntry("test", "u1", "u1", "2026-12-13", "lunch", FoodSnapshot("Tea", kcal = 10.0), createdAt = TimeUtil.nowUtcIso())
            )
        } catch (_: IllegalStateException) {
            threw = true
        }
        assertTrue("Unavailable Health Connect SDK must fail closed instead of silently marking synced", threw)
    }

    @Test
    fun testCausalMaterializerDuplicateAddClockSkewAndNonPrimitiveJson() {
        val rootAdd = LedgerEventEntity("e1", "u1", "w1", "ent-1", 0, null, "add", "2026-12-13", "lunch", """{"name":"Rice","kcal":200.0}""", null, null, "library", "2026-12-13T12:00:00Z")
        val dupAdd = LedgerEventEntity("e2", "u1", "w2", "ent-1", 0, null, "add", "2026-12-13", "dinner", """{"name":"Duplicate","kcal":999.0}""", null, null, "library", "2026-12-13T12:05:00Z")
        val amendSkew = LedgerEventEntity("e3", "u1", "w1", "ent-1", 1, "e1", "amend", "2026-12-13", "", """{"name":{"nested":"bad"},"kcal":220.0}""", null, null, "library", "2026-12-13T11:55:00Z")

        val entries = CausalLedgerMaterializer.materializeEntries(listOf(dupAdd, amendSkew, rootAdd))
        assertEquals(1, entries.size)
        assertEquals("Rice", entries[0].foodSnapshot.name) // non-primitive object ignored safely, rootAdd preserved
        assertEquals(220.0, entries[0].foodSnapshot.kcal, 0.01)
        assertEquals(1, entries[0].seq)
        assertEquals("e3", entries[0].headEventId)
    }

    @Test
    fun testAuthMigrationAndDuplicateFoodDetection() = runBlocking {
        val keystoreManager = KeystoreManager(context, FakeSharedPreferences())

        // Auth local-user migration test
        val diary = DiaryRepository(roomDb)
        diary.logEntry("local-user", "2026-12-13", "lunch", FoodSnapshot("Banana", kcal = 105.0), source = "once")
        val authRepo = AuthRepository(keystoreManager, roomDb) { null }
        authRepo.migrateLocalUserDataIfNeeded("real-uuid-123")
        assertEquals(1, roomDb.ledgerDao().getAllEventsForUser("real-uuid-123").size)
        assertEquals(0, roomDb.ledgerDao().getAllEventsForUser("local-user").size)

        // Deterministic local duplicate-food detection in FoodRepository
        val foodRepo = FoodRepository(roomDb)
        val curry = foodRepo.saveFood("u1", null, "Shrimp Curry (Kerala Style)", null, Per100(kcal = 140.0))
        val rice = foodRepo.saveFood("u1", null, "Basmati Rice Cooked", null, Per100(kcal = 130.0))
        val existing = foodRepo.getAvailableFoods("u1", null)

        val exactAndSubsetMatches = foodRepo.findPotentialDuplicates("Kerala Shrimp Curry", existing)
        assertEquals(1, exactAndSubsetMatches.size)
        assertEquals(curry.id, exactAndSubsetMatches[0].id)

        val excluded = foodRepo.findPotentialDuplicates("Kerala Shrimp Curry", existing, excludeFoodId = curry.id)
        assertTrue(excluded.isEmpty())

        val unrelated = foodRepo.findPotentialDuplicates("Greek Yogurt", existing)
        assertTrue(unrelated.isEmpty())
        assertTrue(existing.any { it.id == rice.id })
    }

    @Test
    fun testPhaseTargetWritesTomorrowWhenLoggedTodayAndFoodSoftDeleteOwnerGuard() = runBlocking {
        val diary = DiaryRepository(roomDb)
        val today = TimeUtil.todayLocalDayKey()
        val tomorrow = TimeUtil.addDays(today, 1)

        diary.logEntry("user-1", today, "breakfast", FoodSnapshot("Eggs", kcal = 180.0))
        val target = diary.savePhaseTarget("user-1", 1850.0, 150.0, 180.0, 60.0, 30.0, 2300.0, 3500.0)
        assertEquals(tomorrow, target.effectiveFromDay)

        val foodRepo = FoodRepository(roomDb)
        val food = foodRepo.saveFood("user-A", "hh-1", "Curry", null, Per100(kcal = 140.0), "household")
        assertFalse("Partner cannot delete owner's food", foodRepo.deleteFood(food.id, "user-B"))
        assertTrue("Partner cannot edit owner's food", foodRepo.updateFood(food.id, "user-B", "X", null, Per100(kcal = 100.0), "household", "hh-1").isFailure)
        assertTrue("Owner soft-deletes food", foodRepo.deleteFood(food.id, "user-A"))
        val entityAfterDelete = roomDb.foodDao().getFoodById(food.id)
        assertNotNull("Soft-delete retains tombstone for sync", entityAfterDelete?.deletedAt)
        assertFalse(entityAfterDelete?.synced ?: true)
    }

    @Test
    fun testAuthMigrationUniqueIndexSafeMergeOnOverlap() = runBlocking {
        val keystoreManager = KeystoreManager(context, FakeSharedPreferences())
        val authRepo = AuthRepository(keystoreManager, roomDb) { null }
        val realUserId = "real-uuid-overlap"
        val dayKey = "2026-12-13"

        // Pre-existing signed-in user rows (retained on sign-out)
        roomDb.weightDao().upsertWeight(
            WeightEntity("w-real", realUserId, dayKey, 75.0, "2026-12-13T08:00:00Z", null, synced = true)
        )
        roomDb.goalDao().upsertDayGoal(
            DayGoalEntity(
                id = "g-real",
                userId = realUserId,
                dayKey = dayKey,
                intent = "reduced",
                targetKcal = 1700.0,
                baseKcal = 2000.0,
                planClearedAt = null,
                planUpdatedAt = "2026-12-13T09:00:00Z",
                incomplete = true,
                incompleteSource = "user",
                incompleteOverride = null,
                incompleteUpdatedAt = "2026-12-13T12:00:00Z",
                synced = true
            )
        )

        // Signed-out "local-user" logs newer weight + newer plan, but older incomplete state on same dayKey
        roomDb.weightDao().upsertWeight(
            WeightEntity("w-local", "local-user", dayKey, 74.4, "2026-12-13T10:00:00Z", null, synced = false)
        )
        roomDb.goalDao().upsertDayGoal(
            DayGoalEntity(
                id = "g-local",
                userId = "local-user",
                dayKey = dayKey,
                intent = "fast",
                targetKcal = 0.0,
                baseKcal = 2000.0,
                planClearedAt = null,
                planUpdatedAt = "2026-12-13T13:00:00Z",
                incomplete = false,
                incompleteSource = null,
                incompleteOverride = null,
                incompleteUpdatedAt = "2026-12-13T07:00:00Z",
                synced = false
            )
        )

        // Must NOT throw SQLiteConstraintException on UNIQUE(userId, dayKey)
        authRepo.migrateLocalUserDataIfNeeded(realUserId)

        assertEquals(0, roomDb.weightDao().getAllWeightsForUser("local-user").size)
        assertEquals(0, roomDb.goalDao().getDayGoalsForUser("local-user").size)

        val mergedWeight = roomDb.weightDao().getWeightByDay(realUserId, dayKey)
        assertNotNull(mergedWeight)
        assertEquals(74.4, mergedWeight!!.weightKg, 0.01)
        assertFalse(mergedWeight.synced)

        val mergedGoal = roomDb.goalDao().getDayGoal(realUserId, dayKey)
        assertNotNull(mergedGoal)
        assertEquals("fast", mergedGoal!!.intent) // newer plan_updated_at won
        assertTrue(mergedGoal.incomplete) // newer real incomplete_updated_at preserved
        assertFalse(mergedGoal.synced)
    }

    @Test
    fun testCrossDeviceDayGoalAndWeightFieldTimestampMergeAndHouseholdGuard() = runBlocking {
        val keystoreManager = KeystoreManager(context, FakeSharedPreferences())
        val transport = MockSyncRemoteTransport()
        val syncClient = PaginatedSnapshotSyncClient(
            db = roomDb,
            keystoreManager = keystoreManager,
            transportOverride = transport
        )
        val userId = "user-merge"
        val dayKey = "2026-12-13"

        // Remote (Phone B) has newer incomplete=true (14:00) and older plan=null (08:00), plus newer weight (15:00)
        transport.remoteGoals.add(
            DayGoalDto(
                id = "dg-remote",
                userId = userId,
                dayKey = dayKey,
                intent = null,
                targetKcal = null,
                baseKcal = 2000.0,
                planClearedAt = "2026-12-13T08:00:00Z",
                planUpdatedAt = "2026-12-13T08:00:00Z",
                incomplete = true,
                incompleteSource = "user",
                incompleteOverride = null,
                incompleteUpdatedAt = "2026-12-13T14:00:00Z"
            )
        )
        transport.remoteWeights.add(
            WeightDto("w-remote", userId, dayKey, 73.2, "2026-12-13T15:00:00.000Z", null)
        )

        // Local (Phone A offline) has newer plan=reduced (12:00) and older incomplete=false (07:00), plus older weight (11:00)
        roomDb.goalDao().upsertDayGoal(
            DayGoalEntity(
                id = "dg-local",
                userId = userId,
                dayKey = dayKey,
                intent = "reduced",
                targetKcal = 1600.0,
                baseKcal = 2000.0,
                planClearedAt = null,
                planUpdatedAt = "2026-12-13T12:00:00Z",
                incomplete = false,
                incompleteSource = null,
                incompleteOverride = null,
                incompleteUpdatedAt = "2026-12-13T07:00:00Z",
                synced = false
            )
        )
        roomDb.weightDao().upsertWeight(
            WeightEntity("w-local", userId, dayKey, 74.0, "2026-12-13T11:00:00+00:00", null, synced = false)
        )

        val result = syncClient.syncAllResult(userId)
        assertTrue(result.isSuccess)

        // Room AND remote must converge: Phone A's plan + Phone B's incomplete preserved; remote's newer weight won
        val roomGoal = roomDb.goalDao().getDayGoal(userId, dayKey)
        val remoteGoal = transport.remoteGoals.firstOrNull { it.userId == userId && it.dayKey == dayKey }
        assertNotNull(roomGoal)
        assertNotNull(remoteGoal)
        assertEquals("reduced", roomGoal!!.intent)
        assertEquals(1600.0, roomGoal.targetKcal ?: 0.0, 0.01)
        assertTrue(roomGoal.incomplete)
        assertTrue(roomGoal.synced)
        assertEquals("reduced", remoteGoal!!.intent)
        assertTrue(remoteGoal.incomplete)

        val roomWeight = roomDb.weightDao().getWeightByDay(userId, dayKey)
        assertEquals(73.2, roomWeight!!.weightKg, 0.01)
        assertTrue(roomWeight.synced)

        // Verify HouseholdRepository self-removal guard preserves activeHouseholdId when removing another member
        val hhRepo = HouseholdRepository(keystoreManager) { null }
        keystoreManager.saveActiveHouseholdId("hh-1")
        assertFalse(hhRepo.shouldClearActiveHousehold("hh-1", removedUserId = "wife-id", currentActorId = "owner-id"))
        assertTrue(hhRepo.shouldClearActiveHousehold("hh-1", removedUserId = "owner-id", currentActorId = "owner-id"))
    }

    @Test
    fun testSupabaseClientInitializationNormalizesRestPath() {
        val keystoreManager = KeystoreManager(context, FakeSharedPreferences())
        assertEquals(
            "https://example.supabase.co",
            SupabaseClientManager.normalizeSupabaseUrl("  \"https://example.supabase.co/rest/v1/\"  ")
        )
        assertEquals(
            "https://example.supabase.co",
            SupabaseClientManager.normalizeSupabaseUrl("https://example.supabase.co/auth/v1")
        )

        try {
            val client = SupabaseClientManager.initialize(
                url = "https://example.supabase.co/rest/v1/",
                apiKey = "sb_publishable_test_key",
                keystoreManager = keystoreManager
            )
            assertNotNull(client)
            assertTrue(SupabaseClientManager.isConfigured())
        } finally {
            SupabaseClientManager.resetForTests()
        }
    }

    @Test
    fun testRecipeHolderSyncRoundTripAndMigration2To3() = runBlocking {
        val keystoreManager = KeystoreManager(context, FakeSharedPreferences())
        val transport = MockSyncRemoteTransport()
        val syncClient = PaginatedSnapshotSyncClient(
            db = roomDb,
            keystoreManager = keystoreManager,
            transportOverride = transport
        )
        val foodRepo = FoodRepository(roomDb)
        val recipe = FoodRecipe(
            ingredients = listOf("500g chicken thighs", "2 tbsp olive oil", "150g onion"),
            steps = "1. Brown chicken.\n2. Sauté onion and simmer 20 min.",
            cookedWeightG = 720.0,
            notes = "Family dinner batch"
        )

        // User A saves and shares a food with recipe details, then syncs to mock Supabase
        val saved = foodRepo.saveFood(
            userId = "user-A",
            householdId = "hh-1",
            name = "Home Chicken Curry",
            brand = null,
            per100 = Per100(kcal = 180.0, proteinG = 18.0, carbsG = 4.0, fatG = 10.0),
            visibility = "household",
            recipe = recipe
        )
        assertEquals(recipe, saved.recipe)

        val pushRes = syncClient.syncAllResult("user-A", explicitHouseholdId = "hh-1")
        assertTrue(pushRes.isSuccess)
        val pushedDto = transport.remoteFoods.firstOrNull { it.id == saved.id }
        assertNotNull(pushedDto?.recipe)

        // Wipe local foods (simulating User B on a second phone) and pull household foods
        roomDb.foodDao().deleteAllForUser("user-A")
        val pullRes = syncClient.syncAllResult("user-B", explicitHouseholdId = "hh-1")
        assertTrue(pullRes.isSuccess)

        val partnerFoods = foodRepo.getAvailableFoods("user-B", "hh-1")
        val pulledFood = partnerFoods.firstOrNull { it.id == saved.id }
        assertNotNull(pulledFood)
        assertEquals(recipe, pulledFood!!.recipe)

        // Verify SQLite MIGRATION_2_3 adds recipeJson cleanly on an older v2 schema DB
        val legacyHelper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE foods (id TEXT PRIMARY KEY NOT NULL, ownerUserId TEXT NOT NULL, householdId TEXT, visibility TEXT NOT NULL, name TEXT NOT NULL, brand TEXT, version INTEGER NOT NULL, per100Json TEXT NOT NULL, unitsJson TEXT NOT NULL, aliasesJson TEXT NOT NULL, updatedAt TEXT NOT NULL, deletedAt TEXT, synced INTEGER NOT NULL)"
                        )
                    }
                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        val legacyDb = legacyHelper.writableDatabase
        NutriDailyDatabase.MIGRATION_2_3.migrate(legacyDb)
        legacyDb.execSQL(
            "INSERT INTO foods (id, ownerUserId, householdId, visibility, name, brand, version, per100Json, unitsJson, aliasesJson, updatedAt, deletedAt, synced, recipeJson) VALUES ('f-mig', 'u1', NULL, 'private', 'Dal', NULL, 1, '{\"kcal\":120}', '[]', '[]', '2026-12-17T00:00:00Z', NULL, 0, '{\"steps\":\"Boil lentils\"}')"
        )
        legacyDb.query("SELECT recipeJson FROM foods WHERE id = 'f-mig'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("{\"steps\":\"Boil lentils\"}", c.getString(0))
        }
        legacyHelper.close()
    }

    @Test
    fun testExpandedReferenceCatalogDtoNullSerializationAndLocalStapleMigration() = runBlocking {
        // 1. Expanded USDA Reference catalog has 60+ items & verified piece weights on countable staples
        assertTrue(ReferenceFoods.catalog.size >= 60)
        val egg = ReferenceFoods.catalog.first { it.id == "usda-egg-whole" }
        val chapati = ReferenceFoods.catalog.first { it.id == "usda-chapati" }
        val almonds = ReferenceFoods.catalog.first { it.id == "usda-almonds" }
        val ghee = ReferenceFoods.catalog.first { it.id == "usda-ghee" }
        assertEquals(50.0, egg.pieceGrams() ?: 0.0, 0.01)
        assertEquals(40.0, chapati.pieceGrams() ?: 0.0, 0.01)
        assertEquals(1.2, almonds.pieceGrams() ?: 0.0, 0.01)
        assertNull(ghee.per100.potassiumMg) // Unknown nutrient stays null, never 0

        // 2. DTO @EncodeDefault forces explicit null/false keys under default Json (encodeDefaults = false)
        val defaultJson = Json { ignoreUnknownKeys = true }
        val clearedFoodDto = FoodDto(
            id = "f-clear",
            ownerUserId = "u1",
            householdId = null,
            visibility = "private",
            name = "Plain Oatmeal",
            brand = null,
            per100 = defaultJson.parseToJsonElement("""{"kcal":71.0}"""),
            updatedAt = "2026-12-17T00:00:00Z",
            deletedAt = null,
            recipe = null
        )
        val foodJsonStr = defaultJson.encodeToString(clearedFoodDto)
        assertTrue(foodJsonStr.contains("\"household_id\":null"))
        assertTrue(foodJsonStr.contains("\"brand\":null"))
        assertTrue(foodJsonStr.contains("\"recipe\":null"))

        val clearedGoalDto = DayGoalDto(
            id = "g-clear",
            userId = "u1",
            dayKey = "2026-12-17"
        )
        val goalJsonStr = defaultJson.encodeToString(clearedGoalDto)
        assertTrue(goalJsonStr.contains("\"intent\":null"))
        assertTrue(goalJsonStr.contains("\"target_kcal\":null"))
        assertTrue(goalJsonStr.contains("\"incomplete\":false"))

        // 3. MockSyncRemoteTransport upsertFoods replaces by id cleanly when unsharing/clearing recipe
        val remote = MockSyncRemoteTransport()
        val withRecipe = clearedFoodDto.copy(
            householdId = "hh-1",
            visibility = "household",
            recipe = defaultJson.parseToJsonElement("""{"steps":"Cook"}""")
        )
        remote.upsertFoods(listOf(withRecipe))
        remote.upsertFoods(listOf(clearedFoodDto))
        assertEquals(1, remote.remoteFoods.size)
        assertNull(remote.remoteFoods[0].recipe)
        assertNull(remote.remoteFoods[0].householdId)

        // 4. Local-user staple IDs migrate to signed-in user UUID cleanly
        val km = KeystoreManager(context, FakeSharedPreferences())
        km.setFoodStaple("local-user", "usda-egg-whole", true)
        val authRepo = AuthRepository(km, roomDb) { null }
        authRepo.migrateLocalUserDataIfNeeded("real-uuid-789")
        assertTrue(km.getStapleFoodIds("real-uuid-789").contains("usda-egg-whole"))
        assertFalse(km.getStapleFoodIds("local-user").contains("usda-egg-whole"))
    }
}

private class MockSyncRemoteTransport : SyncRemoteTransport {
    val remoteEvents = mutableListOf<LedgerEventDto>()
    val remoteFoods = mutableListOf<FoodDto>()
    val remoteWeights = mutableListOf<WeightDto>()
    val remoteGoals = mutableListOf<DayGoalDto>()
    val remoteTargets = mutableListOf<PhaseTargetDto>()
    var failOnPageOffset: Long? = null

    override suspend fun fetchHouseholdId(userId: String): String = "hh-1"
    override suspend fun upsertPhaseTargets(dtos: List<PhaseTargetDto>) { remoteTargets.addAll(dtos) }
    override suspend fun upsertFoods(dtos: List<FoodDto>) {
        for (d in dtos) {
            remoteFoods.removeAll { it.id == d.id }
            remoteFoods.add(d)
        }
    }
    override suspend fun upsertWeights(dtos: List<WeightDto>) {
        for (d in dtos) {
            remoteWeights.removeAll { it.userId == d.userId && it.dayKey == d.dayKey }
            remoteWeights.add(d)
        }
    }
    override suspend fun upsertDayGoals(dtos: List<DayGoalDto>) {
        for (d in dtos) {
            remoteGoals.removeAll { it.userId == d.userId && it.dayKey == d.dayKey }
            remoteGoals.add(d)
        }
    }
    override suspend fun insertLedgerEventsIdempotent(dtos: List<LedgerEventDto>) {
        for (d in dtos) if (remoteEvents.none { it.eventId == d.eventId }) remoteEvents.add(d)
    }

    override suspend fun pullLedgerEventsPage(userId: String, offset: Long, limit: Long): List<LedgerEventDto> {
        if (failOnPageOffset == offset) throw RuntimeException("Simulated network drop at offset $offset")
        return remoteEvents.filter { it.userId == userId }.drop(offset.toInt()).take(limit.toInt())
    }

    override suspend fun pullPrivateFoodsPage(userId: String, offset: Long, limit: Long): List<FoodDto> =
        remoteFoods.filter { it.ownerUserId == userId }.drop(offset.toInt()).take(limit.toInt())

    override suspend fun pullHouseholdFoodsPage(householdId: String, offset: Long, limit: Long): List<FoodDto> =
        remoteFoods.filter { it.householdId == householdId && it.visibility == "household" }.drop(offset.toInt()).take(limit.toInt())

    override suspend fun pullWeightsPage(userId: String, offset: Long, limit: Long): List<WeightDto> =
        remoteWeights.filter { it.userId == userId }.drop(offset.toInt()).take(limit.toInt())

    override suspend fun pullDayGoalsPage(userId: String, offset: Long, limit: Long): List<DayGoalDto> =
        remoteGoals.filter { it.userId == userId }.drop(offset.toInt()).take(limit.toInt())

    override suspend fun pullPhaseTargetsPage(userId: String, offset: Long, limit: Long): List<PhaseTargetDto> =
        remoteTargets.filter { it.userId == userId }.drop(offset.toInt()).take(limit.toInt())
}
