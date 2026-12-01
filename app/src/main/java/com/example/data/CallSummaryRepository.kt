package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class CallSummaryRepository(private val callSummaryDao: CallSummaryDao) {

    fun observeCallSummaries(): Flow<List<CallSummary>> =
        callSummaryDao.observeCallSummaries().map { entities ->
            entities.map { entity ->
                CallSummary(
                    id = entity.id,
                    sessionId = entity.sessionId,
                    callerLabel = entity.callerLabel,
                    outcome = entity.outcome,
                    purpose = entity.purpose,
                    summaryText = entity.summaryText,
                    followUpAction = entity.followUpAction,
                    durationSeconds = entity.durationSeconds,
                    timestamp = entity.timestamp
                )
            }
        }

    suspend fun saveSummary(summary: CallSummary): Long {
        return callSummaryDao.insertSummary(
            CallSummaryEntity(
                sessionId = summary.sessionId,
                callerLabel = summary.callerLabel,
                outcome = summary.outcome,
                purpose = summary.purpose,
                summaryText = summary.summaryText,
                followUpAction = summary.followUpAction,
                durationSeconds = summary.durationSeconds,
                timestamp = summary.timestamp
            )
        )
    }

    suspend fun deleteSummary(id: Long) {
        callSummaryDao.deleteSummary(id)
    }

    suspend fun clearAllSummaries() {
        callSummaryDao.deleteAllSummaries()
    }
}
