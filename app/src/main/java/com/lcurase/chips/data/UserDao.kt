package com.lcurase.chips.util.com.lcurase.chips.data

// data/UserDao.kt
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users")
    fun getAllUsers(): Flow<List<User>>

    @Query("SELECT * FROM users")
    suspend fun getUsersSync(): List<User>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(user: User): Long

    @Update
    suspend fun update(user: User)

    @Query("DELETE FROM users WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM users WHERE id = :id")
    suspend fun getUserById(id: Long): User?

    @Query("DELETE FROM users")
    suspend fun deleteUsers()

    @Query("DELETE FROM users WHERE name = :name AND personalScore = :personalScore AND borrowScore = :borrowScore")
    suspend fun deleteByNameAndScores(name: String, personalScore: Int, borrowScore: Int): Int
}