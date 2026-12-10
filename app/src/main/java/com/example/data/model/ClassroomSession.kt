package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Classroom Intelligence session record.
 * Strictly stores organizer-approved anonymised session summaries with ZERO personal student identifiers or rankings.
 */
@Entity(tableName = "classroom_sessions")
data class ClassroomSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionTitle: String,
    val subject: String,
    val startedAt: Long = System.currentTimeMillis(),
    val endedAt: Long? = null,
    val isActive: Boolean = true,
    val consentConfirmed: Boolean = false,
    val signalCount: Int = 0,
    val revisitRecommendation: String = "",
    val reportSummary: String = "",
    val reportStatus: String = "DRAFT" // DRAFT, APPROVED
)
