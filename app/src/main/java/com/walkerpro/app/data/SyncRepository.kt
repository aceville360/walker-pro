package com.walkerpro.app.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.walkerpro.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * M2 sync pipeline.
 *
 * Responsibilities mirror the upstream `StepUpRepository.syncSteps`:
 *  1. read raw step records from Health Connect
 *  2. bucket them into *local* days (device timezone)
 *  3. build the `POST /activity/v8/{installation_id}` request
 *  4. parse `StepSyncResponse` (streaks + unread counts)
 *
 * With `BuildConfig.USE_MOCK = true` (default) the network call is replaced by a
 * deterministic local engine so the app runs without an account.
 */
class SyncRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("stepclone_prefs", Context.MODE_PRIVATE)
    private val api: StepUpApi by lazy { StepUpApi.create(BuildConfig.API_BASE_URL) }

    val installationId: String get() = InstallationId.get(context)

    /** Read records for the last [days] days and bucket by local date. */
    suspend fun readDailyTotals(client: HealthConnectClient, days: Long = 30): List<DailySteps> =
        withContext(Dispatchers.IO) {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val start = today.minusDays(days - 1).atStartOfDay(zone).toInstant()
            val end = Instant.now()

            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = StepsRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end)
                )
            )

            response.records
                .groupBy { it.startTime.atZone(zone).toLocalDate() }
                .map { (date, records) -> DailySteps(date.toString(), records.sumOf { it.count }) }
                .sortedBy { it.localDate }
        }

    /** Raw records for one local day, shaped for the upload body. */
    suspend fun recordsForToday(client: HealthConnectClient): List<RawStepRecord> =
        withContext(Dispatchers.IO) {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val start = today.atStartOfDay(zone).toInstant()
            val end = today.plusDays(1).atStartOfDay(zone).toInstant()
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = StepsRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end)
                )
            )
            response.records.map { r ->
                RawStepRecord(
                    startTime = r.startTime.toString(),
                    endTime = r.endTime.toString(),
                    startTimeZone = r.startZoneOffset?.id ?: zone.id,
                    stepCount = r.count,
                    origin = r.metadata.dataOrigin.packageName,
                    method = r.metadata.recordingMethod
                )
            }
        }

    /** Consecutive goal-met days ending today (or yesterday when today is still 0). */
    fun computeStreak(daily: List<DailySteps>, goal: Long): Int {
        val byDate = daily.associate { it.localDate to it.steps }
        var cursor = LocalDate.now()
        if ((byDate[cursor.toString()] ?: 0L) < goal) cursor = cursor.minusDays(1)
        var streak = 0
        while (true) {
            val steps = byDate[cursor.toString()] ?: break
            if (steps < goal) break
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    suspend fun sync(
        client: HealthConnectClient,
        goal: Long,
        background: Boolean
    ): SyncResult = withContext(Dispatchers.IO) {
        val daily = readDailyTotals(client)
        val today = LocalDate.now().toString()
        val todaySteps = daily.lastOrNull { it.localDate == today }?.steps ?: 0L
        val streak = computeStreak(daily, goal)

        if (BuildConfig.USE_MOCK) {
            val yDate = LocalDate.now().minusDays(1).toString()
            val ySteps = daily.firstOrNull { it.localDate == yDate }?.steps ?: 0L
            val yStreak = if (ySteps >= goal) computeStreak(daily.dropLast(1), goal) else 0
            prefs.edit()
                .putLong("lastSyncAt", System.currentTimeMillis())
                .putInt("streak", streak)
                .apply()
            return@withContext SyncResult(
                mock = true,
                todaySteps = todaySteps,
                todayStreak = streak,
                yesterdayStreak = yStreak,
                unreadMessages = 0,
                groupCount = 0
            )
        }

        return@withContext try {
            val token = Walker.ensureToken(context, installationId)
            val recs = recordsForToday(client).map {
                StepRec(
                    startTime = java.time.Instant.parse(it.startTime).toEpochMilli(),
                    endTime = java.time.Instant.parse(it.endTime).toEpochMilli(),
                    startTimeZone = it.startTimeZone,
                    stepCount = it.stepCount,
                    origin = it.origin,
                    method = it.method
                )
            }
            val localDate = LocalDate.now().toString()
            val body = StepsBody(localDate = localDate, records = recs)
            val integrityTok = Integrity.token(
                context, Integrity.requestHash(installationId, localDate)
            )
            val res = try {
                Walker.api.steps("Bearer $token", integrityTok, body)
            } catch (e: retrofit2.HttpException) {
                if (e.code() == 401) {
                    Walker.token = null
                    val fresh = Walker.ensureToken(context, installationId)
                    Walker.api.steps("Bearer $fresh", integrityTok, body)
                } else throw e
            }
            prefs.edit().putLong("lastSyncAt", System.currentTimeMillis()).apply()
            prefs.edit().putInt("serverBalance", res.balance).apply()
            Walker.setBalanceCache(context, res.balance)
            SyncResult(
                mock = false,
                todaySteps = if (res.steps > 0) res.steps.toLong() else todaySteps,
                todayStreak = res.streak,
                yesterdayStreak = null,
                unreadMessages = null,
                groupCount = res.groupCount,
                error = if (res.flags.isEmpty()) null else res.flags.joinToString()
            )
        } catch (t: Throwable) {
            SyncResult(
                mock = false, todaySteps = todaySteps, todayStreak = null,
                yesterdayStreak = null, unreadMessages = null, groupCount = 0,
                error = t.message ?: t.javaClass.simpleName
            )
        }
    }

    fun lastSyncAt(): Long = prefs.getLong("lastSyncAt", 0L)
}
