package com.mohithjk.momoai.brain

import org.json.JSONArray
import org.json.JSONObject

object MomoToolDeclarations {
    private fun prop(type: String, desc: String, enumValues: List<String>? = null): JSONObject =
        JSONObject().apply {
            put("type", type)
            put("description", desc)
            if (enumValues != null) {
                put("enum", JSONArray(enumValues))
            }
        }

    private fun toolSpec(
        name: String,
        description: String,
        properties: Map<String, JSONObject>,
        required: List<String> = emptyList(),
    ): JSONObject {
        val propsObj = JSONObject()
        properties.forEach { (k, v) -> propsObj.put(k, v) }
        val params = JSONObject().apply {
            put("type", "object")
            put("properties", propsObj)
            if (required.isNotEmpty()) put("required", JSONArray(required))
        }
        return JSONObject().apply {
            put("name", name)
            put("description", description)
            put("parameters", params)
        }
    }

    val allToolSpecs: List<JSONObject> = listOf(
        toolSpec(
            name = "open_app",
            description = "Launch an installed Android app by name (e.g., Spotify, WhatsApp, Chrome, Camera, YouTube).",
            properties = mapOf("app_name" to prop("string", "Display name or package hint of the app")),
            required = listOf("app_name"),
        ),
        toolSpec(
            name = "send_whatsapp_message",
            description = "Open WhatsApp with a pre-filled message ready for a contact or phone number.",
            properties = mapOf(
                "contact_or_number" to prop("string", "Contact name or phone number with country code"),
                "message" to prop("string", "Message text to pre-fill"),
            ),
            required = listOf("message"),
        ),
        toolSpec(
            name = "make_call_or_sms",
            description = "Open the phone dialer or SMS composer for a contact or phone number.",
            properties = mapOf(
                "contact_or_number" to prop("string", "Phone number or contact name"),
                "mode" to prop("string", "Action mode", listOf("call", "sms")),
                "message" to prop("string", "Optional SMS body text"),
            ),
            required = listOf("contact_or_number", "mode"),
        ),
        toolSpec(
            name = "set_alarm_or_timer",
            description = "Set an Android alarm for a specific time or start a countdown timer.",
            properties = mapOf(
                "mode" to prop("string", "Alarm or timer", listOf("alarm", "timer")),
                "hour" to prop("integer", "Hour in 24h format (0-23) for alarm"),
                "minute" to prop("integer", "Minute (0-59) for alarm"),
                "duration_seconds" to prop("integer", "Countdown duration in seconds for timer"),
                "label" to prop("string", "Label for the alarm or timer"),
            ),
            required = listOf("mode"),
        ),
        toolSpec(
            name = "control_device_settings",
            description = "Control media/ring volume, brightness, flashlight torch, or open Wi-Fi/Bluetooth/DND panels.",
            properties = mapOf(
                "setting" to prop(
                    "string",
                    "Target device setting",
                    listOf("media_volume", "ring_volume", "brightness", "flashlight", "wifi", "bluetooth", "dnd"),
                ),
                "action_or_value" to prop("string", "Value like 'on', 'off', 'up', 'down', 'mute', or percentage '0'-'100'"),
            ),
            required = listOf("setting", "action_or_value"),
        ),
        toolSpec(
            name = "control_media",
            description = "Play/pause, skip to next, or go to previous track on active media players.",
            properties = mapOf(
                "command" to prop("string", "Media key command", listOf("play_pause", "next", "previous", "stop")),
            ),
            required = listOf("command"),
        ),
        toolSpec(
            name = "search_web_or_youtube",
            description = "Search Google Web or YouTube app/browser for a query.",
            properties = mapOf(
                "query" to prop("string", "Search query"),
                "platform" to prop("string", "Target platform", listOf("web", "youtube")),
            ),
            required = listOf("query", "platform"),
        ),
        toolSpec(
            name = "manage_notes",
            description = "Save, list, or delete personal notes in local Room memory.",
            properties = mapOf(
                "operation" to prop("string", "Operation", listOf("save", "list", "delete")),
                "title" to prop("string", "Note title"),
                "content" to prop("string", "Note body text"),
            ),
            required = listOf("operation"),
        ),
        toolSpec(
            name = "schedule_reminder",
            description = "Schedule a local reminder that alerts with notification, cat pop-up, and spoken TTS when due.",
            properties = mapOf(
                "text" to prop("string", "What to remind the user about"),
                "delay_seconds_or_time" to prop("string", "Duration or clock time like '30s', 'in 5 minutes', 'at 6:30 pm'"),
            ),
            required = listOf("text", "delay_seconds_or_time"),
        ),
        toolSpec(
            name = "run_routine",
            description = "Execute a saved multi-step routine by name (e.g., Study Mode, Party Vibe).",
            properties = mapOf("routine_name" to prop("string", "Name of the routine to execute")),
            required = listOf("routine_name"),
        ),
        toolSpec(
            name = "control_cat",
            description = "Control the floating Momo cat animation or screen position.",
            properties = mapOf(
                "behavior" to prop(
                    "string",
                    "Cat behavior",
                    listOf("dance", "sleep", "jump", "hide_to_edge", "reset_position", "coffee", "read", "siu", "angry"),
                ),
            ),
            required = listOf("behavior"),
        ),
        toolSpec(
            name = "screen_assist_action",
            description = "Read visible screen text or perform Back, Home, Recents, Screenshot, or click text via Accessibility Service.",
            properties = mapOf(
                "action" to prop(
                    "string",
                    "Accessibility action",
                    listOf("read_screen", "back", "home", "recents", "screenshot", "click_text"),
                ),
                "target_text" to prop("string", "Button or node text to click when action is click_text"),
            ),
            required = listOf("action"),
        ),
    )

    fun toOpenAiToolsJson(): JSONArray = JSONArray().apply {
        allToolSpecs.forEach { spec ->
            put(
                JSONObject().apply {
                    put("type", "function")
                    put("function", spec)
                },
            )
        }
    }

    fun toGeminiToolsJson(): JSONArray = JSONArray().apply {
        put(
            JSONObject().apply {
                put("functionDeclarations", JSONArray(allToolSpecs))
            },
        )
    }
}
