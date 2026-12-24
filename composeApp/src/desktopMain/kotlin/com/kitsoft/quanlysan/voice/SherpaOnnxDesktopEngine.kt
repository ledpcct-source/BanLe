package com.kitsoft.quanlysan.voice

import com.kitsoft.quanlysan.model.D_FOOD_MON
import com.kitsoft.quanlysan.utils.DesktopRuntimeEnv
import com.kitsoft.quanlysan.utils.KitStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLClassLoader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.TargetDataLine
import javax.swing.SwingUtilities
import kotlin.math.sqrt

/**
 * Engine nhận diện giọng nói Tiếng Việt 100% Offline trên Desktop (Windows / macOS / Linux):
 *  - Sử dụng `sherpa-onnx v2.0.4` (Apache-2.0) + model `Zipformer-Vi-30M-int8` (~25 MB, huấn luyện trên 6.000h tiếng Việt)
 *    kết hợp `Silero VAD` (~0.6 MB) tự động lọc bỏ tạp âm quán ồn, tiếng ly cốc, tiếng nhạc nền và khoảng lặng.
 *  - Hỗ trợ `Hotwords` (Contextual Biasing): tự động mã hóa BPE trực tiếp từ Danh mục Thực đơn quán vào `hotwords.txt`
 *    để bộ giải mã âm thanh ưu tiên nghe ra đúng tên món có sẵn trong quán.
 *  - Thu âm trực tiếp qua `javax.sound.sampled.TargetDataLine` (16kHz PCM Mono) ngay trong ứng dụng,
 *    KHÔNG mở bất kỳ cửa sổ trình duyệt nào và KHÔNG cần Internet sau khi tải gói model.
 */
object SherpaOnnxDesktopEngine {

    private const val KEY_PREFER_OFFLINE_VOICE_AI = "KS_PREFER_OFFLINE_VOICE_AI_V1"
    private const val SHERPA_VERSION = "2.0.4"
    private const val VI_MODEL_FOLDER = "sherpa-onnx-zipformer-vi-30M-int8-2026-02-09"

    private const val JVM_JAR_NAME = "sherpa-onnx-jvm-$SHERPA_VERSION.jar"
    private const val JVM_JAR_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$SHERPA_VERSION/$JVM_JAR_NAME"

    private const val VAD_FILE_NAME = "silero_vad.onnx"
    private const val VAD_MODEL_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/$VAD_FILE_NAME"

    private const val VI_MODEL_ARCHIVE_NAME = "$VI_MODEL_FOLDER.tar.bz2"
    private const val VI_MODEL_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/$VI_MODEL_ARCHIVE_NAME"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val platformTag: String? = detectPlatformNativeTag()
    val isPlatformSupported: Boolean = platformTag != null

    private val _aiState = MutableStateFlow(
        OfflineVoiceAiState(
            isSupportedOnPlatform = isPlatformSupported,
            status = if (isPlatformSupported) OfflineVoiceAiStatus.NOT_INSTALLED else OfflineVoiceAiStatus.UNSUPPORTED,
            preferOfflineEngine = KitStorage.getBoolean(KEY_PREFER_OFFLINE_VOICE_AI, true)
        )
    )
    val aiStateFlow: StateFlow<OfflineVoiceAiState> = _aiState.asStateFlow()

    @Volatile
    private var catalogSnapshot: List<D_FOOD_MON> = emptyList()

    @Volatile
    private var lastHotwordsSignature: Int = 0

    @Volatile
    private var downloadJob: Job? = null

    @Volatile
    private var captureJob: Job? = null

    @Volatile
    private var activeMicLine: TargetDataLine? = null

    // Giữ duy nhất 1 URLClassLoader suốt vòng đời JVM để thư viện JNI native không bao giờ xung đột ClassLoader
    @Volatile
    private var sharedSherpaClassLoader: URLClassLoader? = null

    init {
        refreshInstallStatus()
    }

    private fun rootAiDir(): File =
        File(DesktopRuntimeEnv.resolveAppDataDir(), "ai_voice_offline")

    private fun libDir(): File = File(rootAiDir(), "lib")
    private fun vadDir(): File = File(rootAiDir(), "vad")
    private fun modelBaseDir(): File = File(rootAiDir(), "model")
    private fun viModelDir(): File = File(modelBaseDir(), VI_MODEL_FOLDER)

