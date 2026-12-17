package com.walkerpro.app.data

import android.content.Context

/** Walker Pro points engine (Sweatcoin-style): steps → points → redeemable rewards. */
object Points {
    const val STEPS_PER_POINT = 1000
    const val DAILY_CAP = 10

    private fun p(c: Context) = c.getSharedPreferences("walker_points", Context.MODE_PRIVATE)

    fun balance(c: Context) = p(c).getInt("balance", 0)
    fun todayEarned(c: Context) = p(c).getInt("earnedToday", 0)
    fun today(c: Context): String = java.time.LocalDate.now().toString()

    /**
     * Award points for today's steps. Points are 1 per 1,000 steps, capped at
     * [DAILY_CAP] per local day (mirrors Sweatcoin's daily earning limit).
     * Returns points newly credited.
     */
    fun earn(c: Context, stepsToday: Long): Int {
        val prefs = p(c)
        val day = today(c)
        val stored = prefs.getString("day", null)
        var earned = if (stored == day) prefs.getInt("earnedToday", 0) else 0

        val entitled = (stepsToday / STEPS_PER_POINT).toInt().coerceAtMost(DAILY_CAP)
        val delta = (entitled - earned).coerceAtLeast(0)
        if (delta == 0) return 0

        earned += delta
        prefs.edit()
            .putInt("balance", prefs.getInt("balance", 0) + delta)
            .putInt("earnedToday", earned)
            .putString("day", day)
            .putStringSet(
                "history",
                (prefs.getStringSet("history", emptySet()) ?: emptySet()) +
                    "${java.time.LocalTime.now().withNano(0)}  +$delta"
            )
            .apply()
        return delta
    }

    fun history(c: Context): List<String> =
        (p(c).getStringSet("history", emptySet()) ?: emptySet()).toList().sortedDescending().take(20)

    fun redeem(c: Context, cost: Int): Boolean {
        val prefs = p(c)
        val bal = prefs.getInt("balance", 0)
        if (bal < cost) return false
        prefs.edit()
            .putInt("balance", bal - cost)
            .putStringSet(
                "history",
                (prefs.getStringSet("history", emptySet()) ?: emptySet()) +
                    "${java.time.LocalTime.now().withNano(0)}  -$cost redeemed"
            )
            .apply()
        return true
    }
}

/** Rewards catalogue, priced for the East African market. */
data class Reward(val id: String, val name: String, val cost: Int, val tag: String)

object Rewards {
    val catalog = listOf(
        Reward("airtime1k", "Airtime — UGX 1,000", 500, "MTN / Airtel"),
        Reward("data1gb", "Data bundle — 1 GB", 800, "Any network"),
        Reward("posho2kg", "Maize flour — 2 kg", 1200, "Local shop"),
        Reward("boda", "Boda boda voucher", 2000, "Kampala"),
        Reward("shoes", "Running shoes discount", 5000, "Partner store")
    )
}
