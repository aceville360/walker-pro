package com.walkerpro.app.data

import kotlinx.coroutines.delay

/** M4: groups + paged leaderboard, shaped after GET /groupleaderboard/{groupId}. */
data class GroupRow(val id: String, val name: String, val goal: Int, val members: Int)
data class BoardRow(val rank: Int, val name: String, val steps: Long, val isMe: Boolean = false)

object GroupsRepository {
    val groups = listOf(
        GroupRow("g1", "Morning Walkers", 8000, 12),
        GroupRow("g2", "Office Challenge", 6000, 35),
        GroupRow("g3", "Family Steps", 5000, 5)
    )

    /** Pages mirror blockSize / middleSeeMorePages semantics. */
    suspend fun leaderboard(groupId: String, offset: Int, blockSize: Int = 10): List<BoardRow> {
        delay(250)
        val total = 27
        return (offset until minOf(offset + blockSize, total)).map { i ->
            BoardRow(rank = i + 1, name = "Walker ${i + 1}", steps = (14_000 - i * 380).toLong(), isMe = i == 3)
        }
    }
}