    private fun nativeJarName(): String? {
        val tag = platformTag ?: return null
        return "sherpa-onnx-native-lib-$tag-$SHERPA_VERSION.jar"
    }

    private fun nativeJarUrl(): String? {
        val name = nativeJarName() ?: return null
        return "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$SHERPA_VERSION/$name"
    }

    private data class ResolvedModelFiles(
        val jvmJar: File,
        val nativeJar: File,
        val vadModel: File,
        val encoder: File,
        val decoder: File,
        val joiner: File,
        val tokens: File
    )

    private fun resolveInstalledFiles(): ResolvedModelFiles? {
        val natName = nativeJarName() ?: return null
        val jvmJar = File(libDir(), JVM_JAR_NAME)
        val natJar = File(libDir(), natName)
        val vadFile = File(vadDir(), VAD_FILE_NAME)
        val mDir = viModelDir()

        if (!jvmJar.isFile || jvmJar.length() < 50_000L) return null
        if (!natJar.isFile || natJar.length() < 1_000_000L) return null
        if (!vadFile.isFile || vadFile.length() < 100_000L) return null
        if (!mDir.isDirectory) return null

        val files = mDir.listFiles()?.toList().orEmpty()
        val encoder = files.firstOrNull { it.isFile && it.name.startsWith("encoder") && it.name.endsWith(".onnx") }
            ?: return null
        val decoder = files.firstOrNull { it.isFile && it.name.startsWith("decoder") && it.name.endsWith(".onnx") }
            ?: return null
        val joiner = files.firstOrNull { it.isFile && it.name.startsWith("joiner") && it.name.endsWith(".onnx") }
            ?: return null
        val tokens = File(mDir, "tokens.txt").takeIf { it.isFile && it.length() > 100L }
            ?: return null

        return ResolvedModelFiles(
            jvmJar = jvmJar,
            nativeJar = natJar,
            vadModel = vadFile,
            encoder = encoder,
            decoder = decoder,
            joiner = joiner,
            tokens = tokens
        )
    }

    fun isReady(): Boolean = isPlatformSupported && resolveInstalledFiles() != null

    fun shouldUseOfflineEngine(): Boolean =
        isPlatformSupported && _aiState.value.preferOfflineEngine && isReady()

    fun setPreferOfflineEngine(prefer: Boolean) {
        KitStorage.putBoolean(KEY_PREFER_OFFLINE_VOICE_AI, prefer)
        _aiState.update { it.copy(preferOfflineEngine = prefer) }
    }

    fun updateCatalogHint(catalog: List<D_FOOD_MON>) {
        if (catalog.isNotEmpty()) {
            catalogSnapshot = catalog
        }
    }

    fun refreshInstallStatus() {
        if (!isPlatformSupported) {
            _aiState.value = OfflineVoiceAiState(
                isSupportedOnPlatform = false,
                status = OfflineVoiceAiStatus.UNSUPPORTED
            )
            return
        }
        val resolved = resolveInstalledFiles()
        val dir = rootAiDir()
        if (resolved != null) {
            val totalBytes = computeDirSize(dir)
            val mb = (totalBytes.toDouble() / (1024.0 * 1024.0) * 10.0).toLong() / 10.0
            _aiState.update {
                it.copy(
                    isSupportedOnPlatform = true,
                    status = OfflineVoiceAiStatus.READY,
                    progressPercent = 100,
                    statusMessage = "Đã cài đặt AI Tiếng Việt Offline (Zipformer-Vi + Silero VAD)",
                    errorMessage = null,
                    installedSizeMb = mb,
                    installDirPath = dir.absolutePath
                )
            }
        } else if (downloadJob?.isActive != true) {
            _aiState.update {
                it.copy(
                    isSupportedOnPlatform = true,
                    status = OfflineVoiceAiStatus.NOT_INSTALLED,
                    progressPercent = 0,
                    statusMessage = "Chưa tải gói AI Giọng nói Offline (~34 MB, Apache-2.0)",
                    installedSizeMb = 0.0,
                    installDirPath = dir.absolutePath
                )
            }
        }
    }

