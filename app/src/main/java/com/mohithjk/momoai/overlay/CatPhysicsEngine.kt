package com.mohithjk.momoai.overlay

import com.mohithjk.momoai.assets.CatAnimState
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign

/**
 * Ported from electron/catEngine.ts (THROW_TUNE, AxisReversalTracker, ShakeTracker, TemperTracker).
 */
object CatPhysicsTune {
    const val GRAVITY = 2800f
    const val MIN_THROW_SPEED = 450f
    const val MAX_THROW_SPEED = 4200f
    const val WALL_BOUNCE = 0.50f
    const val FLOOR_BOUNCE = 0.32f
    const val FLOOR_SCRAPE = 0.70f
    const val SETTLE_SPEED = 260f
    const val HARD_LANDING_SPEED = 1800f
    const val AIR_DRAG = 0.35f
    const val SLIDE_DECEL = 2400f
    const val REST_SPEED = 25f
    const val SHAKE_THRESHOLD_PX = 36f
}

class AxisReversalTracker(private val thresholdPx: Float) {
    private var dir = 0
    private var extreme: Float? = null
    private var lo = 0f
    private var hi = 0f

    fun reset() {
        dir = 0
        extreme = null
        lo = 0f
        hi = 0f
    }

    fun add(v: Float): Boolean {
        val ext = extreme
        if (ext == null) {
            extreme = v
            lo = v
            hi = v
            return false
        }
        if (dir == 0) {
            lo = minOf(lo, v)
            hi = maxOf(hi, v)
            if (hi - lo >= thresholdPx) {
                dir = if (v - lo >= hi - v) 1 else -1
                extreme = v
            }
            return false
        }
        if ((dir > 0 && v > ext) || (dir < 0 && v < ext)) {
            extreme = v
            return false
        }
        if (abs(v - ext) < thresholdPx) return false
        dir = -dir
        extreme = v
        return true
    }
}

class ShakeTracker(thresholdPx: Float = CatPhysicsTune.SHAKE_THRESHOLD_PX) {
    private val xTracker = AxisReversalTracker(thresholdPx)
    private val yTracker = AxisReversalTracker(thresholdPx)
    private var runStart = -1L
    private var runLast = Long.MIN_VALUE
    private var runCount = 0

    fun reset() {
        xTracker.reset()
        yTracker.reset()
        runStart = -1L
        runLast = Long.MIN_VALUE
        runCount = 0
    }

    /** Returns true if a rapid shake threshold was reached. */
    fun add(nowMs: Long, x: Float, y: Float): Boolean {
        val rx = xTracker.add(x)
        val ry = yTracker.add(y)
        if (!rx && !ry) return false
        if (nowMs - runLast > 450L) {
            runStart = nowMs
            runCount = 0
        }
        runLast = nowMs
        runCount += 1
        return runCount >= 4
    }
}

class TemperTracker {
    private val events = mutableListOf<Long>()

    fun currentLevel(nowMs: Long): Int {
        events.removeAll { nowMs - it > 90_000L }
        return when {
            events.size >= 3 -> 2
            events.size == 2 -> 1
            else -> 0
        }
    }

    fun noteAnnoyance(nowMs: Long): Int {
        events.removeAll { nowMs - it > 90_000L }
        events.add(nowMs)
        return currentLevel(nowMs)
    }
}

enum class PhysicsEvent {
    WALL_BOUNCE,
    FLOOR_IMPACT,
    HARD_LANDING,
    SHAKE_ANNOYED,
}

class CatPhysicsEngine {
    var x: Float = 40f
    var y: Float = 260f
    var vx: Float = 0f
    var vy: Float = 0f

    var minX: Float = 0f
    var maxX: Float = 800f
    var minY: Float = 60f
    var maxY: Float = 1600f

    var state: CatAnimState = CatAnimState.IDLE
    var isDragging: Boolean = false
    var isFlying: Boolean = false
    var isPerchingOnEdge: Boolean = false
    var temperLevel: Int = 0
        private set

    private val shakeTracker = ShakeTracker()
    private val temperTracker = TemperTracker()
    private var lastShakeNotedAt = 0L

    fun updateBounds(screenW: Int, screenH: Int, catSizePx: Int, topInsetPx: Int = 64, bottomInsetPx: Int = 80) {
        minX = 0f
        maxX = (screenW - catSizePx).coerceAtLeast(0).toFloat()
        minY = topInsetPx.toFloat()
        maxY = (screenH - catSizePx - bottomInsetPx).coerceAtLeast(topInsetPx).toFloat()
        clampPosition()
    }

    fun resetToDefault(screenW: Int, screenH: Int, catSizePx: Int) {
        isDragging = false
        isFlying = false
        vx = 0f
        vy = 0f
        x = (screenW - catSizePx - 32).coerceAtLeast(0).toFloat()
        y = (screenH * 0.65f).coerceIn(minY, maxY)
        state = CatAnimState.IDLE
    }

