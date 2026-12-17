package com.walkerpro.app.data

import android.content.Context
import java.util.UUID

/**
 * Mirrors upstream `AppUtils` → `installationId`:
 * a UUID v4 generated once and persisted in SharedPreferences.
 */
object InstallationId {

    private const val PREFS = "stepclone_prefs"
    private const val KEY = "installationId"

    fun get(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY, null)?.let { return it }
        val id = UUID.randomUUID().toString()
        prefs.edit().putString(KEY, id).apply()
        return id
    }
}