    fun startDownloadAndInstall() {
        if (!isPlatformSupported) return
        if (downloadJob?.isActive == true) return

        val natUrl = nativeJarUrl() ?: return
        val natName = nativeJarName() ?: return

        downloadJob = scope.launch {
            try {
                _aiState.update {
                    it.copy(
                        status = OfflineVoiceAiStatus.DOWNLOADING,
                        progressPercent = 2,
                        statusMessage = "Đang khởi tạo thư mục AI Giọng nói Offline...",
                        errorMessage = null
                    )
                }

                libDir().mkdirs()
                vadDir().mkdirs()
                modelBaseDir().mkdirs()

                // 1. Tải sherpa-onnx-jvm JAR (~0.2 MB) -> 2%..6%
                downloadFileWithProgress(
                    urlStr = JVM_JAR_URL,
                    destFile = File(libDir(), JVM_JAR_NAME),
                    label = "Thư viện điều khiển Sherpa-ONNX JVM",
                    basePct = 2,
                    spanPct = 4
                )

                // 2. Tải thư viện Native C++/ONNXRuntime cho hệ điều hành (~8.4 MB) -> 6%..28%
                downloadFileWithProgress(
                    urlStr = natUrl,
                    destFile = File(libDir(), natName),
                    label = "Nhân ONNX Runtime x64",
                    basePct = 6,
                    spanPct = 22
                )

                // 3. Tải bộ lọc tiếng ồn Silero VAD (~0.6 MB) -> 28%..32%
                downloadFileWithProgress(
                    urlStr = VAD_MODEL_URL,
                    destFile = File(vadDir(), VAD_FILE_NAME),
                    label = "Bộ lọc tạp âm Silero VAD",
                    basePct = 28,
                    spanPct = 4
                )

                // 4. Tải gói ngôn ngữ Tiếng Việt Zipformer-Vi-30M-int8 (~25.2 MB) -> 32%..90%
                val archiveFile = File(modelBaseDir(), VI_MODEL_ARCHIVE_NAME)
                downloadFileWithProgress(
                    urlStr = VI_MODEL_URL,
                    destFile = archiveFile,
                    label = "Model Tiếng Việt Zipformer-Vi (6.000h)",
                    basePct = 32,
                    spanPct = 58
                )

                // 5. Giải nén .tar.bz2 bằng công cụ tar có sẵn của Windows 10/11 / macOS / Linux
                _aiState.update {
                    it.copy(
                        progressPercent = 92,
                        statusMessage = "Đang giải nén model Tiếng Việt Zipformer-Vi..."
                    )
                }
                val existingModelDir = viModelDir()
                if (existingModelDir.exists()) {
                    existingModelDir.deleteRecursively()
                }

                val proc = ProcessBuilder(
                    "tar",
                    "-xjf",
                    archiveFile.absolutePath,
                    "-C",
                    modelBaseDir().absolutePath
                ).redirectErrorStream(true).start()

                val tarOutput = proc.inputStream.bufferedReader().readText()
                val exitCode = proc.waitFor()
                runCatching { archiveFile.delete() }

                if (exitCode != 0) {
                    throw IllegalStateException("Giải nén gói model thất bại (tar code $exitCode): ${tarOutput.take(180)}")
                }

                if (resolveInstalledFiles() == null) {
                    throw IllegalStateException("Gói model sau giải nén thiếu tệp ONNX hoặc tokens.txt!")
                }

                setPreferOfflineEngine(true)
                refreshInstallStatus()
            } catch (t: Throwable) {
                _aiState.update {
                    it.copy(
                        status = OfflineVoiceAiStatus.ERROR,
                        progressPercent = 0,
                        statusMessage = "Tải gói AI Offline chưa thành công",
                        errorMessage = t.message ?: "Lỗi kết nối mạng khi tải gói model"
                    )
                }
            }
        }
    }

    fun deleteInstalledModel() {
        stopListening()
        downloadJob?.cancel()
        downloadJob = null
        runCatching { vadDir().deleteRecursively() }
        runCatching { modelBaseDir().deleteRecursively() }
        runCatching {
            libDir().listFiles()?.forEach { f ->
                if (!f.delete()) f.deleteOnExit()
            }
        }
        refreshInstallStatus()
    }

