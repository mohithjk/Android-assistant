package com.mohithjk.momoai.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import com.mohithjk.momoai.assets.CatAnimState
import com.mohithjk.momoai.brain.MomoBrain
import com.mohithjk.momoai.data.SettingsRepository
import com.mohithjk.momoai.data.SttMode
import com.mohithjk.momoai.overlay.CatController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class VoicePhase {
    IDLE,
    LISTENING,
    TRANSCRIBING,
    THINKING,
    SPEAKING,
}

data class VoiceUiState(
    val phase: VoicePhase = VoicePhase.IDLE,
    val statusText: String = "Ready — tap mic or say a command",
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val lastError: String? = null,
)

class VoicePipelineManager(
    private val context: Context,
    private val settingsRepo: SettingsRepository,
    private val brain: MomoBrain,
    private val catController: CatController,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var whisperJob: Job? = null
    private var recordingActive = false
    private val whisperClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    init {
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _state.update { it.copy(phase = VoicePhase.SPEAKING, statusText = "Speaking...") }
                        catController.setState(CatAnimState.SPEAKING)
                    }

                    override fun onDone(utteranceId: String?) {
                        _state.update { it.copy(phase = VoicePhase.IDLE, statusText = "Ready — tap mic or say a command") }
                        catController.setState(CatAnimState.IDLE)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _state.update { it.copy(phase = VoicePhase.IDLE, statusText = "Ready") }
                        catController.setState(CatAnimState.IDLE)
                    }
                })
            }
        }
    }

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun startListening() {
        if (!hasMicPermission()) {
            _state.update {
                it.copy(
                    phase = VoicePhase.IDLE,
                    statusText = "Grant Microphone permission in Settings",
                    lastError = "Microphone permission required",
                )
            }
            catController.showCaption("Grant Mic permission", true)
            return
        }

        stopSpeaking()
        scope.launch {
            val settings = settingsRepo.getSettings()
            if (settings.sttMode == SttMode.GROQ_WHISPER && settings.groqApiKey.isNotBlank()) {
                startGroqWhisperRecording(settings.groqApiKey, settings.language)
            } else {
                startAndroidRecognizer(settings.language)
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Throwable) {
                // ignore
            }
        }
        recordingActive = false
        if (_state.value.phase == VoicePhase.LISTENING) {
            _state.update { it.copy(phase = VoicePhase.IDLE, rmsLevel = 0f, statusText = "Ready") }
            catController.setState(CatAnimState.IDLE)
        }
    }

    private fun startAndroidRecognizer(languageTag: String) {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _state.update {
                    it.copy(
                        phase = VoicePhase.IDLE,
                        statusText = "Android SpeechRecognizer unavailable on device",
                        lastError = "Speech recognition service unavailable",
                    )
                }
                return@post
            }

            try {
                speechRecognizer?.destroy()
            } catch (_: Throwable) {
                // ignore
            }

            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _state.update {
                        it.copy(
                            phase = VoicePhase.LISTENING,
                            statusText = "Listening ($languageTag)...",
                            partialTranscript = "",
                            lastError = null,
                        )
                    }
                    catController.setState(CatAnimState.LISTENING)
                    catController.showCaption("Listening...", true)
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {
                    val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _state.update { it.copy(rmsLevel = norm) }
                }

                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    _state.update { it.copy(phase = VoicePhase.THINKING, rmsLevel = 0f, statusText = "Thinking...") }
                }

                override fun onError(error: Int) {
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that — try again."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Grant Microphone permission."
                        else -> "Speech recognizer error ($error)"
                    }
                    _state.update { it.copy(phase = VoicePhase.IDLE, rmsLevel = 0f, statusText = msg, lastError = msg) }
                    catController.setState(CatAnimState.CONFUSED)
                    catController.showCaption(msg, true)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    if (best.isNotBlank()) {
                        processTranscript(best)
                    } else {
                        _state.update { it.copy(phase = VoicePhase.IDLE, statusText = "Didn't catch that.") }
                        catController.setState(CatAnimState.IDLE)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotBlank()) {
                        _state.update { it.copy(partialTranscript = partial) }
                        catController.showCaption(partial, true)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            sr.startListening(intent)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGroqWhisperRecording(apiKey: String, languageTag: String) {
        if (recordingActive) {
            recordingActive = false
            return
        }
        whisperJob?.cancel()
        recordingActive = true
        _state.update { it.copy(phase = VoicePhase.LISTENING, statusText = "Groq Whisper listening — tap Stop when done", lastError = null) }
        catController.setState(CatAnimState.LISTENING)
        catController.showCaption("Listening (Whisper)...", true)

        whisperJob = scope.launch {
            val wavBytes = withContext(Dispatchers.IO) {
                val sampleRate = 16000
                val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    .coerceAtLeast(4096)
                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf,
                )
                val pcmOut = ByteArrayOutputStream()
                val buf = ShortArray(minBuf / 2)
                var silenceFrames = 0
                val startMs = System.currentTimeMillis()
                try {
                    recorder.startRecording()
                    while (recordingActive && System.currentTimeMillis() - startMs < 12_000L) {
                        val read = recorder.read(buf, 0, buf.size)
                        if (read > 0) {
                            var sumSq = 0.0
                            val bb = ByteBuffer.allocate(read * 2).order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until read) {
                                val s = buf[i]
                                bb.putShort(s)
                                val norm = s / 32768.0
                                sumSq += norm * norm
                            }
                            pcmOut.write(bb.array())
                            val rms = kotlin.math.sqrt(sumSq / read).toFloat()
                            _state.update { it.copy(rmsLevel = (rms * 8f).coerceIn(0f, 1f)) }
                            if (rms < 0.015f && System.currentTimeMillis() - startMs > 1500L) {
                                silenceFrames++
                                if (silenceFrames > 14) break
                            } else {
                                silenceFrames = 0
                            }
                        }
                    }
                } finally {
                    recordingActive = false
                    try {
                        recorder.stop()
                        recorder.release()
                    } catch (_: Throwable) {
                        // ignore
                    }
                }
                encodeWav(pcmOut.toByteArray(), sampleRate)
            }

            _state.update { it.copy(phase = VoicePhase.TRANSCRIBING, rmsLevel = 0f, statusText = "Transcribing via Groq Whisper...") }
            catController.setState(CatAnimState.THINKING)

            val langCode = if (languageTag.startsWith("hi")) "hi" else "en"
            val transcript = transcribeWithGroqWhisper(apiKey, wavBytes, langCode)
            if (!transcript.isNullOrBlank()) {
                processTranscript(transcript)
            } else {
                _state.update { it.copy(phase = VoicePhase.IDLE, statusText = "Whisper couldn't transcribe — try again") }
                catController.setState(CatAnimState.CONFUSED)
            }
        }
    }

    private suspend fun transcribeWithGroqWhisper(apiKey: String, wavBytes: ByteArray, lang: String): String? =
        withContext(Dispatchers.IO) {
            try {
                val body = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart(
                        "file",
                        "speech.wav",
                        wavBytes.toRequestBody("audio/wav".toMediaType()),
                    )
                    .addFormDataPart("model", "whisper-large-v3-turbo")
                    .addFormDataPart("language", lang)
                    .addFormDataPart("response_format", "json")
                    .build()
                val req = Request.Builder()
                    .url("https://api.groq.com/openai/v1/audio/transcriptions")
                    .header("Authorization", "Bearer $apiKey")
                    .post(body)
                    .build()
                whisperClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val json = JSONObject(resp.body?.string().orEmpty())
                    json.optString("text").trim()
                }
            } catch (_: Exception) {
                null
            }
        }

    fun submitTextPrompt(text: String) {
        if (text.isBlank()) return
        processTranscript(text, source = "text")
    }

    private fun processTranscript(transcript: String, source: String = "voice") {
        scope.launch {
            _state.update {
                it.copy(
                    phase = VoicePhase.THINKING,
                    partialTranscript = transcript,
                    rmsLevel = 0f,
                    statusText = "Thinking...",
                )
            }
            catController.setState(CatAnimState.THINKING)
            catController.showCaption(transcript, true)

            val result = brain.handleUserPrompt(transcript, source)
            catController.showCaption(result.reply, true)

            val settings = settingsRepo.getSettings()
            if (settings.ttsEnabled && result.reply.isNotBlank()) {
                speak(result.reply)
            } else {
                _state.update { it.copy(phase = VoicePhase.IDLE, statusText = "Ready") }
                if (result.toolResults.none { it.tool == "control_cat" }) {
                    catController.setState(CatAnimState.IDLE)
                }
            }
        }
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isBlank() || !ttsReady) return
        scope.launch {
            val settings = settingsRepo.getSettings()
            val hasDevanagari = clean.any { it in '\u0900'..'\u097F' }
            val locale = if (hasDevanagari || settings.language.startsWith("hi")) {
                Locale("hi", "IN")
            } else {
                Locale("en", "IN")
            }
            tts?.language = locale
            tts?.setSpeechRate(settings.ttsRate.coerceIn(0.6f, 1.8f))
            tts?.setPitch(settings.ttsPitch.coerceIn(0.6f, 1.6f))
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Throwable) {
            // ignore
        }
        if (_state.value.phase == VoicePhase.SPEAKING) {
            _state.update { it.copy(phase = VoicePhase.IDLE, statusText = "Ready") }
            catController.setState(CatAnimState.IDLE)
        }
    }

    private fun encodeWav(pcmData: ByteArray, sampleRate: Int): ByteArray {
        val totalDataLen = pcmData.size + 36
        val byteRate = sampleRate * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(totalDataLen)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(byteRate)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(pcmData.size)
        }.array()
        return header + pcmData
    }
}
