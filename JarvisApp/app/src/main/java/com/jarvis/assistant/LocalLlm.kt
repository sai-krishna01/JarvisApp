package com.jarvis.assistant

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import java.io.File

/**
 * Fully offline brain. Put a Gemma-style MediaPipe ".task" model at
 * Android/data/com.jarvis.assistant/files/model.task (or set a path in Settings).
 * If the file is missing this class simply reports unavailable.
 */
class LocalLlm(ctx: Context) {
    private val llm: LlmInference? = try {
        val custom = Prefs.get(ctx, Prefs.LOCAL_MODEL)
        val f = if (custom.isNotBlank()) File(custom) else File(ctx.getExternalFilesDir(null), "model.task")
        if (!f.exists()) null
        else LlmInference.createFromOptions(
            ctx,
            LlmInference.LlmInferenceOptions.builder()
                .setModelPath(f.path)
                .setMaxTokens(512)
                .build()
        )
    } catch (e: Throwable) {
        null
    }

    fun available() = llm != null

    fun ask(prompt: String): String? = try {
        llm?.generateResponse(prompt)
    } catch (e: Throwable) {
        null
    }
}