    fun stopListening() {
        val job = captureJob
        captureJob = null
        job?.cancel()
        val line = activeMicLine
        activeMicLine = null
        if (line != null) {
            runCatching { line.stop() }
            runCatching { line.close() }
        }
    }

    /**
     * Khởi chạy luồng thu âm trực tiếp từ Micro máy tính -> lọc nhiễu bằng Silero VAD -> giải mã Offline bằng Zipformer-Vi.
     */
    fun startListening(
        onStateUpdate: (VoiceEngineState) -> Unit,
        onUtterance: (String) -> Unit
    ): Boolean {
        val files = resolveInstalledFiles() ?: return false
        stopListening()

        val format = AudioFormat(16000f, 16, 1, true, false)
        val lineInfo = DataLine.Info(TargetDataLine::class.java, format)
        if (!AudioSystem.isLineSupported(lineInfo)) {
            onStateUpdate(
                VoiceEngineState(
                    isListening = false,
                    errorMessage = "Không tìm thấy thiết bị Micro 16kHz trên máy tính. Vui lòng kiểm tra giắc cắm hoặc quyền Micro Windows!"
                )
            )
            return false
        }

        captureJob = scope.launch {
            var vadObj: Any? = null
            var recognizerObj: Any? = null
            var micLine: TargetDataLine? = null

            try {
                onStateUpdate(
                    VoiceEngineState(
                        isListening = true,
                        statusText = "Đang nạp AI Tiếng Việt Offline & từ khóa Thực đơn...",
                        partialTranscript = "",
                        rmsLevel = 0.15f,
                        errorMessage = null
                    )
                )

                val loader = getOrCreateClassLoader(files)
                val hotwordsFile = buildCatalogHotwordsFile(files.tokens, catalogSnapshot)

                vadObj = createSileroVadReflect(loader, files.vadModel)
                recognizerObj = createOfflineRecognizerReflect(loader, files, hotwordsFile)

                val vadClass = loader.loadClass("com.k2fsa.sherpa.onnx.Vad")
                val acceptVadMethod = vadClass.getMethod("acceptWaveform", FloatArray::class.java)
                val isSpeechMethod = vadClass.getMethod("isSpeechDetected")
                val emptyVadMethod = vadClass.getMethod("empty")
                val frontVadMethod = vadClass.getMethod("front")
                val popVadMethod = vadClass.getMethod("pop")
                val flushVadMethod = vadClass.getMethod("flush")

                val segClass = loader.loadClass("com.k2fsa.sherpa.onnx.SpeechSegment")
                val getSamplesMethod = segClass.getMethod("getSamples")

                val recClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineRecognizer")
                val streamClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineStream")
                val resClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineRecognizerResult")

                val createStreamMethod = recClass.getMethod("createStream")
                val decodeMethod = recClass.getMethod("decode", streamClass)
                val getResultMethod = recClass.getMethod("getResult", streamClass)
                val acceptStreamMethod = streamClass.getMethod("acceptWaveform", FloatArray::class.java, Int::class.javaPrimitiveType)
                val releaseStreamMethod = streamClass.getMethod("release")
                val getTextMethod = resClass.getMethod("getText")

                micLine = (AudioSystem.getLine(lineInfo) as TargetDataLine).also {
                    it.open(format, 16000 * 2) // bộ đệm 1 giây
                    it.start()
                    activeMicLine = it
                }

                onStateUpdate(
                    VoiceEngineState(
                        isListening = true,
                        statusText = "🟢 AI Offline đang nghe (lọc ồn VAD + ưu tiên món quán)...",
                        partialTranscript = "",
                        rmsLevel = 0.22f,
                        errorMessage = null
                    )
                )

                // Mỗi khung đọc 512 mẫu (1024 byte = 32ms ở 16kHz), khớp chính xác windowSize=512 của Silero VAD
                val byteBuf = ByteArray(1024)
                val floatChunk = FloatArray(512)
                var wasSpeaking = false

                fun drainAndDecodeSegments() {
                    while (!(emptyVadMethod.invoke(vadObj) as Boolean)) {
                        val segment = frontVadMethod.invoke(vadObj)
                        popVadMethod.invoke(vadObj)
                        val samples = getSamplesMethod.invoke(segment) as? FloatArray ?: continue
                        // Bỏ qua tiếng gõ bàn / tiếng ly tách cực ngắn (< 0.22 giây = 3520 mẫu)
                        if (samples.size < 3520) continue

                        val stream = createStreamMethod.invoke(recognizerObj)
                        try {
                            acceptStreamMethod.invoke(stream, samples, 16000)
                            decodeMethod.invoke(recognizerObj, stream)
                            val res = getResultMethod.invoke(recognizerObj, stream)
                            val rawText = (getTextMethod.invoke(res) as? String)?.trim().orEmpty()
                            if (rawText.isNotEmpty()) {
                                val normalizedText = rawText.lowercase().replace(Regex("\\s+"), " ")
                                SwingUtilities.invokeLater {
                                    onUtterance(normalizedText)
                                }
                            }
                        } finally {
                            runCatching { releaseStreamMethod.invoke(stream) }
                        }
                    }
                }

                while (isActive && micLine.isOpen) {
                    var offset = 0
                    while (offset < byteBuf.size && isActive) {
                        val read = micLine.read(byteBuf, offset, byteBuf.size - offset)
                        if (read <= 0) break
                        offset += read
                    }
                    if (!isActive || offset < byteBuf.size) break

                    val bb = ByteBuffer.wrap(byteBuf).order(ByteOrder.LITTLE_ENDIAN)
                    var sumSq = 0.0
                    for (i in 0 until 512) {
                        val s = bb.short.toFloat() / 32768.0f
                        floatChunk[i] = s
                        sumSq += (s * s).toDouble()
                    }
                    val rms = sqrt(sumSq / 512.0).toFloat()
                    val uiRms = (rms * 5.5f).coerceIn(0.12f, 1.0f)

                    acceptVadMethod.invoke(vadObj, floatChunk)
                    val speakingNow = isSpeechMethod.invoke(vadObj) as Boolean

                    if (speakingNow != wasSpeaking) {
                        wasSpeaking = speakingNow
                        onStateUpdate(
                            VoiceEngineState(
                                isListening = true,
                                statusText = if (speakingNow) {
                                    "🎙️ Đang thu câu gọi món..."
                                } else {
                                    "🟢 AI Offline đang nghe (lọc ồn VAD + ưu tiên món quán)..."
                                },
                                partialTranscript = if (speakingNow) "Đang nhận diện giọng nói Tiếng Việt..." else "",
                                rmsLevel = uiRms,
                                errorMessage = null
                            )
                        )
                    } else if (speakingNow) {
                        onStateUpdate(
                            VoiceEngineState(
                                isListening = true,
                                statusText = "🎙️ Đang thu câu gọi món...",
                                partialTranscript = "Đang nhận diện giọng nói Tiếng Việt...",
                                rmsLevel = uiRms,
                                errorMessage = null
                            )
                        )
                    }

                    drainAndDecodeSegments()
                }

                runCatching {
                    flushVadMethod.invoke(vadObj)
                    drainAndDecodeSegments()
                }
            } catch (t: Throwable) {
                if (isActive) {
                    onStateUpdate(
                        VoiceEngineState(
                            isListening = false,
                            errorMessage = "Lỗi AI Giọng nói Offline: ${t.cause?.message ?: t.message}"
                        )
                    )
                }
            } finally {
                runCatching { micLine?.stop() }
                runCatching { micLine?.close() }
                if (activeMicLine === micLine) activeMicLine = null
                runCatching {
                    vadObj?.javaClass?.getMethod("release")?.invoke(vadObj)
                }
                runCatching {
                    recognizerObj?.javaClass?.getMethod("release")?.invoke(recognizerObj)
                }
            }
        }
        return true
    }

