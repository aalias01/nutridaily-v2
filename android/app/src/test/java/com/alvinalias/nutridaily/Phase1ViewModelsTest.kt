package com.alvinalias.nutridaily

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.alvinalias.nutridaily.data.keystore.KeystoreManager
import com.alvinalias.nutridaily.data.local.entity.LedgerEventEntity
import com.alvinalias.nutridaily.data.repository.DiaryRepository
import com.alvinalias.nutridaily.data.repository.FoodRepository
import com.alvinalias.nutridaily.data.repository.GeminiRepository
import com.alvinalias.nutridaily.data.repository.WeightRepository
import com.alvinalias.nutridaily.data.supabase.AuthRepository
import com.alvinalias.nutridaily.data.sync.CausalLedgerMaterializer
import com.alvinalias.nutridaily.data.sync.HealthConnectExportQueueWorker
import com.alvinalias.nutridaily.data.sync.TestHealthConnectClient
import com.alvinalias.nutridaily.domain.math.NutritionMath
import com.alvinalias.nutridaily.domain.model.DayStatus
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import com.alvinalias.nutridaily.domain.model.Per100
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alvinalias.nutridaily.ui.viewmodel.GeminiLoggerViewModel
import com.alvinalias.nutridaily.ui.viewmodel.MyFoodsViewModel
import com.alvinalias.nutridaily.ui.viewmodel.SettingsViewModel
import com.alvinalias.nutridaily.ui.viewmodel.TodayViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Phase1ViewModelsTest {

    private lateinit var db: TestDatabase
    private val trackedViewModels = mutableListOf<ViewModel>()

    private fun <T : ViewModel> track(vm: T): T = vm.also { trackedViewModels.add(it) }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = TestDatabase()
    }

    @After
    fun tearDown() = runBlocking {
        trackedViewModels.forEach { vm ->
            vm.viewModelScope.coroutineContext[Job]?.cancelAndJoin()
        }
        trackedViewModels.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun testTodayViewModelDateNavigationAndFastDayGuard() = runBlocking {
        val diaryRepo = DiaryRepository(db)
        val weightRepo = WeightRepository(db)
        val viewModel = track(TodayViewModel(diaryRepo, weightRepo, userId = "user-A"))

        // Log entry on today's diary
        val state = viewModel.uiState.value
        diaryRepo.logEntry(
            userId = "user-A",
            dayKey = state.selectedDayKey,
            meal = "lunch",
            foodSnapshot = FoodSnapshot(name = "Oatmeal", kcal = 300.0, proteinG = 10.0, carbsG = 50.0, fatG = 5.0, fiberG = 6.0)
        )

        // Test Fast Day 0 kcal target guard in DaySummary
        val fastSummary = NutritionMath.calculateDaySummary(
            dayKey = state.selectedDayKey,
            entries = emptyList(),
            resolvedTargetKcal = 0.0,
            resolvedTargetId = null,
            declaredFast = true
        )

        assertEquals(DayStatus.FAST, fastSummary.status)
        assertEquals(0.0, fastSummary.resolvedTargetKcal, 0.01)

        // Select previous day
        viewModel.selectPreviousDay()
        val prevDayState = viewModel.uiState.value
        assertFalse(prevDayState.isToday)

        // Select next day (returns to today)
        viewModel.selectNextDay()
        val todayState = viewModel.uiState.value
        assertTrue(todayState.isToday)
    }

    @Test
    fun testMyFoodsViewModelFilteringAndDuplicate() = runBlocking {
        val fakePrefs = FakeSharedPreferences()
        val keystoreManager = KeystoreManager(ApplicationProviderContext(), fakePrefs)
        val foodRepo = FoodRepository(db)

        // Create private and household foods
        val apple = foodRepo.saveFood("user-A", null, "Private Apple", null, Per100(kcal = 52.0), "private")
        val stew = foodRepo.saveFood("user-A", "household-1", "Family Stew", null, Per100(kcal = 150.0), "household")

        val viewModel = track(
            MyFoodsViewModel(
                foodRepository = foodRepo,
                userId = "user-A",
                householdId = "household-1",
                keystoreManager = keystoreManager
            )
        )
        viewModel.loadFoodsSync()

        val allState = viewModel.uiState.value
        assertEquals(2, allState.filteredFoods.size)
        assertFalse(allState.isLoading)

        // Filter private
        viewModel.setFilterVisibility("private")
        assertEquals(1, viewModel.uiState.value.filteredFoods.size)
        assertEquals("Private Apple", viewModel.uiState.value.filteredFoods[0].name)

        // Star Apple as a Staple and verify sorting + Staples filter + TodayViewModel refreshStaples
        viewModel.toggleStaple(apple)
        assertTrue(keystoreManager.getStapleFoodIds("user-A").contains(apple.id))
        viewModel.setFilterVisibility("staples")
        assertEquals(1, viewModel.uiState.value.filteredFoods.size)
        assertEquals(apple.id, viewModel.uiState.value.filteredFoods[0].id)

        viewModel.setFilterVisibility("all")
        assertEquals(apple.id, viewModel.uiState.value.filteredFoods[0].id)
        assertTrue(viewModel.uiState.value.filteredFoods.any { it.id == stew.id })

        val todayVm = track(
            TodayViewModel(
                diaryRepository = DiaryRepository(db),
                weightRepository = WeightRepository(db),
                foodRepository = foodRepo,
                userIdFlow = kotlinx.coroutines.flow.MutableStateFlow("user-A"),
                keystoreManager = keystoreManager
            )
        )
        todayVm.refreshStaples()
        val deadline = System.currentTimeMillis() + 2000
        while (todayVm.uiState.value.stapleFoods.isEmpty() && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(20)
        }
        assertEquals(listOf(apple.id), todayVm.uiState.value.stapleFoods.map { it.id })

        todayVm.setWeightUnit("lbs")
        assertEquals("lbs", keystoreManager.getWeightUnit())
        assertEquals("lbs", todayVm.uiState.value.weightUnit)

        // Search query
        viewModel.setFilterVisibility("all")
        viewModel.setSearchQuery("Stew")
        assertEquals(1, viewModel.uiState.value.filteredFoods.size)
        assertEquals("Family Stew", viewModel.uiState.value.filteredFoods[0].name)
    }

    @Test
    fun testSettingsViewModelPersistedTogglesAndAuthState() = runBlocking {
        val fakePrefs = FakeSharedPreferences()
        val keystoreManager = KeystoreManager(ApplicationProviderContext(), fakePrefs)
        val authRepo = AuthRepository(keystoreManager)

        val viewModel = track(SettingsViewModel(keystoreManager, authRepo))

        // Test HC opt-in toggle persistence
        viewModel.setHealthConnectOptIn(true)
        assertTrue(keystoreManager.isHealthConnectOptedIn())
        assertTrue(viewModel.uiState.value.isHealthConnectOptedIn)

        // Test sync progress & transient notification state
        viewModel.setSyncing(true)
        viewModel.setSyncMessage("Syncing with cloud...")
        assertTrue(viewModel.uiState.value.isSyncing)
        assertEquals("Syncing with cloud...", viewModel.uiState.value.syncMessage)

        viewModel.setSyncing(false)
        viewModel.notifySyncResult("Sync complete: 3 events, 2 foods", autoDismissMs = 0L)
        assertFalse(viewModel.uiState.value.isSyncing)
        assertEquals("Sync complete: 3 events, 2 foods", viewModel.uiState.value.syncMessage)
        assertEquals(1L, viewModel.uiState.value.syncNoticeId)
    }

    @Test
    fun testPhaseTargetsPersistApplyTodayTomorrowAndHistoryInSettingsAndToday() = runBlocking {
        val fakePrefs = FakeSharedPreferences()
        val keystoreManager = KeystoreManager(ApplicationProviderContext(), fakePrefs)
        val authRepo = AuthRepository(keystoreManager, supabaseClientProvider = { null })
        val diaryRepo = DiaryRepository(db)
        val weightRepo = WeightRepository(db)
        val userId = authRepo.getCurrentUserId()
        val today = com.alvinalias.nutridaily.domain.util.TimeUtil.todayLocalDayKey()
        val tomorrow = com.alvinalias.nutridaily.domain.util.TimeUtil.addDays(today, 1)

        // Log breakfast on today first (creates add event under default 2000 kcal)
        diaryRepo.logEntry(
            userId = userId,
            dayKey = today,
            meal = "breakfast",
            foodSnapshot = FoodSnapshot(name = "Eggs", kcal = 220.0, grams = 140.0),
            source = "library"
        )

        var targetMutatedCount = 0
        val settingsVm = track(
            SettingsViewModel(
                keystoreManager = keystoreManager,
                authRepository = authRepo,
                diaryRepository = diaryRepo,
                onTargetsMutated = { targetMutatedCount++ }
            )
        )
        val todayVm = track(
            TodayViewModel(
                diaryRepository = diaryRepo,
                weightRepository = weightRepo,
                userIdFlow = authRepo.currentUserIdFlow,
                keystoreManager = keystoreManager,
                onTargetsMutated = { targetMutatedCount++ }
            )
        )

        // Apply Today overrides today even though breakfast was already logged
        var savedCallbackFired = false
        settingsVm.savePhaseTarget(
            kcal = 1750.0,
            proteinG = 145.0,
            carbsG = 160.0,
            fatG = 55.0,
            fiberG = 28.0,
            sodiumMg = 2100.0,
            potassiumMg = 3510.0,
            applyToday = true,
            onSaved = { savedCallbackFired = true }
        )
        val applyDeadline = System.currentTimeMillis() + 2000
        while ((!savedCallbackFired || settingsVm.uiState.value.activeTodayTarget?.kcal != 1750.0) &&
            System.currentTimeMillis() < applyDeadline
        ) {
            kotlinx.coroutines.delay(20)
        }
        assertTrue(savedCallbackFired)
        assertEquals(1750.0, settingsVm.uiState.value.activeTodayTarget!!.kcal, 0.01)
        assertNull(settingsVm.uiState.value.upcomingTarget)
        assertEquals(1, settingsVm.uiState.value.phaseTargetHistory.size)

        todayVm.refreshCurrentDay()
        val todayDeadline = System.currentTimeMillis() + 2000
        while ((todayVm.uiState.value.daySummary?.resolvedTargetKcal != 1750.0) &&
            System.currentTimeMillis() < todayDeadline
        ) {
            kotlinx.coroutines.delay(20)
        }
        assertEquals(1750.0, todayVm.uiState.value.daySummary!!.resolvedTargetKcal, 0.01)
        assertEquals(145.0, todayVm.uiState.value.phaseTarget!!.proteinG, 0.01)
        assertTrue(todayVm.uiState.value.hasAddEventsToday)

        // Start Tomorrow schedules tomorrow while preserving active today 1750 and populating upcomingTarget
        todayVm.savePhaseTarget(
            kcal = 1900.0,
            proteinG = 155.0,
            carbsG = 190.0,
            fatG = 60.0,
            fiberG = 32.0,
            sodiumMg = 2200.0,
            potassiumMg = 3600.0,
            applyToday = false
        )
        val tomorrowDeadline = System.currentTimeMillis() + 2000
        while ((todayVm.uiState.value.upcomingPhaseTarget?.kcal != 1900.0) &&
            System.currentTimeMillis() < tomorrowDeadline
        ) {
            kotlinx.coroutines.delay(20)
        }
        assertEquals(1750.0, todayVm.uiState.value.daySummary!!.resolvedTargetKcal, 0.01)
        assertEquals(tomorrow, todayVm.uiState.value.upcomingPhaseTarget!!.effectiveFromDay)
        assertEquals(1900.0, todayVm.uiState.value.upcomingPhaseTarget!!.kcal, 0.01)
        assertEquals(2, todayVm.uiState.value.phaseTargetHistory.size)
        assertEquals(2, targetMutatedCount)
    }

    @Test
    fun testHealthConnectExportQueueWorkerGating() = runBlocking {
        val fakePrefs = FakeSharedPreferences()
        val keystoreManager = KeystoreManager(ApplicationProviderContext(), fakePrefs)
        val testHcClient = TestHealthConnectClient()

        // 1. Opted OUT -> worker returns 0 processed items
        keystoreManager.saveHealthConnectOptIn(false)
        val workerOptOut = HealthConnectExportQueueWorker(db, testHcClient, keystoreManager)
        workerOptOut.enqueueChange("entry-hc-1", isDelete = false)

        val processedOptOut = workerOptOut.processPendingItems(emptyMap())
        assertEquals(0, processedOptOut)

        // 2. Opted IN -> worker processes pending items
        keystoreManager.saveHealthConnectOptIn(true)
        val workerOptIn = HealthConnectExportQueueWorker(db, testHcClient, keystoreManager)

        // Log entry in Room
        val addEvent = LedgerEventEntity(
            eventId = "evt-hc-1",
            userId = "user-A",
            writerId = "user-A",
            entryId = "entry-hc-1",
            seq = 0,
            parentEventId = null,
            op = "add",
            dayKey = "2026-12-10",
            meal = "lunch",
            foodSnapshotJson = """{"name":"Oatmeal","kcal":200.0}""",
            targetId = null,
            baseKcalSnapshot = 2000.0,
            source = "library",
            createdAt = "2026-12-10T12:00:00Z"
        )
        db.ledgerDao().insertEvent(addEvent)

        val activeEntries = CausalLedgerMaterializer.materializeEntries(listOf(addEvent)).associateBy { entry -> entry.entryId }
        val processedOptIn = workerOptIn.processPendingItems(activeEntries)
        assertEquals(1, processedOptIn)
        assertEquals(1L, testHcClient.getStoredRecords()["nutridaily:entry-hc-1"])
    }

    @Test
    fun testDiaryLogTriggersHealthConnectExportWhenOptedIn() = runBlocking {
        val fakePrefs = FakeSharedPreferences()
        val keystoreManager = KeystoreManager(ApplicationProviderContext(), fakePrefs)
        keystoreManager.saveHealthConnectOptIn(true)

        val testHcClient = TestHealthConnectClient()
        val hcWorker = HealthConnectExportQueueWorker(db, testHcClient, keystoreManager)
        val diaryRepo = DiaryRepository(db, hcWorker)

        val createdEntry = diaryRepo.logEntry(
            userId = "user-A",
            dayKey = "2026-12-12",
            meal = "dinner",
            foodSnapshot = FoodSnapshot(name = "Grilled Salmon", kcal = 420.0, proteinG = 40.0),
            source = "once"
        )

        val activeEntries = diaryRepo.observeDayEntries("user-A", "2026-12-12").first()
        hcWorker.processPendingItems(activeEntries.associateBy { it.entryId })

        assertEquals(1L, testHcClient.getStoredRecords()["nutridaily:${createdEntry.entryId}"])
    }

    @Test
    fun testReactiveUserIdSwitchingAndDayStatusPersistence() = runBlocking {
        val diaryRepo = DiaryRepository(db)
        val weightRepo = WeightRepository(db)
        val userIdFlow = MutableStateFlow("local-user")
        val viewModel = track(TodayViewModel(diaryRepo, weightRepo, userIdFlow))

        val dayKey = viewModel.uiState.value.selectedDayKey
        diaryRepo.logEntry("user-real-uuid", dayKey, "breakfast", FoodSnapshot(name = "Eggs", kcal = 210.0))

        // Initially on local-user -> 0 entries
        assertEquals(0, viewModel.uiState.value.activeEntries.size)

        // Switch active userId reactively (simulating Email OTP sign-in)
        userIdFlow.value = "user-real-uuid"
        val loadedState = withTimeout(2000) {
            viewModel.uiState.first { it.activeEntries.size == 1 }
        }
        assertEquals("Eggs", loadedState.activeEntries[0].foodSnapshot.name)

        // Set Incomplete status and verify getDaySummary honors incomplete = true
        viewModel.setDayStatus(DayStatus.INCOMPLETE)
        val incompleteState = withTimeout(2000) {
            viewModel.uiState.first { it.daySummary?.status == DayStatus.INCOMPLETE }
        }
        assertEquals(DayStatus.INCOMPLETE, incompleteState.daySummary?.status)

        // Clearing back to Normal before declaring Fast confirms 0 kcal baseline persists;
        // if Fast + Incomplete coexist, INCOMPLETE wins per domain_math_and_contracts.md §4.
        viewModel.setDayStatus(DayStatus.NORMAL)
        withTimeout(2000) {
            viewModel.uiState.first { it.daySummary?.status == DayStatus.NORMAL }
        }
        viewModel.setDayStatus(DayStatus.FAST)
        val fastState = withTimeout(2000) {
            viewModel.uiState.first { it.daySummary?.status == DayStatus.FAST }
        }
        assertEquals(0.0, fastState.daySummary?.resolvedTargetKcal ?: -1.0, 0.001)
    }

    @Test
    fun testQuickEntryExcludedFromMacroCoverage() {
        val quickEntry = com.alvinalias.nutridaily.domain.model.DiaryEntry(
            entryId = "q1",
            userId = "u1",
            writerId = "u1",
            dayKey = "2026-12-13",
            meal = "snack",
            foodSnapshot = FoodSnapshot(name = "Quick snack", kcal = 250.0, proteinG = 10.0, carbsG = 20.0, fatG = 10.0, fiberG = 3.0),
            source = "quick",
            createdAt = "2026-12-13T15:00:00Z"
        )
        val summary = NutritionMath.calculateDaySummary(
            dayKey = "2026-12-13",
            entries = listOf(quickEntry),
            resolvedTargetKcal = 2000.0,
            resolvedTargetId = null
        )
        assertEquals(0.0, summary.macroCoverage, 0.001)
    }

    @Test
    fun testGeminiPastedJsonValidation() = runBlocking {
        val fakePrefs = FakeSharedPreferences()
        val keystoreManager = KeystoreManager(ApplicationProviderContext(), fakePrefs)
        val geminiRepo = GeminiRepository()
        val diaryRepo = DiaryRepository(db)
        val foodRepo = FoodRepository(db)

        val viewModel = track(GeminiLoggerViewModel(geminiRepo, diaryRepo, foodRepo, userId = "user-A"))

        viewModel.parsePastedJsonDraft(
            """
            ```json
            {"mode":"once","name":"Dal Rice","kcal":480.0,"proteinG":16.0,"carbsG":75.0,"fatG":10.0}
            ```
            """.trimIndent()
        )

        val draft = viewModel.uiState.value.draft
        assertNotNull(draft)
        assertEquals("Dal Rice", draft?.name)
        assertEquals(480.0, draft?.kcal ?: 0.0, 0.01)

        // Verify universal conversational Web prompt covers all scenarios + cooked weight inclusion, & Save-Only (no Today log)
        viewModel.prepareAddFoodMode()
        viewModel.setPromptText("500g chicken, 2 tbsp olive oil")
        viewModel.setCookedWeightGrams("720")
        val universalPrompt = viewModel.buildWebFallbackPrompt()
        assertTrue(universalPrompt.contains("Finished cooked weight: 720.0g"))
        assertTrue(universalPrompt.contains("library_recipe"))
        assertTrue(universalPrompt.contains("\"mode\":\"once\""))
        assertTrue(universalPrompt.contains("3 short clarifying questions"))

        viewModel.setInputIntent("restaurant")
        val restaurantPrompt = viewModel.buildWebFallbackPrompt()
        assertTrue(restaurantPrompt.contains("3 short clarifying questions"))
        assertTrue(restaurantPrompt.contains("library_recipe"))
        assertTrue(restaurantPrompt.contains("\"mode\":\"once\""))

        viewModel.parsePastedJsonDraft(
            """{"mode":"library_recipe","name":"Home Chicken Curry","per100":{"kcal":180.0,"proteinG":18.0,"carbsG":4.0,"fatG":10.0},"pieceGrams":150.0,"recipe":{"ingredients":["500g chicken thighs","2 tbsp oil"],"steps":"Simmer 20 min","cookedWeightG":720.0,"notes":"Medium spice"}}"""
        )
        var savedCallback = false
        var loggedCallback = true
        viewModel.confirmLogEntry(
            dayKey = "2026-12-17",
            saveToMyFoods = true,
            logToDiary = false,
            onComplete = { saved, logged ->
                savedCallback = saved
                loggedCallback = logged
            }
        )
        val deadline = System.currentTimeMillis() + 2000
        while (!viewModel.uiState.value.isLoggedSuccess && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(20)
        }
        assertTrue(savedCallback)
        assertFalse(loggedCallback)
        assertEquals(0, diaryRepo.observeDayEntries("user-A", "2026-12-17").first().size)
        val foods = foodRepo.getAvailableFoods("user-A", null)
        val curryFood = foods.firstOrNull { it.name == "Home Chicken Curry" }
        assertNotNull(curryFood)
        assertEquals(150.0, curryFood!!.pieceGrams() ?: 0.0, 0.01)
        assertEquals(listOf("500g chicken thighs", "2 tbsp oil"), curryFood.recipe?.ingredients)
        assertEquals("Simmer 20 min", curryFood.recipe?.steps)
        assertEquals(720.0, curryFood.recipe?.cookedWeightG ?: 0.0, 0.01)
        assertEquals("Medium spice", curryFood.recipe?.notes)

        // Verify optional piece unit weight round-trips through FoodRepository
        val savedChapati = foodRepo.saveFood(
            userId = "user-A",
            householdId = null,
            name = "Whole Wheat Chapati",
            brand = null,
            per100 = Per100(kcal = 297.0, proteinG = 9.8),
            units = listOf("piece:40.0")
        )
        assertEquals(40.0, savedChapati.pieceGrams() ?: 0.0, 0.01)

        // Verify duplicate-food detection prompts Update Existing instead of silently creating duplicates
        viewModel.parsePastedJsonDraft(
            """{"mode":"library_recipe","name":"Home Chicken Curry","per100":{"kcal":195.0,"proteinG":19.0,"carbsG":4.0,"fatG":11.0}}"""
        )
        var resolvedSaved = false
        viewModel.confirmLogEntry(
            dayKey = "2026-12-17",
            saveToMyFoods = true,
            logToDiary = false,
            onComplete = { saved, _ -> resolvedSaved = saved }
        )
        val dupDeadline = System.currentTimeMillis() + 2000
        while (viewModel.uiState.value.duplicateCandidate == null && System.currentTimeMillis() < dupDeadline) {
            kotlinx.coroutines.delay(20)
        }
        assertEquals("Home Chicken Curry", viewModel.uiState.value.duplicateCandidate?.name)
        assertTrue(viewModel.uiState.value.duplicateOwnedByMe)

        viewModel.resolveDuplicateChoice(updateExisting = true)
        val updateDeadline = System.currentTimeMillis() + 2000
        while (!resolvedSaved && System.currentTimeMillis() < updateDeadline) {
            kotlinx.coroutines.delay(20)
        }
        assertTrue(resolvedSaved)
        val curries = foodRepo.getAvailableFoods("user-A", null).filter { it.name == "Home Chicken Curry" }
        assertEquals(1, curries.size)
        assertEquals(195.0, curries[0].per100.kcal, 0.01)

        // Verify MyFoodsViewModel duplicate check finds owned foods cleanly
        val myFoodsVm = track(MyFoodsViewModel(foodRepo, userId = "user-A"))
        val mfDeadline = System.currentTimeMillis() + 2000
        while (myFoodsVm.uiState.value.isLoading && System.currentTimeMillis() < mfDeadline) {
            kotlinx.coroutines.delay(20)
        }
        val mfMatches = myFoodsVm.findDuplicates("Whole Wheat Chapati")
        assertTrue(mfMatches.any { it.id == savedChapati.id })
    }

    @Test
    fun testGeminiLoggerEditedDraftPersistsOnSaveAndLog() = runBlocking {
        val geminiRepo = GeminiRepository()
        val diaryRepo = DiaryRepository(db)
        val foodRepo = FoodRepository(db)
        val viewModel = track(GeminiLoggerViewModel(geminiRepo, diaryRepo, foodRepo, userId = "user-A"))

        // 1. Parse initial JSON draft
        viewModel.parsePastedJsonDraft("""{"mode":"library_recipe","name":"Original Dish","per100":{"kcal":100.0}}""")

        // 2. Edit draft details (change name, calories, macros, piece weight)
        viewModel.updateDraftDetails(
            name = "Edited Special Dish",
            kcal = 220.0,
            proteinG = 25.0,
            carbsG = 15.0,
            fatG = 8.0,
            fiberG = 3.0,
            sodiumMg = 350.0,
            potassiumMg = 450.0,
            pieceGrams = 60.0
        )

        // 3. Confirm save & log
        var savedCallback = false
        var loggedCallback = false
        viewModel.confirmLogEntry(
            dayKey = "2026-12-18",
            saveToMyFoods = true,
            logToDiary = true,
            onComplete = { saved, logged ->
                savedCallback = saved
                loggedCallback = logged
            }
        )

        val deadline = System.currentTimeMillis() + 2000
        while (!viewModel.uiState.value.isLoggedSuccess && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(20)
        }

        assertTrue(savedCallback)
        assertTrue(loggedCallback)

        // 4. Assert saved food in My Foods has the EDITED name and values
        val foods = foodRepo.getAvailableFoods("user-A", null)
        val savedFood = foods.firstOrNull { it.name == "Edited Special Dish" }
        assertNotNull("Saved food must exist with the EDITED name", savedFood)
        assertEquals(220.0, savedFood!!.per100.kcal, 0.01)
        assertEquals(25.0, savedFood.per100.proteinG ?: 0.0, 0.01)
        assertEquals(60.0, savedFood.pieceGrams() ?: 0.0, 0.01)

        // 5. Assert diary entry snapshot has the EDITED name
        val diaryEntries = diaryRepo.observeDayEntries("user-A", "2026-12-18").first()
        assertEquals(1, diaryEntries.size)
        assertEquals("Edited Special Dish", diaryEntries[0].foodSnapshot.name)
    }

    @Test
    fun testPhase2aUiPolishHelpersRestoreAliasAndClearDraft() = runBlocking {
        // 1. Member alias + theme mode save/trim/clear via SettingsViewModel + KeystoreManager
        val fakePrefs = FakeSharedPreferences()
        val keystoreManager = KeystoreManager(ApplicationProviderContext(), fakePrefs)
        val settingsVm = track(SettingsViewModel(keystoreManager, AuthRepository(keystoreManager)))
        assertEquals("system", settingsVm.uiState.value.themeMode)
        settingsVm.setThemeMode("dark")
        assertEquals("dark", keystoreManager.getThemeMode())
        assertEquals("dark", settingsVm.uiState.value.themeMode)
        settingsVm.setThemeMode("light")
        assertEquals("light", settingsVm.uiState.value.themeMode)
        settingsVm.setThemeMode("unknown")
        assertEquals("system", settingsVm.uiState.value.themeMode)

        settingsVm.setMemberAlias("member-123", "  Wife  ")
        assertEquals("Wife", keystoreManager.getMemberAlias("member-123"))
        assertEquals("Wife", settingsVm.uiState.value.memberAliases["member-123"])
        settingsVm.setMemberAlias("member-123", "   ")
        assertNull(keystoreManager.getMemberAlias("member-123"))
        assertFalse(settingsVm.uiState.value.memberAliases.containsKey("member-123"))

        // 2. TodayViewModel.selectToday() + restoreEntry() for Snackbar Undo + Health Connect re-export
        keystoreManager.saveHealthConnectOptIn(true)
        val testHcClient = TestHealthConnectClient()
        val hcWorker = HealthConnectExportQueueWorker(db, testHcClient, keystoreManager)
        val diaryRepo = DiaryRepository(db, hcWorker)
        val weightRepo = WeightRepository(db)
        val todayVm = track(TodayViewModel(diaryRepo, weightRepo, MutableStateFlow("user-A")))
        todayVm.selectPreviousDay()
        assertFalse(todayVm.uiState.value.isToday)
        todayVm.selectToday()
        assertTrue(todayVm.uiState.value.isToday)

        val dayKey = todayVm.uiState.value.selectedDayKey
        val created = diaryRepo.logEntry(
            userId = "user-A",
            dayKey = dayKey,
            meal = "breakfast",
            foodSnapshot = FoodSnapshot(name = "Idli", kcal = 180.0, proteinG = 6.0, carbsG = 36.0, fatG = 1.0),
            source = "library",
            targetId = "pt-target-9",
            baseKcalSnapshot = 1850.0,
            createdAt = "2026-12-17T08:15:00Z"
        )
        val beforeDelete = withTimeout(2000) {
            todayVm.uiState.first { it.activeEntries.size == 1 }
        }
        assertEquals("Idli", beforeDelete.activeEntries[0].foodSnapshot.name)

        todayVm.deleteEntry(created)
        withTimeout(2000) {
            todayVm.uiState.first { it.activeEntries.isEmpty() }
        }

        todayVm.restoreEntry(created)
        val restored = withTimeout(2000) {
            todayVm.uiState.first { it.activeEntries.size == 1 }
        }
        val restoredEntry = restored.activeEntries[0]
        assertEquals("Idli", restoredEntry.foodSnapshot.name)
        assertEquals("breakfast", restoredEntry.meal)
        assertEquals("pt-target-9", restoredEntry.targetId)
        assertEquals(1850.0, restoredEntry.baseKcalSnapshot ?: 0.0, 0.01)
        assertEquals("2026-12-17T08:15:00Z", restoredEntry.createdAt)
        assertTrue(db.ledgerDao().getUnsyncedEvents().any { it.eventId == restoredEntry.headEventId && !it.synced })
        hcWorker.processPendingItems(mapOf(restoredEntry.entryId to restoredEntry))
        assertEquals(1L, testHcClient.getStoredRecords()["nutridaily:${restoredEntry.entryId}"])

        // 3. GeminiLoggerViewModel.clearDraft()
        val foodRepo = FoodRepository(db)
        val geminiRepo = GeminiRepository()
        val loggerVm = track(GeminiLoggerViewModel(geminiRepo, diaryRepo, foodRepo, userId = "user-A"))
        loggerVm.parsePastedJsonDraft("""{"mode":"once","name":"Tea","kcal":45.0}""")
        assertNotNull(loggerVm.uiState.value.draft)
        loggerVm.clearDraft()
        assertNull(loggerVm.uiState.value.draft)

        // 4. PostgREST batch upsert regression guard: DTOs encode default meal="snack", source="library", and null fields
        val json = Json { ignoreUnknownKeys = true }
        val snackEntity = LedgerEventEntity(
            eventId = "ev-snack",
            userId = "user-A",
            writerId = "user-A",
            entryId = "entry-snack",
            seq = 0,
            parentEventId = null,
            op = "add",
            dayKey = dayKey,
            meal = "snack",
            foodSnapshotJson = """{"name":"Almonds","kcal":160.0}""",
            targetId = null,
            baseKcalSnapshot = null,
            source = "library",
            createdAt = "2026-12-17T16:00:00Z"
        )
        val encodedDto = json.encodeToString(
            com.alvinalias.nutridaily.data.sync.dto.LedgerEventDto.serializer(),
            com.alvinalias.nutridaily.data.sync.dto.LedgerEventDto.fromEntity(snackEntity, json)
        )
        assertTrue(encodedDto.contains("\"meal\":\"snack\""))
        assertTrue(encodedDto.contains("\"source\":\"library\""))
        assertTrue(encodedDto.contains("\"parent_event_id\":null"))
        assertTrue(encodedDto.contains("\"target_id\":null"))
        assertTrue(encodedDto.contains("\"base_kcal_snapshot\":null"))

        // 5. Separated Family Pool: excluded from All, member aliases synced, import-before-logging + sync trigger
        keystoreManager.saveMemberAlias("user-B", "Alex")
        val spouseFood = foodRepo.saveFood("user-B", "household-1", "Spouse Curry", null, Per100(kcal = 140.0), "household")
        var syncTriggeredCount = 0
        val poolVm = track(
            MyFoodsViewModel(
                foodRepository = foodRepo,
                diaryRepository = diaryRepo,
                userIdFlow = MutableStateFlow("user-A"),
                householdIdProvider = { "household-1" },
                keystoreManager = keystoreManager,
                onFoodsMutated = { syncTriggeredCount++ }
            )
        )
        poolVm.loadFoodsSync()
        assertTrue(poolVm.uiState.value.allFoods.any { it.id == spouseFood.id && it.visibility == "household" })
        assertEquals("Alex", poolVm.uiState.value.memberAliases["user-B"])
        // Other members' shared items stay excluded from "all" & cannot be starred directly or block owned duplicates
        assertTrue(poolVm.uiState.value.filteredFoods.none { it.id == spouseFood.id })
        assertTrue(poolVm.findDuplicates("Spouse Curry").isEmpty())
        poolVm.toggleStaple(spouseFood)
        assertFalse(keystoreManager.getStapleFoodIds("user-A").contains(spouseFood.id))

        poolVm.setFilterVisibility("household")
        assertTrue(poolVm.uiState.value.filteredFoods.any { it.id == spouseFood.id })

        poolVm.duplicateFood(spouseFood)
        val importedDeadline = System.currentTimeMillis() + 2000
        while (syncTriggeredCount < 1 && System.currentTimeMillis() < importedDeadline) {
            kotlinx.coroutines.delay(20)
        }
        assertEquals(1, syncTriggeredCount)
        val importedOwn = foodRepo.getAvailableFoods("user-A", "household-1")
            .filter { it.ownerUserId == "user-A" && it.name == "Spouse Curry" }
        assertEquals(1, importedOwn.size)
        assertEquals("private", importedOwn[0].visibility)
        assertTrue(poolVm.uiState.value.statusNotice?.contains("Imported") == true)
        assertTrue(poolVm.findDuplicates("Spouse Curry").any { it.id == importedOwn[0].id })

        val initialProv = importedOwn[0].importProvenance()
        assertNotNull(initialProv)
        assertEquals(spouseFood.id, initialProv!!.sourceFoodId)
        assertEquals("user-B", initialProv.sourceOwnerId)
        assertEquals(1, initialProv.importedVersion)
        assertFalse(initialProv.localModified)

        // Local edit marks copy as deviated from Family Pool
        foodRepo.updateFood(
            foodId = importedOwn[0].id,
            actingUserId = "user-A",
            name = "Spouse Curry",
            brand = null,
            per100 = Per100(kcal = 155.0),
            visibility = "private",
            householdId = null
        )
        val afterLocalEdit = foodRepo.getAvailableFoods("user-A", "household-1")
            .first { it.id == importedOwn[0].id }
        assertTrue(afterLocalEdit.importProvenance()!!.localModified)

        // Dismissing the '!' badge clears localModified and records acknowledged pool version while preserving local edits
        poolVm.dismissImportDeviation(importedOwn[0].id, 1)
        val dismissDeadline = System.currentTimeMillis() + 2000
        while ((syncTriggeredCount < 2 || foodRepo.getAvailableFoods("user-A", "household-1").first { it.id == importedOwn[0].id }.importProvenance()!!.localModified) &&
            System.currentTimeMillis() < dismissDeadline
        ) {
            kotlinx.coroutines.delay(20)
        }
        val afterDismiss = foodRepo.getAvailableFoods("user-A", "household-1").first { it.id == importedOwn[0].id }
        assertFalse(afterDismiss.importProvenance()!!.localModified)
        assertEquals(1, afterDismiss.importProvenance()!!.acknowledgedVersion)
        assertEquals(155.0, afterDismiss.per100.kcal, 0.01)

        // Owner updates Family Pool item (version bumps to 2), then user-A overwrites from pool cleanly
        val updatedPool = foodRepo.updateFood(
            foodId = spouseFood.id,
            actingUserId = "user-B",
            name = "Spouse Curry",
            brand = null,
            per100 = Per100(kcal = 165.0),
            visibility = "household",
            householdId = "household-1"
        ).getOrThrow()
        assertEquals(2, updatedPool.version)
        assertTrue(updatedPool.version > afterDismiss.importProvenance()!!.acknowledgedVersion)

        poolVm.overwriteImportedFromPool(importedOwn[0].id, updatedPool)
        val overwriteDeadline = System.currentTimeMillis() + 2000
        while ((syncTriggeredCount < 3 || foodRepo.getAvailableFoods("user-A", "household-1").first { it.id == importedOwn[0].id }.importProvenance()!!.importedVersion < 2) &&
            System.currentTimeMillis() < overwriteDeadline
        ) {
            kotlinx.coroutines.delay(20)
        }
        val overwritten = foodRepo.getAvailableFoods("user-A", "household-1").first { it.id == importedOwn[0].id }
        assertEquals(165.0, overwritten.per100.kcal, 0.01)
        assertEquals(2, overwritten.importProvenance()!!.importedVersion)
        assertEquals(2, overwritten.importProvenance()!!.acknowledgedVersion)
        assertFalse(overwritten.importProvenance()!!.localModified)

        // Second duplicate appends "(Copy)" since user-A already owns "Spouse Curry"
        poolVm.duplicateFood(spouseFood)
        val secondCopyDeadline = System.currentTimeMillis() + 2000
        while (syncTriggeredCount < 4 && System.currentTimeMillis() < secondCopyDeadline) {
            kotlinx.coroutines.delay(20)
        }
        val secondCopy = foodRepo.getAvailableFoods("user-A", "household-1")
            .filter { it.ownerUserId == "user-A" && it.name == "Spouse Curry (Copy)" }
        assertEquals(1, secondCopy.size)

        // Toggling own food to Family Pool emits notice and triggers sync
        poolVm.toggleVisibility(importedOwn[0])
        val toggleDeadline = System.currentTimeMillis() + 2000
        while (syncTriggeredCount < 5 && System.currentTimeMillis() < toggleDeadline) {
            kotlinx.coroutines.delay(20)
        }
        assertEquals(5, syncTriggeredCount)
        assertTrue(poolVm.uiState.value.statusNotice?.contains("Family Pool") == true)

        // Sharing when no household exists sets errorMessage, then dismissError / loadFoodsSync clears it
        val noHidVm = track(
            MyFoodsViewModel(
                foodRepository = foodRepo,
                diaryRepository = diaryRepo,
                userIdFlow = MutableStateFlow("user-C"),
                householdIdProvider = { null },
                keystoreManager = keystoreManager
            )
        )
        val userCFood = foodRepo.saveFood("user-C", null, "Solo Rice", null, Per100(kcal = 130.0), "private")
        noHidVm.loadFoodsSync()
        noHidVm.toggleVisibility(userCFood)
        assertTrue(noHidVm.uiState.value.errorMessage?.contains("Household") == true)
        noHidVm.loadFoodsSync()
        assertNull(noHidVm.uiState.value.errorMessage)
    }
}

