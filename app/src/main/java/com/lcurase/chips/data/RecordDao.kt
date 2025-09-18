package com.lcurase.chips.util.com.lcurase.chips.data

// data/UserDao.kt
import androidx.room.*

data class LogWithUserInfo(
    val id: Long,
    val userId: Int,
    val spent: Int,
    val userName: String,
    val userAvatar: String,
    val total: Int,
    val personalScore: Int,
    val timestamp: Long,
    val logMessage: String
)

@Dao
interface RecordDao {
    @Query("SELECT * FROM logs")
    suspend fun getLogs(): List<Record>

    @Query("SELECT * FROM logs ORDER BY timestamp DESC LIMIT 500")
    fun getRecentLogs(): List<Record>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: Record): Long

    @Query("DELETE FROM logs WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("DELETE FROM logs")
    suspend fun deleteLogs()

    // 查询 logs + users 信息，通过 JOIN
    @Query("""
        SELECT 
            r.id AS id,
            r.uid AS userId,
            r.spent AS spent,
            r.total AS total,
            r.timestamp AS timestamp,
            r.logMessage AS logMessage,
            u.name AS userName,
            u.avatarUrl AS userAvatar,
            u.personalScore AS personalScore
        FROM logs r
        INNER JOIN users u ON r.uid = u.id
        ORDER BY r.id DESC 
        LIMIT :limit
    """)
    suspend fun getRecentLogsWithUserInfo(limit: Int = 500): List<LogWithUserInfo>
}