package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.ConceptNode
import com.example.data.model.ConceptRelationship
import kotlinx.coroutines.flow.Flow

@Dao
interface ConceptDao {
    @Query("SELECT * FROM concept_nodes ORDER BY subject ASC, difficultyLevel ASC, title ASC")
    fun getAllNodes(): Flow<List<ConceptNode>>

    @Query("SELECT * FROM concept_nodes ORDER BY subject ASC, difficultyLevel ASC, title ASC")
    suspend fun getAllNodesOnce(): List<ConceptNode>

    @Query("SELECT COUNT(*) FROM concept_nodes")
    suspend fun getNodeCount(): Int

    @Query("SELECT * FROM concept_nodes WHERE conceptId = :conceptId LIMIT 1")
    suspend fun findNodeById(conceptId: String): ConceptNode?

    @Query(
        """
        SELECT cn.* FROM concept_nodes cn
        INNER JOIN concept_relationships cr ON cn.conceptId = cr.prerequisiteConceptId
        WHERE cr.dependentConceptId = :dependentId
        ORDER BY cr.strength DESC, cn.difficultyLevel ASC
        """
    )
    suspend fun getPrerequisitesFor(dependentId: String): List<ConceptNode>

    @Query(
        """
        SELECT cn.* FROM concept_nodes cn
        INNER JOIN concept_relationships cr ON cn.conceptId = cr.dependentConceptId
        WHERE cr.prerequisiteConceptId = :prerequisiteId
        ORDER BY cr.strength DESC, cn.difficultyLevel ASC
        """
    )
    suspend fun getDependentsFor(prerequisiteId: String): List<ConceptNode>

    @Query("SELECT * FROM concept_relationships")
    suspend fun getAllRelationshipsOnce(): List<ConceptRelationship>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNodes(nodes: List<ConceptNode>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRelationships(relationships: List<ConceptRelationship>)
}
