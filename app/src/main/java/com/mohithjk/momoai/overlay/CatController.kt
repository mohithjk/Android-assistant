package com.mohithjk.momoai.overlay

import com.mohithjk.momoai.assets.CatAnimState
import kotlinx.coroutines.flow.StateFlow

data class CatUiSnapshot(
    val overlayRunning: Boolean = false,
    val animState: CatAnimState = CatAnimState.IDLE,
    val captionText: String = "",
    val captionExpanded: Boolean = false,
    val temperLevel: Int = 0,
    val xPx: Int = 0,
    val yPx: Int = 0,
)

interface CatController {
    val snapshot: StateFlow<CatUiSnapshot>
    fun setState(state: CatAnimState)
    fun showCaption(text: String, expand: Boolean = true)
    fun triggerBehavior(behavior: String): Boolean
    fun startOverlay()
    fun stopOverlay()
    fun isOverlayRunning(): Boolean
}
