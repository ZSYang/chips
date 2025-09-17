package com.lcurase.chips.util.com.lcurase.chips.data

// data/User.kt
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class User(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val avatarUrl: String = "https://ui-avatars.com/api/?name=$name",
    var personalScore: Int = 0,
    var spent: Int = 0,
    var reclaimed: Int = 0,
    var logs: String = "" // 简单用字符串存日志，实际可用外键表
)