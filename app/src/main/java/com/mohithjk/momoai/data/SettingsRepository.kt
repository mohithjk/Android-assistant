package com.mohithjk.momoai.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class LlmProvider(val id: String, val label: String) {
    GROQ("groq", "Groq Cloud"),
    OPENAI("openai", "OpenAI"),
    GEMINI("gemini", "Gemini"),
    CUSTOM("custom", "Ollama / Custom Server"),
}

enum class SttMode(val id: String, val label: String) {
    ANDROID("android", "Android SpeechRecognizer"),
    GROQ_WHISPER("groq_whisper", "Groq Whisper (whisper-large-v3-turbo)"),
}

data class MomoSettings(
    val provider: LlmProvider = LlmProvider.GROQ,
    val groqApiKey: String = "",
    val groqModel: String = "llama-3.3-70b-versatile",
    val openaiApiKey: String = "",
    val openaiModel: String = "gpt-4o-mini",
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-2.5-flash",
    val customServerUrl: String = "http://127.0.0.1:11434/v1/chat/completions",
    val customModel: String = "llama3.2",
    val language: String = "en-IN",
    val sttMode: SttMode = SttMode.ANDROID,
    val ttsEnabled: Boolean = true,
    val ttsRate: Float = 1.04f,
    val ttsPitch: Float = 1.0f,
    val overlayEnabled: Boolean = false,
    val catSizeDp: Int = 112,
    val catOpacity: Float = 1.0f,
    val mediaGrooveEnabled: Boolean = true,
    val personaPrompt: String =
        "You are Momo, a sharp, witty, low-latency Android AI companion and interactive desktop cat. " +
            "Keep spoken replies punchy (1-2 sentences) in English or Hinglish matching the user, and call Android device tools cleanly.",
) {
    fun toJson(): String = JSONObject().apply {
        put("provider", provider.id)
        put("groqApiKey", groqApiKey)
        put("groqModel", groqModel)
        put("openaiApiKey", openaiApiKey)
        put("openaiModel", openaiModel)
        put("geminiApiKey", geminiApiKey)
        put("geminiModel", geminiModel)
        put("customServerUrl", customServerUrl)
        put("customModel", customModel)
        put("language", language)
        put("sttMode", sttMode.id)
        put("ttsEnabled", ttsEnabled)
        put("ttsRate", ttsRate.toDouble())
        put("ttsPitch", ttsPitch.toDouble())
        put("overlayEnabled", overlayEnabled)
        put("catSizeDp", catSizeDp)
        put("catOpacity", catOpacity.toDouble())
        put("mediaGrooveEnabled", mediaGrooveEnabled)
        put("personaPrompt", personaPrompt)
    }.toString()

    companion object {
        fun fromJson(raw: String?): MomoSettings {
            if (raw.isNullOrBlank()) return MomoSettings()
            return try {
                val o = JSONObject(raw)
                val provId = o.optString("provider", "groq")
                val sttId = o.optString("sttMode", "android")
                MomoSettings(
                    provider = LlmProvider.entries.firstOrNull { it.id == provId } ?: LlmProvider.GROQ,
                    groqApiKey = o.optString("groqApiKey", ""),
                    groqModel = o.optString("groqModel", "llama-3.3-70b-versatile"),
                    openaiApiKey = o.optString("openaiApiKey", ""),
                    openaiModel = o.optString("openaiModel", "gpt-4o-mini"),
                    geminiApiKey = o.optString("geminiApiKey", ""),
                    geminiModel = o.optString("geminiModel", "gemini-2.5-flash"),
                    customServerUrl = o.optString("customServerUrl", "http://127.0.0.1:11434/v1/chat/completions"),
                    customModel = o.optString("customModel", "llama3.2"),
                    language = o.optString("language", "en-IN"),
                    sttMode = SttMode.entries.firstOrNull { it.id == sttId } ?: SttMode.ANDROID,
                    ttsEnabled = o.optBoolean("ttsEnabled", true),
                    ttsRate = o.optDouble("ttsRate", 1.04).toFloat(),
                    ttsPitch = o.optDouble("ttsPitch", 1.0).toFloat(),
                    overlayEnabled = o.optBoolean("overlayEnabled", false),
                    catSizeDp = o.optInt("catSizeDp", 112),
                    catOpacity = o.optDouble("catOpacity", 1.0).toFloat(),
                    mediaGrooveEnabled = o.optBoolean("mediaGrooveEnabled", true),
                    personaPrompt = o.optString("personaPrompt", MomoSettings().personaPrompt),
                )
            } catch (_: Exception) {
                MomoSettings()
            }
        }
    }
}

