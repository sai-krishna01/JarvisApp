package com.jarvis.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Always-on Jarvis: listens for the wake word "Jarvis", runs the command, and
 * announces incoming calls so you can say "answer" or "reject".
 */
class JarvisService : Service() {

    companion object {
        const val ACTION_CALL = "com.jarvis.assistant.CALL"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Core.init(this)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("jarvis", "Jarvis", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = NotificationCompat.Builder(this, "jarvis")
            .setContentTitle("Jarvis is listening")
            .setContentText("Say \"Jarvis\" followed by a command")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)

        if (intent?.action == ACTION_CALL) {
            val number = intent.getStringExtra("number")
            scope.launch {
                loop?.cancelAndJoin()
                announceCall(number)
                loop = launch { listenLoop() }
            }
        } else if (loop == null) {
            loop = scope.launch { listenLoop() }
        }
        return START_STICKY
    }

    private suspend fun listenLoop() {
        while (currentCoroutineContext().isActive) {
            val heard = Core.ears.listen()
            if (heard.isNullOrBlank()) {
                delay(400)
                continue
            }
            val l = heard.lowercase()
            val idx = l.indexOf("jarvis")
            if (idx < 0) continue
            val cmd = l.substring(idx + 6).trim(' ', ',', '.', '!')
            if (cmd.isEmpty()) {
                Core.voice.speak("Yes?")
                val c = Core.ears.listen()
                if (!c.isNullOrBlank()) Core.handle(c)
            } else {
                Core.handle(cmd)
            }
        }
    }

    private suspend fun announceCall(number: String?) {
        val name = number?.let { Core.skills.callerName(it) } ?: number ?: "an unknown number"
        Core.voice.speak("Incoming call from $name. Shall I answer or reject?")
        val words = Core.ears.listen(8000)?.lowercase()?.split(" ", ",", ".")?.toSet() ?: return
        when {
            words.any { it in setOf("answer", "pick", "accept", "yes") } -> Core.handle("answer the call", speak = false)
            words.any { it in setOf("reject", "decline", "no", "cut") } -> Core.handle("reject the call", speak = false)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
