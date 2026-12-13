package com.mohithjk.momoai.overlay

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import com.mohithjk.momoai.assets.AssetCatalog
import com.mohithjk.momoai.assets.CatSoundEffect
import java.util.concurrent.ConcurrentHashMap

class CatSoundPlayer(private val context: Context) {
    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val loadedIds = ConcurrentHashMap<String, Int>()
    private var mediaPlayer: MediaPlayer? = null

    init {
        // Preload frequent short WAV effects
        listOf(CatSoundEffect.HEY, CatSoundEffect.OOF, CatSoundEffect.WHOA).forEach { eff ->
            eff.files.forEach { file ->
                preload("cat/sounds/$file")
            }
        }
    }

    private fun preload(assetPath: String): Int? {
        loadedIds[assetPath]?.let { return it }
        return try {
            context.assets.openFd(assetPath).use { afd ->
                val id = soundPool.load(afd, 1)
                loadedIds[assetPath] = id
                id
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun playEffect(effect: CatSoundEffect, volume: Float = 0.85f) {
        val assetPath = AssetCatalog.randomSound(effect)
        if (assetPath.endsWith(".mp3")) {
            playAssetViaMediaPlayer(assetPath, volume)
            return
        }
        val id = loadedIds[assetPath] ?: preload(assetPath)
        if (id != null) {
            soundPool.play(id, volume, volume, 1, 0, 1.0f)
        } else {
            playAssetViaMediaPlayer(assetPath, volume)
        }
    }

    private fun playAssetViaMediaPlayer(assetPath: String, volume: Float) {
        try {
            mediaPlayer?.release()
            val mp = MediaPlayer()
            context.assets.openFd(assetPath).use { afd ->
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            mp.setVolume(volume, volume)
            mp.setOnCompletionListener { it.release() }
            mp.prepare()
            mp.start()
            mediaPlayer = mp
        } catch (_: Throwable) {
            // Ignore audio playback errors
        }
    }

    fun release() {
        try {
            mediaPlayer?.release()
            soundPool.release()
        } catch (_: Throwable) {
            // ignore
        }
    }
}
