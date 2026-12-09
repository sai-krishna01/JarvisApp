package com.jarvis.assistant

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

data class Msg(val fromUser: Boolean, val text: String)

/** Shared singleton used by the UI and the background service. */
object Core {
    private var inited = false
    lateinit var skills: Skills
    lateinit var voice: Voice
    lateinit var ears: Ears
    lateinit var brain: Brain

    val log = MutableStateFlow(listOf(Msg(false, "Jarvis online. How can I help?")))

    @Synchronized
    fun init(c: Context) {
        if (inited) return
        val app = c.applicationContext
        skills = Skills(app)
        voice = Voice(app)
        ears = Ears(app)
        brain = Brain(app, skills)
        inited = true
    }

    suspend fun handle(text: String, speak: Boolean = true): String {
        log.update { it + Msg(true, text) }
        val reply = try {
            brain.think(text)
        } catch (e: Exception) {
            "Something went wrong: ${e.message}"
        }
        log.update { it + Msg(false, reply) }
        if (speak) voice.speak(reply)
        return reply
    }
}
