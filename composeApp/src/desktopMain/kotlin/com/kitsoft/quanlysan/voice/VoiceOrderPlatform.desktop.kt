package com.kitsoft.quanlysan.voice

import com.kitsoft.quanlysan.utils.DesktopRuntimeEnv
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.util.UUID
import javax.swing.SwingUtilities

/**
 * Bộ thu âm & nhận diện Tiếng Việt (vi-VN) liên tục trên Máy tính (Windows / macOS / Linux):
 *  - Giữ cố định cổng Loopback `127.0.0.1:53868` (origin không đổi) kết hợp thư mục hồ sơ trình duyệt riêng bền vững
 *    (`%USERPROFILE%\.quanlysan_pos\voice_mic_profile_*`) để quyền Micro CHỈ HỎI ĐÚNG 1 LẦN DUY NHẤT khi dùng lần đầu,
 *    các lần sau (kể cả tắt máy mở lại) tự động thu âm ngay không hỏi lại.
 *  - Mở cửa sổ tiện ích `--app` siêu nhỏ gọn neo cố định ở góc dưới bên phải màn hình, không che tờ hóa đơn bán hàng.
 */
actual object VoiceOrderPlatform {

    actual val isSupported: Boolean = true

    /**
     * Dải cổng cố định ưu tiên để giữ nguyên Origin `http://127.0.0.1:53868` qua mọi phiên làm việc,
     * giúp Edge / Chrome ghi nhớ vĩnh viễn quyền Micro sau 1 lần bấm Allow đầu tiên.
     */
    private val PREFERRED_LOOPBACK_PORTS = intArrayOf(53868, 53869, 53870, 53871, 53872)

    // Kích thước ban đầu vừa đủ hiển thị nút [Allow] ở lần cấp quyền đầu tiên, sau đó tự thu gọn còn 300x132
    private const val INITIAL_WIN_W = 336
    private const val INITIAL_WIN_H = 192
    private const val ACTIVE_WIN_W = 300
    private const val ACTIVE_WIN_H = 132
    private const val RIGHT_MARGIN_PX = 14
    private const val BOTTOM_MARGIN_ABOVE_FAB_PX = 82

    private val _state = MutableStateFlow(VoiceEngineState())
    actual val stateFlow: StateFlow<VoiceEngineState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val serverMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Volatile
    private var isActiveSession: Boolean = false

    @Volatile
    private var sessionToken: String = ""

    @Volatile
    private var bridgeServer: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    @Volatile
    private var boundPort: Int = 0

    @Volatile
    private var micBrowserProcess: Process? = null

    @Volatile
    private var utteranceCallback: ((String) -> Unit)? = null

    private var lastDeliveredText: String = ""
    private var lastDeliveredAtMs: Long = 0L

    init {
        runCatching {
            Runtime.getRuntime().addShutdownHook(Thread {
                isActiveSession = false
                runCatching { micBrowserProcess?.destroy() }
                runCatching { bridgeServer?.stop(100, 250) }
            })
        }
    }

    @Volatile
    private var usingOfflineSherpaSession: Boolean = false

    actual fun startContinuousListening(onUtterance: (String) -> Unit) {
        // Ưu tiên 1: Nếu đã cài gói AI Tiếng Việt Offline (sherpa-onnx Zipformer-Vi + Silero VAD) -> chạy trực tiếp trong app không cần trình duyệt!
        if (SherpaOnnxDesktopEngine.shouldUseOfflineEngine()) {
            if (isActiveSession && usingOfflineSherpaSession) {
                utteranceCallback = onUtterance
                return
            }
            utteranceCallback = onUtterance
            isActiveSession = true
            usingOfflineSherpaSession = true
            val started = SherpaOnnxDesktopEngine.startListening(
                onStateUpdate = { st ->
                    if (usingOfflineSherpaSession) {
                        _state.value = st
                        if (!st.isListening && st.errorMessage != null) {
                            isActiveSession = false
                            usingOfflineSherpaSession = false
                        }
                    }
                },
                onUtterance = { text ->
                    deliverOnMainDedup(text)
                }
            )
            if (started) return
            usingOfflineSherpaSession = false
        }

        if (isActiveSession && bridgeServer != null && micBrowserProcess?.isAlive == true) {
            utteranceCallback = onUtterance
            return
        }

        usingOfflineSherpaSession = false

        utteranceCallback = onUtterance
        isActiveSession = true
        val token = UUID.randomUUID().toString()
        sessionToken = token

        _state.value = VoiceEngineState(
            isListening = true,
            statusText = "Đang mở Micro Tiếng Việt góc phải màn hình...",
            partialTranscript = "",
            rmsLevel = 0.2f,
            errorMessage = null
        )

        scope.launch {
            try {
                val port = ensureBridgeServerStarted()
                // Đường dẫn `/mic` và cổng `port` luôn giữ nguyên để trình duyệt nhận diện đúng 1 Origin duy nhất
                val micUrl = "http://127.0.0.1:$port/mic?t=$token"
                val launched = launchCompactRightCornerWindow(micUrl)
                if (!launched) {
                    _state.update {
                        it.copy(
                            statusText = "Chế độ nhập giọng nói trực tiếp (bấm Win + H để đọc Tiếng Việt vào ô bên dưới)",
                            errorMessage = null
                        )
                    }
                }
            } catch (t: Throwable) {
                isActiveSession = false
                _state.value = VoiceEngineState(
                    isListening = false,
                    errorMessage = "Không khởi tạo được cầu nối Micro trên máy tính: ${t.message}"
                )
            }
        }
    }

    actual fun stopContinuousListening() {
        isActiveSession = false
        utteranceCallback = null
        if (usingOfflineSherpaSession) {
            usingOfflineSherpaSession = false
            SherpaOnnxDesktopEngine.stopListening()
        }
        val procToCheck = micBrowserProcess
        micBrowserProcess = null
        _state.value = VoiceEngineState(
            isListening = false,
            statusText = "",
            partialTranscript = "",
            rmsLevel = 0f,
            errorMessage = null
        )
        if (procToCheck != null) {
            scope.launch {
                // Chờ cửa sổ tiện ích tự gọi window.close() để lưu bền vững file Preferences quyền Micro xuống ổ đĩa
                delay(2_400L)
                if (procToCheck.isAlive && !isActiveSession) {
                    runCatching { procToCheck.destroy() }
                }
            }
        }
    }

    private suspend fun ensureBridgeServerStarted(): Int = serverMutex.withLock {
        val existing = bridgeServer
        if (existing != null && boundPort > 0) {
            return boundPort
        }

        val loopbackAddr = InetAddress.getByName("127.0.0.1")
        var chosenPort = 0
        for (candidate in PREFERRED_LOOPBACK_PORTS) {
            val canBind = runCatching {
                ServerSocket(candidate, 8, loopbackAddr).use { true }
            }.getOrDefault(false)
            if (canBind) {
                chosenPort = candidate
                break
            }
        }
        if (chosenPort == 0) {
            chosenPort = ServerSocket(0, 8, loopbackAddr).use { it.localPort }
        }

        val server = embeddedServer(CIO, port = chosenPort, host = "127.0.0.1") {
            routing {
                get("/mic") {
                    val reqToken = call.request.queryParameters["t"].orEmpty()
                    if (!isActiveSession || reqToken.isBlank() || reqToken != sessionToken) {
                        call.respondText(
                            "<html><body style='background:#0f172a;color:#94a3b8;font-family:sans-serif;font-size:12px;padding:12px'>Phiên Micro đã kết thúc.<script>window.close();</script></body></html>",
                            ContentType.Text.Html
                        )
                        return@get
                    }
                    call.respondText(buildMicMiniAppHtml(reqToken), ContentType.Text.Html)
                }

                get("/ping") {
                    val ok = isActiveSession && call.request.queryParameters["t"] == sessionToken
                    call.respondText("""{"active":$ok}""", ContentType.Application.Json)
                }

                post("/event") {
                    if (!isActiveSession || call.request.queryParameters["t"] != sessionToken) {
                        call.respondText("""{"active":false}""", ContentType.Application.Json)
                        return@post
                    }
                    val raw = call.receiveText()
                    val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                    val type = (obj?.get("type") as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content.orEmpty()
                    val text = (obj?.get("text") as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim().orEmpty()

                    when (type) {
                        "ready" -> {
                            _state.update {
                                it.copy(
                                    isListening = true,
                                    statusText = "Đang nghe liên tục (Tiếng Việt) — hãy đọc tên món & số lượng...",
                                    rmsLevel = 0.35f,
                                    errorMessage = null
                                )
                            }
                        }

                        "partial" -> {
                            _state.update {
                                it.copy(
                                    partialTranscript = text,
                                    rmsLevel = if (text.isNotEmpty()) 0.75f else 0.25f
                                )
                            }
                        }

                        "final" -> {
                            _state.update {
                                it.copy(
                                    partialTranscript = "",
                                    rmsLevel = 0.25f
                                )
                            }
                            if (text.isNotEmpty()) {
                                deliverOnMainDedup(text)
                            }
                        }

                        "error" -> {
                            if (text.contains("not-allowed", ignoreCase = true)) {
                                _state.update {
                                    it.copy(
                                        errorMessage = "Hãy bấm 'Allow / Cho phép' 1 lần duy nhất trên hộp Micro nhỏ góc phải màn hình!"
                                    )
                                }
                            }
                        }

                        "closed" -> {
                            if (isActiveSession) {
                                stopContinuousListening()
                            }
                        }
                    }
                    call.respondText("""{"active":$isActiveSession}""", ContentType.Application.Json)
                }
            }
        }

        server.start(wait = false)
        bridgeServer = server
        boundPort = chosenPort
        return chosenPort
    }

    private fun deliverOnMainDedup(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val now = System.currentTimeMillis()
        if (clean.equals(lastDeliveredText, ignoreCase = true) && (now - lastDeliveredAtMs) < 800L) {
            return
        }
        lastDeliveredText = clean
        lastDeliveredAtMs = now
        val cb = utteranceCallback ?: return
        SwingUtilities.invokeLater {
            cb.invoke(clean)
        }
    }

    private fun resolveWorkAreaBounds(): Rectangle = runCatching {
        GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    }.getOrElse {
        val d = Toolkit.getDefaultToolkit().screenSize
        Rectangle(0, 0, d.width, d.height)
    }

    private fun launchCompactRightCornerWindow(url: String): Boolean {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        if (os.contains("win")) {
            val localAppData = System.getenv("LOCALAPPDATA").orEmpty()
            val progFiles = System.getenv("ProgramFiles").orEmpty()
            val progFilesX86 = System.getenv("ProgramFiles(x86)").orEmpty()
            val candidates = listOf(
                File(progFilesX86, "Microsoft\\Edge\\Application\\msedge.exe") to "edge",
                File(progFiles, "Microsoft\\Edge\\Application\\msedge.exe") to "edge",
                File(localAppData, "Microsoft\\Edge\\Application\\msedge.exe") to "edge",
                File(progFiles, "Google\\Chrome\\Application\\chrome.exe") to "chrome",
                File(progFilesX86, "Google\\Chrome\\Application\\chrome.exe") to "chrome",
                File(localAppData, "Google\\Chrome\\Application\\chrome.exe") to "chrome"
            )
            val found = candidates.firstOrNull { (file, _) -> file.exists() && file.isFile }
            if (found != null) {
                val (browserExe, browserTag) = found
                // Hồ sơ riêng biệt & lưu bền vững:
                // 1) Không bị gộp vào tiến trình Edge/Chrome chính đang mở to -> luôn tuân thủ kích thước nhỏ ở góc phải.
                // 2) Ghi nhớ vĩnh viễn quyền Micro cho http://127.0.0.1:53868 sau đúng 1 lần bấm Allow đầu tiên.
                val profileDir = File(DesktopRuntimeEnv.resolveAppDataDir(), "voice_mic_profile_$browserTag").apply {
                    mkdirs()
                }
                val workArea = resolveWorkAreaBounds()
                val posX = (workArea.x + workArea.width - INITIAL_WIN_W - RIGHT_MARGIN_PX).coerceAtLeast(workArea.x + 8)
                val posY = (workArea.y + workArea.height - INITIAL_WIN_H - BOTTOM_MARGIN_ABOVE_FAB_PX).coerceAtLeast(workArea.y + 8)

                val proc = runCatching {
                    ProcessBuilder(
                        browserExe.absolutePath,
                        "--user-data-dir=${profileDir.absolutePath}",
                        "--app=$url",
                        "--window-size=$INITIAL_WIN_W,$INITIAL_WIN_H",
                        "--window-position=$posX,$posY",
                        "--no-first-run",
                        "--no-default-browser-check",
                        "--disable-extensions",
                        "--disable-sync",
                        "--disable-features=Translate,EdgeSidebar,msEdgeSidebarV2,msHubApps"
                    ).start()
                }.getOrNull()

                if (proc != null) {
                    micBrowserProcess = proc
                    return true
                }
            }
        }

        return runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI(url))
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    private fun buildMicMiniAppHtml(token: String): String = """
<!DOCTYPE html>
<html lang="vi">
<head>
<meta charset="UTF-8">
<title>🎙️ Bán Lẹ — Micro</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; font-family: "Segoe UI", system-ui, sans-serif; user-select: none; }
  body { background: #0f172a; color: #f8fafc; padding: 8px 10px; display: flex; flex-direction: column; gap: 6px; height: 100vh; overflow: hidden; }
  .row { display: flex; align-items: center; gap: 7px; }
  .dot { width: 10px; height: 10px; border-radius: 50%; background: #ef4444; box-shadow: 0 0 0 0 rgba(239,68,68,0.75); animation: pulse 1.25s infinite; flex-shrink: 0; }
  @keyframes pulse { 0% { box-shadow: 0 0 0 0 rgba(239,68,68,0.75); } 70% { box-shadow: 0 0 0 7px rgba(239,68,68,0); } 100% { box-shadow: 0 0 0 0 rgba(239,68,68,0); } }
  .title { font-size: 12px; font-weight: 800; color: #34d399; flex: 1; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .btn { background: #ef4444; color: #fff; border: none; border-radius: 6px; padding: 3px 9px; font-size: 11px; font-weight: 700; cursor: pointer; flex-shrink: 0; }
  .btn:hover { background: #dc2626; }
  .live { background: #1e293b; border: 1px solid #334155; border-radius: 8px; padding: 6px 9px; flex: 1; font-size: 12px; line-height: 1.35; color: #e2e8f0; display: flex; align-items: center; overflow: hidden; }
</style>
</head>
<body>
  <div class="row">
    <div class="dot" id="dot"></div>
    <div class="title" id="st">Đang nghe Tiếng Việt...</div>
    <button class="btn" onclick="stopAndClose()">Dừng</button>
  </div>
  <div class="live" id="txt">Đọc món liên tiếp: "2 cà phê sữa, 1 trà đào"...</div>
<script>
  const token = "$token";
  let keepGoing = true;
  let compacted = false;
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  const txtEl = document.getElementById('txt');
  const stEl = document.getElementById('st');

  function dockBottomRight(w, h) {
    try {
      const avL = (typeof screen.availLeft === 'number') ? screen.availLeft : 0;
      const avT = (typeof screen.availTop === 'number') ? screen.availTop : 0;
      const avW = screen.availWidth || screen.width || 1366;
      const avH = screen.availHeight || screen.height || 768;
      window.resizeTo(w, h);
      const x = Math.max(avL + 8, avL + avW - w - $RIGHT_MARGIN_PX);
      const y = Math.max(avT + 8, avT + avH - h - $BOTTOM_MARGIN_ABOVE_FAB_PX);
      window.moveTo(x, y);
    } catch (e) {}
  }

  // Neo gọn vào góc dưới bên phải ngay khi mở để không che màn hình bán hàng
  dockBottomRight($INITIAL_WIN_W, $INITIAL_WIN_H);

  async function postEv(type, text) {
    try {
      const r = await fetch('/event?t=' + token, {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({ type: type, text: text || '' })
      });
      const d = await r.json();
      if (!d.active) { keepGoing = false; try { rec && rec.stop(); } catch(e){} window.close(); }
    } catch (e) {}
  }

  let rec = null;
  if (!SR) {
    stEl.textContent = "Trình duyệt thiếu Web Speech";
    txtEl.textContent = "Cần Microsoft Edge hoặc Google Chrome.";
  } else {
    rec = new SR();
    rec.lang = 'vi-VN';
    rec.continuous = true;
    rec.interimResults = true;
    rec.maxAlternatives = 1;

    rec.onstart = () => {
      stEl.textContent = "Đang nghe Tiếng Việt...";
      if (!compacted) {
        compacted = true;
        // Khi đã có quyền Micro, thu gọn tối đa thành hộp nhỏ ở góc phải
        dockBottomRight($ACTIVE_WIN_W, $ACTIVE_WIN_H);
      }
      postEv('ready', '');
    };
    rec.onresult = (ev) => {
      let interim = '';
      for (let i = ev.resultIndex; i < ev.results.length; i++) {
        const seg = ev.results[i][0].transcript;
        if (ev.results[i].isFinal) {
          txtEl.textContent = "✅ " + seg.trim();
          postEv('final', seg.trim());
        } else {
          interim += seg;
        }
      }
      if (interim.trim().length > 0) {
        txtEl.textContent = "🎙️ " + interim.trim();
        postEv('partial', interim.trim());
      }
    };
    rec.onerror = (ev) => {
      if (ev.error === 'not-allowed' || ev.error === 'service-not-allowed') {
        stEl.textContent = "Bấm Allow 1 lần để nhớ Micro";
        dockBottomRight($INITIAL_WIN_W, $INITIAL_WIN_H);
        postEv('error', ev.error);
      }
    };
    rec.onend = () => {
      if (keepGoing) {
        setTimeout(() => { try { rec.start(); } catch(e){} }, 180);
      }
    };
    try { rec.start(); } catch(e) {}
  }

  setInterval(async () => {
    try {
      const r = await fetch('/ping?t=' + token);
      const d = await r.json();
      if (!d.active) { keepGoing = false; try { rec && rec.stop(); } catch(e){} window.close(); }
    } catch (e) {
      keepGoing = false; try { rec && rec.stop(); } catch(e2){} window.close();
    }
  }, 950);

  function stopAndClose() {
    keepGoing = false;
    fetch('/event?t=' + token, {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({ type: 'closed', text: '' })
    }).finally(() => { try { rec && rec.stop(); } catch(e){} window.close(); });
  }

  window.addEventListener('beforeunload', () => {
    if (keepGoing) {
      navigator.sendBeacon('/event?t=' + token, JSON.stringify({ type: 'closed', text: '' }));
    }
  });
</script>
</body>
</html>
    """.trimIndent()
}
