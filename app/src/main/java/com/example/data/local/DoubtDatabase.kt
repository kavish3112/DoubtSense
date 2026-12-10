package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.AggregatedDoubt
import com.example.data.model.AssessmentResult
import com.example.data.model.ClassroomSession
import com.example.data.model.ConceptMastery
import com.example.data.model.ConceptNode
import com.example.data.model.ConceptRelationship
import com.example.data.model.ConversationSession
import com.example.data.model.DoubtItem
import com.example.data.model.InterventionHistory
import com.example.data.model.LearningEvidence

@Database(
    entities = [
        DoubtItem::class,
        ConversationSession::class,
        ConceptNode::class,
        ConceptRelationship::class,
        ConceptMastery::class,
        LearningEvidence::class,
        InterventionHistory::class,
        AssessmentResult::class,
        ClassroomSession::class,
        AggregatedDoubt::class
    ],
    version = 10,
    exportSchema = false
)
abstract class DoubtDatabase : RoomDatabase() {
    abstract fun doubtDao(): DoubtDao
    abstract fun conversationSessionDao(): ConversationSessionDao
    abstract fun conceptDao(): ConceptDao
    abstract fun learningProfileDao(): LearningProfileDao
    abstract fun interventionDao(): InterventionDao
    abstract fun assessmentDao(): AssessmentDao
    abstract fun classroomDao(): ClassroomDao

    companion object {
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE conversation_sessions ADD COLUMN cloudId TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE conversation_sessions ADD COLUMN updatedAtMillis INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "UPDATE conversation_sessions SET cloudId = 'session_' || id || '_' || lower(hex(randomblob(6))) WHERE cloudId = ''"
                )
                db.execSQL(
                    "UPDATE conversation_sessions SET updatedAtMillis = CASE WHEN endTime > 0 THEN endTime ELSE 0 END WHERE updatedAtMillis = 0"
                )

                db.execSQL(
                    "ALTER TABLE doubts ADD COLUMN cloudId TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE doubts ADD COLUMN sessionCloudId TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE doubts ADD COLUMN updatedAtMillis INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "UPDATE doubts SET cloudId = 'doubt_' || id || '_' || lower(hex(randomblob(6))) WHERE cloudId = ''"
                )
                db.execSQL(
                    "UPDATE doubts SET updatedAtMillis = CASE WHEN timestamp > 0 THEN timestamp ELSE 0 END WHERE updatedAtMillis = 0"
                )
                db.execSQL(
                    "UPDATE doubts SET sessionCloudId = COALESCE((SELECT cloudId FROM conversation_sessions WHERE conversation_sessions.id = doubts.sessionId), '') WHERE sessionId > 0"
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `concept_nodes` (
                        `conceptId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `subject` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `keywords` TEXT NOT NULL,
                        `difficultyLevel` INTEGER NOT NULL,
                        PRIMARY KEY(`conceptId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `concept_relationships` (
                        `prerequisiteConceptId` TEXT NOT NULL,
                        `dependentConceptId` TEXT NOT NULL,
                        `strength` REAL NOT NULL,
                        `relationType` TEXT NOT NULL,
                        PRIMARY KEY(`prerequisiteConceptId`, `dependentConceptId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `concept_mastery` (
                        `conceptId` TEXT NOT NULL,
                        `conceptTitle` TEXT NOT NULL,
                        `subject` TEXT NOT NULL,
                        `doubtCount` INTEGER NOT NULL,
                        `resolvedCount` INTEGER NOT NULL,
                        `verificationPassCount` INTEGER NOT NULL,
                        `verificationFailCount` INTEGER NOT NULL,
                        `masteryLevel` REAL NOT NULL,
                        `lastDoubtTimestamp` INTEGER NOT NULL,
                        `lastReviewedTimestamp` INTEGER NOT NULL,
                        `needsRevision` INTEGER NOT NULL,
                        `recommendedPrerequisiteId` TEXT,
                        PRIMARY KEY(`conceptId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `learning_evidence` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `conceptId` TEXT NOT NULL,
                        `doubtId` INTEGER,
                        `sessionId` INTEGER,
                        `evidenceType` TEXT NOT NULL,
                        `doubtCategory` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `intervention_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `doubtId` INTEGER,
                        `sessionId` INTEGER,
                        `operatingMode` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `strategy` TEXT NOT NULL,
                        `conceptId` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `fallbackApplied` INTEGER NOT NULL,
                        `wasHelpful` INTEGER,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `assessment_results` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `conceptId` TEXT NOT NULL,
                        `conceptTitle` TEXT NOT NULL,
                        `subject` TEXT NOT NULL,
                        `questionPrompt` TEXT NOT NULL,
                        `learnerResponse` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `feedback` TEXT NOT NULL,
                        `evaluatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `classroom_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionTitle` TEXT NOT NULL,
                        `subject` TEXT NOT NULL,
                        `startedAt` INTEGER NOT NULL,
                        `endedAt` INTEGER,
                        `isActive` INTEGER NOT NULL,
                        `consentConfirmed` INTEGER NOT NULL,
                        `signalCount` INTEGER NOT NULL,
                        `revisitRecommendation` TEXT NOT NULL,
                        `reportSummary` TEXT NOT NULL,
                        `reportStatus` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `aggregated_doubts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `classroomSessionId` INTEGER NOT NULL,
                        `conceptId` TEXT NOT NULL,
                        `conceptTitle` TEXT NOT NULL,
                        `subject` TEXT NOT NULL,
                        `confusionCategory` TEXT NOT NULL,
                        `occurrenceCount` INTEGER NOT NULL,
                        `representativeQuestion` TEXT NOT NULL,
                        `requiresRevisit` INTEGER NOT NULL,
                        `lastUpdatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val ALL_MIGRATIONS: Array<Migration>
            get() = arrayOf(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)

        @Volatile
        private var INSTANCE: DoubtDatabase? = null

        fun getInstance(context: Context): DoubtDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    DoubtDatabase::class.java,
                    "doubtsense_database.db"
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
