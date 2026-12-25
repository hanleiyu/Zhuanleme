package com.incometracker.app.data

import com.incometracker.app.domain.AppData
import com.incometracker.app.domain.WorkSegment
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalTime

/** Upgrades stored JSON from older app versions to the current [AppData] shape. */
internal object StoredDataMigration {

    fun migrate(stored: JsonElement): JsonElement {
        val root = stored.jsonObject
        val currentVersion = "schemaVersion" to JsonPrimitive(AppData.CURRENT_VERSION)
        // Version 3 was the first to use this name. What 4 and 5 added is optional.
        if ("schemaVersion" in root) return JsonObject(root + currentVersion)
        val jobs = root["jobs"]?.jsonArray ?: return stored
        return JsonObject(
            root - "version" + mapOf(
                currentVersion,
                "jobs" to buildJsonArray { jobs.forEach { add(splitSalaries(toWorkSegments(it.jsonObject))) } },
            ),
        )
    }

    /** Version 1 kept one working span with a lunch break; the break splits it in two. */
    private fun toWorkSegments(job: JsonObject): JsonObject {
        job["segments"]?.let { return JsonObject(job - "segments" + ("workSegments" to it)) }
        val hours = job["workHours"]?.jsonObject ?: return job
        fun time(key: String, default: LocalTime) =
            hours[key]?.jsonPrimitive?.content?.let(LocalTime::parse) ?: default
        val segments = splitAtLunch(
            start = time("start", LocalTime.of(9, 0)),
            end = time("end", LocalTime.of(18, 0)),
            lunchStart = time("lunchStart", LocalTime.of(12, 0)),
            lunchEnd = time("lunchEnd", LocalTime.of(13, 0)),
        )
        return JsonObject(job - "workHours" + ("workSegments" to Json.encodeToJsonElement(segments)))
    }

    private fun splitAtLunch(
        start: LocalTime,
        end: LocalTime,
        lunchStart: LocalTime,
        lunchEnd: LocalTime,
    ): List<WorkSegment> {
        val breakStart = lunchStart.coerceIn(start, end)
        val breakEnd = lunchEnd.coerceIn(breakStart, end)
        if (breakStart == breakEnd) return listOf(WorkSegment(start, end))
        return listOf(WorkSegment(start, breakStart), WorkSegment(breakEnd, end)).filter { it.start < it.end }
    }

    /** Up to version 2 a salary was the net amount only. */
    private fun splitSalaries(job: JsonObject): JsonObject {
        val salaries = job["salaries"]?.jsonArray ?: return job
        val split = buildJsonArray {
            salaries.map { it.jsonObject }.forEach { record ->
                val net = record["amountCents"]
                val renamed = if (net == null) record else JsonObject(record - "amountCents" + ("netAmountCents" to net))
                add(JsonObject(renamed + ("housingFundCents" to JsonPrimitive(0))))
            }
        }
        return JsonObject(job + ("salaries" to split))
    }
}