    @Synchronized
    private fun getOrCreateClassLoader(files: ResolvedModelFiles): URLClassLoader {
        val existing = sharedSherpaClassLoader
        if (existing != null) return existing
        val created = URLClassLoader(
            arrayOf(files.jvmJar.toURI().toURL(), files.nativeJar.toURI().toURL()),
            SherpaOnnxDesktopEngine::class.java.classLoader
        )
        sharedSherpaClassLoader = created
        return created
    }

    private fun createSileroVadReflect(loader: ClassLoader, vadFile: File): Any {
        val sileroBuilderClass = loader.loadClass("com.k2fsa.sherpa.onnx.SileroVadModelConfig\$Builder")
        val sileroClass = loader.loadClass("com.k2fsa.sherpa.onnx.SileroVadModelConfig")
        val sBuilder = sileroClass.getMethod("builder").invoke(null)
        sileroBuilderClass.getMethod("setModel", String::class.java).invoke(sBuilder, vadFile.absolutePath)
        sileroBuilderClass.getMethod("setThreshold", Float::class.javaPrimitiveType).invoke(sBuilder, 0.45f)
        sileroBuilderClass.getMethod("setMinSilenceDuration", Float::class.javaPrimitiveType).invoke(sBuilder, 0.42f)
        sileroBuilderClass.getMethod("setMinSpeechDuration", Float::class.javaPrimitiveType).invoke(sBuilder, 0.22f)
        sileroBuilderClass.getMethod("setMaxSpeechDuration", Float::class.javaPrimitiveType).invoke(sBuilder, 10.0f)
        sileroBuilderClass.getMethod("setWindowSize", Int::class.javaPrimitiveType).invoke(sBuilder, 512)
        val sileroCfg = sileroBuilderClass.getMethod("build").invoke(sBuilder)

        val vadCfgClass = loader.loadClass("com.k2fsa.sherpa.onnx.VadModelConfig")
        val vadBuilderClass = loader.loadClass("com.k2fsa.sherpa.onnx.VadModelConfig\$Builder")
        val vBuilder = vadCfgClass.getMethod("builder").invoke(null)
        vadBuilderClass.getMethod("setSileroVadModelConfig", sileroClass).invoke(vBuilder, sileroCfg)
        vadBuilderClass.getMethod("setSampleRate", Int::class.javaPrimitiveType).invoke(vBuilder, 16000)
        vadBuilderClass.getMethod("setNumThreads", Int::class.javaPrimitiveType).invoke(vBuilder, 1)
        vadBuilderClass.getMethod("setProvider", String::class.java).invoke(vBuilder, "cpu")
        vadBuilderClass.getMethod("setDebug", Boolean::class.javaPrimitiveType).invoke(vBuilder, false)
        val vadModelCfg = vadBuilderClass.getMethod("build").invoke(vBuilder)

        val vadClass = loader.loadClass("com.k2fsa.sherpa.onnx.Vad")
        return vadClass.getConstructor(vadCfgClass).newInstance(vadModelCfg)
    }

