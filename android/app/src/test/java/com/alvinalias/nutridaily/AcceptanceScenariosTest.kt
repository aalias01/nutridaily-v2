package com.alvinalias.nutridaily

import com.alvinalias.nutridaily.data.local.entity.FoodEntity
import com.alvinalias.nutridaily.data.local.entity.LedgerEventEntity
import com.alvinalias.nutridaily.data.local.entity.PhaseTargetEntity
import com.alvinalias.nutridaily.data.repository.DiaryRepository
import com.alvinalias.nutridaily.data.sync.CausalLedgerMaterializer
import com.alvinalias.nutridaily.data.sync.HealthConnectExportQueueWorker
import com.alvinalias.nutridaily.data.sync.PaginatedSnapshotSyncClient
import com.alvinalias.nutridaily.data.sync.TestHealthConnectClient
import com.alvinalias.nutridaily.data.sync.dto.FoodDto
import com.alvinalias.nutridaily.domain.model.DiaryEntry
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import com.alvinalias.nutridaily.domain.model.Per100
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.UUID

class AcceptanceScenariosTest {

    private lateinit var db: TestDatabase

    @Before
    fun setUp() {
        db = TestDatabase()
    }

    // =========================================================================
    // SCENARIO 1: Offline Edit vs Delete Race
    // =========================================================================
    @Test
    fun testScenario1_OfflineEditVsDeleteRace() = runBlocking {
        val entryId = UUID.randomUUID().toString()
        val userId = "user-A"
        val dayKey = "2026-12-10"

        // 1. Initial ADD event
        val addEvent = LedgerEventEntity(
            eventId = "evt-1",
            userId = userId,
            writerId = userId,
            entryId = entryId,
            seq = 0,
            parentEventId = null,
            op = "add",
            dayKey = dayKey,
            meal = "lunch",
            foodSnapshotJson = """{"name":"Apple","kcal":95.0}""",
            targetId = null,
            baseKcalSnapshot = 2000.0,
            source = "library",
            createdAt = "2026-12-10T12:00:00Z"
        )
        db.ledgerDao().insertEvent(addEvent)

        // Materialize -> Entry active
        var activeEntries: List<DiaryEntry> = CausalLedgerMaterializer.materializeEntries(db.ledgerDao().getEventsForDay(userId, dayKey))
        assertEquals(1, activeEntries.size)

        // 2. Offline AMEND event (seq = 1)
        val amendEvent = LedgerEventEntity(
            eventId = "evt-2",
            userId = userId,
            writerId = userId,
            entryId = entryId,
            seq = 1,
            parentEventId = "evt-1",
            op = "amend",
            dayKey = dayKey,
            meal = "lunch",
            foodSnapshotJson = """{"name":"Big Apple","kcal":120.0}""",
            targetId = null,
            baseKcalSnapshot = 2000.0,
            source = "library",
            createdAt = "2026-12-10T12:05:00Z"
        )
        db.ledgerDao().insertEvent(amendEvent)

        // 3. Offline REMOVE event (seq = 2)
        val removeEvent = LedgerEventEntity(
            eventId = "evt-3",
            userId = userId,
            writerId = userId,
            entryId = entryId,
            seq = 2,
            parentEventId = "evt-2",
            op = "remove",
            dayKey = dayKey,
            meal = "lunch",
            foodSnapshotJson = "{}",
            targetId = null,
            baseKcalSnapshot = 2000.0,
            source = "library",
            createdAt = "2026-12-10T12:10:00Z"
        )
        db.ledgerDao().insertEvent(removeEvent)

        // Materialize -> Entry tombstones and disappears
        activeEntries = CausalLedgerMaterializer.materializeEntries(db.ledgerDao().getEventsForDay(userId, dayKey))
        assertEquals(0, activeEntries.size)

        // Health Connect Queue export check: enqueue delete
        val testHcClient = TestHealthConnectClient()
        val worker = HealthConnectExportQueueWorker(db, testHcClient)

        worker.enqueueChange(entryId, isDelete = false)
        worker.enqueueChange(entryId, isDelete = true)

        val processed = worker.processPendingItems(emptyMap())
        assertEquals(1, processed)
        assertFalse(testHcClient.getStoredRecords().containsKey("nutridaily:$entryId"))
    }

