package com.jarvis.assistant

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Jarvis' voice. Online + ElevenLabs key  -> ElevenLabs neural voice.
 * Offline, no key, or any failure         -> Android's built-in TTS.
 */
class Voice(private val ctx: Context) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var player: MediaPlayer? = null
    private val http = OkHttpClient()

    init {
        tts = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                ttsReady = true
            }
        }
    }

    suspend fun speak(text: String) {
        if (text.isBlank()) return
        val key = Prefs.get(ctx, Prefs.ELEVEN)
        if (key.isNotBlank() && Net.online(ctx)) {
            val f = withContext(Dispatchers.IO) { fetchEleven(text, key) }
            if (f != null) {
                playFile(f)
                return
            }
        }
        speakLocal(text)
    }

    private fun fetchEleven(text: String, key: String): File? = try {
        val voiceId = Prefs.get(ctx, Prefs.VOICE).ifBlank { "JBFqnCBsd6RMkjVDRZzb" }
        val body = JSONObject()
            .put("text", text)
            .put("model_id", "eleven_flash_v2_5")
            .toString()
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId?output_format=mp3_44100_64")
            .header("xi-api-key", key)
            .post(body)
            .build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) null
            else {
                val f = File(ctx.cacheDir, "jarvis_tts.mp3")
                f.writeBytes(r.body!!.bytes())
                f
            }
        }
    } catch (e: Exception) {
        null
    }

    private suspend fun playFile(f: File) = suspendCancellableCoroutine<Unit> { cont ->
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setDataSource(f.path)
            mp.setOnCompletionListener {
                mp.release()
                if (cont.isActive) cont.resume(Unit)
            }
            mp.setOnErrorListener { _, _, _ ->
                mp.release()
                if (cont.isActive) cont.resume(Unit)
                true
            }
            mp.prepare()
            mp.start()
        } catch (e: Exception) {
            try { mp.release() } catch (_: Exception) {}
            if (cont.isActive) cont.resume(Unit)
        }
        cont.invokeOnCancellation { try { mp.release() } catch (_: Exception) {} }
    }

    private suspend fun speakLocal(text: String) = suspendCancellableCoroutine<Unit> { cont ->
        val t = tts
        if (t == null || !ttsReady) {
            cont.resume(Unit)
            return@suspendCancellableCoroutine
        }
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (cont.isActive) cont.resume(Unit)
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (cont.isActive) cont.resume(Unit)
            }
        })
        t.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        cont.invokeOnCancellation { t.stop() }
    }

    fun stop() {
        tts?.stop()
        try { player?.release() } catch (_: Exception) {}
    }
}
