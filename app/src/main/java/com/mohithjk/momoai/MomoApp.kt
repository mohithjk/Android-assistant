package com.mohithjk.momoai

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.mohithjk.momoai.actions.AndroidActionExecutor
import com.mohithjk.momoai.brain.MomoBrain
import com.mohithjk.momoai.data.MomoDatabase
import com.mohithjk.momoai.data.SettingsRepository
import com.mohithjk.momoai.overlay.MomoCatController
import com.mohithjk.momoai.voice.VoicePipelineManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MomoContainer(app: Application) {
    val db: MomoDatabase = MomoDatabase.getInstance(app)
    val settingsRepo: SettingsRepository = SettingsRepository(db.dao())
    val catController: MomoCatController = MomoCatController(app)
    val actionExecutor: AndroidActionExecutor = AndroidActionExecutor(app, db.dao(), catController)
    val brain: MomoBrain = MomoBrain(db.dao(), settingsRepo, actionExecutor)
    val voiceManager: VoicePipelineManager = VoicePipelineManager(app, settingsRepo, brain, catController)
}

class MomoApp : Application() {
    lateinit var container: MomoContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        container = MomoContainer(this)
        appScope.launch {
            container.settingsRepo.seedIfEmpty()
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_OVERLAY,
                    "Momo Floating Companion",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_REMINDERS,
                    "Momo Reminders & Alerts",
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        }
    }

    companion object {
        const val CHANNEL_OVERLAY = "momo_overlay"
        const val CHANNEL_REMINDERS = "momo_reminders"
    }
}
