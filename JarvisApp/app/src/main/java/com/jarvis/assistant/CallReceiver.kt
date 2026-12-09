package com.jarvis.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/** Wakes Jarvis when the phone rings so it can announce the caller. */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.getStringExtra(TelephonyManager.EXTRA_STATE) != TelephonyManager.EXTRA_STATE_RINGING) return
        if (!Prefs.bool(c, Prefs.ALWAYS_ON)) return
        val now = System.currentTimeMillis()
        if (now - last < 3000) return
        last = now
        @Suppress("DEPRECATION")
        val number = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        ContextCompat.startForegroundService(
            c,
            Intent(c, JarvisService::class.java)
                .setAction(JarvisService.ACTION_CALL)
                .putExtra("number", number)
        )
    }

    companion object {
        @Volatile private var last = 0L
    }
}
