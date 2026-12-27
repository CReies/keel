package io.creies.keel.schedules.data

import io.creies.keel.core.network.Http
import io.creies.keel.core.network.fieldsOf
import io.creies.keel.core.network.json
import io.creies.keel.schedules.domain.Calendar
import io.creies.keel.schedules.domain.Resolution
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.schedules.domain.ScheduleData
import io.creies.keel.schedules.domain.ScheduleDetail
import io.creies.keel.schedules.domain.ScheduleList
import io.creies.keel.schedules.domain.ScheduleStatus
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class SchedulesClient(private val http: Http) : SchedulesApi {
    suspend fun calendar(from: String, to: String) = http.get(Calendar.serializer(), "/calendar?from=$from&to=$to")

    suspend fun schedules() = http.get(ScheduleList.serializer(), "/schedules")

    override suspend fun schedule(id: String) = http.get(ScheduleDetail.serializer(), "/schedules/$id")

    /** Repeating it with the same identifier does not add another. */
    suspend fun schedule(id: String, d: ScheduleData, amount: Long) =
        http.write(ScheduleDetail.serializer(), "POST", "/schedules", fieldsOf(ScheduleData.serializer(), d, "id" to JsonPrimitive(id), "amount" to JsonPrimitive(amount)))

    suspend fun reschedule(id: String, d: ScheduleData, version: Long) =
        http.write(ScheduleDetail.serializer(), "PUT", "/schedules/$id", fieldsOf(ScheduleData.serializer(), d, "version" to JsonPrimitive(version)))

    suspend fun changePrice(s: Schedule, amount: Long, from: String) = http.write(
        ScheduleDetail.serializer(), "PUT", "/schedules/${s.id}/price",
        buildJsonObject {
            put("amount", amount)
            put("from", from)
            put("version", s.version)
        },
    )

    suspend fun changeStatus(s: Schedule, status: ScheduleStatus) = http.write(
        ScheduleDetail.serializer(), "PUT", "/schedules/${s.id}/status",
        buildJsonObject {
            put("version", s.version)
            put("status", status.code)
        },
    )

    suspend fun deleteSchedule(s: Schedule) {
        http.send("DELETE", "/schedules/${s.id}?version=${s.version}")
    }

    override suspend fun answer(id: String, date: String, r: Resolution) =
        http.write(ScheduleDetail.serializer(), "PUT", "/schedules/$id/occurrences/$date", json.encodeToJsonElement(Resolution.serializer(), r))

    override suspend fun reopen(id: String, date: String) =
        http.decode(ScheduleDetail.serializer(), http.send("DELETE", "/schedules/$id/occurrences/$date").body)
}
