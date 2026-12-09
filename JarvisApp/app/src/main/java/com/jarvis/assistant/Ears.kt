package com.jarvis.assistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Speech to text using the phone's recognizer. When there is no network it asks for the
 * on-device model (install your language under Settings > Google > Speech / Offline speech).
 */
class Ears(private val ctx: Context) {

    suspend fun listen(timeoutMs: Long = 15000): String? = withTimeoutOrNull(timeoutMs) {
        withContext(Dispatchers.Main) {
            if (!SpeechRecognizer.isRecognitionAvailable(ctx)) return@withContext null
            suspendCancellableCoroutine<String?> { cont ->
                val sr = SpeechRecognizer.createSpeechRecognizer(ctx)
                fun done(r: String?) {
                    try { sr.destroy() } catch (_: Exception) {}
                    if (cont.isActive) cont.resume(r)
                }
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onResults(results: Bundle?) {
                        done(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
                    }
                    override fun onError(error: Int) = done(null)
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !Net.online(ctx))
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                }
                sr.startListening(i)
                cont.invokeOnCancellation { try { sr.destroy() } catch (_: Exception) {} }
            }
        }
    }
}
