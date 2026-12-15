package com.kitsoft.quanlysan.utils

import androidx.compose.ui.window.WindowState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.Window
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.charset.StandardCharsets
import java.util.Properties
import java.util.UUID
import javax.swing.JOptionPane
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.UIManager
import kotlin.system.exitProcess

/**
 * Bộ bảo vệ chống mở nhiều cửa sổ ứng dụng trên cùng 1 máy tính (Single-Instance Guard):
 *  1. Khóa mức nhân hệ điều hành (OS Kernel `FileLock` trên `kitpos_single_instance.lock`) —
 *     an toàn tuyệt đối kể cả khi bấm đúp liên tiếp nhiều lần, tự động giải phóng ngay nếu tiến trình bị tắt đột ngột.
 *  2. Kênh giao tiếp nội bộ Loopback (`127.0.0.1` - không hỏi tường lửa) — khi người dùng bấm mở lần 2,
 *     tiến trình mới sẽ đánh thức cửa sổ đang mở sẵn (khôi phục nếu đang thu nhỏ dưới Taskbar, đưa lên trên cùng)
 *     rồi tự thoát ngay trước khi chạm vào SQLite hay cổng mạng LAN 8686.
 */
object SingleInstanceGuard {

    private const val LOCK_FILE_NAME = "kitpos_single_instance.lock"
    private const val IPC_INFO_FILE_NAME = "kitpos_single_instance.ipc"
    private const val CMD_FOCUS_PREFIX = "KITPOS_FOCUS:"
    private const val CMD_SHUTDOWN_STALE_PREFIX = "KITPOS_SHUTDOWN_STALE:"
    private const val RESP_ACK_FOCUSED = "ACK_FOCUSED"
    private const val RESP_ACK_SHUTDOWN = "ACK_SHUTDOWN"

    private val guardScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var autoDismissJob: Job? = null

    // Giữ tham chiếu mạnh suốt vòng đời JVM để GC không bao giờ thu hồi FileLock
    @Volatile
    private var lockRaf: RandomAccessFile? = null

    @Volatile
    private var lockChannel: FileChannel? = null

    @Volatile
    private var activeFileLock: FileLock? = null

    @Volatile
    private var ipcServerSocket: ServerSocket? = null

    @Volatile
    private var ipcInfoFileRef: File? = null

    @Volatile
    private var mainAwtWindow: Window? = null

    @Volatile
    private var mainComposeWindowState: WindowState? = null

    @Volatile
    private var pendingFocusOnAttach: Boolean = false

    @Volatile
    private var isReleased: Boolean = false

    private val sessionToken: String = UUID.randomUUID().toString()

    private val _duplicateLaunchNotice = MutableStateFlow<String?>(null)
    val duplicateLaunchNoticeFlow: StateFlow<String?> = _duplicateLaunchNotice.asStateFlow()

    fun dismissDuplicateNotice() {
        autoDismissJob?.cancel()
        _duplicateLaunchNotice.value = null
    }

    /**
     * Thư mục đặt khóa:
     *  - Mặc định khóa toàn máy tại `~/.quanlysan_pos` để đảm bảo toàn máy tính chỉ mở đúng 1 cửa sổ duy nhất
     *    (kể cả khi copy thư mục Portable ra nhiều ổ đĩa khác nhau).
     *  - Chỉ khi truyền cờ kiểm thử nội bộ `--allow-multi-instance` mới khóa riêng theo từng `dataDir`.
     */
    private fun resolveLockDirectory(): File {
        val dir = if (DesktopRuntimeEnv.allowMultiInstance) {
            DesktopRuntimeEnv.resolveAppDataDir()
        } else {
            val home = System.getProperty("user.home")
                ?.takeIf { it.isNotBlank() }
                ?: System.getProperty("java.io.tmpdir")
                ?: "."
            File(home, ".quanlysan_pos")
        }
        if (!dir.exists()) {
            runCatching { dir.mkdirs() }
        }
        return dir
    }