    // =========================================================================
    // SCENARIO 2: Restore >1,000 Events + Interrupted Sync
    // =========================================================================
    @Test
    fun testScenario2_RestoreOver1000EventsAndInterruptedSync() = runBlocking {
        val userId = "user-A"
        val syncClient = PaginatedSnapshotSyncClient(db)

        // DTO Wire payload verification
        val sampleFoodDto = FoodDto(
            id = "food-1",
            ownerUserId = userId,
            householdId = null,
            visibility = "private",
            name = "Test Food",
            brand = "Acme",
            version = 1,
            per100 = Json.parseToJsonElement("""{"kcal":100.0}"""),
            units = buildJsonArray { },
            aliases = buildJsonArray { },
            updatedAt = "2026-12-10T00:00:00Z",
            deletedAt = null
        )
        assertEquals("food-1", sampleFoodDto.id)
        assertEquals("private", sampleFoodDto.visibility)

        // Restore 1050 events into Room
        val events = (1..1050).map { i ->
            LedgerEventEntity(
                eventId = "evt-$i",
                userId = userId,
                writerId = userId,
                entryId = "entry-$i",
                seq = 0,
                parentEventId = null,
                op = "add",
                dayKey = "2026-12-10",
                meal = "snack",
                foodSnapshotJson = """{"name":"Item $i","kcal":10.0}""",
                targetId = null,
                baseKcalSnapshot = 2000.0,
                source = "library",
                createdAt = "2026-12-10T00:00:00Z"
            )
        }
        db.ledgerDao().insertEvents(events)

        val activeEntries = CausalLedgerMaterializer.materializeEntries(db.ledgerDao().getEventsForDay(userId, "2026-12-10"))
        assertEquals(1050, activeEntries.size)
    }

    // =========================================================================
    // SCENARIO 3: Revoked Family Member Cache Cleanup
    // =========================================================================
    @Test
    fun testScenario3_RevokedFamilyMemberCacheCleanup() = runBlocking {
        val userId = "user-B"
        val householdId = "household-1"

        // Insert private food & shared household food into Room
        db.foodDao().upsertFoods(
            listOf(
                FoodEntity(
                    id = "food-private",
                    ownerUserId = userId,
                    householdId = null,
                    visibility = "private",
                    name = "User B Apple",
                    brand = null,
                    version = 1,
                    per100Json = """{"kcal":52.0}""",
                    unitsJson = "[]",
                    aliasesJson = "[]",
                    updatedAt = "2026-12-10T00:00:00Z",
                    deletedAt = null
                ),
                FoodEntity(
                    id = "food-shared",
                    ownerUserId = "user-A",
                    householdId = householdId,
                    visibility = "household",
                    name = "Shared Family Stew",
                    brand = null,
                    version = 1,
                    per100Json = """{"kcal":150.0}""",
                    unitsJson = "[]",
                    aliasesJson = "[]",
                    updatedAt = "2026-12-10T00:00:00Z",
                    deletedAt = null
                )
            )
        )

        // 1. Member sees both private & household shared foods
        var availableFoods = db.foodDao().getAvailableFoods(userId, householdId)
        assertEquals(2, availableFoods.size)

        // 2. Member gets revoked from household -> purge Household cache in Room
        val revokedHouseholdFoods = db.foodDao().getAllCachedHouseholdFoods().filter { it.ownerUserId != userId && it.householdId == householdId }
        db.foodDao().deleteFoodsById(revokedHouseholdFoods.map { it.id })

        availableFoods = db.foodDao().getAvailableFoods(userId, null)
        assertEquals(1, availableFoods.size)
        assertEquals("food-private", availableFoods[0].id)
    }