class ApplicationProviderContext(base: Context? = null) : ContextWrapper(base) {
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences {
        return FakeSharedPreferences()
    }
}

class FakeSharedPreferences : SharedPreferences {
    private val map = mutableMapOf<String, String>()
    override fun getAll(): MutableMap<String, *> = map.toMutableMap()
    override fun getString(key: String?, defValue: String?): String? = map[key] ?: defValue
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = null
    override fun getInt(key: String?, defValue: Int): Int = defValue
    override fun getLong(key: String?, defValue: Long): Long = defValue
    override fun getFloat(key: String?, defValue: Float): Float = defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key]?.toBoolean() ?: defValue
    override fun contains(key: String?): Boolean = map.containsKey(key)
    override fun edit(): SharedPreferences.Editor = FakeEditor(map)
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

    class FakeEditor(private val map: MutableMap<String, String>) : SharedPreferences.Editor {
        override fun putString(key: String?, value: String?): SharedPreferences.Editor {
            if (key != null && value != null) map[key] = value
            return this
        }
        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this
        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = this
        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = this
        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = this
        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor {
            if (key != null) map[key] = value.toString()
            return this
        }
        override fun remove(key: String?): SharedPreferences.Editor { map.remove(key); return this }
        override fun clear(): SharedPreferences.Editor { map.clear(); return this }
        override fun commit(): Boolean = true
        override fun apply() {}
    }
}
