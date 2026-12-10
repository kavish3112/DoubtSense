package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.AssessmentResult
import kotlinx.coroutines.flow.Flow

@Dao
interface AssessmentDao {
    @Query("SELECT * FROM assessment_results ORDER BY evaluatedAt DESC LIMIT :limit")
    fun observeRecentResults(limit: Int = 50): Flow<List<AssessmentResult>>

    @Query("SELECT * FROM assessment_results ORDER BY evaluatedAt DESC")
    suspend fun getAllResultsOnce(): List<AssessmentResult>

    @Query("SELECT * FROM assessment_results WHERE conceptId = :conceptId ORDER BY evaluatedAt DESC")
    suspend fun getResultsForConceptOnce(conceptId: String): List<AssessmentResult>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertResult(result: AssessmentResult): Long

    @Query("DELETE FROM assessment_results")
    suspend fun clearAllResults()
}
