package com.mohithjk.momoai.brain

import org.json.JSONObject
import java.util.Locale

class LocalIntentRouter(private val executor: ToolExecutor) {

    suspend fun run(prompt: String): BrainTurnResult {
        val trimmed = prompt.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val results = mutableListOf<ToolExecutionResult>()

        // 1. Accessibility / Screen Assist
        if (lower.contains("read screen") || lower.contains("what's on screen") || lower.contains("whats on screen")) {
            val res = executor.execute("screen_assist_action", JSONObject().put("action", "read_screen"))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        if (lower == "go back" || lower == "back") {
            val res = executor.execute("screen_assist_action", JSONObject().put("action", "back"))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        if (lower == "go home" || lower == "home screen") {
            val res = executor.execute("screen_assist_action", JSONObject().put("action", "home"))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        if (lower.contains("screenshot") || lower.contains("capture screen")) {
            val res = executor.execute("screen_assist_action", JSONObject().put("action", "screenshot"))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        Regex("""^(?:click|tap|press)\s+(.+)$""", RegexOption.IGNORE_CASE).find(trimmed)?.let { m ->
            val target = m.groupValues[1].trim()
            val res = executor.execute(
                "screen_assist_action",
                JSONObject().put("action", "click_text").put("target_text", target),
            )
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }

        // 2. Reminders
        if (lower.contains("remind me") || lower.contains("reminder")) {
            val timeRegex = Regex(
                """\b((?:in\s+\d+(?:\.\d+)?\s*(?:seconds?|secs?|s|minutes?|mins?|m|hours?|hrs?|h))|(?:at\s+\d{1,2}(?::\d{2})?\s*(?:am|pm)?))\b""",
                RegexOption.IGNORE_CASE,
            )
            val timeMatch = timeRegex.find(trimmed)
            val delayStr = timeMatch?.value?.trim() ?: "in 5 minutes"
            val cleaned = trimmed
                .replace(Regex("""^(?:hey\s+momo[, ]*)?(?:please\s+)?(?:remind\s+me|set\s+a\s+reminder(?:\s+for)?)\s*""", RegexOption.IGNORE_CASE), "")
                .replace(timeMatch?.value ?: "", "")
                .replace(Regex("""^\s*(?:to|that|about)\s+""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .ifBlank { "Check your reminder!" }
            val res = executor.execute(
                "schedule_reminder",
                JSONObject().put("text", cleaned).put("delay_seconds_or_time", delayStr),
            )
            results += res
            return BrainTurnResult("Got it! I'll remind you $delayStr to $cleaned.", results, "local-intent")
        }

        // 3. Alarms & Timers
        if (lower.contains("timer")) {
            val numMatch = Regex("""(\d+)\s*(seconds?|secs?|s|minutes?|mins?|m|hours?|hrs?|h)""", RegexOption.IGNORE_CASE).find(trimmed)
            val secs = if (numMatch != null) {
                val n = numMatch.groupValues[1].toIntOrNull() ?: 60
                val unit = numMatch.groupValues[2].lowercase(Locale.ROOT)
                when {
                    unit.startsWith("h") -> n * 3600
                    unit.startsWith("m") -> n * 60
                    else -> n
                }
            } else 300
            val res = executor.execute(
                "set_alarm_or_timer",
                JSONObject().put("mode", "timer").put("duration_seconds", secs).put("label", "Momo Timer"),
            )
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        if (lower.contains("alarm")) {
            val clockMatch = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""", RegexOption.IGNORE_CASE).find(trimmed)
            var hour = clockMatch?.groupValues?.get(1)?.toIntOrNull() ?: 7
            val minute = clockMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0
            val mer = clockMatch?.groupValues?.get(3)?.lowercase(Locale.ROOT) ?: ""
            if (mer == "pm" && hour < 12) hour += 12
            if (mer == "am" && hour == 12) hour = 0
            val res = executor.execute(
                "set_alarm_or_timer",
                JSONObject().put("mode", "alarm").put("hour", hour.coerceIn(0, 23)).put("minute", minute.coerceIn(0, 59)).put("label", "Momo Alarm"),
            )
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }

        // 4. WhatsApp / Call / SMS
        if (lower.contains("whatsapp")) {
            val msgMatch = Regex("""(?:message|msg|text|send)\s+([a-z0-9_+]+)\s+(.+)""", RegexOption.IGNORE_CASE).find(trimmed)
            val contact = msgMatch?.groupValues?.get(1)?.trim() ?: ""
            val message = msgMatch?.groupValues?.get(2)?.trim() ?: ""
            val res = if (message.isNotBlank()) {
                executor.execute(
                    "send_whatsapp_message",
                    JSONObject().put("contact_or_number", contact).put("message", message),
                )
            } else {
                executor.execute("open_app", JSONObject().put("app_name", "WhatsApp"))
            }
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        if (lower.startsWith("call ") || lower.contains("dial ")) {
            val target = trimmed.replace(Regex("""^(?:please\s+)?(?:call|dial)\s+""", RegexOption.IGNORE_CASE), "").trim()
            val res = executor.execute("make_call_or_sms", JSONObject().put("contact_or_number", target).put("mode", "call"))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        if (lower.startsWith("sms ") || lower.startsWith("text ")) {
            val parts = trimmed.replace(Regex("""^(?:sms|text)\s+""", RegexOption.IGNORE_CASE), "").trim().split(" ", limit = 2)
            val target = parts.firstOrNull().orEmpty()
            val body = parts.getOrNull(1).orEmpty()
            val res = executor.execute(
                "make_call_or_sms",
                JSONObject().put("contact_or_number", target).put("mode", "sms").put("message", body),
            )
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }

        // 5. Device Settings (Flashlight, Volume, Brightness, WiFi, Bluetooth, DND)
        if (lower.contains("flashlight") || lower.contains("torch")) {
            val on = !lower.contains("off") && !lower.contains("disable")
            val res = executor.execute(
                "control_device_settings",
                JSONObject().put("setting", "flashlight").put("action_or_value", if (on) "on" else "off"),
            )
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        if (lower.contains("volume") || lower.contains("mute") || lower.contains("unmute")) {
            val pct = Regex("""\b(\d{1,3})\b""").find(lower)?.groupValues?.get(1)
            val valStr = when {
                pct != null -> pct
                lower.contains("unmute") -> "60"
                lower.contains("mute") -> "mute"
                lower.contains("up") || lower.contains("increase") || lower.contains("louder") -> "up"
                lower.contains("down") || lower.contains("decrease") || lower.contains("lower") -> "down"
                else -> "up"
            }
            val setting = if (lower.contains("ring")) "ring_volume" else "media_volume"
            val res = executor.execute(
                "control_device_settings",
                JSONObject().put("setting", setting).put("action_or_value", valStr),
            )
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        if (lower.contains("wifi") || lower.contains("wi-fi")) {
            val res = executor.execute("control_device_settings", JSONObject().put("setting", "wifi").put("action_or_value", "panel"))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        if (lower.contains("bluetooth")) {
            val res = executor.execute("control_device_settings", JSONObject().put("setting", "bluetooth").put("action_or_value", "panel"))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        if (lower.contains("do not disturb") || lower.contains("dnd")) {
            val res = executor.execute("control_device_settings", JSONObject().put("setting", "dnd").put("action_or_value", "panel"))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        if (lower.contains("brightness")) {
            val valStr = Regex("""\b(\d{1,3})\b""").find(lower)?.groupValues?.get(1) ?: "panel"
            val res = executor.execute("control_device_settings", JSONObject().put("setting", "brightness").put("action_or_value", valStr))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }

        // 6. Media playback
        if (lower.contains("pause") || lower.contains("resume") || lower.contains("play music") || lower.contains("play song") ||
            lower.contains("next song") || lower.contains("next track") || lower.contains("previous song") || lower.contains("prev track")
        ) {
            val cmd = when {
                lower.contains("next") || lower.contains("skip") -> "next"
                lower.contains("prev") -> "previous"
                else -> "play_pause"
            }
            val res = executor.execute("control_media", JSONObject().put("command", cmd))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }

        // 7. Web / YouTube Search
        if (lower.contains("youtube") && (lower.contains("search") || lower.contains("play ") || lower.contains("find "))) {
            val q = trimmed.replace(Regex("""^(?:search|play|find)\s+(?:youtube\s+(?:for\s+)?)?""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s+on\s+youtube$""", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { trimmed }
            val res = executor.execute("search_web_or_youtube", JSONObject().put("query", q).put("platform", "youtube"))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }
        if (lower.startsWith("search ") || lower.startsWith("google ")) {
            val q = trimmed.replace(Regex("""^(?:search(?:\s+for)?|google)\s+""", RegexOption.IGNORE_CASE), "").trim()
            val res = executor.execute("search_web_or_youtube", JSONObject().put("query", q).put("platform", "web"))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }

        // 8. Notes
        if (lower.startsWith("note ") || lower.contains("take a note") || lower.contains("save note") || lower.contains("list notes")) {
            return if (lower.contains("list") || lower.contains("show")) {
                val res = executor.execute("manage_notes", JSONObject().put("operation", "list"))
                results += res
                BrainTurnResult(res.summary, results, "local-intent")
            } else {
                val content = trimmed
                    .replace(Regex("""^(?:take\s+a\s+note|save\s+note|note)\s*:?\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { "Quick note" }
                val res = executor.execute(
                    "manage_notes",
                    JSONObject().put("operation", "save").put("title", content.take(36)).put("content", content),
                )
                results += res
                BrainTurnResult(res.summary, results, "local-intent")
            }
        }

        // 9. Routines
        if (lower.contains("routine") || lower.contains("study mode") || lower.contains("party vibe") || lower.startsWith("run ")) {
            val query = trimmed.replace(Regex("""^(?:run|start|activate)\s+(?:routine\s+)?""", RegexOption.IGNORE_CASE), "").trim()
            val res = executor.execute("run_routine", JSONObject().put("routine_name", query.ifBlank { "Study Mode" }))
            results += res
            return BrainTurnResult(res.summary, results, "local-intent")
        }

        // 10. Cat Control
        if (lower.contains("dance") || lower.contains("sleep") || lower.contains("nap") || lower.contains("jump") ||
            lower.contains("coffee") || lower.contains("read") || lower.contains("siu") || lower.contains("hide cat") ||
            lower.contains("reset cat")
        ) {
            val behavior = when {
                lower.contains("dance") -> "dance"
                lower.contains("sleep") || lower.contains("nap") -> "sleep"
                lower.contains("jump") -> "jump"
                lower.contains("coffee") -> "coffee"
                lower.contains("read") -> "read"
                lower.contains("siu") -> "siu"
                lower.contains("hide") -> "hide_to_edge"
                lower.contains("reset") -> "reset_position"
                else -> "dance"
            }
            val res = executor.execute("control_cat", JSONObject().put("behavior", behavior))
            results += res
            return BrainTurnResult("Watch Momo do '$behavior'!", results, "local-intent")
        }

        // 11. Open App
        if (lower.startsWith("open ") || lower.startsWith("launch ")) {
            val appName = trimmed.replace(Regex("""^(?:open|launch)\s+""", RegexOption.IGNORE_CASE), "").trim()
            if (appName.isNotBlank()) {
                val res = executor.execute("open_app", JSONObject().put("app_name", appName))
                results += res
                return BrainTurnResult(res.summary, results, "local-intent")
            }
        }

        return BrainTurnResult(
            reply = "Meow! I'm running in offline local mode — add a Groq, OpenAI, Gemini, or Ollama endpoint in Settings for full conversation, or try 'Open Spotify', 'Flashlight on', 'Remind me in 1 minute to stretch', or 'Dance'!",
            toolResults = emptyList(),
            providerUsed = "local-intent",
        )
    }
}