    /**
     * Gọi ngay dòng đầu tiên của `main()` trước khi mở SQLite / LAN Server / cửa sổ giao diện.
     * Nếu đã có 1 cửa sổ đang chạy trên máy: đánh thức cửa sổ đó lên tiền cảnh và kết thúc tiến trình mới ngay.
     */
    fun acquireOrFocusExistingAndExit() {
        val lockDir = resolveLockDirectory()
        val lockFile = File(lockDir, LOCK_FILE_NAME)
        val ipcFile = File(lockDir, IPC_INFO_FILE_NAME)

        var acquired = tryAcquireOsLock(lockFile)
        if (!acquired) {
            val ipcProps = readIpcProperties(ipcFile)
            val existingPid = ipcProps?.getProperty("pid").orEmpty()
            val existingStartedAt = ipcProps?.getProperty("startedAt")?.toLongOrNull() ?: 0L

            // Khi đang phát triển (chạy từ thư mục build/classes giải nén), nếu mã nguồn vừa được biên dịch mới hơn
            // tiến trình cũ đang chạy, tiến trình cũ đã bị ghi đè .class dẫn tới NoClassDefFoundError / treo cửa sổ.
            // Tự động đóng tiến trình cũ để mở bản build mới thay vì focus nhầm vào cửa sổ cũ bị hỏng.
            if (detectNewerUnpackedClassesSince(existingStartedAt)) {
                requestStaleInstanceShutdown(ipcFile, existingPid)
                repeat(18) {
                    if (tryAcquireOsLock(lockFile)) {
                        acquired = true
                        return@repeat
                    }
                    runCatching { Thread.sleep(120L) }
                }
            }

            if (!acquired) {
                val focusedExisting = notifyExistingInstanceToFocus(ipcFile)
                AppDiagnosticLogger.warn(
                    tag = "SINGLE_INSTANCE",
                    msg = "Đã chặn mở cửa sổ thứ 2 trên cùng máy tính (ExistingPID=${existingPid.ifBlank { "unknown" }}, Focused=$focusedExisting)"
                )
                if (!focusedExisting) {
                    showFallbackAlreadyRunningDialog(existingPid)
                }
                exitProcess(0)
            }
        }

        ipcInfoFileRef = ipcFile
        startLocalFocusServer(ipcFile)

        Runtime.getRuntime().addShutdownHook(
            Thread({ release() }, "KitPOS-SingleInstance-Shutdown")
        )
    }

