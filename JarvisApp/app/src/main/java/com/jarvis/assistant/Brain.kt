package com.jarvis.assistant

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * The brain. Order of attempts:
 *  1. OfflineRouter  - instant rule-based commands, works with no network
 *  2. Claude API     - when online and a key is set (conversation + smart actions)
 *  3. LocalLlm       - on-device model when offline (optional)
 */
class Brain(private val ctx: Context, private val skills: Skills) {

    private val http = OkHttpClient.Builder().callTimeout(40, TimeUnit.SECONDS).build()
    private val turns = ArrayList<Pair<String, String>>()   // (user, assistant)
    private val local by lazy { LocalLlm(ctx) }

    suspend fun think(input: String): String {
        OfflineRouter.route(input)?.let { return skills.run(it) }

        val key = Prefs.get(ctx, Prefs.ANTHROPIC)
        val raw: String? = withContext(Dispatchers.IO) {
            if (key.isNotBlank() && Net.online(ctx)) askClaude(input, key) ?: askLocal(input)
            else askLocal(input)
        }
        if (raw == null) {
            return if (key.isBlank())
                "I only understand built-in commands offline. Add an Anthropic key or a local model in Settings for open conversation."
            else
                "I can't reach my brain right now, and that wasn't a command I know."
        }
        val reply = interpret(raw)
        synchronized(turns) {
            turns.add(input to reply)
            if (turns.size > 12) turns.removeAt(0)
        }
        return reply
    }

    private fun system(): String = """
You are JARVIS, a concise, witty personal assistant running on the user's Android phone. Keep spoken replies short (1-2 sentences).
Reply with ONE JSON object and nothing else:
{"say":"<what you say aloud>","action":{"skill":"<skill name or none>","args":{...}}}
Use an action only when the user wants the phone to DO something. Skills:
${Skills.CATALOG}
What you know about the user:
${skills.recall().ifBlank { "(nothing yet)" }}
Current time: ${SimpleDateFormat("EEEE d MMMM yyyy, h:mm a", Locale.getDefault()).format(Date())}
""".trimIndent()

    private fun askClaude(input: String, key: String): String? = try {
        val msgs = JSONArray()
        synchronized(turns) {
            turns.forEach {
                msgs.put(JSONObject().put("role", "user").put("content", it.first))
                msgs.put(JSONObject().put("role", "assistant").put("content", it.second))
            }
        }
        msgs.put(JSONObject().put("role", "user").put("content", input))
        val body = JSONObject()
            .put("model", Prefs.get(ctx, Prefs.MODEL).ifBlank { "claude-sonnet-5-5" })
            .put("max_tokens", 400)
            .put("system", system())
            .put("messages", msgs)
            .toString()
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", key)
            .header("anthropic-version", "2023-06-01")
            .post(body)
            .build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) null
            else JSONObject(r.body!!.string()).getJSONArray("content").getJSONObject(0).getString("text")
        }
    } catch (e: Exception) {
        null
    }

    private fun askLocal(input: String): String? {
        if (!local.available()) return null
        val prompt = "<start_of_turn>user\n${system()}\n\nUser: $input<end_of_turn>\n<start_of_turn>model\n"
        return local.ask(prompt)
    }

    /** Model output -> run any requested skill -> text to speak. */
    private fun interpret(raw: String): String {
        val s = raw.indexOf('{')
        val e = raw.lastIndexOf('}')
        if (s < 0 || e <= s) return raw.trim()
        return try {
            val j = JSONObject(raw.substring(s, e + 1))
            val say = j.optString("say").ifBlank { null }
            val act = j.optJSONObject("action")
            val skill = act?.optString("skill").orEmpty()
            if (act == null || skill.isBlank() || skill == "none") {
                say ?: raw.trim()
            } else {
                val args = mutableMapOf<String, String>()
                act.optJSONObject("args")?.let { o -> o.keys().forEach { k -> args[k] = o.optString(k) } }
                skills.run(Action(skill, args, say))
            }
        } catch (ex: Exception) {
            raw.trim()
        }
    }
}
