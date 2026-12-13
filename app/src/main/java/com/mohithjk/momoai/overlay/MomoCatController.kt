package com.mohithjk.momoai.overlay

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import com.mohithjk.momoai.assets.CatAnimState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

sealed interface CatCommand {
    data class SetState(val state: CatAnimState) : CatCommand
    data class ShowCaption(val text: String, val expand: Boolean) : CatCommand
    data class TriggerBehavior(val behavior: String) : CatCommand
}

class MomoCatController(private val context: Context) : CatController {
    private val _snapshot = MutableStateFlow(CatUiSnapshot())
    override val snapshot: StateFlow<CatUiSnapshot> = _snapshot.asStateFlow()

    private val _commands = MutableSharedFlow<CatCommand>(extraBufferCapacity = 24)
    val commands: SharedFlow<CatCommand> = _commands.asSharedFlow()

    override fun setState(state: CatAnimState) {
        _snapshot.update { it.copy(animState = state) }
        _commands.tryEmit(CatCommand.SetState(state))
    }

    override fun showCaption(text: String, expand: Boolean) {
        _snapshot.update { it.copy(captionText = text, captionExpanded = expand) }
        _commands.tryEmit(CatCommand.ShowCaption(text, expand))
    }

    override fun triggerBehavior(behavior: String): Boolean {
        val norm = behavior.trim().lowercase(Locale.ROOT)
        val mappedState = when (norm) {
            "dance" -> CatAnimState.DANCING
            "sleep" -> CatAnimState.SLEEPING
            "coffee" -> CatAnimState.COFFEE
            "read" -> CatAnimState.READING
            "siu" -> CatAnimState.SIU
            "angry" -> CatAnimState.ANGRY
            "idle", "wake" -> CatAnimState.IDLE
            "jump", "hide_to_edge", "reset_position" -> null
            else -> return false
        }
        if (mappedState != null) {
            _snapshot.update { it.copy(animState = mappedState) }
        }
        _commands.tryEmit(CatCommand.TriggerBehavior(norm))
        return true
    }

    override fun startOverlay() {
        if (!Settings.canDrawOverlays(context)) return
        val intent = Intent(context, MomoOverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    override fun stopOverlay() {
        context.stopService(Intent(context, MomoOverlayService::class.java))
        _snapshot.update { it.copy(overlayRunning = false) }
    }

    override fun isOverlayRunning(): Boolean = _snapshot.value.overlayRunning

    internal fun updateRunning(running: Boolean) {
        _snapshot.update { it.copy(overlayRunning = running) }
    }

    internal fun updatePhysicsSnapshot(state: CatAnimState, temper: Int, x: Int, y: Int) {
        _snapshot.update { it.copy(animState = state, temperLevel = temper, xPx = x, yPx = y) }
    }
}
