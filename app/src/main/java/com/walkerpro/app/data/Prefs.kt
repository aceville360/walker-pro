package com.walkerpro.app.data

import android.content.Context

private fun prefs(c: Context) = c.getSharedPreferences("walker_prefs", Context.MODE_PRIVATE)

var Context.goal: Long
    get() = prefs(this).getLong("goal", 5000)
    set(v) { prefs(this).edit().putLong("goal", v).apply() }

var Context.km: Boolean
    get() = prefs(this).getBoolean("km", false)
    set(v) { prefs(this).edit().putBoolean("km", v).apply() }

var Context.dark: Boolean
    get() = prefs(this).getBoolean("dark", false)
    set(v) { prefs(this).edit().putBoolean("dark", v).apply() }

var Context.calories: Boolean
    get() = prefs(this).getBoolean("calories", false)
    set(v) { prefs(this).edit().putBoolean("calories", v).apply() }

var Context.restDays: Boolean
    get() = prefs(this).getBoolean("restDays", true)
    set(v) { prefs(this).edit().putBoolean("restDays", v).apply() }

var Context.notifMaster: Boolean
    get() = prefs(this).getBoolean("notifMaster", true)
    set(v) { prefs(this).edit().putBoolean("notifMaster", v).apply() }

var Context.displayName: String?
    get() = prefs(this).getString("name", null)
    set(v) { prefs(this).edit().putString("name", v).apply() }

var Context.cachedSteps: Long
    get() = prefs(this).getLong("cachedSteps", 0)
    set(v) { prefs(this).edit().putLong("cachedSteps", v).apply() }

var Context.cachedPoints: Int
    get() = prefs(this).getInt("cachedPoints", 0)
    set(v) { prefs(this).edit().putInt("cachedPoints", v).apply() }

object Prefs {
    fun channel(c: Context, key: String): Boolean = prefs(c).getBoolean("ch_$key", true)
    fun setChannel(c: Context, key: String, v: Boolean) { prefs(c).edit().putBoolean("ch_$key", v).apply() }
}
