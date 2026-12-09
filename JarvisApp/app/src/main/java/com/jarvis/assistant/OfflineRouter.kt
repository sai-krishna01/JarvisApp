package com.jarvis.assistant

/**
 * Instant, offline command understanding. No network, no model, no latency.
 * Returns null when the sentence isn't a known command (the Brain then asks an LLM).
 */
object OfflineRouter {

    fun route(raw: String): Action? {
        val t = raw.lowercase().trim().trimEnd('.', '!', '?')
            .replace(Regex("^(hey |ok |okay )?jarvis[, ]*"), "")
            .replace(Regex("^(please |can you |could you )"), "")
            .trim()
        if (t.isEmpty()) return null

        fun m(p: String) = Regex(p).matchEntire(t)
        fun has(p: String) = Regex(p).containsMatchIn(t)

        // ---- calls (before generic open/close) ----
        if (m("(?:answer|pick up|accept|receive)(?: the| this)?(?: incoming)?(?: call| phone)?") != null)
            return Action("call_answer")
        if (m("(?:reject|decline|end|cut|disconnect|drop)(?: the| this)?(?: incoming)? call|hang ?up|reject|decline") != null)
            return Action("call_end")

        // ---- system buttons ----
        if (m("(?:go )?(?:to )?(?:the )?home(?: screen)?") != null) return Action("system", mapOf("do" to "home"))
        if (m("go back|back") != null) return Action("system", mapOf("do" to "back"))
        if (m("(?:show |open )?(?:the )?recent apps|(?:show |open )?recents") != null) return Action("system", mapOf("do" to "recents"))
        if (m("(?:take (?:a )?)?screenshot") != null) return Action("system", mapOf("do" to "screenshot"))
        if (m("lock(?: the)?(?: screen| phone)?") != null) return Action("system", mapOf("do" to "lock"))
        if (m("(?:show |open )?(?:the )?notifications?") != null) return Action("system", mapOf("do" to "notifications"))
        if (m("(?:open )?quick settings") != null) return Action("system", mapOf("do" to "quick_settings"))

        // ---- messaging / calling ----
        m("(?:text|message|sms)\\s+(.+?)\\s+(?:saying|that says|say|with)\\s+(.+)")?.let {
            return Action("send_sms", mapOf("to" to it.groupValues[1], "text" to it.groupValues[2]))
        }
        m("(?:call|phone|dial|ring)\\s+(.+)")?.let {
            return Action("dial", mapOf("who" to it.groupValues[1]))
        }

        // ---- device toggles ----
        if (has("flashlight|torch")) {
            val st = when {
                has("\\boff\\b") -> "off"
                has("\\bon\\b") -> "on"
                else -> "toggle"
            }
            return Action("flashlight", mapOf("state" to st))
        }
        if (has("volume up|louder|increase (?:the )?volume|turn it up")) return Action("volume", mapOf("level" to "up"))
        if (has("volume down|quieter|lower (?:the )?volume|decrease (?:the )?volume|turn it down")) return Action("volume", mapOf("level" to "down"))
        m("(?:set )?(?:the )?volume (?:to )?(\\d{1,3})(?: percent|%)?")?.let {
            return Action("volume", mapOf("level" to it.groupValues[1]))
        }
        if (has("wi-?fi|internet settings")) return Action("settings_panel", mapOf("panel" to "wifi"))
        if (has("bluetooth")) return Action("settings_panel", mapOf("panel" to "bluetooth"))
        if (has("battery")) return Action("battery")
        if (has("what(?:'s| is) the time|what time is it|^time$|(?:today's|the) date|what day is it|what(?:'s| is) the date"))
            return Action("time_date")

        // ---- timers / alarms ----
        m("(?:set )?(?:a )?timer (?:for )?(\\d+)\\s*(second|sec|minute|min|hour|hr)s?")?.let {
            val n = it.groupValues[1].toInt()
            val secs = when (it.groupValues[2]) {
                "second", "sec" -> n
                "minute", "min" -> n * 60
                else -> n * 3600
            }
            return Action("timer", mapOf("seconds" to secs.toString()))
        }
        m("(?:set )?(?:an? )?alarm (?:for|at) (\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?")?.let {
            var h = it.groupValues[1].toInt()
            val min = it.groupValues[2].ifBlank { "0" }
            when (it.groupValues[3]) {
                "pm" -> if (h < 12) h += 12
                "am" -> if (h == 12) h = 0
            }
            return Action("alarm", mapOf("hour" to h.toString(), "minute" to min))
        }

        // ---- memory ----
        if (m("what do you (?:remember|know about me)|what have you remembered") != null) return Action("recall")
        m("remember (?:that )?(.+)")?.let { return Action("remember", mapOf("text" to it.groupValues[1])) }

        // ---- web / media / maps ----
        m("(?:navigate|directions|take me) to\\s+(.+)")?.let { return Action("navigate", mapOf("place" to it.groupValues[1])) }
        m("(?:search|google|look up|search for)\\s+(.+)")?.let { return Action("web_search", mapOf("query" to it.groupValues[1])) }
        m("play\\s+(.+?)(?: on youtube)?")?.let { return Action("play_media", mapOf("query" to it.groupValues[1])) }

        // ---- apps ----
        m("(?:close|kill|quit|exit|force stop|shut down|stop)\\s+(.+)")?.let {
            return Action("close_app", mapOf("name" to it.groupValues[1]))
        }
        m("(?:open|launch|start|run)\\s+(.+)")?.let {
            return Action("open_app", mapOf("name" to it.groupValues[1]))
        }

        // ---- small talk ----
        if (m("(?:hi|hello|hey|good (?:morning|afternoon|evening))(?: jarvis)?|are you there") != null)
            return Action("none", say = "At your service.")
        if (m("who are you|what are you") != null)
            return Action("none", say = "I'm Jarvis, your personal assistant. I can open and close apps, handle calls, send texts, and answer questions.")

        return null
    }
}
