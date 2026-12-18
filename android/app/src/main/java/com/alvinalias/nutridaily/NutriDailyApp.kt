package com.alvinalias.nutridaily

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import com.alvinalias.nutridaily.data.keystore.KeystoreManager
import com.alvinalias.nutridaily.data.local.NutriDailyDatabase
import com.alvinalias.nutridaily.data.repository.DiaryRepository
import com.alvinalias.nutridaily.data.repository.FoodRepository
import com.alvinalias.nutridaily.data.repository.GeminiRepository
import com.alvinalias.nutridaily.data.repository.InsightsRepository
import com.alvinalias.nutridaily.data.repository.WeightRepository
import com.alvinalias.nutridaily.data.supabase.AuthRepository
import com.alvinalias.nutridaily.data.supabase.HouseholdRepository
import com.alvinalias.nutridaily.data.supabase.SupabaseClientManager
import com.alvinalias.nutridaily.data.sync.CloudSyncWorker
import com.alvinalias.nutridaily.data.sync.HealthConnectExportQueueWorker
import com.alvinalias.nutridaily.data.sync.PaginatedSnapshotSyncClient
import com.alvinalias.nutridaily.data.sync.RealHealthConnectClientAdapter
import com.alvinalias.nutridaily.ui.viewmodel.GeminiLoggerViewModel
import com.alvinalias.nutridaily.ui.viewmodel.InsightsViewModel
import com.alvinalias.nutridaily.ui.viewmodel.MyFoodsViewModel
import com.alvinalias.nutridaily.ui.viewmodel.SettingsViewModel
import com.alvinalias.nutridaily.ui.viewmodel.TodayViewModel

class NutriDailyApp : Application() {

    lateinit var database: NutriDailyDatabase
        private set
    lateinit var keystoreManager: KeystoreManager
        private set
    lateinit var authRepository: AuthRepository
        private set
    lateinit var householdRepository: HouseholdRepository
        private set
    lateinit var hcWorker: HealthConnectExportQueueWorker
        private set
    lateinit var diaryRepository: DiaryRepository
        private set
    lateinit var foodRepository: FoodRepository
        private set
    lateinit var weightRepository: WeightRepository
        private set
    lateinit var geminiRepository: GeminiRepository
        private set
    lateinit var insightsRepository: InsightsRepository
        private set
    lateinit var syncClient: PaginatedSnapshotSyncClient
        private set

    val viewModelFactory: ViewModelProvider.Factory by lazy {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(TodayViewModel::class.java) ->
                        TodayViewModel(
                            diaryRepository = diaryRepository,
                            weightRepository = weightRepository,
                            foodRepository = foodRepository,
                            userIdFlow = authRepository.currentUserIdFlow,
                            keystoreManager = keystoreManager,
                            onTargetsMutated = { CloudSyncWorker.enqueueImmediate(applicationContext) }
                        ) as T
                    modelClass.isAssignableFrom(MyFoodsViewModel::class.java) ->
                        MyFoodsViewModel(
                            foodRepository = foodRepository,
                            diaryRepository = diaryRepository,
                            userIdFlow = authRepository.currentUserIdFlow,
                            householdIdProvider = { keystoreManager.getActiveHouseholdId() },
                            keystoreManager = keystoreManager,
                            onFoodsMutated = { CloudSyncWorker.enqueueImmediate(applicationContext) }
                        ) as T
                    modelClass.isAssignableFrom(GeminiLoggerViewModel::class.java) ->
                        GeminiLoggerViewModel(
                            geminiRepository = geminiRepository,
                            diaryRepository = diaryRepository,
                            foodRepository = foodRepository,
                            userIdFlow = authRepository.currentUserIdFlow,
                            householdIdProvider = { keystoreManager.getActiveHouseholdId() }
                        ) as T
                    modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
                        SettingsViewModel(
                            keystoreManager = keystoreManager,
                            authRepository = authRepository,
                            householdRepository = householdRepository,
                            diaryRepository = diaryRepository,
                            onTargetsMutated = { CloudSyncWorker.enqueueImmediate(applicationContext) }
                        ) as T
                    modelClass.isAssignableFrom(InsightsViewModel::class.java) ->
                        InsightsViewModel(
                            insightsRepository = insightsRepository,
                            userIdFlow = authRepository.currentUserIdFlow,
                            keystoreManager = keystoreManager
                        ) as T
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        keystoreManager = KeystoreManager(applicationContext)

        if (BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()) {
            SupabaseClientManager.initialize(
                url = BuildConfig.SUPABASE_URL,
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                keystoreManager = keystoreManager
            )
        }

        database = Room.databaseBuilder(
            applicationContext,
            NutriDailyDatabase::class.java,
            "nutridaily_v2.db"
        ).addMigrations(NutriDailyDatabase.MIGRATION_2_3)
            .fallbackToDestructiveMigration()
            .build()

        val realHcAdapter = RealHealthConnectClientAdapter(applicationContext)
        hcWorker = HealthConnectExportQueueWorker(database, realHcAdapter, keystoreManager)
        diaryRepository = DiaryRepository(database, hcWorker)
        foodRepository = FoodRepository(database)
        weightRepository = WeightRepository(database)
        authRepository = AuthRepository(keystoreManager, database)
        householdRepository = HouseholdRepository(keystoreManager)
        geminiRepository = GeminiRepository()
        insightsRepository = InsightsRepository(database)
        syncClient = PaginatedSnapshotSyncClient(
            db = database,
            supabase = SupabaseClientManager.getClient(),
            keystoreManager = keystoreManager,
            hcWorker = hcWorker
        )
        CloudSyncWorker.scheduleDaily(applicationContext)
    }
}