data class RoutineStep(
    val id: String = UUID.randomUUID().toString(),
    val tool: String,
    val argsJson: String,
    val label: String,
    val delayMs: Long = 350L,
) {
    companion object {
        fun listFromJson(raw: String): List<RoutineStep> = try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        RoutineStep(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            tool = o.optString("tool", ""),
                            argsJson = o.optString("argsJson", "{}"),
                            label = o.optString("label", ""),
                            delayMs = o.optLong("delayMs", 350L),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }

        fun listToJson(steps: List<RoutineStep>): String = JSONArray().apply {
            steps.forEach { s ->
                put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("tool", s.tool)
                        put("argsJson", s.argsJson)
                        put("label", s.label)
                        put("delayMs", s.delayMs)
                    },
                )
            }
        }.toString()
    }
}

class SettingsRepository(private val dao: MomoDao) {
    val settingsFlow: Flow<MomoSettings> = dao.observeKv("settings").map { MomoSettings.fromJson(it) }

    suspend fun getSettings(): MomoSettings = MomoSettings.fromJson(dao.getKv("settings"))

    suspend fun updateSettings(transform: (MomoSettings) -> MomoSettings): MomoSettings {
        val next = transform(getSettings())
        dao.putKv(KvEntryEntity("settings", next.toJson(), System.currentTimeMillis()))
        return next
    }

    suspend fun seedIfEmpty() {
        if (dao.getKv("settings") == null) {
            dao.putKv(KvEntryEntity("settings", MomoSettings().toJson(), System.currentTimeMillis()))
        }
        if (dao.getRecentMessages(1).isEmpty()) {
            dao.insertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    role = "assistant",
                    content = "Meow! Momo AI is ready. Tap the mic or ask me to open apps, set reminders, toggle flashlight, or make the cat dance!",
                    source = "system",
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
        if (dao.getAllRoutines().isEmpty()) {
            dao.upsertRoutine(
                RoutineEntity(
                    id = "routine-study-mode",
                    name = "Study Mode",
                    triggerDetail = "Say 'Run Study Mode'",
                    stepsJson = RoutineStep.listToJson(
                        listOf(
                            RoutineStep(
                                tool = "control_device_settings",
                                argsJson = """{"setting":"media_volume","action_or_value":"20"}""",
                                label = "Lower media volume to 20%",
                            ),
                            RoutineStep(
                                tool = "set_alarm_or_timer",
                                argsJson = """{"mode":"timer","duration_seconds":1500,"label":"Focus Sprint"}""",
                                label = "Start 25m Focus Timer",
                            ),
                            RoutineStep(
                                tool = "control_cat",
                                argsJson = """{"behavior":"sleep"}""",
                                label = "Put Momo into quiet nap mode",
                            ),
                        ),
                    ),
                    enabled = true,
                ),
            )
            dao.upsertRoutine(
                RoutineEntity(
                    id = "routine-party-vibe",
                    name = "Party Vibe",
                    triggerDetail = "Say 'Run Party Vibe'",
                    stepsJson = RoutineStep.listToJson(
                        listOf(
                            RoutineStep(
                                tool = "control_device_settings",
                                argsJson = """{"setting":"media_volume","action_or_value":"80"}""",
                                label = "Boost media volume to 80%",
                            ),
                            RoutineStep(
                                tool = "control_media",
                                argsJson = """{"command":"play_pause"}""",
                                label = "Play / Resume music",
                            ),
                            RoutineStep(
                                tool = "control_cat",
                                argsJson = """{"behavior":"dance"}""",
                                label = "Make Momo dance",
                            ),
                        ),
                    ),
                    enabled = true,
                ),
            )
        }
    }
}
