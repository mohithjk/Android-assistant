package com.mohithjk.momoai.brain

import com.mohithjk.momoai.data.ChatMessageEntity
import com.mohithjk.momoai.data.LlmProvider
import com.mohithjk.momoai.data.MomoDao
import com.mohithjk.momoai.data.MomoSettings
import com.mohithjk.momoai.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

class MomoBrain(
    private val dao: MomoDao,
    private val settingsRepo: SettingsRepository,
    private val executor: ToolExecutor,
) {
    private val localRouter = LocalIntentRouter(executor)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun handleUserPrompt(prompt: String, source: String = "text"): BrainTurnResult {
        val trimmed = prompt.trim()
        if (trimmed.isBlank()) {
            return BrainTurnResult("", emptyList(), "none")
        }

        // Persist user turn
        dao.insertMessage(
            ChatMessageEntity(
                id = UUID.randomUUID().toString(),
                role = "user",
                content = trimmed,
                source = source,
                createdAt = System.currentTimeMillis(),
            ),
        )

        val settings = settingsRepo.getSettings()
        val recentHistory = dao.getRecentMessages(10).reversed().dropLast(1)

        val turn = runCloudOrFallback(trimmed, recentHistory, settings)

        val toolJson = if (turn.toolResults.isNotEmpty()) {
            JSONArray().apply { turn.toolResults.forEach { put(it.toJsonObject()) } }.toString()
        } else {
            null
        }

        dao.insertMessage(
            ChatMessageEntity(
                id = UUID.randomUUID().toString(),
                role = "assistant",
                content = turn.reply,
                source = turn.providerUsed,
                toolCallJson = toolJson,
                createdAt = System.currentTimeMillis(),
            ),
        )
        return turn
    }

    private suspend fun runCloudOrFallback(
        prompt: String,
        history: List<ChatMessageEntity>,
        settings: MomoSettings,
    ): BrainTurnResult = withContext(Dispatchers.IO) {
        val hasCreds = when (settings.provider) {
            LlmProvider.GROQ -> settings.groqApiKey.isNotBlank()
            LlmProvider.OPENAI -> settings.openaiApiKey.isNotBlank()
            LlmProvider.GEMINI -> settings.geminiApiKey.isNotBlank()
            LlmProvider.CUSTOM -> settings.customServerUrl.isNotBlank()
        }

        if (!hasCreds) {
            return@withContext localRouter.run(prompt)
        }

        val langHint = if (settings.language.startsWith("hi")) {
            "User language preference is Hindi/Hinglish; reply naturally in concise Hinglish or Hindi."
        } else {
            "Reply concisely in English (1-2 sentences) unless the user speaks Hindi/Hinglish."
        }
        val systemPrompt = "${settings.personaPrompt}\n$langHint"

        val cloudResult = when (settings.provider) {
            LlmProvider.GROQ -> callGroqWithFallback(prompt, history, systemPrompt, settings)
            LlmProvider.OPENAI -> callOpenAiCompatible(
                url = "https://api.openai.com/v1/chat/completions",
                apiKey = settings.openaiApiKey,
                model = settings.openaiModel.ifBlank { "gpt-4o-mini" },
                prompt = prompt,
                history = history,
                systemPrompt = systemPrompt,
                providerTag = "openai",
            )
            LlmProvider.CUSTOM -> callOpenAiCompatible(
                url = settings.customServerUrl.trim(),
                apiKey = "",
                model = settings.customModel.ifBlank { "llama3.2" },
                prompt = prompt,
                history = history,
                systemPrompt = systemPrompt,
                providerTag = "custom",
            )
            LlmProvider.GEMINI -> callGemini(prompt, history, systemPrompt, settings)
        }

        cloudResult ?: localRouter.run(prompt)
    }

    private suspend fun callGroqWithFallback(
        prompt: String,
        history: List<ChatMessageEntity>,
        systemPrompt: String,
        settings: MomoSettings,
    ): BrainTurnResult? {
        val apiKey = settings.groqApiKey.trim()
        val preferred = settings.groqModel.ifBlank { "llama-3.3-70b-versatile" }
        val candidates = mutableListOf(preferred)
        var discovered = false

        var idx = 0
        while (idx < candidates.size) {
            val model = candidates[idx]
            idx++
            val attempt = callOpenAiCompatibleRaw(
                url = "https://api.groq.com/openai/v1/chat/completions",
                apiKey = apiKey,
                model = model,
                prompt = prompt,
                history = history,
                systemPrompt = systemPrompt,
            )
            if (attempt.first == 200 && attempt.second != null) {
                return parseOpenAiResponse(attempt.second!!, "groq ($model)")
            }
            if (attempt.first == 401 || attempt.first == 403) {
                return null
            }
            if (!discovered && (attempt.first == 400 || attempt.first == 404)) {
                discovered = true
                discoverGroqChatModels(apiKey).forEach { m ->
                    if (!candidates.contains(m)) candidates.add(m)
                }
            }
        }
        return null
    }

    private fun discoverGroqChatModels(apiKey: String): List<String> {
        return try {
            val req = Request.Builder()
                .url("https://api.groq.com/openai/v1/models")
                .header("Authorization", "Bearer $apiKey")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
                val ids = mutableListOf<String>()
                for (i in 0 until data.length()) {
                    val item = data.getJSONObject(i)
                    val id = item.optString("id")
                    val active = item.optBoolean("active", true)
                    if (id.isNotBlank() && active && !Regex("whisper|tts|guard|orpheus|playai|embed|rerank|moderation", RegexOption.IGNORE_CASE).containsMatchIn(id)) {
                        ids += id
                    }
                }
                ids.sortedBy { id ->
                    when {
                        id.contains("llama-3.3-70b", true) -> 0
                        id.contains("llama-4", true) -> 1
                        id.contains("qwen", true) -> 2
                        id.contains("llama-3.1-8b", true) -> 3
                        else -> 5
                    }
                }.take(5)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun callOpenAiCompatible(
        url: String,
        apiKey: String,
        model: String,
        prompt: String,
        history: List<ChatMessageEntity>,
        systemPrompt: String,
        providerTag: String,
    ): BrainTurnResult? {
        val (code, json) = callOpenAiCompatibleRaw(url, apiKey, model, prompt, history, systemPrompt)
        if (code in 200..299 && json != null) {
            return parseOpenAiResponse(json, "$providerTag ($model)")
        }
        return null
    }

    private fun callOpenAiCompatibleRaw(
        url: String,
        apiKey: String,
        model: String,
        prompt: String,
        history: List<ChatMessageEntity>,
        systemPrompt: String,
    ): Pair<Int, JSONObject?> {
        return try {
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                history.forEach { msg ->
                    if (msg.role == "user" || msg.role == "assistant") {
                        put(JSONObject().put("role", msg.role).put("content", msg.content))
                    }
                }
                put(JSONObject().put("role", "user").put("content", prompt))
            }
            val payload = JSONObject().apply {
                put("model", model)
                put("messages", messages)
                put("tools", MomoToolDeclarations.toOpenAiToolsJson())
                put("tool_choice", "auto")
            }
            val builder = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .header("Content-Type", "application/json")
            if (apiKey.isNotBlank()) {
                builder.header("Authorization", "Bearer $apiKey")
            }
            client.newCall(builder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val parsed = raw.takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() }
                resp.code to parsed
            }
        } catch (_: Exception) {
            -1 to null
        }
    }

    private suspend fun parseOpenAiResponse(data: JSONObject, providerUsed: String): BrainTurnResult {
        val msg = data.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
        val content = msg?.optString("content", "")?.takeIf { it != "null" }.orEmpty()
        val toolCalls = msg?.optJSONArray("tool_calls")
        val toolResults = mutableListOf<ToolExecutionResult>()
        if (toolCalls != null) {
            for (i in 0 until toolCalls.length()) {
                val tc = toolCalls.optJSONObject(i) ?: continue
                val fn = tc.optJSONObject("function") ?: continue
                val name = fn.optString("name")
                val argsStr = fn.optString("arguments", "{}")
                val argsObj = runCatching { JSONObject(argsStr) }.getOrDefault(JSONObject())
                if (name.isNotBlank()) {
                    toolResults += executor.execute(name, argsObj)
                }
            }
        }
        val finalReply = content.ifBlank {
            if (toolResults.isNotEmpty()) toolResults.joinToString(" · ") { it.summary } else "Done!"
        }
        return BrainTurnResult(finalReply, toolResults, providerUsed)
    }

    private suspend fun callGemini(
        prompt: String,
        history: List<ChatMessageEntity>,
        systemPrompt: String,
        settings: MomoSettings,
    ): BrainTurnResult? {
        return try {
            val model = settings.geminiModel.ifBlank { "gemini-2.5-flash" }
            val key = URLEncoder.encode(settings.geminiApiKey.trim(), "UTF-8")
            val url = "https://generativelanguage.googleapis.com/v1beta/models/${URLEncoder.encode(model, "UTF-8")}:generateContent?key=$key"
            val contents = JSONArray().apply {
                history.forEach { m ->
                    val r = if (m.role == "user") "user" else "model"
                    put(JSONObject().put("role", r).put("parts", JSONArray().put(JSONObject().put("text", m.content))))
                }
                put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt))))
            }
            val payload = JSONObject().apply {
                put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                put("contents", contents)
                put("tools", MomoToolDeclarations.toGeminiToolsJson())
            }
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            val data = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                JSONObject(resp.body?.string().orEmpty())
            }
            val parts = data.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                ?: return null
            val textBuilder = StringBuilder()
            val toolResults = mutableListOf<ToolExecutionResult>()
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                val t = p.optString("text")
                if (t.isNotBlank()) textBuilder.append(t)
                val fc = p.optJSONObject("functionCall")
                if (fc != null) {
                    val name = fc.optString("name")
                    val args = fc.optJSONObject("args") ?: JSONObject()
                    if (name.isNotBlank()) {
                        toolResults += executor.execute(name, args)
                    }
                }
            }
            val reply = textBuilder.toString().trim().ifBlank {
                if (toolResults.isNotEmpty()) toolResults.joinToString(" · ") { it.summary } else "Done!"
            }
            BrainTurnResult(reply, toolResults, "gemini ($model)")
        } catch (_: Exception) {
            null
        }
    }
}
