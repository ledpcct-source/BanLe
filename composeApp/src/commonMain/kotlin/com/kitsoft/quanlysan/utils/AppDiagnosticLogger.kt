package com.kitsoft.quanlysan.utils

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Hệ thống ghi nhận Nhật ký Khởi tạo, Kết nối & Lỗi tập trung cho Dev kiểm soát:
 *  1. Ghi tức thì (synchronous flush) ra tệp `.log` trên ổ đĩa ngay từ dòng đầu tiên khi khởi chạy
 *     (`kitpos-YYYY-MM-DD.log` và `kitpos-errors.log`), đảm bảo không mất dấu vết ngay cả khi tiến trình tắt đột ngột.
 *  2. Hàng đợi bất đồng bộ ghi vào bảng SQLite `system_logs` (kể cả các log khởi tạo phát sinh trước khi mở DB).
 *  3. Cung cấp `StateFlow` để màn hình Cài đặt xem trực tiếp log lỗi / log kết nối ngay trong phần mềm.
 */
object AppDiagnosticLogger {
    const val LEVEL_INFO = "INFO"
    const val LEVEL_WARN = "WARN"
    const val LEVEL_ERROR = "ERROR"
    const val LEVEL_FATAL = "FATAL"

    private const val MAX_MEMORY_LOGS = 250

