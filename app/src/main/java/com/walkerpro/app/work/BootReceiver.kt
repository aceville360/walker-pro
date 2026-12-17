package com.walkerpro.app.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Reschedules the periodic sync after reboot / app update, so steps keep
 *  flowing to the backend even when the user never opens the app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        SyncWorker.schedule(context)
    }
}
