package com.mohithjk.momoai.overlay

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.ImageDecoderDecoder
import com.mohithjk.momoai.MainActivity
import com.mohithjk.momoai.MomoApp
import com.mohithjk.momoai.R
import com.mohithjk.momoai.assets.CatAnimState
import com.mohithjk.momoai.assets.CatSoundEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MomoOverlayService : LifecycleService(), SavedStateRegistryOwner {

    private val savedStateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    private lateinit var windowManager: WindowManager
    private lateinit var layoutParams: WindowManager.LayoutParams
    private var overlayView: ComposeView? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val physics = CatPhysicsEngine()
    private lateinit var soundPlayer: CatSoundPlayer
    private val mainHandler = Handler(Looper.getMainLooper())
    private var physicsJob: Job? = null
    private var audioCallback: AudioManager.AudioPlaybackCallback? = null

    private var currentCatSizePx = 300
    private var lastFrameNs = System.nanoTime()

    private val appContainer by lazy { (application as MomoApp).container }

    override fun onCreate() {
        savedStateController.performRestore(null)
        super.onCreate()

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        soundPlayer = CatSoundPlayer(this)

        startForegroundNotification()
        attachOverlayWindow()
        observeSettingsAndCommands()
        registerMediaGrooveWatcher()
        startPhysicsLoop()

        appContainer.catController.updateRunning(true)
        appContainer.catController.setState(CatAnimState.HERO_ENTRANCE)
        soundPlayer.playEffect(CatSoundEffect.HEY)
        mainHandler.postDelayed({
            if (physics.state == CatAnimState.HERO_ENTRANCE) {
                physics.state = CatAnimState.IDLE
                appContainer.catController.setState(CatAnimState.IDLE)
            }
        }, 1600L)
    }

    private fun startForegroundNotification() {
        val openIntent = PendingIntent.getActivity(
            this,
            1001,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(this, MomoApp.CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_momo_tile)
            .setContentTitle("Momo Cat Active")
            .setContentText("Tap Momo on screen to talk, long-press to open Studio.")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
        startForeground(1001, notif)
    }

    private fun attachOverlayWindow() {
        val metrics = resources.displayMetrics
        currentCatSizePx = (112 * metrics.density).toInt()
        physics.updateBounds(metrics.widthPixels, metrics.heightPixels, currentCatSizePx)
        physics.resetToDefault(metrics.widthPixels, metrics.heightPixels, currentCatSizePx)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = physics.x.toInt()
            y = physics.y.toInt()
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@MomoOverlayService)
            setViewTreeSavedStateRegistryOwner(this@MomoOverlayService)
            setContent {
                MomoOverlayContent()
            }
        }
        overlayView = view
        windowManager.addView(view, layoutParams)
    }

    private fun observeSettingsAndCommands() {
        serviceScope.launch {
            appContainer.settingsRepo.settingsFlow.collectLatest { s ->
                val density = resources.displayMetrics.density
                currentCatSizePx = (s.catSizeDp * density).toInt()
                val metrics = resources.displayMetrics
                physics.updateBounds(metrics.widthPixels, metrics.heightPixels, currentCatSizePx)
            }
        }

        serviceScope.launch {
            appContainer.catController.commands.collect { cmd ->
                when (cmd) {
                    is CatCommand.SetState -> {
                        physics.state = cmd.state
                        if (cmd.state == CatAnimState.DANCING) soundPlayer.playEffect(CatSoundEffect.SIXSEVEN)
                        else if (cmd.state == CatAnimState.SIU) soundPlayer.playEffect(CatSoundEffect.SIU)
                    }
                    is CatCommand.ShowCaption -> {
                        mainHandler.postDelayed({
                            appContainer.catController.showCaption("", expand = false)
                        }, 6500L)
                    }
                    is CatCommand.TriggerBehavior -> handleBehavior(cmd.behavior)
                }
            }
        }
    }

    private fun handleBehavior(behavior: String) {
        val metrics = resources.displayMetrics
        when (behavior) {
            "jump" -> {
                physics.triggerJump(velY = -1400f, velX = if (physics.x < metrics.widthPixels / 2f) 420f else -420f)
                soundPlayer.playEffect(CatSoundEffect.WHOA)
            }
            "hide_to_edge" -> {
                physics.hideToEdge()
                syncWindowPosition()
                appContainer.catController.updatePhysicsSnapshot(physics.state, physics.temperLevel, physics.x.toInt(), physics.y.toInt())
            }
            "reset_position" -> {
                physics.resetToDefault(metrics.widthPixels, metrics.heightPixels, currentCatSizePx)
                syncWindowPosition()
                appContainer.catController.updatePhysicsSnapshot(physics.state, physics.temperLevel, physics.x.toInt(), physics.y.toInt())
            }
            "dance" -> {
                physics.state = CatAnimState.DANCING
                soundPlayer.playEffect(CatSoundEffect.SIXSEVEN)
            }
            "siu" -> {
                physics.state = CatAnimState.SIU
                soundPlayer.playEffect(CatSoundEffect.SIU)
            }
            "angry" -> {
                physics.state = CatAnimState.ANGRY
                soundPlayer.playEffect(CatSoundEffect.OOF)
            }
            "sleep" -> physics.state = CatAnimState.SLEEPING
            "coffee" -> physics.state = CatAnimState.COFFEE
            "read" -> physics.state = CatAnimState.READING
            "idle", "wake" -> physics.state = CatAnimState.IDLE
        }
    }

    private fun registerMediaGrooveWatcher() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val cb = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                serviceScope.launch {
                    val s = appContainer.settingsRepo.getSettings()
                    if (!s.mediaGrooveEnabled) return@launch
                    val musicActive = am.isMusicActive
                    if (musicActive && physics.state == CatAnimState.IDLE) {
                        appContainer.catController.setState(CatAnimState.DANCING)
                    } else if (!musicActive && physics.state == CatAnimState.DANCING) {
                        appContainer.catController.setState(CatAnimState.IDLE)
                    }
                }
            }
        }
        audioCallback = cb
        am.registerAudioPlaybackCallback(cb, mainHandler)
    }

    private fun startPhysicsLoop() {
        physicsJob?.cancel()
        physicsJob = serviceScope.launch {
            while (true) {
                val nowNs = System.nanoTime()
                val dt = (nowNs - lastFrameNs) / 1_000_000_000f
                lastFrameNs = nowNs
                if (physics.isFlying && !physics.isDragging) {
                    val events = physics.step(dt, System.currentTimeMillis())
                    events.forEach { ev ->
                        when (ev) {
                            PhysicsEvent.WALL_BOUNCE -> soundPlayer.playEffect(CatSoundEffect.CUT, 0.55f)
                            PhysicsEvent.FLOOR_IMPACT -> soundPlayer.playEffect(CatSoundEffect.THUD, 0.7f)
                            PhysicsEvent.HARD_LANDING -> soundPlayer.playEffect(CatSoundEffect.OOF, 0.9f)
                            PhysicsEvent.SHAKE_ANNOYED -> soundPlayer.playEffect(CatSoundEffect.WHOA, 0.85f)
                        }
                    }
                    syncWindowPosition()
                    appContainer.catController.updatePhysicsSnapshot(
                        physics.state,
                        physics.temperLevel,
                        physics.x.toInt(),
                        physics.y.toInt(),
                    )
                }
                kotlinx.coroutines.delay(16L)
            }
        }
    }

    private fun syncWindowPosition() {
        val v = overlayView ?: return
        if (!v.isAttachedToWindow) return
        layoutParams.x = physics.x.toInt()
        layoutParams.y = physics.y.toInt()
        try {
            windowManager.updateViewLayout(v, layoutParams)
        } catch (_: Throwable) {
            // ignore if detached
        }
    }

    @Composable
    private fun MomoOverlayContent() {
        val snapshot by appContainer.catController.snapshot.collectAsState()
        val settings by appContainer.settingsRepo.settingsFlow.collectAsState(initial = com.mohithjk.momoai.data.MomoSettings())
        val ctx = LocalContext.current

        val imageLoader = remember {
            ImageLoader.Builder(ctx)
                .components {
                    if (Build.VERSION.SDK_INT >= 28) {
                        add(ImageDecoderDecoder.Factory())
                    }
                }
                .build()
        }

        val density = LocalDensity.current
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.alpha(settings.catOpacity.coerceIn(0.25f, 1.0f)),
        ) {
            AnimatedVisibility(visible = snapshot.captionExpanded && snapshot.captionText.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .widthIn(max = 220.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xEB0E0F12))
                        .border(1.dp, Color(0x99B892FF), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                if (snapshot.animState == CatAnimState.LISTENING) Color(0xFF3DD68C) else Color(0xFFB892FF),
                            ),
                    )
                    Text(
                        text = snapshot.captionText,
                        color = Color(0xFFEDEEF0),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 7.dp),
                    )
                }
            }

            val vt = remember { VelocityTracker() }
            Box(
                modifier = Modifier
                    .size(settings.catSizeDp.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                if (snapshot.animState == CatAnimState.LISTENING) {
                                    appContainer.voiceManager.stopListening()
                                    appContainer.catController.setState(CatAnimState.IDLE)
                                    appContainer.catController.showCaption("Standing by...", true)
                                } else {
                                    soundPlayer.playEffect(CatSoundEffect.HEY, 0.7f)
                                    appContainer.voiceManager.startListening()
                                    appContainer.catController.showCaption("Listening...", true)
                                }
                            },
                            onLongPress = {
                                val open = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                ctx.startActivity(open)
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                vt.resetTracking()
                                physics.startDrag()
                                appContainer.catController.setState(CatAnimState.DRAGGED)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                vt.addPosition(change.uptimeMillis, change.position)
                                val annoyed = physics.dragBy(dragAmount.x, dragAmount.y, System.currentTimeMillis())
                                if (annoyed) {
                                    soundPlayer.playEffect(CatSoundEffect.WHOA, 0.85f)
                                    appContainer.catController.updatePhysicsSnapshot(
                                        physics.state,
                                        physics.temperLevel,
                                        physics.x.toInt(),
                                        physics.y.toInt(),
                                    )
                                }
                                syncWindowPosition()
                            },
                            onDragEnd = {
                                val v = vt.calculateVelocity()
                                with(density) {
                                    physics.releaseFling(v.x, v.y)
                                }
                                appContainer.catController.updatePhysicsSnapshot(
                                    physics.state,
                                    physics.temperLevel,
                                    physics.x.toInt(),
                                    physics.y.toInt(),
                                )
                            },
                            onDragCancel = {
                                physics.releaseFling(0f, 0f)
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = snapshot.animState.assetUri(),
                    imageLoader = imageLoader,
                    contentDescription = "Momo Cat",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(settings.catSizeDp.dp),
                )
            }
        }
    }

    override fun onDestroy() {
        physicsJob?.cancel()
        audioCallback?.let { cb ->
            (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.unregisterAudioPlaybackCallback(cb)
        }
        overlayView?.let { v ->
            if (v.isAttachedToWindow) {
                try {
                    windowManager.removeViewImmediate(v)
                } catch (_: Throwable) {
                    // ignore
                }
            }
        }
        overlayView = null
        soundPlayer.release()
        appContainer.catController.updateRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }
}
