package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class UnderstandingStatus(
    val label: String,
    val masteryDelta: Float
) {
    UNDERSTOOD("Understood", 0.28f),
    PARTIALLY_UNDERSTOOD("Partially Understood", 0.10f),
    NEEDS_REVISION("Needs Revision", -0.15f),
    NOT_ENOUGH_EVIDENCE("Not Enough Evidence", 0.0f);

    companion object {
        fun fromRaw(raw: String?): UnderstandingStatus {
            return entries.firstOrNull {
                it.name.equals(raw, ignoreCase = true) ||
                    it.label.equals(raw, ignoreCase = true)
            } ?: NOT_ENOUGH_EVIDENCE
        }
    }
}

@Entity(tableName = "assessment_results")
data class AssessmentResult(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conceptId: String,
    val conceptTitle: String,
    val subject: String,
    val questionPrompt: String,
    val learnerResponse: String,
    val status: String,
    val feedback: String,
    val evaluatedAt: Long = System.currentTimeMillis()
)