    fun hideToEdge() {
        isDragging = false
        isFlying = false
        vx = 0f
        vy = 0f
        x = if (x < (minX + maxX) / 2f) minX else maxX
        state = CatAnimState.SLEEPING
    }

    fun startDrag() {
        isDragging = true
        isFlying = false
        isPerchingOnEdge = false
        vx = 0f
        vy = 0f
        shakeTracker.reset()
        state = CatAnimState.DRAGGED
    }

    /** Returns true if shaking triggered annoyance. */
    fun dragBy(dx: Float, dy: Float, nowMs: Long): Boolean {
        x = (x + dx).coerceIn(minX, maxX)
        y = (y + dy).coerceIn(minY - 40f, maxY)
        val shaken = shakeTracker.add(nowMs, x, y)
        if (shaken && nowMs - lastShakeNotedAt > 1100L) {
            lastShakeNotedAt = nowMs
            temperLevel = temperTracker.noteAnnoyance(nowMs)
            state = if (temperLevel >= 2) CatAnimState.ANGRY else CatAnimState.CONFUSED
            return true
        }
        return false
    }

    fun releaseFling(velX: Float, velY: Float) {
        isDragging = false
        val speed = hypot(velX, velY)
        if (speed >= CatPhysicsTune.MIN_THROW_SPEED) {
            val scale = if (speed > CatPhysicsTune.MAX_THROW_SPEED) CatPhysicsTune.MAX_THROW_SPEED / speed else 1f
            vx = velX * scale
            vy = velY * scale
            isFlying = true
            state = CatAnimState.LEAPING
        } else {
            vx = 0f
            vy = 0f
            isFlying = false
            // Edge-perch at top if released near top edge
            if (y <= minY + 48f) {
                y = minY
                isPerchingOnEdge = true
                state = CatAnimState.SITTING
            } else {
                clampPosition()
                state = if (temperLevel >= 2) CatAnimState.ANGRY else CatAnimState.IDLE
            }
        }
    }

    fun triggerJump(velY: Float = -1250f, velX: Float = 0f) {
        isPerchingOnEdge = false
        vx = velX
        vy = velY
        isFlying = true
        state = CatAnimState.LEAPING
    }

    /** Advances throw/leap/slide physics by dtSec. Returns events emitted this frame. */
    fun step(dtSec: Float, nowMs: Long): List<PhysicsEvent> {
        temperLevel = temperTracker.currentLevel(nowMs)
        if (isDragging || !isFlying) return emptyList()

        val events = mutableListOf<PhysicsEvent>()
        val dt = dtSec.coerceIn(0.001f, 0.04f)

        vy += CatPhysicsTune.GRAVITY * dt
        vx *= (1f - CatPhysicsTune.AIR_DRAG * dt).coerceAtLeast(0.5f)
        x += vx * dt
        y += vy * dt

        // Left / right screen edges
        if (x <= minX) {
            x = minX
            if (abs(vx) >= 350f) events += PhysicsEvent.WALL_BOUNCE
            vx = abs(vx) * CatPhysicsTune.WALL_BOUNCE
        } else if (x >= maxX) {
            x = maxX
            if (abs(vx) >= 350f) events += PhysicsEvent.WALL_BOUNCE
            vx = -abs(vx) * CatPhysicsTune.WALL_BOUNCE
        }

        // Top ceiling perch / bounce
        if (y <= minY) {
            y = minY
            if (abs(vy) >= 350f) events += PhysicsEvent.WALL_BOUNCE
            vy = abs(vy) * CatPhysicsTune.WALL_BOUNCE
        }

        // Floor impact & settle
        if (y >= maxY && vy > 0f) {
            val impactSpeed = vy
            y = maxY
            if (impactSpeed >= CatPhysicsTune.HARD_LANDING_SPEED) {
                events += PhysicsEvent.HARD_LANDING
                temperLevel = temperTracker.noteAnnoyance(nowMs)
            } else if (impactSpeed >= CatPhysicsTune.SETTLE_SPEED) {
                events += PhysicsEvent.FLOOR_IMPACT
            }
            if (impactSpeed < CatPhysicsTune.SETTLE_SPEED) {
                vy = 0f
                val decel = CatPhysicsTune.SLIDE_DECEL * dt
                val mag = (abs(vx) - decel).coerceAtLeast(0f)
                vx = sign(vx) * mag
                if (abs(vx) < CatPhysicsTune.REST_SPEED) {
                    vx = 0f
                    isFlying = false
                    state = if (temperLevel >= 2) CatAnimState.ANGRY else CatAnimState.IDLE
                }
            } else {
                vy = -impactSpeed * CatPhysicsTune.FLOOR_BOUNCE
                vx *= CatPhysicsTune.FLOOR_SCRAPE
            }
        }
        return events
    }

    private fun clampPosition() {
        x = x.coerceIn(minX, maxX)
        y = y.coerceIn(minY, maxY)
    }
}
