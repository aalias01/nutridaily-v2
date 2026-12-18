package com.alvinalias.nutridaily.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.alvinalias.nutridaily.data.local.dao.FoodDao
import com.alvinalias.nutridaily.data.local.dao.GoalDao
import com.alvinalias.nutridaily.data.local.dao.HcSyncDao
import com.alvinalias.nutridaily.data.local.dao.LedgerDao
import com.alvinalias.nutridaily.data.local.dao.TargetDao
import com.alvinalias.nutridaily.data.local.dao.WeightDao
import com.alvinalias.nutridaily.data.local.entity.DayGoalEntity
import com.alvinalias.nutridaily.data.local.entity.FoodEntity
import com.alvinalias.nutridaily.data.local.entity.HcSyncQueueEntity
import com.alvinalias.nutridaily.data.local.entity.LedgerEventEntity
import com.alvinalias.nutridaily.data.local.entity.PhaseTargetEntity
import com.alvinalias.nutridaily.data.local.entity.WeightEntity

@Database(
    entities = [
        LedgerEventEntity::class,
        FoodEntity::class,
        WeightEntity::class,
        DayGoalEntity::class,
        PhaseTargetEntity::class,
        HcSyncQueueEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class NutriDailyDatabase : RoomDatabase() {
    abstract fun ledgerDao(): LedgerDao
    abstract fun foodDao(): FoodDao
    abstract fun weightDao(): WeightDao
    abstract fun goalDao(): GoalDao
    abstract fun targetDao(): TargetDao
    abstract fun hcSyncDao(): HcSyncDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE foods ADD COLUMN recipeJson TEXT")
            }
        }
    }
}
