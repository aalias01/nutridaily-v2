package com.alvinalias.nutridaily

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.alvinalias.nutridaily.data.keystore.KeystoreManager
import com.alvinalias.nutridaily.data.local.NutriDailyDatabase
import com.alvinalias.nutridaily.data.local.entity.PhaseTargetEntity
import com.alvinalias.nutridaily.data.repository.DiaryRepository
import com.alvinalias.nutridaily.data.repository.InsightsRepository
import com.alvinalias.nutridaily.data.repository.WeightRepository
import com.alvinalias.nutridaily.domain.model.FoodSnapshot
import com.alvinalias.nutridaily.domain.util.TimeUtil
import com.alvinalias.nutridaily.ui.viewmodel.InsightsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class Phase2InsightsTest {

    private lateinit var context: Context
    private lateinit var roomDb: NutriDailyDatabase
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        roomDb = Room.inMemoryDatabaseBuilder(context, NutriDailyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        roomDb.close()
        Dispatchers.resetMain()
    }

    @Test
    fun testInsightsRepositoryRoomIntegrationIncompleteExclusionAndEmptyFoodWeightChart() = runBlocking {
        val diary = DiaryRepository(roomDb)
        val weightRepo = WeightRepository(roomDb)
        val insightsRepo = InsightsRepository(roomDb)
        val today = "2026-12-17"

        // User 1: 15 days of food + steady downward weights, with 1 marked incomplete day excluded
        for (offset in 15 downTo 1) {
            val day = TimeUtil.addDays(today, -offset.toLong())
            diary.logEntry(
                userId = "u1",
                dayKey = day,
                meal = "lunch",
                foodSnapshot = FoodSnapshot(
                    name = "Standard Day",
                    kcal = 2000.0,
                    proteinG = 150.0,
                    carbsG = 200.0,
                    fatG = 65.0,
                    fiberG = 32.0,
                    sodiumMg = 1900.0,
                    potassiumMg = 3800.0
                ),
                source = "library"
            )
            weightRepo.recordWeight("u1", day, 80.0 - 0.05 * (15 - offset))
        }
        diary.setDayIncomplete(userId = "u1", dayKey = TimeUtil.addDays(today, -2), incomplete = true)

        val snap = insightsRepo.loadInsights(userId = "u1", rangeDays = 14, todayKey = today, weightUnit = "kg")
        assertTrue(snap.hasAnyWeightData)
        assertTrue(snap.hasAnyFoodData)
        assertNotNull(snap.score.score)
        assertNotNull(snap.tdeeEstimate.tdee)
        assertTrue(snap.tdeeEstimate.tdee!! > 2100.0)
        // Marked incomplete day excluded from logged count in TDEE
        assertEquals(12, snap.tdeeEstimate.loggedDays)
        assertNotNull(snap.summary.naKRatioAvg)
        assertTrue(snap.summary.naKRatioAvg!! < 1.0)

        // User 2: Weigh-ins only, zero food logs -> Weight chart stays visible while TDEE gates honestly
        weightRepo.recordWeight("u2", TimeUtil.addDays(today, -5), 72.0)
        weightRepo.recordWeight("u2", TimeUtil.addDays(today, -1), 71.6)
        val weightOnlySnap = insightsRepo.loadInsights(userId = "u2", rangeDays = 14, todayKey = today, weightUnit = "kg")
        assertTrue(weightOnlySnap.hasAnyWeightData)
        assertFalse(weightOnlySnap.hasAnyFoodData)
        assertNull(weightOnlySnap.tdeeEstimate.tdee)
        assertTrue(weightOnlySnap.tdeeEstimate.reason.isNotBlank())
    }

    @Test
    fun testInsightsViewModelRangeSwitchingWeightUnitAndPhaseComparison() = runBlocking {
        val diary = DiaryRepository(roomDb)
        val weightRepo = WeightRepository(roomDb)
        val insightsRepo = InsightsRepository(roomDb)
        val km = KeystoreManager(object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = FakeSharedPreferences()
        }, FakeSharedPreferences())
        km.saveWeightUnit("lbs")

        val today = "2026-12-17"
        roomDb.targetDao().upsertPhaseTargets(
            listOf(
                PhaseTargetEntity(
                    id = "pt-1",
                    userId = "u1",
                    effectiveFromDay = "2026-12-01",
                    kcal = 2200.0,
                    proteinG = 150.0,
                    carbsG = 230.0,
                    fatG = 70.0,
                    fiberG = 30.0,
                    sodiumMg = 2300.0,
                    potassiumMg = 3510.0,
                    naKRatio = 1.0,
                    createdAt = "2026-12-01T00:00:00Z"
                ),
                PhaseTargetEntity(
                    id = "pt-2",
                    userId = "u1",
                    effectiveFromDay = "2026-12-10",
                    kcal = 1900.0,
                    proteinG = 150.0,
                    carbsG = 180.0,
                    fatG = 60.0,
                    fiberG = 30.0,
                    sodiumMg = 2300.0,
                    potassiumMg = 3510.0,
                    naKRatio = 1.0,
                    createdAt = "2026-12-10T00:00:00Z"
                )
            )
        )

        for (offset in 15 downTo 1) {
            val day = TimeUtil.addDays(today, -offset.toLong())
            diary.logEntry(
                userId = "u1",
                dayKey = day,
                meal = "lunch",
                foodSnapshot = FoodSnapshot("Day", kcal = 1900.0, proteinG = 150.0, carbsG = 185.0, fatG = 62.0, fiberG = 30.0),
                source = "library"
            )
            weightRepo.recordWeight("u1", day, 79.5 - 0.04 * (15 - offset))
        }

        val vm = InsightsViewModel(
            insightsRepository = insightsRepo,
            userId = "u1",
            keystoreManager = km,
            todayProvider = { today }
        )
        vm.loadInsightsSync()

        val s14 = vm.uiState.value.snapshot
        assertNotNull(s14)
        assertEquals("lbs", s14!!.weightUnit)
        assertTrue(s14.previousComparisonLabel.startsWith("Prior phase"))
        assertTrue(s14.comparisonRows.any { it.label.contains("lbs/wk") })

        vm.selectRange(30)
        assertEquals(30, vm.uiState.value.selectedRangeDays)
        val deadline = System.currentTimeMillis() + 2000
        while (vm.uiState.value.snapshot?.rangeDays != 30 && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(20)
        }
        assertEquals(30, vm.uiState.value.snapshot?.rangeDays)
    }

    @Test
    fun testQuickLogWidgetAndDuplicateSameDayPhaseRevisions() = runBlocking {
        // Verify AppWidget RemoteViews builder constructs widget layout & PendingIntents cleanly
        val views = com.alvinalias.nutridaily.ui.widget.QuickLogWidgetProvider.buildRemoteViews(context)
        assertEquals(R.layout.widget_quick_log, views.layoutId)

        // Two same-day revisions (pt-2a & pt-2b) share effectiveFromDay="2026-12-10"; prior phase is still pt-1 ("Prior phase (9d)")
        roomDb.targetDao().upsertPhaseTargets(
            listOf(
                PhaseTargetEntity(
                    id = "pt-1", userId = "u2", effectiveFromDay = "2026-12-01",
                    kcal = 2200.0, proteinG = 150.0, carbsG = 220.0, fatG = 70.0, fiberG = 30.0,
                    sodiumMg = 2300.0, potassiumMg = 3510.0, naKRatio = 1.0, createdAt = "2026-12-01T00:00:00Z"
                ),
                PhaseTargetEntity(
                    id = "pt-2a", userId = "u2", effectiveFromDay = "2026-12-10",
                    kcal = 1950.0, proteinG = 150.0, carbsG = 180.0, fatG = 62.0, fiberG = 30.0,
                    sodiumMg = 2300.0, potassiumMg = 3510.0, naKRatio = 1.0, createdAt = "2026-12-10T08:00:00Z"
                ),
                PhaseTargetEntity(
                    id = "pt-2b", userId = "u2", effectiveFromDay = "2026-12-10",
                    kcal = 1900.0, proteinG = 150.0, carbsG = 175.0, fatG = 60.0, fiberG = 30.0,
                    sodiumMg = 2300.0, potassiumMg = 3510.0, naKRatio = 1.0, createdAt = "2026-12-10T09:00:00Z"
                )
            )
        )
        val snap = InsightsRepository(roomDb).loadInsights(userId = "u2", rangeDays = 14, todayKey = "2026-12-17")
        assertEquals("Prior phase (9d)", snap.previousComparisonLabel)
    }
}
