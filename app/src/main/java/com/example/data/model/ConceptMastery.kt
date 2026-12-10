package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Tracks a learner's real observed mastery and doubt frequency per concept in Room.
 */
@Entity(tableName = "concept_mastery")
data class ConceptMastery(
    @PrimaryKey
    val conceptId: String,
    val conceptTitle: String,
    val subject: String,
    val doubtCount: Int = 0,
    val resolvedCount: Int = 0,
    val verificationPassCount: Int = 0,
    val verificationFailCount: Int = 0,
    val masteryLevel: Float = 0.0f,
    val lastDoubtTimestamp: Long = 0L,
    val lastReviewedTimestamp: Long = 0L,
    val needsRevision: Boolean = false,
    val recommendedPrerequisiteId: String? = null
)
