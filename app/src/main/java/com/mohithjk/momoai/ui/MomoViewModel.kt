package com.mohithjk.momoai.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mohithjk.momoai.MomoApp
import com.mohithjk.momoai.actions.ReminderScheduler
import com.mohithjk.momoai.assets.CatAnimState
import com.mohithjk.momoai.data.ChatMessageEntity
import com.mohithjk.momoai.data.MomoSettings
import com.mohithjk.momoai.data.NoteEntity
import com.mohithjk.momoai.data.ReminderEntity
import com.mohithjk.momoai.data.RoutineEntity
import com.mohithjk.momoai.data.RoutineStep
import com.mohithjk.momoai.overlay.CatUiSnapshot
import com.mohithjk.momoai.voice.VoiceUiState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

class MomoViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as MomoApp).container
    private val dao = container.db.dao()

    val settings: StateFlow<MomoSettings> = container.settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MomoSettings())

    val messages: StateFlow<List<ChatMessageEntity>> = dao.observeMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reminders: StateFlow<List<ReminderEntity>> = dao.observeReminders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notes: StateFlow<List<NoteEntity>> = dao.observeNotes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val routines: StateFlow<List<RoutineEntity>> = dao.observeRoutines()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val voiceState: StateFlow<VoiceUiState> = container.voiceManager.state
    val catSnapshot: StateFlow<CatUiSnapshot> = container.catController.snapshot

    fun sendTextPrompt(text: String) {
        container.voiceManager.submitTextPrompt(text)
    }

    fun toggleMic() {
        val current = voiceState.value.phase
        if (current == com.mohithjk.momoai.voice.VoicePhase.LISTENING) {
            container.voiceManager.stopListening()
        } else {
            container.voiceManager.startListening()
        }
    }

    fun stopSpeaking() {
        container.voiceManager.stopSpeaking()
    }

    fun toggleLanguage() {
        viewModelScope.launch {
            container.settingsRepo.updateSettings { s ->
                s.copy(language = if (s.language.startsWith("hi")) "en-IN" else "hi-IN")
            }
        }
    }

    fun clearChat() {
        viewModelScope.launch {
            dao.clearMessages()
            container.settingsRepo.seedIfEmpty()
        }
    }

    fun updateSettings(transform: (MomoSettings) -> MomoSettings) {
        viewModelScope.launch {
            container.settingsRepo.updateSettings(transform)
        }
    }

    fun startOverlay() = container.catController.startOverlay()
    fun stopOverlay() = container.catController.stopOverlay()
    fun triggerCatBehavior(behavior: String) {
        container.catController.triggerBehavior(behavior)
    }

    fun setCatState(state: CatAnimState) {
        container.catController.setState(state)
    }

    fun toggleRoutine(id: String, enabled: Boolean) {
        viewModelScope.launch { dao.setRoutineEnabled(id, enabled) }
    }

    fun runRoutine(name: String) {
        viewModelScope.launch {
            container.actionExecutor.execute("run_routine", JSONObject().put("routine_name", name))
        }
    }

    fun createRoutine(name: String, stepTool: String, stepArgsJson: String, stepLabel: String) {
        viewModelScope.launch {
            val entity = RoutineEntity(
                id = UUID.randomUUID().toString(),
                name = name.trim(),
                triggerDetail = "Say 'Run ${name.trim()}'",
                stepsJson = RoutineStep.listToJson(
                    listOf(RoutineStep(tool = stepTool, argsJson = stepArgsJson, label = stepLabel)),
                ),
                enabled = true,
            )
            dao.upsertRoutine(entity)
        }
    }

    fun deleteRoutine(id: String) {
        viewModelScope.launch { dao.deleteRoutine(id) }
    }

    fun addReminder(text: String, delayLabel: String) {
        viewModelScope.launch {
            container.actionExecutor.execute(
                "schedule_reminder",
                JSONObject().put("text", text).put("delay_seconds_or_time", delayLabel),
            )
        }
    }

    fun deleteReminder(id: String) {
        viewModelScope.launch {
            ReminderScheduler.cancel(getApplication(), id)
            dao.deleteReminder(id)
        }
    }

    fun addNote(title: String, content: String) {
        viewModelScope.launch {
            container.actionExecutor.execute(
                "manage_notes",
                JSONObject().put("operation", "save").put("title", title).put("content", content),
            )
        }
    }

    fun deleteNote(id: String) {
        viewModelScope.launch { dao.deleteNoteByIdOrTitle(id, "") }
    }
}
