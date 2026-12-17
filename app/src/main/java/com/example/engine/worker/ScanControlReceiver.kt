package com.example.engine.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ScanControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val coordinator = ScanCoordinator(context.applicationContext)
                when (action) {
                    ACTION_PAUSE_SCAN -> coordinator.pauseScan()
                    ACTION_RESUME_SCAN -> coordinator.resumeScan()
                    ACTION_CANCEL_SCAN -> coordinator.cancelScan()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE_SCAN = "com.example.sonicstorage.ACTION_PAUSE_SCAN"
        const val ACTION_RESUME_SCAN = "com.example.sonicstorage.ACTION_RESUME_SCAN"
        const val ACTION_CANCEL_SCAN = "com.example.sonicstorage.ACTION_CANCEL_SCAN"
        const val EXTRA_SESSION_ID = "extra_session_id"
    }
}
