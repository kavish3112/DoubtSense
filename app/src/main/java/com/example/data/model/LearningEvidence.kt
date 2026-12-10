package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Timestamped learning event stored in Room to evidence doubts, gaps, and mastery progress.
 */
@Entity(tableName = "learning_evidence")
data class LearningEvidence(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val conceptId: String,
    val doubtId: Long? = null,
    val sessionId: Long? = null,
    val evidenceType: String,
    val doubtCategory: String = "",
    val summary: String,
    val timestamp: Long = System.currentTimeMillis()
)
