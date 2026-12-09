package com.jarvis.assistant

import android.content.Context

object Prefs {
    const val ANTHROPIC = "anthropic_key"
    const val ELEVEN = "eleven_key"
    const val VOICE = "eleven_voice"
    const val MODEL = "claude_model"
    const val LOCAL_MODEL = "local_model_path"
    const val ALWAYS_ON = "always_on"

    private fun sp(c: Context) = c.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
    fun get(c: Context, k: String, d: String = ""): String = sp(c).getString(k, d) ?: d
    fun put(c: Context, k: String, v: String) = sp(c).edit().putString(k, v).apply()
    fun bool(c: Context, k: String, d: Boolean = false): Boolean = sp(c).getBoolean(k, d)
    fun putBool(c: Context, k: String, v: Boolean) = sp(c).edit().putBoolean(k, v).apply()
}
