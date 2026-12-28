package com.kitsoft.quanlysan.data.local

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.BusinessModel
import com.kitsoft.quanlysan.config.BusinessPresetLoader
import com.kitsoft.quanlysan.data.lan.PosChangeBus
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.security.PasswordHasher
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.KitLog
import com.kitsoft.quanlysan.utils.KitStorage
import com.kitsoft.quanlysan.utils.SystemLogEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlin.math.roundToLong

@Serializable
data class SqliteDbStats(
    val dbPath: String = "",
    val sizeBytes: Long = 0L,
    val sanCount: Int = 0,
    val menuCount: Int = 0,
    val activeSanCount: Int = 0,
    val bookingCount: Int = 0,
    val paidInvoiceCount: Int = 0,
    val paidRevenueToday: Long = 0L,
    val lastBackupTime: String = ""
)

@Serializable
data class PaidInvoiceRecord(
    val idHdon: Long,
    val idBan: Long,
    val tenBan: String,
    val ngayDat: String,
    val gioBatDau: String,
    val gioKetThuc: String,
    val tenKhach: String,
    val sdt: String,
    val tienGio: Long,
    val tienDichVu: Long,
    val tongTien: Long,
    val ghiChu: String,
    val tinhTrang: String,
    val createdAt: Long,
    val paidAt: Long,
    val daTamThu: Long = 0L,
    val hinhThucTt: String = "TIEN_MAT",
    val daChotTinhTien: Int = 0,
    val nguoiMo: String = "",
    val nguoiTinhTien: String = "",
    val nguoiThuTien: String = "",
    val taiKhoanThu: String = "",
    val giamGia: Long = 0L,
    val tenKhuyenMai: String = "",
    val idKmai: Long = 0L,
    val idMonGio: Long = 0L
)

@Serializable
data class SqliteFullBackupSnapshot(
    val version: Int = 6,
    val exportedAt: String = "",
    val exportedTimestamp: Long = 0L,
    val maQuan: String = "QUAN01",
    val shopName: String = "",
    val businessModel: String = "CAFE_QUAN_AN",
    val danhSachSan: List<D_FOOD_BAN> = emptyList(),
    val monDichVu: List<D_FOOD_MON> = emptyList(),
    val lichDatSan: List<D_FOOD_HDON> = emptyList(),
    val chiTietMonDangMo: Map<Long, List<D_FOOD_HDON_CTIET>> = emptyMap(),
    val lichSuHoaDon: List<PaidInvoiceRecord> = emptyList(),
    val vatTu: List<D_VATTU> = emptyList(),
    val thanhPhanMon: List<D_FOOD_THANHPHAN_MON> = emptyList(),
    val phieuKho: List<D_PHIEU_KHO> = emptyList(),
    val nhanVien: List<D_NHANVIEN> = emptyList(),
    val phieuThu: List<D_PHIEU_THU> = emptyList(),
    val banGiaoThu: List<D_BAN_GIAO_THU> = emptyList(),
    val nhaCungCap: List<D_NHA_CUNG_CAP> = emptyList(),
    val phieuChiNcc: List<D_PHIEU_CHI_NCC> = emptyList(),
    val chiPhiVanHanh: List<D_CHI_PHI_VAN_HANH> = emptyList(),
    val khuyenMai: List<D_KHUYEN_MAI> = emptyList(),
    val operatingModeCode: String = "",
    val operatingFlagsRaw: String = ""
)

/**
 * Dịch vụ Cơ sở dữ liệu SQLite Cục bộ (Offline-First) chạy trực tiếp trên thiết bị.
 * Đảm bảo truy xuất dữ liệu tốc độ cao (< 1ms), an toàn ACID (WAL mode), không cần Internet hay máy chủ.
 * Phù hợp cho Quán Cà phê, Quán ăn, Trà sữa, Bida và Sân thể thao.
 */
object LocalSqliteService {
    const val DB_FILE_NAME = "quanlysan_offline.db"
    private const val KEY_LAST_BACKUP_TIME = "SQLITE_LAST_BACKUP_TIME"
    private const val KEY_WALKIN_NAME = "CHI_BAN_HANG_WALKIN_NAME_V1"

    fun getWalkInDefaultName(): String =
        KitStorage.getString(KEY_WALKIN_NAME, "").trim().ifBlank { "Khách vãng lai" }

    fun saveWalkInDefaultName(name: String) {
        val clean = name.trim().ifBlank { "Khách vãng lai" }
        KitStorage.putString(KEY_WALKIN_NAME, clean)
    }

    private val driver = BundledSQLiteDriver()
    internal val dbMutex = Mutex()
    private suspend inline fun <T> withDbIo(crossinline block: () -> T): T =
        withContext(Dispatchers.Default) {
            if (!isInitialized) {
                runCatching { BusinessPresetLoader.preloadPreset(AppConfig.businessModel) }
            }
            dbMutex.withLock { block() }
        }
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + AppDiagnosticLogger.coroutineExceptionHandler("LocalSqliteInit"))
    private var connection: SQLiteConnection? = null
    private var isInitialized = false
    @kotlin.concurrent.Volatile
    private var sinkRegistered = false
    @kotlin.concurrent.Volatile
    private var cachedTodayPaidSummary: Triple<Long, Long, Int> = Triple(0L, 0L, 0)
    @kotlin.concurrent.Volatile
    private var cachedTodayPaidDate: String = ""

    fun registerDiagnosticSinkOnce() {
        if (sinkRegistered) return
        sinkRegistered = true
        AppDiagnosticLogger.registerSqliteSink { entry ->
            insertSystemLog(entry)
        }
    }

    fun warmUpOnStartupAsync() {
        registerDiagnosticSinkOnce()
        bgScope.launch {
            runCatching {
                BusinessPresetLoader.preloadPreset(AppConfig.businessModel)
                val stats = getDatabaseStats()
                AppDiagnosticLogger.startup(
                    step = "SQLite cục bộ sẵn sàng (WAL mode)",
                    detail = "Path=${stats.dbPath} | Size=${(stats.sizeBytes / 1024L).coerceAtLeast(1L)}KB | Bàn/Đơn=${stats.sanCount} | Món=${stats.menuCount} | HĐ đã thu=${stats.paidInvoiceCount}"
                )
            }.onFailure { err ->
                AppDiagnosticLogger.fatal("SQLITE_STARTUP", "Lỗi khởi tạo cơ sở dữ liệu SQLite cục bộ", err, showRecoverableBanner = true)
            }
        }
    }

    fun currentTimeHHmm(): String {
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val h = now.hour.toString().padStart(2, '0')
        val m = now.minute.toString().padStart(2, '0')
        return "$h:$m"
    }

    fun currentDateDdMmYyyy(): String {
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val d = now.dayOfMonth.toString().padStart(2, '0')
        val m = now.monthNumber.toString().padStart(2, '0')
        return "$d/$m/${now.year}"
    }

    fun currentTimestampCompact(): String {
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val mo = now.monthNumber.toString().padStart(2, '0')
        val d = now.dayOfMonth.toString().padStart(2, '0')
        val h = now.hour.toString().padStart(2, '0')
        val mi = now.minute.toString().padStart(2, '0')
        val s = now.second.toString().padStart(2, '0')
        return "${now.year}${mo}${d}_${h}${mi}${s}"
    }

    fun currentDateTimeDisplay(): String {
        return "${currentTimeHHmm()} - ${currentDateDdMmYyyy()}"
    }

    fun recordBackupTimestamp(label: String = currentDateTimeDisplay()) {
        KitStorage.putString(KEY_LAST_BACKUP_TIME, label)
    }

    fun getLastBackupTime(): String = KitStorage.getString(KEY_LAST_BACKUP_TIME, "Chưa sao lưu")

    internal fun getOrOpenConnection(): SQLiteConnection {
        val existing = connection
        if (existing != null) return existing

        val dbPath = LocalDbPlatform.getDatabasePath(DB_FILE_NAME)
        val conn = driver.open(dbPath)
        runCatching { conn.execSQL("PRAGMA journal_mode = WAL;") }
        runCatching { conn.execSQL("PRAGMA synchronous = NORMAL;") }
        runCatching { conn.execSQL("PRAGMA busy_timeout = 5000;") }
        createSchemaIfNeeded(conn)
        connection = conn

        if (!isInitialized) {
            isInitialized = true
            seedInitialDataIfEmpty(conn, AppConfig.businessModel)
            if (!AppConfig.businessModel.isRetailShop) {
                runCatching { LocalKhoService.seedKhoIfNeeded(conn, force = false) }
                    .onFailure { KitLog.e("LocalSqliteService", "Lỗi khởi tạo kho mẫu", it) }
            }
            attachLicenseHooksInternal(conn)
        }
        refreshTodayPaidCacheInternal(conn)
        return conn
    }

    private fun readSysMetaGuardInternal(conn: SQLiteConnection, key: String): String? {
        return runCatching {
            conn.prepare("SELECT meta_val FROM _sys_meta_guard WHERE meta_key = ?").use { st ->
                st.bindText(1, key)
                if (st.step()) st.getText(0) else null
            }
        }.getOrNull()
    }

    private fun writeSysMetaGuardInternal(conn: SQLiteConnection, key: String, value: String) {
        runCatching {
            conn.prepare("INSERT OR REPLACE INTO _sys_meta_guard (meta_key, meta_val) VALUES (?, ?)").use { st ->
                st.bindText(1, key)
                st.bindText(2, value)
                st.step()
            }
        }
    }

    private fun queryMaxDbEvidenceEpochMsInternal(conn: SQLiteConnection): Long {
        return runCatching {
            conn.prepare(
                """
                SELECT COALESCE(MAX(ts), 0) FROM (
                    SELECT COALESCE(MAX(paid_at), 0) AS ts FROM hoa_don
                    UNION ALL
                    SELECT COALESCE(MAX(created_at), 0) AS ts FROM hoa_don
                    UNION ALL
                    SELECT COALESCE(MAX(created_at), 0) AS ts FROM phieu_thu
                    UNION ALL
                    SELECT COALESCE(MAX(huy_luc_ms), 0) AS ts FROM chi_tiet_mon
                )
                """.trimIndent()
            ).use { st ->
                if (st.step()) st.getLong(0) else 0L
            }
        }.getOrDefault(0L)
    }

    private fun attachLicenseHooksInternal(conn: SQLiteConnection) {
        runCatching {
            val maxEv = queryMaxDbEvidenceEpochMsInternal(conn)
            refreshTodayPaidCacheInternal(conn)
            com.kitsoft.quanlysan.license.LicenseManager.attachDatabaseHooks(
                readAnchor = { connection?.let { readSysMetaGuardInternal(it, "time_anchor_v1") } },
                writeAnchor = { v -> connection?.let { writeSysMetaGuardInternal(it, "time_anchor_v1", v) } },
                readToken = { connection?.let { readSysMetaGuardInternal(it, "license_token_v1") } },
                writeToken = { v -> connection?.let { writeSysMetaGuardInternal(it, "license_token_v1", v) } },
                initialMaxDbTimestampMs = maxEv,
                initialTodayPaidCount = cachedTodayPaidSummary.third
            )
        }
    }

    internal fun ensureColumn(conn: SQLiteConnection, table: String, column: String, definition: String) {
        var exists = false
        runCatching {
            conn.prepare("PRAGMA table_info($table)").use { st ->
                while (st.step()) {
                    if (st.getText(1).equals(column, ignoreCase = true)) {
                        exists = true
                        break
                    }
                }
            }
        }
        if (!exists) {
            runCatching { conn.execSQL("ALTER TABLE $table ADD COLUMN $column $definition;") }
        }
    }

    private fun createSchemaIfNeeded(conn: SQLiteConnection) {
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS _sys_meta_guard (
                meta_key TEXT PRIMARY KEY,
                meta_val TEXT NOT NULL DEFAULT ''
            );
            """.trimIndent()
        )
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS nhan_vien (
                id_nhanvien INTEGER PRIMARY KEY AUTOINCREMENT,
                ma_quan TEXT NOT NULL DEFAULT 'QUAN01',
                tai_khoan TEXT NOT NULL UNIQUE,
                mat_khau TEXT NOT NULL DEFAULT '123456',
                ten_nhanvien TEXT NOT NULL DEFAULT 'Quản lý',
                vai_tro TEXT NOT NULL DEFAULT 'ADMIN',
                last_login INTEGER NOT NULL DEFAULT 0,
                sdt TEXT NOT NULL DEFAULT '',
                quyen_han TEXT NOT NULL DEFAULT '',
                trang_thai INTEGER NOT NULL DEFAULT 1,
                luong_thang INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )
        ensureColumn(conn, "nhan_vien", "sdt", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "nhan_vien", "quyen_han", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "nhan_vien", "trang_thai", "INTEGER NOT NULL DEFAULT 1")
        ensureColumn(conn, "nhan_vien", "luong_thang", "INTEGER NOT NULL DEFAULT 0")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS danh_sach_san (
                id_ban INTEGER PRIMARY KEY,
                ten_ban TEXT NOT NULL,
                loai_san TEXT NOT NULL DEFAULT 'CAFE',
                don_gia_gio INTEGER NOT NULL DEFAULT 0,
                tinh_trang TEXT NOT NULL DEFAULT 'TRONG',
                id_hdon_hien_tai INTEGER NOT NULL DEFAULT 0,
                khach_dang_thue TEXT NOT NULL DEFAULT '',
                sdt_khach TEXT NOT NULL DEFAULT '',
                tg_bat_dau TEXT NOT NULL DEFAULT '',
                mo_luc_ms INTEGER NOT NULL DEFAULT 0,
                thoi_gian_da_choi TEXT NOT NULL DEFAULT '',
                so_luong_mon INTEGER NOT NULL DEFAULT 0,
                tong_tien_tam_tinh INTEGER NOT NULL DEFAULT 0,
                ten_kvuc TEXT NOT NULL DEFAULT '',
                id_mon_mdinh INTEGER NOT NULL DEFAULT 0,
                ten_mon_mdinh TEXT NOT NULL DEFAULT '',
                is_mangve INTEGER NOT NULL DEFAULT 0,
                stt INTEGER NOT NULL DEFAULT 0,
                kich_thuoc TEXT NOT NULL DEFAULT '',
                so_cho INTEGER NOT NULL DEFAULT 4,
                vi_tri TEXT NOT NULL DEFAULT '',
                ghi_chu TEXT NOT NULL DEFAULT '',
                da_tam_thu INTEGER NOT NULL DEFAULT 0,
                da_chot_tinh_tien INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )
        ensureColumn(conn, "danh_sach_san", "da_tam_thu", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "danh_sach_san", "da_chot_tinh_tien", "INTEGER NOT NULL DEFAULT 0")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS mon_dich_vu (
                id_food INTEGER PRIMARY KEY,
                ma_food TEXT NOT NULL DEFAULT '',
                ten_food TEXT NOT NULL,
                dvi_tinh TEXT NOT NULL DEFAULT 'Ly',
                don_gia INTEGER NOT NULL DEFAULT 0,
                loai TEXT NOT NULL DEFAULT 'Đồ uống',
                ghi_chu TEXT NOT NULL DEFAULT '',
                tag_nhom TEXT NOT NULL DEFAULT 'CAFE',
                khung_gio INTEGER NOT NULL DEFAULT 0,
                favourite INTEGER NOT NULL DEFAULT 0,
                gia_von INTEGER NOT NULL DEFAULT 0,
                sl_ton REAL NOT NULL DEFAULT 0,
                sl_toi_thieu REAL NOT NULL DEFAULT 0,
                ten_ncc TEXT NOT NULL DEFAULT '',
                quan_ly_ton INTEGER NOT NULL DEFAULT 1,
                gia_dong INTEGER NOT NULL DEFAULT 0,
                hinh_anh TEXT NOT NULL DEFAULT ''
            );
            """.trimIndent()
        )
        ensureColumn(conn, "mon_dich_vu", "sl_ton", "REAL NOT NULL DEFAULT 0")
        ensureColumn(conn, "mon_dich_vu", "sl_toi_thieu", "REAL NOT NULL DEFAULT 0")
        ensureColumn(conn, "mon_dich_vu", "ten_ncc", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "mon_dich_vu", "quan_ly_ton", "INTEGER NOT NULL DEFAULT 1")
        ensureColumn(conn, "mon_dich_vu", "ma_vach", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "mon_dich_vu", "bao_hanh_thang", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "mon_dich_vu", "co_hsd", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "mon_dich_vu", "id_ncc", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "mon_dich_vu", "gia_dong", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "mon_dich_vu", "hinh_anh", "TEXT NOT NULL DEFAULT ''")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS mon_khung_gio (
                id_ca INTEGER PRIMARY KEY AUTOINCREMENT,
                id_food INTEGER NOT NULL,
                ten_ca TEXT NOT NULL DEFAULT '',
                gio_bat_dau TEXT NOT NULL DEFAULT '06:00',
                gio_ket_thuc TEXT NOT NULL DEFAULT '17:00',
                don_gia_gio INTEGER NOT NULL DEFAULT 0,
                thu_ap_dung TEXT NOT NULL DEFAULT 'ALL'
            );
            """.trimIndent()
        )
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_mon_khung_gio_food ON mon_khung_gio(id_food);")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS hoa_don (
                id_hdon INTEGER PRIMARY KEY,
                id_ban INTEGER NOT NULL DEFAULT 0,
                ten_ban TEXT NOT NULL DEFAULT '',
                ngay_dat TEXT NOT NULL DEFAULT '',
                gio_bat_dau TEXT NOT NULL DEFAULT '',
                gio_ket_thuc TEXT NOT NULL DEFAULT '',
                ten_khach TEXT NOT NULL DEFAULT '',
                sdt TEXT NOT NULL DEFAULT '',
                tien_gio INTEGER NOT NULL DEFAULT 0,
                tien_dich_vu INTEGER NOT NULL DEFAULT 0,
                tong_tien INTEGER NOT NULL DEFAULT 0,
                ghi_chu TEXT NOT NULL DEFAULT '',
                tinh_trang TEXT NOT NULL DEFAULT 'DANG_PHUC_VU',
                created_at INTEGER NOT NULL DEFAULT 0,
                paid_at INTEGER NOT NULL DEFAULT 0,
                da_tam_thu INTEGER NOT NULL DEFAULT 0,
                hinh_thuc_tt TEXT NOT NULL DEFAULT 'TIEN_MAT',
                da_chot_tinh_tien INTEGER NOT NULL DEFAULT 0,
                nguoi_mo TEXT NOT NULL DEFAULT '',
                nguoi_tinh_tien TEXT NOT NULL DEFAULT '',
                nguoi_thu_tien TEXT NOT NULL DEFAULT ''
            );
            """.trimIndent()
        )
        ensureColumn(conn, "hoa_don", "da_tam_thu", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "hoa_don", "hinh_thuc_tt", "TEXT NOT NULL DEFAULT 'TIEN_MAT'")
        ensureColumn(conn, "hoa_don", "da_chot_tinh_tien", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "hoa_don", "nguoi_mo", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "hoa_don", "nguoi_tinh_tien", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "hoa_don", "nguoi_thu_tien", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "hoa_don", "tai_khoan_thu", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "hoa_don", "giam_gia", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "hoa_don", "ten_khuyen_mai", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "hoa_don", "id_kmai", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "hoa_don", "id_mon_gio", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "hoa_don", "ma_thiet_bi", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "hoa_don", "ten_thiet_bi", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "hoa_don", "canh_bao_tb", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "hoa_don", "tien_khach_dua", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "hoa_don", "tien_thoi", "INTEGER NOT NULL DEFAULT 0")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS khuyen_mai (
                id_km INTEGER PRIMARY KEY,
                ma_km TEXT NOT NULL DEFAULT '',
                ten_km TEXT NOT NULL,
                loai_giam TEXT NOT NULL DEFAULT 'PHAN_TRAM',
                gia_tri REAL NOT NULL DEFAULT 0,
                pham_vi TEXT NOT NULL DEFAULT 'THEO_MON',
                ds_id_mon TEXT NOT NULL DEFAULT '',
                don_toi_thieu INTEGER NOT NULL DEFAULT 0,
                ngay_bat_dau TEXT NOT NULL DEFAULT '',
                ngay_ket_thuc TEXT NOT NULL DEFAULT '',
                khong_thoi_han INTEGER NOT NULL DEFAULT 1,
                thu_ap_dung TEXT NOT NULL DEFAULT 'ALL',
                phan_tram_mac_dinh REAL NOT NULL DEFAULT 10,
                so_luot_toi_da INTEGER NOT NULL DEFAULT 0,
                so_luot_da_dung INTEGER NOT NULL DEFAULT 0,
                cho_phep_cong_don INTEGER NOT NULL DEFAULT 0,
                trang_thai INTEGER NOT NULL DEFAULT 1,
                ghi_chu TEXT NOT NULL DEFAULT ''
            );
            """.trimIndent()
        )
        ensureColumn(conn, "khuyen_mai", "khong_thoi_han", "INTEGER NOT NULL DEFAULT 1")
        ensureColumn(conn, "khuyen_mai", "thu_ap_dung", "TEXT NOT NULL DEFAULT 'ALL'")
        ensureColumn(conn, "khuyen_mai", "phan_tram_mac_dinh", "REAL NOT NULL DEFAULT 10")
        ensureColumn(conn, "khuyen_mai", "so_luot_toi_da", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "khuyen_mai", "so_luot_da_dung", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "khuyen_mai", "cho_phep_cong_don", "INTEGER NOT NULL DEFAULT 0")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS hoa_don_khuyen_mai (
                id_hdon INTEGER NOT NULL,
                id_km INTEGER NOT NULL,
                tang INTEGER NOT NULL DEFAULT 1,
                ten_km TEXT NOT NULL DEFAULT '',
                so_tien_giam INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (id_hdon, id_km)
            );
            """.trimIndent()
        )
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_hdon_km_km ON hoa_don_khuyen_mai(id_km);")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS khuyen_mai_ctiet (
                id_km_ctiet INTEGER PRIMARY KEY AUTOINCREMENT,
                id_km INTEGER NOT NULL,
                id_food INTEGER NOT NULL,
                phan_tram REAL NOT NULL DEFAULT 0,
                ghi_chu TEXT NOT NULL DEFAULT '',
                UNIQUE(id_km, id_food)
            );
            """.trimIndent()
        )
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_km_ctiet_km ON khuyen_mai_ctiet(id_km);")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS chi_tiet_mon (
                id_hdct INTEGER PRIMARY KEY,
                id_hdon INTEGER NOT NULL,
                id_ban INTEGER NOT NULL DEFAULT 0,
                id_food INTEGER NOT NULL DEFAULT 0,
                ten_food TEXT NOT NULL DEFAULT '',
                dvi_tinh TEXT NOT NULL DEFAULT '',
                don_gia INTEGER NOT NULL DEFAULT 0,
                so_luong REAL NOT NULL DEFAULT 1.0,
                thanh_tien INTEGER NOT NULL DEFAULT 0,
                ghi_chu TEXT NOT NULL DEFAULT '',
                gia_von_luc_ban INTEGER NOT NULL DEFAULT 0,
                is_kmai INTEGER NOT NULL DEFAULT 0,
                id_kmai INTEGER NOT NULL DEFAULT 0,
                ptram_kmai REAL NOT NULL DEFAULT 0,
                id_nvien_huy INTEGER NOT NULL DEFAULT 0,
                ten_nvien_huy TEXT NOT NULL DEFAULT '',
                tg_huy TEXT NOT NULL DEFAULT '',
                huy_luc_ms INTEGER NOT NULL DEFAULT 0,
                ly_do_huy TEXT NOT NULL DEFAULT ''
            );
            """.trimIndent()
        )
        ensureColumn(conn, "chi_tiet_mon", "gia_von_luc_ban", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "chi_tiet_mon", "bao_hanh_thang", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "chi_tiet_mon", "is_kmai", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "chi_tiet_mon", "id_kmai", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "chi_tiet_mon", "ptram_kmai", "REAL NOT NULL DEFAULT 0")
        ensureColumn(conn, "chi_tiet_mon", "id_nvien_huy", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "chi_tiet_mon", "ten_nvien_huy", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "chi_tiet_mon", "tg_huy", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "chi_tiet_mon", "huy_luc_ms", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "chi_tiet_mon", "ly_do_huy", "TEXT NOT NULL DEFAULT ''")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS phieu_thu (
                id_phieu_thu INTEGER PRIMARY KEY AUTOINCREMENT,
                id_hdon INTEGER NOT NULL DEFAULT 0,
                id_ban INTEGER NOT NULL DEFAULT 0,
                ten_ban TEXT NOT NULL DEFAULT '',
                loai_thu TEXT NOT NULL DEFAULT 'THU_THANH_TOAN',
                so_tien INTEGER NOT NULL DEFAULT 0,
                hinh_thuc TEXT NOT NULL DEFAULT 'TIEN_MAT',
                id_nhanvien INTEGER NOT NULL DEFAULT 0,
                tai_khoan_nv TEXT NOT NULL DEFAULT '',
                ten_nhanvien TEXT NOT NULL DEFAULT '',
                ghi_chu TEXT NOT NULL DEFAULT '',
                ngay TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL DEFAULT 0,
                da_ban_giao INTEGER NOT NULL DEFAULT 0,
                id_ban_giao INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_pthu_hdon ON phieu_thu(id_hdon);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_pthu_nv ON phieu_thu(tai_khoan_nv, da_ban_giao);")
        ensureColumn(conn, "phieu_thu", "ma_thiet_bi", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "phieu_thu", "ten_thiet_bi", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "phieu_thu", "canh_bao_tb", "TEXT NOT NULL DEFAULT ''")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS chi_phi_van_hanh (
                id_chi_phi INTEGER PRIMARY KEY AUTOINCREMENT,
                loai_chi_phi TEXT NOT NULL DEFAULT 'CHI_PHI_KHAC',
                ten_khoan_chi TEXT NOT NULL DEFAULT '',
                so_tien INTEGER NOT NULL DEFAULT 0,
                chu_ky_phan_bo TEXT NOT NULL DEFAULT 'MOT_LAN',
                ky_thang_nam TEXT NOT NULL DEFAULT '',
                id_nvien_nhan INTEGER NOT NULL DEFAULT 0,
                ten_nvien_nhan TEXT NOT NULL DEFAULT '',
                hinh_thuc_chi TEXT NOT NULL DEFAULT 'TIEN_MAT',
                ngay_chi TEXT NOT NULL DEFAULT '',
                ghi_chu TEXT NOT NULL DEFAULT '',
                nguoi_tao TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL DEFAULT 0,
                so_ngay_phan_bo INTEGER NOT NULL DEFAULT 1,
                tu_ngay_epoch INTEGER NOT NULL DEFAULT 0,
                den_ngay_epoch INTEGER NOT NULL DEFAULT 0,
                nhan_khoang_tg TEXT NOT NULL DEFAULT ''
            );
            """.trimIndent()
        )
        ensureColumn(conn, "chi_phi_van_hanh", "so_ngay_phan_bo", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "chi_phi_van_hanh", "tu_ngay_epoch", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "chi_phi_van_hanh", "den_ngay_epoch", "INTEGER NOT NULL DEFAULT 0")
        ensureColumn(conn, "chi_phi_van_hanh", "nhan_khoang_tg", "TEXT NOT NULL DEFAULT ''")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_cpvh_created ON chi_phi_van_hanh(created_at);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_cpvh_ky ON chi_phi_van_hanh(ky_thang_nam);")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS phieu_ban_giao_thu (
                id_ban_giao INTEGER PRIMARY KEY AUTOINCREMENT,
                id_nhanvien INTEGER NOT NULL DEFAULT 0,
                tai_khoan_nv TEXT NOT NULL DEFAULT '',
                ten_nhanvien TEXT NOT NULL DEFAULT '',
                so_phieu INTEGER NOT NULL DEFAULT 0,
                tien_mat_he_thong INTEGER NOT NULL DEFAULT 0,
                tien_chuyen_khoan INTEGER NOT NULL DEFAULT 0,
                tien_thuc_nop INTEGER NOT NULL DEFAULT 0,
                chenh_lech INTEGER NOT NULL DEFAULT 0,
                nguoi_nhan_id INTEGER NOT NULL DEFAULT 0,
                nguoi_nhan_ten TEXT NOT NULL DEFAULT '',
                ghi_chu TEXT NOT NULL DEFAULT '',
                ngay TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )

        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_ctiet_hdon ON chi_tiet_mon(id_hdon);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_ctiet_ban ON chi_tiet_mon(id_ban);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_ctiet_huy ON chi_tiet_mon(id_nvien_huy, huy_luc_ms);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_hdon_status ON hoa_don(tinh_trang);")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS system_logs (
                id_log INTEGER PRIMARY KEY AUTOINCREMENT,
                created_at INTEGER NOT NULL DEFAULT 0,
                ngay_gio TEXT NOT NULL DEFAULT '',
                muc_do TEXT NOT NULL DEFAULT 'INFO',
                nguon TEXT NOT NULL DEFAULT 'SYSTEM',
                thong_diep TEXT NOT NULL DEFAULT '',
                chi_tiet TEXT NOT NULL DEFAULT '',
                thiet_bi TEXT NOT NULL DEFAULT ''
            );
            """.trimIndent()
        )
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_system_logs_time ON system_logs(created_at DESC);")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS hoa_don_lich_su_in (
                id_in INTEGER PRIMARY KEY AUTOINCREMENT,
                id_hdon INTEGER NOT NULL,
                stt_in INTEGER NOT NULL,
                lien_label TEXT NOT NULL DEFAULT '',
                loai_phieu TEXT NOT NULL DEFAULT 'TAM_TINH',
                hinh_thuc_in TEXT NOT NULL DEFAULT '',
                so_ban_may_in TEXT NOT NULL DEFAULT '',
                nguoi_in TEXT NOT NULL DEFAULT '',
                tai_khoan_in TEXT NOT NULL DEFAULT '',
                thoi_gian_in TEXT NOT NULL DEFAULT '',
                in_luc_ms INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_hdon_lich_su_in_hdon ON hoa_don_lich_su_in(id_hdon, stt_in);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_hdon_lich_su_in_time ON hoa_don_lich_su_in(in_luc_ms DESC);")
        ensureColumn(conn, "hoa_don_lich_su_in", "ma_thiet_bi", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "hoa_don_lich_su_in", "ten_thiet_bi", "TEXT NOT NULL DEFAULT ''")
        ensureColumn(conn, "hoa_don_lich_su_in", "canh_bao_tb", "TEXT NOT NULL DEFAULT ''")

        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS thiet_bi_nhan_vien (
                ma_thiet_bi TEXT PRIMARY KEY,
                ten_thiet_bi TEXT NOT NULL DEFAULT '',
                id_nhanvien_gan INTEGER NOT NULL DEFAULT 0,
                tai_khoan_gan TEXT NOT NULL DEFAULT '',
                ten_nvien_gan TEXT NOT NULL DEFAULT '',
                trang_thai TEXT NOT NULL DEFAULT 'CHO_DUYET',
                is_may_chu INTEGER NOT NULL DEFAULT 0,
                last_user TEXT NOT NULL DEFAULT '',
                last_ip TEXT NOT NULL DEFAULT '',
                last_seen_ms INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL DEFAULT 0,
                ghi_chu TEXT NOT NULL DEFAULT '',
                so_lan_lech INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_tb_nv_tk ON thiet_bi_nhan_vien(tai_khoan_gan, trang_thai);")
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS so_do_mat_bang_2d (
                zone_key TEXT PRIMARY KEY,
                layout_json TEXT NOT NULL DEFAULT '{}',
                updated_at INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )
        // Index tối ưu hiệu năng báo cáo, tìm mã vạch & quét tồn kho khi dữ liệu lớn
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_hoa_don_paid_at ON hoa_don(paid_at);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_hoa_don_created_at ON hoa_don(created_at);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_hoa_don_ngay_dat ON hoa_don(ngay_dat);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_hoa_don_tt_paid_at ON hoa_don(tinh_trang, paid_at);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_ctm_id_food ON chi_tiet_mon(id_food);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_phieu_thu_created_at ON phieu_thu(created_at);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_mon_ma_vach ON mon_dich_vu(ma_vach);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_mon_ma_food ON mon_dich_vu(ma_food);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_san_id_hdon ON danh_sach_san(id_hdon_hien_tai);")

        LocalKhoService.createKhoSchema(conn)
    }

    private fun countRows(conn: SQLiteConnection, table: String, whereClause: String = ""): Int {
        val sql = if (whereClause.isBlank()) {
            "SELECT COUNT(*) FROM $table"
        } else {
            "SELECT COUNT(*) FROM $table WHERE $whereClause"
        }
        conn.prepare(sql).use { stmt ->
            return if (stmt.step()) stmt.getLong(0).toInt() else 0
        }
    }

    private fun seedInitialDataIfEmpty(conn: SQLiteConnection, model: BusinessModel) {
        if (countRows(conn, "nhan_vien") == 0) {
            val now = Clock.System.now().toEpochMilliseconds()
            conn.prepare(
                "INSERT OR IGNORE INTO nhan_vien (ma_quan, tai_khoan, mat_khau, ten_nhanvien, vai_tro, last_login, sdt, quyen_han, trang_thai) VALUES (?, ?, ?, ?, ?, ?, '', 'ALL', 1)"
            ).use { stmt ->
                stmt.bindText(1, AppConfig.maQuan.ifBlank { "QUAN01" })
                stmt.bindText(2, "admin")
                stmt.bindText(3, PasswordHasher.hash("123456"))
                stmt.bindText(4, "Chủ cửa hàng (Admin)")
                stmt.bindText(5, "ADMIN")
                stmt.bindLong(6, now)
                stmt.step()
            }
        }

        val hasSan = countRows(conn, "danh_sach_san") > 0
        val hasMenu = countRows(conn, "mon_dich_vu") > 0
        if (!hasSan && !hasMenu) {
            if (com.kitsoft.quanlysan.config.OperatingMode.isSingleOrderMode) {
                ensureWalkInTableInternal(conn, getWalkInDefaultName())
                val presetMenus = BusinessPresetLoader.getCachedPreset(model)?.toMonList(model).orEmpty()
                if (presetMenus.isNotEmpty()) {
                    insertPresetMenusAndOpeningStockInternal(conn, model, presetMenus)
                } else {
                    val defaultMenus = listOf(
                        D_FOOD_MON(idFood = 201L, tenFood = "Cà phê đen đá", dviTinh = "Ly", donGia = 18000L, loai = "Cà phê truyền thống", favourite = 1, quanLyTon = 0),
                        D_FOOD_MON(idFood = 202L, tenFood = "Cà phê sữa đá", dviTinh = "Ly", donGia = 22000L, loai = "Cà phê truyền thống", favourite = 1, quanLyTon = 0),
                        D_FOOD_MON(idFood = 205L, tenFood = "Trà đào cam sả", dviTinh = "Ly", donGia = 32000L, loai = "Trà trái cây", favourite = 1, quanLyTon = 0),
                        D_FOOD_MON(idFood = 212L, tenFood = "Nước suối tinh khiết 500ml", dviTinh = "Chai", donGia = 10000L, loai = "Đồ uống đóng chai", favourite = 0, quanLyTon = 0)
                    )
                    defaultMenus.forEach { upsertMonInternal(conn, it) }
                }
            } else {
                insertPresetDataInternal(conn, model, clearExisting = false)
            }
        }
    }

    private fun insertPresetMenusAndOpeningStockInternal(
        conn: SQLiteConnection,
        model: BusinessModel,
        menus: List<D_FOOD_MON>
    ) {
        val ngay = currentDateTimeDisplay()
        val now = Clock.System.now().toEpochMilliseconds()
        val docCode = "DK-${model.name.take(8)}"
        menus.forEach { prod ->
            upsertMonInternal(conn, prod, prod.maFood)
            if (prod.coQuanLyTon && prod.slTon > 0.0) {
                LocalKhoService.insertPhieuInternal(
                    conn = conn,
                    idVtu = 0L,
                    tenVtu = prod.tenFood,
                    dvt = prod.dviTinh,
                    loai = LoaiPhieuKho.DAU_KY,
                    soLuong = prod.slTon,
                    donGia = prod.giaVon.toDouble(),
                    tonSau = prod.slTon,
                    soChungTu = docCode,
                    ghiChu = "Tồn đầu kỳ mẫu (${model.title})",
                    ngay = ngay,
                    createdAt = now,
                    idHdon = 0L,
                    idFood = prod.idFood,
                    giaBanMoi = prod.donGia
                )
            }
        }
    }

    private fun clearUnreferencedTablesAndMenusInternal(conn: SQLiteConnection) {
        LocalKhoService.clearKhoInternal(conn)
        // Giữ tuyệt đối các hóa đơn đã thanh toán & các món/bàn đã từng phát sinh sử dụng trong lịch sử
        conn.execSQL("DELETE FROM chi_tiet_mon WHERE id_hdon NOT IN (SELECT id_hdon FROM hoa_don WHERE tinh_trang = 'DA_THANH_TOAN');")
        conn.execSQL("DELETE FROM hoa_don WHERE tinh_trang != 'DA_THANH_TOAN';")
        conn.execSQL("DELETE FROM danh_sach_san WHERE id_ban NOT IN (SELECT DISTINCT id_ban FROM hoa_don WHERE id_ban > 0);")
        conn.execSQL(
            """
            DELETE FROM mon_khung_gio
            WHERE id_food NOT IN (SELECT DISTINCT id_food FROM chi_tiet_mon WHERE id_food > 0)
              AND id_food NOT IN (SELECT DISTINCT COALESCE(id_mon_gio, 0) FROM hoa_don WHERE COALESCE(id_mon_gio, 0) > 0)
              AND id_food NOT IN (SELECT DISTINCT COALESCE(id_mon_mdinh, 0) FROM danh_sach_san WHERE COALESCE(id_mon_mdinh, 0) > 0);
            """.trimIndent()
        )
        conn.execSQL(
            """
            DELETE FROM mon_dich_vu
            WHERE id_food NOT IN (SELECT DISTINCT id_food FROM chi_tiet_mon WHERE id_food > 0)
              AND id_food NOT IN (SELECT DISTINCT COALESCE(id_mon_gio, 0) FROM hoa_don WHERE COALESCE(id_mon_gio, 0) > 0)
              AND id_food NOT IN (SELECT DISTINCT COALESCE(id_mon_mdinh, 0) FROM danh_sach_san WHERE COALESCE(id_mon_mdinh, 0) > 0);
            """.trimIndent()
        )
    }

    private fun insertPresetDataInternal(
        conn: SQLiteConnection,
        model: BusinessModel,
        clearExisting: Boolean,
        customPreset: com.kitsoft.quanlysan.config.BusinessPresetJson? = null
    ) {
        if (clearExisting) {
            clearUnreferencedTablesAndMenusInternal(conn)
        }

        val jsonPreset = customPreset ?: BusinessPresetLoader.getCachedPreset(model)
        if (jsonPreset != null && (jsonPreset.danhSachBan.isNotEmpty() || jsonPreset.danhSachMon.isNotEmpty())) {
            val presetBans = jsonPreset.toBanList(model)
            val presetMons = jsonPreset.toMonList(model)
            // Nạp món trước để các bàn có idMonMacDinh (tính giờ theo ca) tham chiếu hợp lệ ngay lập tức
            insertPresetMenusAndOpeningStockInternal(conn, model, presetMons)
            presetBans.forEach { upsertSanInternal(conn, it) }
            if (com.kitsoft.quanlysan.config.OperatingMode.isSingleOrderMode || model.isRetailShop) {
                ensureWalkInTableInternal(conn, getWalkInDefaultName())
            }
            return
        }

        // Dự phòng an toàn nếu không đọc được tài nguyên JSON đóng gói
        ensureWalkInTableInternal(conn, getWalkInDefaultName())
        val fallbackMon = D_FOOD_MON(
            idFood = 201L,
            maFood = "SP201",
            tenFood = "Mặt hàng mẫu (${model.title})",
            dviTinh = if (model.isRetailShop) "Cái" else "Ly",
            donGia = 25000L,
            loai = "Hàng bán mẫu",
            tagNhom = if (model.isRetailShop) "SHOP" else "CAFE",
            favourite = 1,
            quanLyTon = if (model.isRetailShop) 1 else 0
        )
        upsertMonInternal(conn, fallbackMon, fallbackMon.maFood)
    }

    private fun upsertSanInternal(conn: SQLiteConnection, san: D_FOOD_BAN) {
        conn.prepare(
            """
            INSERT OR REPLACE INTO danh_sach_san (
                id_ban, ten_ban, loai_san, don_gia_gio, tinh_trang, id_hdon_hien_tai,
                khach_dang_thue, sdt_khach, tg_bat_dau, mo_luc_ms, thoi_gian_da_choi,
                so_luong_mon, tong_tien_tam_tinh, ten_kvuc, id_mon_mdinh, ten_mon_mdinh,
                is_mangve, stt, kich_thuoc, so_cho, vi_tri, ghi_chu, da_tam_thu, da_chot_tinh_tien
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { stmt ->
            stmt.bindLong(1, san.idBan)
            stmt.bindText(2, san.tenBan)
            stmt.bindText(3, san.loaiSanStr)
            stmt.bindLong(4, san.donGiaGio)
            stmt.bindText(5, san.tinhTrangStr)
            stmt.bindLong(6, san.idHdonHienTai)
            stmt.bindText(7, san.khachDangThue)
            stmt.bindText(8, san.sdtKhach)
            stmt.bindText(9, san.tgBatDau)
            val existingMoLucMs = if (san.tinhTrangStr == "DANG_THUE") {
                var savedMs = 0L
                conn.prepare("SELECT COALESCE(mo_luc_ms, 0) FROM danh_sach_san WHERE id_ban = ?").use { s ->
                    s.bindLong(1, san.idBan)
                    if (s.step()) savedMs = s.getLong(0)
                }
                if (savedMs > 0L) savedMs else Clock.System.now().toEpochMilliseconds()
            } else 0L
            stmt.bindLong(10, existingMoLucMs)
            stmt.bindText(11, san.thoiGianDaChoi)
            stmt.bindLong(12, san.soLuongMon.toLong())
            stmt.bindLong(13, san.tongTienTamTinh)
            stmt.bindText(14, san.tenKvuc)
            stmt.bindLong(15, san.idMonMdinh)
            stmt.bindText(16, san.monMacDinh)
            stmt.bindLong(17, san.isMangVe.toLong())
            stmt.bindLong(18, san.stt.toLong())
            stmt.bindText(19, san.kichThuoc)
            stmt.bindLong(20, san.soCho.toLong())
            stmt.bindText(21, san.viTri)
            stmt.bindText(22, san.ghiChu)
            stmt.bindLong(23, san.daTamThu)
            stmt.bindLong(24, san.daChotTinhTien.toLong())
            stmt.step()
        }
    }

    internal fun upsertMonInternal(conn: SQLiteConnection, mon: D_FOOD_MON, maFood: String = "") {
        val resolvedMa = maFood.ifBlank { mon.maFood.ifBlank { "M${mon.idFood}" } }
        conn.prepare(
            """
            INSERT OR REPLACE INTO mon_dich_vu (
                id_food, ma_food, ten_food, dvi_tinh, don_gia, loai,
                ghi_chu, tag_nhom, khung_gio, favourite, gia_von,
                sl_ton, sl_toi_thieu, ten_ncc, quan_ly_ton,
                ma_vach, bao_hanh_thang, co_hsd, id_ncc, gia_dong, hinh_anh
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { stmt ->
            stmt.bindLong(1, mon.idFood)
            stmt.bindText(2, resolvedMa)
            stmt.bindText(3, mon.tenFood)
            stmt.bindText(4, mon.dviTinh)
            stmt.bindLong(5, mon.donGia)
            stmt.bindText(6, mon.loai)
            stmt.bindText(7, mon.ghiChu)
            stmt.bindText(8, mon.tagNhom.ifBlank { if (AppConfig.isShopMode) "SHOP" else "CAFE" })
            stmt.bindLong(9, mon.khungGio.toLong())
            stmt.bindLong(10, mon.favourite.toLong())
            stmt.bindLong(11, mon.giaVon)
            stmt.bindDouble(12, mon.slTon)
            stmt.bindDouble(13, mon.slToiThieu)
            stmt.bindText(14, mon.tenNcc)
            stmt.bindLong(15, mon.quanLyTon.toLong())
            stmt.bindText(16, mon.maVach.trim())
            stmt.bindLong(17, mon.baoHanhThang.toLong())
            stmt.bindLong(18, mon.coHsd.toLong())
            stmt.bindLong(19, mon.idNcc)
            stmt.bindLong(20, mon.giaDong.toLong())
            stmt.bindText(21, mon.hinhAnh.trim())
            stmt.step()
        }
        if (mon.khungGio == 0) {
            replaceMonKhungGioInternal(conn, mon.idFood, emptyList())
        } else if (mon.danhSachCa.isNotEmpty()) {
            replaceMonKhungGioInternal(conn, mon.idFood, mon.danhSachCa)
        }
    }

    private fun replaceMonKhungGioInternal(
        conn: SQLiteConnection,
        idFood: Long,
        shifts: List<D_FOOD_MON_CA>
    ) {
        if (idFood <= 0L) return
        conn.prepare("DELETE FROM mon_khung_gio WHERE id_food = ?").use { st ->
            st.bindLong(1, idFood)
            st.step()
        }
        shifts.forEach { ca ->
            val bd = ca.gioBatDau.trim().ifBlank { "06:00" }
            val kt = ca.gioKetThuc.trim().ifBlank { "17:00" }
            val thu = ca.thuApDung.trim().ifBlank { "ALL" }
            conn.prepare(
                """
                INSERT INTO mon_khung_gio (id_food, ten_ca, gio_bat_dau, gio_ket_thuc, don_gia_gio, thu_ap_dung)
                VALUES (?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, idFood)
                st.bindText(2, ca.tenCa.trim())
                st.bindText(3, bd)
                st.bindText(4, kt)
                st.bindLong(5, ca.donGiaGio.coerceAtLeast(0L))
                st.bindText(6, thu)
                st.step()
            }
        }
    }

    private fun loadMonKhungGioByFoodInternal(conn: SQLiteConnection, idFood: Long): List<D_FOOD_MON_CA> {
        if (idFood <= 0L) return emptyList()
        val list = mutableListOf<D_FOOD_MON_CA>()
        conn.prepare(
            "SELECT id_ca, id_food, ten_ca, gio_bat_dau, gio_ket_thuc, don_gia_gio, thu_ap_dung FROM mon_khung_gio WHERE id_food = ? ORDER BY id_ca ASC"
        ).use { st ->
            st.bindLong(1, idFood)
            while (st.step()) {
                list.add(
                    D_FOOD_MON_CA(
                        idCa = st.getLong(0),
                        idFood = st.getLong(1),
                        tenCa = st.getText(2),
                        gioBatDau = st.getText(3),
                        gioKetThuc = st.getText(4),
                        donGiaGio = st.getLong(5),
                        thuApDung = st.getText(6)
                    )
                )
            }
        }
        return list
    }

    private fun loadAllMonKhungGioMapInternal(conn: SQLiteConnection): Map<Long, List<D_FOOD_MON_CA>> {
        val map = mutableMapOf<Long, MutableList<D_FOOD_MON_CA>>()
        conn.prepare(
            "SELECT id_ca, id_food, ten_ca, gio_bat_dau, gio_ket_thuc, don_gia_gio, thu_ap_dung FROM mon_khung_gio ORDER BY id_ca ASC"
        ).use { st ->
            while (st.step()) {
                val fid = st.getLong(1)
                map.getOrPut(fid) { mutableListOf() }.add(
                    D_FOOD_MON_CA(
                        idCa = st.getLong(0),
                        idFood = fid,
                        tenCa = st.getText(2),
                        gioBatDau = st.getText(3),
                        gioKetThuc = st.getText(4),
                        donGiaGio = st.getLong(5),
                        thuApDung = st.getText(6)
                    )
                )
            }
        }
        return map
    }

    suspend fun applyBusinessPreset(model: BusinessModel, resetExistingData: Boolean = true): Result<SqliteDbStats> {
        runCatching { BusinessPresetLoader.preloadPreset(model, forceReload = true) }
        return withDbIo {
            runCatching {
                val conn = getOrOpenConnection()
                insertPresetDataInternal(conn, model, clearExisting = resetExistingData)
                if (!model.isRetailShop) {
                    LocalKhoService.seedKhoIfNeeded(conn, force = resetExistingData)
                }
                runCatching { conn.execSQL("PRAGMA wal_checkpoint(PASSIVE);") }
                PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
                readStatsInternal(conn)
            }
        }
    }

    /**
     * Nạp gói Món/Giá mẫu & Bàn mẫu tải từ Firebase `/pos_business_catalog/{maMoHinh}` (hoặc khởi tạo cửa hàng trống để khách tự nhập).
     * Đảm bảo bảo toàn tuyệt đối hóa đơn đã thanh toán và các món đã từng phát sinh bán hàng.
     */
    suspend fun applyCloudOrCustomBusinessPreset(
        preset: com.kitsoft.quanlysan.config.BusinessPresetJson,
        loadSampleItems: Boolean,
        resetUnusedSampleBeforeLoad: Boolean = true
    ): Result<SqliteDbStats> {
        val engineModel = preset.resolveEngineBusinessModel()
        return withDbIo {
            runCatching {
                val conn = getOrOpenConnection()
                if (loadSampleItems) {
                    insertPresetDataInternal(
                        conn = conn,
                        model = engineModel,
                        clearExisting = resetUnusedSampleBeforeLoad,
                        customPreset = preset
                    )
                    if (!engineModel.isRetailShop) {
                        LocalKhoService.seedKhoIfNeeded(conn, force = resetUnusedSampleBeforeLoad)
                    }
                } else {
                    if (resetUnusedSampleBeforeLoad && countRows(conn, "hoa_don") == 0) {
                        clearUnreferencedTablesAndMenusInternal(conn)
                    }
                    ensureWalkInTableInternal(conn, getWalkInDefaultName())
                }
                runCatching { conn.execSQL("PRAGMA wal_checkpoint(PASSIVE);") }
                PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
                readStatsInternal(conn)
            }
        }
    }

    suspend fun checkpointDatabase() = withDbIo {
        runCatching {
            val conn = getOrOpenConnection()
            checkpointInternal(conn)
        }
    }

    internal fun checkpointInternal(conn: SQLiteConnection) {
        runCatching { conn.execSQL("PRAGMA wal_checkpoint(FULL);") }
    }

    suspend fun getDatabaseStats(): SqliteDbStats = withDbIo {
        val conn = getOrOpenConnection()
        readStatsInternal(conn)
    }

    private fun refreshTodayPaidCacheInternal(conn: SQLiteConnection) {
        runCatching {
            val today = currentDateDdMmYyyy()
            conn.prepare(
                """
                SELECT COALESCE(SUM(CASE WHEN tong_tien >= tien_gio THEN tien_gio ELSE tong_tien END), 0),
                       COALESCE(SUM(CASE WHEN tong_tien >= tien_gio THEN tong_tien - tien_gio ELSE 0 END), 0),
                       COUNT(*)
                FROM hoa_don
                WHERE tinh_trang = 'DA_THANH_TOAN' AND ngay_dat = ?
                """.trimIndent()
            ).use { stmt ->
                stmt.bindText(1, today)
                if (stmt.step()) {
                    cachedTodayPaidSummary = Triple(stmt.getLong(0), stmt.getLong(1), stmt.getLong(2).toInt())
                    cachedTodayPaidDate = today
                } else {
                    cachedTodayPaidSummary = Triple(0L, 0L, 0)
                    cachedTodayPaidDate = today
                }
            }
            val maxEv = queryMaxDbEvidenceEpochMsInternal(conn)
            com.kitsoft.quanlysan.license.LicenseManager.updateDatabaseRuntimeMetrics(
                latestDbTimestampMs = maxEv,
                todayPaidCount = cachedTodayPaidSummary.third
            )
        }
    }

    private fun readStatsInternal(conn: SQLiteConnection): SqliteDbStats {
        refreshTodayPaidCacheInternal(conn)
        val today = currentDateDdMmYyyy()
        var paidToday = 0L
        conn.prepare(
            "SELECT COALESCE(SUM(tong_tien), 0) FROM hoa_don WHERE tinh_trang = 'DA_THANH_TOAN' AND ngay_dat = ?"
        ).use { stmt ->
            stmt.bindText(1, today)
            if (stmt.step()) {
                paidToday = stmt.getLong(0)
            }
        }
        return SqliteDbStats(
            dbPath = LocalDbPlatform.getDatabasePath(DB_FILE_NAME),
            sizeBytes = LocalDbPlatform.getDatabaseSizeBytes(DB_FILE_NAME),
            sanCount = countRows(conn, "danh_sach_san"),
            menuCount = countRows(conn, "mon_dich_vu"),
            activeSanCount = countRows(conn, "danh_sach_san", "tinh_trang = 'DANG_THUE'"),
            bookingCount = countRows(conn, "hoa_don", "tinh_trang = 'DAT_TRUOC'"),
            paidInvoiceCount = countRows(conn, "hoa_don", "tinh_trang = 'DA_THANH_TOAN'"),
            paidRevenueToday = paidToday,
            lastBackupTime = getLastBackupTime()
        )
    }

    /**
     * Đọc nhanh doanh thu đã thu trong ngày từ bộ đệm RAM đã đồng bộ qua `dbMutex`
     * (TUYỆT ĐỐI KHÔNG truy cập trực tiếp `SQLiteConnection` không khóa trên luồng UI để tránh xung đột JNI với Ktor Server).
     */
    fun getTodayPaidSummaryBlocking(): Triple<Long, Long, Int> {
        val today = currentDateDdMmYyyy()
        return if (cachedTodayPaidDate == today) cachedTodayPaidSummary else Triple(0L, 0L, 0)
    }

    // ==================== NHẬT KÝ HỆ THỐNG & LỖI (DEV DIAGNOSTIC LOGS) ====================

    suspend fun insertSystemLog(entry: SystemLogEntry) = withDbIo {
        runCatching {
            val conn = getOrOpenConnection()
            conn.prepare(
                """
                INSERT INTO system_logs (created_at, ngay_gio, muc_do, nguon, thong_diep, chi_tiet, thiet_bi)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, if (entry.createdAt > 0L) entry.createdAt else Clock.System.now().toEpochMilliseconds())
                st.bindText(2, entry.ngayGio.ifBlank { currentDateTimeDisplay() })
                st.bindText(3, entry.mucDo.ifBlank { "INFO" })
                st.bindText(4, entry.nguon.ifBlank { "SYSTEM" })
                st.bindText(5, entry.thongDiep.take(2000))
                st.bindText(6, entry.chiTiet.take(6000))
                st.bindText(7, entry.thietBi.take(200))
                st.step()
            }
            // Giữ tối đa 1000 dòng mới nhất để DB luôn gọn nhẹ
            conn.execSQL(
                """
                DELETE FROM system_logs
                WHERE id_log NOT IN (
                    SELECT id_log FROM system_logs ORDER BY id_log DESC LIMIT 1000
                );
                """.trimIndent()
            )
        }
    }

    suspend fun getSystemLogs(limit: Int = 150, onlyErrors: Boolean = false): List<SystemLogEntry> = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val list = mutableListOf<SystemLogEntry>()
        val whereClause = if (onlyErrors) "WHERE muc_do IN ('WARN', 'ERROR', 'FATAL')" else ""
        conn.prepare(
            """
            SELECT id_log, created_at, ngay_gio, muc_do, nguon, thong_diep, chi_tiet, thiet_bi
            FROM system_logs
            $whereClause
            ORDER BY id_log DESC
            LIMIT ?
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, limit.coerceIn(10, 1000).toLong())
            while (st.step()) {
                list.add(
                    SystemLogEntry(
                        idLog = st.getLong(0),
                        createdAt = st.getLong(1),
                        ngayGio = st.getText(2),
                        mucDo = st.getText(3),
                        nguon = st.getText(4),
                        thongDiep = st.getText(5),
                        chiTiet = st.getText(6),
                        thietBi = st.getText(7)
                    )
                )
            }
        }
        list
    }

    suspend fun clearSystemLogs(): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        conn.execSQL("DELETE FROM system_logs;")
        true
    }

    /**
     * Đăng nhập cục bộ qua SQLite (hoặc xác thực từ Máy quầy).
     * Chỉ tự khởi tạo tài khoản ADMIN đầu tiên khi DB chưa có nhân viên nào;
     * sau đó kiểm tra nghiêm ngặt tài khoản, mật khẩu, trạng thái hoạt động và trả về đầy đủ quyền hạn.
     */
    suspend fun login(
        maQuan: String,
        taiKhoan: String,
        matKhau: String,
        maThietBi: String = "",
        tenThietBi: String = "",
        clientIp: String = "",
        isHostDevice: Boolean = true
    ): D_NHANVIEN = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val cleanQuan = maQuan.trim().uppercase().ifBlank { "QUAN01" }
        val cleanUser = taiKhoan.trim().ifBlank { "admin" }
        val now = Clock.System.now().toEpochMilliseconds()

        var foundPass: String? = null
        var foundId = 0L
        var foundName = "Chủ cửa hàng ($cleanUser)"
        var foundRole = "ADMIN"
        var foundPhone = ""
        var foundPerms = ""
        var foundActive = 1
        var foundLuong = 0L

        conn.prepare(
            "SELECT id_nhanvien, mat_khau, ten_nhanvien, vai_tro, sdt, quyen_han, trang_thai, COALESCE(luong_thang, 0) FROM nhan_vien WHERE LOWER(tai_khoan) = LOWER(?)"
        ).use { stmt ->
            stmt.bindText(1, cleanUser)
            if (stmt.step()) {
                foundId = stmt.getLong(0)
                foundPass = stmt.getText(1)
                foundName = stmt.getText(2)
                foundRole = stmt.getText(3)
                foundPhone = stmt.getText(4)
                foundPerms = stmt.getText(5)
                foundActive = stmt.getLong(6).toInt()
                foundLuong = stmt.getLong(7)
            }
        }

        if (foundPass == null) {
            if (countRows(conn, "nhan_vien") == 0) {
                conn.prepare(
                    "INSERT INTO nhan_vien (ma_quan, tai_khoan, mat_khau, ten_nhanvien, vai_tro, last_login, sdt, quyen_han, trang_thai) VALUES (?, ?, ?, ?, 'ADMIN', ?, '', 'ALL', 1)"
                ).use { stmt ->
                    stmt.bindText(1, cleanQuan)
                    stmt.bindText(2, cleanUser)
                    stmt.bindText(3, PasswordHasher.hash(matKhau))
                    stmt.bindText(4, foundName)
                    stmt.bindLong(5, now)
                    stmt.step()
                }
                conn.prepare("SELECT id_nhanvien FROM nhan_vien WHERE LOWER(tai_khoan) = LOWER(?)").use { s ->
                    s.bindText(1, cleanUser)
                    if (s.step()) foundId = s.getLong(0)
                }
                foundPerms = "ALL"
            } else {
                throw Exception("Tài khoản '$cleanUser' không tồn tại! Vui lòng liên hệ Quản lý để được cấp tài khoản.")
            }
        } else {
            if (foundActive == 0) {
                throw Exception("Tài khoản '$cleanUser' đang tạm khóa! Vui lòng liên hệ Quản lý.")
            }
            if (!PasswordHasher.verify(foundPass!!, matKhau)) {
                throw Exception("Mật khẩu không chính xác!")
            }
            if (!PasswordHasher.isHashed(foundPass!!)) {
                conn.prepare("UPDATE nhan_vien SET last_login = ?, ma_quan = ?, mat_khau = ? WHERE id_nhanvien = ?").use { stmt ->
                    stmt.bindLong(1, now)
                    stmt.bindText(2, cleanQuan)
                    stmt.bindText(3, PasswordHasher.hash(matKhau))
                    stmt.bindLong(4, foundId)
                    stmt.step()
                }
            } else {
                conn.prepare("UPDATE nhan_vien SET last_login = ?, ma_quan = ? WHERE id_nhanvien = ?").use { stmt ->
                    stmt.bindLong(1, now)
                    stmt.bindText(2, cleanQuan)
                    stmt.bindLong(3, foundId)
                    stmt.step()
                }
            }
        }

        val loggedUser = D_NHANVIEN(
            idNhanVien = foundId.coerceAtLeast(1L),
            tenDangNhap = cleanUser,
            tenNhanVien = foundName,
            loaiNhanVien = foundRole,
            maQuan = cleanQuan,
            phone = foundPhone,
            quyenHan = foundPerms,
            trangThai = foundActive,
            lastLogin = now,
            luongThang = foundLuong
        )
        evaluateAndRecordDeviceInternal(
            conn = conn,
            rawDeviceCode = maThietBi,
            rawDeviceName = tenThietBi,
            actorUsername = loggedUser.tenDangNhap,
            actorName = loggedUser.tenNhanVien,
            actorRole = loggedUser.loaiNhanVien,
            clientIp = clientIp,
            isHostDevice = isHostDevice,
            countMismatchEvent = true,
            enforceStrictBlock = !isHostDevice
        )
        loggedUser
    }

    /**
     * Khởi tạo phiên Chủ cửa hàng cục bộ (SQLite) cho chế độ đăng nhập bằng Email / Số điện thoại hoặc Dùng ngay Offline.
     * Lưu ý: `tenDangNhap` trả về PHẢI khớp cột `tai_khoan` trong bảng `nhan_vien` để mọi kiểm tra quyền (`requirePermissionInternal`),
     * Thu tiền (`traSan`), Sổ thu nhân viên và đồng bộ LAN luôn nhận diện đúng tài khoản.
     */
    suspend fun loginOrProvisionOwnerSession(
        accountIdentifier: String,
        displayName: String = ""
    ): D_NHANVIEN = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val now = Clock.System.now().toEpochMilliseconds()
        val cleanAccount = accountIdentifier.trim().ifBlank { "admin" }
        val cleanDisplay = displayName.trim().ifBlank {
            if (cleanAccount.equals("admin", ignoreCase = true)) "Chủ cửa hàng" else cleanAccount
        }
        val phoneFromAccount = if (!cleanAccount.contains("@") && cleanAccount.any { it.isDigit() }) cleanAccount else ""

        var adminId = 0L
        var resolvedUsername = "admin"
        var existingName = ""
        var resolvedMaQuan = AppConfig.maQuan.trim().uppercase().ifBlank { "QUAN01" }
        var resolvedRole = "ADMIN"
        var resolvedPhone = ""
        var resolvedPerms = "ALL"
        var resolvedLuong = 0L

        // 1. Ưu tiên khớp chính xác nếu đã có dòng mang đúng cleanAccount (VD: đã từng tạo thủ công)
        conn.prepare(
            "SELECT id_nhanvien, tai_khoan, ten_nhanvien, ma_quan, vai_tro, sdt, quyen_han, COALESCE(luong_thang, 0) FROM nhan_vien WHERE LOWER(tai_khoan) = LOWER(?) LIMIT 1"
        ).use { stmt ->
            stmt.bindText(1, cleanAccount)
            if (stmt.step()) {
                adminId = stmt.getLong(0)
                resolvedUsername = stmt.getText(1).ifBlank { cleanAccount }
                existingName = stmt.getText(2)
                resolvedMaQuan = stmt.getText(3).ifBlank { resolvedMaQuan }
                resolvedRole = stmt.getText(4).ifBlank { "ADMIN" }
                resolvedPhone = stmt.getText(5)
                resolvedPerms = stmt.getText(6).ifBlank { "ALL" }
                resolvedLuong = stmt.getLong(7)
            }
        }

        // 2. Nếu chưa có dòng trùng Email/SĐT, gắn vào tài khoản ADMIN mặc định của máy (`admin`)
        if (adminId <= 0L) {
            conn.prepare(
                "SELECT id_nhanvien, tai_khoan, ten_nhanvien, ma_quan, vai_tro, sdt, quyen_han, COALESCE(luong_thang, 0) FROM nhan_vien WHERE vai_tro = 'ADMIN' OR LOWER(tai_khoan) = 'admin' ORDER BY trang_thai DESC, id_nhanvien ASC LIMIT 1"
            ).use { stmt ->
                if (stmt.step()) {
                    adminId = stmt.getLong(0)
                    resolvedUsername = stmt.getText(1).ifBlank { "admin" }
                    existingName = stmt.getText(2)
                    resolvedMaQuan = stmt.getText(3).ifBlank { resolvedMaQuan }
                    resolvedRole = stmt.getText(4).ifBlank { "ADMIN" }
                    resolvedPhone = stmt.getText(5)
                    resolvedPerms = stmt.getText(6).ifBlank { "ALL" }
                    resolvedLuong = stmt.getLong(7)
                }
            }
        }

        val resolvedName = if (displayName.isNotBlank()) cleanDisplay else existingName.ifBlank { cleanDisplay }
        val finalPhone = resolvedPhone.ifBlank { phoneFromAccount }
        if (adminId > 0L) {
            conn.prepare("UPDATE nhan_vien SET last_login = ?, ten_nhanvien = ?, sdt = ?, trang_thai = 1 WHERE id_nhanvien = ?").use { stmt ->
                stmt.bindLong(1, now)
                stmt.bindText(2, resolvedName)
                stmt.bindText(3, finalPhone)
                stmt.bindLong(4, adminId)
                stmt.step()
            }
        } else {
            conn.prepare(
                "INSERT INTO nhan_vien (ma_quan, tai_khoan, mat_khau, ten_nhanvien, vai_tro, last_login, sdt, quyen_han, trang_thai) VALUES (?, 'admin', ?, ?, 'ADMIN', ?, ?, 'ALL', 1)"
            ).use { stmt ->
                stmt.bindText(1, resolvedMaQuan)
                stmt.bindText(2, PasswordHasher.hash("123456"))
                stmt.bindText(3, resolvedName)
                stmt.bindLong(4, now)
                stmt.bindText(5, finalPhone)
                stmt.step()
            }
            conn.prepare("SELECT id_nhanvien FROM nhan_vien WHERE LOWER(tai_khoan) = 'admin' ORDER BY id_nhanvien ASC LIMIT 1").use { s ->
                if (s.step()) adminId = s.getLong(0)
            }
            resolvedUsername = "admin"
            resolvedRole = "ADMIN"
            resolvedPerms = "ALL"
        }

        val ownerUser = D_NHANVIEN(
            idNhanVien = adminId.coerceAtLeast(1L),
            tenDangNhap = resolvedUsername,
            tenNhanVien = resolvedName,
            loaiNhanVien = resolvedRole,
            maQuan = resolvedMaQuan,
            phone = finalPhone,
            quyenHan = resolvedPerms,
            trangThai = 1,
            lastLogin = now,
            luongThang = resolvedLuong
        )
        evaluateAndRecordDeviceInternal(
            conn = conn,
            rawDeviceCode = "",
            rawDeviceName = "",
            actorUsername = ownerUser.tenDangNhap,
            actorName = ownerUser.tenNhanVien,
            actorRole = ownerUser.loaiNhanVien,
            clientIp = "local",
            isHostDevice = true,
            countMismatchEvent = false,
            enforceStrictBlock = false
        )
        ownerUser
    }

    internal fun getNhanVienByUsernameInternal(conn: SQLiteConnection, username: String): D_NHANVIEN? {
        val clean = username.trim()
        if (clean.isBlank()) return null
        conn.prepare(
            "SELECT id_nhanvien, ma_quan, tai_khoan, ten_nhanvien, vai_tro, sdt, quyen_han, trang_thai, last_login, COALESCE(luong_thang, 0) FROM nhan_vien WHERE LOWER(tai_khoan) = LOWER(?)"
        ).use { st ->
            st.bindText(1, clean)
            if (st.step()) {
                return D_NHANVIEN(
                    idNhanVien = st.getLong(0),
                    maQuan = st.getText(1),
                    tenDangNhap = st.getText(2),
                    tenNhanVien = st.getText(3),
                    loaiNhanVien = st.getText(4),
                    phone = st.getText(5),
                    quyenHan = st.getText(6),
                    trangThai = st.getLong(7).toInt(),
                    lastLogin = st.getLong(8),
                    luongThang = st.getLong(9)
                )
            }
        }
        // Fallback an toàn: nếu actor là định danh Email / SĐT của Chủ cửa hàng đang đăng nhập Cloud hợp lệ, ánh xạ về tài khoản ADMIN đang hoạt động
        val cloudAcc = com.kitsoft.quanlysan.license.LicenseCloudService.currentAccount
        if (cloudAcc != null) {
            val normalizedClean = com.kitsoft.quanlysan.license.LicenseManager.normalizeAccountIdentifier(clean)
            val matchesOwner = clean.equals(cloudAcc.displayIdentifier, ignoreCase = true) ||
                (normalizedClean != null && normalizedClean == cloudAcc.normalizedIdentifier)
            if (matchesOwner) {
                conn.prepare(
                    "SELECT id_nhanvien, ma_quan, tai_khoan, ten_nhanvien, vai_tro, sdt, quyen_han, trang_thai, last_login, COALESCE(luong_thang, 0) FROM nhan_vien WHERE vai_tro = 'ADMIN' OR LOWER(tai_khoan) = 'admin' ORDER BY trang_thai DESC, id_nhanvien ASC LIMIT 1"
                ).use { st ->
                    if (st.step()) {
                        return D_NHANVIEN(
                            idNhanVien = st.getLong(0),
                            maQuan = st.getText(1),
                            tenDangNhap = st.getText(2),
                            tenNhanVien = st.getText(3),
                            loaiNhanVien = st.getText(4),
                            phone = st.getText(5),
                            quyenHan = st.getText(6),
                            trangThai = st.getLong(7).toInt(),
                            lastLogin = st.getLong(8),
                            luongThang = st.getLong(9)
                        )
                    }
                }
            }
        }
        return null
    }

    internal fun requirePermissionInternal(conn: SQLiteConnection, actorUsername: String, perm: StaffPermission) {
        if (actorUsername.isBlank()) return
        val nv = getNhanVienByUsernameInternal(conn, actorUsername)
            ?: throw Exception("Không tìm thấy tài khoản nhân viên '$actorUsername'!")
        if (!nv.dangHoatDong) {
            throw Exception("Tài khoản '${nv.tenDangNhap}' đã bị khóa!")
        }
        if (!nv.hasPermission(perm)) {
            throw Exception("Nhân viên '${nv.tenNhanVien}' không được cấp quyền: ${perm.title}!")
        }
    }

    private fun getOrCreateLanHmacSecretInternal(conn: SQLiteConnection): String {
        val existing = readSysMetaGuardInternal(conn, "lan_hmac_secret_v1")
        if (!existing.isNullOrBlank()) return existing
        val generated = PasswordHasher.sha256Hex(
            "KitPOS_LAN_Secret|${Clock.System.now().toEpochMilliseconds()}|${(100_000..999_999).random()}"
        )
        writeSysMetaGuardInternal(conn, "lan_hmac_secret_v1", generated)
        return generated
    }

    suspend fun issueLanSessionToken(username: String): String = dbMutex.withLock {
        val conn = getOrOpenConnection()
        issueLanSessionTokenInternal(conn, username)
    }

    internal fun issueLanSessionTokenInternal(conn: SQLiteConnection, username: String): String {
        val clean = username.trim().lowercase()
        if (clean.isEmpty()) return ""
        var storedPass = ""
        conn.prepare("SELECT mat_khau FROM nhan_vien WHERE LOWER(tai_khoan) = LOWER(?)").use { st ->
            st.bindText(1, clean)
            if (st.step()) storedPass = st.getText(0)
        }
        if (storedPass.isEmpty()) return ""
        val secret = getOrCreateLanHmacSecretInternal(conn)
        return PasswordHasher.signLanToken(secret, clean, PasswordHasher.hash(storedPass))
    }

    suspend fun verifyLanSessionTokenOrThrow(token: String): String = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val raw = token.trim()
        val dotIdx = raw.indexOf('.')
        if (dotIdx <= 0 || dotIdx >= raw.length - 1) {
            throw Exception("Phiên đăng nhập LAN không hợp lệ. Vui lòng đăng nhập lại!")
        }
        val tkCandidate = raw.substring(0, dotIdx).trim()
        var realTk = ""
        var storedPass = ""
        var active = 0
        conn.prepare("SELECT tai_khoan, mat_khau, trang_thai FROM nhan_vien WHERE LOWER(tai_khoan) = LOWER(?)").use { st ->
            st.bindText(1, tkCandidate)
            if (st.step()) {
                realTk = st.getText(0)
                storedPass = st.getText(1)
                active = st.getLong(2).toInt()
            }
        }
        if (realTk.isEmpty()) {
            throw Exception("Tài khoản '$tkCandidate' không còn tồn tại trên Máy quầy. Vui lòng đăng nhập lại!")
        }
        if (active == 0) {
            throw Exception("Tài khoản '$realTk' đã bị Quản lý tạm khóa!")
        }
        val secret = getOrCreateLanHmacSecretInternal(conn)
        val expected = PasswordHasher.signLanToken(secret, realTk.lowercase(), PasswordHasher.hash(storedPass))
        if (!PasswordHasher.constantTimeEquals(raw.lowercase(), expected.lowercase())) {
            throw Exception("Phiên đăng nhập của '$realTk' đã hết hạn do mật khẩu vừa thay đổi. Vui lòng đăng nhập lại!")
        }
        realTk
    }

    suspend fun requireStaffPermission(actorUsername: String, perm: StaffPermission) = dbMutex.withLock {
        if (actorUsername.isBlank()) {
            throw Exception("Chưa xác thực tài khoản nhân viên thực hiện thao tác!")
        }
        val conn = getOrOpenConnection()
        requirePermissionInternal(conn, actorUsername, perm)
    }

    suspend fun getOpenNonWalkInTableNames(): List<String> = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val names = mutableListOf<String>()
        conn.prepare(
            "SELECT ten_ban FROM danh_sach_san WHERE id_ban != 900 AND tinh_trang = 'DANG_THUE' ORDER BY stt ASC, id_ban ASC"
        ).use { st ->
            while (st.step()) names.add(st.getText(0))
        }
        names
    }

    suspend fun getInvoiceStatus(idHdon: Long): String? = dbMutex.withLock {
        if (idHdon <= 0L) return@withLock null
        val conn = getOrOpenConnection()
        conn.prepare("SELECT tinh_trang FROM hoa_don WHERE id_hdon = ?").use { st ->
            st.bindLong(1, idHdon)
            if (st.step()) st.getText(0) else null
        }
    }

    // ==================== QUẢN LÝ TÀI KHOẢN NHÂN VIÊN & PHÂN QUYỀN ====================

    suspend fun getDanhSachNhanVien(): List<D_NHANVIEN> = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val list = mutableListOf<D_NHANVIEN>()
        conn.prepare(
            """
            SELECT id_nhanvien, ma_quan, tai_khoan, ten_nhanvien, vai_tro, sdt, quyen_han, trang_thai, last_login, COALESCE(luong_thang, 0)
            FROM nhan_vien
            ORDER BY CASE vai_tro WHEN 'ADMIN' THEN 0 WHEN 'QUAN_LY' THEN 1 WHEN 'THU_NGAN' THEN 2 ELSE 3 END, id_nhanvien ASC
            """.trimIndent()
        ).use { st ->
            while (st.step()) {
                list.add(
                    D_NHANVIEN(
                        idNhanVien = st.getLong(0),
                        maQuan = st.getText(1),
                        tenDangNhap = st.getText(2),
                        tenNhanVien = st.getText(3),
                        loaiNhanVien = st.getText(4),
                        phone = st.getText(5),
                        quyenHan = st.getText(6),
                        trangThai = st.getLong(7).toInt(),
                        lastLogin = st.getLong(8),
                        matKhau = "",
                        luongThang = st.getLong(9)
                    )
                )
            }
        }
        list
    }

    suspend fun saveNhanVien(
        nv: D_NHANVIEN,
        matKhauMoi: String = "",
        actorUsername: String = ""
    ): D_NHANVIEN = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_NHAN_SU)
        }
        val cleanTk = nv.tenDangNhap.trim()
        val cleanTen = nv.tenNhanVien.trim()
        if (cleanTk.isBlank()) throw Exception("Vui lòng nhập tài khoản đăng nhập!")
        if (cleanTen.isBlank()) throw Exception("Vui lòng nhập họ tên nhân viên!")
        val role = StaffRole.fromCode(nv.loaiNhanVien)
        val encodedPerms = if (role == StaffRole.ADMIN) {
            "ALL"
        } else {
            nv.quyenHan.ifBlank { StaffPermission.encodeSet(role.defaultPermissions) }
        }

        if (nv.idNhanVien <= 0L) {
            conn.prepare("SELECT COUNT(*) FROM nhan_vien WHERE LOWER(tai_khoan) = LOWER(?)").use { st ->
                st.bindText(1, cleanTk)
                if (st.step() && st.getLong(0) > 0L) {
                    throw Exception("Tài khoản '$cleanTk' đã tồn tại! Vui lòng chọn tên đăng nhập khác.")
                }
            }
            val pass = PasswordHasher.hash(matKhauMoi.trim().ifBlank { "123456" })
            val cleanLuong = nv.luongThang.coerceAtLeast(0L)
            conn.prepare(
                """
                INSERT INTO nhan_vien (ma_quan, tai_khoan, mat_khau, ten_nhanvien, vai_tro, last_login, sdt, quyen_han, trang_thai, luong_thang)
                VALUES (?, ?, ?, ?, ?, 0, ?, ?, ?, ?)
                """.trimIndent()
            ).use { st ->
                st.bindText(1, AppConfig.maQuan.ifBlank { "QUAN01" })
                st.bindText(2, cleanTk)
                st.bindText(3, pass)
                st.bindText(4, cleanTen)
                st.bindText(5, role.code)
                st.bindText(6, nv.phone.trim())
                st.bindText(7, encodedPerms)
                st.bindLong(8, nv.trangThai.toLong())
                st.bindLong(9, cleanLuong)
                st.step()
            }
            getNhanVienByUsernameInternal(conn, cleanTk) ?: nv
        } else {
            // Bảo vệ không cho khóa hoặc hạ quyền tài khoản ADMIN hoạt động cuối cùng
            var currentRole = ""
            conn.prepare("SELECT vai_tro FROM nhan_vien WHERE id_nhanvien = ?").use { st ->
                st.bindLong(1, nv.idNhanVien)
                if (st.step()) currentRole = st.getText(0)
            }
            if (currentRole.equals("ADMIN", ignoreCase = true) && (role != StaffRole.ADMIN || nv.trangThai == 0)) {
                val otherAdmins = countRows(conn, "nhan_vien", "UPPER(vai_tro) = 'ADMIN' AND trang_thai = 1 AND id_nhanvien != ${nv.idNhanVien}")
                if (otherAdmins == 0) {
                    throw Exception("Không thể khóa hoặc hạ quyền tài khoản Admin duy nhất của cửa hàng!")
                }
            }

            val cleanLuong = nv.luongThang.coerceAtLeast(0L)
            if (matKhauMoi.trim().isNotBlank()) {
                conn.prepare(
                    "UPDATE nhan_vien SET ten_nhanvien = ?, vai_tro = ?, sdt = ?, quyen_han = ?, trang_thai = ?, mat_khau = ?, luong_thang = ? WHERE id_nhanvien = ?"
                ).use { st ->
                    st.bindText(1, cleanTen)
                    st.bindText(2, role.code)
                    st.bindText(3, nv.phone.trim())
                    st.bindText(4, encodedPerms)
                    st.bindLong(5, nv.trangThai.toLong())
                    st.bindText(6, PasswordHasher.hash(matKhauMoi.trim()))
                    st.bindLong(7, cleanLuong)
                    st.bindLong(8, nv.idNhanVien)
                    st.step()
                }
            } else {
                conn.prepare(
                    "UPDATE nhan_vien SET ten_nhanvien = ?, vai_tro = ?, sdt = ?, quyen_han = ?, trang_thai = ?, luong_thang = ? WHERE id_nhanvien = ?"
                ).use { st ->
                    st.bindText(1, cleanTen)
                    st.bindText(2, role.code)
                    st.bindText(3, nv.phone.trim())
                    st.bindText(4, encodedPerms)
                    st.bindLong(5, nv.trangThai.toLong())
                    st.bindLong(6, cleanLuong)
                    st.bindLong(7, nv.idNhanVien)
                    st.step()
                }
            }
            getNhanVienByUsernameInternal(conn, cleanTk) ?: nv.copy(quyenHan = encodedPerms)
        }
    }

    suspend fun deleteOrToggleNhanVien(idNhanVien: Long, actorUsername: String = ""): String = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_NHAN_SU)
        }
        var tk = ""
        var role = ""
        var active = 1
        conn.prepare("SELECT tai_khoan, vai_tro, trang_thai FROM nhan_vien WHERE id_nhanvien = ?").use { st ->
            st.bindLong(1, idNhanVien)
            if (st.step()) {
                tk = st.getText(0)
                role = st.getText(1)
                active = st.getLong(2).toInt()
            }
        }
        if (tk.isBlank()) throw Exception("Không tìm thấy nhân viên!")
        if (role.equals("ADMIN", ignoreCase = true)) {
            val otherAdmins = countRows(conn, "nhan_vien", "UPPER(vai_tro) = 'ADMIN' AND trang_thai = 1 AND id_nhanvien != $idNhanVien")
            if (otherAdmins == 0) {
                throw Exception("Không thể xóa/khóa tài khoản Admin duy nhất của hệ thống!")
            }
        }
        var hasPhieu = false
        conn.prepare("SELECT COUNT(*) FROM phieu_thu WHERE id_nhanvien = ? OR LOWER(tai_khoan_nv) = LOWER(?)").use { st ->
            st.bindLong(1, idNhanVien)
            st.bindText(2, tk)
            if (st.step() && st.getLong(0) > 0L) hasPhieu = true
        }
        if (hasPhieu) {
            val newStatus = if (active == 1) 0L else 1L
            conn.prepare("UPDATE nhan_vien SET trang_thai = ? WHERE id_nhanvien = ?").use { st ->
                st.bindLong(1, newStatus)
                st.bindLong(2, idNhanVien)
                st.step()
            }
            if (newStatus == 0L) "KHOA" else "MO_KHOA"
        } else {
            conn.prepare("DELETE FROM nhan_vien WHERE id_nhanvien = ?").use { st ->
                st.bindLong(1, idNhanVien)
                st.step()
            }
            "XOA"
        }
    }

    suspend fun doiMatKhauCaNhan(taiKhoan: String, matKhauCu: String, matKhauMoi: String): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (matKhauMoi.trim().length < 3) throw Exception("Mật khẩu mới cần ít nhất 3 ký tự!")
        var oldPass: String? = null
        conn.prepare("SELECT mat_khau FROM nhan_vien WHERE LOWER(tai_khoan) = LOWER(?)").use { st ->
            st.bindText(1, taiKhoan.trim())
            if (st.step()) oldPass = st.getText(0)
        }
        if (oldPass == null) throw Exception("Không tìm thấy tài khoản!")
        if (!PasswordHasher.verify(oldPass!!, matKhauCu)) throw Exception("Mật khẩu hiện tại không đúng!")
        conn.prepare("UPDATE nhan_vien SET mat_khau = ? WHERE LOWER(tai_khoan) = LOWER(?)").use { st ->
            st.bindText(1, PasswordHasher.hash(matKhauMoi.trim()))
            st.bindText(2, taiKhoan.trim())
            st.step()
        }
        true
    }

    private fun computeElapsedMinutes(moLucMs: Long, tgBatDau: String): Long {
        val nowMs = Clock.System.now().toEpochMilliseconds()
        if (moLucMs > 0L && nowMs >= moLucMs) {
            return ((nowMs - moLucMs) / 60000L).coerceAtLeast(1L)
        }
        val parts = tgBatDau.trim().split(":")
        if (parts.size >= 2) {
            val startH = parts[0].toIntOrNull()
            val startM = parts[1].take(2).toIntOrNull()
            if (startH != null && startM != null) {
                val nowLocal = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                var diff = (nowLocal.hour * 60 + nowLocal.minute) - (startH * 60 + startM)
                if (diff < 0) diff += 1440 // Qua nửa đêm (VD: 23:00 -> 01:00 = 120 phút)
                return diff.toLong().coerceAtLeast(1L)
            }
        }
        return 1L
    }

    private fun formatDurationLabel(minutes: Long): String {
        val h = minutes / 60
        val m = minutes % 60
        return "${h}h ${m.toString().padStart(2, '0')}m"
    }

    private data class EffectiveHourlyCalc(
        val isHourly: Boolean,
        val tienGio: Long,
        val idMonTinhGio: Long = 0L,
        val tenMonTinhGio: String = "",
        val moTaTienGio: String = ""
    )

    private fun resolveDefaultMonInternal(
        conn: SQLiteConnection,
        idMonMdinh: Long,
        tenMonMdinh: String
    ): D_FOOD_MON? {
        if (idMonMdinh > 0L) {
            getMonByIdInternal(conn, idMonMdinh)?.let { return it }
        }
        val cleanName = tenMonMdinh.trim()
        if (cleanName.isNotEmpty()) {
            conn.prepare(
                "SELECT $MON_SELECT_COLUMNS FROM mon_dich_vu WHERE LOWER(TRIM(ten_food)) = LOWER(?) LIMIT 1"
            ).use { st ->
                st.bindText(1, cleanName)
                if (st.step()) {
                    val base = readMonRow(st)
                    return if (base.khungGio != 0) base.copy(danhSachCa = loadMonKhungGioByFoodInternal(conn, base.idFood)) else base
                }
            }
        }
        return null
    }

    private fun resolveStartMinuteAndThuInternal(moLucMs: Long, tgBatDau: String): Pair<Int, String> {
        val tz = TimeZone.currentSystemDefault()
        if (moLucMs > 0L) {
            val dt = Instant.fromEpochMilliseconds(moLucMs).toLocalDateTime(tz)
            val thu = when (dt.date.dayOfWeek) {
                kotlinx.datetime.DayOfWeek.MONDAY -> "2"
                kotlinx.datetime.DayOfWeek.TUESDAY -> "3"
                kotlinx.datetime.DayOfWeek.WEDNESDAY -> "4"
                kotlinx.datetime.DayOfWeek.THURSDAY -> "5"
                kotlinx.datetime.DayOfWeek.FRIDAY -> "6"
                kotlinx.datetime.DayOfWeek.SATURDAY -> "7"
                kotlinx.datetime.DayOfWeek.SUNDAY -> "CN"
                else -> currentDayOfWeekKmCode()
            }
            val parsed = parseHHmmToMinuteOfDay(tgBatDau, isEnd = false)
            return (parsed ?: (dt.hour * 60 + dt.minute)) to thu
        }
        val nowLocal = Clock.System.now().toLocalDateTime(tz)
        val parsed = parseHHmmToMinuteOfDay(tgBatDau, isEnd = false) ?: (nowLocal.hour * 60 + nowLocal.minute)
        return parsed to currentDayOfWeekKmCode()
    }

    /**
     * Tính tiền giờ thống nhất cho Bàn/Sân:
     * - Nếu bàn gán Món mặc định là món tính giờ / tính theo ca (`khung_gio = 1`),
     *   ƯU TIÊN TUYỆT ĐỐI theo món mặc định (bỏ qua `donGiaGioSan` để không tính trùng 2 lần).
     * - Ngược lại, dùng `donGiaGioSan` cố định của bàn.
     */
    private fun computeEffectiveTienGioInternal(
        conn: SQLiteConnection,
        donGiaGioSan: Long,
        idMonMdinh: Long,
        tenMonMdinh: String,
        moLucMs: Long,
        tgBatDau: String,
        soPhutChoi: Long,
        isActiveSession: Boolean = true
    ): EffectiveHourlyCalc {
        val defaultMon = resolveDefaultMonInternal(conn, idMonMdinh, tenMonMdinh)
        if (defaultMon != null && defaultMon.isTinhGio) {
            if (!isActiveSession) {
                return EffectiveHourlyCalc(
                    isHourly = true,
                    tienGio = 0L,
                    idMonTinhGio = defaultMon.idFood,
                    tenMonTinhGio = defaultMon.tenFood,
                    moTaTienGio = "Ưu tiên món mặc định: ${defaultMon.tenFood}"
                )
            }
            val (startMin, startThu) = resolveStartMinuteAndThuInternal(moLucMs, tgBatDau)
            val (tien, breakdown) = computeShiftHourlyBilling(defaultMon, startMin, soPhutChoi, startThu)
            return EffectiveHourlyCalc(
                isHourly = true,
                tienGio = tien,
                idMonTinhGio = defaultMon.idFood,
                tenMonTinhGio = defaultMon.tenFood,
                moTaTienGio = breakdown
            )
        }
        val isHourlyTable = donGiaGioSan > 0L
        val tien = if (isActiveSession && isHourlyTable) computeTienGio(donGiaGioSan, soPhutChoi) else 0L
        return EffectiveHourlyCalc(
            isHourly = isHourlyTable,
            tienGio = tien,
            idMonTinhGio = 0L,
            tenMonTinhGio = "",
            moTaTienGio = if (isHourlyTable) "${groupThousands(donGiaGioSan)} đ / giờ" else ""
        )
    }

    private fun computeTienGio(donGiaGio: Long, soPhutChoi: Long): Long =
        computeHourlyFeeByMinutes(donGiaGio, soPhutChoi)

    private fun recalculateSanSummaryInternal(conn: SQLiteConnection, idBan: Long, idHdon: Long) {
        var totalQty = 0
        var totalDichVu = 0L

        val querySql = if (idHdon > 0L) {
            "SELECT so_luong, don_gia, thanh_tien, COALESCE(is_kmai, 0) FROM chi_tiet_mon WHERE id_hdon = ? AND COALESCE(id_nvien_huy, 0) = 0"
        } else {
            "SELECT so_luong, don_gia, thanh_tien, COALESCE(is_kmai, 0) FROM chi_tiet_mon WHERE id_ban = ? AND id_hdon = 0 AND COALESCE(id_nvien_huy, 0) = 0"
        }
        val targetKey = if (idHdon > 0L) idHdon else idBan

        conn.prepare(querySql).use { stmt ->
            stmt.bindLong(1, targetKey)
            while (stmt.step()) {
                val sl = stmt.getDouble(0)
                val dg = stmt.getLong(1)
                val ttDb = stmt.getLong(2)
                val isKm = stmt.getLong(3).toInt()
                val tt = if (ttDb != 0L) ttDb else (sl * dg).roundToLong()
                if (isKm == 0) {
                    totalQty += sl.toInt()
                }
                totalDichVu += tt
            }
        }

        var donGiaGio = 0L
        var moLucMs = 0L
        var tgBatDau = ""
        var tinhTrang = "TRONG"
        var idMonMdinh = 0L
        var tenMonMdinh = ""
        conn.prepare("SELECT don_gia_gio, mo_luc_ms, tg_bat_dau, tinh_trang, COALESCE(id_mon_mdinh, 0), COALESCE(ten_mon_mdinh, '') FROM danh_sach_san WHERE id_ban = ?").use { stmt ->
            stmt.bindLong(1, idBan)
            if (stmt.step()) {
                donGiaGio = stmt.getLong(0)
                moLucMs = stmt.getLong(1)
                tgBatDau = stmt.getText(2)
                tinhTrang = stmt.getText(3)
                idMonMdinh = stmt.getLong(4)
                tenMonMdinh = stmt.getText(5)
            }
        }

        val phut = if (tinhTrang == "DANG_THUE") computeElapsedMinutes(moLucMs, tgBatDau) else 0L
        val hourlyCalc = computeEffectiveTienGioInternal(
            conn = conn,
            donGiaGioSan = donGiaGio,
            idMonMdinh = idMonMdinh,
            tenMonMdinh = tenMonMdinh,
            moLucMs = moLucMs,
            tgBatDau = tgBatDau,
            soPhutChoi = phut,
            isActiveSession = tinhTrang == "DANG_THUE"
        )
        val tienGio = hourlyCalc.tienGio
        val tamTinh = (tienGio + totalDichVu.coerceAtLeast(0L)).coerceAtLeast(0L)

        conn.prepare(
            "UPDATE danh_sach_san SET so_luong_mon = ?, tong_tien_tam_tinh = ?, thoi_gian_da_choi = ? WHERE id_ban = ?"
        ).use { stmt ->
            stmt.bindLong(1, totalQty.toLong())
            stmt.bindLong(2, tamTinh)
            stmt.bindText(3, if (tinhTrang == "DANG_THUE") formatDurationLabel(phut) else "")
            stmt.bindLong(4, idBan)
            stmt.step()
        }
    }

    private fun readSanRow(stmt: SQLiteStatement): Pair<D_FOOD_BAN, Long> {
        val idBan = stmt.getLong(0)
        val tenBan = stmt.getText(1)
        val loaiSan = stmt.getText(2)
        val donGiaGio = stmt.getLong(3)
        val tinhTrang = stmt.getText(4)
        val idHdon = stmt.getLong(5)
        val khach = stmt.getText(6)
        val sdt = stmt.getText(7)
        val tgBatDau = stmt.getText(8)
        val moLucMs = stmt.getLong(9)
        val thoiGianDaChoiDb = stmt.getText(10)
        val soLuongMon = stmt.getLong(11).toInt()
        val tongTienDb = stmt.getLong(12)
        val tenKvuc = stmt.getText(13)
        val idMonMdinh = stmt.getLong(14)
        val tenMonMdinh = stmt.getText(15)
        val isMangVe = stmt.getLong(16).toInt()
        val stt = stmt.getLong(17).toInt()
        val kichThuoc = stmt.getText(18)
        val soCho = stmt.getLong(19).toInt()
        val viTri = stmt.getText(20)
        val ghiChu = stmt.getText(21)
        val daTamThu = if (stmt.getColumnCount() > 22) stmt.getLong(22) else 0L
        val daChotTinhTien = if (stmt.getColumnCount() > 23) stmt.getLong(23).toInt() else 0

        val liveDuration = if (tinhTrang == "DANG_THUE") {
            val mins = computeElapsedMinutes(moLucMs, tgBatDau)
            formatDurationLabel(mins)
        } else {
            thoiGianDaChoiDb
        }

        return D_FOOD_BAN(
            idBan = idBan,
            tenBan = tenBan,
            loaiSanStr = loaiSan,
            donGiaGio = donGiaGio,
            tinhTrangStr = tinhTrang,
            idHdonHienTai = idHdon,
            khachDangThue = khach,
            sdtKhach = sdt,
            tgBatDau = tgBatDau,
            thoiGianDaChoi = liveDuration,
            soLuongMon = soLuongMon,
            tongTienTamTinh = tongTienDb,
            tenKvuc = tenKvuc,
            idMonMdinh = idMonMdinh,
            monMacDinh = tenMonMdinh,
            isMangVe = isMangVe,
            stt = stt,
            kichThuoc = kichThuoc,
            soCho = soCho,
            viTri = viTri,
            ghiChu = ghiChu,
            daTamThu = daTamThu,
            daChotTinhTien = daChotTinhTien
        ) to moLucMs
    }

    suspend fun getDanhSachSan(
        loaiSan: String = "TAT_CA",
        tinhTrang: String = "TAT_CA",
        search: String = ""
    ): List<D_FOOD_BAN> = withDbIo {
        val conn = getOrOpenConnection()
        refreshTodayPaidCacheInternal(conn)
        val result = mutableListOf<D_FOOD_BAN>()

        val rawPairs = mutableListOf<Pair<D_FOOD_BAN, Long>>()
        conn.prepare(
            """
            SELECT id_ban, ten_ban, loai_san, don_gia_gio, tinh_trang, id_hdon_hien_tai,
                   khach_dang_thue, sdt_khach, tg_bat_dau, mo_luc_ms, thoi_gian_da_choi,
                   so_luong_mon, tong_tien_tam_tinh, ten_kvuc, id_mon_mdinh, ten_mon_mdinh,
                   is_mangve, stt, kich_thuoc, so_cho, vi_tri, ghi_chu, da_tam_thu, da_chot_tinh_tien
            FROM danh_sach_san
            ORDER BY stt ASC, is_mangve DESC, id_ban ASC
            """.trimIndent()
        ).use { stmt ->
            while (stmt.step()) {
                rawPairs.add(readSanRow(stmt))
            }
        }
        for ((san, moLucMs) in rawPairs) {
            val updatedSan = if (san.tinhTrangStr == "DANG_THUE") {
                val mins = computeElapsedMinutes(moLucMs, san.tgBatDau)
                val hourly = computeEffectiveTienGioInternal(
                    conn = conn,
                    donGiaGioSan = san.donGiaGio,
                    idMonMdinh = san.idMonMdinh,
                    tenMonMdinh = san.monMacDinh,
                    moLucMs = moLucMs,
                    tgBatDau = san.tgBatDau,
                    soPhutChoi = mins,
                    isActiveSession = true
                )
                if (hourly.isHourly) {
                    var tienDv = 0L
                    val key = if (san.idHdonHienTai > 0L) san.idHdonHienTai else san.idBan
                    val dvSql = if (san.idHdonHienTai > 0L) {
                        "SELECT COALESCE(SUM(thanh_tien), 0) FROM chi_tiet_mon WHERE id_hdon = ? AND COALESCE(id_nvien_huy, 0) = 0"
                    } else {
                        "SELECT COALESCE(SUM(thanh_tien), 0) FROM chi_tiet_mon WHERE id_ban = ? AND id_hdon = 0 AND COALESCE(id_nvien_huy, 0) = 0"
                    }
                    conn.prepare(dvSql).use { s ->
                        s.bindLong(1, key)
                        if (s.step()) tienDv = s.getLong(0).coerceAtLeast(0L)
                    }
                    san.copy(tongTienTamTinh = (hourly.tienGio + tienDv).coerceAtLeast(0L))
                } else {
                    san
                }
            } else {
                san
            }
            result.add(updatedSan)
        }

        result.filter { san ->
            val matchLoai = (loaiSan == "TAT_CA") || san.loaiSanStr.equals(loaiSan, ignoreCase = true)
            val matchStatus = (tinhTrang == "TAT_CA") || san.tinhTrangStr.equals(tinhTrang, ignoreCase = true)
            val matchSearch = search.isBlank() ||
                    san.tenBan.contains(search, ignoreCase = true) ||
                    san.khachDangThue.contains(search, ignoreCase = true) ||
                    san.tenKvuc.contains(search, ignoreCase = true)
            matchLoai && matchStatus && matchSearch
        }
    }

    suspend fun themSan(
        tenBan: String,
        loaiSan: String,
        kichThuoc: String = "",
        soCho: Int = 4,
        donGiaGio: Long = 0,
        idMonMdinh: Long = 0,
        tenMonMdinh: String = "",
        tenKvuc: String = "",
        viTri: String = "",
        stt: Int = 0,
        isMangVe: Int = 0,
        ghiChu: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val newId = Clock.System.now().toEpochMilliseconds()
        val resolvedStt = if (stt == 0 && isMangVe == 0) {
            var maxStt = 0
            conn.prepare("SELECT COALESCE(MAX(stt), 0) FROM danh_sach_san").use { s ->
                if (s.step()) maxStt = s.getLong(0).toInt()
            }
            maxStt + 1
        } else {
            stt
        }
        conn.prepare(
            """
            INSERT INTO danh_sach_san (
                id_ban, ten_ban, loai_san, don_gia_gio, tinh_trang, id_hdon_hien_tai,
                khach_dang_thue, sdt_khach, tg_bat_dau, mo_luc_ms, thoi_gian_da_choi,
                so_luong_mon, tong_tien_tam_tinh, ten_kvuc, id_mon_mdinh, ten_mon_mdinh,
                is_mangve, stt, kich_thuoc, so_cho, vi_tri, ghi_chu
            ) VALUES (?, ?, ?, ?, 'TRONG', 0, '', '', '', 0, '', 0, 0, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { stmt ->
            stmt.bindLong(1, newId)
            stmt.bindText(2, tenBan)
            stmt.bindText(3, loaiSan)
            stmt.bindLong(4, donGiaGio)
            stmt.bindText(5, tenKvuc)
            stmt.bindLong(6, idMonMdinh)
            stmt.bindText(7, tenMonMdinh)
            stmt.bindLong(8, isMangVe.toLong())
            stmt.bindLong(9, resolvedStt.toLong())
            stmt.bindText(10, kichThuoc)
            stmt.bindLong(11, soCho.toLong())
            stmt.bindText(12, viTri)
            stmt.bindText(13, ghiChu)
            stmt.step()
        }
        true
    }

    suspend fun suaSan(
        idBan: Long,
        tenBan: String,
        loaiSan: String,
        kichThuoc: String = "",
        soCho: Int = 4,
        donGiaGio: Long = 0,
        idMonMdinh: Long = 0,
        tenMonMdinh: String = "",
        tenKvuc: String = "",
        viTri: String = "",
        stt: Int = 0,
        isMangVe: Int = 0,
        ghiChu: String = "",
        actorUsername: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        val cleanTen = tenBan.trim()
        if (cleanTen.isBlank()) throw Exception("Tên sân / bàn không được để trống!")
        if (idBan <= 0L) throw Exception("Không xác định được mã bàn cần sửa!")

        var tinhTrang = "TRONG"
        var idHdonHienTai = 0L
        var oldMangVe = 0
        var exists = false
        conn.prepare("SELECT tinh_trang, id_hdon_hien_tai, is_mangve FROM danh_sach_san WHERE id_ban = ?").use { st ->
            st.bindLong(1, idBan)
            if (st.step()) {
                exists = true
                tinhTrang = st.getText(0)
                idHdonHienTai = st.getLong(1)
                oldMangVe = st.getLong(2).toInt()
            }
        }
        if (!exists) throw Exception("Không tìm thấy bàn/sân cần sửa!")

        val effectiveMangVe = if (tinhTrang == "DANG_THUE") oldMangVe else isMangVe
        conn.prepare(
            """
            UPDATE danh_sach_san
            SET ten_ban = ?,
                loai_san = ?,
                don_gia_gio = ?,
                ten_kvuc = ?,
                id_mon_mdinh = ?,
                ten_mon_mdinh = ?,
                is_mangve = ?,
                stt = ?,
                kich_thuoc = ?,
                so_cho = ?,
                vi_tri = ?,
                ghi_chu = ?
            WHERE id_ban = ?
            """.trimIndent()
        ).use { st ->
            st.bindText(1, cleanTen)
            st.bindText(2, loaiSan)
            st.bindLong(3, donGiaGio.coerceAtLeast(0L))
            st.bindText(4, tenKvuc.trim())
            st.bindLong(5, idMonMdinh.coerceAtLeast(0L))
            st.bindText(6, tenMonMdinh.trim())
            st.bindLong(7, effectiveMangVe.toLong())
            st.bindLong(8, stt.toLong())
            st.bindText(9, kichThuoc.trim())
            st.bindLong(10, soCho.coerceAtLeast(1).toLong())
            st.bindText(11, viTri.trim())
            st.bindText(12, ghiChu.trim())
            st.bindLong(13, idBan)
            st.step()
        }

        // Nếu bàn đang phục vụ hoặc có lịch đặt trước: đồng bộ tên bàn mới và tính lại tạm tính theo cấu hình giờ mới
        if (tinhTrang == "DANG_THUE" || tinhTrang == "DAT_TRUOC") {
            conn.prepare(
                "UPDATE hoa_don SET ten_ban = ? WHERE id_ban = ? AND tinh_trang IN ('DANG_PHUC_VU', 'DAT_TRUOC')"
            ).use { st ->
                st.bindText(1, cleanTen)
                st.bindLong(2, idBan)
                st.step()
            }
        }
        if (tinhTrang == "DANG_THUE") {
            val defaultMon = resolveDefaultMonInternal(conn, idMonMdinh, tenMonMdinh)
            val newHourlyMonId = if (defaultMon != null && defaultMon.isTinhGio) defaultMon.idFood else 0L
            if (idHdonHienTai > 0L) {
                conn.prepare("UPDATE hoa_don SET id_mon_gio = ? WHERE id_hdon = ? AND tinh_trang != 'DA_THANH_TOAN'").use { st ->
                    st.bindLong(1, newHourlyMonId)
                    st.bindLong(2, idHdonHienTai)
                    st.step()
                }
            }
            recalculateSanSummaryInternal(conn, idBan, idHdonHienTai)
        }
        true
    }

    suspend fun xoaSan(
        idBan: Long,
        actorUsername: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        if (idBan == 900L) {
            throw Exception("Không thể xóa bàn/quầy khách vãng lai mặc định của hệ thống!")
        }
        var tenBan = ""
        var tinhTrang = ""
        conn.prepare("SELECT ten_ban, tinh_trang FROM danh_sach_san WHERE id_ban = ?").use { st ->
            st.bindLong(1, idBan)
            if (st.step()) {
                tenBan = st.getText(0)
                tinhTrang = st.getText(1)
            }
        }
        if (tenBan.isBlank()) throw Exception("Không tìm thấy bàn/sân cần xóa!")
        if (tinhTrang == "DANG_THUE") {
            throw Exception("[$tenBan] đang mở phục vụ khách, tuyệt đối không thể xóa!")
        }
        if (tinhTrang == "DAT_TRUOC") {
            throw Exception("[$tenBan] đang có lịch khách đặt trước, không thể xóa!")
        }
        var usedHdonCount = 0L
        conn.prepare("SELECT COUNT(*) FROM hoa_don WHERE id_ban = ?").use { st ->
            st.bindLong(1, idBan)
            if (st.step()) usedHdonCount = st.getLong(0)
        }
        if (usedHdonCount > 0L) {
            throw Exception("[$tenBan] đã phát sinh $usedHdonCount hóa đơn lịch sử nên không thể xóa để bảo toàn báo cáo doanh thu! Bạn có thể đổi tên hoặc chỉnh sửa thông tin bàn.")
        }
        conn.prepare("DELETE FROM danh_sach_san WHERE id_ban = ?").use { st ->
            st.bindLong(1, idBan)
            st.step()
        }
        true
    }

    private fun ensureWalkInTableInternal(conn: SQLiteConnection, preferredName: String = getWalkInDefaultName()): D_FOOD_BAN {
        val cleanName = preferredName.trim().ifBlank { "Khách vãng lai" }
        var found: D_FOOD_BAN? = null
        conn.prepare(
            """
            SELECT id_ban, ten_ban, loai_san, don_gia_gio, tinh_trang, id_hdon_hien_tai,
                   khach_dang_thue, sdt_khach, tg_bat_dau, mo_luc_ms, thoi_gian_da_choi,
                   so_luong_mon, tong_tien_tam_tinh, ten_kvuc, id_mon_mdinh, ten_mon_mdinh,
                   is_mangve, stt, kich_thuoc, so_cho, vi_tri, ghi_chu, da_tam_thu, da_chot_tinh_tien
            FROM danh_sach_san
            WHERE id_ban = 900 OR LOWER(ten_ban) = LOWER(?) OR LOWER(ten_ban) = 'khách vãng lai'
            ORDER BY CASE WHEN id_ban = 900 THEN 0 ELSE 1 END, id_ban ASC
            LIMIT 1
            """.trimIndent()
        ).use { st ->
            st.bindText(1, cleanName)
            if (st.step()) found = readSanRow(st).first
        }
        if (found != null) return found!!

        val defaultSan = D_FOOD_BAN(
            idBan = 900L,
            tenBan = cleanName,
            loaiSanStr = "SHOP_BAN_LE",
            donGiaGio = 0L,
            tenKvuc = "Quầy bán hàng",
            isMangVe = 1,
            stt = -1,
            soCho = 1
        )
        upsertSanInternal(conn, defaultSan)
        return defaultSan
    }

    suspend fun ensureWalkInTableChiBanHang(): D_FOOD_BAN = withDbIo {
        val conn = getOrOpenConnection()
        ensureWalkInTableInternal(conn, getWalkInDefaultName())
    }

    suspend fun renameSan(idBan: Long, newName: String): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val clean = newName.trim()
        if (clean.isBlank()) throw Exception("Tên bàn không được để trống!")
        conn.prepare("UPDATE danh_sach_san SET ten_ban = ? WHERE id_ban = ?").use { st ->
            st.bindText(1, clean)
            st.bindLong(2, idBan)
            st.step()
        }
        conn.prepare(
            "UPDATE hoa_don SET ten_ban = ? WHERE id_ban = ? AND tinh_trang = 'DANG_PHUC_VU'"
        ).use { st ->
            st.bindText(1, clean)
            st.bindLong(2, idBan)
            st.step()
        }
        if (idBan == 900L) {
            saveWalkInDefaultName(clean)
        }
        true
    }

    suspend fun huyMoSan(idBan: Long): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        var idHdon = 0L
        var daTamThu = 0L
        conn.prepare("SELECT id_hdon_hien_tai, da_tam_thu FROM danh_sach_san WHERE id_ban = ?").use { st ->
            st.bindLong(1, idBan)
            if (st.step()) {
                idHdon = st.getLong(0)
                daTamThu = st.getLong(1)
            }
        }
        if (daTamThu > 0L) {
            throw Exception("Đơn đã có tạm thu (${groupThousands(daTamThu)} đ), không thể hủy trực tiếp!")
        }
        if (idHdon > 0L) {
            conn.prepare("DELETE FROM chi_tiet_mon WHERE id_hdon = ? AND COALESCE(id_nvien_huy, 0) = 0").use { st ->
                st.bindLong(1, idHdon)
                st.step()
            }
            conn.prepare("DELETE FROM hoa_don WHERE id_hdon = ? AND tinh_trang = 'DANG_PHUC_VU'").use { st ->
                st.bindLong(1, idHdon)
                st.step()
            }
        }
        conn.prepare(
            """
            UPDATE danh_sach_san
            SET tinh_trang = 'TRONG',
                id_hdon_hien_tai = 0,
                khach_dang_thue = '',
                sdt_khach = '',
                tg_bat_dau = '',
                mo_luc_ms = 0,
                thoi_gian_da_choi = '',
                so_luong_mon = 0,
                tong_tien_tam_tinh = 0,
                da_tam_thu = 0,
                da_chot_tinh_tien = 0
            WHERE id_ban = ?
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, idBan)
            st.step()
        }
        true
    }

    suspend fun getLastPaidReceipt(idBan: Long = 0L): LastPaidReceiptInfo? = withDbIo {
        val conn = getOrOpenConnection()
        var info: LastPaidReceiptInfo? = null
        val cols = "id_hdon, id_ban, ten_ban, tong_tien, giam_gia, ten_khuyen_mai, hinh_thuc_tt, nguoi_thu_tien, tai_khoan_thu, gio_ket_thuc, ngay_dat, COALESCE(id_kmai, 0), COALESCE(tien_khach_dua, 0), COALESCE(tien_thoi, 0)"
        val sqlPreferred = if (idBan > 0L) {
            """
            SELECT $cols
            FROM hoa_don
            WHERE tinh_trang = 'DA_THANH_TOAN' AND id_ban = ?
            ORDER BY paid_at DESC, id_hdon DESC LIMIT 1
            """.trimIndent()
        } else {
            """
            SELECT $cols
            FROM hoa_don
            WHERE tinh_trang = 'DA_THANH_TOAN'
            ORDER BY paid_at DESC, id_hdon DESC LIMIT 1
            """.trimIndent()
        }
        conn.prepare(sqlPreferred).use { st ->
            if (idBan > 0L) st.bindLong(1, idBan)
            if (st.step()) {
                val tt = st.getLong(3)
                val gg = st.getLong(4)
                info = LastPaidReceiptInfo(
                    idHdon = st.getLong(0),
                    idBan = st.getLong(1),
                    tenBan = st.getText(2),
                    tienTruocKm = tt + gg,
                    tongTien = tt,
                    giamGia = gg,
                    tenKhuyenMai = st.getText(5),
                    hinhThucTt = st.getText(6).ifBlank { "TIEN_MAT" },
                    nguoiThuTien = st.getText(7),
                    taiKhoanThu = st.getText(8),
                    gioKetThuc = st.getText(9),
                    ngayDat = st.getText(10),
                    idKmai = st.getLong(11),
                    tienKhachDua = st.getLong(12),
                    tienThoi = st.getLong(13)
                )
            }
        }
        if (info == null && idBan > 0L) {
            conn.prepare(
                """
                SELECT $cols
                FROM hoa_don
                WHERE tinh_trang = 'DA_THANH_TOAN'
                ORDER BY paid_at DESC, id_hdon DESC LIMIT 1
                """.trimIndent()
            ).use { st ->
                if (st.step()) {
                    val tt = st.getLong(3)
                    val gg = st.getLong(4)
                    info = LastPaidReceiptInfo(
                        idHdon = st.getLong(0),
                        idBan = st.getLong(1),
                        tenBan = st.getText(2),
                        tienTruocKm = tt + gg,
                        tongTien = tt,
                        giamGia = gg,
                        tenKhuyenMai = st.getText(5),
                        hinhThucTt = st.getText(6).ifBlank { "TIEN_MAT" },
                        nguoiThuTien = st.getText(7),
                        taiKhoanThu = st.getText(8),
                        gioKetThuc = st.getText(9),
                        ngayDat = st.getText(10),
                        idKmai = st.getLong(11),
                        tienKhachDua = st.getLong(12),
                        tienThoi = st.getLong(13)
                    )
                }
            }
        }
        val base = info ?: return@withDbIo null
        val items = mutableListOf<LastPaidReceiptItem>()
        conn.prepare(
            """
            SELECT id_food, ten_food, dvi_tinh, don_gia, so_luong, thanh_tien,
                   COALESCE(is_kmai, 0), COALESCE(id_kmai, 0), COALESCE(ptram_kmai, 0)
            FROM chi_tiet_mon
            WHERE id_hdon = ? AND COALESCE(id_nvien_huy, 0) = 0
            ORDER BY COALESCE(is_kmai, 0) ASC, id_hdct ASC
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, base.idHdon)
            while (st.step()) {
                val dg = st.getLong(3)
                val sl = st.getDouble(4)
                val tt = st.getLong(5).let { if (it != 0L) it else (dg * sl).roundToLong() }
                items.add(
                    LastPaidReceiptItem(
                        idFood = st.getLong(0),
                        tenFood = st.getText(1),
                        dviTinh = st.getText(2),
                        donGia = dg,
                        soLuong = sl,
                        thanhTien = tt,
                        isKmai = st.getLong(6).toInt(),
                        idKmai = st.getLong(7),
                        ptramKmai = st.getDouble(8)
                    )
                )
            }
        }
        base.copy(items = items)
    }

    /**
     * Cập nhật lại thứ tự hiển thị (stt) của danh sách bàn/sân sau khi người dùng kéo thả sắp xếp vị trí
     */
    suspend fun updateSanOrder(orderedIds: List<Long>): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        try {
            conn.execSQL("BEGIN TRANSACTION;")
            orderedIds.forEachIndexed { index, idBan ->
                conn.prepare("UPDATE danh_sach_san SET stt = ? WHERE id_ban = ?").use { stmt ->
                    stmt.bindLong(1, index.toLong())
                    stmt.bindLong(2, idBan)
                    stmt.step()
                }
            }
            conn.execSQL("COMMIT;")
            checkpointInternal(conn)
            true
        } catch (ex: Exception) {
            runCatching { conn.execSQL("ROLLBACK;") }
            KitLog.e("LocalSqliteService", "Lỗi updateSanOrder", ex)
            false
        }
    }

    suspend fun moSan(
        idBan: Long,
        tenKhach: String,
        sdt: String,
        gioBd: String = "",
        actorUsername: String = "",
        actorName: String = ""
    ): Long = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.MO_BAN_GOI_MON)
        }
        refreshTodayPaidCacheInternal(conn)
        com.kitsoft.quanlysan.license.LicenseManager.ensureCanProcessSale(cachedTodayPaidSummary.third)
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val newHdonId = nowMs
        val cleanGio = gioBd.ifBlank { currentTimeHHmm() }

        var tenBan = "Bàn $idBan"
        var donGiaGio = 0L
        var isMangVe = 0
        var idMonMdinh = 0L
        var tenMonMdinh = ""
        conn.prepare("SELECT ten_ban, don_gia_gio, is_mangve, COALESCE(id_mon_mdinh, 0), COALESCE(ten_mon_mdinh, '') FROM danh_sach_san WHERE id_ban = ?").use { stmt ->
            stmt.bindLong(1, idBan)
            if (stmt.step()) {
                tenBan = stmt.getText(0)
                donGiaGio = stmt.getLong(1)
                isMangVe = stmt.getLong(2).toInt()
                idMonMdinh = stmt.getLong(3)
                tenMonMdinh = stmt.getText(4)
            }
        }

        val defaultMon = resolveDefaultMonInternal(conn, idMonMdinh, tenMonMdinh)
        val hourlyCalc = computeEffectiveTienGioInternal(
            conn = conn,
            donGiaGioSan = donGiaGio,
            idMonMdinh = idMonMdinh,
            tenMonMdinh = tenMonMdinh,
            moLucMs = nowMs,
            tgBatDau = cleanGio,
            soPhutChoi = 1L,
            isActiveSession = true
        )
        val initialTienGio = hourlyCalc.tienGio
        val autoNormalDefaultMon = defaultMon?.takeIf { !it.isTinhGio }
        val initialSoLuongMon = if (autoNormalDefaultMon != null) 1L else 0L
        val initialTienDichVu = autoNormalDefaultMon?.donGia?.coerceAtLeast(0L) ?: 0L
        val initialTamTinh = (initialTienGio + initialTienDichVu).coerceAtLeast(0L)

        val defaultGuest = when {
            tenKhach.isNotBlank() -> tenKhach
            isMangVe == 1 -> if (AppConfig.isShopMode) "Khách mua lẻ" else "Khách mang về"
            !hourlyCalc.isHourly -> "Khách $tenBan"
            else -> "Khách chơi"
        }

        conn.prepare(
            """
            UPDATE danh_sach_san
            SET tinh_trang = 'DANG_THUE',
                id_hdon_hien_tai = ?,
                khach_dang_thue = ?,
                sdt_khach = ?,
                tg_bat_dau = ?,
                mo_luc_ms = ?,
                thoi_gian_da_choi = '0h 01m',
                so_luong_mon = ?,
                tong_tien_tam_tinh = ?,
                da_tam_thu = 0,
                da_chot_tinh_tien = 0
            WHERE id_ban = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.bindLong(1, newHdonId)
            stmt.bindText(2, defaultGuest)
            stmt.bindText(3, sdt)
            stmt.bindText(4, cleanGio)
            stmt.bindLong(5, nowMs)
            stmt.bindLong(6, initialSoLuongMon)
            stmt.bindLong(7, initialTamTinh)
            stmt.bindLong(8, idBan)
            stmt.step()
        }

        conn.prepare(
            """
            INSERT INTO hoa_don (
                id_hdon, id_ban, ten_ban, ngay_dat, gio_bat_dau, gio_ket_thuc,
                ten_khach, sdt, tien_gio, tien_dich_vu, tong_tien, ghi_chu, tinh_trang, created_at, paid_at,
                da_tam_thu, da_chot_tinh_tien, nguoi_mo, id_mon_gio
            ) VALUES (?, ?, ?, ?, ?, '', ?, ?, ?, ?, ?, 'Phục vụ tại máy SQLite', 'DANG_PHUC_VU', ?, 0, 0, 0, ?, ?)
            """.trimIndent()
        ).use { stmt ->
            stmt.bindLong(1, newHdonId)
            stmt.bindLong(2, idBan)
            stmt.bindText(3, tenBan)
            stmt.bindText(4, currentDateDdMmYyyy())
            stmt.bindText(5, cleanGio)
            stmt.bindText(6, defaultGuest)
            stmt.bindText(7, sdt)
            stmt.bindLong(8, initialTienGio)
            stmt.bindLong(9, initialTienDichVu)
            stmt.bindLong(10, initialTamTinh)
            stmt.bindLong(11, nowMs)
            stmt.bindText(12, actorName)
            stmt.bindLong(13, hourlyCalc.idMonTinhGio)
            stmt.step()
        }

        // Nếu món mặc định là món dịch vụ/hàng hóa thông thường (không phải món tính giờ theo ca), tự động thêm 1 phần vào hóa đơn
        if (autoNormalDefaultMon != null) {
            val idHdct = nextHdctIdInternal(conn)
            conn.prepare(
                """
                INSERT OR REPLACE INTO chi_tiet_mon (
                    id_hdct, id_hdon, id_ban, id_food, ten_food, dvi_tinh, don_gia, so_luong, thanh_tien, ghi_chu, gia_von_luc_ban, is_kmai, id_kmai, ptram_kmai
                ) VALUES (?, ?, ?, ?, ?, ?, ?, 1.0, ?, 'Món mặc định khi mở bàn', ?, 0, 0, 0)
                """.trimIndent()
            ).use { stmt ->
                stmt.bindLong(1, idHdct)
                stmt.bindLong(2, newHdonId)
                stmt.bindLong(3, idBan)
                stmt.bindLong(4, autoNormalDefaultMon.idFood)
                stmt.bindText(5, autoNormalDefaultMon.tenFood)
                stmt.bindText(6, autoNormalDefaultMon.dviTinh)
                stmt.bindLong(7, autoNormalDefaultMon.donGia)
                stmt.bindLong(8, autoNormalDefaultMon.donGia)
                stmt.bindLong(9, autoNormalDefaultMon.giaVon)
                stmt.step()
            }
        }

        newHdonId
    }

    /** Kiểm tra tồn kho khả dụng khi thêm/tăng số lượng mặt hàng trong mô hình Shop (không cho bán khi hết hàng) */
    private fun verifyShopStockAvailableInternal(
        conn: SQLiteConnection,
        idFood: Long,
        desiredQtyInCurrentHdon: Double,
        currentHdonId: Long
    ): Long {
        var tenFood = ""
        var dvt = ""
        var giaVon = 0L
        var slTon = 0.0
        var quanLyTon = 1
        var found = false
        conn.prepare("SELECT ten_food, dvi_tinh, gia_von, sl_ton, quan_ly_ton FROM mon_dich_vu WHERE id_food = ?").use { st ->
            st.bindLong(1, idFood)
            if (st.step()) {
                found = true
                tenFood = st.getText(0)
                dvt = st.getText(1)
                giaVon = st.getLong(2)
                slTon = st.getDouble(3)
                quanLyTon = st.getLong(4).toInt()
            }
        }
        if (!found) return 0L
        if (quanLyTon != 0 &&
            com.kitsoft.quanlysan.config.OperatingMode.demTon &&
            com.kitsoft.quanlysan.config.OperatingMode.chanBanHetHang &&
            LocalKhoService.isDirectStockItemInternal(conn, idFood)
        ) {
            if (slTon <= 0.0) {
                throw Exception("Mặt hàng '$tenFood' đã HẾT HÀNG (Tồn kho: 0), không thể bán!")
            }
            var reservedOther = 0.0
            conn.prepare(
                """
                SELECT COALESCE(SUM(ct.so_luong), 0)
                FROM chi_tiet_mon ct
                INNER JOIN danh_sach_san s ON s.id_hdon_hien_tai = ct.id_hdon
                WHERE s.tinh_trang = 'DANG_THUE' AND ct.id_food = ? AND ct.id_hdon != ? AND COALESCE(ct.is_kmai, 0) = 0 AND COALESCE(ct.id_nvien_huy, 0) = 0
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, idFood)
                st.bindLong(2, currentHdonId)
                if (st.step()) reservedOther = st.getDouble(0)
            }
            val available = (slTon - reservedOther).coerceAtLeast(0.0)
            if (desiredQtyInCurrentHdon > available + 1e-6) {
                val noteOther = if (reservedOther > 0.0) " (đang giữ ${formatSo(reservedOther)} ở đơn khác)" else ""
                throw Exception(
                    "Không đủ tồn kho cho '$tenFood'! Tồn kho: ${formatSo(slTon)} $dvt$noteOther • Có thể bán tối đa: ${formatSo(available)} $dvt."
                )
            }
        }
        return giaVon
    }

    /**
     * Quy tắc toàn vẹn dữ liệu bắt buộc: Mọi thao tác thêm món, đổi số lượng hoặc sửa giá món
     * chỉ được phép thực hiện trên bàn/đơn ĐANG MỞ ('DANG_THUE') gắn với hóa đơn 'DANG_PHUC_VU' hợp lệ.
     * Tuyệt đối không tự mở bàn ngầm và không tự bịa mã hóa đơn (id_hdon = id_ban / timestamp).
     */
    private fun requireActiveInvoiceForOrderMutationInternal(
        conn: SQLiteConnection,
        idBan: Long,
        idHdon: Long
    ): Pair<Long, Long> {
        var resolvedBan = idBan
        var resolvedHdon = idHdon
        val unitLabel = com.kitsoft.quanlysan.theme.ThemePreferences.tenDonViThuong

        if (resolvedBan > 0L) {
            var foundBan = false
            var tenBan = ""
            var tinhTrangBan = ""
            var activeHdon = 0L
            conn.prepare("SELECT ten_ban, tinh_trang, id_hdon_hien_tai FROM danh_sach_san WHERE id_ban = ?").use { stmt ->
                stmt.bindLong(1, resolvedBan)
                if (stmt.step()) {
                    foundBan = true
                    tenBan = stmt.getText(0)
                    tinhTrangBan = stmt.getText(1)
                    activeHdon = stmt.getLong(2)
                }
            }
            if (!foundBan) {
                throw IllegalStateException("Không tìm thấy $unitLabel (#$resolvedBan)!")
            }
            if (tinhTrangBan != "DANG_THUE" || activeHdon <= 0L) {
                throw IllegalStateException("$tenBan chưa mở! Vui lòng bấm nút 'Mở $unitLabel' trước khi chọn hoặc sửa món.")
            }
            if (resolvedHdon > 0L && resolvedHdon != activeHdon) {
                throw IllegalStateException("Hóa đơn #$resolvedHdon không khớp phiên đang mở của $tenBan — vui lòng tải lại dữ liệu!")
            }
            resolvedHdon = activeHdon
        } else if (resolvedHdon <= 0L) {
            throw IllegalStateException("Chưa mở $unitLabel (chưa có hóa đơn hợp lệ) — không thể chọn hoặc sửa món!")
        }

        var foundHdon = false
        var tinhTrangHdon = ""
        var hdonBanId = 0L
        conn.prepare("SELECT id_ban, tinh_trang FROM hoa_don WHERE id_hdon = ?").use { stmt ->
            stmt.bindLong(1, resolvedHdon)
            if (stmt.step()) {
                foundHdon = true
                hdonBanId = stmt.getLong(0)
                tinhTrangHdon = stmt.getText(1)
            }
        }
        if (!foundHdon || tinhTrangHdon != "DANG_PHUC_VU") {
            throw IllegalStateException("Hóa đơn chưa được mở hoặc đã đóng — không thể chọn hoặc sửa món!")
        }
        if (resolvedBan <= 0L && hdonBanId > 0L) {
            resolvedBan = hdonBanId
        }
        return resolvedBan to resolvedHdon
    }

    suspend fun themMon(
        idHdon: Long,
        idFood: Long,
        tenFood: String,
        dviTinh: String,
        donGia: Long,
        soLuong: Int,
        idBan: Long = 0L,
        ghiChu: String = "",
        actorUsername: String = "",
        soLuongDouble: Double = soLuong.toDouble()
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.MO_BAN_GOI_MON)
        }
        val effectiveQty = if (soLuongDouble > 0.0) soLuongDouble else soLuong.toDouble()
        if (effectiveQty <= 0.0) {
            throw Exception("Số lượng món phải lớn hơn 0!")
        }
        if (donGia < 0L) {
            throw Exception("Đơn giá không được âm!")
        }
        val (realBan, realHdon) = requireActiveInvoiceForOrderMutationInternal(conn, idBan, idHdon)

        // Chỉ gộp dòng cùng món VÀ cùng đơn giá để không ghi đè giá của món Giá động
        val activeKmId = getActiveKmIdOnHdonInternal(conn, realHdon)
        var existingIdHdct = 0L
        var existingQty = 0.0
        var totalFoodQtyOnHdon = 0.0
        conn.prepare("SELECT id_hdct, so_luong, don_gia FROM chi_tiet_mon WHERE id_hdon = ? AND id_food = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
            stmt.bindLong(1, realHdon)
            stmt.bindLong(2, idFood)
            while (stmt.step()) {
                val rQty = stmt.getDouble(1)
                totalFoodQtyOnHdon += rQty
                if (existingIdHdct <= 0L && stmt.getLong(2) == donGia) {
                    existingIdHdct = stmt.getLong(0)
                    existingQty = rQty
                }
            }
        }

        val targetQty = existingQty + effectiveQty
        val giaVonLucBan = verifyShopStockAvailableInternal(conn, idFood, totalFoodQtyOnHdon + effectiveQty, realHdon)

        if (existingIdHdct > 0L) {
            val newThanhTien = (targetQty * donGia).roundToLong()
            conn.prepare("UPDATE chi_tiet_mon SET so_luong = ?, don_gia = ?, thanh_tien = ?, gia_von_luc_ban = ? WHERE id_hdct = ?").use { stmt ->
                stmt.bindDouble(1, targetQty)
                stmt.bindLong(2, donGia)
                stmt.bindLong(3, newThanhTien)
                stmt.bindLong(4, giaVonLucBan)
                stmt.bindLong(5, existingIdHdct)
                stmt.step()
            }
        } else {
            val idHdct = nextHdctIdInternal(conn)
            val thanhTien = (effectiveQty * donGia).roundToLong()
            conn.prepare(
                """
                INSERT OR REPLACE INTO chi_tiet_mon (
                    id_hdct, id_hdon, id_ban, id_food, ten_food, dvi_tinh, don_gia, so_luong, thanh_tien, ghi_chu, gia_von_luc_ban, is_kmai, id_kmai, ptram_kmai
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 0)
                """.trimIndent()
            ).use { stmt ->
                stmt.bindLong(1, idHdct)
                stmt.bindLong(2, realHdon)
                stmt.bindLong(3, realBan)
                stmt.bindLong(4, idFood)
                stmt.bindText(5, tenFood)
                stmt.bindText(6, dviTinh)
                stmt.bindLong(7, donGia)
                stmt.bindDouble(8, effectiveQty)
                stmt.bindLong(9, thanhTien)
                stmt.bindText(10, ghiChu)
                stmt.bindLong(11, giaVonLucBan)
                stmt.step()
            }
        }

        if (realHdon > 0L) {
            rebuildCurrentKhuyenMaiOnHdonInternal(conn, realHdon, realBan, strictValidate = false)
        }

        if (realBan > 0L) {
            conn.prepare("UPDATE danh_sach_san SET da_chot_tinh_tien = 0 WHERE id_ban = ?").use { s ->
                s.bindLong(1, realBan)
                s.step()
            }
            if (realHdon > 0L) {
                conn.prepare("UPDATE hoa_don SET da_chot_tinh_tien = 0 WHERE id_hdon = ?").use { s ->
                    s.bindLong(1, realHdon)
                    s.step()
                }
            }
            recalculateSanSummaryInternal(conn, realBan, realHdon)
        }
        // Ghi nhận thời hạn bảo hành tại thời điểm bán (phục vụ tra cứu bảo hành theo hóa đơn)
        runCatching {
            conn.prepare(
                "UPDATE chi_tiet_mon SET bao_hanh_thang = COALESCE((SELECT bao_hanh_thang FROM mon_dich_vu WHERE id_food = ?), 0) WHERE id_hdon = ? AND id_food = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0"
            ).use { s ->
                s.bindLong(1, idFood)
                s.bindLong(2, realHdon)
                s.bindLong(3, idFood)
                s.step()
            }
        }
        true
    }

    suspend fun getChiTietSan(idBan: Long): ChiTietSanResponse = dbMutex.withLock {
        val conn = getOrOpenConnection()
        getChiTietSanInternal(conn, idBan)
    }

    private fun getChiTietSanInternal(conn: SQLiteConnection, idBan: Long): ChiTietSanResponse {
        var san: D_FOOD_BAN? = null
        var moLucMs = 0L

        conn.prepare(
            """
            SELECT id_ban, ten_ban, loai_san, don_gia_gio, tinh_trang, id_hdon_hien_tai,
                   khach_dang_thue, sdt_khach, tg_bat_dau, mo_luc_ms, thoi_gian_da_choi,
                   so_luong_mon, tong_tien_tam_tinh, ten_kvuc, id_mon_mdinh, ten_mon_mdinh,
                   is_mangve, stt, kich_thuoc, so_cho, vi_tri, ghi_chu, da_tam_thu, da_chot_tinh_tien
            FROM danh_sach_san WHERE id_ban = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.bindLong(1, idBan)
            if (stmt.step()) {
                val pair = readSanRow(stmt)
                san = pair.first
                moLucMs = pair.second
            }
        }

        val currentSan = san ?: D_FOOD_BAN(idBan = idBan)
        val idHdon = currentSan.idHdonHienTai

        val items = mutableListOf<D_FOOD_HDON_CTIET>()
        val sql = if (idHdon > 0L) {
            """
            SELECT id_hdct, id_hdon, id_food, ten_food, dvi_tinh, don_gia, so_luong, thanh_tien, ghi_chu,
                   COALESCE(is_kmai, 0), COALESCE(id_kmai, 0), COALESCE(ptram_kmai, 0)
            FROM chi_tiet_mon
            WHERE id_hdon = ? AND COALESCE(id_nvien_huy, 0) = 0
            ORDER BY COALESCE(is_kmai, 0) ASC, id_hdct ASC
            """.trimIndent()
        } else {
            """
            SELECT id_hdct, id_hdon, id_food, ten_food, dvi_tinh, don_gia, so_luong, thanh_tien, ghi_chu,
                   COALESCE(is_kmai, 0), COALESCE(id_kmai, 0), COALESCE(ptram_kmai, 0)
            FROM chi_tiet_mon
            WHERE id_ban = ? AND id_hdon = 0 AND COALESCE(id_nvien_huy, 0) = 0
            ORDER BY COALESCE(is_kmai, 0) ASC, id_hdct ASC
            """.trimIndent()
        }
        val bindKey = if (idHdon > 0L) idHdon else idBan

        conn.prepare(sql).use { stmt ->
            stmt.bindLong(1, bindKey)
            while (stmt.step()) {
                items.add(
                    D_FOOD_HDON_CTIET(
                        idHdct = stmt.getLong(0),
                        idHdon = stmt.getLong(1),
                        idFood = stmt.getLong(2),
                        tenFood = stmt.getText(3),
                        dviTinh = stmt.getText(4),
                        donGia = stmt.getLong(5),
                        soLuong = stmt.getDouble(6),
                        thanhTienDb = stmt.getLong(7),
                        ghiChu = stmt.getText(8),
                        isKmai = stmt.getLong(9).toInt(),
                        idKmai = stmt.getLong(10),
                        ptramKmai = stmt.getDouble(11)
                    )
                )
            }
        }

        val tamThuList = mutableListOf<D_PHIEU_THU>()
        var daChot = currentSan.daChotTinhTien
        var nguoiTinhTien = ""
        var idKmaiDb = 0L
        var tenKmDb = ""
        if (idHdon > 0L) {
            conn.prepare(
                """
                SELECT id_phieu_thu, id_hdon, id_ban, ten_ban, loai_thu, so_tien, hinh_thuc,
                       id_nhanvien, tai_khoan_nv, ten_nhanvien, ghi_chu, ngay, created_at, da_ban_giao, id_ban_giao
                FROM phieu_thu
                WHERE id_hdon = ? AND loai_thu = 'TAM_THU'
                ORDER BY id_phieu_thu ASC
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, idHdon)
                while (st.step()) {
                    tamThuList.add(readPhieuThuRow(st))
                }
            }
            conn.prepare(
                "SELECT da_chot_tinh_tien, nguoi_tinh_tien, COALESCE(id_kmai, 0), COALESCE(ten_khuyen_mai, '') FROM hoa_don WHERE id_hdon = ?"
            ).use { st ->
                st.bindLong(1, idHdon)
                if (st.step()) {
                    daChot = maxOf(daChot, st.getLong(0).toInt())
                    nguoiTinhTien = st.getText(1)
                    idKmaiDb = st.getLong(2)
                    tenKmDb = st.getText(3)
                }
            }
        }

        val soPhut = if (currentSan.tinhTrangStr == "DANG_THUE") {
            computeElapsedMinutes(moLucMs, currentSan.tgBatDau)
        } else 0L
        val hourlyCalc = computeEffectiveTienGioInternal(
            conn = conn,
            donGiaGioSan = currentSan.donGiaGio,
            idMonMdinh = currentSan.idMonMdinh,
            tenMonMdinh = currentSan.monMacDinh,
            moLucMs = moLucMs,
            tgBatDau = currentSan.tgBatDau,
            soPhutChoi = soPhut,
            isActiveSession = currentSan.tinhTrangStr == "DANG_THUE"
        )
        val tienGio = hourlyCalc.tienGio
        val tienDichVuGoc = items.filter { !it.isKhuyenMaiLine }.sumOf { it.thanhTien }
        val giamGiaKmRaw = items.filter { it.isKhuyenMaiLine }.sumOf { -it.thanhTien }.coerceAtLeast(0L)
        val tongTruocGiam = tienGio + tienDichVuGoc
        val giamGiaKm = giamGiaKmRaw.coerceIn(0L, tongTruocGiam)
        val tienDichVu = (tienDichVuGoc - giamGiaKm).coerceAtLeast(0L)
        val tongTien = (tongTruocGiam - giamGiaKm).coerceAtLeast(0L)
        val daTamThu = tamThuList.sumOf { it.soTien }
        val conPhaiThu = (tongTien - daTamThu).coerceAtLeast(0L)
        val resolvedKmIds = if (idHdon > 0L) getActiveKmIdsOnHdonInternal(conn, idHdon) else emptyList()
        val resolvedIdKm = resolvedKmIds.firstOrNull()
            ?: if (idKmaiDb > 0L) idKmaiDb else (items.firstOrNull { it.isKhuyenMaiLine }?.idKmai ?: 0L)
        val resolvedTenKm = tenKmDb.ifBlank {
            items.filter { it.isKhuyenMaiLine }.mapNotNull { it.ghiChu.takeIf { s -> s.isNotBlank() } }.distinct().joinToString(" + ")
        }

        return ChiTietSanResponse(
            san = currentSan.copy(daTamThu = daTamThu, daChotTinhTien = daChot),
            chiTietMon = items,
            soPhutChoi = soPhut,
            tienGio = tienGio,
            tienDichVu = tienDichVu,
            tongTien = tongTien,
            daTamThu = daTamThu,
            conPhaiThu = conPhaiThu,
            daChotTinhTien = daChot,
            nguoiTinhTien = nguoiTinhTien,
            danhSachTamThu = tamThuList,
            idKmai = resolvedIdKm,
            appliedKmIds = resolvedKmIds.ifEmpty { if (resolvedIdKm > 0L) listOf(resolvedIdKm) else emptyList() },
            tenKhuyenMai = resolvedTenKm,
            tienDichVuGoc = tienDichVuGoc,
            giamGiaKm = giamGiaKm,
            idMonTinhGio = hourlyCalc.idMonTinhGio,
            tenMonTinhGio = hourlyCalc.tenMonTinhGio,
            moTaTienGio = hourlyCalc.moTaTienGio
        )
    }

    suspend fun thayDoiSoLuong(
        idHdCt: Long,
        idHdon: Long,
        delta: Int,
        thanhTien: Long = 0,
        idBan: Long = 0L,
        idFood: Long = 0L,
        newSoLuong: Double = -1.0,
        donGia: Long = -1L,
        actorUsername: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        var lookupBan = idBan
        var lookupHdon = idHdon
        if (lookupBan <= 0L && lookupHdon <= 0L && idHdCt > 0L) {
            conn.prepare("SELECT id_ban, id_hdon FROM chi_tiet_mon WHERE id_hdct = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
                stmt.bindLong(1, idHdCt)
                if (stmt.step()) {
                    lookupBan = stmt.getLong(0)
                    lookupHdon = stmt.getLong(1)
                }
            }
        }
        val (resolvedBan, realHdon) = requireActiveInvoiceForOrderMutationInternal(conn, lookupBan, lookupHdon)
        val activeKmId = getActiveKmIdOnHdonInternal(conn, realHdon)

        var targetIdHdct = idHdCt
        var currentQty = 0.0
        var existingDonGia = 0L
        var resolvedFoodId = idFood

        if (resolvedFoodId > 0L && realHdon > 0L) {
            conn.prepare("SELECT id_hdct, so_luong, don_gia FROM chi_tiet_mon WHERE id_hdon = ? AND id_food = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
                stmt.bindLong(1, realHdon)
                stmt.bindLong(2, resolvedFoodId)
                if (stmt.step()) {
                    targetIdHdct = stmt.getLong(0)
                    currentQty = stmt.getDouble(1)
                    existingDonGia = stmt.getLong(2)
                }
            }
        }
        if (existingDonGia == 0L && targetIdHdct > 0L) {
            conn.prepare("SELECT so_luong, don_gia, id_food FROM chi_tiet_mon WHERE id_hdct = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
                stmt.bindLong(1, targetIdHdct)
                if (stmt.step()) {
                    currentQty = stmt.getDouble(0)
                    existingDonGia = stmt.getLong(1)
                    if (resolvedFoodId <= 0L) resolvedFoodId = stmt.getLong(2)
                }
            }
        }

        val effectiveDonGia = if (donGia >= 0L) donGia else existingDonGia
        val finalQty = if (newSoLuong >= 0.0) newSoLuong else (currentQty + delta)
        if (actorUsername.isNotBlank()) {
            if (finalQty < currentQty) {
                requirePermissionInternal(conn, actorUsername, StaffPermission.GIAM_XOA_MON)
            } else {
                requirePermissionInternal(conn, actorUsername, StaffPermission.MO_BAN_GOI_MON)
            }
        }

        if (finalQty <= 0.0) {
            if (resolvedFoodId > 0L && realHdon > 0L) {
                conn.prepare("DELETE FROM chi_tiet_mon WHERE id_hdon = ? AND id_food = ? AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
                    stmt.bindLong(1, realHdon)
                    stmt.bindLong(2, resolvedFoodId)
                    stmt.step()
                }
            } else if (targetIdHdct > 0L) {
                conn.prepare("DELETE FROM chi_tiet_mon WHERE id_hdct = ? AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
                    stmt.bindLong(1, targetIdHdct)
                    stmt.step()
                }
            }
        } else {
            if (finalQty > currentQty && resolvedFoodId > 0L) {
                verifyShopStockAvailableInternal(conn, resolvedFoodId, finalQty, realHdon)
            }
            val calcThanhTien = (effectiveDonGia * finalQty).roundToLong()
            conn.prepare("UPDATE chi_tiet_mon SET so_luong = ?, don_gia = ?, thanh_tien = ? WHERE id_hdct = ?").use { stmt ->
                stmt.bindDouble(1, finalQty)
                stmt.bindLong(2, effectiveDonGia)
                stmt.bindLong(3, calcThanhTien)
                stmt.bindLong(4, targetIdHdct)
                stmt.step()
            }
        }

        if (realHdon > 0L) {
            rebuildCurrentKhuyenMaiOnHdonInternal(conn, realHdon, resolvedBan, strictValidate = false)
        }

        if (resolvedBan > 0L) {
            conn.prepare("UPDATE danh_sach_san SET da_chot_tinh_tien = 0 WHERE id_ban = ?").use { s ->
                s.bindLong(1, resolvedBan)
                s.step()
            }
            if (realHdon > 0L) {
                conn.prepare("UPDATE hoa_don SET da_chot_tinh_tien = 0 WHERE id_hdon = ?").use { s ->
                    s.bindLong(1, realHdon)
                    s.step()
                }
            }
            recalculateSanSummaryInternal(conn, resolvedBan, realHdon)
        }
        true
    }

    suspend fun capNhatGiaMon(
        idHdCt: Long,
        idHdon: Long,
        donGia: Long,
        idBan: Long = 0L,
        idFood: Long = 0L,
        actorUsername: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.MO_BAN_GOI_MON)
        }
        val cleanGia = donGia.coerceAtLeast(0L)
        var lookupBan = idBan
        var lookupHdon = idHdon
        if (lookupBan <= 0L && lookupHdon <= 0L && idHdCt > 0L) {
            conn.prepare("SELECT id_ban, id_hdon FROM chi_tiet_mon WHERE id_hdct = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
                stmt.bindLong(1, idHdCt)
                if (stmt.step()) {
                    lookupBan = stmt.getLong(0)
                    lookupHdon = stmt.getLong(1)
                }
            }
        }
        val (resolvedBan, realHdon) = requireActiveInvoiceForOrderMutationInternal(conn, lookupBan, lookupHdon)
        var targetIdHdct = idHdCt
        var currentQty = 1.0
        if (idFood > 0L && realHdon > 0L) {
            conn.prepare("SELECT id_hdct, so_luong FROM chi_tiet_mon WHERE id_hdon = ? AND id_food = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
                stmt.bindLong(1, realHdon)
                stmt.bindLong(2, idFood)
                if (stmt.step()) {
                    targetIdHdct = stmt.getLong(0)
                    currentQty = stmt.getDouble(1)
                }
            }
        } else if (targetIdHdct > 0L) {
            conn.prepare("SELECT so_luong FROM chi_tiet_mon WHERE id_hdct = ? AND id_hdon = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
                stmt.bindLong(1, targetIdHdct)
                stmt.bindLong(2, realHdon)
                if (stmt.step()) {
                    currentQty = stmt.getDouble(0)
                }
            }
        }
        if (targetIdHdct <= 0L) return@withLock false

        val newThanhTien = (cleanGia * currentQty).roundToLong()
        conn.prepare("UPDATE chi_tiet_mon SET don_gia = ?, thanh_tien = ? WHERE id_hdct = ?").use { stmt ->
            stmt.bindLong(1, cleanGia)
            stmt.bindLong(2, newThanhTien)
            stmt.bindLong(3, targetIdHdct)
            stmt.step()
        }

        val activeKmId = getActiveKmIdOnHdonInternal(conn, realHdon)
        if (realHdon > 0L) {
            rebuildCurrentKhuyenMaiOnHdonInternal(conn, realHdon, resolvedBan, strictValidate = false)
        }
        if (resolvedBan > 0L) {
            conn.prepare("UPDATE danh_sach_san SET da_chot_tinh_tien = 0 WHERE id_ban = ?").use { s ->
                s.bindLong(1, resolvedBan)
                s.step()
            }
            if (realHdon > 0L) {
                conn.prepare("UPDATE hoa_don SET da_chot_tinh_tien = 0 WHERE id_hdon = ?").use { s ->
                    s.bindLong(1, realHdon)
                    s.step()
                }
            }
            recalculateSanSummaryInternal(conn, resolvedBan, realHdon)
        }
        true
    }

    suspend fun xoaMon(
        idHdCt: Long,
        idHdon: Long,
        idBan: Long = 0L,
        idFood: Long = 0L,
        actorUsername: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.GIAM_XOA_MON)
        }
        var realHdon = idHdon
        if (realHdon <= 0L && idBan > 0L) {
            conn.prepare("SELECT id_hdon_hien_tai FROM danh_sach_san WHERE id_ban = ?").use { stmt ->
                stmt.bindLong(1, idBan)
                if (stmt.step()) realHdon = stmt.getLong(0)
            }
        }
        val activeKmId = getActiveKmIdOnHdonInternal(conn, realHdon)
        var deletedWasKmLine = false
        if (idHdCt > 0L) {
            conn.prepare("SELECT COALESCE(is_kmai, 0) FROM chi_tiet_mon WHERE id_hdct = ?").use { st ->
                st.bindLong(1, idHdCt)
                if (st.step() && st.getLong(0).toInt() != 0) deletedWasKmLine = true
            }
        }

        if (!deletedWasKmLine && idFood > 0L && realHdon > 0L) {
            conn.prepare("DELETE FROM chi_tiet_mon WHERE id_hdon = ? AND id_food = ? AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
                stmt.bindLong(1, realHdon)
                stmt.bindLong(2, idFood)
                stmt.step()
            }
            if (realHdon > 0L) {
                rebuildCurrentKhuyenMaiOnHdonInternal(conn, realHdon, idBan, strictValidate = false)
            }
        } else {
            conn.prepare("DELETE FROM chi_tiet_mon WHERE id_hdct = ? AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
                stmt.bindLong(1, idHdCt)
                stmt.step()
            }
            if (deletedWasKmLine && realHdon > 0L) {
                val remainByKm = linkedMapOf<Long, Pair<String, Long>>()
                conn.prepare(
                    """
                    SELECT COALESCE(id_kmai, 0), COALESCE(ghi_chu, ''), COALESCE(SUM(-thanh_tien), 0)
                    FROM chi_tiet_mon
                    WHERE id_hdon = ? AND COALESCE(is_kmai, 0) = 1 AND COALESCE(id_nvien_huy, 0) = 0
                    GROUP BY COALESCE(id_kmai, 0), COALESCE(ghi_chu, '')
                    """.trimIndent()
                ).use { st ->
                    st.bindLong(1, realHdon)
                    while (st.step()) {
                        val kId = st.getLong(0)
                        val kName = st.getText(1)
                        val kSum = st.getLong(2).coerceAtLeast(0L)
                        if (kSum > 0L) {
                            val prev = remainByKm[kId]
                            remainByKm[kId] = (prev?.first?.ifBlank { kName } ?: kName) to ((prev?.second ?: 0L) + kSum)
                        }
                    }
                }
                conn.prepare("DELETE FROM hoa_don_khuyen_mai WHERE id_hdon = ?").use { st ->
                    st.bindLong(1, realHdon)
                    st.step()
                }
                val remainGiam = remainByKm.values.sumOf { it.second }
                if (remainGiam <= 0L) {
                    conn.prepare("UPDATE hoa_don SET id_kmai = 0, giam_gia = 0, ten_khuyen_mai = '' WHERE id_hdon = ?").use { st ->
                        st.bindLong(1, realHdon)
                        st.step()
                    }
                } else {
                    remainByKm.entries.forEachIndexed { idx, (kId, pair) ->
                        if (kId > 0L) {
                            conn.prepare(
                                "INSERT OR REPLACE INTO hoa_don_khuyen_mai (id_hdon, id_km, tang, ten_km, so_tien_giam) VALUES (?, ?, ?, ?, ?)"
                            ).use { st ->
                                st.bindLong(1, realHdon)
                                st.bindLong(2, kId)
                                st.bindLong(3, (idx + 1).toLong())
                                st.bindText(4, pair.first)
                                st.bindLong(5, pair.second)
                                st.step()
                            }
                        }
                    }
                    val firstId = remainByKm.keys.firstOrNull { it > 0L } ?: 0L
                    val combinedNames = remainByKm.values.map { it.first }.filter { it.isNotBlank() }.distinct().joinToString(" + ")
                    conn.prepare("UPDATE hoa_don SET id_kmai = ?, giam_gia = ?, ten_khuyen_mai = ? WHERE id_hdon = ?").use { st ->
                        st.bindLong(1, firstId)
                        st.bindLong(2, remainGiam)
                        st.bindText(3, combinedNames)
                        st.bindLong(4, realHdon)
                        st.step()
                    }
                }
            } else if (realHdon > 0L) {
                rebuildCurrentKhuyenMaiOnHdonInternal(conn, realHdon, idBan, strictValidate = false)
            }
        }

        if (idBan > 0L) {
            conn.prepare("UPDATE danh_sach_san SET da_chot_tinh_tien = 0 WHERE id_ban = ?").use { s ->
                s.bindLong(1, idBan)
                s.step()
            }
            if (realHdon > 0L) {
                conn.prepare("UPDATE hoa_don SET da_chot_tinh_tien = 0 WHERE id_hdon = ?").use { s ->
                    s.bindLong(1, realHdon)
                    s.step()
                }
            }
            recalculateSanSummaryInternal(conn, idBan, realHdon)
        }
        true
    }

    /**
     * Hủy món đã chọn tại thời điểm ĐÃ CHỐT TÍNH TIỀN (nhưng CHƯA THU TIỀN):
     *  - Bắt buộc nhập lý do hủy (nhầm món, dư món, sai số lượng...).
     *  - Hỗ trợ hủy một phần số lượng (VD: dư 1 món trong dòng 3 món) hoặc hủy toàn bộ dòng món.
     *  - Giữ nguyên trạng thái da_chot_tinh_tien = 1 để thu ngân thu tiền tiếp hoặc hủy tiếp món sai khác.
     *  - Sau khi đã thu tiền (DA_THANH_TOAN) tuyệt đối không cho hủy nữa.
     */
    suspend fun huyMon(
        idHdCt: Long,
        idHdon: Long,
        idBan: Long = 0L,
        idFood: Long = 0L,
        lyDoHuy: String = "",
        soLuongHuy: Double = -1.0,
        actorId: Long = 0L,
        actorUsername: String = "",
        actorName: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val (nvId, nvTk, nvTen) = resolveActorInternal(conn, actorId, actorUsername, actorName)
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, nvTk, StaffPermission.GIAM_XOA_MON)
        }
        val cleanLyDo = lyDoHuy.trim()
        if (cleanLyDo.isBlank()) {
            throw Exception("Vui lòng nhập lý do hủy món (VD: gọi nhầm, dư món, sai số lượng...)!")
        }

        var realHdon = idHdon
        var daChotSan = 0
        if (idBan > 0L) {
            conn.prepare("SELECT id_hdon_hien_tai, COALESCE(da_chot_tinh_tien, 0) FROM danh_sach_san WHERE id_ban = ?").use { stmt ->
                stmt.bindLong(1, idBan)
                if (stmt.step()) {
                    if (realHdon <= 0L) realHdon = stmt.getLong(0)
                    daChotSan = stmt.getLong(1).toInt()
                }
            }
        }

        var daChotHdon = 0
        if (realHdon > 0L) {
            var tinhTrangHdon = ""
            conn.prepare("SELECT tinh_trang, COALESCE(da_chot_tinh_tien, 0) FROM hoa_don WHERE id_hdon = ?").use { st ->
                st.bindLong(1, realHdon)
                if (st.step()) {
                    tinhTrangHdon = st.getText(0)
                    daChotHdon = st.getLong(1).toInt()
                }
            }
            if (tinhTrangHdon == "DA_THANH_TOAN") {
                throw Exception("Hóa đơn đã thu tiền, không thể hủy món nữa!")
            }
        }
        if (daChotSan <= 0 && daChotHdon <= 0) {
            throw Exception("Đơn chưa chốt Tính tiền! Trước khi Tính tiền chỉ xóa/sửa món nháp bình thường.")
        }

        var targetIdHdct = 0L
        var rowBan = idBan
        var rowFood = idFood
        var rowTen = ""
        var rowDvt = ""
        var rowGia = 0L
        var rowQty = 0.0

        fun readTarget(st: SQLiteStatement) {
            targetIdHdct = st.getLong(0)
            if (rowBan <= 0L) rowBan = st.getLong(1)
            rowFood = st.getLong(2)
            rowTen = st.getText(3)
            rowDvt = st.getText(4)
            rowGia = st.getLong(5)
            rowQty = st.getDouble(6)
            if (realHdon <= 0L) realHdon = st.getLong(7)
        }

        val selectCols = "id_hdct, id_ban, id_food, ten_food, dvi_tinh, don_gia, so_luong, id_hdon"
        if (idHdCt > 0L) {
            conn.prepare(
                "SELECT $selectCols FROM chi_tiet_mon WHERE id_hdct = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0"
            ).use { st ->
                st.bindLong(1, idHdCt)
                if (st.step()) readTarget(st)
            }
        }
        if (targetIdHdct <= 0L && idFood > 0L && realHdon > 0L) {
            conn.prepare(
                "SELECT $selectCols FROM chi_tiet_mon WHERE id_hdon = ? AND id_food = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0 LIMIT 1"
            ).use { st ->
                st.bindLong(1, realHdon)
                st.bindLong(2, idFood)
                if (st.step()) readTarget(st)
            }
        }
        if (targetIdHdct <= 0L && idFood > 0L && idBan > 0L) {
            conn.prepare(
                "SELECT $selectCols FROM chi_tiet_mon WHERE id_ban = ? AND id_hdon = 0 AND id_food = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0 ORDER BY id_hdct DESC LIMIT 1"
            ).use { st ->
                st.bindLong(1, idBan)
                st.bindLong(2, idFood)
                if (st.step()) readTarget(st)
            }
        }
        if (targetIdHdct <= 0L) return@withLock false

        val nowMs = Clock.System.now().toEpochMilliseconds()
        val tgHuyStr = currentDateTimeDisplay()
        val cancelQty = if (soLuongHuy > 0.0 && soLuongHuy < rowQty - 1e-6) soLuongHuy else rowQty

        if (cancelQty < rowQty - 1e-6) {
            // Hủy một phần số lượng (VD: dòng 3 món dư 1 món -> còn 2 món trên bill, tách 1 dòng hủy lưu ID_NVIEN_HUY)
            val remainQty = (rowQty - cancelQty).coerceAtLeast(0.0)
            val remainThanhTien = (remainQty * rowGia).roundToLong()
            conn.prepare("UPDATE chi_tiet_mon SET so_luong = ?, thanh_tien = ? WHERE id_hdct = ?").use { st ->
                st.bindDouble(1, remainQty)
                st.bindLong(2, remainThanhTien)
                st.bindLong(3, targetIdHdct)
                st.step()
            }
            val cancelPk = nextHdctIdInternal(conn)
            val cancelThanhTien = (cancelQty * rowGia).roundToLong()
            conn.prepare(
                """
                INSERT INTO chi_tiet_mon (
                    id_hdct, id_hdon, id_ban, id_food, ten_food, dvi_tinh, don_gia, so_luong, thanh_tien, ghi_chu,
                    gia_von_luc_ban, is_kmai, id_kmai, ptram_kmai,
                    id_nvien_huy, ten_nvien_huy, tg_huy, huy_luc_ms, ly_do_huy
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, '', 0, 0, 0, 0, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, cancelPk)
                st.bindLong(2, realHdon)
                st.bindLong(3, rowBan)
                st.bindLong(4, rowFood)
                st.bindText(5, rowTen)
                st.bindText(6, rowDvt)
                st.bindLong(7, rowGia)
                st.bindDouble(8, cancelQty)
                st.bindLong(9, cancelThanhTien)
                st.bindLong(10, nvId)
                st.bindText(11, nvTen)
                st.bindText(12, tgHuyStr)
                st.bindLong(13, nowMs)
                st.bindText(14, cleanLyDo)
                st.step()
            }
        } else {
            conn.prepare(
                """
                UPDATE chi_tiet_mon
                SET id_nvien_huy = ?, ten_nvien_huy = ?, tg_huy = ?, huy_luc_ms = ?, ly_do_huy = ?
                WHERE id_hdct = ?
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, nvId)
                st.bindText(2, nvTen)
                st.bindText(3, tgHuyStr)
                st.bindLong(4, nowMs)
                st.bindText(5, cleanLyDo)
                st.bindLong(6, targetIdHdct)
                st.step()
            }
        }

        if (realHdon > 0L) {
            rebuildCurrentKhuyenMaiOnHdonInternal(conn, realHdon, rowBan, strictValidate = false)
        }
        if (rowBan > 0L) {
            // Giữ nguyên da_chot_tinh_tien = 1 vì đang xử lý hủy món tại bước sau khi Tính tiền
            recalculateSanSummaryInternal(conn, rowBan, realHdon)
        }
        true
    }

    /**
     * Ghi nhận hủy món trực tiếp từ giỏ Chỉ bán hàng (khi đơn đang mở chưa thu tiền):
     * Tạo dòng chi_tiet_mon đã đánh dấu ID_NVIEN_HUY để xuất hiện trong Tab Thống kê hủy món.
     */
    suspend fun ghiNhanHuyMonNhanh(
        idBan: Long,
        idHdon: Long,
        idFood: Long,
        tenFood: String,
        dviTinh: String,
        donGia: Long,
        soLuong: Double,
        lyDoHuy: String = "",
        actorId: Long = 0L,
        actorUsername: String = "",
        actorName: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val (nvId, nvTk, nvTen) = resolveActorInternal(conn, actorId, actorUsername, actorName)
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, nvTk, StaffPermission.GIAM_XOA_MON)
        }
        var realHdon = idHdon
        if (realHdon <= 0L && idBan > 0L) {
            conn.prepare("SELECT id_hdon_hien_tai FROM danh_sach_san WHERE id_ban = ?").use { stmt ->
                stmt.bindLong(1, idBan)
                if (stmt.step()) realHdon = stmt.getLong(0)
            }
        }
        val pk = nextHdctIdInternal(conn)
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val tgHuyStr = currentDateTimeDisplay()
        val thanhTien = (donGia * soLuong).roundToLong()
        conn.prepare(
            """
            INSERT INTO chi_tiet_mon (
                id_hdct, id_hdon, id_ban, id_food, ten_food, dvi_tinh, don_gia, so_luong, thanh_tien, ghi_chu,
                gia_von_luc_ban, is_kmai, id_kmai, ptram_kmai,
                id_nvien_huy, ten_nvien_huy, tg_huy, huy_luc_ms, ly_do_huy
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, '', 0, 0, 0, 0, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, pk)
            st.bindLong(2, realHdon)
            st.bindLong(3, idBan)
            st.bindLong(4, idFood)
            st.bindText(5, tenFood)
            st.bindText(6, dviTinh)
            st.bindLong(7, donGia)
            st.bindDouble(8, soLuong)
            st.bindLong(9, thanhTien)
            st.bindLong(10, nvId)
            st.bindText(11, nvTen)
            st.bindText(12, tgHuyStr)
            st.bindLong(13, nowMs)
            st.bindText(14, lyDoHuy.trim())
            st.step()
        }
        true
    }

    private fun readPhieuThuRow(st: SQLiteStatement): D_PHIEU_THU = D_PHIEU_THU(
        idPhieuThu = st.getLong(0),
        idHdon = st.getLong(1),
        idBan = st.getLong(2),
        tenBan = st.getText(3),
        loaiThu = st.getText(4),
        soTien = st.getLong(5),
        hinhThuc = st.getText(6),
        idNhanVien = st.getLong(7),
        taiKhoanNv = st.getText(8),
        tenNhanVien = st.getText(9),
        ghiChu = st.getText(10),
        ngay = st.getText(11),
        createdAt = st.getLong(12),
        daBanGiao = st.getLong(13).toInt(),
        idBanGiao = st.getLong(14),
        maThietBi = if (st.getColumnCount() > 15) st.getText(15) else "",
        tenThietBi = if (st.getColumnCount() > 16) st.getText(16) else "",
        canhBaoTb = if (st.getColumnCount() > 17) st.getText(17) else ""
    )

    private fun resolveActorInternal(
        conn: SQLiteConnection,
        actorId: Long,
        actorUsername: String,
        actorName: String
    ): Triple<Long, String, String> {
        val sessionUser = com.kitsoft.quanlysan.data.SessionManager.currentUser
        val requestedTk = actorUsername.trim().ifBlank { sessionUser?.tenDangNhap ?: "admin" }
        val fromDb = getNhanVienByUsernameInternal(conn, requestedTk)
        val resolvedTk = fromDb?.tenDangNhap?.ifBlank { requestedTk } ?: requestedTk
        val id = when {
            actorId > 0L -> actorId
            fromDb != null -> fromDb.idNhanVien
            sessionUser != null -> sessionUser.idNhanVien
            else -> 1L
        }
        val ten = actorName.trim().ifBlank { fromDb?.tenNhanVien ?: sessionUser?.tenNhanVien ?: "Quản lý" }
        return Triple(id, resolvedTk, ten)
    }

    /**
     * Tạm thu / nhận tiền cọc trên bàn/sân/đơn đang mở.
     * Ghi nhận trực tiếp vào sổ thu của nhân viên bấm thu, trừ tự động vào số tiền Còn phải thu khi thanh toán.
     */
    suspend fun tamThu(
        idBan: Long,
        soTien: Long,
        hinhThuc: String = "TIEN_MAT",
        ghiChu: String = "",
        actorId: Long = 0L,
        actorUsername: String = "",
        actorName: String = "",
        maThietBi: String = "",
        tenThietBi: String = "",
        clientIp: String = "",
        isHostDevice: Boolean = true
    ): D_PHIEU_THU = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val (nvId, nvTk, nvTen) = resolveActorInternal(conn, actorId, actorUsername, actorName)
        requirePermissionInternal(conn, nvTk, StaffPermission.TAM_THU)
        val nvRole = getNhanVienByUsernameInternal(conn, nvTk)?.loaiNhanVien.orEmpty()
        val deviceAudit = evaluateAndRecordDeviceInternal(
            conn = conn,
            rawDeviceCode = maThietBi,
            rawDeviceName = tenThietBi,
            actorUsername = nvTk,
            actorName = nvTen,
            actorRole = nvRole,
            clientIp = clientIp,
            isHostDevice = isHostDevice,
            countMismatchEvent = true,
            enforceStrictBlock = !isHostDevice
        )
        if (!com.kitsoft.quanlysan.config.OperatingMode.tamThu) {
            throw Exception("Chức năng Tạm thu / Đặt cọc đang tắt ở chế độ ${com.kitsoft.quanlysan.config.OperatingMode.cheDo.shortTitle}. Vui lòng bấm Thu tiền trực tiếp!")
        }
        if (soTien <= 0L) throw Exception("Số tiền đặt cọc / tạm thu phải lớn hơn 0 đ!")

        var idHdon = 0L
        var tenBan = ""
        var tinhTrang = ""
        var donGiaGio = 0L
        var idMonMdinh = 0L
        conn.prepare("SELECT id_hdon_hien_tai, ten_ban, tinh_trang, COALESCE(don_gia_gio, 0), COALESCE(id_mon_mdinh, 0) FROM danh_sach_san WHERE id_ban = ?").use { st ->
            st.bindLong(1, idBan)
            if (st.step()) {
                idHdon = st.getLong(0)
                tenBan = st.getText(1)
                tinhTrang = st.getText(2)
                donGiaGio = st.getLong(3)
                idMonMdinh = st.getLong(4)
            }
        }
        if (tinhTrang != "DANG_THUE" || idHdon <= 0L) {
            throw Exception("Bàn/đơn chưa được mở, không thể đặt cọc / tạm thu!")
        }
        val isHourlyTable = donGiaGio > 0L || idMonMdinh > 0L
        if (!isHourlyTable) {
            var tongDichVuGoc = 0L
            var giamGiaKm = 0L
            var existingTamThu = 0L
            conn.prepare("SELECT COALESCE(SUM(thanh_tien), 0) FROM chi_tiet_mon WHERE id_hdon = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0").use { st ->
                st.bindLong(1, idHdon)
                if (st.step()) tongDichVuGoc = st.getLong(0).coerceAtLeast(0L)
            }
            conn.prepare("SELECT COALESCE(SUM(-thanh_tien), 0) FROM chi_tiet_mon WHERE id_hdon = ? AND COALESCE(is_kmai, 0) = 1 AND COALESCE(id_nvien_huy, 0) = 0").use { st ->
                st.bindLong(1, idHdon)
                if (st.step()) giamGiaKm = st.getLong(0).coerceAtLeast(0L)
            }
            conn.prepare("SELECT COALESCE(SUM(so_tien), 0) FROM phieu_thu WHERE id_hdon = ? AND loai_thu = 'TAM_THU'").use { st ->
                st.bindLong(1, idHdon)
                if (st.step()) existingTamThu = st.getLong(0).coerceAtLeast(0L)
            }
            if (tongDichVuGoc > 0L) {
                val tongSauKm = (tongDichVuGoc - giamGiaKm).coerceAtLeast(0L)
                val conPhaiThu = (tongSauKm - existingTamThu).coerceAtLeast(0L)
                if (soTien > conPhaiThu) {
                    throw Exception("Số tiền tạm thu vượt quá số tiền còn phải thu của đơn (${groupThousands(conPhaiThu)} đ)!")
                }
            }
        }

        val nowMs = Clock.System.now().toEpochMilliseconds()
        val ngayStr = currentDateTimeDisplay()
        val cleanHt = if (hinhThuc == "CHUYEN_KHOAN") "CHUYEN_KHOAN" else "TIEN_MAT"

        var createdId = 0L
        var txCommitted = false
        conn.execSQL("BEGIN IMMEDIATE TRANSACTION;")
        try {
            conn.prepare(
                """
                INSERT INTO phieu_thu (
                    id_hdon, id_ban, ten_ban, loai_thu, so_tien, hinh_thuc,
                    id_nhanvien, tai_khoan_nv, ten_nhanvien, ghi_chu, ngay, created_at, da_ban_giao, id_ban_giao,
                    ma_thiet_bi, ten_thiet_bi, canh_bao_tb
                ) VALUES (?, ?, ?, 'TAM_THU', ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, ?, ?, ?)
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, idHdon)
                st.bindLong(2, idBan)
                st.bindText(3, tenBan)
                st.bindLong(4, soTien)
                st.bindText(5, cleanHt)
                st.bindLong(6, nvId)
                st.bindText(7, nvTk)
                st.bindText(8, nvTen)
                st.bindText(9, ghiChu.trim().ifBlank { "Tạm thu tại $tenBan" })
                st.bindText(10, ngayStr)
                st.bindLong(11, nowMs)
                st.bindText(12, deviceAudit.maThietBi)
                st.bindText(13, deviceAudit.tenThietBi)
                st.bindText(14, deviceAudit.canhBaoTb)
                st.step()
            }

            var sumTamThu = 0L
            conn.prepare("SELECT COALESCE(SUM(so_tien), 0) FROM phieu_thu WHERE id_hdon = ? AND loai_thu = 'TAM_THU'").use { st ->
                st.bindLong(1, idHdon)
                if (st.step()) sumTamThu = st.getLong(0)
            }
            conn.prepare("UPDATE danh_sach_san SET da_tam_thu = ? WHERE id_ban = ?").use { st ->
                st.bindLong(1, sumTamThu)
                st.bindLong(2, idBan)
                st.step()
            }
            conn.prepare("UPDATE hoa_don SET da_tam_thu = ? WHERE id_hdon = ?").use { st ->
                st.bindLong(1, sumTamThu)
                st.bindLong(2, idHdon)
                st.step()
            }

            conn.prepare("SELECT MAX(id_phieu_thu) FROM phieu_thu WHERE id_hdon = ?").use { st ->
                st.bindLong(1, idHdon)
                if (st.step()) createdId = st.getLong(0)
            }
            conn.execSQL("COMMIT;")
            txCommitted = true
        } catch (ex: Throwable) {
            if (!txCommitted) {
                runCatching { conn.execSQL("ROLLBACK;") }
            }
            throw ex
        }

        D_PHIEU_THU(
            idPhieuThu = createdId,
            idHdon = idHdon,
            idBan = idBan,
            tenBan = tenBan,
            loaiThu = "TAM_THU",
            soTien = soTien,
            hinhThuc = cleanHt,
            idNhanVien = nvId,
            taiKhoanNv = nvTk,
            tenNhanVien = nvTen,
            ghiChu = ghiChu.trim().ifBlank { "Tạm thu tại $tenBan" },
            ngay = ngayStr,
            createdAt = nowMs,
            maThietBi = deviceAudit.maThietBi,
            tenThietBi = deviceAudit.tenThietBi,
            canhBaoTb = deviceAudit.canhBaoTb
        )
    }

    /**
     * Chốt tính tiền / Báo bill (dành cho nhân viên có quyền TINH_TIEN kiểm bill và báo khách / báo thu ngân)
     */
    suspend fun chotTinhTien(
        idBan: Long,
        actorUsername: String = "",
        actorName: String = "",
        maThietBi: String = "",
        tenThietBi: String = "",
        clientIp: String = "",
        isHostDevice: Boolean = true
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val (_, nvTk, nvTen) = resolveActorInternal(conn, 0L, actorUsername, actorName)
        val nvObj = getNhanVienByUsernameInternal(conn, nvTk)
        if (nvObj != null && !nvObj.hasPermission(StaffPermission.TINH_TIEN) && !nvObj.hasPermission(StaffPermission.THU_TIEN)) {
            throw Exception("Tài khoản '$nvTk' không được cấp quyền Tính tiền!")
        }
        val deviceAudit = evaluateAndRecordDeviceInternal(
            conn = conn,
            rawDeviceCode = maThietBi,
            rawDeviceName = tenThietBi,
            actorUsername = nvTk,
            actorName = nvTen,
            actorRole = nvObj?.loaiNhanVien.orEmpty(),
            clientIp = clientIp,
            isHostDevice = isHostDevice,
            countMismatchEvent = true,
            enforceStrictBlock = !isHostDevice
        )

        var idHdon = 0L
        conn.prepare("SELECT id_hdon_hien_tai FROM danh_sach_san WHERE id_ban = ?").use { st ->
            st.bindLong(1, idBan)
            if (st.step()) idHdon = st.getLong(0)
        }
        var txCommitted = false
        conn.execSQL("BEGIN IMMEDIATE TRANSACTION;")
        try {
            conn.prepare("UPDATE danh_sach_san SET da_chot_tinh_tien = 1 WHERE id_ban = ?").use { st ->
                st.bindLong(1, idBan)
                st.step()
            }
            if (idHdon > 0L) {
                conn.prepare(
                    "UPDATE hoa_don SET da_chot_tinh_tien = 1, nguoi_tinh_tien = ?, ma_thiet_bi = ?, ten_thiet_bi = ?, canh_bao_tb = ? WHERE id_hdon = ?"
                ).use { st ->
                    st.bindText(1, nvTen)
                    st.bindText(2, deviceAudit.maThietBi)
                    st.bindText(3, deviceAudit.tenThietBi)
                    st.bindText(4, deviceAudit.canhBaoTb)
                    st.bindLong(5, idHdon)
                    st.step()
                }
            }
            recalculateSanSummaryInternal(conn, idBan, idHdon)
            conn.execSQL("COMMIT;")
            txCommitted = true
        } catch (ex: Throwable) {
            if (!txCommitted) {
                runCatching { conn.execSQL("ROLLBACK;") }
            }
            throw ex
        }
        true
    }

    suspend fun traSan(
        idBan: Long,
        hinhThuc: String = "TIEN_MAT",
        actorId: Long = 0L,
        actorUsername: String = "",
        actorName: String = "",
        ghiChu: String = "",
        giamGia: Long = 0L,
        tenKhuyenMai: String = "",
        idKm: Long = 0L,
        tienKhachDua: Long = 0L,
        maThietBi: String = "",
        tenThietBi: String = "",
        clientIp: String = "",
        isHostDevice: Boolean = true
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val (nvId, nvTk, nvTen) = resolveActorInternal(conn, actorId, actorUsername, actorName)
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, nvTk, StaffPermission.THU_TIEN)
        }
        val nvRole = getNhanVienByUsernameInternal(conn, nvTk)?.loaiNhanVien.orEmpty()
        val deviceAudit = evaluateAndRecordDeviceInternal(
            conn = conn,
            rawDeviceCode = maThietBi,
            rawDeviceName = tenThietBi,
            actorUsername = nvTk,
            actorName = nvTen,
            actorRole = nvRole,
            clientIp = clientIp,
            isHostDevice = isHostDevice,
            countMismatchEvent = true,
            enforceStrictBlock = !isHostDevice
        )
        refreshTodayPaidCacheInternal(conn)
        com.kitsoft.quanlysan.license.LicenseManager.ensureCanProcessSale(cachedTodayPaidSummary.third)

        var idHdon = 0L
        var tenBan = ""
        var donGiaGio = 0L
        var moLucMs = 0L
        var tgBatDau = ""
        var khach = ""
        var sdt = ""
        var daChotSan = 0
        var idMonMdinh = 0L
        var tenMonMdinh = ""

        conn.prepare(
            "SELECT id_hdon_hien_tai, ten_ban, don_gia_gio, mo_luc_ms, tg_bat_dau, khach_dang_thue, sdt_khach, COALESCE(da_chot_tinh_tien, 0), COALESCE(id_mon_mdinh, 0), COALESCE(ten_mon_mdinh, '') FROM danh_sach_san WHERE id_ban = ?"
        ).use { stmt ->
            stmt.bindLong(1, idBan)
            if (stmt.step()) {
                idHdon = stmt.getLong(0)
                tenBan = stmt.getText(1)
                donGiaGio = stmt.getLong(2)
                moLucMs = stmt.getLong(3)
                tgBatDau = stmt.getText(4)
                khach = stmt.getText(5)
                sdt = stmt.getText(6)
                daChotSan = stmt.getLong(7).toInt()
                idMonMdinh = stmt.getLong(8)
                tenMonMdinh = stmt.getText(9)
            }
        }
        var daChotHdon = 0
        if (idHdon > 0L) {
            conn.prepare("SELECT COALESCE(da_chot_tinh_tien, 0) FROM hoa_don WHERE id_hdon = ?").use { st ->
                st.bindLong(1, idHdon)
                if (st.step()) daChotHdon = st.getLong(0).toInt()
            }
        }
        if (daChotSan <= 0 && daChotHdon <= 0) {
            throw Exception("Vui lòng bấm 'Tạm tính' (Bước 1) để kiểm tra hóa đơn trước khi Thu tiền!")
        }

        // Khi có bật Đếm tồn & Chặn bán hết hàng: kiểm tra lại tồn kho toàn bộ mặt hàng quản lý tồn trực tiếp trước khi chốt đơn
        if (idHdon > 0L &&
            com.kitsoft.quanlysan.config.OperatingMode.demTon &&
            com.kitsoft.quanlysan.config.OperatingMode.chanBanHetHang
        ) {
            val checkItems = mutableListOf<Triple<Long, String, Double>>()
            conn.prepare(
                "SELECT id_food, ten_food, COALESCE(SUM(so_luong), 0) FROM chi_tiet_mon WHERE id_hdon = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0 GROUP BY id_food"
            ).use { st ->
                st.bindLong(1, idHdon)
                while (st.step()) checkItems.add(Triple(st.getLong(0), st.getText(1), st.getDouble(2)))
            }
            checkItems.forEach { (fid, tFood, qty) ->
                if (fid > 0L && qty > 0.0 && LocalKhoService.isDirectStockItemInternal(conn, fid)) {
                    var slTon = 0.0
                    var qlt = 1
                    conn.prepare("SELECT sl_ton, quan_ly_ton FROM mon_dich_vu WHERE id_food = ?").use { st ->
                        st.bindLong(1, fid)
                        if (st.step()) {
                            slTon = st.getDouble(0)
                            qlt = st.getLong(1).toInt()
                        }
                    }
                    if (qlt != 0 && qty > slTon + 1e-6) {
                        throw Exception("Mặt hàng '$tFood' không đủ tồn kho để bán (Cần: ${formatSo(qty)}, Tồn: ${formatSo(slTon)})! Vui lòng nhập kho hoặc giảm số lượng.")
                    }
                }
            }
        }

        val nowMs = Clock.System.now().toEpochMilliseconds()
        val gioRa = currentTimeHHmm()
        val phut = computeElapsedMinutes(moLucMs, tgBatDau)
        val hourlyCalc = computeEffectiveTienGioInternal(
            conn = conn,
            donGiaGioSan = donGiaGio,
            idMonMdinh = idMonMdinh,
            tenMonMdinh = tenMonMdinh,
            moLucMs = moLucMs,
            tgBatDau = tgBatDau,
            soPhutChoi = phut,
            isActiveSession = true
        )
        val tienGio = hourlyCalc.tienGio

        var txCommitted = false
        conn.execSQL("BEGIN IMMEDIATE TRANSACTION;")
        try {

        // Nếu hóa đơn có chọn CTKM (1 tầng hoặc cộng dồn 2 tầng đã áp trên bàn):
        // Chạy tính toán 2 tầng Waterfall tách dòng khuyến mãi vào chi_tiet_mon và kiểm tra lượt còn lại
        val activeIdsOnHdon = if (idHdon > 0L) getActiveKmIdsOnHdonInternal(conn, idHdon) else emptyList()
        val targetKmIdsForCheckout = when {
            activeIdsOnHdon.isNotEmpty() && (idKm <= 0L || idKm in activeIdsOnHdon) -> activeIdsOnHdon
            idKm > 0L -> listOf(idKm)
            else -> emptyList()
        }
        var appliedKmIdsForCheckout = emptyList<Long>()
        var resolvedIdKm = targetKmIdsForCheckout.firstOrNull() ?: 0L
        var kmAutoTen = ""
        if (idHdon > 0L && targetKmIdsForCheckout.isNotEmpty()) {
            val (_, tKm, appliedIds) = rebuildKhuyenMaiLinesInternal(conn, idHdon, idBan, targetKmIdsForCheckout, strictValidate = true)
            kmAutoTen = tKm
            appliedKmIdsForCheckout = appliedIds
            resolvedIdKm = appliedIds.firstOrNull() ?: 0L
        }

        var tienDichVuGoc = 0L
        var giamGiaTuDongKm = 0L
        var daTamThu = 0L
        if (idHdon > 0L) {
            conn.prepare("SELECT COALESCE(SUM(thanh_tien), 0) FROM chi_tiet_mon WHERE id_hdon = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
                stmt.bindLong(1, idHdon)
                if (stmt.step()) tienDichVuGoc = stmt.getLong(0)
            }
            conn.prepare("SELECT COALESCE(SUM(-thanh_tien), 0) FROM chi_tiet_mon WHERE id_hdon = ? AND COALESCE(is_kmai, 0) = 1 AND COALESCE(id_nvien_huy, 0) = 0").use { stmt ->
                stmt.bindLong(1, idHdon)
                if (stmt.step()) giamGiaTuDongKm = stmt.getLong(0).coerceAtLeast(0L)
            }
            conn.prepare("SELECT COALESCE(SUM(so_tien), 0) FROM phieu_thu WHERE id_hdon = ? AND loai_thu = 'TAM_THU'").use { stmt ->
                stmt.bindLong(1, idHdon)
                if (stmt.step()) daTamThu = stmt.getLong(0)
            }
        }
        val tongTruocGiam = tienGio + tienDichVuGoc
        val cleanGiam = if (giamGiaTuDongKm > 0L) {
            giamGiaTuDongKm.coerceIn(0L, tongTruocGiam)
        } else {
            giamGia.coerceIn(0L, tongTruocGiam)
        }
        val tongTien = (tongTruocGiam - cleanGiam).coerceAtLeast(0L)
        val cleanTenKm = kmAutoTen.ifBlank { tenKhuyenMai.trim() }
        val conPhaiThu = (tongTien - daTamThu).coerceAtLeast(0L)
        val tienHoanCoc = (daTamThu - tongTien).coerceAtLeast(0L)
        val cleanHt = if (hinhThuc == "CHUYEN_KHOAN") "CHUYEN_KHOAN" else "TIEN_MAT"
        if (cleanHt == "TIEN_MAT" && tienKhachDua > 0L && conPhaiThu > 0L && tienKhachDua < conPhaiThu) {
            throw Exception("Tiền khách đưa (${groupThousands(tienKhachDua)} đ) chưa đủ số tiền cần thu (${groupThousands(conPhaiThu)} đ)!")
        }
        val savedKhachDua = if (cleanHt == "TIEN_MAT" && tienKhachDua > 0L && conPhaiThu > 0L) tienKhachDua else 0L
        val savedTienThoi = if (savedKhachDua > conPhaiThu) savedKhachDua - conPhaiThu else 0L

        if (idHdon > 0L) {
            val updatedRows = run {
                conn.prepare("SELECT COUNT(*) FROM hoa_don WHERE id_hdon = ?").use { s ->
                    s.bindLong(1, idHdon)
                    if (s.step()) s.getLong(0) else 0L
                }
            }
            if (updatedRows > 0L) {
                conn.prepare(
                    """
                    UPDATE hoa_don
                    SET gio_ket_thuc = ?, tien_gio = ?, tien_dich_vu = ?, tong_tien = ?,
                        giam_gia = ?, ten_khuyen_mai = ?, id_kmai = ?,
                        tinh_trang = 'DA_THANH_TOAN', paid_at = ?, ngay_dat = ?,
                        da_tam_thu = ?, hinh_thuc_tt = ?, nguoi_thu_tien = ?, tai_khoan_thu = ?,
                        id_mon_gio = ?, ma_thiet_bi = ?, ten_thiet_bi = ?, canh_bao_tb = ?,
                        tien_khach_dua = ?, tien_thoi = ?
                    WHERE id_hdon = ?
                    """.trimIndent()
                ).use { stmt ->
                    stmt.bindText(1, gioRa)
                    stmt.bindLong(2, tienGio)
                    stmt.bindLong(3, tienDichVuGoc)
                    stmt.bindLong(4, tongTien)
                    stmt.bindLong(5, cleanGiam)
                    stmt.bindText(6, cleanTenKm)
                    stmt.bindLong(7, resolvedIdKm)
                    stmt.bindLong(8, nowMs)
                    stmt.bindText(9, currentDateDdMmYyyy())
                    stmt.bindLong(10, daTamThu)
                    stmt.bindText(11, cleanHt)
                    stmt.bindText(12, nvTen)
                    stmt.bindText(13, nvTk)
                    stmt.bindLong(14, hourlyCalc.idMonTinhGio)
                    stmt.bindText(15, deviceAudit.maThietBi)
                    stmt.bindText(16, deviceAudit.tenThietBi)
                    stmt.bindText(17, deviceAudit.canhBaoTb)
                    stmt.bindLong(18, savedKhachDua)
                    stmt.bindLong(19, savedTienThoi)
                    stmt.bindLong(20, idHdon)
                    stmt.step()
                }
            } else {
                conn.prepare(
                    """
                    INSERT INTO hoa_don (
                        id_hdon, id_ban, ten_ban, ngay_dat, gio_bat_dau, gio_ket_thuc,
                        ten_khach, sdt, tien_gio, tien_dich_vu, tong_tien, giam_gia, ten_khuyen_mai, id_kmai,
                        ghi_chu, tinh_trang, created_at, paid_at,
                        da_tam_thu, hinh_thuc_tt, nguoi_thu_tien, tai_khoan_thu, id_mon_gio,
                        ma_thiet_bi, ten_thiet_bi, canh_bao_tb, tien_khach_dua, tien_thoi
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'Thanh toán SQLite', 'DA_THANH_TOAN', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent()
                ).use { stmt ->
                    stmt.bindLong(1, idHdon)
                    stmt.bindLong(2, idBan)
                    stmt.bindText(3, tenBan)
                    stmt.bindText(4, currentDateDdMmYyyy())
                    stmt.bindText(5, tgBatDau)
                    stmt.bindText(6, gioRa)
                    stmt.bindText(7, khach)
                    stmt.bindText(8, sdt)
                    stmt.bindLong(9, tienGio)
                    stmt.bindLong(10, tienDichVuGoc)
                    stmt.bindLong(11, tongTien)
                    stmt.bindLong(12, cleanGiam)
                    stmt.bindText(13, cleanTenKm)
                    stmt.bindLong(14, resolvedIdKm)
                    stmt.bindLong(15, moLucMs.let { if (it > 0) it else nowMs })
                    stmt.bindLong(16, nowMs)
                    stmt.bindLong(17, daTamThu)
                    stmt.bindText(18, cleanHt)
                    stmt.bindText(19, nvTen)
                    stmt.bindText(20, nvTk)
                    stmt.bindLong(21, hourlyCalc.idMonTinhGio)
                    stmt.bindText(22, deviceAudit.maThietBi)
                    stmt.bindText(23, deviceAudit.tenThietBi)
                    stmt.bindText(24, deviceAudit.canhBaoTb)
                    stmt.bindLong(25, savedKhachDua)
                    stmt.bindLong(26, savedTienThoi)
                    stmt.step()
                }
            }

            // Cộng +1 lượt đã sử dụng cho TẤT CẢ các chương trình khuyến mãi (1 tầng hoặc 2 tầng) khi chốt thanh toán thành công
            val kmIdsToIncrement = appliedKmIdsForCheckout.ifEmpty { if (resolvedIdKm > 0L) listOf(resolvedIdKm) else emptyList() }.distinct()
            if (kmIdsToIncrement.isNotEmpty() && cleanGiam > 0L) {
                for (kmIdUsed in kmIdsToIncrement) {
                    conn.prepare(
                        "UPDATE khuyen_mai SET so_luot_da_dung = COALESCE(so_luot_da_dung, 0) + 1 WHERE id_km = ?"
                    ).use { st ->
                        st.bindLong(1, kmIdUsed)
                        st.step()
                    }
                }
            }

            // Ghi nhận phiếu thu thanh toán đợt cuối (hoặc phiếu hoàn cọc dư âm để cân đối Sổ thu NV = Doanh thu)
            if (conPhaiThu > 0L) {
                conn.prepare(
                    """
                    INSERT INTO phieu_thu (
                        id_hdon, id_ban, ten_ban, loai_thu, so_tien, hinh_thuc,
                        id_nhanvien, tai_khoan_nv, ten_nhanvien, ghi_chu, ngay, created_at, da_ban_giao, id_ban_giao,
                        ma_thiet_bi, ten_thiet_bi, canh_bao_tb
                    ) VALUES (?, ?, ?, 'THU_THANH_TOAN', ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, ?, ?, ?)
                    """.trimIndent()
                ).use { st ->
                    st.bindLong(1, idHdon)
                    st.bindLong(2, idBan)
                    st.bindText(3, tenBan)
                    st.bindLong(4, conPhaiThu)
                    st.bindText(5, cleanHt)
                    st.bindLong(6, nvId)
                    st.bindText(7, nvTk)
                    st.bindText(8, nvTen)
                    st.bindText(9, ghiChu.trim().ifBlank {
                        if (daTamThu > 0L) "Thu phần còn lại tại $tenBan (Đã tạm thu: ${groupThousands(daTamThu)} đ)"
                        else "Thu thanh toán tại $tenBan"
                    })
                    st.bindText(10, currentDateTimeDisplay())
                    st.bindLong(11, nowMs)
                    st.bindText(12, deviceAudit.maThietBi)
                    st.bindText(13, deviceAudit.tenThietBi)
                    st.bindText(14, deviceAudit.canhBaoTb)
                    st.step()
                }
            } else if (tienHoanCoc > 0L) {
                conn.prepare(
                    """
                    INSERT INTO phieu_thu (
                        id_hdon, id_ban, ten_ban, loai_thu, so_tien, hinh_thuc,
                        id_nhanvien, tai_khoan_nv, ten_nhanvien, ghi_chu, ngay, created_at, da_ban_giao, id_ban_giao,
                        ma_thiet_bi, ten_thiet_bi, canh_bao_tb
                    ) VALUES (?, ?, ?, 'HOAN_COC', ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, ?, ?, ?)
                    """.trimIndent()
                ).use { st ->
                    st.bindLong(1, idHdon)
                    st.bindLong(2, idBan)
                    st.bindText(3, tenBan)
                    st.bindLong(4, -tienHoanCoc)
                    st.bindText(5, cleanHt)
                    st.bindLong(6, nvId)
                    st.bindText(7, nvTk)
                    st.bindText(8, nvTen)
                    st.bindText(9, "Hoàn tiền cọc dư tại $tenBan (Đã cọc: ${groupThousands(daTamThu)} đ • Hóa đơn: ${groupThousands(tongTien)} đ)")
                    st.bindText(10, currentDateTimeDisplay())
                    st.bindLong(11, nowMs)
                    st.bindText(12, deviceAudit.maThietBi)
                    st.bindText(13, deviceAudit.tenThietBi)
                    st.bindText(14, deviceAudit.canhBaoTb)
                    st.step()
                }
            }
        }

        // Tự động trừ kho (lỗi trừ kho phải ROLLBACK toàn bộ giao dịch để không lệch sổ)
        if (idHdon > 0L) {
            LocalKhoService.truKhoTheoHoaDonInternal(conn, idHdon, tenBan, nvTen)
        }

        // Đưa bàn / sân / đơn về trạng thái TRỐNG
        conn.prepare(
            """
            UPDATE danh_sach_san
            SET tinh_trang = 'TRONG',
                id_hdon_hien_tai = 0,
                khach_dang_thue = '',
                sdt_khach = '',
                tg_bat_dau = '',
                mo_luc_ms = 0,
                thoi_gian_da_choi = '',
                so_luong_mon = 0,
                tong_tien_tam_tinh = 0,
                da_tam_thu = 0,
                da_chot_tinh_tien = 0
            WHERE id_ban = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.bindLong(1, idBan)
            stmt.step()
        }
            conn.execSQL("COMMIT;")
            txCommitted = true
        } catch (ex: Throwable) {
            if (!txCommitted) {
                runCatching { conn.execSQL("ROLLBACK;") }
            }
            throw ex
        }
        refreshTodayPaidCacheInternal(conn)
        true
    }

    /**
     * Đổi hình thức thanh toán (TIEN_MAT <-> CHUYEN_KHOAN) cho hóa đơn đã thu tiền (khi bấm nhầm hình thức lúc thu)
     */
    suspend fun doiHinhThucThanhToanHoaDon(
        idHdon: Long,
        hinhThucMoi: String,
        actorUsername: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (idHdon <= 0L) throw IllegalArgumentException("Không tìm thấy mã hóa đơn!")
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.THU_TIEN)
        }
        val cleanHt = if (hinhThucMoi.equals("CHUYEN_KHOAN", ignoreCase = true)) "CHUYEN_KHOAN" else "TIEN_MAT"
        var tinhTrang = ""
        conn.prepare("SELECT COALESCE(tinh_trang, '') FROM hoa_don WHERE id_hdon = ?").use { st ->
            st.bindLong(1, idHdon)
            if (st.step()) tinhTrang = st.getText(0)
        }
        if (tinhTrang != "DA_THANH_TOAN") {
            throw Exception("Chỉ có thể đổi hình thức thanh toán cho hóa đơn đã thu tiền!")
        }
        var handedOverCount = 0L
        conn.prepare(
            "SELECT COUNT(*) FROM phieu_thu WHERE id_hdon = ? AND loai_thu = 'THU_THANH_TOAN' AND COALESCE(da_ban_giao, 0) != 0"
        ).use { st ->
            st.bindLong(1, idHdon)
            if (st.step()) handedOverCount = st.getLong(0)
        }
        if (handedOverCount > 0L) {
            throw Exception("Phiếu thu của hóa đơn này đã chốt bàn giao ca tiền mặt nên không thể đổi hình thức thanh toán!")
        }

        conn.prepare("UPDATE hoa_don SET hinh_thuc_tt = ? WHERE id_hdon = ?").use { st ->
            st.bindText(1, cleanHt)
            st.bindLong(2, idHdon)
            st.step()
        }
        conn.prepare(
            "UPDATE phieu_thu SET hinh_thuc = ? WHERE id_hdon = ? AND loai_thu = 'THU_THANH_TOAN' AND COALESCE(da_ban_giao, 0) = 0"
        ).use { st ->
            st.bindText(1, cleanHt)
            st.bindLong(2, idHdon)
            st.step()
        }
        refreshTodayPaidCacheInternal(conn)
        true
    }

    /**
     * Hoàn / Hủy hóa đơn đã thu tiền (chỉ dành cho Quản lý / Admin):
     *  - Chuyển hoa_don.tinh_trang = 'DA_HUY'
     *  - Hoàn lại tồn kho đã trừ (phiếu HOAN_DON cho cả hàng hóa trực tiếp lẫn nguyên vật liệu định lượng)
     *  - Hoàn lại +1 lượt khuyến mãi nếu hóa đơn có dùng CTKM
     *  - Gỡ phiếu thu chưa bàn giao ca (hoặc tạo phiếu thu âm bù trừ nếu đã bàn giao ca)
     *  - Ghi vết người hủy & lý do lên chi_tiet_mon để hiển thị minh bạch trên Thống kê Hủy món
     */
    suspend fun huyHoaDonDaThu(
        idHdon: Long,
        lyDo: String,
        actorId: Long = 0L,
        actorUsername: String = "",
        actorName: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (idHdon <= 0L) throw IllegalArgumentException("Không tìm thấy mã hóa đơn!")
        val cleanLyDo = lyDo.trim()
        if (cleanLyDo.isBlank()) {
            throw IllegalArgumentException("Vui lòng nhập lý do hủy / hoàn hóa đơn!")
        }
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_NHAN_SU)
        }

        var tinhTrang = ""
        var idBan = 0L
        var tenBan = ""
        var idKmai = 0L
        var giamGia = 0L
        var oldGhiChu = ""
        conn.prepare(
            "SELECT COALESCE(tinh_trang, ''), COALESCE(id_ban, 0), COALESCE(ten_ban, ''), COALESCE(id_kmai, 0), COALESCE(giam_gia, 0), COALESCE(ghi_chu, '') FROM hoa_don WHERE id_hdon = ?"
        ).use { st ->
            st.bindLong(1, idHdon)
            if (st.step()) {
                tinhTrang = st.getText(0)
                idBan = st.getLong(1)
                tenBan = st.getText(2)
                idKmai = st.getLong(3)
                giamGia = st.getLong(4)
                oldGhiChu = st.getText(5)
            }
        }
        if (tinhTrang != "DA_THANH_TOAN") {
            throw Exception("Hóa đơn #$idHdon không ở trạng thái Đã thanh toán (hiện tại: $tinhTrang)!")
        }

        val curUser = com.kitsoft.quanlysan.data.SessionManager.currentUser
        val resolvedNvId = when {
            actorId > 0L -> actorId
            (curUser?.idNhanVien ?: 0L) > 0L -> curUser!!.idNhanVien
            else -> 1L
        }
        val resolvedTk = actorUsername.ifBlank { curUser?.tenDangNhap ?: "admin" }
        val resolvedTen = actorName.ifBlank { curUser?.tenNhanVien ?: "Quản lý" }
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val tgHuyStr = currentDateTimeDisplay()

        var txCommitted = false
        conn.execSQL("BEGIN IMMEDIATE TRANSACTION;")
        try {
            // 1. Hoàn lại tồn kho đã trừ theo hóa đơn
            LocalKhoService.hoanKhoTheoHoaDonInternal(conn, idHdon, tenBan.ifBlank { "Đơn #$idHdon" }, resolvedTen)

            // 2. Hoàn lại lượt dùng cho tất cả chương trình khuyến mãi đã áp trên hóa đơn (1 tầng hoặc 2 tầng)
            val kmIdsToRefund = getActiveKmIdsOnHdonInternal(conn, idHdon)
                .ifEmpty { if (idKmai > 0L) listOf(idKmai) else emptyList() }
                .distinct()
            if (kmIdsToRefund.isNotEmpty() && giamGia > 0L) {
                for (refundKmId in kmIdsToRefund) {
                    conn.prepare(
                        "UPDATE khuyen_mai SET so_luot_da_dung = MAX(0, COALESCE(so_luot_da_dung, 0) - 1) WHERE id_km = ?"
                    ).use { st ->
                        st.bindLong(1, refundKmId)
                        st.step()
                    }
                }
            }

            // 3. Hoàn tác phiếu thu tiền
            data class HandedPt(val soTien: Long, val hinhThuc: String)
            val handedList = mutableListOf<HandedPt>()
            conn.prepare(
                "SELECT so_tien, hinh_thuc FROM phieu_thu WHERE id_hdon = ? AND COALESCE(da_ban_giao, 0) != 0 AND so_tien != 0"
            ).use { st ->
                st.bindLong(1, idHdon)
                while (st.step()) {
                    handedList.add(HandedPt(st.getLong(0), st.getText(1)))
                }
            }
            conn.prepare("DELETE FROM phieu_thu WHERE id_hdon = ? AND COALESCE(da_ban_giao, 0) = 0").use { st ->
                st.bindLong(1, idHdon)
                st.step()
            }
            handedList.forEach { hp ->
                conn.prepare(
                    """
                    INSERT INTO phieu_thu (
                        id_hdon, id_ban, ten_ban, loai_thu, so_tien, hinh_thuc,
                        id_nhanvien, tai_khoan_nv, ten_nhanvien, ghi_chu, ngay, created_at, da_ban_giao, id_ban_giao
                    ) VALUES (?, ?, ?, 'THU_THANH_TOAN', ?, ?, ?, ?, ?, ?, ?, ?, 0, 0)
                    """.trimIndent()
                ).use { st ->
                    st.bindLong(1, idHdon)
                    st.bindLong(2, idBan)
                    st.bindText(3, tenBan)
                    st.bindLong(4, -hp.soTien)
                    st.bindText(5, hp.hinhThuc)
                    st.bindLong(6, resolvedNvId)
                    st.bindText(7, resolvedTk)
                    st.bindText(8, resolvedTen)
                    st.bindText(9, "Hoàn/Hủy HĐ đã bàn giao #$idHdon: $cleanLyDo")
                    st.bindText(10, tgHuyStr)
                    st.bindLong(11, nowMs)
                    st.step()
                }
            }

            // 4. Đánh dấu hủy trên các dòng chi_tiet_mon để thống kê minh bạch trên Tab Hủy món
            conn.prepare(
                """
                UPDATE chi_tiet_mon
                SET id_nvien_huy = ?, ten_nvien_huy = ?, tg_huy = ?, huy_luc_ms = ?, ly_do_huy = ?
                WHERE id_hdon = ? AND COALESCE(id_nvien_huy, 0) = 0 AND COALESCE(is_kmai, 0) = 0
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, resolvedNvId)
                st.bindText(2, resolvedTen)
                st.bindText(3, tgHuyStr)
                st.bindLong(4, nowMs)
                st.bindText(5, "[Hủy HĐ đã thu #$idHdon] $cleanLyDo")
                st.bindLong(6, idHdon)
                st.step()
            }

            // 5. Cập nhật trạng thái hóa đơn -> DA_HUY
            val updatedNote = listOfNotNull(
                oldGhiChu.takeIf { it.isNotBlank() },
                "HỦY HĐ ($tgHuyStr bởi $resolvedTen): $cleanLyDo"
            ).joinToString(" | ")
            conn.prepare("UPDATE hoa_don SET tinh_trang = 'DA_HUY', ghi_chu = ? WHERE id_hdon = ?").use { st ->
                st.bindText(1, updatedNote)
                st.bindLong(2, idHdon)
                st.step()
            }

            conn.execSQL("COMMIT;")
            txCommitted = true
        } catch (ex: Throwable) {
            if (!txCommitted) {
                runCatching { conn.execSQL("ROLLBACK;") }
            }
            throw ex
        }
        refreshTodayPaidCacheInternal(conn)
        true
    }

    // ==================== QUẢN LÝ THU NHÂN VIÊN & BÀN GIAO TIỀN MẶT ====================

    suspend fun getPhieuThuList(
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE,
        taiKhoanNv: String = "",
        chuaBanGiaoOnly: Boolean = false,
        limit: Int = 500
    ): List<D_PHIEU_THU> = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val list = mutableListOf<D_PHIEU_THU>()
        val conds = mutableListOf("created_at >= ?", "created_at <= ?")
        if (taiKhoanNv.isNotBlank()) conds.add("LOWER(tai_khoan_nv) = LOWER(?)")
        if (chuaBanGiaoOnly) conds.add("da_ban_giao = 0")
        val sql = """
            SELECT id_phieu_thu, id_hdon, id_ban, ten_ban, loai_thu, so_tien, hinh_thuc,
                   id_nhanvien, tai_khoan_nv, ten_nhanvien, ghi_chu, ngay, created_at, da_ban_giao, id_ban_giao,
                   COALESCE(ma_thiet_bi, ''), COALESCE(ten_thiet_bi, ''), COALESCE(canh_bao_tb, '')
            FROM phieu_thu
            WHERE ${conds.joinToString(" AND ")}
            ORDER BY id_phieu_thu DESC LIMIT ?
        """.trimIndent()
        conn.prepare(sql).use { st ->
            var idx = 1
            st.bindLong(idx++, fromEpochMs)
            st.bindLong(idx++, toEpochMs)
            if (taiKhoanNv.isNotBlank()) st.bindText(idx++, taiKhoanNv.trim())
            st.bindLong(idx, limit.toLong())
            while (st.step()) list.add(readPhieuThuRow(st))
        }
        list
    }

    suspend fun getStaffCollectionSummaries(
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE
    ): List<StaffCollectionSummary> = dbMutex.withLock {
        val conn = getOrOpenConnection()
        data class Acc(
            var idNv: Long = 0L,
            var tk: String = "",
            var ten: String = "",
            var role: String = "NHAN_VIEN",
            var cntTamThu: Int = 0,
            var tienTamThu: Long = 0L,
            var cntTt: Int = 0,
            var tienTt: Long = 0L,
            var tienMatChuaNop: Long = 0L,
            var tienCk: Long = 0L,
            var tienMatDaNop: Long = 0L,
            var cntChuaNop: Int = 0
        )

        val map = linkedMapOf<String, Acc>()
        conn.prepare("SELECT id_nhanvien, tai_khoan, ten_nhanvien, vai_tro FROM nhan_vien ORDER BY id_nhanvien ASC").use { st ->
            while (st.step()) {
                val tk = st.getText(1)
                map[tk.lowercase()] = Acc(
                    idNv = st.getLong(0),
                    tk = tk,
                    ten = st.getText(2),
                    role = st.getText(3)
                )
            }
        }

        // Thống kê phát sinh trong kỳ [fromEpochMs, toEpochMs] + luôn cộng mọi khoản tiền mặt chưa nộp tồn đọng
        conn.prepare(
            """
            SELECT id_nhanvien, tai_khoan_nv, ten_nhanvien, loai_thu, so_tien, hinh_thuc, da_ban_giao, created_at
            FROM phieu_thu
            """.trimIndent()
        ).use { st ->
            while (st.step()) {
                val idNv = st.getLong(0)
                val tk = st.getText(1).ifBlank { "admin" }
                val ten = st.getText(2).ifBlank { tk }
                val loai = st.getText(3)
                val soTien = st.getLong(4)
                val ht = st.getText(5)
                val daNop = st.getLong(6).toInt()
                val ts = st.getLong(7)

                val acc = map.getOrPut(tk.lowercase()) { Acc(idNv = idNv, tk = tk, ten = ten) }
                if (daNop == 0 && ht != "CHUYEN_KHOAN") {
                    acc.cntChuaNop++
                    acc.tienMatChuaNop += soTien
                }
                if (ts in fromEpochMs..toEpochMs) {
                    if (loai == "TAM_THU") {
                        acc.cntTamThu++
                        acc.tienTamThu += soTien
                    } else {
                        acc.cntTt++
                        acc.tienTt += soTien
                    }
                    if (ht == "CHUYEN_KHOAN") {
                        acc.tienCk += soTien
                    } else if (daNop != 0) {
                        acc.tienMatDaNop += soTien
                    }
                }
            }
        }

        map.values
            .sortedWith(compareByDescending<Acc> { it.tienMatChuaNop }.thenByDescending { it.tienTamThu + it.tienTt })
            .map { a ->
                StaffCollectionSummary(
                    idNhanVien = a.idNv,
                    taiKhoanNv = a.tk,
                    tenNhanVien = a.ten,
                    vaiTro = a.role,
                    soPhieuTamThu = a.cntTamThu,
                    tienTamThu = a.tienTamThu,
                    soPhieuThanhToan = a.cntTt,
                    tienThanhToan = a.tienTt,
                    tongDaThu = a.tienTamThu + a.tienTt,
                    tienMatChuaNop = a.tienMatChuaNop,
                    tienChuyenKhoan = a.tienCk,
                    tienMatDaBanGiao = a.tienMatDaNop,
                    soPhieuChuaBanGiao = a.cntChuaNop
                )
            }
    }

    suspend fun xacNhanBanGiaoThu(
        taiKhoanNv: String,
        tienThucNop: Long,
        ghiChu: String = "",
        actorUsername: String = "",
        actorName: String = ""
    ): D_BAN_GIAO_THU = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val (mgrId, mgrTk, mgrTen) = resolveActorInternal(conn, 0L, actorUsername, actorName)
        requirePermissionInternal(conn, mgrTk, StaffPermission.QUAN_LY_THU_NHAN_VIEN)

        val cleanTk = taiKhoanNv.trim()
        if (cleanTk.isBlank()) throw Exception("Thiếu thông tin tài khoản nhân viên bàn giao!")

        val nvInfo = getNhanVienByUsernameInternal(conn, cleanTk)
        var soPhieu = 0
        var tienMatHt = 0L
        var tienCk = 0L
        var tenNv = nvInfo?.tenNhanVien ?: cleanTk
        val nvId = nvInfo?.idNhanVien ?: 0L

        conn.prepare(
            "SELECT so_tien, hinh_thuc, ten_nhanvien FROM phieu_thu WHERE LOWER(tai_khoan_nv) = LOWER(?) AND da_ban_giao = 0"
        ).use { st ->
            st.bindText(1, cleanTk)
            while (st.step()) {
                soPhieu++
                val stien = st.getLong(0)
                val ht = st.getText(1)
                val t = st.getText(2)
                if (t.isNotBlank() && nvInfo == null) tenNv = t
                if (ht == "CHUYEN_KHOAN") tienCk += stien else tienMatHt += stien
            }
        }

        if (soPhieu == 0) {
            throw Exception("Nhân viên '$tenNv' không còn phiếu thu nào chưa bàn giao!")
        }

        val nowMs = Clock.System.now().toEpochMilliseconds()
        val ngayStr = currentDateTimeDisplay()
        val chenhLech = tienThucNop - tienMatHt

        conn.prepare(
            """
            INSERT INTO phieu_ban_giao_thu (
                id_nhanvien, tai_khoan_nv, ten_nhanvien, so_phieu, tien_mat_he_thong,
                tien_chuyen_khoan, tien_thuc_nop, chenh_lech, nguoi_nhan_id, nguoi_nhan_ten,
                ghi_chu, ngay, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, nvId)
            st.bindText(2, cleanTk)
            st.bindText(3, tenNv)
            st.bindLong(4, soPhieu.toLong())
            st.bindLong(5, tienMatHt)
            st.bindLong(6, tienCk)
            st.bindLong(7, tienThucNop)
            st.bindLong(8, chenhLech)
            st.bindLong(9, mgrId)
            st.bindText(10, mgrTen)
            st.bindText(11, ghiChu.trim().ifBlank { "Bàn giao cuối ca" })
            st.bindText(12, ngayStr)
            st.bindLong(13, nowMs)
            st.step()
        }

        var idBg = 0L
        conn.prepare("SELECT MAX(id_ban_giao) FROM phieu_ban_giao_thu").use { st ->
            if (st.step()) idBg = st.getLong(0)
        }

        conn.prepare(
            "UPDATE phieu_thu SET da_ban_giao = 1, id_ban_giao = ? WHERE LOWER(tai_khoan_nv) = LOWER(?) AND da_ban_giao = 0"
        ).use { st ->
            st.bindLong(1, idBg)
            st.bindText(2, cleanTk)
            st.step()
        }

        D_BAN_GIAO_THU(
            idBanGiao = idBg,
            idNhanVien = nvId,
            taiKhoanNv = cleanTk,
            tenNhanVien = tenNv,
            soPhieu = soPhieu,
            tienMatHeThong = tienMatHt,
            tienChuyenKhoan = tienCk,
            tienThucNop = tienThucNop,
            chenhLech = chenhLech,
            nguoiNhanId = mgrId,
            nguoiNhanTen = mgrTen,
            ghiChu = ghiChu.trim().ifBlank { "Bàn giao cuối ca" },
            ngay = ngayStr,
            createdAt = nowMs
        )
    }

    suspend fun getLichSuBanGiaoThu(limit: Int = 200): List<D_BAN_GIAO_THU> = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val list = mutableListOf<D_BAN_GIAO_THU>()
        conn.prepare(
            """
            SELECT id_ban_giao, id_nhanvien, tai_khoan_nv, ten_nhanvien, so_phieu,
                   tien_mat_he_thong, tien_chuyen_khoan, tien_thuc_nop, chenh_lech,
                   nguoi_nhan_id, nguoi_nhan_ten, ghi_chu, ngay, created_at
            FROM phieu_ban_giao_thu
            ORDER BY id_ban_giao DESC LIMIT ?
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, limit.toLong())
            while (st.step()) {
                list.add(
                    D_BAN_GIAO_THU(
                        idBanGiao = st.getLong(0),
                        idNhanVien = st.getLong(1),
                        taiKhoanNv = st.getText(2),
                        tenNhanVien = st.getText(3),
                        soPhieu = st.getLong(4).toInt(),
                        tienMatHeThong = st.getLong(5),
                        tienChuyenKhoan = st.getLong(6),
                        tienThucNop = st.getLong(7),
                        chenhLech = st.getLong(8),
                        nguoiNhanId = st.getLong(9),
                        nguoiNhanTen = st.getText(10),
                        ghiChu = st.getText(11),
                        ngay = st.getText(12),
                        createdAt = st.getLong(13)
                    )
                )
            }
        }
        list
    }

    suspend fun getLichDatSan(idBan: Long = 0L, ngay: String = ""): List<D_FOOD_HDON> = withDbIo {
        val conn = getOrOpenConnection()
        val list = mutableListOf<D_FOOD_HDON>()
        conn.prepare(
            """
            SELECT id_hdon, id_ban, ten_ban, ngay_dat, gio_bat_dau, gio_ket_thuc, ten_khach, sdt, tong_tien, ghi_chu, tinh_trang
            FROM hoa_don
            WHERE tinh_trang = 'DAT_TRUOC'
            ORDER BY id_hdon DESC
            """.trimIndent()
        ).use { stmt ->
            while (stmt.step()) {
                val item = D_FOOD_HDON(
                    idHdon = stmt.getLong(0),
                    idBan = stmt.getLong(1),
                    tenBan = stmt.getText(2),
                    ngayDat = stmt.getText(3),
                    gioBatDau = stmt.getText(4),
                    gioKetThuc = stmt.getText(5),
                    tenKhach = stmt.getText(6),
                    sdt = stmt.getText(7),
                    tienCoc = stmt.getLong(8),
                    ghiChu = stmt.getText(9),
                    tinhTrang = stmt.getText(10)
                )
                if ((idBan <= 0L || item.idBan == idBan) && (ngay.isBlank() || item.ngayDat == ngay)) {
                    list.add(item)
                }
            }
        }
        list
    }

    suspend fun datSanTruoc(
        idBan: Long,
        tenKhach: String,
        sdt: String,
        ngay: String,
        gioBd: String,
        gioKt: String,
        ghiChu: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val newId = Clock.System.now().toEpochMilliseconds()
        var tenBan = "Bàn $idBan"
        conn.prepare("SELECT ten_ban FROM danh_sach_san WHERE id_ban = ?").use { stmt ->
            stmt.bindLong(1, idBan)
            if (stmt.step()) tenBan = stmt.getText(0)
        }

        conn.prepare(
            """
            INSERT INTO hoa_don (
                id_hdon, id_ban, ten_ban, ngay_dat, gio_bat_dau, gio_ket_thuc,
                ten_khach, sdt, tien_gio, tien_dich_vu, tong_tien, ghi_chu, tinh_trang, created_at, paid_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 0, ?, 'DAT_TRUOC', ?, 0)
            """.trimIndent()
        ).use { stmt ->
            stmt.bindLong(1, newId)
            stmt.bindLong(2, idBan)
            stmt.bindText(3, tenBan)
            stmt.bindText(4, ngay.ifBlank { currentDateDdMmYyyy() })
            stmt.bindText(5, gioBd)
            stmt.bindText(6, gioKt)
            stmt.bindText(7, tenKhach)
            stmt.bindText(8, sdt)
            stmt.bindText(9, ghiChu)
            stmt.bindLong(10, newId)
            stmt.step()
        }

        conn.prepare(
            """
            UPDATE danh_sach_san
            SET tinh_trang = CASE WHEN tinh_trang = 'TRONG' THEN 'DAT_TRUOC' ELSE tinh_trang END,
                khach_dang_thue = CASE WHEN tinh_trang = 'TRONG' THEN ? ELSE khach_dang_thue END,
                sdt_khach = CASE WHEN tinh_trang = 'TRONG' THEN ? ELSE sdt_khach END,
                tg_bat_dau = CASE WHEN tinh_trang = 'TRONG' THEN ? ELSE tg_bat_dau END
            WHERE id_ban = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.bindText(1, tenKhach)
            stmt.bindText(2, sdt)
            stmt.bindText(3, gioBd)
            stmt.bindLong(4, idBan)
            stmt.step()
        }
        true
    }

    suspend fun huyLichDatSan(idHdon: Long): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        var idBan = 0L
        var status = ""
        conn.prepare("SELECT id_ban, tinh_trang FROM hoa_don WHERE id_hdon = ?").use { st ->
            st.bindLong(1, idHdon)
            if (st.step()) {
                idBan = st.getLong(0)
                status = st.getText(1)
            }
        }
        if (status != "DAT_TRUOC") return@withLock false
        conn.prepare("UPDATE hoa_don SET tinh_trang = 'DA_HUY' WHERE id_hdon = ? AND tinh_trang = 'DAT_TRUOC'").use { st ->
            st.bindLong(1, idHdon)
            st.step()
        }
        if (idBan > 0L) {
            var remainingBookings = 0L
            conn.prepare("SELECT COUNT(*) FROM hoa_don WHERE id_ban = ? AND tinh_trang = 'DAT_TRUOC'").use { st ->
                st.bindLong(1, idBan)
                if (st.step()) remainingBookings = st.getLong(0)
            }
            if (remainingBookings == 0L) {
                conn.prepare(
                    "UPDATE danh_sach_san SET tinh_trang = 'TRONG', khach_dang_thue = '', sdt_khach = '', tg_bat_dau = '' WHERE id_ban = ? AND tinh_trang = 'DAT_TRUOC'"
                ).use { st ->
                    st.bindLong(1, idBan)
                    st.step()
                }
            }
        }
        true
    }

    private fun readMonRow(stmt: SQLiteStatement): D_FOOD_MON = D_FOOD_MON(
        idFood = stmt.getLong(0),
        maFood = stmt.getText(1),
        tenFood = stmt.getText(2),
        dviTinh = stmt.getText(3),
        donGia = stmt.getLong(4),
        loai = stmt.getText(5),
        ghiChu = stmt.getText(6),
        tagNhom = stmt.getText(7),
        khungGio = stmt.getLong(8).toInt(),
        favourite = stmt.getLong(9).toInt(),
        giaVon = stmt.getLong(10),
        slTon = stmt.getDouble(11),
        slToiThieu = stmt.getDouble(12),
        tenNcc = stmt.getText(13),
        quanLyTon = stmt.getLong(14).toInt(),
        maVach = stmt.getText(15),
        baoHanhThang = stmt.getLong(16).toInt(),
        coHsd = stmt.getLong(17).toInt(),
        idNcc = stmt.getLong(18),
        giaDong = stmt.getLong(19).toInt(),
        hinhAnh = stmt.getText(20)
    )

    internal const val MON_SELECT_COLUMNS = """id_food, ma_food, ten_food, dvi_tinh, don_gia, loai, ghi_chu, tag_nhom, khung_gio, favourite, gia_von,
                   sl_ton, sl_toi_thieu, ten_ncc, quan_ly_ton, ma_vach, bao_hanh_thang, co_hsd, id_ncc, gia_dong, hinh_anh"""

    internal fun getMonByIdInternal(conn: SQLiteConnection, idFood: Long): D_FOOD_MON? {
        val base = conn.prepare(
            "SELECT $MON_SELECT_COLUMNS FROM mon_dich_vu WHERE id_food = ?"
        ).use { st ->
            st.bindLong(1, idFood)
            if (st.step()) readMonRow(st) else null
        } ?: return null
        return if (base.khungGio != 0) base.copy(danhSachCa = loadMonKhungGioByFoodInternal(conn, idFood)) else base
    }

    /** Tìm mặt hàng theo mã vạch / mã hàng (phục vụ quét mã khi nhập & bán) */
    internal fun findMonByCodeInternal(conn: SQLiteConnection, code: String): D_FOOD_MON? {
        val c = code.trim()
        if (c.isBlank()) return null
        val base = conn.prepare(
            "SELECT $MON_SELECT_COLUMNS FROM mon_dich_vu WHERE (ma_vach != '' AND ma_vach = ?) OR (ma_food != '' AND ma_food = ?) LIMIT 1"
        ).use { st ->
            st.bindText(1, c)
            st.bindText(2, c)
            if (st.step()) readMonRow(st) else null
        } ?: return null
        return if (base.khungGio != 0) base.copy(danhSachCa = loadMonKhungGioByFoodInternal(conn, base.idFood)) else base
    }

    internal fun getAllMonInternal(conn: SQLiteConnection): List<D_FOOD_MON> {
        val rawList = mutableListOf<D_FOOD_MON>()
        conn.prepare(
            "SELECT $MON_SELECT_COLUMNS FROM mon_dich_vu ORDER BY favourite DESC, ten_food ASC"
        ).use { st ->
            while (st.step()) rawList.add(readMonRow(st))
        }
        if (rawList.none { it.khungGio != 0 }) return rawList
        val shiftMap = loadAllMonKhungGioMapInternal(conn)
        return rawList.map { m ->
            if (m.khungGio != 0) m.copy(danhSachCa = shiftMap[m.idFood] ?: emptyList()) else m
        }
    }

    suspend fun getListMonDichVu(search: String = ""): List<D_FOOD_MON> = withDbIo {
        val conn = getOrOpenConnection()
        val all = getAllMonInternal(conn)
        if (search.isBlank()) all
        else all.filter {
            it.tenFood.contains(search, ignoreCase = true) ||
                it.loai.contains(search, ignoreCase = true) ||
                it.maFood.contains(search, ignoreCase = true) ||
                it.maVach.contains(search, ignoreCase = true)
        }
    }

    private var lastGeneratedFoodId: Long = 0L

    suspend fun themMonDichVu(
        maFood: String = "",
        tenFood: String,
        dviTinh: String,
        donGia: Long,
        loai: String = "Nước uống / Giải khát",
        ghiChu: String = "",
        khungGio: Boolean = false,
        giaVon: Long = 0L,
        slTonDauKy: Double = 0.0,
        slToiThieu: Double = 0.0,
        tenNcc: String = "",
        quanLyTon: Int = 1,
        giaDong: Boolean = false,
        hinhAnh: String = "",
        danhSachCa: List<D_FOOD_MON_CA> = emptyList(),
        actorUsername: String = "",
        actorName: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val idFood = if (nowMs <= lastGeneratedFoodId) lastGeneratedFoodId + 1L else nowMs
        lastGeneratedFoodId = idFood
        val cleanTon = slTonDauKy.coerceAtLeast(0.0)
        val savedImage = if (hinhAnh.isBlank()) "" else {
            LocalImagePlatform.importAndSaveImage(hinhAnh, "mon", idFood).getOrDefault(hinhAnh.trim())
        }
        val mon = D_FOOD_MON(
            idFood = idFood,
            maFood = maFood.trim(),
            tenFood = tenFood.trim(),
            dviTinh = dviTinh.trim(),
            donGia = donGia,
            loai = loai.trim(),
            ghiChu = ghiChu.trim(),
            tagNhom = if (AppConfig.isShopMode) "SHOP" else "CAFE",
            khungGio = if (khungGio) 1 else 0,
            favourite = 0,
            giaVon = giaVon,
            slTon = cleanTon,
            slToiThieu = slToiThieu.coerceAtLeast(0.0),
            tenNcc = tenNcc.trim(),
            quanLyTon = quanLyTon,
            giaDong = if (giaDong) 1 else 0,
            hinhAnh = savedImage,
            danhSachCa = if (khungGio) danhSachCa else emptyList()
        )
        upsertMonInternal(conn, mon, maFood)
        if (khungGio && danhSachCa.isEmpty()) {
            replaceMonKhungGioInternal(conn, idFood, emptyList())
        }
        if (com.kitsoft.quanlysan.config.OperatingMode.demTon && quanLyTon != 0 && cleanTon > 0.0) {
            LocalKhoService.insertPhieuInternal(
                conn = conn,
                idVtu = 0L,
                tenVtu = mon.tenFood,
                dvt = mon.dviTinh,
                loai = LoaiPhieuKho.DAU_KY,
                soLuong = cleanTon,
                donGia = giaVon.toDouble(),
                tonSau = cleanTon,
                soChungTu = "DK-${idFood % 10000}",
                ghiChu = "Tồn đầu kỳ khi tạo mặt hàng",
                nguoiTao = actorName.ifBlank { "Quản lý" },
                idFood = idFood,
                giaBanMoi = donGia
            )
        }
        true
    }

    suspend fun suaMonDichVu(
        idFood: Long,
        maFood: String = "",
        tenFood: String,
        dviTinh: String,
        donGia: Long,
        loai: String = "Nước uống / Giải khát",
        ghiChu: String = "",
        khungGio: Boolean = false,
        giaVon: Long = -1L,
        slToiThieu: Double = -1.0,
        tenNcc: String? = null,
        quanLyTon: Int = -1,
        giaDong: Boolean = false,
        hinhAnh: String? = null,
        danhSachCa: List<D_FOOD_MON_CA>? = null,
        actorUsername: String = ""
    ): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        val existing = getMonByIdInternal(conn, idFood)
        val resolvedGiaVon = if (giaVon >= 0L) giaVon else (existing?.giaVon ?: 0L)
        val resolvedMin = if (slToiThieu >= 0.0) slToiThieu else (existing?.slToiThieu ?: 0.0)
        val resolvedNcc = tenNcc?.trim() ?: (existing?.tenNcc ?: "")
        val resolvedQlt = if (quanLyTon >= 0) quanLyTon else (existing?.quanLyTon ?: 1)
        val resolvedImage = when {
            hinhAnh == null -> existing?.hinhAnh ?: ""
            hinhAnh.isBlank() -> ""
            else -> LocalImagePlatform.importAndSaveImage(hinhAnh, "mon", idFood).getOrDefault(hinhAnh.trim())
        }

        conn.prepare(
            """
            UPDATE mon_dich_vu
            SET ma_food = ?, ten_food = ?, dvi_tinh = ?, don_gia = ?, loai = ?, ghi_chu = ?, khung_gio = ?,
                gia_von = ?, sl_toi_thieu = ?, ten_ncc = ?, quan_ly_ton = ?, gia_dong = ?, hinh_anh = ?
            WHERE id_food = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.bindText(1, maFood.trim().ifBlank { existing?.maFood?.ifBlank { "M$idFood" } ?: "M$idFood" })
            stmt.bindText(2, tenFood.trim())
            stmt.bindText(3, dviTinh.trim())
            stmt.bindLong(4, donGia)
            stmt.bindText(5, loai.trim())
            stmt.bindText(6, ghiChu.trim())
            stmt.bindLong(7, if (khungGio) 1L else 0L)
            stmt.bindLong(8, resolvedGiaVon)
            stmt.bindDouble(9, resolvedMin)
            stmt.bindText(10, resolvedNcc)
            stmt.bindLong(11, resolvedQlt.toLong())
            stmt.bindLong(12, if (giaDong) 1L else 0L)
            stmt.bindText(13, resolvedImage)
            stmt.bindLong(14, idFood)
            stmt.step()
        }
        if (!khungGio) {
            replaceMonKhungGioInternal(conn, idFood, emptyList())
        } else if (danhSachCa != null) {
            replaceMonKhungGioInternal(conn, idFood, danhSachCa)
        }
        // Nếu tên món được đổi và có bàn đang gán món này làm món mặc định theo id_mon_mdinh, đồng bộ luôn ten_mon_mdinh
        conn.prepare("UPDATE danh_sach_san SET ten_mon_mdinh = ? WHERE id_mon_mdinh = ?").use { st ->
            st.bindText(1, tenFood.trim())
            st.bindLong(2, idFood)
            st.step()
        }
        true
    }

    suspend fun xoaMonDichVu(idFood: Long): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val existing = getMonByIdInternal(conn, idFood)
        val tenMon = existing?.tenFood?.ifBlank { "Món #$idFood" } ?: "Món #$idFood"

        // 1. Ràng buộc TUYỆT ĐỐI: Món đã từng phát sinh trong bất kỳ chi tiết hóa đơn nào (đang mở, đã thu tiền, đặt trước hoặc đã hủy) đều không cho xóa
        var usedInOrderCount = 0L
        conn.prepare("SELECT COUNT(*) FROM chi_tiet_mon WHERE id_food = ?").use { stmt ->
            stmt.bindLong(1, idFood)
            if (stmt.step()) usedInOrderCount = stmt.getLong(0)
        }
        if (usedInOrderCount > 0L) {
            throw Exception(
                "Món [$tenMon] đã được sử dụng trong $usedInOrderCount dòng hóa đơn/lịch sử bán hàng nên tuyệt đối không thể xóa để bảo toàn dữ liệu doanh thu!"
            )
        }

        // 2. Ràng buộc TUYỆT ĐỐI: Món tính giờ đã từng được sử dụng để tính tiền giờ trên hóa đơn (hoa_don.id_mon_gio)
        var usedAsHourlyCount = 0L
        conn.prepare("SELECT COUNT(*) FROM hoa_don WHERE COALESCE(id_mon_gio, 0) = ?").use { stmt ->
            stmt.bindLong(1, idFood)
            if (stmt.step()) usedAsHourlyCount = stmt.getLong(0)
        }
        if (usedAsHourlyCount > 0L) {
            throw Exception(
                "Món [$tenMon] đã được sử dụng để tính tiền giờ trong $usedAsHourlyCount hóa đơn nên tuyệt đối không thể xóa!"
            )
        }

        // 3. Ràng buộc cấu hình Bàn/Sân: Đang được gán làm món mặc định trên bất kỳ bàn/sân nào
        val linkedTables = mutableListOf<String>()
        conn.prepare(
            """
            SELECT ten_ban FROM danh_sach_san
            WHERE id_mon_mdinh = ?
               OR (COALESCE(id_mon_mdinh, 0) = 0 AND ten_mon_mdinh != '' AND LOWER(TRIM(ten_mon_mdinh)) = LOWER(TRIM(?)))
            """.trimIndent()
        ).use { stmt ->
            stmt.bindLong(1, idFood)
            stmt.bindText(2, existing?.tenFood.orEmpty())
            while (stmt.step()) linkedTables.add(stmt.getText(0))
        }
        if (linkedTables.isNotEmpty()) {
            val previewNames = linkedTables.take(3).joinToString(", ")
            val more = if (linkedTables.size > 3) " (+${linkedTables.size - 3} bàn khác)" else ""
            throw Exception(
                "Món [$tenMon] đang được chọn làm món mặc định tại [$previewNames$more], không thể xóa! Vui lòng gỡ món mặc định khỏi bàn trước."
            )
        }

        // 4. Ràng buộc lịch sử Kho & Tồn kho: Đã phát sinh phiếu xuất/nhập/kiểm kê kho hoặc đang còn tồn kho
        var usedInPhieuKhoCount = 0L
        conn.prepare("SELECT COUNT(*) FROM phieu_kho WHERE COALESCE(id_food, 0) = ?").use { stmt ->
            stmt.bindLong(1, idFood)
            if (stmt.step()) usedInPhieuKhoCount = stmt.getLong(0)
        }
        if (usedInPhieuKhoCount > 0L) {
            throw Exception(
                "Mặt hàng [$tenMon] đã phát sinh $usedInPhieuKhoCount phiếu xuất/nhập kho nên tuyệt đối không thể xóa để bảo toàn sổ kho!"
            )
        }

        if (existing != null &&
            com.kitsoft.quanlysan.config.OperatingMode.demTon &&
            existing.quanLyTon != 0 &&
            existing.slTon > 0.0001
        ) {
            throw Exception(
                "Mặt hàng [$tenMon] vẫn còn tồn kho (${formatSo(existing.slTon)} ${existing.dviTinh}), không thể xóa!"
            )
        }

        conn.prepare("DELETE FROM mon_khung_gio WHERE id_food = ?").use { stmt ->
            stmt.bindLong(1, idFood)
            stmt.step()
        }
        conn.prepare("DELETE FROM thanh_phan_mon WHERE id_food = ?").use { stmt ->
            stmt.bindLong(1, idFood)
            stmt.step()
        }
        conn.prepare("DELETE FROM khuyen_mai_ctiet WHERE id_food = ?").use { stmt ->
            stmt.bindLong(1, idFood)
            stmt.step()
        }
        conn.prepare("DELETE FROM mon_dich_vu WHERE id_food = ?").use { stmt ->
            stmt.bindLong(1, idFood)
            stmt.step()
        }
        true
    }

    suspend fun updateMonFavourite(idFood: Long, favourite: Int): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        conn.prepare("UPDATE mon_dich_vu SET favourite = ? WHERE id_food = ?").use { stmt ->
            stmt.bindLong(1, favourite.toLong())
            stmt.bindLong(2, idFood)
            stmt.step()
        }
        true
    }

    // ==================== CHƯƠNG TRÌNH KHUYẾN MÃI (MASTER-DETAIL THEO MÓN & TÁCH DÒNG HÓA ĐƠN) ====================

    private fun nextHdctIdInternal(conn: SQLiteConnection): Long {
        var maxId = 0L
        conn.prepare("SELECT COALESCE(MAX(id_hdct), 0) FROM chi_tiet_mon").use { st ->
            if (st.step()) maxId = st.getLong(0)
        }
        val now = Clock.System.now().toEpochMilliseconds()
        return maxOf(now, maxId + 1L)
    }

    private fun getActiveKmIdsOnHdonInternal(conn: SQLiteConnection, idHdon: Long): List<Long> {
        if (idHdon <= 0L) return emptyList()
        val ids = mutableListOf<Long>()
        conn.prepare("SELECT id_km FROM hoa_don_khuyen_mai WHERE id_hdon = ? ORDER BY tang ASC, id_km ASC").use { st ->
            st.bindLong(1, idHdon)
            while (st.step()) {
                val id = st.getLong(0)
                if (id > 0L && id !in ids) ids.add(id)
            }
        }
        if (ids.isEmpty()) {
            conn.prepare("SELECT COALESCE(id_kmai, 0) FROM hoa_don WHERE id_hdon = ?").use { st ->
                st.bindLong(1, idHdon)
                if (st.step()) {
                    val id = st.getLong(0)
                    if (id > 0L) ids.add(id)
                }
            }
        }
        if (ids.isEmpty()) {
            conn.prepare(
                "SELECT DISTINCT COALESCE(id_kmai, 0) FROM chi_tiet_mon WHERE id_hdon = ? AND COALESCE(is_kmai, 0) = 1 AND COALESCE(id_nvien_huy, 0) = 0"
            ).use { st ->
                st.bindLong(1, idHdon)
                while (st.step()) {
                    val id = st.getLong(0)
                    if (id > 0L && id !in ids) ids.add(id)
                }
            }
        }
        return ids
    }

    private fun getActiveKmIdOnHdonInternal(conn: SQLiteConnection, idHdon: Long): Long =
        getActiveKmIdsOnHdonInternal(conn, idHdon).firstOrNull() ?: 0L

    private fun migrateLegacyKmDishesIfNeededInternal(conn: SQLiteConnection) {
        val pending = mutableListOf<Triple<Long, Double, String>>()
        conn.prepare(
            """
            SELECT k.id_km, CASE WHEN k.phan_tram_mac_dinh > 0 THEN k.phan_tram_mac_dinh ELSE k.gia_tri END, k.ds_id_mon
            FROM khuyen_mai k
            WHERE k.ds_id_mon != ''
              AND (SELECT COUNT(*) FROM khuyen_mai_ctiet c WHERE c.id_km = k.id_km) = 0
            """.trimIndent()
        ).use { st ->
            while (st.step()) {
                pending.add(Triple(st.getLong(0), st.getDouble(1), st.getText(2)))
            }
        }
        for ((idKm, ptRaw, ds) in pending) {
            val pt = ptRaw.coerceIn(1.0, 100.0)
            val foodIds = ds.split(",").mapNotNull { it.trim().toLongOrNull() }.distinct()
            for (fid in foodIds) {
                conn.prepare(
                    "INSERT OR IGNORE INTO khuyen_mai_ctiet (id_km, id_food, phan_tram, ghi_chu) VALUES (?, ?, ?, '')"
                ).use { st ->
                    st.bindLong(1, idKm)
                    st.bindLong(2, fid)
                    st.bindDouble(3, pt)
                    st.step()
                }
            }
        }
    }

    private fun loadAllKhuyenMaiInternal(conn: SQLiteConnection): List<D_KHUYEN_MAI> {
        migrateLegacyKmDishesIfNeededInternal(conn)
        val detailsByKm = mutableMapOf<Long, MutableList<D_KHUYEN_MAI_CTIET>>()
        conn.prepare(
            """
            SELECT ct.id_km_ctiet, ct.id_km, ct.id_food, ct.phan_tram, ct.ghi_chu,
                   COALESCE(m.ma_food, ''), COALESCE(m.ten_food, 'Món #' || ct.id_food),
                   COALESCE(m.loai, ''), COALESCE(m.dvi_tinh, ''), COALESCE(m.don_gia, 0)
            FROM khuyen_mai_ctiet ct
            LEFT JOIN mon_dich_vu m ON m.id_food = ct.id_food
            ORDER BY COALESCE(m.loai, '') ASC, COALESCE(m.ten_food, '') ASC, ct.id_km_ctiet ASC
            """.trimIndent()
        ).use { st ->
            while (st.step()) {
                val idKm = st.getLong(1)
                detailsByKm.getOrPut(idKm) { mutableListOf() }.add(
                    D_KHUYEN_MAI_CTIET(
                        idKmCtiet = st.getLong(0),
                        idKm = idKm,
                        idFood = st.getLong(2),
                        phanTram = st.getDouble(3),
                        ghiChu = st.getText(4),
                        maFood = st.getText(5),
                        tenFood = st.getText(6),
                        loaiFood = st.getText(7),
                        dviTinh = st.getText(8),
                        donGiaGoc = st.getLong(9)
                    )
                )
            }
        }

        val list = mutableListOf<D_KHUYEN_MAI>()
        conn.prepare(
            """
            SELECT id_km, ma_km, ten_km, loai_giam, gia_tri, pham_vi, ds_id_mon,
                   don_toi_thieu, ngay_bat_dau, ngay_ket_thuc,
                   COALESCE(khong_thoi_han, 1), COALESCE(thu_ap_dung, 'ALL'),
                   COALESCE(phan_tram_mac_dinh, 10), COALESCE(so_luot_toi_da, 0), COALESCE(so_luot_da_dung, 0),
                   trang_thai, ghi_chu, COALESCE(cho_phep_cong_don, 0)
            FROM khuyen_mai
            ORDER BY trang_thai DESC, id_km DESC
            """.trimIndent()
        ).use { st ->
            while (st.step()) {
                val idKm = st.getLong(0)
                val ctList = detailsByKm[idKm] ?: emptyList()
                val bd = st.getText(8)
                val kt = st.getText(9)
                val kthDb = st.getLong(10).toInt()
                val resolvedKth = if (bd.isNotBlank() || kt.isNotBlank()) kthDb else 1
                val rawLoaiGiam = st.getText(3).ifBlank { "PHAN_TRAM" }.uppercase()
                val isCashVoucher = rawLoaiGiam == "SO_TIEN"
                val rawGiaTri = st.getDouble(4)
                val ptDefault = if (isCashVoucher) 0.0 else st.getDouble(12).let { if (it > 0.0) it else rawGiaTri.coerceIn(0.0, 100.0) }
                list.add(
                    D_KHUYEN_MAI(
                        idKm = idKm,
                        maKm = st.getText(1),
                        tenKm = st.getText(2),
                        ngayBatDau = bd,
                        ngayKetThuc = kt,
                        khongThoiHan = resolvedKth,
                        thuApDung = st.getText(11).ifBlank { "ALL" },
                        phanTramMacDinh = ptDefault,
                        soLuotToiDa = st.getLong(13).toInt(),
                        soLuotDaDung = st.getLong(14).toInt(),
                        donToiThieu = st.getLong(7),
                        trangThai = st.getLong(15).toInt(),
                        ghiChu = st.getText(16),
                        soMonApDung = if (isCashVoucher) 0 else ctList.size,
                        chiTietMon = if (isCashVoucher) emptyList() else ctList,
                        loaiGiam = if (isCashVoucher) "SO_TIEN" else "PHAN_TRAM",
                        giaTri = if (isCashVoucher) rawGiaTri.coerceAtLeast(0.0) else (if (rawGiaTri > 0.0) rawGiaTri else ptDefault),
                        phamVi = if (isCashVoucher) "TOAN_DON" else (if (ctList.isNotEmpty()) "THEO_MON" else st.getText(5).ifBlank { "TOAN_DON" }),
                        dsIdMon = st.getText(6),
                        choPhepCongDon = st.getLong(17).toInt()
                    )
                )
            }
        }
        return list
    }

    private fun loadKhuyenMaiByIdInternal(conn: SQLiteConnection, idKm: Long): D_KHUYEN_MAI? {
        if (idKm <= 0L) return null
        return loadAllKhuyenMaiInternal(conn).firstOrNull { it.idKm == idKm }
    }

    private fun rebuildCurrentKhuyenMaiOnHdonInternal(
        conn: SQLiteConnection,
        idHdon: Long,
        idBan: Long,
        strictValidate: Boolean
    ): Triple<Long, String, List<Long>> {
        val currentIds = getActiveKmIdsOnHdonInternal(conn, idHdon)
        if (currentIds.isEmpty()) return Triple(0L, "", emptyList())
        return rebuildKhuyenMaiLinesInternal(conn, idHdon, idBan, currentIds, strictValidate)
    }

    /**
     * Tính và tách dòng khuyến mãi 2 tầng (Waterfall) đưa vào chi_tiet_mon + bảng hoa_don_khuyen_mai:
     *  - Tầng 1 (`THEO_MON`): giảm % riêng từng món trên giá gốc.
     *  - Tầng 2 (`TOAN_DON` / `SO_TIEN`): tính trên số tiền còn lại sau Tầng 1 (chỉ cộng dồn khi cả 2 đều bật `choPhepCongDon`).
     */
    private fun rebuildKhuyenMaiLinesInternal(
        conn: SQLiteConnection,
        idHdon: Long,
        idBan: Long,
        kmIds: List<Long>,
        strictValidate: Boolean
    ): Triple<Long, String, List<Long>> {
        if (idHdon <= 0L) return Triple(0L, "", emptyList())
        conn.prepare("DELETE FROM chi_tiet_mon WHERE id_hdon = ? AND COALESCE(is_kmai, 0) = 1 AND COALESCE(id_nvien_huy, 0) = 0").use { st ->
            st.bindLong(1, idHdon)
            st.step()
        }
        conn.prepare("DELETE FROM hoa_don_khuyen_mai WHERE id_hdon = ?").use { st ->
            st.bindLong(1, idHdon)
            st.step()
        }
        val cleanIds = kmIds.filter { it > 0L }.distinct()
        if (cleanIds.isEmpty()) {
            conn.prepare("UPDATE hoa_don SET id_kmai = 0, giam_gia = 0, ten_khuyen_mai = '' WHERE id_hdon = ?").use { st ->
                st.bindLong(1, idHdon)
                st.step()
            }
            return Triple(0L, "", emptyList())
        }

        val allKmMap = loadAllKhuyenMaiInternal(conn).associateBy { it.idKm }
        val loadedKms = mutableListOf<D_KHUYEN_MAI>()
        for (reqId in cleanIds) {
            val km = allKmMap[reqId]
            if (km == null) {
                if (strictValidate) throw Exception("Không tìm thấy chương trình khuyến mãi (ID=$reqId)!")
                continue
            }
            if (!km.dangBat) {
                if (strictValidate) throw Exception("Chương trình '${km.tenKm}' đang tạm ngưng hoạt động!")
                continue
            }
            if (!km.conLuotApDung) {
                if (strictValidate) {
                    throw Exception("Chương trình '${km.tenKm}' đã hết lượt áp dụng (${km.soLuotDaDung}/${km.soLuotToiDa} lượt)!")
                }
                continue
            }
            if (!km.isApDungHomNay()) {
                if (strictValidate) {
                    throw Exception("Chương trình '${km.tenKm}' không áp dụng hôm nay (Lịch: ${km.moTaThuApDung} • ${km.moTaThoiHan})!")
                }
                continue
            }
            loadedKms.add(km)
        }

        if (loadedKms.isEmpty()) {
            conn.prepare("UPDATE hoa_don SET id_kmai = 0, giam_gia = 0, ten_khuyen_mai = '' WHERE id_hdon = ?").use { st ->
                st.bindLong(1, idHdon)
                st.step()
            }
            return Triple(0L, "", emptyList())
        }

        var tier1Km = loadedKms.lastOrNull { it.isTangMon }
        var tier2Km = loadedKms.lastOrNull { it.isTangHoaDon }
        if (tier1Km != null && tier2Km != null && !canStackTwoPromos(tier1Km, tier2Km)) {
            if (strictValidate) {
                val blockedName = if (!tier1Km.isChoPhepCongDon) tier1Km.tenKm else tier2Km.tenKm
                throw Exception("Chương trình '$blockedName' chưa bật 'Cho phép cộng dồn 2 tầng', không thể áp cùng lúc với khuyến mãi khác!")
            }
            if (loadedKms.last().isTangHoaDon) tier1Km = null else tier2Km = null
        }

        val regularItems = mutableListOf<D_FOOD_HDON_CTIET>()
        conn.prepare(
            """
            SELECT id_hdct, id_hdon, id_food, ten_food, dvi_tinh, don_gia, so_luong, thanh_tien, ghi_chu
            FROM chi_tiet_mon
            WHERE id_hdon = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0
            ORDER BY id_hdct ASC
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, idHdon)
            while (st.step()) {
                regularItems.add(
                    D_FOOD_HDON_CTIET(
                        idHdct = st.getLong(0),
                        idHdon = st.getLong(1),
                        idFood = st.getLong(2),
                        tenFood = st.getText(3),
                        dviTinh = st.getText(4),
                        donGia = st.getLong(5),
                        soLuong = st.getDouble(6),
                        thanhTienDb = st.getLong(7),
                        ghiChu = st.getText(8)
                    )
                )
            }
        }

        val tienGioHienTai = run {
            var sanDg = 0L
            var sanMoMs = 0L
            var sanTgBd = ""
            var sanTt = ""
            var sanMonMdId = 0L
            var sanMonMdTen = ""
            conn.prepare(
                "SELECT don_gia_gio, mo_luc_ms, tg_bat_dau, tinh_trang, COALESCE(id_mon_mdinh, 0), COALESCE(ten_mon_mdinh, '') FROM danh_sach_san WHERE id_ban = ?"
            ).use { st ->
                st.bindLong(1, idBan)
                if (st.step()) {
                    sanDg = st.getLong(0)
                    sanMoMs = st.getLong(1)
                    sanTgBd = st.getText(2)
                    sanTt = st.getText(3)
                    sanMonMdId = st.getLong(4)
                    sanMonMdTen = st.getText(5)
                }
            }
            if (sanTt == "DANG_THUE") {
                val mins = computeElapsedMinutes(sanMoMs, sanTgBd)
                computeEffectiveTienGioInternal(conn, sanDg, sanMonMdId, sanMonMdTen, sanMoMs, sanTgBd, mins, true).tienGio
            } else 0L
        }

        val tongTruocGiam = tienGioHienTai + regularItems.sumOf { it.thanhTien }
        if (tongTruocGiam <= 0L) {
            if (strictValidate) throw Exception("Hóa đơn chưa có món hoặc tiền giờ nào để áp dụng khuyến mãi!")
            conn.prepare("UPDATE hoa_don SET id_kmai = 0, giam_gia = 0, ten_khuyen_mai = '' WHERE id_hdon = ?").use { st ->
                st.bindLong(1, idHdon)
                st.step()
            }
            return Triple(0L, "", emptyList())
        }

        // TẦNG 1: Khuyến mãi theo món trên giá gốc
        var tier1Lines = emptyList<D_FOOD_HDON_CTIET>()
        var giamTang1 = 0L
        if (tier1Km != null) {
            if (tongTruocGiam < tier1Km.donToiThieu) {
                if (strictValidate) {
                    throw Exception("Đơn hàng chưa đạt mức tối thiểu ${groupThousands(tier1Km.donToiThieu)} đ của chương trình '${tier1Km.tenKm}'!")
                }
            } else {
                tier1Lines = tier1Km.tachDongKhuyenMaiTuOrder(regularItems, idHdonOverride = idHdon, tienGio = tienGioHienTai)
                if (tier1Lines.isEmpty() && strictValidate && tier2Km == null) {
                    throw Exception("Chưa có món nào trong hóa đơn thuộc danh sách được giảm của '${tier1Km.tenKm}'!")
                }
                giamTang1 = tier1Lines.sumOf { -it.thanhTien }.coerceIn(0L, tongTruocGiam)
            }
        }

        // TẦNG 2: Khuyến mãi toàn đơn / Voucher tính trên số tiền còn lại sau Tầng 1 (Waterfall)
        val conSauTang1 = (tongTruocGiam - giamTang1).coerceAtLeast(0L)
        var tier2Lines = emptyList<D_FOOD_HDON_CTIET>()
        var giamTang2 = 0L
        if (tier2Km != null) {
            if (conSauTang1 < tier2Km.donToiThieu) {
                if (strictValidate) {
                    val baseDesc = if (giamTang1 > 0L) "sau KM món (${groupThousands(conSauTang1)} đ)" else "(${groupThousands(conSauTang1)} đ)"
                    throw Exception("Giá trị đơn $baseDesc chưa đạt mức tối thiểu ${groupThousands(tier2Km.donToiThieu)} đ của '${tier2Km.tenKm}'!")
                }
            } else if (conSauTang1 > 0L) {
                tier2Lines = tier2Km.tachDongKhuyenMaiTang2(
                    conLaiSauTang1 = conSauTang1,
                    idHdon = idHdon,
                    isStackedAfterTier1 = giamTang1 > 0L
                )
                giamTang2 = tier2Lines.sumOf { -it.thanhTien }.coerceIn(0L, conSauTang1)
            }
        }

        val allPromoLines = tier1Lines + tier2Lines
        if (allPromoLines.isEmpty()) {
            if (strictValidate) {
                val names = listOfNotNull(tier1Km?.tenKm, tier2Km?.tenKm).joinToString(" + ")
                throw Exception("Hóa đơn hiện chưa phát sinh mức giảm nào cho '$names'!")
            }
            val keptKms = listOfNotNull(tier1Km, tier2Km)
            keptKms.forEach { k ->
                conn.prepare(
                    "INSERT OR REPLACE INTO hoa_don_khuyen_mai (id_hdon, id_km, tang, ten_km, so_tien_giam) VALUES (?, ?, ?, ?, 0)"
                ).use { st ->
                    st.bindLong(1, idHdon)
                    st.bindLong(2, k.idKm)
                    st.bindLong(3, k.tangKhuyenMai.toLong())
                    st.bindText(4, k.tenKm)
                    st.step()
                }
            }
            conn.prepare("UPDATE hoa_don SET id_kmai = ?, giam_gia = 0, ten_khuyen_mai = ? WHERE id_hdon = ?").use { st ->
                st.bindLong(1, keptKms.firstOrNull()?.idKm ?: 0L)
                st.bindText(2, keptKms.joinToString(" + ") { it.tenKm })
                st.bindLong(3, idHdon)
                st.step()
            }
            return Triple(0L, "", keptKms.map { it.idKm })
        }

        var baseHdctId = nextHdctIdInternal(conn)
        for (pLine in allPromoLines) {
            val pk = baseHdctId++
            conn.prepare(
                """
                INSERT INTO chi_tiet_mon (
                    id_hdct, id_hdon, id_ban, id_food, ten_food, dvi_tinh,
                    don_gia, so_luong, thanh_tien, ghi_chu,
                    gia_von_luc_ban, bao_hanh_thang, is_kmai, id_kmai, ptram_kmai
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 1, ?, ?)
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, pk)
                st.bindLong(2, idHdon)
                st.bindLong(3, idBan)
                st.bindLong(4, pLine.idFood)
                st.bindText(5, pLine.tenFood)
                st.bindText(6, pLine.dviTinh)
                st.bindLong(7, pLine.donGia)
                st.bindDouble(8, pLine.soLuong)
                st.bindLong(9, pLine.thanhTien)
                st.bindText(10, pLine.ghiChu)
                st.bindLong(11, pLine.idKmai)
                st.bindDouble(12, pLine.ptramKmai)
                st.step()
            }
        }

        val appliedEntries = mutableListOf<Triple<D_KHUYEN_MAI, Int, Long>>()
        if (tier1Km != null && giamTang1 > 0L) appliedEntries.add(Triple(tier1Km, 1, giamTang1))
        if (tier2Km != null && giamTang2 > 0L) appliedEntries.add(Triple(tier2Km, 2, giamTang2))

        for ((kmObj, tang, amt) in appliedEntries) {
            conn.prepare(
                "INSERT OR REPLACE INTO hoa_don_khuyen_mai (id_hdon, id_km, tang, ten_km, so_tien_giam) VALUES (?, ?, ?, ?, ?)"
            ).use { st ->
                st.bindLong(1, idHdon)
                st.bindLong(2, kmObj.idKm)
                st.bindLong(3, tang.toLong())
                st.bindText(4, kmObj.tenKm)
                st.bindLong(5, amt)
                st.step()
            }
        }

        val tongGiam = (giamTang1 + giamTang2).coerceIn(0L, tongTruocGiam)
        val combinedName = appliedEntries.joinToString(" + ") { it.first.tenKm }
        val primaryKmId = appliedEntries.firstOrNull()?.first?.idKm ?: 0L
        val appliedIds = appliedEntries.map { it.first.idKm }

        conn.prepare("UPDATE hoa_don SET id_kmai = ?, giam_gia = ?, ten_khuyen_mai = ? WHERE id_hdon = ?").use { st ->
            st.bindLong(1, primaryKmId)
            st.bindLong(2, tongGiam)
            st.bindText(3, combinedName)
            st.bindLong(4, idHdon)
            st.step()
        }
        return Triple(tongGiam, combinedName, appliedIds)
    }

    suspend fun apKhuyenMaiChoBan(
        idBan: Long,
        idKm: Long,
        actorUsername: String = ""
    ): ChiTietSanResponse = apNhieuKhuyenMaiChoBan(
        idBan = idBan,
        idKms = if (idKm > 0L) listOf(idKm) else emptyList(),
        actorUsername = actorUsername
    )

    suspend fun apNhieuKhuyenMaiChoBan(
        idBan: Long,
        idKms: List<Long>,
        actorUsername: String = ""
    ): ChiTietSanResponse = dbMutex.withLock {
        val conn = getOrOpenConnection()
        var idHdon = 0L
        var tinhTrang = ""
        conn.prepare("SELECT id_hdon_hien_tai, tinh_trang FROM danh_sach_san WHERE id_ban = ?").use { st ->
            st.bindLong(1, idBan)
            if (st.step()) {
                idHdon = st.getLong(0)
                tinhTrang = st.getText(1)
            }
        }
        if (tinhTrang != "DANG_THUE" || idHdon <= 0L) {
            throw Exception("Bàn/đơn chưa được mở hoặc chưa có món để áp dụng khuyến mãi!")
        }
        val cleanIds = idKms.filter { it > 0L }.distinct()
        rebuildKhuyenMaiLinesInternal(conn, idHdon, idBan, cleanIds, strictValidate = cleanIds.isNotEmpty())
        conn.prepare("UPDATE danh_sach_san SET da_chot_tinh_tien = 0 WHERE id_ban = ?").use { s ->
            s.bindLong(1, idBan)
            s.step()
        }
        conn.prepare("UPDATE hoa_don SET da_chot_tinh_tien = 0 WHERE id_hdon = ?").use { s ->
            s.bindLong(1, idHdon)
            s.step()
        }
        recalculateSanSummaryInternal(conn, idBan, idHdon)
        getChiTietSanInternal(conn, idBan)
    }

    suspend fun huyKhuyenMaiBan(
        idBan: Long,
        actorUsername: String = ""
    ): ChiTietSanResponse = dbMutex.withLock {
        val conn = getOrOpenConnection()
        var idHdon = 0L
        conn.prepare("SELECT id_hdon_hien_tai FROM danh_sach_san WHERE id_ban = ?").use { st ->
            st.bindLong(1, idBan)
            if (st.step()) idHdon = st.getLong(0)
        }
        if (idHdon > 0L) {
            rebuildKhuyenMaiLinesInternal(conn, idHdon, idBan, emptyList(), strictValidate = false)
            conn.prepare("UPDATE danh_sach_san SET da_chot_tinh_tien = 0 WHERE id_ban = ?").use { s ->
                s.bindLong(1, idBan)
                s.step()
            }
            conn.prepare("UPDATE hoa_don SET da_chot_tinh_tien = 0 WHERE id_hdon = ?").use { s ->
                s.bindLong(1, idHdon)
                s.step()
            }
            recalculateSanSummaryInternal(conn, idBan, idHdon)
        }
        getChiTietSanInternal(conn, idBan)
    }

    suspend fun getKhuyenMaiList(): List<D_KHUYEN_MAI> = withDbIo {
        val conn = getOrOpenConnection()
        loadAllKhuyenMaiInternal(conn)
    }

    suspend fun saveKhuyenMai(km: D_KHUYEN_MAI, actorUsername: String = ""): D_KHUYEN_MAI = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        val cleanTen = km.tenKm.trim()
        if (cleanTen.isBlank()) throw Exception("Vui lòng nhập tên chương trình khuyến mãi!")
        val isCashVoucher = km.loaiGiam.equals("SO_TIEN", ignoreCase = true)
        val cleanLoaiGiam = if (isCashVoucher) "SO_TIEN" else "PHAN_TRAM"
        val cleanPhamVi = if (isCashVoucher) "TOAN_DON" else if (km.phamVi.equals("TOAN_DON", ignoreCase = true) && km.chiTietMon.isEmpty()) "TOAN_DON" else "THEO_MON"

        val resolvedGiaTri: Double
        val resolvedPtDefault: Double
        if (isCashVoucher) {
            val amount = km.giaTri.roundToLong()
            if (amount <= 0L) {
                throw Exception("Số tiền giảm (phiếu giảm hóa đơn) phải lớn hơn 0 đ!")
            }
            resolvedGiaTri = amount.toDouble()
            resolvedPtDefault = 0.0
        } else {
            resolvedPtDefault = when {
                km.phanTramMacDinh > 0.0 -> km.phanTramMacDinh
                km.giaTri > 0.0 -> km.giaTri
                else -> 10.0
            }
            if (resolvedPtDefault <= 0.0 || resolvedPtDefault > 100.0) {
                throw Exception("Phần trăm mặc định phải nằm trong khoảng 0.5% - 100%!")
            }
            resolvedGiaTri = resolvedPtDefault
        }
        val cleanKth = if (km.khongThoiHan != 0) 1 else 0
        val cleanBd = if (cleanKth == 1) "" else (parseNgayVnToIso(km.ngayBatDau) ?: km.ngayBatDau.trim())
        val cleanKt = if (cleanKth == 1) "" else (parseNgayVnToIso(km.ngayKetThuc) ?: km.ngayKetThuc.trim())
        if (cleanKth == 0 && cleanBd.isNotBlank() && cleanKt.isNotBlank() && cleanKt < cleanBd) {
            throw Exception("Ngày kết thúc không được nhỏ hơn ngày bắt đầu!")
        }

        val resolvedId = if (km.idKm > 0L) km.idKm else Clock.System.now().toEpochMilliseconds()
        val resolvedMa = km.maKm.trim().uppercase().ifBlank { "KM${resolvedId % 10000}" }
        val cleanThu = km.thuApDung.trim().uppercase().ifBlank { "ALL" }
        val cleanMaxLuot = km.soLuotToiDa.coerceAtLeast(0)

        var existingDaDung = 0
        if (km.idKm > 0L) {
            conn.prepare("SELECT COALESCE(so_luot_da_dung, 0) FROM khuyen_mai WHERE id_km = ?").use { st ->
                st.bindLong(1, km.idKm)
                if (st.step()) existingDaDung = st.getLong(0).toInt()
            }
        }

        conn.prepare(
            """
            INSERT OR REPLACE INTO khuyen_mai (
                id_km, ma_km, ten_km, loai_giam, gia_tri, pham_vi, ds_id_mon,
                don_toi_thieu, ngay_bat_dau, ngay_ket_thuc,
                khong_thoi_han, thu_ap_dung, phan_tram_mac_dinh,
                so_luot_toi_da, so_luot_da_dung, cho_phep_cong_don, trang_thai, ghi_chu
            ) VALUES (?, ?, ?, ?, ?, ?, '', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, resolvedId)
            st.bindText(2, resolvedMa)
            st.bindText(3, cleanTen)
            st.bindText(4, cleanLoaiGiam)
            st.bindDouble(5, resolvedGiaTri)
            st.bindText(6, cleanPhamVi)
            st.bindLong(7, km.donToiThieu.coerceAtLeast(0L))
            st.bindText(8, cleanBd)
            st.bindText(9, cleanKt)
            st.bindLong(10, cleanKth.toLong())
            st.bindText(11, cleanThu)
            st.bindDouble(12, resolvedPtDefault)
            st.bindLong(13, cleanMaxLuot.toLong())
            st.bindLong(14, existingDaDung.toLong())
            st.bindLong(15, if (km.choPhepCongDon != 0) 1L else 0L)
            st.bindLong(16, if (km.trangThai != 0) 1L else 0L)
            st.bindText(17, km.ghiChu.trim())
            st.step()
        }

        if (isCashVoucher) {
            // Phiếu giảm tiền mặt áp trực tiếp lên hóa đơn, không gắn món lẻ
            conn.prepare("DELETE FROM khuyen_mai_ctiet WHERE id_km = ?").use { st ->
                st.bindLong(1, resolvedId)
                st.step()
            }
        } else if (km.idKm <= 0L && km.chiTietMon.isNotEmpty()) {
            // Nếu truyền kèm chiTietMon khi khởi tạo mới (VD gán sẵn từng món và % riêng), tự động lưu vào khuyen_mai_ctiet
            for (ct in km.chiTietMon) {
                if (ct.idFood > 0L && ct.phanTram > 0.0) {
                    conn.prepare(
                        """
                        INSERT INTO khuyen_mai_ctiet (id_km, id_food, phan_tram, ghi_chu)
                        VALUES (?, ?, ?, ?)
                        ON CONFLICT(id_km, id_food) DO UPDATE SET phan_tram = excluded.phan_tram, ghi_chu = excluded.ghi_chu
                        """.trimIndent()
                    ).use { st ->
                        st.bindLong(1, resolvedId)
                        st.bindLong(2, ct.idFood)
                        st.bindDouble(3, ct.phanTram.coerceIn(0.1, 100.0))
                        st.bindText(4, ct.ghiChu.trim())
                        st.step()
                    }
                }
            }
        }

        loadKhuyenMaiByIdInternal(conn, resolvedId) ?: km.copy(
            idKm = resolvedId,
            maKm = resolvedMa,
            tenKm = cleanTen,
            loaiGiam = cleanLoaiGiam,
            giaTri = resolvedGiaTri,
            phamVi = cleanPhamVi,
            phanTramMacDinh = resolvedPtDefault,
            soLuotToiDa = cleanMaxLuot,
            soLuotDaDung = existingDaDung
        )
    }

    suspend fun ganMonVaoKhuyenMai(
        idKm: Long,
        idFoods: List<Long>,
        phanTram: Double,
        ghiChu: String = "",
        actorUsername: String = ""
    ): D_KHUYEN_MAI = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        if (idKm <= 0L) throw Exception("Vui lòng chọn chương trình khuyến mãi trước!")
        val cleanIds = idFoods.filter { it > 0L }.distinct()
        if (cleanIds.isEmpty()) throw Exception("Vui lòng chọn ít nhất 1 món để gán vào khuyến mãi!")
        if (phanTram <= 0.0 || phanTram > 100.0) throw Exception("Mức giảm % phải nằm trong khoảng 0.5% - 100%!")

        for (fid in cleanIds) {
            conn.prepare(
                """
                INSERT INTO khuyen_mai_ctiet (id_km, id_food, phan_tram, ghi_chu)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(id_km, id_food) DO UPDATE SET phan_tram = excluded.phan_tram, ghi_chu = excluded.ghi_chu
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, idKm)
                st.bindLong(2, fid)
                st.bindDouble(3, phanTram)
                st.bindText(4, ghiChu.trim())
                st.step()
            }
        }
        loadKhuyenMaiByIdInternal(conn, idKm) ?: throw Exception("Không tìm thấy chương trình khuyến mãi!")
    }

    suspend fun capNhatPhanTramMonKm(
        idKm: Long,
        idFood: Long,
        phanTram: Double,
        actorUsername: String = ""
    ): D_KHUYEN_MAI = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        if (phanTram <= 0.0) {
            conn.prepare("DELETE FROM khuyen_mai_ctiet WHERE id_km = ? AND id_food = ?").use { st ->
                st.bindLong(1, idKm)
                st.bindLong(2, idFood)
                st.step()
            }
        } else {
            if (phanTram > 100.0) throw Exception("Mức giảm % không được vượt quá 100%!")
            conn.prepare("UPDATE khuyen_mai_ctiet SET phan_tram = ? WHERE id_km = ? AND id_food = ?").use { st ->
                st.bindDouble(1, phanTram)
                st.bindLong(2, idKm)
                st.bindLong(3, idFood)
                st.step()
            }
        }
        loadKhuyenMaiByIdInternal(conn, idKm) ?: throw Exception("Không tìm thấy chương trình khuyến mãi!")
    }

    suspend fun capNhatPhanTramTatCaMonKm(
        idKm: Long,
        phanTram: Double,
        actorUsername: String = ""
    ): D_KHUYEN_MAI = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        if (phanTram <= 0.0 || phanTram > 100.0) throw Exception("Mức giảm % phải nằm trong khoảng 0.5% - 100%!")
        conn.prepare("UPDATE khuyen_mai_ctiet SET phan_tram = ? WHERE id_km = ?").use { st ->
            st.bindDouble(1, phanTram)
            st.bindLong(2, idKm)
            st.step()
        }
        loadKhuyenMaiByIdInternal(conn, idKm) ?: throw Exception("Không tìm thấy chương trình khuyến mãi!")
    }

    suspend fun xoaMonKhoiKhuyenMai(
        idKm: Long,
        idFoods: List<Long>,
        actorUsername: String = ""
    ): D_KHUYEN_MAI = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        for (fid in idFoods.distinct()) {
            conn.prepare("DELETE FROM khuyen_mai_ctiet WHERE id_km = ? AND id_food = ?").use { st ->
                st.bindLong(1, idKm)
                st.bindLong(2, fid)
                st.step()
            }
        }
        loadKhuyenMaiByIdInternal(conn, idKm) ?: throw Exception("Không tìm thấy chương trình khuyến mãi!")
    }

    suspend fun toggleKhuyenMai(idKm: Long, active: Boolean, actorUsername: String = ""): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        conn.prepare("UPDATE khuyen_mai SET trang_thai = ? WHERE id_km = ?").use { st ->
            st.bindLong(1, if (active) 1L else 0L)
            st.bindLong(2, idKm)
            st.step()
        }
        true
    }

    suspend fun deleteKhuyenMai(idKm: Long, actorUsername: String = ""): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        var usedCount = 0L
        conn.prepare("SELECT COUNT(*) FROM hoa_don WHERE id_kmai = ?").use { st ->
            st.bindLong(1, idKm)
            if (st.step()) usedCount = st.getLong(0)
        }
        if (usedCount > 0L) {
            throw Exception("Chương trình đã được áp dụng trên $usedCount hóa đơn. Vui lòng TẠM TẮT thay vì xóa!")
        }
        conn.prepare("DELETE FROM khuyen_mai_ctiet WHERE id_km = ?").use { st ->
            st.bindLong(1, idKm)
            st.step()
        }
        conn.prepare("DELETE FROM khuyen_mai WHERE id_km = ?").use { st ->
            st.bindLong(1, idKm)
            st.step()
        }
        true
    }

    /**
     * Báo cáo chi tiết Doanh thu & Khuyến mãi (Đã khuyến mãi bao nhiêu, còn bao nhiêu lượt, và danh sách hóa đơn tách dòng KM).
     */
    suspend fun getDoanhThuVaKhuyenMaiReport(
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE
    ): DoanhThuKhuyenMaiReport = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val allKm = loadAllKhuyenMaiInternal(conn)

        // Lũy kế tổng tiền giảm toàn thời gian theo từng CTKM (hỗ trợ cả hóa đơn cộng dồn 2 tầng từ hoa_don_khuyen_mai và hóa đơn cũ)
        val lifetimeDiscountByKm = mutableMapOf<Long, Long>()
        val hdonKmEntriesByHdon = mutableMapOf<Long, MutableList<Triple<Long, String, Long>>>()
        conn.prepare(
            """
            SELECT hk.id_hdon, hk.id_km, hk.ten_km, hk.so_tien_giam
            FROM hoa_don_khuyen_mai hk
            INNER JOIN hoa_don h ON h.id_hdon = hk.id_hdon
            WHERE h.tinh_trang = 'DA_THANH_TOAN' AND hk.so_tien_giam > 0
            ORDER BY hk.tang ASC
            """.trimIndent()
        ).use { st ->
            while (st.step()) {
                val idHd = st.getLong(0)
                val idKm = st.getLong(1)
                val ten = st.getText(2)
                val amt = st.getLong(3)
                hdonKmEntriesByHdon.getOrPut(idHd) { mutableListOf() }.add(Triple(idKm, ten, amt))
                lifetimeDiscountByKm[idKm] = (lifetimeDiscountByKm[idKm] ?: 0L) + amt
            }
        }
        conn.prepare(
            """
            SELECT COALESCE(h.id_kmai, 0), COALESCE(SUM(h.giam_gia), 0)
            FROM hoa_don h
            WHERE h.tinh_trang = 'DA_THANH_TOAN'
              AND COALESCE(h.id_kmai, 0) > 0
              AND NOT EXISTS (SELECT 1 FROM hoa_don_khuyen_mai hk WHERE hk.id_hdon = h.id_hdon)
            GROUP BY COALESCE(h.id_kmai, 0)
            """.trimIndent()
        ).use { st ->
            while (st.step()) {
                val kId = st.getLong(0)
                lifetimeDiscountByKm[kId] = (lifetimeDiscountByKm[kId] ?: 0L) + st.getLong(1)
            }
        }

        data class RawInv(
            val idHdon: Long,
            val idBan: Long,
            val tenBan: String,
            val tenKhach: String,
            val ngayDat: String,
            val gioBd: String,
            val gioKt: String,
            val paidAt: Long,
            val tienGio: Long,
            val tienDichVu: Long,
            val tongTien: Long,
            val giamGia: Long,
            val idKmai: Long,
            val tenKm: String,
            val hinhThucTt: String,
            val nguoiThu: String,
            val tkThu: String,
            val maThietBi: String,
            val tenThietBi: String,
            val canhBaoTb: String,
            val daTamThu: Long,
            val tienKhachDua: Long,
            val tienThoi: Long
        )

        val rawInvoices = mutableListOf<RawInv>()
        conn.prepare(
            """
            SELECT id_hdon, id_ban, ten_ban, ten_khach, ngay_dat, gio_bat_dau, gio_ket_thuc,
                   COALESCE(NULLIF(paid_at, 0), created_at) AS ts,
                   COALESCE(tien_gio, 0), COALESCE(tien_dich_vu, 0), COALESCE(tong_tien, 0),
                   COALESCE(giam_gia, 0), COALESCE(id_kmai, 0), COALESCE(ten_khuyen_mai, ''),
                   COALESCE(hinh_thuc_tt, 'TIEN_MAT'), COALESCE(nguoi_thu_tien, ''), COALESCE(tai_khoan_thu, ''),
                   COALESCE(ma_thiet_bi, ''), COALESCE(ten_thiet_bi, ''), COALESCE(canh_bao_tb, ''),
                   COALESCE(da_tam_thu, 0), COALESCE(tien_khach_dua, 0), COALESCE(tien_thoi, 0)
            FROM hoa_don
            WHERE tinh_trang = 'DA_THANH_TOAN'
              AND COALESCE(NULLIF(paid_at, 0), created_at) >= ?
              AND COALESCE(NULLIF(paid_at, 0), created_at) <= ?
            ORDER BY ts DESC, id_hdon DESC
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, fromEpochMs)
            st.bindLong(2, toEpochMs)
            while (st.step()) {
                rawInvoices.add(
                    RawInv(
                        idHdon = st.getLong(0),
                        idBan = st.getLong(1),
                        tenBan = st.getText(2),
                        tenKhach = st.getText(3),
                        ngayDat = st.getText(4),
                        gioBd = st.getText(5),
                        gioKt = st.getText(6),
                        paidAt = st.getLong(7),
                        tienGio = st.getLong(8),
                        tienDichVu = st.getLong(9),
                        tongTien = st.getLong(10),
                        giamGia = st.getLong(11),
                        idKmai = st.getLong(12),
                        tenKm = st.getText(13),
                        hinhThucTt = st.getText(14).ifBlank { "TIEN_MAT" },
                        nguoiThu = st.getText(15),
                        tkThu = st.getText(16),
                        maThietBi = st.getText(17),
                        tenThietBi = st.getText(18),
                        canhBaoTb = st.getText(19),
                        daTamThu = st.getLong(20),
                        tienKhachDua = st.getLong(21),
                        tienThoi = st.getLong(22)
                    )
                )
            }
        }

        // Hóa đơn ĐÃ TÍNH TIỀN nhưng CHƯA THU TIỀN (tách riêng hoàn toàn khỏi Tổng doanh thu)
        data class RawUnpaidCalcInv(
            val idHdon: Long,
            val idBan: Long,
            val tenBan: String,
            val tenKhach: String,
            val ngayDat: String,
            val gioBd: String,
            val createdAt: Long,
            val tienGioDb: Long,
            val tongTienDb: Long,
            val giamGia: Long,
            val idKmai: Long,
            val tenKm: String,
            val nguoiTinhTien: String,
            val sanDonGiaGio: Long,
            val sanMoLucMs: Long,
            val sanTgBd: String,
            val sanTinhTrang: String,
            val sanIdMonMdinh: Long,
            val sanTenMonMdinh: String,
            val maThietBi: String,
            val tenThietBi: String,
            val canhBaoTb: String
        )

        val rawUnpaidCalc = mutableListOf<RawUnpaidCalcInv>()
        conn.prepare(
            """
            SELECT h.id_hdon, h.id_ban, h.ten_ban, h.ten_khach, h.ngay_dat, h.gio_bat_dau,
                   COALESCE(h.created_at, 0) AS ts,
                   COALESCE(h.tien_gio, 0), COALESCE(h.tong_tien, 0),
                   COALESCE(h.giam_gia, 0), COALESCE(h.id_kmai, 0), COALESCE(h.ten_khuyen_mai, ''),
                   COALESCE(h.nguoi_tinh_tien, ''),
                   COALESCE(s.don_gia_gio, 0), COALESCE(s.mo_luc_ms, 0), COALESCE(s.tg_bat_dau, ''), COALESCE(s.tinh_trang, ''),
                   COALESCE(s.id_mon_mdinh, 0), COALESCE(s.ten_mon_mdinh, ''),
                   COALESCE(h.ma_thiet_bi, ''), COALESCE(h.ten_thiet_bi, ''), COALESCE(h.canh_bao_tb, '')
            FROM hoa_don h
            LEFT JOIN danh_sach_san s ON s.id_hdon_hien_tai = h.id_hdon
            WHERE h.tinh_trang != 'DA_THANH_TOAN'
              AND h.tinh_trang != 'DAT_TRUOC'
              AND (COALESCE(h.da_chot_tinh_tien, 0) = 1 OR COALESCE(s.da_chot_tinh_tien, 0) = 1)
              AND (COALESCE(h.created_at, 0) >= ? OR s.id_hdon_hien_tai IS NOT NULL)
              AND COALESCE(h.created_at, 0) <= ?
            ORDER BY ts DESC, h.id_hdon DESC
            LIMIT 200
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, fromEpochMs)
            st.bindLong(2, toEpochMs)
            while (st.step()) {
                rawUnpaidCalc.add(
                    RawUnpaidCalcInv(
                        idHdon = st.getLong(0),
                        idBan = st.getLong(1),
                        tenBan = st.getText(2),
                        tenKhach = st.getText(3),
                        ngayDat = st.getText(4),
                        gioBd = st.getText(5),
                        createdAt = st.getLong(6),
                        tienGioDb = st.getLong(7),
                        tongTienDb = st.getLong(8),
                        giamGia = st.getLong(9),
                        idKmai = st.getLong(10),
                        tenKm = st.getText(11),
                        nguoiTinhTien = st.getText(12),
                        sanDonGiaGio = st.getLong(13),
                        sanMoLucMs = st.getLong(14),
                        sanTgBd = st.getText(15),
                        sanTinhTrang = st.getText(16),
                        sanIdMonMdinh = st.getLong(17),
                        sanTenMonMdinh = st.getText(18),
                        maThietBi = st.getText(19),
                        tenThietBi = st.getText(20),
                        canhBaoTb = st.getText(21)
                    )
                )
            }
        }

        val allInvIds = (rawInvoices.map { it.idHdon } + rawUnpaidCalc.map { it.idHdon }).distinct()
        val itemsByHdon = mutableMapOf<Long, MutableList<LastPaidReceiptItem>>()
        if (allInvIds.isNotEmpty()) {
            val idSetSql = allInvIds.joinToString(",")
            conn.prepare(
                """
                SELECT id_hdon, id_food, ten_food, dvi_tinh, don_gia, so_luong, thanh_tien,
                       COALESCE(is_kmai, 0), COALESCE(id_kmai, 0), COALESCE(ptram_kmai, 0)
                FROM chi_tiet_mon
                WHERE id_hdon IN ($idSetSql) AND COALESCE(id_nvien_huy, 0) = 0
                ORDER BY COALESCE(is_kmai, 0) ASC, id_hdct ASC
                """.trimIndent()
            ).use { st ->
                while (st.step()) {
                    val hid = st.getLong(0)
                    val dg = st.getLong(4)
                    val sl = st.getDouble(5)
                    val tt = st.getLong(6).let { if (it != 0L) it else (dg * sl).roundToLong() }
                    itemsByHdon.getOrPut(hid) { mutableListOf() }.add(
                        LastPaidReceiptItem(
                            idFood = st.getLong(1),
                            tenFood = st.getText(2),
                            dviTinh = st.getText(3),
                            donGia = dg,
                            soLuong = sl,
                            thanhTien = tt,
                            isKmai = st.getLong(7).toInt(),
                            idKmai = st.getLong(8),
                            ptramKmai = st.getDouble(9)
                        )
                    )
                }
            }
        }

        data class KmPeriodAcc(
            var soDon: Int = 0,
            var dtGoc: Long = 0L,
            var tienGiam: Long = 0L,
            var dtThuc: Long = 0L,
            var fallbackName: String = ""
        )
        val kmAccMap = mutableMapOf<Long, KmPeriodAcc>()

        var soHoaDonCoKm = 0
        var tongGoc = 0L
        var tongDaKm = 0L
        var tongThucThu = 0L
        var tienMat = 0L
        var chuyenKhoan = 0L

        val printSummaryByHdon = mutableMapOf<Long, Pair<Int, String>>()
        conn.prepare(
            """
            SELECT id_hdon, COUNT(*), MAX(thoi_gian_in)
            FROM hoa_don_lich_su_in
            GROUP BY id_hdon
            """.trimIndent()
        ).use { st ->
            while (st.step()) {
                printSummaryByHdon[st.getLong(0)] = st.getLong(1).toInt() to st.getText(2)
            }
        }

        val ptSplitByHdon = mutableMapOf<Long, Pair<Long, Long>>()
        if (rawInvoices.isNotEmpty()) {
            val paidIdSql = rawInvoices.joinToString(",") { it.idHdon.toString() }
            conn.prepare(
                """
                SELECT id_hdon,
                       COALESCE(SUM(CASE WHEN hinh_thuc = 'CHUYEN_KHOAN' THEN 0 ELSE so_tien END), 0),
                       COALESCE(SUM(CASE WHEN hinh_thuc = 'CHUYEN_KHOAN' THEN so_tien ELSE 0 END), 0)
                FROM phieu_thu
                WHERE id_hdon IN ($paidIdSql)
                GROUP BY id_hdon
                """.trimIndent()
            ).use { st ->
                while (st.step()) {
                    ptSplitByHdon[st.getLong(0)] = st.getLong(1) to st.getLong(2)
                }
            }
        }

        val invoiceRows = rawInvoices.map { inv ->
            val items = itemsByHdon[inv.idHdon] ?: emptyList()
            val kmSumFromLines = items.filter { it.isKhuyenMaiLine }.sumOf { -it.thanhTien }.coerceAtLeast(0L)
            val resolvedGiam = if (inv.giamGia > 0L) inv.giamGia else kmSumFromLines
            val resolvedIdKm = if (inv.idKmai > 0L) inv.idKmai else (items.firstOrNull { it.isKhuyenMaiLine }?.idKmai ?: 0L)
            val tienTruocKm = inv.tongTien + resolvedGiam
            val tienDvGoc = items.filter { !it.isKhuyenMaiLine }.sumOf { it.thanhTien }.let {
                if (it > 0L) it else (tienTruocKm - inv.tienGio).coerceAtLeast(0L)
            }

            // Tổng hợp chính xác Tiền mặt / Chuyển khoản từ phieu_thu (khớp cọc CK + trả nốt TM & hoàn cọc dư).
            // Chỉ fallback về hoa_don.hinh_thuc_tt cho hóa đơn cũ thiếu / lệch phiếu thu.
            val ptPair = ptSplitByHdon[inv.idHdon]
            val (invTm, invCk) = if (ptPair != null && (ptPair.first + ptPair.second) == inv.tongTien) {
                ptPair
            } else if (inv.hinhThucTt == "CHUYEN_KHOAN") {
                0L to inv.tongTien
            } else {
                inv.tongTien to 0L
            }

            tongGoc += tienTruocKm
            tongDaKm += resolvedGiam
            tongThucThu += inv.tongTien
            tienMat += invTm
            chuyenKhoan += invCk

            if (resolvedGiam > 0L || resolvedIdKm > 0L) {
                soHoaDonCoKm++
                val splitEntries = hdonKmEntriesByHdon[inv.idHdon]
                if (!splitEntries.isNullOrEmpty()) {
                    for ((kId, kName, kAmt) in splitEntries) {
                        val acc = kmAccMap.getOrPut(kId) {
                            KmPeriodAcc(fallbackName = kName.ifBlank { inv.tenKm.ifBlank { "Khuyến mãi" } })
                        }
                        acc.soDon++
                        acc.dtGoc += tienTruocKm
                        acc.tienGiam += kAmt
                        acc.dtThuc += inv.tongTien
                    }
                } else {
                    val acc = kmAccMap.getOrPut(resolvedIdKm) {
                        KmPeriodAcc(fallbackName = inv.tenKm.ifBlank { "Giảm giá trực tiếp" })
                    }
                    acc.soDon++
                    acc.dtGoc += tienTruocKm
                    acc.tienGiam += resolvedGiam
                    acc.dtThuc += inv.tongTien
                }
            }

            val printMeta = printSummaryByHdon[inv.idHdon]
            PaidInvoiceReportRow(
                idHdon = inv.idHdon,
                idBan = inv.idBan,
                tenBan = inv.tenBan,
                tenKhach = inv.tenKhach,
                ngayDat = inv.ngayDat,
                gioBatDau = inv.gioBd,
                gioKetThuc = inv.gioKt,
                paidAt = inv.paidAt,
                tienGio = inv.tienGio,
                tienDichVuGoc = tienDvGoc,
                tienTruocKm = tienTruocKm,
                giamGia = resolvedGiam,
                tongTien = inv.tongTien,
                idKmai = resolvedIdKm,
                tenKhuyenMai = inv.tenKm,
                hinhThucTt = inv.hinhThucTt,
                nguoiThuTien = inv.nguoiThu,
                taiKhoanThu = inv.tkThu,
                daTamThu = inv.daTamThu,
                tienMatDaThu = invTm,
                chuyenKhoanDaThu = invCk,
                tienKhachDua = inv.tienKhachDua,
                tienThoi = inv.tienThoi,
                soLanIn = printMeta?.first ?: 0,
                lanInCuoiLuc = printMeta?.second.orEmpty(),
                maThietBi = inv.maThietBi,
                tenThietBi = inv.tenThietBi,
                canhBaoTb = inv.canhBaoTb,
                items = items
            )
        }

        val programRows = mutableListOf<KhuyenMaiProgramReportRow>()
        val knownIds = allKm.map { it.idKm }.toSet()

        for (km in allKm) {
            val acc = kmAccMap[km.idKm]
            programRows.add(
                KhuyenMaiProgramReportRow(
                    idKm = km.idKm,
                    maKm = km.maKm,
                    tenKm = km.tenKm,
                    trangThai = km.trangThai,
                    soMonApDung = km.soMonHieuLuc,
                    nhanMucGiam = km.nhanMucGiam,
                    moTaThoiHan = km.moTaThoiHan,
                    moTaThuApDung = km.moTaThuApDung,
                    soLuotToiDa = km.soLuotToiDa,
                    soLuotDaDung = km.soLuotDaDung,
                    soLuotConLai = km.soLuotConLai,
                    soDonTrongKy = acc?.soDon ?: 0,
                    doanhThuGocTrongKy = acc?.dtGoc ?: 0L,
                    tienDaKhuyenMaiTrongKy = acc?.tienGiam ?: 0L,
                    doanhThuThucThuTrongKy = acc?.dtThuc ?: 0L,
                    tongTienDaGiamLuyKe = lifetimeDiscountByKm[km.idKm] ?: (acc?.tienGiam ?: 0L)
                )
            )
        }

        // Bổ sung các khoản giảm giá cũ / đã xóa CTKM nếu có phát sinh trong kỳ
        for ((kmId, acc) in kmAccMap) {
            if (kmId !in knownIds && acc.tienGiam > 0L) {
                programRows.add(
                    KhuyenMaiProgramReportRow(
                        idKm = kmId,
                        maKm = if (kmId > 0L) "KM$kmId" else "KHAC",
                        tenKm = acc.fallbackName.ifBlank { "Khuyến mãi khác" },
                        trangThai = 0,
                        soMonApDung = 0,
                        nhanMucGiam = "Theo hóa đơn",
                        moTaThoiHan = "—",
                        moTaThuApDung = "—",
                        soLuotToiDa = 0,
                        soLuotDaDung = acc.soDon,
                        soLuotConLai = -1,
                        soDonTrongKy = acc.soDon,
                        doanhThuGocTrongKy = acc.dtGoc,
                        tienDaKhuyenMaiTrongKy = acc.tienGiam,
                        doanhThuThucThuTrongKy = acc.dtThuc,
                        tongTienDaGiamLuyKe = lifetimeDiscountByKm[kmId] ?: acc.tienGiam
                    )
                )
            }
        }

        val unpaidCalcRows = rawUnpaidCalc.map { inv ->
            val items = itemsByHdon[inv.idHdon] ?: emptyList()
            val kmSumFromLines = items.filter { it.isKhuyenMaiLine }.sumOf { -it.thanhTien }.coerceAtLeast(0L)
            val resolvedGiam = maxOf(inv.giamGia, kmSumFromLines)
            val resolvedIdKm = if (inv.idKmai > 0L) inv.idKmai else (items.firstOrNull { it.isKhuyenMaiLine }?.idKmai ?: 0L)
            val liveTienGio = if (inv.sanTinhTrang == "DANG_THUE") {
                computeEffectiveTienGioInternal(
                    conn = conn,
                    donGiaGioSan = inv.sanDonGiaGio,
                    idMonMdinh = inv.sanIdMonMdinh,
                    tenMonMdinh = inv.sanTenMonMdinh,
                    moLucMs = inv.sanMoLucMs,
                    tgBatDau = inv.sanTgBd,
                    soPhutChoi = computeElapsedMinutes(inv.sanMoLucMs, inv.sanTgBd),
                    isActiveSession = true
                ).tienGio
            } else inv.tienGioDb
            val tienDvGoc = items.filter { !it.isKhuyenMaiLine }.sumOf { it.thanhTien }
            val tienTruocKm = liveTienGio + tienDvGoc
            val pendingTotal = (tienTruocKm - resolvedGiam).coerceAtLeast(0L).let {
                if (it > 0L) it else inv.tongTienDb
            }
            val printMeta = printSummaryByHdon[inv.idHdon]
            PaidInvoiceReportRow(
                idHdon = inv.idHdon,
                idBan = inv.idBan,
                tenBan = inv.tenBan,
                tenKhach = inv.tenKhach,
                ngayDat = inv.ngayDat,
                gioBatDau = inv.gioBd,
                gioKetThuc = inv.gioBd,
                paidAt = inv.createdAt,
                tienGio = liveTienGio,
                tienDichVuGoc = tienDvGoc,
                tienTruocKm = if (tienTruocKm > 0L) tienTruocKm else pendingTotal,
                giamGia = resolvedGiam,
                tongTien = pendingTotal,
                idKmai = resolvedIdKm,
                tenKhuyenMai = inv.tenKm,
                hinhThucTt = "CHUA_THU",
                nguoiThuTien = inv.nguoiTinhTien.ifBlank { "Chưa thu tiền" },
                taiKhoanThu = "",
                daThuTien = false,
                daChotTinhTien = true,
                nguoiTinhTien = inv.nguoiTinhTien,
                soLanIn = printMeta?.first ?: 0,
                lanInCuoiLuc = printMeta?.second.orEmpty(),
                maThietBi = inv.maThietBi,
                tenThietBi = inv.tenThietBi,
                canhBaoTb = inv.canhBaoTb,
                items = items
            )
        }
        val tongUnpaidCalc = unpaidCalcRows.sumOf { it.tongTien }

        DoanhThuKhuyenMaiReport(
            fromEpochMs = fromEpochMs,
            toEpochMs = toEpochMs,
            soHoaDonDaThu = invoiceRows.size,
            soHoaDonCoKhuyenMai = soHoaDonCoKm,
            tongDoanhThuGoc = tongGoc,
            tongTienDaKhuyenMai = tongDaKm,
            tongDoanhThuThucThu = tongThucThu,
            tienMatThucThu = tienMat,
            chuyenKhoanThucThu = chuyenKhoan,
            soHoaDonTinhTienChuaThu = unpaidCalcRows.size,
            tongTienTinhTienChuaThu = tongUnpaidCalc,
            danhSachHoaDonChuaThu = unpaidCalcRows,
            theoChuongTrinhKm = programRows.sortedWith(
                compareByDescending<KhuyenMaiProgramReportRow> { it.tienDaKhuyenMaiTrongKy }
                    .thenByDescending { it.trangThai }
                    .thenByDescending { it.soLuotDaDung }
            ),
            danhSachHoaDon = invoiceRows.take(500)
        )
    }

    /**
     * Thống kê các món đã hủy trên hóa đơn chưa thu tiền (lọc theo ID_NVIEN_HUY > 0).
     */
    suspend fun getThongKeHuyMonReport(
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE
    ): ThongKeHuyMonReport = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val list = mutableListOf<CancelledItemReportRow>()
        conn.prepare(
            """
            SELECT ct.id_hdct, ct.id_hdon, ct.id_ban,
                   COALESCE(NULLIF(h.ten_ban, ''), NULLIF(s.ten_ban, ''), 'Đơn #' || ct.id_hdon) AS ten_ban,
                   COALESCE(h.tinh_trang, 'DA_HUY_BAN') AS tinh_trang_hdon,
                   ct.id_food, ct.ten_food, ct.dvi_tinh, ct.don_gia, ct.so_luong, ct.thanh_tien,
                   ct.id_nvien_huy,
                   COALESCE(NULLIF(ct.ten_nvien_huy, ''), NULLIF(nv.ten_nhanvien, ''), 'NV #' || ct.id_nvien_huy) AS ten_nv_huy,
                   COALESCE(nv.vai_tro, '') AS vai_tro_huy,
                   COALESCE(ct.tg_huy, ''), COALESCE(ct.huy_luc_ms, 0), COALESCE(ct.ly_do_huy, '')
            FROM chi_tiet_mon ct
            LEFT JOIN hoa_don h ON h.id_hdon = ct.id_hdon
            LEFT JOIN danh_sach_san s ON s.id_ban = ct.id_ban
            LEFT JOIN nhan_vien nv ON nv.id_nhanvien = ct.id_nvien_huy
            WHERE COALESCE(ct.id_nvien_huy, 0) > 0
              AND COALESCE(ct.huy_luc_ms, 0) >= ?
              AND COALESCE(ct.huy_luc_ms, 0) <= ?
            ORDER BY COALESCE(ct.huy_luc_ms, 0) DESC, ct.id_hdct DESC
            LIMIT 500
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, fromEpochMs)
            st.bindLong(2, toEpochMs)
            while (st.step()) {
                val dg = st.getLong(8)
                val sl = st.getDouble(9)
                val tt = st.getLong(10).let { if (it != 0L) it else (dg * sl).roundToLong() }
                list.add(
                    CancelledItemReportRow(
                        idHdct = st.getLong(0),
                        idHdon = st.getLong(1),
                        idBan = st.getLong(2),
                        tenBan = st.getText(3),
                        tinhTrangHdon = st.getText(4),
                        idFood = st.getLong(5),
                        tenFood = st.getText(6),
                        dviTinh = st.getText(7),
                        donGia = dg,
                        soLuong = sl,
                        thanhTien = tt,
                        idNvienHuy = st.getLong(11),
                        tenNvienHuy = st.getText(12),
                        vaiTroHuy = st.getText(13),
                        tgHuy = st.getText(14),
                        huyLucMs = st.getLong(15),
                        lyDoHuy = st.getText(16)
                    )
                )
            }
        }

        val byStaff = list.groupBy { it.idNvienHuy }.map { (nvId, rows) ->
            val first = rows.first()
            CancelledByStaffSummary(
                idNvienHuy = nvId,
                tenNvienHuy = first.tenNvienHuy,
                vaiTro = first.vaiTroHuy,
                soLanHuy = rows.size,
                tongSoLuongHuy = rows.sumOf { it.soLuong },
                tongTienHuy = rows.sumOf { it.thanhTien }
            )
        }.sortedByDescending { it.tongTienHuy }

        ThongKeHuyMonReport(
            fromEpochMs = fromEpochMs,
            toEpochMs = toEpochMs,
            tongSoLanHuy = list.size,
            tongSoLuongHuy = list.sumOf { it.soLuong },
            tongTienHuy = list.sumOf { it.thanhTien },
            theoNhanVien = byStaff,
            danhSachHuy = list
        )
    }

    /**
     * Xuất toàn bộ trạng thái SQLite thành đối tượng Snapshot chuẩn hóa để sao lưu File hoặc đẩy lên Máy chủ
     */
    suspend fun exportFullSnapshot(shopName: String = ""): SqliteFullBackupSnapshot = dbMutex.withLock {
        val conn = getOrOpenConnection()
        checkpointInternal(conn)

        val sans = mutableListOf<D_FOOD_BAN>()
        conn.prepare(
            """
            SELECT id_ban, ten_ban, loai_san, don_gia_gio, tinh_trang, id_hdon_hien_tai,
                   khach_dang_thue, sdt_khach, tg_bat_dau, mo_luc_ms, thoi_gian_da_choi,
                   so_luong_mon, tong_tien_tam_tinh, ten_kvuc, id_mon_mdinh, ten_mon_mdinh,
                   is_mangve, stt, kich_thuoc, so_cho, vi_tri, ghi_chu, da_tam_thu, da_chot_tinh_tien
            FROM danh_sach_san ORDER BY stt ASC, id_ban ASC
            """.trimIndent()
        ).use { stmt ->
            while (stmt.step()) {
                sans.add(readSanRow(stmt).first)
            }
        }

        val menus = getAllMonInternal(conn)

        val bookings = mutableListOf<D_FOOD_HDON>()
        val paidInvoices = mutableListOf<PaidInvoiceRecord>()
        conn.prepare(
            """
            SELECT id_hdon, id_ban, ten_ban, ngay_dat, gio_bat_dau, gio_ket_thuc,
                   ten_khach, sdt, tien_gio, tien_dich_vu, tong_tien, ghi_chu, tinh_trang, created_at, paid_at,
                   COALESCE(da_tam_thu, 0), COALESCE(hinh_thuc_tt, 'TIEN_MAT'), COALESCE(da_chot_tinh_tien, 0),
                   COALESCE(nguoi_mo, ''), COALESCE(nguoi_tinh_tien, ''), COALESCE(nguoi_thu_tien, ''),
                   COALESCE(tai_khoan_thu, ''), COALESCE(giam_gia, 0), COALESCE(ten_khuyen_mai, ''), COALESCE(id_kmai, 0), COALESCE(id_mon_gio, 0)
            FROM hoa_don ORDER BY id_hdon DESC
            """.trimIndent()
        ).use { stmt ->
            while (stmt.step()) {
                val status = stmt.getText(12)
                if (status == "DAT_TRUOC") {
                    bookings.add(
                        D_FOOD_HDON(
                            idHdon = stmt.getLong(0),
                            idBan = stmt.getLong(1),
                            tenBan = stmt.getText(2),
                            ngayDat = stmt.getText(3),
                            gioBatDau = stmt.getText(4),
                            gioKetThuc = stmt.getText(5),
                            tenKhach = stmt.getText(6),
                            sdt = stmt.getText(7),
                            tienCoc = stmt.getLong(10),
                            ghiChu = stmt.getText(11),
                            tinhTrang = status
                        )
                    )
                } else {
                    paidInvoices.add(
                        PaidInvoiceRecord(
                            idHdon = stmt.getLong(0),
                            idBan = stmt.getLong(1),
                            tenBan = stmt.getText(2),
                            ngayDat = stmt.getText(3),
                            gioBatDau = stmt.getText(4),
                            gioKetThuc = stmt.getText(5),
                            tenKhach = stmt.getText(6),
                            sdt = stmt.getText(7),
                            tienGio = stmt.getLong(8),
                            tienDichVu = stmt.getLong(9),
                            tongTien = stmt.getLong(10),
                            ghiChu = stmt.getText(11),
                            tinhTrang = status,
                            createdAt = stmt.getLong(13),
                            paidAt = stmt.getLong(14),
                            daTamThu = stmt.getLong(15),
                            hinhThucTt = stmt.getText(16).ifBlank { "TIEN_MAT" },
                            daChotTinhTien = stmt.getLong(17).toInt(),
                            nguoiMo = stmt.getText(18),
                            nguoiTinhTien = stmt.getText(19),
                            nguoiThuTien = stmt.getText(20),
                            taiKhoanThu = stmt.getText(21),
                            giamGia = stmt.getLong(22),
                            tenKhuyenMai = stmt.getText(23),
                            idKmai = stmt.getLong(24),
                            idMonGio = stmt.getLong(25)
                        )
                    )
                }
            }
        }

        val activeOrders = mutableMapOf<Long, MutableList<D_FOOD_HDON_CTIET>>()
        conn.prepare(
            """
            SELECT id_hdct, id_hdon, id_ban, id_food, ten_food, dvi_tinh, don_gia, so_luong, thanh_tien, ghi_chu,
                   COALESCE(id_nvien_huy, 0), COALESCE(ten_nvien_huy, ''), COALESCE(tg_huy, ''), COALESCE(huy_luc_ms, 0), COALESCE(ly_do_huy, ''),
                   COALESCE(gia_von_luc_ban, 0), COALESCE(bao_hanh_thang, 0), COALESCE(is_kmai, 0), COALESCE(id_kmai, 0), COALESCE(ptram_kmai, 0)
            FROM chi_tiet_mon
            """.trimIndent()
        ).use { stmt ->
            while (stmt.step()) {
                val idHdon = stmt.getLong(1)
                val item = D_FOOD_HDON_CTIET(
                    idHdct = stmt.getLong(0),
                    idHdon = idHdon,
                    idFood = stmt.getLong(3),
                    tenFood = stmt.getText(4),
                    dviTinh = stmt.getText(5),
                    donGia = stmt.getLong(6),
                    soLuong = stmt.getDouble(7),
                    thanhTienDb = stmt.getLong(8),
                    ghiChu = stmt.getText(9),
                    idNvienHuy = stmt.getLong(10),
                    tenNvienHuy = stmt.getText(11),
                    tgHuy = stmt.getText(12),
                    huyLucMs = stmt.getLong(13),
                    lyDoHuy = stmt.getText(14),
                    giaVonLucBan = stmt.getLong(15),
                    baoHanhThang = stmt.getLong(16).toInt(),
                    isKmai = stmt.getLong(17).toInt(),
                    idKmai = stmt.getLong(18),
                    ptramKmai = stmt.getDouble(19)
                )
                activeOrders.getOrPut(idHdon) { mutableListOf() }.add(item)
            }
        }

        val (khoVatTu, khoThanhPhan, khoPhieu) = LocalKhoService.exportKhoInternal(conn)

        val staffList = mutableListOf<D_NHANVIEN>()
        conn.prepare(
            "SELECT id_nhanvien, ma_quan, tai_khoan, ten_nhanvien, vai_tro, sdt, quyen_han, trang_thai, last_login, mat_khau, COALESCE(luong_thang, 0) FROM nhan_vien ORDER BY id_nhanvien ASC"
        ).use { st ->
            while (st.step()) {
                staffList.add(
                    D_NHANVIEN(
                        idNhanVien = st.getLong(0),
                        maQuan = st.getText(1),
                        tenDangNhap = st.getText(2),
                        tenNhanVien = st.getText(3),
                        loaiNhanVien = st.getText(4),
                        phone = st.getText(5),
                        quyenHan = st.getText(6),
                        trangThai = st.getLong(7).toInt(),
                        lastLogin = st.getLong(8),
                        matKhau = st.getText(9),
                        luongThang = st.getLong(10)
                    )
                )
            }
        }

        val phieuThuList = mutableListOf<D_PHIEU_THU>()
        conn.prepare(
            "SELECT id_phieu_thu, id_hdon, id_ban, ten_ban, loai_thu, so_tien, hinh_thuc, id_nhanvien, tai_khoan_nv, ten_nhanvien, ghi_chu, ngay, created_at, da_ban_giao, id_ban_giao FROM phieu_thu ORDER BY id_phieu_thu ASC"
        ).use { st ->
            while (st.step()) phieuThuList.add(readPhieuThuRow(st))
        }

        val banGiaoList = mutableListOf<D_BAN_GIAO_THU>()
        conn.prepare(
            "SELECT id_ban_giao, id_nhanvien, tai_khoan_nv, ten_nhanvien, so_phieu, tien_mat_he_thong, tien_chuyen_khoan, tien_thuc_nop, chenh_lech, nguoi_nhan_id, nguoi_nhan_ten, ghi_chu, ngay, created_at FROM phieu_ban_giao_thu ORDER BY id_ban_giao ASC"
        ).use { st ->
            while (st.step()) {
                banGiaoList.add(
                    D_BAN_GIAO_THU(
                        idBanGiao = st.getLong(0), idNhanVien = st.getLong(1), taiKhoanNv = st.getText(2),
                        tenNhanVien = st.getText(3), soPhieu = st.getLong(4).toInt(), tienMatHeThong = st.getLong(5),
                        tienChuyenKhoan = st.getLong(6), tienThucNop = st.getLong(7), chenhLech = st.getLong(8),
                        nguoiNhanId = st.getLong(9), nguoiNhanTen = st.getText(10), ghiChu = st.getText(11),
                        ngay = st.getText(12), createdAt = st.getLong(13)
                    )
                )
            }
        }

        val (nccList, phieuChiList) = LocalNccService.exportNccInternal(conn)
        val chiPhiList = queryAllChiPhiVanHanhInternal(conn)
        val khuyenMaiList = loadAllKhuyenMaiInternal(conn)

        SqliteFullBackupSnapshot(
            version = 6,
            exportedAt = currentDateTimeDisplay(),
            exportedTimestamp = Clock.System.now().toEpochMilliseconds(),
            maQuan = AppConfig.maQuan.ifBlank { "QUAN01" },
            shopName = shopName.ifBlank { com.kitsoft.quanlysan.config.ShopPreferences.shopName },
            businessModel = AppConfig.businessModel.name,
            danhSachSan = sans,
            monDichVu = menus,
            lichDatSan = bookings,
            chiTietMonDangMo = activeOrders,
            lichSuHoaDon = paidInvoices,
            vatTu = khoVatTu,
            thanhPhanMon = khoThanhPhan,
            phieuKho = khoPhieu,
            nhanVien = staffList,
            phieuThu = phieuThuList,
            banGiaoThu = banGiaoList,
            nhaCungCap = nccList,
            phieuChiNcc = phieuChiList,
            chiPhiVanHanh = chiPhiList,
            khuyenMai = khuyenMaiList,
            operatingModeCode = com.kitsoft.quanlysan.config.OperatingMode.cheDo.code,
            operatingFlagsRaw = com.kitsoft.quanlysan.config.OperatingMode.encodeFlags()
        )
    }

    /**
     * Khôi phục / Đồng bộ dữ liệu từ Snapshot (File sao lưu hoặc tải từ Máy chủ về SQLite)
     */
    suspend fun importSnapshot(
        snapshot: SqliteFullBackupSnapshot,
        replaceExisting: Boolean = true
    ): SqliteDbStats = dbMutex.withLock {
        val conn = getOrOpenConnection()
        try {
            conn.execSQL("BEGIN TRANSACTION;")
            if (replaceExisting) {
                conn.execSQL("DELETE FROM chi_tiet_mon;")
                conn.execSQL("DELETE FROM hoa_don;")
                conn.execSQL("DELETE FROM danh_sach_san;")
                conn.execSQL("DELETE FROM mon_khung_gio;")
                conn.execSQL("DELETE FROM mon_dich_vu;")
            }

            snapshot.danhSachSan.forEach { san ->
                upsertSanInternal(conn, san)
            }
            snapshot.monDichVu.forEach { mon ->
                upsertMonInternal(conn, mon)
            }
            snapshot.lichDatSan.forEach { b ->
                conn.prepare(
                    """
                    INSERT OR REPLACE INTO hoa_don (
                        id_hdon, id_ban, ten_ban, ngay_dat, gio_bat_dau, gio_ket_thuc,
                        ten_khach, sdt, tien_gio, tien_dich_vu, tong_tien, ghi_chu, tinh_trang, created_at, paid_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, 0, ?, ?, ?, ?, 0)
                    """.trimIndent()
                ).use { stmt ->
                    stmt.bindLong(1, b.idHdon)
                    stmt.bindLong(2, b.idBan)
                    stmt.bindText(3, b.tenBan)
                    stmt.bindText(4, b.ngayDat)
                    stmt.bindText(5, b.gioBatDau)
                    stmt.bindText(6, b.gioKetThuc)
                    stmt.bindText(7, b.tenKhach)
                    stmt.bindText(8, b.sdt)
                    stmt.bindLong(9, b.tienCoc)
                    stmt.bindText(10, b.ghiChu)
                    stmt.bindText(11, b.tinhTrang.ifBlank { "DAT_TRUOC" })
                    stmt.bindLong(12, b.idHdon)
                    stmt.step()
                }
            }
            snapshot.lichSuHoaDon.forEach { inv ->
                conn.prepare(
                    """
                    INSERT OR REPLACE INTO hoa_don (
                        id_hdon, id_ban, ten_ban, ngay_dat, gio_bat_dau, gio_ket_thuc,
                        ten_khach, sdt, tien_gio, tien_dich_vu, tong_tien, ghi_chu, tinh_trang, created_at, paid_at,
                        da_tam_thu, hinh_thuc_tt, da_chot_tinh_tien, nguoi_mo, nguoi_tinh_tien, nguoi_thu_tien, tai_khoan_thu,
                        giam_gia, ten_khuyen_mai, id_kmai, id_mon_gio
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent()
                ).use { stmt ->
                    stmt.bindLong(1, inv.idHdon)
                    stmt.bindLong(2, inv.idBan)
                    stmt.bindText(3, inv.tenBan)
                    stmt.bindText(4, inv.ngayDat)
                    stmt.bindText(5, inv.gioBatDau)
                    stmt.bindText(6, inv.gioKetThuc)
                    stmt.bindText(7, inv.tenKhach)
                    stmt.bindText(8, inv.sdt)
                    stmt.bindLong(9, inv.tienGio)
                    stmt.bindLong(10, inv.tienDichVu)
                    stmt.bindLong(11, inv.tongTien)
                    stmt.bindText(12, inv.ghiChu)
                    stmt.bindText(13, inv.tinhTrang)
                    stmt.bindLong(14, inv.createdAt)
                    stmt.bindLong(15, inv.paidAt)
                    stmt.bindLong(16, inv.daTamThu)
                    stmt.bindText(17, inv.hinhThucTt.ifBlank { "TIEN_MAT" })
                    stmt.bindLong(18, inv.daChotTinhTien.toLong())
                    stmt.bindText(19, inv.nguoiMo)
                    stmt.bindText(20, inv.nguoiTinhTien)
                    stmt.bindText(21, inv.nguoiThuTien)
                    stmt.bindText(22, inv.taiKhoanThu)
                    stmt.bindLong(23, inv.giamGia)
                    stmt.bindText(24, inv.tenKhuyenMai)
                    stmt.bindLong(25, inv.idKmai)
                    stmt.bindLong(26, inv.idMonGio)
                    stmt.step()
                }
            }
            snapshot.chiTietMonDangMo.forEach { (hdonId, items) ->
                val banId = snapshot.danhSachSan.firstOrNull { it.idHdonHienTai == hdonId }?.idBan
                    ?: snapshot.lichSuHoaDon.firstOrNull { it.idHdon == hdonId }?.idBan
                    ?: 0L
                items.forEach { item ->
                    val pk = if (item.idHdct > 0L) item.idHdct else (hdonId + item.idFood)
                    conn.prepare(
                        """
                        INSERT OR REPLACE INTO chi_tiet_mon (
                            id_hdct, id_hdon, id_ban, id_food, ten_food, dvi_tinh, don_gia, so_luong, thanh_tien, ghi_chu,
                            id_nvien_huy, ten_nvien_huy, tg_huy, huy_luc_ms, ly_do_huy,
                            gia_von_luc_ban, bao_hanh_thang, is_kmai, id_kmai, ptram_kmai
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.bindLong(1, pk)
                        stmt.bindLong(2, hdonId)
                        stmt.bindLong(3, banId)
                        stmt.bindLong(4, item.idFood)
                        stmt.bindText(5, item.tenFood)
                        stmt.bindText(6, item.dviTinh)
                        stmt.bindLong(7, item.donGia)
                        stmt.bindDouble(8, item.soLuong)
                        stmt.bindLong(9, item.thanhTien)
                        stmt.bindText(10, item.ghiChu)
                        stmt.bindLong(11, item.idNvienHuy)
                        stmt.bindText(12, item.tenNvienHuy)
                        stmt.bindText(13, item.tgHuy)
                        stmt.bindLong(14, item.huyLucMs)
                        stmt.bindText(15, item.lyDoHuy)
                        stmt.bindLong(16, item.giaVonLucBan)
                        stmt.bindLong(17, item.baoHanhThang.toLong())
                        stmt.bindLong(18, item.isKmai.toLong())
                        stmt.bindLong(19, item.idKmai)
                        stmt.bindDouble(20, item.ptramKmai)
                        stmt.step()
                    }
                }
            }
            if (snapshot.khuyenMai.isNotEmpty() || replaceExisting) {
                if (replaceExisting) {
                    conn.execSQL("DELETE FROM khuyen_mai_ctiet;")
                    conn.execSQL("DELETE FROM khuyen_mai;")
                }
                snapshot.khuyenMai.forEach { km ->
                    conn.prepare(
                        """
                        INSERT OR REPLACE INTO khuyen_mai (
                            id_km, ma_km, ten_km, loai_giam, gia_tri, pham_vi, ds_id_mon,
                            don_toi_thieu, ngay_bat_dau, ngay_ket_thuc,
                            khong_thoi_han, thu_ap_dung, phan_tram_mac_dinh,
                            so_luot_toi_da, so_luot_da_dung, cho_phep_cong_don, trang_thai, ghi_chu
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent()
                    ).use { st ->
                        st.bindLong(1, km.idKm)
                        st.bindText(2, km.maKm)
                        st.bindText(3, km.tenKm)
                        st.bindText(4, km.loaiGiam.ifBlank { "PHAN_TRAM" })
                        st.bindDouble(5, km.giaTri)
                        st.bindText(6, km.phamVi.ifBlank { "THEO_MON" })
                        st.bindText(7, km.dsIdMon)
                        st.bindLong(8, km.donToiThieu)
                        st.bindText(9, km.ngayBatDau)
                        st.bindText(10, km.ngayKetThuc)
                        st.bindLong(11, km.khongThoiHan.toLong())
                        st.bindText(12, km.thuApDung.ifBlank { "ALL" })
                        st.bindDouble(13, km.phanTramMacDinh)
                        st.bindLong(14, km.soLuotToiDa.toLong())
                        st.bindLong(15, km.soLuotDaDung.toLong())
                        st.bindLong(16, km.choPhepCongDon.toLong())
                        st.bindLong(17, km.trangThai.toLong())
                        st.bindText(18, km.ghiChu)
                        st.step()
                    }
                    km.chiTietMon.forEach { ct ->
                        if (ct.idFood > 0L && ct.phanTram > 0.0) {
                            conn.prepare(
                                """
                                INSERT OR REPLACE INTO khuyen_mai_ctiet (id_km, id_food, phan_tram, ghi_chu)
                                VALUES (?, ?, ?, ?)
                                """.trimIndent()
                            ).use { st ->
                                st.bindLong(1, km.idKm)
                                st.bindLong(2, ct.idFood)
                                st.bindDouble(3, ct.phanTram)
                                st.bindText(4, ct.ghiChu)
                                st.step()
                            }
                        }
                    }
                }
            }
            if (snapshot.vatTu.isNotEmpty() || snapshot.thanhPhanMon.isNotEmpty() || snapshot.phieuKho.isNotEmpty()) {
                LocalKhoService.importKhoInternal(conn, snapshot.vatTu, snapshot.thanhPhanMon, snapshot.phieuKho, replaceExisting)
            }
            if (snapshot.nhaCungCap.isNotEmpty() || snapshot.phieuChiNcc.isNotEmpty()) {
                LocalNccService.importNccInternal(conn, snapshot.nhaCungCap, snapshot.phieuChiNcc, replaceExisting)
            }
            if (snapshot.nhanVien.isNotEmpty()) {
                if (replaceExisting) conn.execSQL("DELETE FROM nhan_vien;")
                snapshot.nhanVien.forEach { nv ->
                    conn.prepare(
                        """
                        INSERT OR REPLACE INTO nhan_vien (id_nhanvien, ma_quan, tai_khoan, mat_khau, ten_nhanvien, vai_tro, last_login, sdt, quyen_han, trang_thai, luong_thang)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent()
                    ).use { st ->
                        st.bindLong(1, nv.idNhanVien)
                        st.bindText(2, nv.maQuan.ifBlank { "QUAN01" })
                        st.bindText(3, nv.tenDangNhap)
                        st.bindText(4, PasswordHasher.hash(nv.matKhau.ifBlank { "123456" }))
                        st.bindText(5, nv.tenNhanVien)
                        st.bindText(6, nv.loaiNhanVien)
                        st.bindLong(7, nv.lastLogin)
                        st.bindText(8, nv.phone)
                        st.bindText(9, nv.quyenHan)
                        st.bindLong(10, nv.trangThai.toLong())
                        st.bindLong(11, nv.luongThang)
                        st.step()
                    }
                }
            }
            if (snapshot.phieuThu.isNotEmpty()) {
                if (replaceExisting) conn.execSQL("DELETE FROM phieu_thu;")
                snapshot.phieuThu.forEach { pt ->
                    conn.prepare(
                        """
                        INSERT OR REPLACE INTO phieu_thu (
                            id_phieu_thu, id_hdon, id_ban, ten_ban, loai_thu, so_tien, hinh_thuc,
                            id_nhanvien, tai_khoan_nv, ten_nhanvien, ghi_chu, ngay, created_at, da_ban_giao, id_ban_giao
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent()
                    ).use { st ->
                        st.bindLong(1, pt.idPhieuThu)
                        st.bindLong(2, pt.idHdon)
                        st.bindLong(3, pt.idBan)
                        st.bindText(4, pt.tenBan)
                        st.bindText(5, pt.loaiThu)
                        st.bindLong(6, pt.soTien)
                        st.bindText(7, pt.hinhThuc)
                        st.bindLong(8, pt.idNhanVien)
                        st.bindText(9, pt.taiKhoanNv)
                        st.bindText(10, pt.tenNhanVien)
                        st.bindText(11, pt.ghiChu)
                        st.bindText(12, pt.ngay)
                        st.bindLong(13, pt.createdAt)
                        st.bindLong(14, pt.daBanGiao.toLong())
                        st.bindLong(15, pt.idBanGiao)
                        st.step()
                    }
                }
            }
            if (snapshot.banGiaoThu.isNotEmpty()) {
                if (replaceExisting) conn.execSQL("DELETE FROM phieu_ban_giao_thu;")
                snapshot.banGiaoThu.forEach { bg ->
                    conn.prepare(
                        """
                        INSERT OR REPLACE INTO phieu_ban_giao_thu (
                            id_ban_giao, id_nhanvien, tai_khoan_nv, ten_nhanvien, so_phieu, tien_mat_he_thong,
                            tien_chuyen_khoan, tien_thuc_nop, chenh_lech, nguoi_nhan_id, nguoi_nhan_ten, ghi_chu, ngay, created_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent()
                    ).use { st ->
                        st.bindLong(1, bg.idBanGiao)
                        st.bindLong(2, bg.idNhanVien)
                        st.bindText(3, bg.taiKhoanNv)
                        st.bindText(4, bg.tenNhanVien)
                        st.bindLong(5, bg.soPhieu.toLong())
                        st.bindLong(6, bg.tienMatHeThong)
                        st.bindLong(7, bg.tienChuyenKhoan)
                        st.bindLong(8, bg.tienThucNop)
                        st.bindLong(9, bg.chenhLech)
                        st.bindLong(10, bg.nguoiNhanId)
                        st.bindText(11, bg.nguoiNhanTen)
                        st.bindText(12, bg.ghiChu)
                        st.bindText(13, bg.ngay)
                        st.bindLong(14, bg.createdAt)
                        st.step()
                    }
                }
            }
            if (snapshot.chiPhiVanHanh.isNotEmpty() || replaceExisting) {
                if (replaceExisting) conn.execSQL("DELETE FROM chi_phi_van_hanh;")
                snapshot.chiPhiVanHanh.forEach { cp ->
                    conn.prepare(
                        """
                        INSERT OR REPLACE INTO chi_phi_van_hanh (
                            id_chi_phi, loai_chi_phi, ten_khoan_chi, so_tien, chu_ky_phan_bo, ky_thang_nam,
                            id_nvien_nhan, ten_nvien_nhan, hinh_thuc_chi, ngay_chi, ghi_chu, nguoi_tao, created_at,
                            so_ngay_phan_bo, tu_ngay_epoch, den_ngay_epoch, nhan_khoang_tg
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent()
                    ).use { st ->
                        st.bindLong(1, cp.idChiPhi)
                        st.bindText(2, cp.loaiChiPhi)
                        st.bindText(3, cp.tenKhoanChi)
                        st.bindLong(4, cp.soTien)
                        st.bindText(5, cp.chuKyPhanBo)
                        st.bindText(6, cp.kyThangNam)
                        st.bindLong(7, cp.idNhanVienNhan)
                        st.bindText(8, cp.tenNhanVienNhan)
                        st.bindText(9, cp.hinhThucChi)
                        st.bindText(10, cp.ngayChi)
                        st.bindText(11, cp.ghiChu)
                        st.bindText(12, cp.nguoiTao)
                        st.bindLong(13, cp.createdAt)
                        st.bindLong(14, cp.soNgayPhanBo.toLong())
                        st.bindLong(15, cp.tuNgayEpochDay.toLong())
                        st.bindLong(16, cp.denNgayEpochDay.toLong())
                        st.bindText(17, cp.nhanKhoangThoiGian)
                        st.step()
                    }
                }
            }
            conn.execSQL("COMMIT;")
            checkpointInternal(conn)
            refreshTodayPaidCacheInternal(conn)
        } catch (ex: Exception) {
            runCatching { conn.execSQL("ROLLBACK;") }
            KitLog.e("LocalSqliteService", "Lỗi importSnapshot", ex)
            throw ex
        }
        PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
        readStatsInternal(conn)
    }

    // =========================================================================
    // SỔ CHI PHÍ VẬN HÀNH (LƯƠNG NV, MẶT BẰNG, ĐIỆN NƯỚC) & LỢI NHUẬN RÒNG
    // =========================================================================

    private fun queryAllChiPhiVanHanhInternal(conn: SQLiteConnection): List<D_CHI_PHI_VAN_HANH> {
        val list = mutableListOf<D_CHI_PHI_VAN_HANH>()
        val tz = TimeZone.currentSystemDefault()
        val nowMs = Clock.System.now().toEpochMilliseconds()
        conn.prepare(
            """
            SELECT id_chi_phi, loai_chi_phi, ten_khoan_chi, so_tien, chu_ky_phan_bo, ky_thang_nam,
                   id_nvien_nhan, ten_nvien_nhan, hinh_thuc_chi, ngay_chi, ghi_chu, nguoi_tao, created_at,
                   COALESCE(so_ngay_phan_bo, 0), COALESCE(tu_ngay_epoch, 0), COALESCE(den_ngay_epoch, 0), COALESCE(nhan_khoang_tg, '')
            FROM chi_phi_van_hanh
            ORDER BY created_at DESC, id_chi_phi DESC
            """.trimIndent()
        ).use { st ->
            while (st.step()) {
                val rawChuKy = st.getText(4)
                val rawKy = st.getText(5)
                val rawCreated = st.getLong(12)
                val rawSoNgay = st.getLong(13).toInt()
                val rawTuNgay = st.getLong(14).toInt()
                val rawDenNgay = st.getLong(15).toInt()
                val rawNhan = st.getText(16)

                val (normStart, normEnd, normDays, normLabel) = normalizeExpenseSchedule(
                    chuKy = rawChuKy,
                    kyThangNam = rawKy,
                    createdAtMs = if (rawCreated > 0L) rawCreated else nowMs,
                    rawSoNgay = rawSoNgay,
                    rawTuNgay = rawTuNgay,
                    rawDenNgay = rawDenNgay,
                    rawNhan = rawNhan,
                    tz = tz
                )

                list.add(
                    D_CHI_PHI_VAN_HANH(
                        idChiPhi = st.getLong(0),
                        loaiChiPhi = st.getText(1),
                        tenKhoanChi = st.getText(2),
                        soTien = st.getLong(3),
                        chuKyPhanBo = rawChuKy,
                        kyThangNam = rawKy,
                        idNhanVienNhan = st.getLong(6),
                        tenNhanVienNhan = st.getText(7),
                        hinhThucChi = st.getText(8),
                        ngayChi = st.getText(9),
                        ghiChu = st.getText(10),
                        nguoiTao = st.getText(11),
                        createdAt = rawCreated,
                        soNgayPhanBo = normDays,
                        tuNgayEpochDay = normStart,
                        denNgayEpochDay = normEnd,
                        nhanKhoangThoiGian = normLabel
                    )
                )
            }
        }
        return list
    }

    private data class NormalizedSchedule(
        val startEpochDay: Int,
        val endEpochDay: Int,
        val totalDays: Int,
        val label: String
    )

    private fun normalizeExpenseSchedule(
        chuKy: String,
        kyThangNam: String,
        createdAtMs: Long,
        rawSoNgay: Int,
        rawTuNgay: Int,
        rawDenNgay: Int,
        rawNhan: String,
        tz: TimeZone
    ): NormalizedSchedule {
        if (rawTuNgay > 0 && rawSoNgay > 0) {
            val days = rawSoNgay.coerceAtLeast(1)
            val endDay = if (rawDenNgay >= rawTuNgay) rawDenNgay else (rawTuNgay + days - 1)
            val span = (endDay - rawTuNgay + 1).coerceAtLeast(1)
            val lbl = rawNhan.trim().ifBlank {
                if (span == 1) "Trong ngày (1 ngày)" else "$span ngày"
            }
            return NormalizedSchedule(rawTuNgay, endDay, span, lbl)
        }
        if (chuKy.equals("PHAN_BO_THANG", ignoreCase = true)) {
            val monthRange = parseMonthYearEpochDays(kyThangNam)
            if (monthRange != null) {
                val (mStart, mEnd, daysInM) = monthRange
                val lbl = rawNhan.trim().ifBlank { "Tháng $kyThangNam ($daysInM ngày)" }
                return NormalizedSchedule(mStart, mEnd, daysInM, lbl)
            }
        }
        val createdDay = Instant.fromEpochMilliseconds(createdAtMs).toLocalDateTime(tz).date.toEpochDays()
        val days = rawSoNgay.coerceAtLeast(1)
        val endDay = createdDay + days - 1
        val lbl = rawNhan.trim().ifBlank {
            if (days == 1) "Trong ngày (1 ngày)" else "$days ngày"
        }
        return NormalizedSchedule(createdDay, endDay, days, lbl)
    }

    suspend fun getDanhSachChiPhiVanHanh(): List<D_CHI_PHI_VAN_HANH> = withDbIo {
        val conn = getOrOpenConnection()
        queryAllChiPhiVanHanhInternal(conn)
    }

    suspend fun themChiPhiVanHanh(
        loaiChiPhi: String,
        tenKhoanChi: String,
        soTien: Long,
        chuKyPhanBo: String = "MOT_LAN",
        kyThangNam: String = "",
        idNhanVienNhan: Long = 0L,
        tenNhanVienNhan: String = "",
        hinhThucChi: String = "TIEN_MAT",
        ghiChu: String = "",
        soNgayPhanBo: Int = 0,
        tuNgayEpochDay: Int = 0,
        nhanKhoangThoiGian: String = "",
        actorName: String = ""
    ): D_CHI_PHI_VAN_HANH = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val cleanTien = soTien.coerceAtLeast(0L)
        if (cleanTien <= 0L) throw IllegalArgumentException("Số tiền chi phí phải lớn hơn 0 đ!")
        val loaiEnum = LoaiChiPhiVanHanh.fromCode(loaiChiPhi)
        val cleanTen = tenKhoanChi.trim().ifBlank { loaiEnum.title }
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val tz = TimeZone.currentSystemDefault()
        val nowDt = Instant.fromEpochMilliseconds(nowMs).toLocalDateTime(tz)
        val todayDay = nowDt.date.toEpochDays()

        val (resolvedStart, resolvedEnd, resolvedDays, resolvedLabel) = when {
            tuNgayEpochDay > 0 || soNgayPhanBo > 0 -> {
                val sDay = if (tuNgayEpochDay > 0) tuNgayEpochDay else todayDay
                val days = soNgayPhanBo.coerceAtLeast(1)
                val eDay = sDay + days - 1
                val lbl = nhanKhoangThoiGian.trim().ifBlank {
                    if (days == 1) "Trong ngày (1 ngày)" else "$days ngày"
                }
                NormalizedSchedule(sDay, eDay, days, lbl)
            }
            chuKyPhanBo.equals("PHAN_BO_THANG", ignoreCase = true) -> {
                val defaultKy = "${nowDt.monthNumber.toString().padStart(2, '0')}/${nowDt.year}"
                val cleanKyTmp = kyThangNam.trim().ifBlank { defaultKy }
                val mRange = parseMonthYearEpochDays(cleanKyTmp)
                if (mRange != null) {
                    NormalizedSchedule(mRange.first, mRange.second, mRange.third, nhanKhoangThoiGian.trim().ifBlank { "Tháng $cleanKyTmp (${mRange.third} ngày)" })
                } else {
                    NormalizedSchedule(todayDay, todayDay + 29, 30, nhanKhoangThoiGian.trim().ifBlank { "1 tháng (30 ngày)" })
                }
            }
            else -> NormalizedSchedule(todayDay, todayDay, 1, nhanKhoangThoiGian.trim().ifBlank { "Trong ngày (1 ngày)" })
        }

        val startDt = kotlinx.datetime.LocalDate.fromEpochDays(resolvedStart)
        val cleanKy = kyThangNam.trim().ifBlank { "${startDt.monthNumber.toString().padStart(2, '0')}/${startDt.year}" }
        val cleanChuKy = when {
            resolvedDays > 1 && chuKyPhanBo.equals("PHAN_BO_THANG", ignoreCase = true) -> "PHAN_BO_THANG"
            resolvedDays > 1 -> "PHAN_BO_NGAY"
            else -> "MOT_LAN"
        }
        val cleanHt = if (hinhThucChi.equals("CHUYEN_KHOAN", ignoreCase = true)) "CHUYEN_KHOAN" else "TIEN_MAT"
        val ngayStr = currentDateTimeDisplay()
        val creator = actorName.trim().ifBlank { com.kitsoft.quanlysan.data.SessionManager.currentUser?.tenNhanVien ?: "Quản lý" }

        conn.prepare(
            """
            INSERT INTO chi_phi_van_hanh (
                loai_chi_phi, ten_khoan_chi, so_tien, chu_ky_phan_bo, ky_thang_nam,
                id_nvien_nhan, ten_nvien_nhan, hinh_thuc_chi, ngay_chi, ghi_chu, nguoi_tao, created_at,
                so_ngay_phan_bo, tu_ngay_epoch, den_ngay_epoch, nhan_khoang_tg
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { st ->
            st.bindText(1, loaiEnum.code)
            st.bindText(2, cleanTen)
            st.bindLong(3, cleanTien)
            st.bindText(4, cleanChuKy)
            st.bindText(5, cleanKy)
            st.bindLong(6, idNhanVienNhan)
            st.bindText(7, tenNhanVienNhan.trim())
            st.bindText(8, cleanHt)
            st.bindText(9, ngayStr)
            st.bindText(10, ghiChu.trim())
            st.bindText(11, creator)
            st.bindLong(12, nowMs)
            st.bindLong(13, resolvedDays.toLong())
            st.bindLong(14, resolvedStart.toLong())
            st.bindLong(15, resolvedEnd.toLong())
            st.bindText(16, resolvedLabel)
            st.step()
        }
        var newId = 0L
        conn.prepare("SELECT COALESCE(MAX(id_chi_phi), 0) FROM chi_phi_van_hanh").use { st ->
            if (st.step()) newId = st.getLong(0)
        }
        D_CHI_PHI_VAN_HANH(
            idChiPhi = newId,
            loaiChiPhi = loaiEnum.code,
            tenKhoanChi = cleanTen,
            soTien = cleanTien,
            chuKyPhanBo = cleanChuKy,
            kyThangNam = cleanKy,
            idNhanVienNhan = idNhanVienNhan,
            tenNhanVienNhan = tenNhanVienNhan.trim(),
            hinhThucChi = cleanHt,
            ngayChi = ngayStr,
            ghiChu = ghiChu.trim(),
            nguoiTao = creator,
            createdAt = nowMs,
            soNgayPhanBo = resolvedDays,
            tuNgayEpochDay = resolvedStart,
            denNgayEpochDay = resolvedEnd,
            nhanKhoangThoiGian = resolvedLabel
        )
    }

    suspend fun capNhatChiPhiVanHanh(
        idChiPhi: Long,
        loaiChiPhi: String,
        tenKhoanChi: String,
        soTien: Long,
        chuKyPhanBo: String = "PHAN_BO_NGAY",
        kyThangNam: String = "",
        idNhanVienNhan: Long = 0L,
        tenNhanVienNhan: String = "",
        hinhThucChi: String = "TIEN_MAT",
        ghiChu: String = "",
        soNgayPhanBo: Int = 1,
        tuNgayEpochDay: Int = 0,
        nhanKhoangThoiGian: String = ""
    ): D_CHI_PHI_VAN_HANH = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (idChiPhi <= 0L) throw IllegalArgumentException("Không tìm thấy mã phiếu chi cần sửa!")
        val cleanTien = soTien.coerceAtLeast(0L)
        if (cleanTien <= 0L) throw IllegalArgumentException("Số tiền chi phí phải lớn hơn 0 đ!")
        val loaiEnum = LoaiChiPhiVanHanh.fromCode(loaiChiPhi)
        val cleanTen = tenKhoanChi.trim().ifBlank { loaiEnum.title }
        val tz = TimeZone.currentSystemDefault()
        val todayDay = Clock.System.now().toLocalDateTime(tz).date.toEpochDays()

        val sDay = if (tuNgayEpochDay > 0) tuNgayEpochDay else todayDay
        val days = soNgayPhanBo.coerceAtLeast(1)
        val eDay = sDay + days - 1
        val resolvedLabel = nhanKhoangThoiGian.trim().ifBlank {
            if (days == 1) "Trong ngày (1 ngày)" else "$days ngày"
        }
        val startDt = kotlinx.datetime.LocalDate.fromEpochDays(sDay)
        val cleanKy = kyThangNam.trim().ifBlank { "${startDt.monthNumber.toString().padStart(2, '0')}/${startDt.year}" }
        val cleanChuKy = if (days > 1) "PHAN_BO_NGAY" else "MOT_LAN"
        val cleanHt = if (hinhThucChi.equals("CHUYEN_KHOAN", ignoreCase = true)) "CHUYEN_KHOAN" else "TIEN_MAT"

        var existingNgay = currentDateTimeDisplay()
        var existingCreator = "Quản lý"
        var existingCreatedAt = Clock.System.now().toEpochMilliseconds()
        conn.prepare("SELECT ngay_chi, nguoi_tao, created_at FROM chi_phi_van_hanh WHERE id_chi_phi = ?").use { st ->
            st.bindLong(1, idChiPhi)
            if (st.step()) {
                existingNgay = st.getText(0).ifBlank { existingNgay }
                existingCreator = st.getText(1).ifBlank { existingCreator }
                val c = st.getLong(2)
                if (c > 0L) existingCreatedAt = c
            }
        }

        conn.prepare(
            """
            UPDATE chi_phi_van_hanh
            SET loai_chi_phi = ?, ten_khoan_chi = ?, so_tien = ?, chu_ky_phan_bo = ?, ky_thang_nam = ?,
                id_nvien_nhan = ?, ten_nvien_nhan = ?, hinh_thuc_chi = ?, ghi_chu = ?,
                so_ngay_phan_bo = ?, tu_ngay_epoch = ?, den_ngay_epoch = ?, nhan_khoang_tg = ?
            WHERE id_chi_phi = ?
            """.trimIndent()
        ).use { st ->
            st.bindText(1, loaiEnum.code)
            st.bindText(2, cleanTen)
            st.bindLong(3, cleanTien)
            st.bindText(4, cleanChuKy)
            st.bindText(5, cleanKy)
            st.bindLong(6, idNhanVienNhan)
            st.bindText(7, tenNhanVienNhan.trim())
            st.bindText(8, cleanHt)
            st.bindText(9, ghiChu.trim())
            st.bindLong(10, days.toLong())
            st.bindLong(11, sDay.toLong())
            st.bindLong(12, eDay.toLong())
            st.bindText(13, resolvedLabel)
            st.bindLong(14, idChiPhi)
            st.step()
        }

        D_CHI_PHI_VAN_HANH(
            idChiPhi = idChiPhi,
            loaiChiPhi = loaiEnum.code,
            tenKhoanChi = cleanTen,
            soTien = cleanTien,
            chuKyPhanBo = cleanChuKy,
            kyThangNam = cleanKy,
            idNhanVienNhan = idNhanVienNhan,
            tenNhanVienNhan = tenNhanVienNhan.trim(),
            hinhThucChi = cleanHt,
            ngayChi = existingNgay,
            ghiChu = ghiChu.trim(),
            nguoiTao = existingCreator,
            createdAt = existingCreatedAt,
            soNgayPhanBo = days,
            tuNgayEpochDay = sDay,
            denNgayEpochDay = eDay,
            nhanKhoangThoiGian = resolvedLabel
        )
    }

    suspend fun xoaChiPhiVanHanh(idChiPhi: Long): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        conn.prepare("DELETE FROM chi_phi_van_hanh WHERE id_chi_phi = ?").use { st ->
            st.bindLong(1, idChiPhi)
            st.step()
        }
        true
    }

    /**
     * Đồng bộ hồi tố giá vốn từ danh mục món / định lượng hiện tại vào các dòng hóa đơn cũ có gia_von_luc_ban = 0
     */
    suspend fun dongBoGiaVonHoiTo(): Int = dbMutex.withLock {
        val conn = getOrOpenConnection()
        // Tính giá vốn chuẩn hiện tại cho từng món (ưu tiên định lượng thanh_phan_mon nếu có, không có thì lấy mon_dich_vu.gia_von)
        val costByFood = mutableMapOf<Long, Long>()
        conn.prepare("SELECT id_food, COALESCE(gia_von, 0) FROM mon_dich_vu").use { st ->
            while (st.step()) {
                val g = st.getLong(1)
                if (g > 0L) costByFood[st.getLong(0)] = g
            }
        }
        conn.prepare(
            """
            SELECT tp.id_food, SUM(tp.dinh_luong * COALESCE(vt.don_gia, 0))
            FROM thanh_phan_mon tp
            INNER JOIN vat_tu vt ON tp.id_vtu = vt.id_vtu
            GROUP BY tp.id_food
            """.trimIndent()
        ).use { st ->
            while (st.step()) {
                val recipeCost = st.getDouble(1).roundToLong()
                if (recipeCost > 0L) costByFood[st.getLong(0)] = recipeCost
            }
        }

        var updatedCount = 0
        costByFood.forEach { (fid, cost) ->
            if (cost > 0L) {
                var cnt = 0
                conn.prepare(
                    "SELECT COUNT(*) FROM chi_tiet_mon WHERE id_food = ? AND COALESCE(gia_von_luc_ban, 0) <= 0 AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0"
                ).use { st ->
                    st.bindLong(1, fid)
                    if (st.step()) cnt = st.getLong(0).toInt()
                }
                if (cnt > 0) {
                    conn.prepare(
                        "UPDATE chi_tiet_mon SET gia_von_luc_ban = ? WHERE id_food = ? AND COALESCE(gia_von_luc_ban, 0) <= 0 AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0"
                    ).use { st ->
                        st.bindLong(1, cost)
                        st.bindLong(2, fid)
                        st.step()
                    }
                    updatedCount += cnt
                }
            }
        }
        updatedCount
    }

    suspend fun getBaoCaoLoiNhuanRong(
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE
    ): LoiNhuanRongReport = withDbIo {
        val conn = getOrOpenConnection()
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val tz = TimeZone.currentSystemDefault()
        val todayDate = Instant.fromEpochMilliseconds(nowMs).toLocalDateTime(tz).date
        val todayEpochDay = todayDate.toEpochDays()

        var soHoaDon = 0
        var doanhThuThuan = 0L
        var tongKm = 0L
        var earliestHdonMs = Long.MAX_VALUE

        val revByDay = mutableMapOf<Int, Long>()
        val invCountByDay = mutableMapOf<Int, Int>()
        val hdonDayMap = mutableMapOf<Long, Int>()
        val cogsByDay = mutableMapOf<Int, Long>()

        conn.prepare(
            """
            SELECT id_hdon,
                   COALESCE(tong_tien, 0),
                   COALESCE(giam_gia, 0),
                   (CASE WHEN paid_at > 0 THEN paid_at ELSE created_at END)
            FROM hoa_don
            WHERE tinh_trang = 'DA_THANH_TOAN'
              AND (CASE WHEN paid_at > 0 THEN paid_at ELSE created_at END) >= ?
              AND (CASE WHEN paid_at > 0 THEN paid_at ELSE created_at END) <= ?
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, fromEpochMs)
            st.bindLong(2, toEpochMs)
            while (st.step()) {
                val idHdon = st.getLong(0)
                val tien = st.getLong(1)
                val km = st.getLong(2)
                val ts = st.getLong(3)
                soHoaDon++
                doanhThuThuan += tien
                tongKm += km
                if (ts > 0L && ts < earliestHdonMs) earliestHdonMs = ts
                val d = Instant.fromEpochMilliseconds(if (ts > 0L) ts else nowMs).toLocalDateTime(tz).date.toEpochDays()
                hdonDayMap[idHdon] = d
                revByDay[d] = (revByDay[d] ?: 0L) + tien
                invCountByDay[d] = (invCountByDay[d] ?: 0) + 1
            }
        }
        val doanhThuGop = doanhThuThuan + tongKm

        // Tính giá vốn hàng bán (COGS) & đếm dòng chưa có giá vốn (kèm gom theo từng ngày)
        var giaVonHangBan = 0L
        var missingCostRows = 0
        conn.prepare(
            """
            SELECT c.id_hdon,
                   c.so_luong,
                   COALESCE(c.gia_von_luc_ban, 0),
                   COALESCE(m.gia_von, 0),
                   COALESCE(m.quan_ly_ton, 1)
            FROM chi_tiet_mon c
            INNER JOIN hoa_don h ON c.id_hdon = h.id_hdon
            LEFT JOIN mon_dich_vu m ON c.id_food = m.id_food
            WHERE h.tinh_trang = 'DA_THANH_TOAN'
              AND (CASE WHEN h.paid_at > 0 THEN h.paid_at ELSE h.created_at END) >= ?
              AND (CASE WHEN h.paid_at > 0 THEN h.paid_at ELSE h.created_at END) <= ?
              AND COALESCE(c.is_kmai, 0) = 0
              AND COALESCE(c.id_nvien_huy, 0) = 0
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, fromEpochMs)
            st.bindLong(2, toEpochMs)
            while (st.step()) {
                val idHdon = st.getLong(0)
                val sl = st.getDouble(1)
                val gvLucBan = st.getLong(2)
                val gvMon = st.getLong(3)
                val qltMon = st.getLong(4)
                val unitCost = if (gvLucBan > 0L) gvLucBan else gvMon
                if (gvLucBan <= 0L && sl > 0.0 && (gvMon > 0L || qltMon != 0L)) {
                    missingCostRows++
                }
                if (unitCost > 0L && sl > 0.0) {
                    val lineCost = (sl * unitCost).roundToLong()
                    giaVonHangBan += lineCost
                    val d = hdonDayMap[idHdon]
                    if (d != null) {
                        cogsByDay[d] = (cogsByDay[d] ?: 0L) + lineCost
                    }
                }
            }
        }

        // Tính chi phí hao hụt kho (Xuất hủy, Xuất nội bộ, Kiểm kê hụt tồn) & tham khảo dòng tiền nhập kho thuần
        var chiPhiHaoHutKho = 0L
        var tongTienNhapKhoTrongKy = 0L
        val haoHutByDay = mutableMapOf<Int, Long>()
        var earliestKhoMs = Long.MAX_VALUE
        conn.prepare(
            """
            SELECT loai, so_luong, don_gia, COALESCE(thanh_tien, 0), COALESCE(created_at, 0)
            FROM phieu_kho
            WHERE COALESCE(created_at, 0) >= ? AND COALESCE(created_at, 0) <= ?
              AND loai IN ('XUAT_HUY', 'XUAT_NOI_BO', 'KIEM_KE', 'NHAP', 'XUAT_TRA_NCC')
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, fromEpochMs)
            st.bindLong(2, toEpochMs)
            while (st.step()) {
                val loai = st.getText(0)
                val sl = st.getDouble(1)
                val dg = st.getDouble(2)
                val tt = st.getLong(3)
                val ts = st.getLong(4)
                val valTien = if (tt > 0L) tt else kotlin.math.abs(sl * dg).roundToLong()
                when (loai) {
                    "XUAT_HUY", "XUAT_NOI_BO" -> if (valTien > 0L) {
                        chiPhiHaoHutKho += valTien
                        if (ts > 0L && ts < earliestKhoMs) earliestKhoMs = ts
                        val d = Instant.fromEpochMilliseconds(if (ts > 0L) ts else nowMs).toLocalDateTime(tz).date.toEpochDays()
                        haoHutByDay[d] = (haoHutByDay[d] ?: 0L) + valTien
                    }
                    "KIEM_KE" -> if (sl < -1e-6 && valTien > 0L) {
                        chiPhiHaoHutKho += valTien
                        if (ts > 0L && ts < earliestKhoMs) earliestKhoMs = ts
                        val d = Instant.fromEpochMilliseconds(if (ts > 0L) ts else nowMs).toLocalDateTime(tz).date.toEpochDays()
                        haoHutByDay[d] = (haoHutByDay[d] ?: 0L) + valTien
                    }
                    "NHAP" -> if (valTien > 0L) {
                        tongTienNhapKhoTrongKy += valTien
                    }
                    "XUAT_TRA_NCC" -> if (valTien > 0L) {
                        tongTienNhapKhoTrongKy -= valTien
                    }
                }
            }
        }
        tongTienNhapKhoTrongKy = tongTienNhapKhoTrongKy.coerceAtLeast(0L)

        val allChiPhi = queryAllChiPhiVanHanhInternal(conn)
        val earliestCpDay = allChiPhi.minOfOrNull { it.tuNgayEpochDay }?.takeIf { it > 0 } ?: Int.MAX_VALUE
        val earliestHdonDay = if (earliestHdonMs < Long.MAX_VALUE) {
            Instant.fromEpochMilliseconds(earliestHdonMs).toLocalDateTime(tz).date.toEpochDays()
        } else Int.MAX_VALUE
        val earliestKhoDay = if (earliestKhoMs < Long.MAX_VALUE) {
            Instant.fromEpochMilliseconds(earliestKhoMs).toLocalDateTime(tz).date.toEpochDays()
        } else Int.MAX_VALUE

        val minDataDay = minOf(earliestHdonDay, minOf(earliestCpDay, earliestKhoDay))
        val startEpochDay = when {
            fromEpochMs > 0L -> Instant.fromEpochMilliseconds(fromEpochMs).toLocalDateTime(tz).date.toEpochDays()
            minDataDay < Int.MAX_VALUE -> minDataDay.coerceAtLeast(todayEpochDay - 3650)
            else -> todayEpochDay
        }
        val effectiveEndMs = minOf(toEpochMs, nowMs).coerceAtLeast(fromEpochMs)
        val endEpochDay = Instant.fromEpochMilliseconds(effectiveEndMs).toLocalDateTime(tz).date.toEpochDays().coerceAtLeast(startEpochDay)
        val startDate = kotlinx.datetime.LocalDate.fromEpochDays(startEpochDay)
        val endDate = kotlinx.datetime.LocalDate.fromEpochDays(endEpochDay)
        val soNgayTrongKy = (endEpochDay - startEpochDay + 1).coerceAtLeast(1)

        var cpLuong = 0L
        var cpLuongDinhMucChuaChi = 0L
        var cpMatBang = 0L
        var cpDienNuoc = 0L
        var cpKhac = 0L
        var tongThucChi = 0L
        val visibleChiPhi = mutableListOf<D_CHI_PHI_VAN_HANH>()
        val paidSalaryStaffMonths = mutableSetOf<Pair<Long, String>>()

        allChiPhi.forEach { cp ->
            val sDay = cp.tuNgayEpochDay
            val eDay = if (cp.denNgayEpochDay >= sDay) cp.denNgayEpochDay else (sDay + cp.soNgayPhanBo.coerceAtLeast(1) - 1)
            val spanDays = (eDay - sDay + 1).coerceAtLeast(1)

            if (LoaiChiPhiVanHanh.fromCode(cp.loaiChiPhi) == LoaiChiPhiVanHanh.LUONG_NHAN_VIEN && cp.idNhanVienNhan > 0L) {
                val tenLower = cp.tenKhoanChi.let { com.kitsoft.quanlysan.utils.StringUtils.removeVietnameseAccents(it) }.lowercase()
                val isExtraPay = tenLower.contains("thuong") ||
                    tenLower.contains("tam ung") ||
                    tenLower.contains("phu cap") ||
                    tenLower.contains("tang ca") ||
                    tenLower.contains("hoa hong")
                if (!isExtraPay) {
                    if (cp.kyThangNam.isNotBlank()) {
                        paidSalaryStaffMonths.add(cp.idNhanVienNhan to cp.kyThangNam.trim())
                    }
                    if (sDay > 0) {
                        val sDt = kotlinx.datetime.LocalDate.fromEpochDays(sDay)
                        val eDt = kotlinx.datetime.LocalDate.fromEpochDays(eDay)
                        var y = sDt.year
                        var m = sDt.monthNumber
                        val maxYm = eDt.year * 12 + eDt.monthNumber
                        while (y * 12 + m <= maxYm) {
                            paidSalaryStaffMonths.add(cp.idNhanVienNhan to "${m.toString().padStart(2, '0')}/$y")
                            if (m == 12) { m = 1; y++ } else { m++ }
                        }
                    }
                }
            }

            val inDirectRange = cp.createdAt in fromEpochMs..toEpochMs
            if (inDirectRange) {
                tongThucChi += cp.soTien
            }

            val ovStart = maxOf(startEpochDay, sDay)
            val ovEnd = minOf(endEpochDay, eDay)
            val ovDays = (ovEnd - ovStart + 1).coerceAtLeast(0)
            val allocated = when {
                ovDays <= 0 -> 0L
                ovDays >= spanDays -> cp.soTien
                else -> ((cp.soTien.toDouble() * ovDays.toDouble()) / spanDays.toDouble()).roundToLong()
            }

            if (allocated > 0L || inDirectRange) {
                visibleChiPhi.add(cp)
            }
            if (allocated > 0L) {
                when (LoaiChiPhiVanHanh.fromCode(cp.loaiChiPhi)) {
                    LoaiChiPhiVanHanh.LUONG_NHAN_VIEN -> cpLuong += allocated
                    LoaiChiPhiVanHanh.THUE_MAT_BANG -> cpMatBang += allocated
                    LoaiChiPhiVanHanh.DIEN_NUOC_NET -> cpDienNuoc += allocated
                    else -> cpKhac += allocated
                }
            }
        }

        // Tự động phân bổ lương định mức tháng của nhân viên (nếu chưa có phiếu chi lương cho tháng đó)
        val staffSalaryProfiles = mutableListOf<Pair<Long, Long>>()
        conn.prepare("SELECT id_nhanvien, COALESCE(luong_thang, 0) FROM nhan_vien WHERE trang_thai = 1 AND COALESCE(luong_thang, 0) > 0").use { st ->
            while (st.step()) {
                staffSalaryProfiles.add(st.getLong(0) to st.getLong(1))
            }
        }
        if (staffSalaryProfiles.isNotEmpty()) {
            var curYear = startDate.year
            var curMonth = startDate.monthNumber
            val endYM = endDate.year * 12 + endDate.monthNumber
            while (curYear * 12 + curMonth <= endYM) {
                val kyStr = "${curMonth.toString().padStart(2, '0')}/$curYear"
                val monthRange = parseMonthYearEpochDays(kyStr)
                if (monthRange != null) {
                    val (mStartDay, mEndDay, daysInMonth) = monthRange
                    val ovStart = maxOf(startEpochDay, mStartDay)
                    val ovEnd = minOf(endEpochDay, mEndDay)
                    val ovDays = (ovEnd - ovStart + 1).coerceAtLeast(0)
                    if (ovDays > 0) {
                        staffSalaryProfiles.forEach { (nvId, luongThang) ->
                            if ((nvId to kyStr) !in paidSalaryStaffMonths) {
                                val part = if (ovDays >= daysInMonth) luongThang
                                else ((luongThang.toDouble() * ovDays.toDouble()) / daysInMonth.toDouble()).roundToLong()
                                cpLuongDinhMucChuaChi += part
                            }
                        }
                    }
                }
                if (curMonth == 12) {
                    curMonth = 1
                    curYear += 1
                } else {
                    curMonth += 1
                }
            }
            cpLuong += cpLuongDinhMucChuaChi
        }

        // Tính mức chi phí chia ngày của riêng ngày Hôm nay & Bảng Lợi Nhuận Theo Từng Ngày (tối đa 31 ngày gần nhất trong kỳ)
        fun computeDailyExpenseAt(day: Int): Pair<Long, Int> {
            var dayCost = 0L
            var activeCnt = 0
            allChiPhi.forEach { cp ->
                val sDay = cp.tuNgayEpochDay
                val eDay = if (cp.denNgayEpochDay >= sDay) cp.denNgayEpochDay else (sDay + cp.soNgayPhanBo.coerceAtLeast(1) - 1)
                if (day in sDay..eDay) {
                    activeCnt++
                    val span = (eDay - sDay + 1).coerceAtLeast(1)
                    dayCost += (cp.soTien.toDouble() / span.toDouble()).roundToLong()
                }
            }
            if (staffSalaryProfiles.isNotEmpty()) {
                val dt = kotlinx.datetime.LocalDate.fromEpochDays(day)
                val kyD = "${dt.monthNumber.toString().padStart(2, '0')}/${dt.year}"
                val daysInMD = parseMonthYearEpochDays(kyD)?.third ?: 30
                staffSalaryProfiles.forEach { (nvId, luongThang) ->
                    if ((nvId to kyD) !in paidSalaryStaffMonths) {
                        activeCnt++
                        dayCost += (luongThang.toDouble() / daysInMD.toDouble()).roundToLong()
                    }
                }
            }
            return dayCost to activeCnt
        }

        val (chiPhiHomNay, soKhoanHomNay) = computeDailyExpenseAt(todayEpochDay)

        val dailyRows = mutableListOf<LoiNhuanNgayRow>()
        val minBreakdownDay = maxOf(startEpochDay, endEpochDay - 30)
        for (d in endEpochDay downTo minBreakdownDay) {
            val dt = kotlinx.datetime.LocalDate.fromEpochDays(d)
            val dateStr = "${dt.dayOfMonth.toString().padStart(2, '0')}/${dt.monthNumber.toString().padStart(2, '0')}/${dt.year}"
            val label = when (d) {
                todayEpochDay -> "$dateStr (Hôm nay)"
                todayEpochDay - 1 -> "$dateStr (Hôm qua)"
                else -> dateStr
            }
            val revD = revByDay[d] ?: 0L
            val cogsD = cogsByDay[d] ?: 0L
            val grossD = revD - cogsD
            val (expD, _) = computeDailyExpenseAt(d)
            val lossD = haoHutByDay[d] ?: 0L
            dailyRows.add(
                LoiNhuanNgayRow(
                    epochDay = d,
                    ngayDisplay = label,
                    soHoaDon = invCountByDay[d] ?: 0,
                    doanhThuThuan = revD,
                    giaVon = cogsD,
                    laiGop = grossD,
                    chiPhiPhanBoNgay = expD,
                    haoHutKhoNgay = lossD,
                    loiNhuanRongNgay = grossD - expD - lossD
                )
            )
        }

        val laiGop = doanhThuThuan - giaVonHangBan
        val tongChiPhiTinh = cpLuong + cpMatBang + cpDienNuoc + cpKhac + chiPhiHaoHutKho
        val loiNhuanRong = laiGop - tongChiPhiTinh
        val marginPct = if (doanhThuThuan > 0L) {
            ((loiNhuanRong.toDouble() * 1000.0) / doanhThuThuan.toDouble()).roundToLong() / 10.0
        } else 0.0

        LoiNhuanRongReport(
            fromEpochMs = fromEpochMs,
            toEpochMs = toEpochMs,
            soNgayTrongKy = soNgayTrongKy,
            soHoaDonDaThu = soHoaDon,
            doanhThuGop = doanhThuGop,
            tongKhuyenMai = tongKm,
            doanhThuThuan = doanhThuThuan,
            giaVonHangBan = giaVonHangBan,
            soDongChuaCoGiaVon = missingCostRows,
            laiGop = laiGop,
            chiPhiLuongNhanVien = cpLuong,
            chiPhiLuongDinhMucChuaChi = cpLuongDinhMucChuaChi,
            chiPhiMatBang = cpMatBang,
            chiPhiDienNuocNet = cpDienNuoc,
            chiPhiKhac = cpKhac,
            chiPhiHaoHutKho = chiPhiHaoHutKho,
            tongTienNhapKhoTrongKy = tongTienNhapKhoTrongKy,
            tongChiPhiTinhLoiNhuan = tongChiPhiTinh,
            tongThucChiTrongKy = tongThucChi,
            loiNhuanRong = loiNhuanRong,
            tySuatLoiNhuanRongPct = marginPct,
            chiPhiMoiNgayHomNay = chiPhiHomNay,
            soKhoanDangPhanBoHomNay = soKhoanHomNay,
            danhSachChiPhi = visibleChiPhi,
            theoTungNgay = dailyRows
        )
    }

    private fun parseMonthYearEpochDays(kyThangNam: String): Triple<Int, Int, Int>? {
        return runCatching {
            val parts = kyThangNam.trim().split("/", "-")
            if (parts.size != 2) return null
            val m = parts[0].toInt()
            val y = parts[1].toInt()
            if (m !in 1..12 || y !in 2000..2100) return null
            val daysInMonth = when (m) {
                2 -> if (y % 4 == 0 && (y % 100 != 0 || y % 400 == 0)) 29 else 28
                4, 6, 9, 11 -> 30
                else -> 31
            }
            val firstDay = kotlinx.datetime.LocalDate(y, m, 1).toEpochDays()
            Triple(firstDay, firstDay + daysInMonth - 1, daysInMonth)
        }.getOrNull()
    }

    // =========================================================================
    // TRÌNH THUẬT SĨ CHUYỂN ĐỔI MÔ HÌNH (SHOP <-> CAFE / SÂN) & CHỐT TỒN ĐẦU KỲ
    // =========================================================================

    suspend fun chuyenDoiMoHinhNangCao(
        targetModel: BusinessModel,
        mapShopStockToVatTu: Boolean = true,
        createTablesCount: Int = 8,
        defaultHourlyPrice: Long = 60_000L,
        loadSamplePresetFromJson: Boolean = false
    ): SqliteDbStats {
        runCatching { BusinessPresetLoader.preloadPreset(targetModel, forceReload = true) }
        return dbMutex.withLock {
        val conn = getOrOpenConnection()
        val allMons = getAllMonInternal(conn)

        if (loadSamplePresetFromJson) {
            insertPresetDataInternal(conn, targetModel, clearExisting = false)
            if (!targetModel.isRetailShop) {
                runCatching { LocalKhoService.seedKhoIfNeeded(conn, force = false) }
            }
        }

        if (!targetModel.isRetailShop && mapShopStockToVatTu) {
            // Chuyển từ Shop -> Cafe / Sân: ánh xạ các mặt hàng đang quản lý tồn 1-1 sang Vật tư + Công thức định lượng 1-1
            allMons.filter { it.coQuanLyTon && (it.slTon > 0.0 || it.giaVon > 0L) }.forEach { mon ->
                val vtuId = 50_000L + mon.idFood
                val dvt = mon.dviTinh.ifBlank { "cái" }
                conn.prepare(
                    """
                    INSERT OR REPLACE INTO vat_tu (
                        id_vtu, ma_vtu, ten_vtu, dvi_tinh, don_gia, sl_ton, sl_toi_thieu, ten_nhom, ten_ncc, ghi_chu, ko_sdung
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'Tự động ánh xạ từ Shop', 0)
                    """.trimIndent()
                ).use { st ->
                    st.bindLong(1, vtuId)
                    st.bindText(2, "SP${mon.idFood}")
                    st.bindText(3, mon.tenFood)
                    st.bindText(4, dvt)
                    st.bindDouble(5, mon.giaVon.toDouble())
                    st.bindDouble(6, mon.slTon)
                    st.bindDouble(7, mon.slToiThieu)
                    st.bindText(8, mon.loai.ifBlank { "Hàng bán sẵn" })
                    st.bindText(9, mon.tenNcc)
                    st.step()
                }
                conn.prepare(
                    "INSERT OR REPLACE INTO thanh_phan_mon (id_food, id_vtu, dinh_luong) VALUES (?, ?, 1.0)"
                ).use { st ->
                    st.bindLong(1, mon.idFood)
                    st.bindLong(2, vtuId)
                    st.step()
                }
            }
        } else if (targetModel.isRetailShop) {
            // Chuyển sang Shop bán lẻ: đồng bộ ngược tồn 1-1 từ vat_tu nếu có liên kết 1-1
            conn.prepare(
                """
                SELECT tp.id_food, vt.sl_ton, vt.don_gia
                FROM thanh_phan_mon tp
                INNER JOIN vat_tu vt ON tp.id_vtu = vt.id_vtu
                GROUP BY tp.id_food
                HAVING COUNT(*) = 1 AND MAX(tp.dinh_luong) = 1.0
                """.trimIndent()
            ).use { st ->
                while (st.step()) {
                    val fid = st.getLong(0)
                    val ton = st.getDouble(1)
                    val gia = st.getDouble(2).roundToLong()
                    conn.prepare("UPDATE mon_dich_vu SET sl_ton = ?, gia_von = CASE WHEN gia_von <= 0 THEN ? ELSE gia_von END, quan_ly_ton = 1 WHERE id_food = ?").use { u ->
                        u.bindDouble(1, ton)
                        u.bindLong(2, gia)
                        u.bindLong(3, fid)
                        u.step()
                    }
                }
            }
            ensureWalkInTableInternal(conn)
        }

        // Khởi tạo sơ đồ Bàn / Sân nếu chuyển sang Cafe / Sân mà chưa có bàn thường nào ngoài bàn 900
        if (!targetModel.isRetailShop && !loadSamplePresetFromJson && createTablesCount > 0) {
            var normalTableCount = 0
            conn.prepare("SELECT COUNT(*) FROM danh_sach_san WHERE id_ban != 900 AND COALESCE(is_mangve, 0) = 0").use { st ->
                if (st.step()) normalTableCount = st.getLong(0).toInt()
            }
            if (normalTableCount == 0) {
                val isSan = targetModel == BusinessModel.SAN_THE_THAO
                val prefix = if (isSan) "Sân" else "Bàn"
                val loai = if (isSan) "CAULONG" else "CAFE"
                val giaGio = if (isSan) defaultHourlyPrice.coerceAtLeast(10_000L) else 0L
                val kvuc = if (isSan) "Khu Sân chính" else "Tầng 1"
                for (i in 1..createTablesCount.coerceIn(1, 50)) {
                    val idBan = (100 + i).toLong()
                    conn.prepare(
                        """
                        INSERT OR IGNORE INTO danh_sach_san (
                            id_ban, ten_ban, loai_san, don_gia_gio, tinh_trang, ten_kvuc, is_mangve, stt
                        ) VALUES (?, ?, ?, ?, 'TRONG', ?, 0, ?)
                        """.trimIndent()
                    ).use { st ->
                        st.bindLong(1, idBan)
                        st.bindText(2, "$prefix ${i.toString().padStart(2, '0')}")
                        st.bindText(3, loai)
                        st.bindLong(4, giaGio)
                        st.bindText(5, kvuc)
                        st.bindLong(6, i.toLong())
                        st.step()
                    }
                }
                if (!isSan) {
                    conn.prepare(
                        """
                        INSERT OR IGNORE INTO danh_sach_san (
                            id_ban, ten_ban, loai_san, don_gia_gio, tinh_trang, ten_kvuc, is_mangve, stt
                        ) VALUES (199, 'Khách Mang Về', 'CAFE', 0, 'TRONG', 'Quầy pha chế', 1, 0)
                        """.trimIndent()
                    ).use { it.step() }
                }
            }
        }

        PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
        readStatsInternal(conn)
        }
    }

    suspend fun chotTonDauKyNhanh(
        items: List<InitialStockInputItem>,
        isShopMode: Boolean,
        actorName: String = ""
    ): Int = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val ngayStr = currentDateTimeDisplay()
        val creator = actorName.trim().ifBlank { com.kitsoft.quanlysan.data.SessionManager.currentUser?.tenNhanVien ?: "Quản lý" }
        var updated = 0

        var txDone = false
        conn.execSQL("BEGIN IMMEDIATE TRANSACTION;")
        try {
            items.forEach { item ->
                val cleanTon = item.slTonMoi.coerceAtLeast(0.0)
                val cleanGia = item.giaVonMoi.coerceAtLeast(0L)
                if (isShopMode) {
                    conn.prepare(
                        "UPDATE mon_dich_vu SET sl_ton = ?, gia_von = ?, quan_ly_ton = 1 WHERE id_food = ?"
                    ).use { st ->
                        st.bindDouble(1, cleanTon)
                        st.bindLong(2, cleanGia)
                        st.bindLong(3, item.idTarget)
                        st.step()
                    }
                    conn.prepare(
                        """
                        INSERT INTO phieu_kho (
                            id_vtu, id_food, ten_vtu, dvi_tinh, loai, so_luong, don_gia, thanh_tien, ton_sau,
                            so_chung_tu, ghi_chu, nguoi_tao, ngay, created_at, sl_con_lai
                        ) VALUES (0, ?, ?, ?, 'DAU_KY', ?, ?, ?, ?, 'TON-DAU-KY', 'Chốt tồn đầu kỳ khi bật Kho XNT', ?, ?, ?, 0)
                        """.trimIndent()
                    ).use { st ->
                        st.bindLong(1, item.idTarget)
                        st.bindText(2, item.ten)
                        st.bindText(3, item.dviTinh)
                        st.bindDouble(4, cleanTon)
                        st.bindDouble(5, cleanGia.toDouble())
                        st.bindLong(6, (cleanTon * cleanGia).roundToLong())
                        st.bindDouble(7, cleanTon)
                        st.bindText(8, creator)
                        st.bindText(9, ngayStr)
                        st.bindLong(10, nowMs)
                        st.step()
                    }
                } else {
                    conn.prepare(
                        "UPDATE vat_tu SET sl_ton = ?, don_gia = ? WHERE id_vtu = ?"
                    ).use { st ->
                        st.bindDouble(1, cleanTon)
                        st.bindDouble(2, cleanGia.toDouble())
                        st.bindLong(3, item.idTarget)
                        st.step()
                    }
                    conn.prepare(
                        """
                        INSERT INTO phieu_kho (
                            id_vtu, id_food, ten_vtu, dvi_tinh, loai, so_luong, don_gia, thanh_tien, ton_sau,
                            so_chung_tu, ghi_chu, nguoi_tao, ngay, created_at, sl_con_lai
                        ) VALUES (?, 0, ?, ?, 'DAU_KY', ?, ?, ?, ?, 'TON-DAU-KY', 'Chốt tồn đầu kỳ khi bật Kho XNT', ?, ?, ?, 0)
                        """.trimIndent()
                    ).use { st ->
                        st.bindLong(1, item.idTarget)
                        st.bindText(2, item.ten)
                        st.bindText(3, item.dviTinh)
                        st.bindDouble(4, cleanTon)
                        st.bindDouble(5, cleanGia.toDouble())
                        st.bindLong(6, (cleanTon * cleanGia).roundToLong())
                        st.bindDouble(7, cleanTon)
                        st.bindText(8, creator)
                        st.bindText(9, ngayStr)
                        st.bindLong(10, nowMs)
                        st.step()
                    }
                }
                updated++
            }
            conn.execSQL("COMMIT;")
            txDone = true
        } catch (ex: Throwable) {
            if (!txDone) runCatching { conn.execSQL("ROLLBACK;") }
            throw ex
        }
        PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
        updated
    }

    /**
     * Ghi nhận 1..N phiếu in cho cùng ID_HDON vào bảng hoa_don_lich_su_in và trả về các dòng vừa cấp STT in.
     * Quy tắc đánh nhãn Liên:
     * - Nếu cấp từ 2 phiếu trở lên trong lượt in HOẶC STT in > 1 (đã có lượt in trước đó) -> "Liên <stt_in>".
     * - Nếu tổng cộng chỉ có duy nhất 1 lượt (stt_in == 1 và copies == 1) -> "" (không làm rối bill đơn lẻ).
     */
    suspend fun recordHoaDonPrintBatch(
        idHdon: Long,
        idBan: Long = 0L,
        copies: Int = 1,
        loaiPhieu: String = "TAM_TINH",
        hinhThucIn: String = "",
        soBanMayIn: String = "",
        actorUsername: String = "",
        actorName: String = "",
        maThietBi: String = "",
        tenThietBi: String = "",
        clientIp: String = "",
        isHostDevice: Boolean = true
    ): List<HoaDonPrintLogRow> = dbMutex.withLock {
        val safeCopies = copies.coerceIn(1, 10)
        val conn = getOrOpenConnection()

        var resolvedHdonId = idHdon
        if (resolvedHdonId <= 0L && idBan > 0L) {
            conn.prepare("SELECT id_hdon_hien_tai FROM danh_sach_san WHERE id_ban = ?").use { st ->
                st.bindLong(1, idBan)
                if (st.step()) resolvedHdonId = st.getLong(0)
            }
            if (resolvedHdonId <= 0L) {
                conn.prepare(
                    "SELECT id_hdon FROM hoa_don WHERE id_ban = ? ORDER BY COALESCE(NULLIF(paid_at, 0), created_at) DESC, id_hdon DESC LIMIT 1"
                ).use { st ->
                    st.bindLong(1, idBan)
                    if (st.step()) resolvedHdonId = st.getLong(0)
                }
            }
        }
        val (_, nvTk, nvTen) = resolveActorInternal(conn, 0L, actorUsername, actorName)
        val nvRole = getNhanVienByUsernameInternal(conn, nvTk)?.loaiNhanVien.orEmpty()
        val deviceAudit = evaluateAndRecordDeviceInternal(
            conn = conn,
            rawDeviceCode = maThietBi,
            rawDeviceName = tenThietBi,
            actorUsername = nvTk,
            actorName = nvTen,
            actorRole = nvRole,
            clientIp = clientIp,
            isHostDevice = isHostDevice,
            countMismatchEvent = true,
            enforceStrictBlock = false
        )
        if (resolvedHdonId <= 0L) {
            return@withLock (1..safeCopies).map { idx ->
                HoaDonPrintLogRow(
                    idIn = 0L,
                    idHdon = 0L,
                    sttIn = idx,
                    lienLabel = if (safeCopies > 1) "Liên $idx" else "",
                    loaiPhieu = loaiPhieu,
                    hinhThucIn = hinhThucIn,
                    soBanMayIn = soBanMayIn,
                    maThietBi = deviceAudit.maThietBi,
                    tenThietBi = deviceAudit.tenThietBi,
                    canhBaoTb = deviceAudit.canhBaoTb
                )
            }
        }

        val nowMs = Clock.System.now().toEpochMilliseconds()
        val timeDisplay = currentDateTimeDisplay()
        var currentMaxStt = 0
        conn.prepare("SELECT COALESCE(MAX(stt_in), 0) FROM hoa_don_lich_su_in WHERE id_hdon = ?").use { st ->
            st.bindLong(1, resolvedHdonId)
            if (st.step()) currentMaxStt = st.getLong(0).toInt()
        }

        val results = mutableListOf<HoaDonPrintLogRow>()
        val needLienLabel = safeCopies > 1 || currentMaxStt > 0
        val cleanLoai = loaiPhieu.trim().ifBlank { "TAM_TINH" }
        val cleanFormat = hinhThucIn.trim()
        val cleanTarget = soBanMayIn.trim()

        for (i in 1..safeCopies) {
            val sttIn = currentMaxStt + i
            val lien = if (needLienLabel) "Liên $sttIn" else ""
            conn.prepare(
                """
                INSERT INTO hoa_don_lich_su_in (
                    id_hdon, stt_in, lien_label, loai_phieu, hinh_thuc_in,
                    so_ban_may_in, nguoi_in, tai_khoan_in, thoi_gian_in, in_luc_ms,
                    ma_thiet_bi, ten_thiet_bi, canh_bao_tb
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, resolvedHdonId)
                st.bindLong(2, sttIn.toLong())
                st.bindText(3, lien)
                st.bindText(4, cleanLoai)
                st.bindText(5, cleanFormat)
                st.bindText(6, cleanTarget)
                st.bindText(7, nvTen)
                st.bindText(8, nvTk)
                st.bindText(9, timeDisplay)
                st.bindLong(10, nowMs)
                st.bindText(11, deviceAudit.maThietBi)
                st.bindText(12, deviceAudit.tenThietBi)
                st.bindText(13, deviceAudit.canhBaoTb)
                st.step()
            }
            var insertedId = 0L
            conn.prepare("SELECT last_insert_rowid()").use { st ->
                if (st.step()) insertedId = st.getLong(0)
            }
            results.add(
                HoaDonPrintLogRow(
                    idIn = insertedId,
                    idHdon = resolvedHdonId,
                    sttIn = sttIn,
                    lienLabel = lien,
                    loaiPhieu = cleanLoai,
                    hinhThucIn = cleanFormat,
                    soBanMayIn = cleanTarget,
                    nguoiIn = nvTen,
                    taiKhoanIn = nvTk,
                    thoiGianIn = timeDisplay,
                    inLucMs = nowMs,
                    maThietBi = deviceAudit.maThietBi,
                    tenThietBi = deviceAudit.tenThietBi,
                    canhBaoTb = deviceAudit.canhBaoTb
                )
            )
        }
        results
    }

    /**
     * Truy vấn lịch sử in hóa đơn từ bảng hoa_don_lich_su_in (theo ID_HDON cụ thể hoặc trong khoảng thời gian).
     */
    suspend fun getLichSuInHoaDon(
        idHdon: Long = 0L,
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE,
        limit: Int = 300
    ): List<HoaDonPrintLogRow> = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val list = mutableListOf<HoaDonPrintLogRow>()
        val safeLimit = limit.coerceIn(1, 1000)
        if (idHdon > 0L) {
            conn.prepare(
                """
                SELECT id_in, id_hdon, stt_in, lien_label, loai_phieu, hinh_thuc_in,
                       so_ban_may_in, nguoi_in, tai_khoan_in, thoi_gian_in, in_luc_ms,
                       COALESCE(ma_thiet_bi, ''), COALESCE(ten_thiet_bi, ''), COALESCE(canh_bao_tb, '')
                FROM hoa_don_lich_su_in
                WHERE id_hdon = ?
                ORDER BY stt_in ASC, id_in ASC
                LIMIT ?
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, idHdon)
                st.bindLong(2, safeLimit.toLong())
                while (st.step()) {
                    list.add(
                        HoaDonPrintLogRow(
                            idIn = st.getLong(0),
                            idHdon = st.getLong(1),
                            sttIn = st.getLong(2).toInt(),
                            lienLabel = st.getText(3),
                            loaiPhieu = st.getText(4),
                            hinhThucIn = st.getText(5),
                            soBanMayIn = st.getText(6),
                            nguoiIn = st.getText(7),
                            taiKhoanIn = st.getText(8),
                            thoiGianIn = st.getText(9),
                            inLucMs = st.getLong(10),
                            maThietBi = st.getText(11),
                            tenThietBi = st.getText(12),
                            canhBaoTb = st.getText(13)
                        )
                    )
                }
            }
        } else {
            conn.prepare(
                """
                SELECT p.id_in, p.id_hdon, p.stt_in, p.lien_label, p.loai_phieu, p.hinh_thuc_in,
                       COALESCE(NULLIF(p.so_ban_may_in, ''), COALESCE(h.ten_ban, '')) AS ban_label,
                       p.nguoi_in, p.tai_khoan_in, p.thoi_gian_in, p.in_luc_ms,
                       COALESCE(p.ma_thiet_bi, ''), COALESCE(p.ten_thiet_bi, ''), COALESCE(p.canh_bao_tb, '')
                FROM hoa_don_lich_su_in p
                LEFT JOIN hoa_don h ON h.id_hdon = p.id_hdon
                WHERE p.in_luc_ms >= ? AND p.in_luc_ms <= ?
                ORDER BY p.in_luc_ms DESC, p.id_in DESC
                LIMIT ?
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, fromEpochMs)
                st.bindLong(2, toEpochMs)
                st.bindLong(3, safeLimit.toLong())
                while (st.step()) {
                    list.add(
                        HoaDonPrintLogRow(
                            idIn = st.getLong(0),
                            idHdon = st.getLong(1),
                            sttIn = st.getLong(2).toInt(),
                            lienLabel = st.getText(3),
                            loaiPhieu = st.getText(4),
                            hinhThucIn = st.getText(5),
                            soBanMayIn = st.getText(6),
                            nguoiIn = st.getText(7),
                            taiKhoanIn = st.getText(8),
                            thoiGianIn = st.getText(9),
                            inLucMs = st.getLong(10),
                            maThietBi = st.getText(11),
                            tenThietBi = st.getText(12),
                            canhBaoTb = st.getText(13)
                        )
                    )
                }
            }
        }
        list
    }

    // ==================== QUẢN LÝ MÃ THIẾT BỊ & GẮN THIẾT BỊ NHÂN VIÊN ====================

    private const val META_DEVICE_BINDING_POLICY = "device_binding_policy_v1"

    private data class DeviceAuditResult(
        val maThietBi: String = "",
        val tenThietBi: String = "",
        val canhBaoTb: String = "",
        val status: String = StaffDeviceStatus.CHO_DUYET
    )

    private fun readStaffDeviceRow(st: SQLiteStatement): StaffDeviceRecord = StaffDeviceRecord(
        maThietBi = st.getText(0),
        tenThietBi = st.getText(1),
        idNhanVienGan = st.getLong(2),
        taiKhoanGan = st.getText(3),
        tenNvienGan = st.getText(4),
        trangThai = st.getText(5).ifBlank { StaffDeviceStatus.CHO_DUYET },
        isMayChu = st.getLong(6).toInt() != 0,
        lastUser = st.getText(7),
        lastIp = st.getText(8),
        lastSeenMs = st.getLong(9),
        createdAt = st.getLong(10),
        ghiChu = st.getText(11),
        soLanLech = st.getLong(12).toInt()
    )

    private fun getDeviceBindingPolicyInternal(conn: SQLiteConnection): String {
        val raw = readSysMetaGuardInternal(conn, META_DEVICE_BINDING_POLICY)?.trim().orEmpty()
        return if (raw == DeviceBindingPolicy.CHAN_NGHIEM) DeviceBindingPolicy.CHAN_NGHIEM else DeviceBindingPolicy.CANH_BAO
    }

    private fun evaluateAndRecordDeviceInternal(
        conn: SQLiteConnection,
        rawDeviceCode: String,
        rawDeviceName: String,
        actorUsername: String,
        actorName: String,
        actorRole: String,
        clientIp: String,
        isHostDevice: Boolean,
        countMismatchEvent: Boolean,
        enforceStrictBlock: Boolean
    ): DeviceAuditResult {
        val resolvedCode = if (rawDeviceCode.isNotBlank()) {
            com.kitsoft.quanlysan.data.DeviceIdentity.normalizeCode(rawDeviceCode)
        } else if (isHostDevice) {
            com.kitsoft.quanlysan.data.DeviceIdentity.code
        } else {
            ""
        }
        if (resolvedCode.isBlank()) return DeviceAuditResult()

        val cleanName = rawDeviceName.trim().substringBefore(" • ").trim().ifBlank {
            if (isHostDevice) com.kitsoft.quanlysan.data.DeviceIdentity.displayName else "Thiết bị $resolvedCode"
        }.take(60)
        val cleanActor = actorUsername.trim()
        val cleanIp = clientIp.trim().ifBlank { if (isHostDevice) "local" else "" }.take(64)
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val policy = getDeviceBindingPolicyInternal(conn)
        val isAdminRole = actorRole.equals("ADMIN", ignoreCase = true)

        var existing: StaffDeviceRecord? = null
        conn.prepare(
            """
            SELECT ma_thiet_bi, ten_thiet_bi, id_nhanvien_gan, tai_khoan_gan, ten_nvien_gan,
                   trang_thai, is_may_chu, last_user, last_ip, last_seen_ms, created_at, ghi_chu, so_lan_lech
            FROM thiet_bi_nhan_vien WHERE ma_thiet_bi = ?
            """.trimIndent()
        ).use { st ->
            st.bindText(1, resolvedCode)
            if (st.step()) existing = readStaffDeviceRow(st)
        }

        if (existing == null) {
            val initStatus = if (isHostDevice) StaffDeviceStatus.DA_DUYET else StaffDeviceStatus.CHO_DUYET
            val initMayChu = if (isHostDevice) 1L else 0L
            conn.prepare(
                """
                INSERT INTO thiet_bi_nhan_vien (
                    ma_thiet_bi, ten_thiet_bi, id_nhanvien_gan, tai_khoan_gan, ten_nvien_gan,
                    trang_thai, is_may_chu, last_user, last_ip, last_seen_ms, created_at, ghi_chu, so_lan_lech
                ) VALUES (?, ?, 0, '', '', ?, ?, ?, ?, ?, ?, '', 0)
                """.trimIndent()
            ).use { st ->
                st.bindText(1, resolvedCode)
                st.bindText(2, cleanName)
                st.bindText(3, initStatus)
                st.bindLong(4, initMayChu)
                st.bindText(5, cleanActor)
                st.bindText(6, cleanIp)
                st.bindLong(7, nowMs)
                st.bindLong(8, nowMs)
                st.step()
            }
            existing = StaffDeviceRecord(
                maThietBi = resolvedCode,
                tenThietBi = cleanName,
                trangThai = initStatus,
                isMayChu = isHostDevice,
                lastUser = cleanActor,
                lastIp = cleanIp,
                lastSeenMs = nowMs,
                createdAt = nowMs
            )
        }

        val dev = existing!!
        val finalName = dev.tenThietBi.ifBlank { cleanName }

        // Tìm xem nhân viên hiện tại đã được gắn cố định thiết bị nào KHÁC chưa
        var actorBoundDeviceCode = ""
        if (cleanActor.isNotBlank()) {
            conn.prepare(
                """
                SELECT ma_thiet_bi FROM thiet_bi_nhan_vien
                WHERE LOWER(tai_khoan_gan) = LOWER(?) AND trang_thai = 'DA_DUYET' AND ma_thiet_bi != ?
                LIMIT 1
                """.trimIndent()
            ).use { st ->
                st.bindText(1, cleanActor)
                st.bindText(2, resolvedCode)
                if (st.step()) actorBoundDeviceCode = st.getText(0)
            }
        }

        var warning = ""
        var hardBlockMessage = ""
        when {
            dev.isLocked -> {
                warning = "Thiết bị bị khóa ($resolvedCode)"
                if (!dev.isMayChu) {
                    hardBlockMessage = "Thiết bị '$finalName' ($resolvedCode) đã bị Quản lý khóa! Vui lòng liên hệ Quản lý."
                }
            }
            !dev.isMayChu && dev.taiKhoanGan.isNotBlank() && cleanActor.isNotBlank() && !dev.taiKhoanGan.equals(cleanActor, ignoreCase = true) -> {
                val boundLabel = dev.tenNvienGan.ifBlank { dev.taiKhoanGan }
                val actorLabel = actorName.ifBlank { cleanActor }
                warning = "Dùng nhầm TB của $boundLabel"
                if (!(isAdminRole && isHostDevice)) {
                    hardBlockMessage = "Thiết bị ($resolvedCode) đã gắn cho '$boundLabel', không được dùng tài khoản '$actorLabel'!"
                }
            }
            !dev.isMayChu && cleanActor.isNotBlank() && !dev.taiKhoanGan.equals(cleanActor, ignoreCase = true) && actorBoundDeviceCode.isNotBlank() -> {
                val actorLabel = actorName.ifBlank { cleanActor }
                warning = "Khác TB đã gắn ($actorBoundDeviceCode)"
                if (!isAdminRole) {
                    hardBlockMessage = "Tài khoản '$actorLabel' đã gắn với thiết bị '$actorBoundDeviceCode'. Không được thao tác trên thiết bị '$resolvedCode'!"
                }
            }
            !dev.isMayChu && dev.isPending -> {
                warning = "TB chưa duyệt"
            }
        }

        val isRealMismatch = dev.isLocked ||
            warning.startsWith("Dùng nhầm") ||
            warning.startsWith("Khác TB")

        val nextMismatchCount = if (countMismatchEvent && isRealMismatch) dev.soLanLech + 1 else dev.soLanLech
        val updatedHostFlag = if (isHostDevice || dev.isMayChu) 1L else 0L
        val updatedDisplayName = if (dev.tenThietBi.isBlank()) cleanName else dev.tenThietBi
        conn.prepare(
            """
            UPDATE thiet_bi_nhan_vien
            SET ten_thiet_bi = ?, is_may_chu = ?, last_user = ?, last_ip = ?, last_seen_ms = ?, so_lan_lech = ?
            WHERE ma_thiet_bi = ?
            """.trimIndent()
        ).use { st ->
            st.bindText(1, updatedDisplayName)
            st.bindLong(2, updatedHostFlag)
            st.bindText(3, cleanActor.ifBlank { dev.lastUser })
            st.bindText(4, cleanIp.ifBlank { dev.lastIp })
            st.bindLong(5, nowMs)
            st.bindLong(6, nextMismatchCount.toLong())
            st.bindText(7, resolvedCode)
            st.step()
        }

        if (enforceStrictBlock && (dev.isLocked || (policy == DeviceBindingPolicy.CHAN_NGHIEM && isRealMismatch)) && hardBlockMessage.isNotBlank()) {
            throw Exception(hardBlockMessage)
        }

        return DeviceAuditResult(
            maThietBi = resolvedCode,
            tenThietBi = finalName,
            canhBaoTb = warning,
            status = dev.trangThai
        )
    }

    suspend fun getDeviceBindingPolicy(): String = dbMutex.withLock {
        val conn = getOrOpenConnection()
        getDeviceBindingPolicyInternal(conn)
    }

    suspend fun setDeviceBindingPolicy(policy: String, actorUsername: String = ""): String = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_NHAN_SU)
        }
        val clean = if (policy == DeviceBindingPolicy.CHAN_NGHIEM) DeviceBindingPolicy.CHAN_NGHIEM else DeviceBindingPolicy.CANH_BAO
        writeSysMetaGuardInternal(conn, META_DEVICE_BINDING_POLICY, clean)
        clean
    }

    /**
     * Thiết bị tự xin / gửi lại mã thiết bị lên Máy chủ để Quản lý duyệt và gắn vào đúng tài khoản nhân viên.
     */
    suspend fun registerOrRequestDevice(
        rawDeviceCode: String = "",
        rawDeviceName: String = "",
        actorUsername: String = "",
        actorName: String = "",
        clientIp: String = "",
        isHostDevice: Boolean = true
    ): StaffDeviceRecord = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val nvObj = if (actorUsername.isNotBlank()) getNhanVienByUsernameInternal(conn, actorUsername) else null
        val audit = evaluateAndRecordDeviceInternal(
            conn = conn,
            rawDeviceCode = rawDeviceCode,
            rawDeviceName = rawDeviceName,
            actorUsername = nvObj?.tenDangNhap ?: actorUsername,
            actorName = nvObj?.tenNhanVien ?: actorName,
            actorRole = nvObj?.loaiNhanVien.orEmpty(),
            clientIp = clientIp,
            isHostDevice = isHostDevice,
            countMismatchEvent = false,
            enforceStrictBlock = false
        )
        conn.prepare(
            """
            SELECT ma_thiet_bi, ten_thiet_bi, id_nhanvien_gan, tai_khoan_gan, ten_nvien_gan,
                   trang_thai, is_may_chu, last_user, last_ip, last_seen_ms, created_at, ghi_chu, so_lan_lech
            FROM thiet_bi_nhan_vien WHERE ma_thiet_bi = ?
            """.trimIndent()
        ).use { st ->
            st.bindText(1, audit.maThietBi)
            if (st.step()) return@withLock readStaffDeviceRow(st)
        }
        StaffDeviceRecord(maThietBi = audit.maThietBi, tenThietBi = audit.tenThietBi)
    }

    suspend fun getDeviceRegistrySnapshot(actorUsername: String = "", includeAll: Boolean = true): DeviceRegistrySnapshot = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val policy = getDeviceBindingPolicyInternal(conn)
        val devices = mutableListOf<StaffDeviceRecord>()
        if (includeAll && actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_NHAN_SU)
        }
        conn.prepare(
            """
            SELECT ma_thiet_bi, ten_thiet_bi, id_nhanvien_gan, tai_khoan_gan, ten_nvien_gan,
                   trang_thai, is_may_chu, last_user, last_ip, last_seen_ms, created_at, ghi_chu, so_lan_lech
            FROM thiet_bi_nhan_vien
            ORDER BY is_may_chu DESC,
                     CASE trang_thai WHEN 'CHO_DUYET' THEN 0 WHEN 'DA_DUYET' THEN 1 ELSE 2 END ASC,
                     so_lan_lech DESC,
                     last_seen_ms DESC
            """.trimIndent()
        ).use { st ->
            while (st.step()) devices.add(readStaffDeviceRow(st))
        }
        DeviceRegistrySnapshot(policy = policy, devices = devices)
    }

    suspend fun approveOrBindDevice(
        maThietBi: String,
        tenThietBi: String,
        idNhanVienGan: Long,
        trangThai: String = StaffDeviceStatus.DA_DUYET,
        ghiChu: String = "",
        actorUsername: String = ""
    ): StaffDeviceRecord = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_NHAN_SU)
        }
        val code = com.kitsoft.quanlysan.data.DeviceIdentity.normalizeCode(maThietBi)
        require(code.isNotBlank()) { "Mã thiết bị không hợp lệ!" }
        val cleanStatus = when (trangThai.uppercase()) {
            StaffDeviceStatus.DA_DUYET -> StaffDeviceStatus.DA_DUYET
            StaffDeviceStatus.DA_KHOA -> StaffDeviceStatus.DA_KHOA
            else -> StaffDeviceStatus.CHO_DUYET
        }

        var bindId = 0L
        var bindTk = ""
        var bindTen = ""
        if (idNhanVienGan > 0L) {
            conn.prepare("SELECT id_nhanvien, tai_khoan, ten_nhanvien FROM nhan_vien WHERE id_nhanvien = ?").use { st ->
                st.bindLong(1, idNhanVienGan)
                if (st.step()) {
                    bindId = st.getLong(0)
                    bindTk = st.getText(1)
                    bindTen = st.getText(2)
                }
            }
        }

        val nowMs = Clock.System.now().toEpochMilliseconds()
        var exists = false
        conn.prepare("SELECT 1 FROM thiet_bi_nhan_vien WHERE ma_thiet_bi = ?").use { st ->
            st.bindText(1, code)
            exists = st.step()
        }
        val cleanName = tenThietBi.trim().ifBlank { "Thiết bị $code" }.take(60)
        if (exists) {
            conn.prepare(
                """
                UPDATE thiet_bi_nhan_vien
                SET ten_thiet_bi = ?, id_nhanvien_gan = ?, tai_khoan_gan = ?, ten_nvien_gan = ?,
                    trang_thai = ?, ghi_chu = ?, so_lan_lech = CASE WHEN ? = 'DA_DUYET' THEN 0 ELSE so_lan_lech END
                WHERE ma_thiet_bi = ?
                """.trimIndent()
            ).use { st ->
                st.bindText(1, cleanName)
                st.bindLong(2, bindId)
                st.bindText(3, bindTk)
                st.bindText(4, bindTen)
                st.bindText(5, cleanStatus)
                st.bindText(6, ghiChu.trim().take(160))
                st.bindText(7, cleanStatus)
                st.bindText(8, code)
                st.step()
            }
        } else {
            conn.prepare(
                """
                INSERT INTO thiet_bi_nhan_vien (
                    ma_thiet_bi, ten_thiet_bi, id_nhanvien_gan, tai_khoan_gan, ten_nvien_gan,
                    trang_thai, is_may_chu, last_user, last_ip, last_seen_ms, created_at, ghi_chu, so_lan_lech
                ) VALUES (?, ?, ?, ?, ?, ?, 0, '', '', ?, ?, ?, 0)
                """.trimIndent()
            ).use { st ->
                st.bindText(1, code)
                st.bindText(2, cleanName)
                st.bindLong(3, bindId)
                st.bindText(4, bindTk)
                st.bindText(5, bindTen)
                st.bindText(6, cleanStatus)
                st.bindLong(7, nowMs)
                st.bindLong(8, nowMs)
                st.bindText(9, ghiChu.trim().take(160))
                st.step()
            }
        }

        conn.prepare(
            """
            SELECT ma_thiet_bi, ten_thiet_bi, id_nhanvien_gan, tai_khoan_gan, ten_nvien_gan,
                   trang_thai, is_may_chu, last_user, last_ip, last_seen_ms, created_at, ghi_chu, so_lan_lech
            FROM thiet_bi_nhan_vien WHERE ma_thiet_bi = ?
            """.trimIndent()
        ).use { st ->
            st.bindText(1, code)
            if (st.step()) return@withLock readStaffDeviceRow(st)
        }
        throw Exception("Không lưu được thông tin thiết bị '$code'!")
    }

    suspend fun deleteDevice(maThietBi: String, actorUsername: String = ""): Boolean = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_NHAN_SU)
        }
        val code = com.kitsoft.quanlysan.data.DeviceIdentity.normalizeCode(maThietBi)
        conn.prepare("DELETE FROM thiet_bi_nhan_vien WHERE ma_thiet_bi = ? AND is_may_chu = 0").use { st ->
            st.bindText(1, code)
            st.step()
        }
        true
    }

    // ==================== SƠ ĐỒ MẶT BẰNG 2D TỰ DO (LƯU SQLITE + ĐỒNG BỘ LAN) ====================

    private val floorPlanJson = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    suspend fun getFloorPlan2D(zoneKey: String): ZoneFloorPlan2D? = dbMutex.withLock {
        val conn = getOrOpenConnection()
        val key = zoneKey.trim().ifBlank { "TAT_CA" }
        conn.prepare("SELECT layout_json FROM so_do_mat_bang_2d WHERE zone_key = ?").use { st ->
            st.bindText(1, key)
            if (st.step()) {
                val raw = st.getText(0)
                if (raw.isNotBlank()) {
                    return@withLock runCatching {
                        floorPlanJson.decodeFromString(ZoneFloorPlan2D.serializer(), raw)
                    }.getOrNull()
                }
            }
        }
        null
    }

    suspend fun saveFloorPlan2D(plan: ZoneFloorPlan2D, actorUsername: String = ""): ZoneFloorPlan2D = dbMutex.withLock {
        val conn = getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        val key = plan.zoneKey.trim().ifBlank { "TAT_CA" }
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val stamped = plan.copy(zoneKey = key, updatedAt = nowMs)
        val encoded = floorPlanJson.encodeToString(ZoneFloorPlan2D.serializer(), stamped)
        conn.prepare(
            """
            INSERT INTO so_do_mat_bang_2d (zone_key, layout_json, updated_at)
            VALUES (?, ?, ?)
            ON CONFLICT(zone_key) DO UPDATE SET layout_json = excluded.layout_json, updated_at = excluded.updated_at
            """.trimIndent()
        ).use { st ->
            st.bindText(1, key)
            st.bindText(2, encoded)
            st.bindLong(3, nowMs)
            st.step()
        }
        stamped
    }
}
