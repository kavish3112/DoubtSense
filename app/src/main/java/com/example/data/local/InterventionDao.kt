package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.InterventionHistory
import kotlinx.coroutines.flow.Flow

@Dao
interface InterventionDao {
    @Query("SELECT * FROM intervention_history ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentInterventions(limit: Int = 100): Flow<List<InterventionHistory>>

    @Query("SELECT * FROM intervention_history ORDER BY timestamp DESC")
    suspend fun getAllInterventionsOnce(): List<InterventionHistory>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIntervention(item: InterventionHistory): Long

    @Query("UPDATE intervention_history SET wasHelpful = :helpful WHERE id = :id")
    suspend fun updateHelpful(id: Long, helpful: Boolean)

    @Query("DELETE FROM intervention_history")
    suspend fun clearAllInterventions()
}
