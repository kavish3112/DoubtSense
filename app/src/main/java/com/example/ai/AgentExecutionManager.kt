package com.example.ai

import android.util.Log
import com.example.data.local.InterventionDao
import com.example.data.model.InterventionHistory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ExecutedIntervention(
    val decision: AgentDecision,
    val persistedRowId: Long?,
    val completedSafely: Boolean
)

/**
 * Layer 8 of DoubtSense 2.0 Shared Intelligence Engine:
 * Executes bounded [AgentDecision] plans with timeout guards, deterministic fallbacks,
 * and Room persistence in [InterventionDao].
 */
object AgentExecutionManager {

    private const val TAG = "AgentExecutionManager"
    private const val EXECUTION_TIMEOUT_MS = 5_000L

    suspend fun executeAndRecord(
        decision: AgentDecision,
        doubtId: Long?,
        sessionId: Long?,
        interventionDao: InterventionDao?
    ): ExecutedIntervention {
        if (decision.selectedAction == AgentAction.NO_ACTION) {
            return ExecutedIntervention(
                decision = decision,
                persistedRowId = null,
                completedSafely = true
            )
        }

        if (interventionDao == null) {
            return ExecutedIntervention(
                decision = decision,
                persistedRowId = null,
                completedSafely = true
            )
        }

        var rowId: Long? = null
        var fallback = decision.fallbackApplied
        val persisted = withTimeoutOrNull(EXECUTION_TIMEOUT_MS) {
            withContext(Dispatchers.IO) {
                try {
                    rowId = interventionDao.insertIntervention(
                        InterventionHistory(
                            doubtId = doubtId,
                            sessionId = sessionId,
                            operatingMode = decision.operatingMode.name,
                            action = decision.selectedAction.name,
                            strategy = decision.explanationStrategy.name,
                            conceptId = decision.targetConceptId,
                            reason = decision.reason,
                            fallbackApplied = fallback
                        )
                    )
                    true
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed persisting intervention record", t)
                    false
                }
            }
        } ?: false

        if (!persisted) {
            fallback = true
            val safeDecision = decision.copy(
                selectedAction = AgentAction.SHORT_PRIVATE_TIP,
                fallbackApplied = true,
                allowTtsAutoSpeak = false,
                reason = "${decision.reason} (Fallback safe recording used)"
            )
            return ExecutedIntervention(
                decision = safeDecision,
                persistedRowId = null,
                completedSafely = false
            )
        }

        return ExecutedIntervention(
            decision = decision.copy(fallbackApplied = fallback),
            persistedRowId = rowId,
            completedSafely = true
        )
    }

    suspend fun recordFeedback(
        interventionId: Long,
        helpful: Boolean,
        interventionDao: InterventionDao
    ) {
        interventionDao.updateHelpful(interventionId, helpful)
    }
}