    private fun createOfflineRecognizerReflect(
        loader: ClassLoader,
        files: ResolvedModelFiles,
        hotwordsFile: File?
    ): Any {
        val transClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig")
        val transBuilderClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig\$Builder")
        val tBuilder = transClass.getMethod("builder").invoke(null)
        transBuilderClass.getMethod("setEncoder", String::class.java).invoke(tBuilder, files.encoder.absolutePath)
        transBuilderClass.getMethod("setDecoder", String::class.java).invoke(tBuilder, files.decoder.absolutePath)
        transBuilderClass.getMethod("setJoiner", String::class.java).invoke(tBuilder, files.joiner.absolutePath)
        val transCfg = transBuilderClass.getMethod("build").invoke(tBuilder)

        val modelClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineModelConfig")
        val modelBuilderClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineModelConfig\$Builder")
        val mBuilder = modelClass.getMethod("builder").invoke(null)
        modelBuilderClass.getMethod("setTransducer", transClass).invoke(mBuilder, transCfg)
        modelBuilderClass.getMethod("setTokens", String::class.java).invoke(mBuilder, files.tokens.absolutePath)
        modelBuilderClass.getMethod("setNumThreads", Int::class.javaPrimitiveType).invoke(mBuilder, 2)
        modelBuilderClass.getMethod("setProvider", String::class.java).invoke(mBuilder, "cpu")
        modelBuilderClass.getMethod("setDebug", Boolean::class.javaPrimitiveType).invoke(mBuilder, false)
        val modelCfg = modelBuilderClass.getMethod("build").invoke(mBuilder)

        val recCfgClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineRecognizerConfig")
        val recBuilderClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineRecognizerConfig\$Builder")
        val recClass = loader.loadClass("com.k2fsa.sherpa.onnx.OfflineRecognizer")

        // Ưu tiên chế độ modified_beam_search kèm Hotwords từ Danh mục món của quán
        if (hotwordsFile != null && hotwordsFile.isFile && hotwordsFile.length() > 0L) {
            val withHotwords = runCatching {
                val rBuilder = recCfgClass.getMethod("builder").invoke(null)
                recBuilderClass.getMethod("setOfflineModelConfig", modelClass).invoke(rBuilder, modelCfg)
                recBuilderClass.getMethod("setDecodingMethod", String::class.java).invoke(rBuilder, "modified_beam_search")
                recBuilderClass.getMethod("setMaxActivePaths", Int::class.javaPrimitiveType).invoke(rBuilder, 4)
                recBuilderClass.getMethod("setHotwordsFile", String::class.java).invoke(rBuilder, hotwordsFile.absolutePath)
                recBuilderClass.getMethod("setHotwordsScore", Float::class.javaPrimitiveType).invoke(rBuilder, 1.55f)
                val recCfg = recBuilderClass.getMethod("build").invoke(rBuilder)
                recClass.getConstructor(recCfgClass).newInstance(recCfg)
            }.getOrNull()
            if (withHotwords != null) return withHotwords
        }

        // Dự phòng an toàn tuyệt đối với greedy_search
        val fallbackBuilder = recCfgClass.getMethod("builder").invoke(null)
        recBuilderClass.getMethod("setOfflineModelConfig", modelClass).invoke(fallbackBuilder, modelCfg)
        recBuilderClass.getMethod("setDecodingMethod", String::class.java).invoke(fallbackBuilder, "greedy_search")
        val fallbackCfg = recBuilderClass.getMethod("build").invoke(fallbackBuilder)
        return recClass.getConstructor(recCfgClass).newInstance(fallbackCfg)
    }

