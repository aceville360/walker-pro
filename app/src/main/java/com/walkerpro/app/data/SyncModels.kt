package com.walkerpro.app.data

import com.google.gson.annotations.SerializedName

/**
 * DTOs transcribed from StepUp 5.0.97 (see REBUILD_BLUEPRINT.md §4).
 * Only the fields M2 consumes are modelled; unknown JSON keys are ignored.
 */

data class RawStepRecord(
    val startTime: String,
    val endTime: String,
    val startTimeZone: String,
    val stepCount: Long,
    val origin: String?,
    val method: Int
)

data class SyncBody(
    val records: List<RawStepRecord>
)

data class LeaderboardStatus(
    val status: String?,
    val retryAfterSeconds: Int?
)

/** Shape of `StepSyncResponse` from `POST /activity/v8/{installation_id}`. */
data class StepSyncResponse(
    val users: List<SyncUser>? = null,
    val userGroups: List<SyncGroup>? = null,
    val leaderboardStatus: LeaderboardStatus? = null,
    val notification: Any? = null,
    val todayStreak: Int? = null,
    val yesterdayStreak: Int? = null,
    val unreadAlertsCount: Int? = null,
    val unreadMessagesCount: Int? = null
)

data class SyncUser(
    val userId: String? = null,
    val firstName: String? = null,
    val lastName: String? = null,
    val profilePictureUrl: String? = null,
    val role: String? = null,
    val type: String? = null
)

data class SyncGroup(
    val groupId: String? = null,
    val name: String? = null,
    val goal: Int? = null,
    val role: String? = null,
    @SerializedName("isMysteryModeEnabled") val mysteryMode: Boolean? = null
)

/** One local-day bucket used by the streak engine and the upload body. */
data class DailySteps(
    val localDate: String,
    val steps: Long
)

/** Result surfaced to the UI. */
data class SyncResult(
    val mock: Boolean,
    val todaySteps: Long,
    val todayStreak: Int?,
    val yesterdayStreak: Int?,
    val unreadMessages: Int?,
    val groupCount: Int,
    val error: String? = null
)