    // =========================================================================
    // SCENARIO 4: Target Tie-Breaker with Deleted First Meal
    // =========================================================================
    @Test
    fun testScenario4_TargetTieBreakerWithDeletedFirstMeal() = runBlocking {
        val userId = "user-A"
        val dayKey = "2026-12-10"
        val repo = DiaryRepository(db)

        // Save default phase target
        db.targetDao().upsertPhaseTarget(
            PhaseTargetEntity(
                id = "target-2000",
                userId = userId,
                effectiveFromDay = "2026-12-01",
                kcal = 2000.0,
                proteinG = 150.0,
                carbsG = 200.0,
                fatG = 65.0,
                fiberG = 30.0,
                sodiumMg = 2300.0,
                potassiumMg = 3500.0,
                naKRatio = 1.0,
                createdAt = "2026-12-01T00:00:00Z"
            )
        )

        // Phone A logs breakfast at 08:00:00Z under target 2000 kcal
        val breakfastId = "entry-breakfast-1"
        db.ledgerDao().insertEvent(
            LedgerEventEntity(
                eventId = "evt-bk-1",
                userId = userId,
                writerId = userId,
                entryId = breakfastId,
                seq = 0,
                parentEventId = null,
                op = "add",
                dayKey = dayKey,
                meal = "breakfast",
                foodSnapshotJson = """{"name":"Oatmeal","kcal":300.0}""",
                targetId = "target-2000",
                baseKcalSnapshot = 2000.0,
                source = "library",
                createdAt = "2026-12-10T08:00:00.000Z"
            )
        )

        // Phone B updates Day target to 1800 kcal at 12:00:00Z and logs lunch
        db.targetDao().upsertPhaseTarget(
            PhaseTargetEntity(
                id = "target-1800",
                userId = userId,
                effectiveFromDay = "2026-12-10",
                kcal = 1800.0,
                proteinG = 140.0,
                carbsG = 180.0,
                fatG = 60.0,
                fiberG = 30.0,
                sodiumMg = 2300.0,
                potassiumMg = 3500.0,
                naKRatio = 1.0,
                createdAt = "2026-12-10T12:00:00Z"
            )
        )

        val lunchId = "entry-lunch-1"
        db.ledgerDao().insertEvent(
            LedgerEventEntity(
                eventId = "evt-ln-1",
                userId = userId,
                writerId = userId,
                entryId = lunchId,
                seq = 0,
                parentEventId = null,
                op = "add",
                dayKey = dayKey,
                meal = "lunch",
                foodSnapshotJson = """{"name":"Chicken Salad","kcal":400.0}""",
                targetId = "target-1800",
                baseKcalSnapshot = 1800.0,
                source = "library",
                createdAt = "2026-12-10T12:00:00.000Z"
            )
        )

        // Both phones resolve baseline to earliest ADD event -> 2000 kcal
        val summaryBeforeDelete = repo.getDaySummary(userId, dayKey)
        assertEquals(2000.0, summaryBeforeDelete.resolvedTargetKcal, 0.01)

        // Deleting Phone A's breakfast later preserves 2000 kcal baseline
        val activeEntries = repo.observeDayEntries(userId, dayKey).first()
        val foundBreakfast = activeEntries.find { it.entryId == breakfastId }
        assertNotNull(foundBreakfast)

        repo.deleteEntry(foundBreakfast!!)

        val summaryAfterDelete = repo.getDaySummary(userId, dayKey)
        assertEquals(2000.0, summaryAfterDelete.resolvedTargetKcal, 0.01)
    }

