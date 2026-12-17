package com.walkerpro.app

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import java.time.ZoneOffset
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.ZonedDateTime

/**
 * Minimal Health Connect reader for M1.
 *
 * Mirrors the upstream behaviour observed in StepUp 5.0.97:
 *  - reads StepsRecord over a time range
 *  - attributes records to the *local* day boundary (device timezone)
 *  - returns a single aggregated count
 */
object HealthConnectManager {

    val permissions: Set<String> = setOf(HealthPermission.getReadPermission(StepsRecord::class))
    val writePermission: String = HealthPermission.getWritePermission(StepsRecord::class)

    /** Everything we ask the Health Connect dialog for (read + write for debug seeding). */
    val backgroundPermission: String = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
    val requested: Set<String> = permissions + writePermission + backgroundPermission

    fun client(context: Context): HealthConnectClient =
        HealthConnectClient.getOrCreate(context)

    fun isAvailable(context: Context): Boolean =
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    /** Aggregate step count between two instants. */
    suspend fun stepsBetween(client: HealthConnectClient, start: Instant, end: Instant): Long {
        val response = client.aggregate(
            AggregateRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(start, end)
            )
        )
        return response[StepsRecord.COUNT_TOTAL] ?: 0L
    }

    /** Local-day window for an offset from today (0 = today). */
    fun dayWindow(offsetDays: Long = 0): Pair<Instant, Instant> {
        val zone = ZonedDateTime.now().zone
        val day = ZonedDateTime.now().toLocalDate().minusDays(offsetDays)
        val start = day.atStartOfDay(zone).toInstant()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant()
        return start to end
    }

    /** Rolling window ending now: last N days including today. */
    fun lastDaysWindow(days: Long): Pair<Instant, Instant> {
        val zone = ZonedDateTime.now().zone
        val today = ZonedDateTime.now().toLocalDate()
        val start = today.minusDays(days - 1).atStartOfDay(zone).toInstant()
        val end = Instant.now()
        return start to end
    }

    /** Calendar month window containing today. */
    fun monthWindow(): Pair<Instant, Instant> {
        val zone = ZonedDateTime.now().zone
        val today = ZonedDateTime.now().toLocalDate()
        val start = today.withDayOfMonth(1).atStartOfDay(zone).toInstant()
        val end = today.plusMonths(1).withDayOfMonth(1).atStartOfDay(zone).toInstant()
        return start to end
    }

    /** Debug helper: insert one synthetic StepsRecord covering [start, end). */
    suspend fun seed(client: HealthConnectClient, start: Instant, end: Instant, count: Long) {
        val offset = ZoneOffset.systemDefault().rules.getOffset(Instant.now())
        client.insertRecords(
            listOf(
                StepsRecord(
                    startTime = start,
                    startZoneOffset = offset,
                    endTime = end,
                    endZoneOffset = offset,
                    count = count,
                    metadata = Metadata.manualEntry()
                )
            )
        )
    }
}