    private val internalErrorHandler = CoroutineExceptionHandler { _, _ ->
        // Không để lỗi nội bộ của logger lan ngược ra ngoài
    }
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + internalErrorHandler)
    private val dbQueue = Channel<SystemLogEntry>(capacity = 512)

    private val memoryLock = Any()
    private val memoryBuffer = ArrayDeque<SystemLogEntry>(MAX_MEMORY_LOGS)

    private val _recentLogsFlow = MutableStateFlow<List<SystemLogEntry>>(emptyList())
    val recentLogsFlow: StateFlow<List<SystemLogEntry>> = _recentLogsFlow.asStateFlow()

    private val _lastCriticalErrorFlow = MutableStateFlow<SystemLogEntry?>(null)
    val lastCriticalErrorFlow: StateFlow<SystemLogEntry?> = _lastCriticalErrorFlow.asStateFlow()

    @kotlin.concurrent.Volatile
    private var dbSink: (suspend (SystemLogEntry) -> Unit)? = null

    @kotlin.concurrent.Volatile
    private var isPersistingToDb: Boolean = false

    init {
        persistScope.launch {
            for (entry in dbQueue) {
                // Đợi ngắn nếu DB sink chưa gắn xong ở vài mili-giây đầu khởi chạy
                var retries = 0
                while (dbSink == null && retries < 30) {
                    kotlinx.coroutines.delay(100)
                    retries++
                }
                val sink = dbSink ?: continue
                if (isPersistingToDb) continue
                try {
                    isPersistingToDb = true
                    sink(entry)
                } catch (_: Throwable) {
                    // Đã có bản lưu an toàn trong tệp .log trên đĩa
                } finally {
                    isPersistingToDb = false
                }
            }
        }
    }

    fun registerSqliteSink(sink: suspend (SystemLogEntry) -> Unit) {
        dbSink = sink
    }

    fun dismissCriticalErrorBanner() {
        _lastCriticalErrorFlow.value = null
    }

    private fun nowFormatted(): Triple<Long, String, String> {
        return try {
            val instant = Clock.System.now()
            val epoch = instant.toEpochMilliseconds()
            val dt = instant.toLocalDateTime(TimeZone.currentSystemDefault())
            val y = dt.year.toString().padStart(4, '0')
            val mo = dt.monthNumber.toString().padStart(2, '0')
            val d = dt.dayOfMonth.toString().padStart(2, '0')
            val h = dt.hour.toString().padStart(2, '0')
            val mi = dt.minute.toString().padStart(2, '0')
            val s = dt.second.toString().padStart(2, '0')
            val ms = (epoch % 1000L).toString().padStart(3, '0')
            Triple(epoch, "$y-$mo-$d", "$d/$mo/$y $h:$mi:$s.$ms")
        } catch (_: Throwable) {
            Triple(0L, "startup", "00/00/0000 00:00:00.000")
        }
    }

    fun record(
        level: String,
        source: String,
        message: String,
        throwable: Throwable? = null,
        persistToDb: Boolean = true,
        surfaceAlertIfFatal: Boolean = false
    ): SystemLogEntry {
        val (epoch, dateCompact, displayTime) = nowFormatted()
        val threadLabel = runCatching { LogFilePlatform.currentThreadLabel() }.getOrDefault("main")
        val stackDetail = buildString {
            if (throwable != null) {
                val root = rootCauseOf(throwable)
                if (root !== throwable) {
                    appendLine("RootCause: ${root::class.simpleName}: ${root.message}")
                }
                append(throwable.stackTraceToString().take(6000))
            }
        }.trim()

        val entry = SystemLogEntry(
            createdAt = epoch,
            ngayGio = displayTime,
            mucDo = level,
            nguon = source.ifBlank { "SYSTEM" },
            thongDiep = message,
            chiTiet = stackDetail,
            thietBi = threadLabel
        )

        // 1. Ghi đồng bộ ngay lập tức ra tệp log trên đĩa (an toàn tuyệt đối kể cả khi crash ngay sau đó)
        val lineText = buildString {
            append("[$displayTime] [$level] [${entry.nguon}] ($threadLabel) ${entry.thongDiep}")
            if (stackDetail.isNotBlank()) {
                append("\n")
                append(stackDetail)
            }
        }
        runCatching {
            val todayPath = LogFilePlatform.getTodayLogFilePath(dateCompact)
            LogFilePlatform.appendLogLine(todayPath, lineText)
            if (level == LEVEL_WARN || level == LEVEL_ERROR || level == LEVEL_FATAL) {
                LogFilePlatform.appendLogLine(LogFilePlatform.getErrorLogFilePath(), lineText)
            }
        }

        // 2. Lưu vào bộ nhớ đệm cho Dev xem trực tiếp trên UI
        kmpSynchronized(memoryLock) {
            if (memoryBuffer.size >= MAX_MEMORY_LOGS) {
                memoryBuffer.removeFirst()
            }
            memoryBuffer.addLast(entry)
            _recentLogsFlow.value = memoryBuffer.toList().asReversed()
        }

        if (surfaceAlertIfFatal) {
            _lastCriticalErrorFlow.value = entry
        }

        // 3. Đưa vào hàng đợi lưu SQLite `system_logs` (cho các sự kiện khởi tạo, kết nối và cảnh báo/lỗi)
        val shouldSaveDb = persistToDb && (
            level != LEVEL_INFO ||
                source.startsWith("STARTUP") ||
                source.startsWith("LAN") ||
                source.startsWith("CONNECT") ||
                source.startsWith("SQLITE")
            )
        if (shouldSaveDb && !isPersistingToDb) {
            dbQueue.trySend(entry)
        }

        return entry
    }

    fun startup(step: String, detail: String = "") {
        val msg = if (detail.isBlank()) step else "$step — $detail"
        record(LEVEL_INFO, "STARTUP", msg, persistToDb = true)
    }

    fun connection(action: String, detail: String = "", isError: Boolean = false, tr: Throwable? = null) {
        val msg = if (detail.isBlank()) action else "$action: $detail"
        record(
            level = if (isError) LEVEL_ERROR else LEVEL_INFO,
            source = "CONNECT",
            message = msg,
            throwable = tr,
            persistToDb = true
        )
    }

    fun info(tag: String, msg: String) {
        record(LEVEL_INFO, tag, msg, persistToDb = false)
    }

    fun warn(tag: String, msg: String, tr: Throwable? = null) {
        record(LEVEL_WARN, tag, msg, throwable = tr, persistToDb = true)
    }

    fun error(tag: String, msg: String, tr: Throwable? = null) {
        record(LEVEL_ERROR, tag, msg, throwable = tr, persistToDb = true)
    }

    fun fatal(source: String, msg: String, tr: Throwable?, showRecoverableBanner: Boolean = true) {
        record(
            level = LEVEL_FATAL,
            source = source,
            message = msg,
            throwable = tr,
            persistToDb = true,
            surfaceAlertIfFatal = showRecoverableBanner
        )
    }

    /** Tạo CoroutineExceptionHandler chuẩn cho mọi CoroutineScope để không bao giờ văng tự đóng app */
    fun coroutineExceptionHandler(scopeName: String): CoroutineExceptionHandler =
        CoroutineExceptionHandler { _, throwable ->
            fatal(
                source = "COROUTINE:$scopeName",
                msg = "Bắt được ngoại lệ bất đồng bộ trong $scopeName: ${rootCauseMessage(throwable)}",
                tr = throwable,
                showRecoverableBanner = false
            )
        }

    fun rootCauseOf(t: Throwable): Throwable {
        var cur: Throwable = t
        var depth = 0
        while (cur.cause != null && cur.cause !== cur && depth < 12) {
            cur = cur.cause!!
            depth++
        }
        return cur
    }

    fun rootCauseMessage(t: Throwable): String {
        val root = rootCauseOf(t)
        return root.message?.takeIf { it.isNotBlank() }
            ?: t.message?.takeIf { it.isNotBlank() }
            ?: root::class.simpleName
            ?: "Lỗi không xác định"
    }
}
