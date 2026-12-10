package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Audit log of interventions selected by AdaptiveLearningAgent and learner feedback.
 */
@Entity(tableName = "intervention_history")
data class InterventionHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val doubtId: Long?,
    val sessionId: Long?,
    val operatingMode: String,
    val action: String,
    val strategy: String,
    val conceptId: String,
    val reason: String,
    val fallbackApplied: Boolean = false,
    val wasHelpful: Boolean? = null,
    val timestamp: Long = System.currentTimeMillis()
)
