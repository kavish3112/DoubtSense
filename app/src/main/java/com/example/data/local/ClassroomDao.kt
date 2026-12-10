package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.AggregatedDoubt
import com.example.data.model.ClassroomSession
import kotlinx.coroutines.flow.Flow

@Dao
interface ClassroomDao {
    @Query("SELECT * FROM classroom_sessions ORDER BY startedAt DESC")
    fun observeAllClassroomSessions(): Flow<List<ClassroomSession>>

    @Query("SELECT * FROM classroom_sessions ORDER BY startedAt DESC LIMIT 1")
    fun observeLatestClassroomSession(): Flow<ClassroomSession?>

    @Query("SELECT * FROM classroom_sessions ORDER BY startedAt DESC LIMIT 1")
    suspend fun getLatestClassroomSessionOnce(): ClassroomSession?

    @Query("SELECT * FROM classroom_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: Long): ClassroomSession?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: ClassroomSession): Long

    @Update
    suspend fun updateSession(session: ClassroomSession)

    @Query("SELECT * FROM aggregated_doubts WHERE classroomSessionId = :sessionId ORDER BY occurrenceCount DESC, lastUpdatedAt DESC")
    fun observeAggregatedDoubtsForSession(sessionId: Long): Flow<List<AggregatedDoubt>>

    @Query("SELECT * FROM aggregated_doubts WHERE classroomSessionId = :sessionId ORDER BY occurrenceCount DESC, lastUpdatedAt DESC")
    suspend fun getAggregatedDoubtsOnce(sessionId: Long): List<AggregatedDoubt>

    @Query("SELECT * FROM aggregated_doubts WHERE classroomSessionId = :sessionId AND conceptId = :conceptId LIMIT 1")
    suspend fun findAggregatedByConcept(sessionId: Long, conceptId: String): AggregatedDoubt?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAggregatedDoubt(item: AggregatedDoubt): Long

    @Query("DELETE FROM aggregated_doubts WHERE classroomSessionId = :sessionId")
    suspend fun deleteDoubtsForSession(sessionId: Long)

    @Query("DELETE FROM classroom_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: Long)

    @Query("DELETE FROM aggregated_doubts")
    suspend fun clearAllAggregatedDoubts()

    @Query("DELETE FROM classroom_sessions")
    suspend fun clearAllClassroomSessions()
}
