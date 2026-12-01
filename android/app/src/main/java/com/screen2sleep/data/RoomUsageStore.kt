package com.screen2sleep.data

import com.screen2sleep.core.usage.ReadLog
import com.screen2sleep.core.usage.StoredUsageEvent
import com.screen2sleep.core.usage.UsageStore

class RoomUsageStore(
    private val dao: UsageDao,
) : UsageStore {
    override suspend fun lastCoveredEndMs(): Long? = dao.lastCoveredEndMs()

    override suspend fun firstCoveredStartMs(): Long? = dao.firstCoveredStartMs()

    override suspend fun saveRead(
        events: List<StoredUsageEvent>,
        logs: List<ReadLog>,
    ) = dao.saveRead(events.map(UsageEventEntity::from), logs.map(ReadLogEntity::from))
}
