package com.alvinalias.nutridaily

import com.alvinalias.nutridaily.data.local.NutriDailyDatabase
import com.alvinalias.nutridaily.data.local.dao.FoodDao
import com.alvinalias.nutridaily.data.local.dao.GoalDao
import com.alvinalias.nutridaily.data.local.dao.HcSyncDao
import com.alvinalias.nutridaily.data.local.dao.LedgerDao
import com.alvinalias.nutridaily.data.local.dao.TargetDao
import com.alvinalias.nutridaily.data.local.dao.WeightDao

class TestDatabase(
    private val fakeLedgerDao: FakeLedgerDao = FakeLedgerDao(),
    private val fakeFoodDao: FakeFoodDao = FakeFoodDao(),
    private val fakeWeightDao: FakeWeightDao = FakeWeightDao(),
    private val fakeGoalDao: FakeGoalDao = FakeGoalDao(),
    private val fakeTargetDao: FakeTargetDao = FakeTargetDao(),
    private val fakeHcSyncDao: FakeHcSyncDao = FakeHcSyncDao()
) : NutriDailyDatabase() {

    override fun ledgerDao(): LedgerDao = fakeLedgerDao
    override fun foodDao(): FoodDao = fakeFoodDao
    override fun weightDao(): WeightDao = fakeWeightDao
    override fun goalDao(): GoalDao = fakeGoalDao
    override fun targetDao(): TargetDao = fakeTargetDao
    override fun hcSyncDao(): HcSyncDao = fakeHcSyncDao

    override fun createOpenHelper(config: androidx.room.DatabaseConfiguration): androidx.sqlite.db.SupportSQLiteOpenHelper {
        throw UnsupportedOperationException("In-memory test database DAO mock")
    }

    override fun createInvalidationTracker(): androidx.room.InvalidationTracker {
        val db = this
        val tables = arrayOf("ledger_events", "foods", "weights", "day_goals", "phase_targets", "hc_sync_queue")
        return object : androidx.room.InvalidationTracker(db, *tables) {}
    }

    override fun clearAllTables() {}
}
