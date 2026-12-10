package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Anonymised aggregated confusion frequency per concept within a [ClassroomSession].
 */
@Entity(tableName = "aggregated_doubts")
data class AggregatedDoubt(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val classroomSessionId: Long,
    val conceptId: String,
    val conceptTitle: String,
    val subject: String,
    val confusionCategory: String,
    val occurrenceCount: Int = 1,
    val representativeQuestion: String,
    val requiresRevisit: Boolean = false,
    val lastUpdatedAt: Long = System.currentTimeMillis()
)
