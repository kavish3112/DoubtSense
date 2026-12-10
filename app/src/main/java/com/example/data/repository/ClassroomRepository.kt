package com.example.data.repository

import com.example.ai.ClassroomInsightEngine
import com.example.data.local.ClassroomDao
import com.example.data.model.AggregatedDoubt
import com.example.data.model.ClassroomSession
import kotlinx.coroutines.flow.Flow

class ClassroomRepository(
    private val classroomDao: ClassroomDao
) {
    val allSessions: Flow<List<ClassroomSession>> = classroomDao.observeAllClassroomSessions()
    val latestSession: Flow<ClassroomSession?> = classroomDao.observeLatestClassroomSession()

    fun observeAggregatedDoubts(sessionId: Long): Flow<List<AggregatedDoubt>> =
        classroomDao.observeAggregatedDoubtsForSession(sessionId)

    suspend fun startSession(
        title: String,
        subject: String,
        consentConfirmed: Boolean
    ): Long {
        // Close any stale active sessions first cleanly
        val latest = classroomDao.getLatestClassroomSessionOnce()
        if (latest != null && latest.isActive) {
            classroomDao.updateSession(
                latest.copy(isActive = false, endedAt = System.currentTimeMillis())
            )
        }
        return classroomDao.insertSession(
            ClassroomSession(
                sessionTitle = title.ifBlank { "Classroom Lecture" },
                subject = subject.ifBlank { "General Academic" },
                startedAt = System.currentTimeMillis(),
                isActive = true,
                consentConfirmed = consentConfirmed,
                reportStatus = "DRAFT"
            )
        )
    }

    suspend fun endSession(sessionId: Long) {
        val existing = classroomDao.getSessionById(sessionId) ?: return
        val doubts = classroomDao.getAggregatedDoubtsOnce(sessionId)
        val report = ClassroomInsightEngine.buildInsightReport(existing.sessionTitle, doubts)
        classroomDao.updateSession(
            existing.copy(
                isActive = false,
                endedAt = System.currentTimeMillis(),
                signalCount = report.totalConfusionSignals,
                revisitRecommendation = report.revisitRecommendations.joinToString("\n"),
                reportSummary = existing.reportSummary.ifBlank { report.anonymisedDraftReport }
            )
        )
    }

    suspend fun approveReport(sessionId: Long, editedSummary: String) {
        val existing = classroomDao.getSessionById(sessionId) ?: return
        classroomDao.updateSession(
            existing.copy(
                reportSummary = editedSummary.trim(),
                reportStatus = "APPROVED"
            )
        )
    }

    suspend fun deleteSession(sessionId: Long) {
        classroomDao.deleteDoubtsForSession(sessionId)
        classroomDao.deleteSessionById(sessionId)
    }

    suspend fun clearAllClassroomData() {
        classroomDao.clearAllAggregatedDoubts()
        classroomDao.clearAllClassroomSessions()
    }
}
