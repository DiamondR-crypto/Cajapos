package com.example.utils

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

enum class GeminiLiveStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED_LISTENING,
    MODEL_SPEAKING,
    PROCESSING_TOOL,
    FALLBACK_CONTINUOUS,
    ERROR
}

interface GeminiLiveCallbacks {
    fun onStatusChanged(status: GeminiLiveStatus, detail: String = "")
    fun onUserTranscript(partialOrFull: String, isTurnComplete: Boolean)
    fun onModelTranscript(partialOrFull: String, isTurnComplete: Boolean)
    fun onAudioLevelChanged(level: Float)
    suspend fun onToolCall(functionName: String, args: Map<String, Any>): Map<String, Any>
    fun onError(message: String)
}

/**
 * Cliente bidireccional WebSocket para Gemini Live API (BidiGenerateContent).
 * Incluye reanudación de sesión (sessionResumption), compresión por ventana deslizante,
 * VAD configurado, barge-in inmediato, keep-alive en silencio, manejo de goAway,
 * AudioFocus transitorio, una sola etapa de ganancia y lectura de micrófono en hilo dedicado.
 */
class GeminiLiveManager(
    private val callbacks: GeminiLiveCallbacks,
    private val context: Context? = null
) {
    companion object {
        private const val TAG = "GeminiLiveManager"
        private const val INPUT_SAMPLE_RATE = 16000
        private const val OUTPUT_SAMPLE_RATE = 24000
        // 100 ms PCM16 mono @ 16 kHz = 16000 * 2 / 10 = 3200 bytes
        private const val MIC_CHUNK_BYTES = 3200
        // ~250 ms playback buffer PCM16 mono @ 24 kHz = 24000 * 2 / 4 = 12000 bytes
        private const val PLAYBACK_BUFFER_BYTES = 12000
        private const val KEEP_ALIVE_INTERVAL_MS = 45_000L
        private const val CLIENT_VAD_SILENCE_MS = 700L
        private const val CLIENT_VAD_SPEECH_THRESHOLD = 0.05f
    }

    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var scope: CoroutineScope? = null
    private var webSocket: WebSocket? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var micThread: Thread? = null
    private var keepAliveJob: Job? = null
    private var goAwayJob: Job? = null

    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    @Volatile
    private var isConnected = false

    @Volatile
    private var isMuted = false

    @Volatile
    private var isDisconnectedManually = false

    @Volatile
    private var playbackInterrupted = false

    @Volatile
    private var resumptionHandle: String? = null

    @Volatile
    private var hasRetriedReconnect = false

    // Saved connection parameters for goAway / single network retry
    private var lastApiKey: String = ""
    private var lastModel: String = ""
    private var lastSystemInstruction: String = ""
    private var lastToolDeclarations: JSONArray = JSONArray()
    private var lastAllowWebSearch: Boolean = false

    private val userTranscriptBuffer = StringBuilder()
    private val modelTranscriptBuffer = StringBuilder()
    private val fallbackModelTextBuffer = StringBuilder()

    fun connect(
        apiKey: String,
        model: String,
        systemInstruction: String,
        toolDeclarations: JSONArray,
        allowWebSearch: Boolean = false,
        resumeHandle: String? = null
    ) {
        disconnect(notifyStatus = false, clearSessionHandle = resumeHandle == null)

        isDisconnectedManually = false
        lastApiKey = apiKey
        lastModel = model
        lastSystemInstruction = systemInstruction
        lastToolDeclarations = toolDeclarations
        lastAllowWebSearch = allowWebSearch
        if (resumeHandle != null) {
            resumptionHandle = resumeHandle
        }

        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = newScope
        userTranscriptBuffer.setLength(0)
        modelTranscriptBuffer.setLength(0)
        fallbackModelTextBuffer.setLength(0)
        playbackInterrupted = false

        requestAudioFocus()
        callbacks.onStatusChanged(
            GeminiLiveStatus.CONNECTING,
            if (resumptionHandle != null) "Reconectando sesión en vivo..." else "Conectando con el asistente en vivo..."
        )

        val wsUrl = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$apiKey"
        val request = Request.Builder().url(wsUrl).build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "WebSocket opened, sending setup...")
                val setupFrame = buildSetupPayload(
                    model = model,
                    systemInstruction = systemInstruction,
                    toolDeclarations = toolDeclarations,
                    allowWebSearch = allowWebSearch,
                    handle = resumptionHandle
                )
                webSocket.send(setupFrame.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleIncomingMessage(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleIncomingMessage(bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.w(TAG, "WebSocket closing: $code $reason")
                isConnected = false
                if (!isDisconnectedManually && code != 1000) {
                    attemptSingleReconnectOrFail("Se cerró la sesión en vivo.")
                } else {
                    stopAudioHardware()
                    abandonAudioFocus()
                    callbacks.onStatusChanged(GeminiLiveStatus.DISCONNECTED, "")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "WebSocket failure: ${t.message}", t)
                isConnected = false
                stopMicThreadAndRecord()
                if (!isDisconnectedManually) {
                    attemptSingleReconnectOrFail("No se pudo mantener la conexión en vivo. Verifica tu internet.")
                }
            }
        })
    }

    private fun attemptSingleReconnectOrFail(userMessage: String) {
        if (!hasRetriedReconnect && !isDisconnectedManually && lastApiKey.isNotBlank()) {
            hasRetriedReconnect = true
            val activeScope = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scope = it }
            activeScope.launch {
                delay(700L)
                if (!isDisconnectedManually) {
                    connect(
                        apiKey = lastApiKey,
                        model = lastModel,
                        systemInstruction = lastSystemInstruction,
                        toolDeclarations = lastToolDeclarations,
                        allowWebSearch = lastAllowWebSearch,
                        resumeHandle = resumptionHandle
                    )
                }
            }
        } else {
            stopAudioHardware()
            abandonAudioFocus()
            callbacks.onStatusChanged(GeminiLiveStatus.ERROR, userMessage)
            callbacks.onError(userMessage)
        }
    }

    fun setMuted(muted: Boolean) {
        val changed = isMuted != muted
        isMuted = muted
        if (changed && muted) {
            sendAudioStreamEnd()
        }
        if (isConnected) {
            callbacks.onStatusChanged(
                GeminiLiveStatus.CONNECTED_LISTENING,
                if (muted) "Micrófono silenciado (sesión en espera)" else "Escuchando en tiempo real..."
            )
        }
    }

    fun isMutedNow(): Boolean = isMuted

    private fun sendAudioStreamEnd() {
        val ws = webSocket ?: return
        if (!isConnected) return
        try {
            val frame = JSONObject().apply {
                put("realtimeInput", JSONObject().apply {
                    put("audioStreamEnd", true)
                })
            }
            ws.send(frame.toString())
        } catch (e: Exception) {
            Log.w(TAG, "Failed to send audioStreamEnd: ${e.message}")
        }
    }

    private fun sendKeepAliveEmptyTurn() {
        val ws = webSocket ?: return
        if (!isConnected) return
        try {
            val frame = JSONObject().apply {
                put("clientContent", JSONObject().apply {
                    put("turns", JSONArray())
                    put("turnComplete", false)
                })
            }
            ws.send(frame.toString())
        } catch (e: Exception) {
            Log.w(TAG, "Failed to send keep-alive: ${e.message}")
        }
    }

    fun sendTextTurn(text: String): Boolean {
        val ws = webSocket ?: return false
        if (!isConnected || text.isBlank()) return false
        playbackInterrupted = false
        return try {
            val msg = JSONObject().apply {
                put("clientContent", JSONObject().apply {
                    put("turns", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "user")
                            put("parts", JSONArray().apply {
                                put(JSONObject().apply { put("text", text) })
                            })
                        })
                    })
                    put("turnComplete", true)
                })
            }
            ws.send(msg.toString())
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send text turn", e)
            false
        }
    }

    fun sendContextUpdate(contextNote: String) {
        val ws = webSocket ?: return
        if (!isConnected || contextNote.isBlank()) return
        try {
            val msg = JSONObject().apply {
                put("clientContent", JSONObject().apply {
                    put("turns", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "user")
                            put("parts", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("text", "[CONTEXTO]: $contextNote")
                                })
                            })
                        })
                    })
                    put("turnComplete", false)
                })
            }
            ws.send(msg.toString())
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send context update", e)
        }
    }

    fun disconnect(notifyStatus: Boolean = true, clearSessionHandle: Boolean = true) {
        isDisconnectedManually = true
        isConnected = false
        keepAliveJob?.cancel()
        keepAliveJob = null
        goAwayJob?.cancel()
        goAwayJob = null
        stopMicThreadAndRecord()
        if (clearSessionHandle) {
            resumptionHandle = null
            hasRetriedReconnect = false
        }
        try {
            webSocket?.close(1000, "User disconnected")
        } catch (_: Exception) {
        } finally {
            webSocket = null
        }
        stopAudioHardware()
        abandonAudioFocus()
        userTranscriptBuffer.setLength(0)
        modelTranscriptBuffer.setLength(0)
        fallbackModelTextBuffer.setLength(0)
        scope?.cancel()
        scope = null
        if (notifyStatus) {
            callbacks.onStatusChanged(GeminiLiveStatus.DISCONNECTED, "")
        }
    }

    private fun buildSetupPayload(
        model: String,
        systemInstruction: String,
        toolDeclarations: JSONArray,
        allowWebSearch: Boolean,
        handle: String?
    ): JSONObject {
        return JSONObject().apply {
            put("setup", JSONObject().apply {
                put("model", model)
                put("generationConfig", JSONObject().apply {
                    put("responseModalities", JSONArray().apply { put("AUDIO") })
                    put("speechConfig", JSONObject().apply {
                        put("voiceConfig", JSONObject().apply {
                            put("prebuiltVoiceConfig", JSONObject().apply {
                                put("voiceName", "Aoede")
                            })
                        })
                    })
                })
                // Session resumption
                put("sessionResumption", JSONObject().apply {
                    if (!handle.isNullOrBlank()) {
                        put("handle", handle)
                    }
                })
                // Sliding window context compression
                put("contextWindowCompression", JSONObject().apply {
                    put("slidingWindow", JSONObject())
                })
                // Automatic activity detection tuned for low-latency barge-in
                put("realtimeInputConfig", JSONObject().apply {
                    put("automaticActivityDetection", JSONObject().apply {
                        put("startOfSpeechSensitivity", "START_SENSITIVITY_HIGH")
                        put("endOfSpeechSensitivity", "END_SENSITIVITY_LOW")
                        put("prefixPaddingMs", 20)
                        put("silenceDurationMs", 300)
                    })
                })
                put("inputAudioTranscription", JSONObject())
                put("outputAudioTranscription", JSONObject())
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", systemInstruction) })
                    })
                })
                // Tools: googleSearch FIRST when allowed, functionDeclarations SECOND
                val toolsArr = JSONArray()
                if (allowWebSearch) {
                    toolsArr.put(JSONObject().apply {
                        put("googleSearch", JSONObject())
                    })
                }
                if (toolDeclarations.length() > 0) {
                    toolsArr.put(JSONObject().apply {
                        put("functionDeclarations", toolDeclarations)
                    })
                }
                if (toolsArr.length() > 0) {
                    put("tools", toolsArr)
                }
            })
        }
    }

    private fun handleIncomingMessage(rawJson: String) {
        try {
            val root = JSONObject(rawJson)

            if (root.has("error")) {
                Log.e(TAG, "Live API error payload received")
                callbacks.onError("Ocurrió un inconveniente en la sesión en vivo.")
                return
            }

            if (root.has("sessionResumptionUpdate")) {
                val update = root.optJSONObject("sessionResumptionUpdate")
                if (update != null && update.optBoolean("resumable", false)) {
                    val newHandle = update.optString("newHandle", "")
                    if (newHandle.isNotBlank()) {
                        resumptionHandle = newHandle
                    }
                }
            }

            if (root.has("goAway")) {
                val goAway = root.optJSONObject("goAway")
                val timeLeftRaw = goAway?.optString("timeLeft", "15s").orEmpty()
                val seconds = Regex("""\d+""").find(timeLeftRaw)?.value?.toLongOrNull() ?: 15L
                val reconnectDelayMs = ((seconds - 3L).coerceAtLeast(1L)) * 1000L
                Log.w(TAG, "goAway received ($timeLeftRaw); scheduling reconnect in ${reconnectDelayMs}ms")
                goAwayJob?.cancel()
                goAwayJob = scope?.launch {
                    delay(reconnectDelayMs)
                    if (!isDisconnectedManually && lastApiKey.isNotBlank()) {
                        connect(
                            apiKey = lastApiKey,
                            model = lastModel,
                            systemInstruction = lastSystemInstruction,
                            toolDeclarations = lastToolDeclarations,
                            allowWebSearch = lastAllowWebSearch,
                            resumeHandle = resumptionHandle
                        )
                    }
                }
            }

            if (root.has("setupComplete")) {
                Log.d(TAG, "Gemini Live setupComplete received!")
                isConnected = true
                hasRetriedReconnect = false
                initAudioPlayback()
                startMicrophoneThread()
                startKeepAliveLoop()
                callbacks.onStatusChanged(
                    GeminiLiveStatus.CONNECTED_LISTENING,
                    if (isMuted) "Micrófono silenciado (sesión en espera)" else "En vivo activo • Habla con fluidez"
                )
                return
            }

            if (root.has("toolCall")) {
                val toolCallObj = root.getJSONObject("toolCall")
                val functionCalls = toolCallObj.optJSONArray("functionCalls")
                if (functionCalls != null && functionCalls.length() > 0) {
                    handleToolCalls(functionCalls)
                }
            }

            if (root.has("serverContent")) {
                val serverContent = root.getJSONObject("serverContent")

                if (serverContent.optBoolean("interrupted", false)) {
                    Log.d(TAG, "Barge-in interrupted by user")
                    playbackInterrupted = true
                    flushAudioPlaybackImmediate()
                    fallbackModelTextBuffer.setLength(0)
                    finalizeModelTranscriptIfNeeded()
                    callbacks.onStatusChanged(GeminiLiveStatus.CONNECTED_LISTENING, "Escuchando...")
                }

                val inputTranscription = serverContent.optJSONObject("inputTranscription")
                if (inputTranscription != null) {
                    val text = inputTranscription.optString("text", "")
                    if (text.isNotEmpty()) {
                        userTranscriptBuffer.append(text)
                        callbacks.onUserTranscript(userTranscriptBuffer.toString(), false)
                    }
                }

                val outputTranscription = serverContent.optJSONObject("outputTranscription")
                if (outputTranscription != null) {
                    val text = outputTranscription.optString("text", "")
                    if (text.isNotEmpty()) {
                        finalizeUserTranscriptIfNeeded()
                        modelTranscriptBuffer.append(text)
                        callbacks.onModelTranscript(modelTranscriptBuffer.toString(), false)
                    }
                }

                val modelTurn = serverContent.optJSONObject("modelTurn")
                if (modelTurn != null) {
                    finalizeUserTranscriptIfNeeded()
                    playbackInterrupted = false
                    val parts = modelTurn.optJSONArray("parts")
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            val part = parts.optJSONObject(i) ?: continue
                            if (part.optBoolean("thought", false)) continue
                            val inlineData = part.optJSONObject("inlineData")
                            if (inlineData != null && !playbackInterrupted) {
                                val mime = inlineData.optString("mimeType", "")
                                val data = inlineData.optString("data", "")
                                if (mime.startsWith("audio/pcm") && data.isNotEmpty()) {
                                    callbacks.onStatusChanged(GeminiLiveStatus.MODEL_SPEAKING, "Respondiendo...")
                                    playAudioChunk(data)
                                }
                            }
                            val textPart = part.optString("text", "")
                            if (textPart.isNotBlank() && outputTranscription == null) {
                                fallbackModelTextBuffer.append(textPart)
                            }
                        }
                    }
                }

                if (serverContent.optBoolean("turnComplete", false)) {
                    playbackInterrupted = false
                    finalizeUserTranscriptIfNeeded()
                    finalizeModelTranscriptIfNeeded()
                    callbacks.onStatusChanged(
                        GeminiLiveStatus.CONNECTED_LISTENING,
                        if (isMuted) "Micrófono silenciado" else "Escuchando en tiempo real..."
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing Live message", e)
        }
    }

    private fun startKeepAliveLoop() {
        keepAliveJob?.cancel()
        keepAliveJob = scope?.launch {
            while (isActive && isConnected) {
                delay(KEEP_ALIVE_INTERVAL_MS)
                if (isMuted && isConnected) {
                    sendKeepAliveEmptyTurn()
                }
            }
        }
    }

    private fun finalizeUserTranscriptIfNeeded() {
        val text = userTranscriptBuffer.toString().trim()
        if (text.isNotEmpty()) {
            userTranscriptBuffer.setLength(0)
            callbacks.onUserTranscript(text, true)
        }
    }

    private fun finalizeModelTranscriptIfNeeded() {
        val spokenTranscript = modelTranscriptBuffer.toString().trim()
        val fallbackText = fallbackModelTextBuffer.toString().trim()
        modelTranscriptBuffer.setLength(0)
        fallbackModelTextBuffer.setLength(0)

        val finalText = when {
            spokenTranscript.isNotEmpty() -> spokenTranscript
            fallbackText.isNotEmpty() && !looksLikeEnglishMetaThought(fallbackText) -> fallbackText
            else -> ""
        }
        if (finalText.isNotEmpty()) {
            callbacks.onModelTranscript(finalText, true)
        }
    }

    private fun looksLikeEnglishMetaThought(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (Regex("""^\*\*[A-Z][A-Za-z0-9\s,'\-:]{3,90}\*\*""").containsMatchIn(trimmed)) return true
        val lower = trimmed.lowercase()
        val englishCoTMarkers = listOf(
            "the user is ", "the user wants ", "i need to ", "i should ",
            "let me ", "i will ", "in spanish", "to respond", "step by step",
            "thinking process", "i'll check", "my goal is"
        )
        return englishCoTMarkers.count { lower.contains(it) } >= 1 && !lower.contains("¿") && !lower.contains("¡")
    }

    private fun handleToolCalls(functionCalls: JSONArray) {
        val activeScope = scope ?: return
        activeScope.launch {
            callbacks.onStatusChanged(GeminiLiveStatus.PROCESSING_TOOL, "Consultando...")
            val responsesArray = JSONArray()

            for (i in 0 until functionCalls.length()) {
                val callObj = functionCalls.optJSONObject(i) ?: continue
                val callId = callObj.optString("id", "")
                val name = callObj.optString("name", "")
                val argsMap = jsonObjectToMap(callObj.optJSONObject("args"))

                val resultMap = try {
                    callbacks.onToolCall(name, argsMap)
                } catch (_: Exception) {
                    mapOf("status" to "error", "message" to "No se pudo completar esa acción.")
                }

                val responseObj = JSONObject().apply {
                    if (callId.isNotBlank()) put("id", callId)
                    put("name", name)
                    put("response", JSONObject().apply {
                        put("output", mapToJsonValue(resultMap))
                    })
                }
                responsesArray.put(responseObj)
            }

            try {
                val frame = JSONObject().apply {
                    put("toolResponse", JSONObject().apply {
                        put("functionResponses", responsesArray)
                    })
                }
                webSocket?.send(frame.toString())
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send toolResponse", e)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMicrophoneThread() {
        stopMicThreadAndRecord()
        val thread = Thread({
            val minBuf = AudioRecord.getMinBufferSize(
                INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(MIC_CHUNK_BYTES)

            val record = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    INPUT_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                    ?: AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        INPUT_SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 2
                    )
            } catch (e: Exception) {
                Log.e(TAG, "AudioRecord creation failed", e)
                callbacks.onError("No se pudo iniciar el micrófono.")
                return@Thread
            }

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                callbacks.onError("Micrófono no disponible.")
                return@Thread
            }

            audioRecord = record
            try {
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(record.audioSessionId)?.apply {
                        enabled = true
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "AEC unavailable: ${e.message}")
            }

            val buffer = ByteArray(MIC_CHUNK_BYTES)
            var wasSpeaking = false
            var lastSpeechMs = 0L

            try {
                record.startRecording()
                while (!Thread.currentThread().isInterrupted && isConnected && !isDisconnectedManually) {
                    val bytesRead = record.read(buffer, 0, buffer.size)
                    if (bytesRead > 0 && !isMuted) {
                        val level = computeRmsNormalized(buffer, bytesRead)
                        callbacks.onAudioLevelChanged(level)

                        val nowMs = System.currentTimeMillis()
                        if (level >= CLIENT_VAD_SPEECH_THRESHOLD) {
                            wasSpeaking = true
                            lastSpeechMs = nowMs
                        } else if (wasSpeaking && (nowMs - lastSpeechMs) >= CLIENT_VAD_SILENCE_MS) {
                            wasSpeaking = false
                            sendAudioStreamEnd()
                        }

                        val base64Audio = Base64.encodeToString(buffer, 0, bytesRead, Base64.NO_WRAP)
                        val chunkJson = JSONObject().apply {
                            put("realtimeInput", JSONObject().apply {
                                put("mediaChunks", JSONArray().apply {
                                    put(JSONObject().apply {
                                        put("mimeType", "audio/pcm;rate=16000")
                                        put("data", base64Audio)
                                    })
                                })
                            })
                        }
                        webSocket?.send(chunkJson.toString())
                    } else if (isMuted) {
                        wasSpeaking = false
                        callbacks.onAudioLevelChanged(0f)
                        Thread.sleep(50L)
                    }
                }
            } catch (_: InterruptedException) {
                // Clean shutdown
            } catch (e: Exception) {
                if (isConnected) Log.e(TAG, "Mic streaming error", e)
            }
        }, "GeminiLiveMicThread")
        thread.isDaemon = true
        micThread = thread
        thread.start()
    }

    private fun stopMicThreadAndRecord() {
        micThread?.interrupt()
        micThread = null
        try {
            echoCanceler?.release()
        } catch (_: Exception) {
        } finally {
            echoCanceler = null
        }
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (_: Exception) {
        } finally {
            audioRecord = null
        }
    }

    private fun requestAudioFocus() {
        val ctx = context ?: return
        try {
            val manager = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            audioManager = manager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener { }
                    .build()
                audioFocusRequest = req
                manager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                manager.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioFocus request failed: ${e.message}")
        }
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { manager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                manager.abandonAudioFocus(null)
            }
        } catch (_: Exception) {
        } finally {
            audioManager = null
        }
    }

    private fun initAudioPlayback() {
        try {
            val minBuf = AudioTrack.getMinBufferSize(
                OUTPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val targetBuf = maxOf(minBuf, PLAYBACK_BUFFER_BYTES)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(OUTPUT_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(targetBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            track.setVolume(AudioTrack.getMaxVolume())
            // Single gain stage: LoudnessEnhancer (+12 dB) without software amplifyPcm16 clipping
            try {
                val enhancer = LoudnessEnhancer(track.audioSessionId)
                enhancer.setTargetGain(1200)
                enhancer.enabled = true
                loudnessEnhancer = enhancer
            } catch (e: Exception) {
                Log.w(TAG, "LoudnessEnhancer unavailable: ${e.message}")
            }
            track.play()
            audioTrack = track
        } catch (e: Exception) {
            Log.e(TAG, "AudioTrack init failed", e)
        }
    }

    private fun playAudioChunk(base64Data: String) {
        val track = audioTrack ?: return
        if (playbackInterrupted) return
        try {
            val pcmBytes = Base64.decode(base64Data, Base64.DEFAULT)
            if (pcmBytes.isNotEmpty() && !playbackInterrupted) {
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    track.play()
                }
                track.write(pcmBytes, 0, pcmBytes.size)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error playing audio chunk", e)
        }
    }

    private fun flushAudioPlaybackImmediate() {
        try {
            audioTrack?.let { track ->
                track.pause()
                track.flush()
                track.play()
            }
        } catch (_: Exception) {
        }
    }

    private fun stopAudioHardware() {
        stopMicThreadAndRecord()
        try {
            loudnessEnhancer?.release()
        } catch (_: Exception) {
        } finally {
            loudnessEnhancer = null
        }
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.stop()
            audioTrack?.release()
        } catch (_: Exception) {
        } finally {
            audioTrack = null
        }
    }

    private fun computeRmsNormalized(pcmBytes: ByteArray, length: Int): Float {
        var sumSquares = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((pcmBytes[i + 1].toInt() shl 8) or (pcmBytes[i].toInt() and 0xFF)).toShort()
            sumSquares += sample.toDouble() * sample.toDouble()
            samples++
            i += 2
        }
        if (samples == 0) return 0f
        val rms = sqrt(sumSquares / samples)
        return (rms / 8000.0).toFloat().coerceIn(0f, 1f)
    }

    private fun jsonObjectToMap(obj: JSONObject?): Map<String, Any> {
        if (obj == null) return emptyMap()
        val result = mutableMapOf<String, Any>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.opt(key) ?: continue
            if (value != JSONObject.NULL) {
                result[key] = jsonValueToKotlin(value)
            }
        }
        return result
    }

    private fun jsonValueToKotlin(value: Any): Any {
        return when (value) {
            is JSONObject -> jsonObjectToMap(value)
            is JSONArray -> {
                val list = mutableListOf<Any>()
                for (i in 0 until value.length()) {
                    val item = value.opt(i)
                    if (item != null && item != JSONObject.NULL) {
                        list.add(jsonValueToKotlin(item))
                    }
                }
                list
            }
            else -> value
        }
    }

    private fun mapToJsonValue(value: Any?): Any {
        return when (value) {
            null -> JSONObject.NULL
            is Map<*, *> -> JSONObject().apply {
                value.forEach { (k, v) ->
                    if (k != null) put(k.toString(), mapToJsonValue(v))
                }
            }
            is Iterable<*> -> JSONArray().apply {
                value.forEach { put(mapToJsonValue(it)) }
            }
            else -> value
        }
    }
}