    /**
     * Mã hóa danh sách tên món trong Thực đơn quán thành các BPE Subword Token hợp lệ 100% dựa theo `tokens.txt`
     * để bơm trực tiếp làm Contextual Hotwords cho `sherpa-onnx` mà không phụ thuộc `bpe.vocab` ngoài.
     */
    private fun buildCatalogHotwordsFile(tokensFile: File, catalog: List<D_FOOD_MON>): File? = runCatching {
        if (catalog.isEmpty()) return null
        val outFile = File(rootAiDir(), "catalog_hotwords.txt")
        val sig = catalog.fold(17) { acc, m -> acc * 31 + m.tenFood.hashCode() + m.favourite }
        if (sig == lastHotwordsSignature && outFile.isFile && outFile.length() > 0L) {
            return outFile
        }

        val tokenSet = HashSet<String>(1024)
        var upperCount = 0
        var lowerCount = 0
        var maxPieceLen = 1

        tokensFile.useLines(Charsets.UTF_8) { lines ->
            lines.forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) return@forEach
                val spaceIdx = trimmed.lastIndexOf(' ')
                val piece = if (spaceIdx > 0) trimmed.substring(0, spaceIdx).trim() else return@forEach
                if (piece.isNotEmpty() && !piece.startsWith("<")) {
                    tokenSet.add(piece)
                    if (piece.length > maxPieceLen) maxPieceLen = piece.length
                    for (ch in piece) {
                        if (ch.isLetter()) {
                            if (ch.isUpperCase()) upperCount++ else if (ch.isLowerCase()) lowerCount++
                        }
                    }
                }
            }
        }
        if (tokenSet.isEmpty()) return null
        val useUpper = upperCount > lowerCount

        val prioritizedNames = catalog
            .sortedByDescending { it.favourite }
            .map { it.tenFood.trim() }
            .filter { it.length >= 3 }
            .distinct()
            .take(220)

        val hotwordLines = LinkedHashSet<String>()
        for (rawName in prioritizedNames) {
            val cleaned = rawName
                .replace(Regex("[^\\p{L}\\s]"), " ")
                .trim()
                .replace(Regex("\\s+"), " ")
            if (cleaned.isEmpty()) continue
            val cased = if (useUpper) cleaned.uppercase() else cleaned.lowercase()
            val words = cased.split(' ').filter { it.isNotEmpty() }
            if (words.isEmpty()) continue

            val pieces = mutableListOf<String>()
            var allSegmented = true

            for (word in words) {
                val target = "\u2581$word"
                var pos = 0
                while (pos < target.length) {
                    val maxEnd = minOf(target.length, pos + maxPieceLen)
                    var matchedPiece: String? = null
                    for (end in maxEnd downTo (pos + 1)) {
                        val sub = target.substring(pos, end)
                        if (sub in tokenSet) {
                            matchedPiece = sub
                            break
                        }
                    }
                    if (matchedPiece == null) {
                        allSegmented = false
                        break
                    }
                    pieces.add(matchedPiece)
                    pos += matchedPiece.length
                }
                if (!allSegmented) break
            }

            if (allSegmented && pieces.size in 2..24) {
                val boost = if (words.size >= 3) "1.65" else "1.45"
                hotwordLines.add("${pieces.joinToString(" ")} :$boost")
            }
        }

        if (hotwordLines.isEmpty()) return null
        outFile.parentFile?.mkdirs()
        outFile.writeText(hotwordLines.joinToString("\n") + "\n", Charsets.UTF_8)
        lastHotwordsSignature = sig
        outFile
    }.getOrNull()

    private fun downloadFileWithProgress(
        urlStr: String,
        destFile: File,
        label: String,
        basePct: Int,
        spanPct: Int
    ) {
        if (destFile.isFile && destFile.length() > 50_000L && !destFile.name.endsWith(".tar.bz2")) {
            _aiState.update {
                it.copy(
                    progressPercent = basePct + spanPct,
                    statusMessage = "Đã có sẵn $label"
                )
            }
            return
        }

        val partFile = File(destFile.parentFile, "${destFile.name}.part")
        var currentUrl = urlStr
        var redirects = 0
        var conn: HttpURLConnection

        while (true) {
            conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "BanLePOS-Desktop/$SHERPA_VERSION")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308) && redirects < 6) {
                val nextLoc = conn.getHeaderField("Location")
                conn.disconnect()
                if (nextLoc.isNullOrBlank()) throw IllegalStateException("Chuyển hướng tải $label không hợp lệ ($code)")
                currentUrl = nextLoc
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("Máy chủ trả về mã lỗi HTTP $code khi tải $label")
            }
            break
        }

        val totalLen = conn.contentLengthLong
        var downloaded = 0L
        var lastReportedPct = -1

        try {
            BufferedInputStream(conn.inputStream, 64 * 1024).use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        downloaded += n
                        val pct = if (totalLen > 0L) {
                            (basePct + ((downloaded.toDouble() / totalLen.toDouble()) * spanPct).toInt())
                                .coerceIn(basePct, basePct + spanPct)
                        } else {
                            basePct + (spanPct / 2)
                        }
                        if (pct != lastReportedPct) {
                            lastReportedPct = pct
                            val dlMb = String.format("%.1f", downloaded.toDouble() / (1024.0 * 1024.0))
                            val totMb = if (totalLen > 0L) String.format("/ %.1f MB", totalLen.toDouble() / (1024.0 * 1024.0)) else "MB"
                            _aiState.update {
                                it.copy(
                                    progressPercent = pct,
                                    statusMessage = "Đang tải $label ($dlMb $totMb)..."
                                )
                            }
                        }
                    }
                }
            }
            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }
        } finally {
            conn.disconnect()
            if (partFile.exists()) runCatching { partFile.delete() }
        }
    }

    private fun computeDirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun detectPlatformNativeTag(): String? {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val arch = System.getProperty("os.arch").orEmpty().lowercase()
        val isArm64 = arch.contains("aarch64") || arch.contains("arm64")
        val isX64 = arch.contains("amd64") || arch.contains("x86_64")

        return when {
            os.contains("win") && isX64 -> "win-x64"
            os.contains("win") && isArm64 -> "win-arm64"
            os.contains("mac") && isArm64 -> "osx-aarch64"
            os.contains("mac") && isX64 -> "osx-x64"
            (os.contains("nix") || os.contains("nux")) && isX64 -> "linux-x64"
            (os.contains("nix") || os.contains("nux")) && isArm64 -> "linux-aarch64"
            else -> null
        }
    }
}
