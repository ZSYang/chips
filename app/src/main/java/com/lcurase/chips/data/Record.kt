package com.lcurase.chips.util.com.lcurase.chips.data

// data/User.kt
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "logs")
data class Record(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: Long,
    var spent: Int = 0,
    var total: Int = 0,
    val timestamp: Long = System.currentTimeMillis(), // 时间戳
    val logMessage: String
)