    private fun tryAcquireOsLock(lockFile: File): Boolean {
        return try {
            val raf = RandomAccessFile(lockFile, "rw")
            val channel = raf.channel
            val lock = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            }
            if (lock == null) {
                runCatching { channel.close() }
                runCatching { raf.close() }
                false
            } else {
                lockRaf = raf
                lockChannel = channel
                activeFileLock = lock
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun currentPidString(): String =
        runCatching { ProcessHandle.current().pid().toString() }.getOrDefault("")

    private fun startLocalFocusServer(ipcFile: File) {
        runCatching {
            val loopback = InetAddress.getByName("127.0.0.1")
            val server = ServerSocket(0, 8, loopback)
            ipcServerSocket = server

            val props = Properties().apply {
                setProperty("port", server.localPort.toString())
                setProperty("token", sessionToken)
                setProperty("pid", currentPidString())
                setProperty("startedAt", System.currentTimeMillis().toString())
            }
            ipcFile.outputStream().use { fos ->
                OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                    props.store(writer, "KitPOS Single Instance Loopback Endpoint")
                }
            }

            val listenerThread = Thread({
                while (!isReleased && !server.isClosed) {
                    val client = try {
                        server.accept()
                    } catch (_: Throwable) {
                        if (isReleased || server.isClosed) break else continue
                    }
                    runCatching {
                        client.soTimeout = 1_500
                        client.use { sock ->
                            val line = BufferedReader(
                                InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8)
                            ).readLine().orEmpty().trim()

                            if (line.startsWith(CMD_SHUTDOWN_STALE_PREFIX)) {
                                OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8).apply {
                                    write("$RESP_ACK_SHUTDOWN\n")
                                    flush()
                                }
                                release()
                                Thread({
                                    runCatching { Thread.sleep(60L) }
                                    exitProcess(0)
                                }, "KitPOS-StaleShutdown").apply { isDaemon = true }.start()
                            } else if (line == "$CMD_FOCUS_PREFIX$sessionToken" || line.startsWith(CMD_FOCUS_PREFIX)) {
                                OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8).apply {
                                    write("$RESP_ACK_FOCUSED\n")
                                    flush()
                                }
                                bringMainWindowToFront(showBanner = true)
                            }
                        }
                    }
                }
            }, "KitPOS-SingleInstance-IPC").apply {
                isDaemon = true
            }
            listenerThread.start()
        }.onFailure { err ->
            AppDiagnosticLogger.warn("SINGLE_INSTANCE_IPC", "Không khởi tạo được cổng đánh thức cửa sổ nội bộ", err)
        }
    }

    private fun detectNewerUnpackedClassesSince(existingStartedAtMs: Long): Boolean {
        if (existingStartedAtMs <= 0L) return false
        return try {
            val codeUrl = SingleInstanceGuard::class.java.protectionDomain?.codeSource?.location ?: return false
            val codeFile = File(codeUrl.toURI())
            // Chỉ kích hoạt khi chạy dev từ thư mục build/classes (không áp dụng với file đóng gói .jar / .msi)
            if (!codeFile.isDirectory) return false
            fun newestClassMtime(dir: File, depth: Int): Long {
                if (depth > 7) return 0L
                var maxTs = dir.lastModified()
                val children = dir.listFiles() ?: return maxTs
                for (c in children) {
                    val ts = when {
                        c.isDirectory -> newestClassMtime(c, depth + 1)
                        c.name.endsWith(".class") -> c.lastModified()
                        else -> 0L
                    }
                    if (ts > maxTs) maxTs = ts
                }
                return maxTs
            }
            newestClassMtime(codeFile, 0) > existingStartedAtMs + 1_500L
        } catch (_: Throwable) {
            false
        }
    }

    private fun requestStaleInstanceShutdown(ipcFile: File, existingPid: String) {
        val props = readIpcProperties(ipcFile)
        val port = props?.getProperty("port")?.toIntOrNull() ?: 0
        val token = props?.getProperty("token").orEmpty()
        var gracefulAck = false
        if (port in 1..65535) {
            gracefulAck = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", port), 600)
                    socket.soTimeout = 700
                    val writer = OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)
                    writer.write("$CMD_SHUTDOWN_STALE_PREFIX$token\n")
                    writer.flush()
                    val reply = BufferedReader(
                        InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)
                    ).readLine().orEmpty().trim()
                    reply == RESP_ACK_SHUTDOWN
                }
            }.getOrDefault(false)
        }
        val pidLong = existingPid.trim().toLongOrNull()
        val myPid = runCatching { ProcessHandle.current().pid() }.getOrDefault(-1L)
        if (pidLong != null && pidLong > 0L && pidLong != myPid) {
            if (gracefulAck) {
                runCatching { Thread.sleep(250L) }
            }
            runCatching {
                ProcessHandle.of(pidLong).ifPresent { ph ->
                    val cmd = ph.info().command().orElse("")
                    val isLikelyAppJvm = cmd.isBlank() ||
                        cmd.contains("java", ignoreCase = true) ||
                        cmd.contains("kitpos", ignoreCase = true) ||
                        cmd.contains("quanly", ignoreCase = true)
                    if (ph.isAlive && isLikelyAppJvm) {
                        ph.destroyForcibly()
                    }
                }
            }
        }
    }

    private fun readIpcProperties(ipcFile: File): Properties? {
        if (!ipcFile.exists()) return null
        return runCatching {
            Properties().apply {
                ipcFile.inputStream().use { fis ->
                    InputStreamReader(fis, StandardCharsets.UTF_8).use { reader ->
                        load(reader)
                    }
                }
            }
        }.getOrNull()
    }

    /**
     * Gửi tín hiệu yêu cầu cửa sổ đang mở sẵn tự bật lên tiền cảnh.
     * Có thử lại ngắn (tối đa ~450ms) phòng trường hợp bấm đúp 2 lần cực nhanh khi tiến trình 1 vừa khóa file xong.
     */
    private fun notifyExistingInstanceToFocus(ipcFile: File): Boolean {
        repeat(4) { attempt ->
            val props = readIpcProperties(ipcFile)
            val port = props?.getProperty("port")?.toIntOrNull() ?: 0
            val token = props?.getProperty("token").orEmpty()
            if (port in 1..65535) {
                val acked = runCatching {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress("127.0.0.1", port), 700)
                        socket.soTimeout = 800
                        val writer = OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)
                        writer.write("$CMD_FOCUS_PREFIX$token\n")
                        writer.flush()
                        val reply = BufferedReader(
                            InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)
                        ).readLine().orEmpty().trim()
                        reply == RESP_ACK_FOCUSED
                    }
                }.getOrDefault(false)
                if (acked) return true
            }
            if (attempt < 3) {
                runCatching { Thread.sleep(130L) }
            }
        }
        return false
    }

    /**
     * Gắn cửa sổ chính của Compose Desktop để có thể khôi phục khi bị thu nhỏ (Minimize) hoặc bị che khuất.
     */
    fun attachMainWindow(window: Window, windowState: WindowState) {
        mainAwtWindow = window
        mainComposeWindowState = windowState
        if (pendingFocusOnAttach) {
            pendingFocusOnAttach = false
            bringMainWindowToFront(showBanner = true)
        }
    }

    fun bringMainWindowToFront(showBanner: Boolean = true) {
        val win = mainAwtWindow
        val state = mainComposeWindowState
        if (win == null) {
            pendingFocusOnAttach = true
            return
        }

        SwingUtilities.invokeLater {
            runCatching {
                state?.isMinimized = false
                if (win is Frame) {
                    val curState = win.extendedState
                    if ((curState and Frame.ICONIFIED) != 0) {
                        // Khôi phục từ trạng thái thu nhỏ nhưng vẫn giữ nguyên chế độ Phóng to (Maximized) nếu có
                        win.extendedState = curState and Frame.ICONIFIED.inv()
                    }
                }
                if (!win.isVisible) {
                    win.isVisible = true
                }

                if (Desktop.isDesktopSupported()) {
                    val desktop = Desktop.getDesktop()
                    if (desktop.isSupported(Desktop.Action.APP_REQUEST_FOREGROUND)) {
                        runCatching { desktop.requestForeground(true) }
                    }
                }

                // Trên Windows 10/11, bật tắt nhanh alwaysOnTop giúp đưa cửa sổ lên trên cùng thay vì chỉ nhấp nháy Taskbar
                val wasAlwaysOnTop = win.isAlwaysOnTop
                runCatching { win.isAlwaysOnTop = true }
                win.toFront()
                win.requestFocus()
                win.requestFocusInWindow()
                if (!wasAlwaysOnTop) {
                    Timer(140) {
                        runCatching { win.isAlwaysOnTop = false }
                        win.toFront()
                        win.requestFocusInWindow()
                    }.apply {
                        isRepeats = false
                        start()
                    }
                }
            }
        }

        if (showBanner) {
            _duplicateLaunchNotice.value =
                "Phần mềm đang chạy sẵn trên máy tính này — đã tự động chuyển về cửa sổ hiện tại (chống mở trùng nhiều cửa sổ)."
            autoDismissJob?.cancel()
            autoDismissJob = guardScope.launch {
                delay(4_500L)
                _duplicateLaunchNotice.value = null
            }
        }
    }

    private fun showFallbackAlreadyRunningDialog(existingPid: String) {
        if (GraphicsEnvironment.isHeadless()) return
        runCatching {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
        }
        runCatching {
            val pidSuffix = if (existingPid.isNotBlank()) " (PID: $existingPid)" else ""
            val pane = JOptionPane(
                "Phần mềm Quản Lý Quán • Sân • Shop POS đang được mở sẵn trên máy tính này$pidSuffix.\n\n" +
                    "Hệ thống chỉ cho phép mở 1 cửa sổ duy nhất trên mỗi máy để bảo vệ an toàn dữ liệu SQLite\n" +
                    "và tránh xung đột cổng Máy chủ nội bộ.\n\n" +
                    "Vui lòng kiểm tra cửa sổ đang mở dưới thanh tác vụ (Taskbar).",
                JOptionPane.INFORMATION_MESSAGE,
                JOptionPane.DEFAULT_OPTION
            )
            val dialog = pane.createDialog(null, "Phần mềm đang chạy")
            dialog.isAlwaysOnTop = true
            // Tự đóng sau 6 giây để không treo hộp thoại trên máy POS thu ngân
            val autoCloseTimer = Timer(6_000) {
                runCatching { dialog.dispose() }
            }.apply {
                isRepeats = false
                start()
            }
            dialog.isVisible = true
            autoCloseTimer.stop()
            dialog.dispose()
        }
    }

    @Synchronized
    fun release() {
        if (isReleased) return
        isReleased = true
        autoDismissJob?.cancel()
        runCatching { ipcServerSocket?.close() }
        ipcServerSocket = null
        runCatching { ipcInfoFileRef?.delete() }
        ipcInfoFileRef = null
        runCatching { activeFileLock?.release() }
        activeFileLock = null
        runCatching { lockChannel?.close() }
        lockChannel = null
        runCatching { lockRaf?.close() }
        lockRaf = null
    }
}
