package com.mohithjk.momoai.brain

import org.json.JSONObject

data class ToolExecutionResult(
    val tool: String,
    val ok: Boolean,
    val summary: String,
    val permissionNeeded: String? = null,
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("tool", tool)
        put("ok", ok)
        put("summary", summary)
        if (permissionNeeded != null) put("permissionNeeded", permissionNeeded)
    }
}

data class BrainTurnResult(
    val reply: String,
    val toolResults: List<ToolExecutionResult>,
    val providerUsed: String,
)

interface ToolExecutor {
    suspend fun execute(toolName: String, args: JSONObject): ToolExecutionResult
}
