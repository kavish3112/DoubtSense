package com.example.data.model

import androidx.room.Entity

/**
 * Directed edge in DoubtSense 2.0's prerequisite graph:
 * [prerequisiteConceptId] -> [dependentConceptId].
 */
@Entity(
    tableName = "concept_relationships",
    primaryKeys = ["prerequisiteConceptId", "dependentConceptId"]
)
data class ConceptRelationship(
    val prerequisiteConceptId: String,
    val dependentConceptId: String,
    val strength: Float = 1.0f,
    val relationType: String = "PREREQUISITE"
)
