package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.ConceptMastery
import com.example.data.model.LearningEvidence
import kotlinx.coroutines.flow.Flow

@Dao
interface LearningProfileDao {
    @Query("SELECT * FROM concept_mastery ORDER BY needsRevision DESC, doubtCount DESC, lastDoubtTimestamp DESC")
    fun observeAllMastery(): Flow<List<ConceptMastery>>

    @Query("SELECT * FROM concept_mastery ORDER BY needsRevision DESC, doubtCount DESC, lastDoubtTimestamp DESC")
    suspend fun getAllMasteryOnce(): List<ConceptMastery>

    @Query("SELECT * FROM concept_mastery WHERE conceptId = :conceptId LIMIT 1")
    suspend fun getMasteryForConcept(conceptId: String): ConceptMastery?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMastery(mastery: ConceptMastery)

    @Query("SELECT * FROM learning_evidence ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentEvidence(limit: Int = 100): Flow<List<LearningEvidence>>

    @Query("SELECT * FROM learning_evidence ORDER BY timestamp DESC")
    suspend fun getAllEvidenceOnce(): List<LearningEvidence>

    @Query("SELECT * FROM learning_evidence WHERE conceptId = :conceptId ORDER BY timestamp DESC")
    suspend fun getEvidenceForConcept(conceptId: String): List<LearningEvidence>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvidence(evidence: LearningEvidence): Long

    @Query("DELETE FROM concept_mastery")
    suspend fun clearAllMastery()

    @Query("DELETE FROM learning_evidence")
    suspend fun clearAllEvidence()
}
