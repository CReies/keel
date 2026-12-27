package io.creies.keel.schedules.data

import io.creies.keel.schedules.domain.Resolution
import io.creies.keel.schedules.domain.ScheduleDetail

/** What the outbox needs to answer the dates of the schedules. */
interface SchedulesApi {
    suspend fun schedule(id: String): ScheduleDetail
    suspend fun answer(id: String, date: String, r: Resolution): ScheduleDetail
    suspend fun reopen(id: String, date: String): ScheduleDetail
}