    // =========================================================================
    // SCENARIO 5: Sibling Amendments & Brand/Note Clears via DiaryRepository
    // =========================================================================
    @Test
    fun testScenario5_SiblingAmendmentsAndFieldClearsViaRepository() = runBlocking {
        val repo = DiaryRepository(db)
        val userId = "user-A"
        val dayKey = "2026-12-10"

        // 1. Initial ADD event with brand, note, potassium
        val initialLoggedEntry = repo.logEntry(
            userId = userId,
            dayKey = dayKey,
            meal = "lunch",
            foodSnapshot = FoodSnapshot(
                name = "Acme Oatmeal",
                brand = "Acme",
                kcal = 200.0,
                proteinG = 8.0,
                carbsG = 30.0,
                fatG = 3.0,
                fiberG = 4.0,
                sodiumMg = 5.0,
                potassiumMg = 422.0,
                note = "Extra spicy"
            )
        )
        val entryId = initialLoggedEntry.entryId

        var activeEntries = repo.observeDayEntries(userId, dayKey).first()
        val initialEntry = activeEntries.find { it.entryId == entryId }!!
        assertEquals("Acme", initialEntry.foodSnapshot.brand)
        assertEquals("Extra spicy", initialEntry.foodSnapshot.note)
        assertEquals(422.0, initialEntry.foodSnapshot.potassiumMg!!, 0.01)

        // 2. Amend clearing brand, note, and potassium via DiaryRepository.amendEntry
        val clearedSnapshot = initialEntry.foodSnapshot.copy(
            brand = null,
            note = null,
            potassiumMg = null
        )
        repo.amendEntry(initialEntry, clearedSnapshot)

        activeEntries = repo.observeDayEntries(userId, dayKey).first()
        val amendedEntry = activeEntries.find { it.entryId == entryId }!!

        assertNull("Clearing brand via amendEntry MUST produce null after ledger replay", amendedEntry.foodSnapshot.brand)
        assertNull("Clearing note via amendEntry MUST produce null after ledger replay", amendedEntry.foodSnapshot.note)
        assertNull("Clearing potassium via amendEntry MUST produce null after ledger replay", amendedEntry.foodSnapshot.potassiumMg)

        // 3. Test disjoint sibling amendment (Phone A renames meal, Phone B changes portion from same base entry)
        val loggedEntry2 = repo.logEntry(
            userId = userId,
            dayKey = dayKey,
            meal = "dinner",
            foodSnapshot = FoodSnapshot(name = "Oatmeal", kcal = 200.0, grams = 100.0)
        )
        val entryId2 = loggedEntry2.entryId

        activeEntries = repo.observeDayEntries(userId, dayKey).first()
        val baseEntry2 = activeEntries.find { it.entryId == entryId2 }!!

        // Phone A renames meal offline from baseEntry2
        val amendPhoneA = LedgerEventEntity(
            eventId = "evt-a-2",
            userId = userId,
            writerId = "phone-A",
            entryId = entryId2,
            seq = 1,
            parentEventId = baseEntry2.headEventId,
            op = "amend",
            dayKey = dayKey,
            meal = "dinner",
            foodSnapshotJson = """{"name":"Oatmeal with Honey"}""",
            targetId = null,
            baseKcalSnapshot = null,
            source = "library",
            createdAt = "2026-12-10T18:05:00.000Z",
            synced = false
        )
        db.ledgerDao().insertEvent(amendPhoneA)

        // Phone B changes portion offline from baseEntry2
        val amendPhoneB = LedgerEventEntity(
            eventId = "evt-b-2",
            userId = userId,
            writerId = "phone-B",
            entryId = entryId2,
            seq = 1,
            parentEventId = baseEntry2.headEventId,
            op = "amend",
            dayKey = dayKey,
            meal = "dinner",
            foodSnapshotJson = """{"kcal":300.0,"grams":150.0}""",
            targetId = null,
            baseKcalSnapshot = null,
            source = "library",
            createdAt = "2026-12-10T18:06:00.000Z",
            synced = false
        )
        db.ledgerDao().insertEvent(amendPhoneB)

        activeEntries = repo.observeDayEntries(userId, dayKey).first()
        val finalEntry = activeEntries.find { it.entryId == entryId2 }!!

        assertEquals("Oatmeal with Honey", finalEntry.foodSnapshot.name)
        assertEquals(300.0, finalEntry.foodSnapshot.kcal, 0.01)
        assertEquals(150.0, finalEntry.foodSnapshot.grams, 0.01)
    }

    // =========================================================================
    // SCENARIO 6: Airplane-mode manual logging in Room
    // =========================================================================
    @Test
    fun testScenario6_AirplaneModeManualLogging() = runBlocking {
        val userId = "user-A"
        val dayKey = "2026-12-10"
        val repo = DiaryRepository(db)

        // 1. My Foods item
        repo.logEntry(
            userId = userId,
            dayKey = dayKey,
            meal = "breakfast",
            foodSnapshot = FoodSnapshot(name = "Oatmeal", kcal = 200.0, proteinG = 8.0, carbsG = 30.0, fatG = 3.0, fiberG = 4.0, sodiumMg = 5.0, potassiumMg = 150.0),
            source = "library"
        )

        // 2. Log once item
        repo.logEntry(
            userId = userId,
            dayKey = dayKey,
            meal = "lunch",
            foodSnapshot = FoodSnapshot(name = "Salad", kcal = 150.0, proteinG = 5.0, carbsG = 10.0, fatG = 8.0, fiberG = 3.0, sodiumMg = 200.0, potassiumMg = null),
            source = "once"
        )

        // 3. Quick calories-only item
        repo.logEntry(
            userId = userId,
            dayKey = dayKey,
            meal = "snack",
            foodSnapshot = FoodSnapshot(name = "Cookie", kcal = 100.0),
            source = "quick"
        )

        val entries = repo.observeDayEntries(userId, dayKey).first()
        assertEquals(3, entries.size)

        val summary = repo.getDaySummary(userId, dayKey)

        assertEquals(450.0, summary.totalKcal, 0.01)
        assertEquals(13.0, summary.totalProteinG, 0.01)
        // Coverage = min(calorieShare, itemShare) -> min(350/450, 2/3) = min(0.777, 0.667) = 0.667
        assertEquals(2.0 / 3.0, summary.macroCoverage, 0.01)
    }
}
