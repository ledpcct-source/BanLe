package com.kitsoft.quanlysan.voice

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.awt.Desktop
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.util.UUID
import javax.swing.SwingUtilities

/**
 * Bộ thu âm & nhận diện Tiếng Việt (vi-VN) liên tục trên Máy tính (Windows / macOS / Linux):
 *  - Windows mặc định không cài sẵn gói SAPI Tiếng Việt (`vi-VN`), nên KitPOS dựng kênh Loopback nội bộ `127.0.0.1`
 *    kết hợp cửa sổ tiện ích siêu gọn `--app` của Microsoft Edge / Google Chrome (có sẵn trên máy) chạy
 *    `SpeechRecognition (lang='vi-VN', continuous=true, interimResults=true)` độ chính xác cao, hoàn toàn miễn phí.
 *  - Truyền trực tiếp từng từ đang nói (`partial`) và câu hoàn chỉnh (`final`) vào Hóa đơn Chỉ bán hàng theo thời gian thực,
 *    đồng thời tự đóng cửa sổ Micro ngay khi bấm Dừng trên phần mềm POS.
 */
actual object VoiceOrderPlatform {

    actual val isSupported: Boolean = true

    private val _state = MutableStateFlow(VoiceEngineState())
    actual val stateFlow: StateFlow<VoiceEngineState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Volatile
    private var isActiveSession: Boolean = false

    @Volatile
    private var sessionToken: String = ""

    @Volatile
    private var bridgeServer: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    @Volatile
    private var utteranceCallback: ((String) -> Unit)? = null

    private var lastDeliveredText: String = ""
    private var lastDeliveredAtMs: Long = 0L

    actual fun startContinuousListening(onUtterance: (String) -> Unit) {
        if (isActiveSession && bridgeServer != null) {
            utteranceCallback = onUtterance
            return
        }

        utteranceCallback = onUtterance
        isActiveSession = true
        val token = UUID.randomUUID().toString()
        sessionToken = token

        _state.value = VoiceEngineState(
            isListening = true,
            statusText = "Đang mở Micro Tiếng Việt liên tục...",
            partialTranscript = "",
            rmsLevel = 0.2f,
            errorMessage = null
        )

        scope.launch {
            try {
                stopServerOnly()
                val freePort = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { it.localPort }

                val server = embeddedServer(CIO, port = freePort, host = "127.0.0.1") {
                    routing {
                        get("/mic") {
                            if (call.request.queryParameters["t"] != sessionToken) {
                                call.respondText("Forbidden", status = HttpStatusCode.Forbidden)
                                return@get
                            }
                            call.respondText(buildMicMiniAppHtml(token), ContentType.Text.Html)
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
                                                errorMessage = "Trình duyệt chưa được cấp quyền Micro. Hãy bấm 'Cho phép / Allow' trên cửa sổ Micro nhỏ!"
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

                val micUrl = "http://127.0.0.1:$freePort/mic?t=$token"
                val launched = launchCompactAppWindow(micUrl)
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
        _state.value = VoiceEngineState(
            isListening = false,
            statusText = "",
            partialTranscript = "",
            rmsLevel = 0f,
            errorMessage = null
        )
        scope.launch {
            // Đợi 1.3s để cửa sổ tiện ích nhận tín hiệu active=false và tự đóng gọn gàng trước khi hạ cổng loopback
            runCatching { kotlinx.coroutines.delay(1_350L) }
            if (!isActiveSession) {
                stopServerOnly()
            }
        }
    }

    private fun stopServerOnly() {
        val srv = bridgeServer
        bridgeServer = null
        if (srv != null) {
            runCatching { srv.stop(150, 400) }
        }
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

    private fun launchCompactAppWindow(url: String): Boolean {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        if (os.contains("win")) {
            val localAppData = System.getenv("LOCALAPPDATA").orEmpty()
            val progFiles = System.getenv("ProgramFiles").orEmpty()
            val progFilesX86 = System.getenv("ProgramFiles(x86)").orEmpty()
            val candidates = listOf(
                File(progFilesX86, "Microsoft\\Edge\\Application\\msedge.exe"),
                File(progFiles, "Microsoft\\Edge\\Application\\msedge.exe"),
                File(localAppData, "Microsoft\\Edge\\Application\\msedge.exe"),
                File(progFiles, "Google\\Chrome\\Application\\chrome.exe"),
                File(progFilesX86, "Google\\Chrome\\Application\\chrome.exe"),
                File(localAppData, "Google\\Chrome\\Application\\chrome.exe")
            )
            val browser = candidates.firstOrNull { it.exists() && it.isFile }
            if (browser != null) {
                val ok = runCatching {
                    ProcessBuilder(
                        browser.absolutePath,
                        "--app=$url",
                        "--window-size=410,210",
                        "--window-position=60,60"
                    ).start()
                    true
                }.getOrDefault(false)
                if (ok) return true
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
<title>🎙️ KitPOS Micro Liên Tục</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; font-family: "Segoe UI", system-ui, sans-serif; }
  body { background: #0f172a; color: #f8fafc; padding: 14px 16px; display: flex; flex-direction: column; gap: 10px; height: 100vh; overflow: hidden; }
  .row { display: flex; align-items: center; gap: 10px; }
  .dot { width: 14px; height: 14px; border-radius: 50%; background: #ef4444; box-shadow: 0 0 0 0 rgba(239,68,68,0.7); animation: pulse 1.3s infinite; flex-shrink: 0; }
  @keyframes pulse { 0% { box-shadow: 0 0 0 0 rgba(239,68,68,0.7); } 70% { box-shadow: 0 0 0 10px rgba(239,68,68,0); } 100% { box-shadow: 0 0 0 0 rgba(239,68,68,0); } }
  .title { font-size: 13.5px; font-weight: 800; color: #34d399; flex: 1; }
  .btn { background: #ef4444; color: #fff; border: none; border-radius: 8px; padding: 5px 11px; font-size: 12px; font-weight: 700; cursor: pointer; }
  .live { background: #1e293b; border: 1px solid #334155; border-radius: 10px; padding: 10px 12px; flex: 1; font-size: 13px; color: #e2e8f0; display: flex; align-items: center; overflow: hidden; }
  .hint { font-size: 11px; color: #94a3b8; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
</style>
</head>
<body>
  <div class="row">
    <div class="dot" id="dot"></div>
    <div class="title" id="st">Đang thu âm Tiếng Việt liên tục...</div>
    <button class="btn" onclick="stopAndClose()">Dừng</button>
  </div>
  <div class="live" id="txt">Hãy đọc liên tiếp: "năm gói mì 1 bịch xà bông 1 kg"...</div>
  <div class="hint">Giữ cửa sổ nhỏ này mở khi đang đọc đơn • Món tự động nhảy vào KitPOS</div>
<script>
  const token = "$token";
  let keepGoing = true;
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  const txtEl = document.getElementById('txt');
  const stEl = document.getElementById('st');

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
    stEl.textContent = "Trình duyệt không hỗ trợ Web Speech";
    txtEl.textContent = "Vui lòng dùng Microsoft Edge hoặc Google Chrome!";
  } else {
    rec = new SR();
    rec.lang = 'vi-VN';
    rec.continuous = true;
    rec.interimResults = true;
    rec.maxAlternatives = 1;

    rec.onstart = () => { postEv('ready', ''); };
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
        stEl.textContent = "Cần cho phép quyền Micro!";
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
  }, 1100);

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
