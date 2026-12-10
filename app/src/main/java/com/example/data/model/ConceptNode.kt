package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Node in DoubtSense 2.0's concept knowledge graph (stored in Room).
 */
@Entity(tableName = "concept_nodes")
data class ConceptNode(
    @PrimaryKey
    val conceptId: String,
    val title: String,
    val subject: String,
    val summary: String,
    val keywords: String = "",
    val difficultyLevel: Int = 1
)
