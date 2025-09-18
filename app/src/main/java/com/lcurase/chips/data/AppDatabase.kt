package com.lcurase.chips.util.com.lcurase.chips.data

// data/AppDatabase.kt
import android.content.Context
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [User::class, Record::class],
    version = 1,
    exportSchema = false // 👈 关闭导出
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun recordDao(): RecordDao
    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getUserDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = androidx.room.Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "poker_db"
                ).fallbackToDestructiveMigrationOnDowngrade().build()
                INSTANCE = instance
                instance
            }
        }
    }
}