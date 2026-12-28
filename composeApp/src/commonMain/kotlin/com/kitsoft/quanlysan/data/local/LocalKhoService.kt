package com.kitsoft.quanlysan.data.local

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.execSQL
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.utils.KitLog
import com.kitsoft.quanlysan.utils.KitStorage
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import kotlin.math.abs
import kotlin.math.round

/**
 * Dịch vụ Kho Vật Liệu & Định Lượng Món (SQLite cục bộ)
 * Nghiệp vụ chuẩn POS:
 *  - TabKhoVatTuSanView / TabKhoVatLieuCanTin: danh mục vật tư, tồn kho, cảnh báo sắp hết
 *  - DialogNhapKhoVatTu: nhập kho có đơn giá, số chứng từ, ghi chú
 *  - PhanDinhLuongDialogBan: định lượng món theo 1 định lượng chính (DLUONG_C3),
 *    tự tính giá vốn = Σ(định lượng × đơn giá), lãi gộp; copy định lượng từ món khác
 *  - Tự động trừ kho theo định lượng khi thanh toán hóa đơn
 */
object LocalKhoService {
    private const val KEY_KHO_SEEDED = "SQLITE_KHO_SEEDED_V1"

    private fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()
    private fun nguoiThaoTac(): String = SessionManager.currentUser?.tenNhanVien ?: "Quản lý"

    // ==========================================================================
    // SCHEMA & DỮ LIỆU MẪU
    // ==========================================================================

    internal fun createKhoSchema(conn: SQLiteConnection) {
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS vat_tu (
                id_vtu INTEGER PRIMARY KEY,
                ma_vtu TEXT NOT NULL DEFAULT '',
                ten_vtu TEXT NOT NULL,
                dvi_tinh TEXT NOT NULL DEFAULT 'gram',
                don_gia REAL NOT NULL DEFAULT 0,
                sl_ton REAL NOT NULL DEFAULT 0,
                sl_toi_thieu REAL NOT NULL DEFAULT 0,
                ten_nhom TEXT NOT NULL DEFAULT '',
                ten_ncc TEXT NOT NULL DEFAULT '',
                ghi_chu TEXT NOT NULL DEFAULT '',
                ko_sdung INTEGER NOT NULL DEFAULT 0,
                hinh_anh TEXT NOT NULL DEFAULT ''
            );
            """.trimIndent()
        )
        LocalSqliteService.ensureColumn(conn, "vat_tu", "hinh_anh", "TEXT NOT NULL DEFAULT ''")
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS thanh_phan_mon (
                id_tpm INTEGER PRIMARY KEY AUTOINCREMENT,
                id_food INTEGER NOT NULL,
                id_vtu INTEGER NOT NULL,
                dinh_luong REAL NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )
        conn.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_tpm_food_vtu ON thanh_phan_mon(id_food, id_vtu);")
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS phieu_kho (
                id_phieu INTEGER PRIMARY KEY AUTOINCREMENT,
                id_vtu INTEGER NOT NULL,
                ten_vtu TEXT NOT NULL DEFAULT '',
                dvi_tinh TEXT NOT NULL DEFAULT '',
                loai TEXT NOT NULL DEFAULT 'NHAP',
                so_luong REAL NOT NULL DEFAULT 0,
                don_gia REAL NOT NULL DEFAULT 0,
                thanh_tien INTEGER NOT NULL DEFAULT 0,
                ton_sau REAL NOT NULL DEFAULT 0,
                so_chung_tu TEXT NOT NULL DEFAULT '',
                ghi_chu TEXT NOT NULL DEFAULT '',
                nguoi_tao TEXT NOT NULL DEFAULT '',
                ngay TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL DEFAULT 0,
                id_hdon INTEGER NOT NULL DEFAULT 0,
                id_food INTEGER NOT NULL DEFAULT 0,
                gia_ban_moi INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )
        LocalSqliteService.ensureColumn(conn, "phieu_kho", "id_food", "INTEGER NOT NULL DEFAULT 0")
        LocalSqliteService.ensureColumn(conn, "phieu_kho", "gia_ban_moi", "INTEGER NOT NULL DEFAULT 0")
        LocalSqliteService.ensureColumn(conn, "phieu_kho", "id_ncc", "INTEGER NOT NULL DEFAULT 0")
        LocalSqliteService.ensureColumn(conn, "phieu_kho", "ten_ncc", "TEXT NOT NULL DEFAULT ''")
        LocalSqliteService.ensureColumn(conn, "phieu_kho", "han_su_dung", "TEXT NOT NULL DEFAULT ''")
        LocalSqliteService.ensureColumn(conn, "phieu_kho", "so_lo", "TEXT NOT NULL DEFAULT ''")
        LocalSqliteService.ensureColumn(conn, "phieu_kho", "sl_con_lai", "REAL NOT NULL DEFAULT 0")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_phieu_vtu ON phieu_kho(id_vtu);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_phieu_food ON phieu_kho(id_food);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_phieu_hdon ON phieu_kho(id_hdon);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_phieu_ncc ON phieu_kho(id_ncc);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_phieu_created_at ON phieu_kho(created_at);")
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_phieu_loai ON phieu_kho(loai);")
        LocalNccService.createNccSchema(conn)
    }

    internal fun clearKhoInternal(conn: SQLiteConnection) {
        conn.execSQL("DELETE FROM thanh_phan_mon;")
        conn.execSQL("DELETE FROM phieu_kho;")
        conn.execSQL("DELETE FROM vat_tu;")
        runCatching { conn.execSQL("DELETE FROM phieu_chi_ncc;") }
    }

    private data class SeedVt(
        val id: Long, val ma: String, val ten: String, val dvt: String, val gia: Double,
        val ton: Double, val min: Double, val nhom: String, val ncc: String = ""
    )

    private val seedVatTu = listOf(
        SeedVt(1001, "VT001", "Cà phê bột rang xay", "gram", 300.0, 5000.0, 1000.0, "Cà phê", "Xưởng Rang Xay Nội Địa"),
        SeedVt(1002, "VT002", "Sữa đặc có đường", "ml", 55.0, 3800.0, 1000.0, "Sữa", "Đại lý Sữa & Nguyên liệu"),
        SeedVt(1003, "VT003", "Sữa tươi không đường", "ml", 32.0, 4000.0, 1000.0, "Sữa", "Đại lý Sữa & Nguyên liệu"),
        SeedVt(1004, "VT004", "Đường cát trắng", "gram", 25.0, 5000.0, 1000.0, "Gia vị"),
        SeedVt(1005, "VT005", "Đá viên tinh khiết", "gram", 2.0, 30000.0, 5000.0, "Đá & Nước"),
        SeedVt(1006, "VT006", "Trà đen túi lọc", "gói", 1500.0, 200.0, 30.0, "Trà", "Nhà cung cấp Trà & Thảo mộc"),
        SeedVt(1007, "VT007", "Đào ngâm (hộp)", "gram", 120.0, 3000.0, 500.0, "Trái cây"),
        SeedVt(1008, "VT008", "Siro vải", "ml", 90.0, 2000.0, 300.0, "Siro"),
        SeedVt(1009, "VT009", "Hạt chia", "gram", 150.0, 1000.0, 200.0, "Topping"),
        SeedVt(1010, "VT010", "Trân châu đen", "gram", 60.0, 3000.0, 500.0, "Topping"),
        SeedVt(1011, "VT011", "Cam sành tươi", "quả", 4500.0, 60.0, 15.0, "Trái cây"),
        SeedVt(1012, "VT012", "Ly nhựa 500ml", "cái", 900.0, 500.0, 100.0, "Bao bì"),
        SeedVt(1013, "VT013", "Ống hút", "cái", 150.0, 1000.0, 200.0, "Bao bì"),
        SeedVt(1014, "VT014", "Nước suối tinh khiết 500ml", "chai", 5500.0, 48.0, 12.0, "Đồ uống đóng chai", "Đại lý Nước giải khát"),
        SeedVt(1015, "VT015", "Nước tăng lực lon 250ml", "lon", 10500.0, 24.0, 12.0, "Đồ uống đóng chai"),
        SeedVt(1016, "VT016", "Nước điện giải chanh muối", "chai", 9000.0, 24.0, 12.0, "Đồ uống đóng chai"),
        SeedVt(1017, "VT017", "Gạo tấm", "gram", 22.0, 10000.0, 2000.0, "Thực phẩm khô"),
        SeedVt(1018, "VT018", "Sườn heo cốt lết", "gram", 140.0, 5000.0, 1000.0, "Thịt"),
        SeedVt(1019, "VT019", "Bún tươi", "gram", 18.0, 5000.0, 1000.0, "Thực phẩm tươi"),
        SeedVt(1020, "VT020", "Thịt bò", "gram", 260.0, 3000.0, 800.0, "Thịt"),
        SeedVt(1021, "VT021", "Khoai tây cắt sẵn", "gram", 70.0, 4000.0, 800.0, "Thực phẩm đông lạnh"),
        SeedVt(1022, "VT022", "Hướng dương", "gram", 90.0, 2000.0, 400.0, "Đồ ăn vặt"),
        SeedVt(1023, "VT023", "Trứng gà", "quả", 3200.0, 60.0, 20.0, "Thực phẩm tươi"),
        SeedVt(1024, "VT024", "Mì trứng", "gram", 40.0, 3000.0, 500.0, "Thực phẩm khô"),
        SeedVt(1025, "VT025", "Ống cầu lông thi đấu", "ống", 195000.0, 20.0, 5.0, "Phụ kiện thể thao")
    )

    /** Công thức định lượng mẫu: idFood -> danh sách (idVtu, định lượng) */
    private val seedRecipes: Map<Long, List<Pair<Long, Double>>> = mapOf(
        // Quán cà phê / quán ăn
        201L to listOf(1001L to 18.0, 1004L to 15.0, 1005L to 150.0, 1012L to 1.0, 1013L to 1.0),
        202L to listOf(1001L to 20.0, 1002L to 30.0, 1005L to 150.0, 1012L to 1.0, 1013L to 1.0),
        203L to listOf(1001L to 10.0, 1002L to 35.0, 1003L to 60.0, 1005L to 150.0, 1012L to 1.0, 1013L to 1.0),
        204L to listOf(1006L to 1.0, 1007L to 60.0, 1004L to 20.0, 1011L to 0.25, 1005L to 150.0, 1012L to 1.0, 1013L to 1.0),
        205L to listOf(1006L to 1.0, 1008L to 25.0, 1009L to 5.0, 1005L to 150.0, 1012L to 1.0, 1013L to 1.0),
        206L to listOf(1006L to 1.0, 1003L to 80.0, 1004L to 20.0, 1010L to 40.0, 1005L to 120.0, 1012L to 1.0, 1013L to 1.0),
        207L to listOf(1011L to 3.0, 1004L to 15.0, 1005L to 100.0, 1012L to 1.0, 1013L to 1.0),
        208L to listOf(1014L to 1.0),
        209L to listOf(1015L to 1.0),
        210L to listOf(1017L to 180.0, 1018L to 150.0, 1023L to 1.0),
        211L to listOf(1019L to 200.0, 1020L to 80.0),
        212L to listOf(1024L to 120.0, 1020L to 60.0, 1023L to 1.0),
        213L to listOf(1021L to 200.0),
        214L to listOf(1022L to 100.0),
        // Sân thể thao / Bida
        401L to listOf(1014L to 1.0),
        402L to listOf(1016L to 1.0),
        403L to listOf(1015L to 1.0),
        404L to listOf(1006L to 1.0, 1005L to 300.0),
        405L to listOf(1001L to 20.0, 1002L to 30.0, 1005L to 150.0, 1012L to 1.0, 1013L to 1.0),
        406L to listOf(1025L to 1.0)
    )

    /**
     * Khởi tạo dữ liệu kho & định lượng mẫu (chỉ chạy 1 lần, hoặc khi chủ động nạp lại mẫu)
     */
    internal fun seedKhoIfNeeded(conn: SQLiteConnection, force: Boolean) {
        val seeded = KitStorage.getBoolean(KEY_KHO_SEEDED, false)
        if (seeded && !force) return
        if (!force && countRows(conn, "vat_tu") > 0) {
            KitStorage.putBoolean(KEY_KHO_SEEDED, true)
            return
        }

        val ngay = LocalSqliteService.currentDateTimeDisplay()
        val created = nowMs()
        seedVatTu.forEach { s ->
            conn.prepare(
                """
                INSERT OR REPLACE INTO vat_tu (id_vtu, ma_vtu, ten_vtu, dvi_tinh, don_gia, sl_ton, sl_toi_thieu, ten_nhom, ten_ncc, ghi_chu, ko_sdung)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, '', 0)
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, s.id)
                st.bindText(2, s.ma)
                st.bindText(3, s.ten)
                st.bindText(4, s.dvt)
                st.bindDouble(5, s.gia)
                st.bindDouble(6, s.ton)
                st.bindDouble(7, s.min)
                st.bindText(8, s.nhom)
                st.bindText(9, s.ncc)
                st.step()
            }
            insertPhieuInternal(
                conn = conn,
                idVtu = s.id, tenVtu = s.ten, dvt = s.dvt,
                loai = LoaiPhieuKho.DAU_KY, soLuong = s.ton, donGia = s.gia,
                tonSau = s.ton, soChungTu = "DK-MAU", ghiChu = "Tồn đầu kỳ dữ liệu mẫu",
                ngay = ngay, createdAt = created, idHdon = 0L
            )
        }

        seedRecipes.forEach { (idFood, items) ->
            if (!monExists(conn, idFood)) return@forEach
            items.forEach { (idVtu, dl) ->
                conn.prepare("INSERT OR REPLACE INTO thanh_phan_mon (id_food, id_vtu, dinh_luong) VALUES (?, ?, ?)").use { st ->
                    st.bindLong(1, idFood)
                    st.bindLong(2, idVtu)
                    st.bindDouble(3, dl)
                    st.step()
                }
            }
            recalcGiaVonInternal(conn, idFood)
        }
        KitStorage.putBoolean(KEY_KHO_SEEDED, true)
    }

    private fun monExists(conn: SQLiteConnection, idFood: Long): Boolean {
        conn.prepare("SELECT COUNT(*) FROM mon_dich_vu WHERE id_food = ?").use { st ->
            st.bindLong(1, idFood)
            return st.step() && st.getLong(0) > 0
        }
    }

    private fun countRows(conn: SQLiteConnection, table: String): Int {
        conn.prepare("SELECT COUNT(*) FROM $table").use { st ->
            return if (st.step()) st.getLong(0).toInt() else 0
        }
    }

    // ==========================================================================
    // NỘI BỘ: ĐỌC / GHI
    // ==========================================================================

    private fun readVatTu(st: SQLiteStatement, withUsage: Boolean): D_VATTU = D_VATTU(
        idVtu = st.getLong(0),
        maVtu = st.getText(1),
        tenVtu = st.getText(2),
        dviTinh = st.getText(3),
        donGia = st.getDouble(4),
        slTon = st.getDouble(5),
        slToiThieu = st.getDouble(6),
        tenNhom = st.getText(7),
        tenNcc = st.getText(8),
        ghiChu = st.getText(9),
        koSdung = st.getLong(10).toInt(),
        hinhAnh = st.getText(11),
        soMonDung = if (withUsage) st.getLong(12).toInt() else 0
    )

    private fun getVatTuInternal(conn: SQLiteConnection, idVtu: Long): D_VATTU? {
        conn.prepare(
            "SELECT id_vtu, ma_vtu, ten_vtu, dvi_tinh, don_gia, sl_ton, sl_toi_thieu, ten_nhom, ten_ncc, ghi_chu, ko_sdung, hinh_anh FROM vat_tu WHERE id_vtu = ?"
        ).use { st ->
            st.bindLong(1, idVtu)
            return if (st.step()) readVatTu(st, withUsage = false) else null
        }
    }

    internal fun insertPhieuInternal(
        conn: SQLiteConnection,
        idVtu: Long,
        tenVtu: String,
        dvt: String,
        loai: LoaiPhieuKho,
        soLuong: Double,
        donGia: Double,
        tonSau: Double,
        soChungTu: String,
        ghiChu: String,
        ngay: String = LocalSqliteService.currentDateTimeDisplay(),
        createdAt: Long = nowMs(),
        idHdon: Long = 0L,
        nguoiTao: String = nguoiThaoTac(),
        idFood: Long = 0L,
        giaBanMoi: Long = 0L,
        idNcc: Long = 0L,
        tenNcc: String = "",
        hanSuDung: String = "",
        soLo: String = "",
        slConLai: Double = 0.0
    ): Long {
        conn.prepare(
            """
            INSERT INTO phieu_kho (id_vtu, ten_vtu, dvi_tinh, loai, so_luong, don_gia, thanh_tien, ton_sau, so_chung_tu, ghi_chu, nguoi_tao, ngay, created_at, id_hdon, id_food, gia_ban_moi,
                                   id_ncc, ten_ncc, han_su_dung, so_lo, sl_con_lai)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, idVtu)
            st.bindText(2, tenVtu)
            st.bindText(3, dvt)
            st.bindText(4, loai.code)
            st.bindDouble(5, soLuong)
            st.bindDouble(6, donGia)
            st.bindLong(7, round(kotlin.math.abs(soLuong) * donGia).toLong())
            st.bindDouble(8, tonSau)
            st.bindText(9, soChungTu)
            st.bindText(10, ghiChu)
            st.bindText(11, nguoiTao)
            st.bindText(12, ngay)
            st.bindLong(13, createdAt)
            st.bindLong(14, idHdon)
            st.bindLong(15, idFood)
            st.bindLong(16, giaBanMoi)
            st.bindLong(17, idNcc)
            st.bindText(18, tenNcc)
            st.bindText(19, hanSuDung)
            st.bindText(20, soLo)
            st.bindDouble(21, slConLai)
            st.step()
        }
        var newId = 0L
        conn.prepare("SELECT last_insert_rowid()").use { st -> if (st.step()) newId = st.getLong(0) }
        return newId
    }

    /**
     * Trừ số lượng còn lại của các lô có hạn sử dụng theo nguyên tắc FEFO (hết hạn trước - xuất trước).
     * Nếu chỉ định specificLotId > 0 thì ưu tiên trừ đúng lô đó trước.
     */
    internal fun consumeLotsFefoInternal(conn: SQLiteConnection, idFood: Long, qty: Double, specificLotId: Long = 0L) {
        if (idFood <= 0L || qty <= 0.0) return
        var remaining = qty
        val lots = mutableListOf<Pair<Long, Double>>()
        conn.prepare(
            """
            SELECT id_phieu, sl_con_lai FROM phieu_kho
            WHERE id_food = ? AND sl_con_lai > 0
            ORDER BY CASE WHEN id_phieu = ? THEN 0 ELSE 1 END,
                     CASE WHEN han_su_dung = '' THEN 1 ELSE 0 END,
                     han_su_dung ASC, id_phieu ASC
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, idFood)
            st.bindLong(2, specificLotId)
            while (st.step()) lots.add(st.getLong(0) to st.getDouble(1))
        }
        for ((idPhieu, conLai) in lots) {
            if (remaining <= 1e-9) break
            val take = minOf(conLai, remaining)
            conn.prepare("UPDATE phieu_kho SET sl_con_lai = ? WHERE id_phieu = ?").use { st ->
                st.bindDouble(1, (conLai - take).coerceAtLeast(0.0))
                st.bindLong(2, idPhieu)
                st.step()
            }
            remaining -= take
        }
    }

    /** Đảm bảo tổng số còn lại của các lô không vượt quá tồn kho thực tế (sau kiểm kê) */
    internal fun syncLotsWithStockInternal(conn: SQLiteConnection, idFood: Long, slTon: Double) {
        var tongLo = 0.0
        conn.prepare("SELECT COALESCE(SUM(sl_con_lai), 0) FROM phieu_kho WHERE id_food = ? AND sl_con_lai > 0").use { st ->
            st.bindLong(1, idFood)
            if (st.step()) tongLo = st.getDouble(0)
        }
        val du = tongLo - slTon.coerceAtLeast(0.0)
        if (du > 1e-9) consumeLotsFefoInternal(conn, idFood, du)
    }

    /** Hoàn lại số lượng vào lô HSD còn hạn mới nhất khi hủy hóa đơn (tránh lệch số lượng lô) */
    internal fun restoreLotsOnCancelInternal(conn: SQLiteConnection, idFood: Long, qtyToRestore: Double) {
        if (idFood <= 0L || qtyToRestore <= 0.0) return
        var targetPhieuId = 0L
        var curConLai = 0.0
        var maxOrigQty = 0.0
        conn.prepare(
            """
            SELECT id_phieu, COALESCE(sl_con_lai, 0), COALESCE(so_luong, 0)
            FROM phieu_kho
            WHERE id_food = ? AND loai = 'NHAP' AND han_su_dung != ''
            ORDER BY han_su_dung DESC, id_phieu DESC
            LIMIT 1
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, idFood)
            if (st.step()) {
                targetPhieuId = st.getLong(0)
                curConLai = st.getDouble(1)
                maxOrigQty = st.getDouble(2).coerceAtLeast(0.0)
            }
        }
        if (targetPhieuId > 0L) {
            val updated = (curConLai + qtyToRestore).let { if (maxOrigQty > 0.0) minOf(it, maxOrigQty) else it }
            conn.prepare("UPDATE phieu_kho SET sl_con_lai = ? WHERE id_phieu = ?").use { st ->
                st.bindDouble(1, updated)
                st.bindLong(2, targetPhieuId)
                st.step()
            }
        }
    }

    /** Tính lại giá vốn món = Σ(định lượng × đơn giá vật tư) và lưu vào mon_dich_vu.gia_von */
    internal fun recalcGiaVonInternal(conn: SQLiteConnection, idFood: Long): Long {
        var tong = 0.0
        conn.prepare(
            """
            SELECT COALESCE(SUM(tp.dinh_luong * vt.don_gia), 0)
            FROM thanh_phan_mon tp INNER JOIN vat_tu vt ON vt.id_vtu = tp.id_vtu
            WHERE tp.id_food = ?
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, idFood)
            if (st.step()) tong = st.getDouble(0)
        }
        val giaVon = round(tong).toLong()
        conn.prepare("UPDATE mon_dich_vu SET gia_von = ? WHERE id_food = ?").use { st ->
            st.bindLong(1, giaVon)
            st.bindLong(2, idFood)
            st.step()
        }
        return giaVon
    }

    private fun recalcMonDungVatTuInternal(conn: SQLiteConnection, idVtu: Long) {
        val foods = mutableListOf<Long>()
        conn.prepare("SELECT DISTINCT id_food FROM thanh_phan_mon WHERE id_vtu = ?").use { st ->
            st.bindLong(1, idVtu)
            while (st.step()) foods.add(st.getLong(0))
        }
        foods.forEach { recalcGiaVonInternal(conn, it) }
    }

    /** Cộng/trừ tồn kho và ghi phiếu. Trả về tồn sau giao dịch. */
    private fun adjustTonInternal(
        conn: SQLiteConnection,
        vt: D_VATTU,
        delta: Double,
        loai: LoaiPhieuKho,
        donGia: Double,
        soChungTu: String,
        ghiChu: String,
        idHdon: Long = 0L
    ): Double {
        val tonSau = vt.slTon + delta
        conn.prepare("UPDATE vat_tu SET sl_ton = ? WHERE id_vtu = ?").use { st ->
            st.bindDouble(1, tonSau)
            st.bindLong(2, vt.idVtu)
            st.step()
        }
        insertPhieuInternal(
            conn = conn,
            idVtu = vt.idVtu, tenVtu = vt.tenVtu, dvt = vt.dviTinh,
            loai = loai, soLuong = delta, donGia = donGia, tonSau = tonSau,
            soChungTu = soChungTu, ghiChu = ghiChu, idHdon = idHdon
        )
        return tonSau
    }

    /**
     * Trừ kho trực tiếp 1-1 theo mặt hàng đã bán dành cho mô hình SHOP_BAN_HANG (không dùng định lượng)
     */
    private fun truKhoShopInternal(
        conn: SQLiteConnection,
        items: List<Pair<Long, Double>>,
        idHdon: Long,
        tenBan: String,
        nguoiTao: String = nguoiThaoTac()
    ): Int {
        if (idHdon > 0L) {
            conn.prepare("SELECT COUNT(*) FROM phieu_kho WHERE id_hdon = ? AND loai = 'BAN_HANG' AND id_food > 0").use { st ->
                st.bindLong(1, idHdon)
                if (st.step() && st.getLong(0) > 0L) return 0
            }
        }
        var count = 0
        items.filter { it.first > 0L && it.second > 0.0 }.forEach { (idFood, qty) ->
            var tenFood = ""
            var dvt = ""
            var giaVon = 0L
            var slTon = 0.0
            var quanLyTon = 1
            conn.prepare("SELECT ten_food, dvi_tinh, gia_von, sl_ton, quan_ly_ton FROM mon_dich_vu WHERE id_food = ?").use { st ->
                st.bindLong(1, idFood)
                if (st.step()) {
                    tenFood = st.getText(0)
                    dvt = st.getText(1)
                    giaVon = st.getLong(2)
                    slTon = st.getDouble(3)
                    quanLyTon = st.getLong(4).toInt()
                }
            }
            if (tenFood.isBlank() || quanLyTon == 0) return@forEach
            val tonSau = slTon - qty
            conn.prepare("UPDATE mon_dich_vu SET sl_ton = ? WHERE id_food = ?").use { st ->
                st.bindDouble(1, tonSau)
                st.bindLong(2, idFood)
                st.step()
            }
            insertPhieuInternal(
                conn = conn,
                idVtu = 0L,
                tenVtu = tenFood,
                dvt = dvt,
                loai = LoaiPhieuKho.BAN_HANG,
                soLuong = -qty,
                donGia = giaVon.toDouble(),
                tonSau = tonSau,
                soChungTu = if (idHdon > 0L) "HD-$idHdon" else "",
                ghiChu = "Xuất bán tại $tenBan",
                idHdon = idHdon,
                nguoiTao = nguoiTao,
                idFood = idFood
            )
            consumeLotsFefoInternal(conn, idFood, qty)
            count++
        }
        return count
    }

    /**
     * Trừ kho theo danh sách (idFood, số lượng bán) dựa trên định lượng món
     */
    private fun truKhoInternal(
        conn: SQLiteConnection,
        items: List<Pair<Long, Double>>,
        idHdon: Long,
        tenBan: String
    ): Int {
        if (idHdon > 0L) {
            conn.prepare("SELECT COUNT(*) FROM phieu_kho WHERE id_hdon = ? AND loai = 'BAN_HANG' AND id_vtu > 0").use { st ->
                st.bindLong(1, idHdon)
                if (st.step() && st.getLong(0) > 0L) return 0 // Đã trừ nguyên liệu định lượng cho hóa đơn này rồi
            }
        }
        val need = linkedMapOf<Long, Double>()
        items.filter { it.second > 0.0 && it.first > 0L }.forEach { (idFood, qty) ->
            conn.prepare("SELECT id_vtu, dinh_luong FROM thanh_phan_mon WHERE id_food = ?").use { st ->
                st.bindLong(1, idFood)
                while (st.step()) {
                    val idVtu = st.getLong(0)
                    val dl = st.getDouble(1)
                    need[idVtu] = (need[idVtu] ?: 0.0) + dl * qty
                }
            }
        }
        var count = 0
        need.forEach { (idVtu, sl) ->
            if (sl <= 0.0) return@forEach
            val vt = getVatTuInternal(conn, idVtu) ?: return@forEach
            adjustTonInternal(
                conn = conn, vt = vt, delta = -sl, loai = LoaiPhieuKho.BAN_HANG,
                donGia = vt.donGia,
                soChungTu = if (idHdon > 0L) "HD-$idHdon" else "",
                ghiChu = "Bán tại $tenBan",
                idHdon = idHdon
            )
            count++
        }
        return count
    }

    private fun hasDirectItemStockTrackingInternal(conn: SQLiteConnection, idFood: Long): Boolean {
        var slTon = 0.0
        var quanLyTon = 1
        conn.prepare("SELECT sl_ton, quan_ly_ton FROM mon_dich_vu WHERE id_food = ?").use { st ->
            st.bindLong(1, idFood)
            if (st.step()) {
                slTon = st.getDouble(0)
                quanLyTon = st.getLong(1).toInt()
            } else {
                return false
            }
        }
        if (quanLyTon == 0) return false
        if (quanLyTon == D_FOOD_MON.QUAN_LY_TON_MUA_BAN_TRUC_TIEP) return true
        if (slTon != 0.0) return true
        conn.prepare("SELECT COUNT(*) FROM phieu_kho WHERE id_food = ? LIMIT 1").use { st ->
            st.bindLong(1, idFood)
            if (st.step() && st.getLong(0) > 0L) return true
        }
        return false
    }

    internal fun isDirectStockItemInternal(conn: SQLiteConnection, idFood: Long): Boolean {
        if (!OperatingMode.demTon) return false
        if (AppConfig.isShopMode || !OperatingMode.dinhLuong) {
            var qlt = 1
            conn.prepare("SELECT COALESCE(quan_ly_ton, 1) FROM mon_dich_vu WHERE id_food = ?").use { st ->
                st.bindLong(1, idFood)
                if (st.step()) qlt = st.getLong(0).toInt() else return false
            }
            return qlt != 0
        }
        var hasRecipe = false
        conn.prepare("SELECT COUNT(*) FROM thanh_phan_mon WHERE id_food = ?").use { st ->
            st.bindLong(1, idFood)
            if (st.step() && st.getLong(0) > 0L) hasRecipe = true
        }
        return !hasRecipe && hasDirectItemStockTrackingInternal(conn, idFood)
    }

    /** Hoàn lại tồn kho (cả mặt hàng trực tiếp và nguyên vật liệu định lượng) khi hủy hóa đơn đã thu tiền */
    internal fun hoanKhoTheoHoaDonInternal(
        conn: SQLiteConnection,
        idHdon: Long,
        tenBan: String,
        nguoiTao: String = nguoiThaoTac()
    ): Int {
        if (idHdon <= 0L) return 0
        var alreadyReversed = 0L
        conn.prepare("SELECT COUNT(*) FROM phieu_kho WHERE id_hdon = ? AND loai = 'HOAN_DON'").use { st ->
            st.bindLong(1, idHdon)
            if (st.step()) alreadyReversed = st.getLong(0)
        }
        if (alreadyReversed > 0L) return 0

        data class SoldStockLine(
            val idVtu: Long,
            val idFood: Long,
            val tenVtu: String,
            val dvt: String,
            val absQty: Double,
            val donGia: Double
        )
        val soldLines = mutableListOf<SoldStockLine>()
        conn.prepare(
            """
            SELECT id_vtu, id_food, ten_vtu, dvi_tinh, so_luong, don_gia
            FROM phieu_kho
            WHERE id_hdon = ? AND loai = 'BAN_HANG'
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, idHdon)
            while (st.step()) {
                val q = abs(st.getDouble(4))
                if (q > 0.0) {
                    soldLines.add(
                        SoldStockLine(
                            idVtu = st.getLong(0),
                            idFood = st.getLong(1),
                            tenVtu = st.getText(2),
                            dvt = st.getText(3),
                            absQty = q,
                            donGia = st.getDouble(5)
                        )
                    )
                }
            }
        }

        var count = 0
        soldLines.forEach { line ->
            if (line.idFood > 0L) {
                val mon = LocalSqliteService.getMonByIdInternal(conn, line.idFood)
                if (mon != null) {
                    val tonSau = mon.slTon + line.absQty
                    conn.prepare("UPDATE mon_dich_vu SET sl_ton = ? WHERE id_food = ?").use { st ->
                        st.bindDouble(1, tonSau)
                        st.bindLong(2, line.idFood)
                        st.step()
                    }
                    insertPhieuInternal(
                        conn = conn,
                        idVtu = 0L,
                        tenVtu = mon.tenFood.ifBlank { line.tenVtu },
                        dvt = mon.dviTinh.ifBlank { line.dvt },
                        loai = LoaiPhieuKho.HOAN_DON,
                        soLuong = line.absQty,
                        donGia = line.donGia,
                        tonSau = tonSau,
                        soChungTu = "HOAN-HD-$idHdon",
                        ghiChu = "Hoàn tồn do hủy hóa đơn #$idHdon ($tenBan)",
                        idHdon = idHdon,
                        nguoiTao = nguoiTao,
                        idFood = line.idFood
                    )
                    restoreLotsOnCancelInternal(conn, line.idFood, line.absQty)
                    syncLotsWithStockInternal(conn, line.idFood, tonSau)
                    count++
                }
            } else if (line.idVtu > 0L) {
                val vt = getVatTuInternal(conn, line.idVtu)
                if (vt != null) {
                    adjustTonInternal(
                        conn = conn,
                        vt = vt,
                        delta = line.absQty,
                        loai = LoaiPhieuKho.HOAN_DON,
                        donGia = line.donGia,
                        soChungTu = "HOAN-HD-$idHdon",
                        ghiChu = "Hoàn NVL do hủy hóa đơn #$idHdon ($tenBan)",
                        idHdon = idHdon
                    )
                    count++
                }
            }
        }
        return count
    }

    /** Gọi trong LocalSqliteService.traSan (đã giữ khóa dbMutex) */
    internal fun truKhoTheoHoaDonInternal(
        conn: SQLiteConnection,
        idHdon: Long,
        tenBan: String,
        nguoiTao: String = nguoiThaoTac()
    ): Int {
        val items = mutableListOf<Pair<Long, Double>>()
        conn.prepare("SELECT id_food, COALESCE(SUM(so_luong), 0) FROM chi_tiet_mon WHERE id_hdon = ? AND COALESCE(is_kmai, 0) = 0 AND COALESCE(id_nvien_huy, 0) = 0 GROUP BY id_food").use { st ->
            st.bindLong(1, idHdon)
            while (st.step()) items.add(st.getLong(0) to st.getDouble(1))
        }
        return if (AppConfig.isShopMode) {
            if (OperatingMode.demTon) truKhoShopInternal(conn, items, idHdon, tenBan, nguoiTao) else 0
        } else if (OperatingMode.dinhLuong) {
            // Chế độ Chuyên nghiệp (Hybrid):
            // 1. Món có công thức định lượng -> trừ nguyên vật liệu ở bảng vat_tu
            // 2. Món bán lẻ đóng sẵn không có công thức (nước đóng chai, ống cầu...) nhưng có theo dõi tồn -> trừ 1-1 ở mon_dich_vu
            val recipeItems = mutableListOf<Pair<Long, Double>>()
            val directItems = mutableListOf<Pair<Long, Double>>()
            items.forEach { pair ->
                var hasRecipe = false
                conn.prepare("SELECT COUNT(*) FROM thanh_phan_mon WHERE id_food = ?").use { st ->
                    st.bindLong(1, pair.first)
                    if (st.step() && st.getLong(0) > 0L) hasRecipe = true
                }
                if (hasRecipe) {
                    recipeItems.add(pair)
                } else if (OperatingMode.demTon && hasDirectItemStockTrackingInternal(conn, pair.first)) {
                    directItems.add(pair)
                }
            }
            var deducted = 0
            if (recipeItems.isNotEmpty()) {
                deducted += truKhoInternal(conn, recipeItems, idHdon, tenBan)
            }
            if (directItems.isNotEmpty()) {
                deducted += truKhoShopInternal(conn, directItems, idHdon, tenBan, nguoiTao)
            }
            deducted
        } else if (OperatingMode.demTon) {
            // Chế độ Đơn giản có bật Đếm tồn: trừ 1-1 theo mặt hàng, không dùng định lượng
            truKhoShopInternal(conn, items, idHdon, tenBan, nguoiTao)
        } else {
            0
        }
    }

    // ==========================================================================
    // API CÔNG KHAI (có khóa dbMutex)
    // ==========================================================================

    suspend fun getVatTuList(): List<D_VATTU> = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        val list = mutableListOf<D_VATTU>()
        conn.prepare(
            """
            SELECT v.id_vtu, v.ma_vtu, v.ten_vtu, v.dvi_tinh, v.don_gia, v.sl_ton, v.sl_toi_thieu,
                   v.ten_nhom, v.ten_ncc, v.ghi_chu, v.ko_sdung, v.hinh_anh,
                   (SELECT COUNT(DISTINCT tp.id_food) FROM thanh_phan_mon tp WHERE tp.id_vtu = v.id_vtu)
            FROM vat_tu v
            ORDER BY v.ko_sdung ASC, v.ten_nhom ASC, v.ten_vtu ASC
            """.trimIndent()
        ).use { st ->
            while (st.step()) list.add(readVatTu(st, withUsage = true))
        }
        list
    }

    /**
     * Thêm mới / cập nhật vật tư. Khi thêm mới có tồn đầu kỳ > 0 sẽ ghi phiếu DAU_KY.
     * Khi đổi đơn giá sẽ tự động tính lại giá vốn các món đang dùng vật tư này.
     */
    suspend fun saveVatTu(vt: D_VATTU, tonDauKy: Double = 0.0): D_VATTU = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        if (vt.idVtu <= 0L) {
            val newId = nowMs()
            val ma = vt.maVtu.ifBlank { "VT" + (newId % 100000).toString().padStart(5, '0') }
            val savedImage = if (vt.hinhAnh.isBlank()) "" else {
                LocalImagePlatform.importAndSaveImage(vt.hinhAnh, "vtu", newId).getOrDefault(vt.hinhAnh.trim())
            }
            conn.prepare(
                """
                INSERT INTO vat_tu (id_vtu, ma_vtu, ten_vtu, dvi_tinh, don_gia, sl_ton, sl_toi_thieu, ten_nhom, ten_ncc, ghi_chu, ko_sdung, hinh_anh)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, newId)
                st.bindText(2, ma)
                st.bindText(3, vt.tenVtu.trim())
                st.bindText(4, vt.dviTinh.trim())
                st.bindDouble(5, vt.donGia)
                st.bindDouble(6, tonDauKy.coerceAtLeast(0.0))
                st.bindDouble(7, vt.slToiThieu)
                st.bindText(8, vt.tenNhom.trim())
                st.bindText(9, vt.tenNcc.trim())
                st.bindText(10, vt.ghiChu.trim())
                st.bindLong(11, vt.koSdung.toLong())
                st.bindText(12, savedImage)
                st.step()
            }
            if (tonDauKy > 0.0) {
                insertPhieuInternal(
                    conn = conn, idVtu = newId, tenVtu = vt.tenVtu.trim(), dvt = vt.dviTinh.trim(),
                    loai = LoaiPhieuKho.DAU_KY, soLuong = tonDauKy, donGia = vt.donGia, tonSau = tonDauKy,
                    soChungTu = "", ghiChu = "Tồn đầu kỳ khi tạo vật liệu"
                )
            }
            vt.copy(idVtu = newId, maVtu = ma, slTon = tonDauKy.coerceAtLeast(0.0), hinhAnh = savedImage)
        } else {
            val savedImage = if (vt.hinhAnh.isBlank()) "" else {
                LocalImagePlatform.importAndSaveImage(vt.hinhAnh, "vtu", vt.idVtu).getOrDefault(vt.hinhAnh.trim())
            }
            conn.prepare(
                """
                UPDATE vat_tu SET ma_vtu = ?, ten_vtu = ?, dvi_tinh = ?, don_gia = ?, sl_toi_thieu = ?,
                       ten_nhom = ?, ten_ncc = ?, ghi_chu = ?, ko_sdung = ?, hinh_anh = ?
                WHERE id_vtu = ?
                """.trimIndent()
            ).use { st ->
                st.bindText(1, vt.maVtu.trim())
                st.bindText(2, vt.tenVtu.trim())
                st.bindText(3, vt.dviTinh.trim())
                st.bindDouble(4, vt.donGia)
                st.bindDouble(5, vt.slToiThieu)
                st.bindText(6, vt.tenNhom.trim())
                st.bindText(7, vt.tenNcc.trim())
                st.bindText(8, vt.ghiChu.trim())
                st.bindLong(9, vt.koSdung.toLong())
                st.bindText(10, savedImage)
                st.bindLong(11, vt.idVtu)
                st.step()
            }
            recalcMonDungVatTuInternal(conn, vt.idVtu)
            getVatTuInternal(conn, vt.idVtu) ?: vt
        }
    }

    /**
     * Xóa vật tư: nếu đang dùng trong định lượng món -> chỉ chuyển sang Ngưng sử dụng.
     * @return "XOA" nếu đã xóa hẳn, "NGUNG" nếu chuyển ngưng sử dụng
     */
    suspend fun deleteVatTu(idVtu: Long): String = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        var used = 0L
        conn.prepare("SELECT COUNT(*) FROM thanh_phan_mon WHERE id_vtu = ?").use { st ->
            st.bindLong(1, idVtu)
            if (st.step()) used = st.getLong(0)
        }
        if (used > 0L) {
            conn.prepare("UPDATE vat_tu SET ko_sdung = 1 WHERE id_vtu = ?").use { st ->
                st.bindLong(1, idVtu)
                st.step()
            }
            "NGUNG"
        } else {
            conn.prepare("DELETE FROM vat_tu WHERE id_vtu = ?").use { st ->
                st.bindLong(1, idVtu)
                st.step()
            }
            "XOA"
        }
    }

    /** Nhập kho (tham khảo DialogNhapKhoVatTu): cập nhật đơn giá vốn theo bình quân gia quyền */
    suspend fun nhapKho(
        idVtu: Long,
        soLuong: Double,
        donGiaNhap: Double,
        capNhatGiaVon: Boolean,
        soChungTu: String,
        ghiChu: String
    ): Double = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        val vt = getVatTuInternal(conn, idVtu) ?: throw Exception("Không tìm thấy vật liệu cần nhập kho!")
        if (soLuong <= 0.0) throw Exception("Số lượng nhập phải lớn hơn 0!")
        val oldTon = vt.slTon.coerceAtLeast(0.0)
        val tonSau = adjustTonInternal(conn, vt, soLuong, LoaiPhieuKho.NHAP, donGiaNhap, soChungTu, ghiChu)
        if (capNhatGiaVon && donGiaNhap > 0.0) {
            val rawAvg = if (oldTon > 0.0 && vt.donGia > 0.0) {
                (oldTon * vt.donGia + soLuong * donGiaNhap) / (oldTon + soLuong)
            } else {
                donGiaNhap
            }
            val donGiaBinhQuan = round(rawAvg * 100.0) / 100.0
            if (donGiaBinhQuan != vt.donGia) {
                conn.prepare("UPDATE vat_tu SET don_gia = ? WHERE id_vtu = ?").use { st ->
                    st.bindDouble(1, donGiaBinhQuan)
                    st.bindLong(2, idVtu)
                    st.step()
                }
                recalcMonDungVatTuInternal(conn, idVtu)
            }
        }
        tonSau
    }

    /** Xuất kho vật liệu (Xuất hủy / hao hụt hoặc Xuất dùng nội bộ) */
    suspend fun xuatHuy(
        idVtu: Long,
        soLuong: Double,
        ghiChu: String,
        loaiXuat: String = LoaiPhieuKho.XUAT_HUY.code
    ): Double = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        val vt = getVatTuInternal(conn, idVtu) ?: throw Exception("Không tìm thấy vật liệu!")
        if (soLuong <= 0.0) throw Exception("Số lượng xuất phải lớn hơn 0!")
        if (soLuong > vt.slTon + 1e-6) {
            throw Exception("Số lượng xuất (${formatSo(soLuong)}) vượt quá tồn kho hiện tại (${formatSo(vt.slTon)} ${vt.dviTinh})!")
        }
        val resolvedLoai = if (loaiXuat == LoaiPhieuKho.XUAT_NOI_BO.code) {
            LoaiPhieuKho.XUAT_NOI_BO
        } else {
            LoaiPhieuKho.XUAT_HUY
        }
        val cleanNote = ghiChu.trim().ifBlank {
            if (resolvedLoai == LoaiPhieuKho.XUAT_NOI_BO) "Xuất dùng nội bộ" else "Xuất hủy / hao hụt"
        }
        adjustTonInternal(conn, vt, -soLuong, resolvedLoai, vt.donGia, "", cleanNote)
    }

    /** Kiểm kê: nhập số tồn thực tế, hệ thống ghi phiếu chênh lệch */
    suspend fun kiemKe(idVtu: Long, slThucTe: Double, ghiChu: String): Double = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        val vt = getVatTuInternal(conn, idVtu) ?: throw Exception("Không tìm thấy vật liệu!")
        val delta = slThucTe - vt.slTon
        if (delta == 0.0) return@withLock vt.slTon
        adjustTonInternal(conn, vt, delta, LoaiPhieuKho.KIEM_KE, vt.donGia, "", ghiChu.ifBlank { "Kiểm kê thực tế: ${formatSo(slThucTe)} ${vt.dviTinh}" })
    }

    suspend fun getPhieuKho(limit: Int = 400, idVtu: Long = 0L, idFood: Long = 0L, shopOnly: Boolean = false, idNcc: Long = 0L): List<D_PHIEU_KHO> = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        val list = mutableListOf<D_PHIEU_KHO>()
        val conds = mutableListOf<String>()
        if (idVtu > 0L) conds.add("id_vtu = ?")
        if (idFood > 0L) conds.add("id_food = ?")
        else if (shopOnly) conds.add("id_food > 0")
        if (idNcc > 0L) conds.add("id_ncc = ?")
        val sql = buildString {
            append("SELECT $PHIEU_SELECT_COLUMNS FROM phieu_kho")
            if (conds.isNotEmpty()) append(" WHERE ").append(conds.joinToString(" AND "))
            append(" ORDER BY id_phieu DESC LIMIT ?")
        }
        conn.prepare(sql).use { st ->
            var idx = 1
            if (idVtu > 0L) st.bindLong(idx++, idVtu)
            if (idFood > 0L) st.bindLong(idx++, idFood)
            if (idNcc > 0L) st.bindLong(idx++, idNcc)
            st.bindLong(idx, limit.toLong())
            while (st.step()) list.add(readPhieuRow(st))
        }
        list
    }

    internal const val PHIEU_SELECT_COLUMNS =
        "id_phieu, id_vtu, ten_vtu, dvi_tinh, loai, so_luong, don_gia, thanh_tien, ton_sau, so_chung_tu, ghi_chu, nguoi_tao, ngay, created_at, id_hdon, id_food, gia_ban_moi, id_ncc, ten_ncc, han_su_dung, so_lo, sl_con_lai"

    internal fun readPhieuRow(st: SQLiteStatement): D_PHIEU_KHO = D_PHIEU_KHO(
        idPhieu = st.getLong(0),
        idVtu = st.getLong(1),
        tenVtu = st.getText(2),
        dviTinh = st.getText(3),
        loai = st.getText(4),
        soLuong = st.getDouble(5),
        donGia = st.getDouble(6),
        thanhTien = st.getLong(7),
        tonSau = st.getDouble(8),
        soChungTu = st.getText(9),
        ghiChu = st.getText(10),
        nguoiTao = st.getText(11),
        ngay = st.getText(12),
        createdAt = st.getLong(13),
        idHdon = st.getLong(14),
        idFood = st.getLong(15),
        giaBanMoi = st.getLong(16),
        idNcc = st.getLong(17),
        tenNcc = st.getText(18),
        hanSuDung = st.getText(19),
        soLo = st.getText(20),
        slConLai = st.getDouble(21)
    )

    // ---------------------------- XUẤT - NHẬP - TỒN MÔ HÌNH SHOP (KHÔNG ĐỊNH LƯỢNG) ----------------------------

    /**
     * Nhập hàng trực tiếp vào mặt hàng Shop:
     *  - Cộng số lượng tồn của mặt hàng (mon_dich_vu.sl_ton)
     *  - Lấy đơn giá nhập làm Giá vốn (mon_dich_vu.gia_von)
     *  - Thiết lập Giá bán mới nếu giaBanMoi > 0 (hỗ trợ chọn nhanh +5%, +10%... hoặc nhập tùy ý)
     */
    suspend fun nhapHangShop(
        idFood: Long,
        soLuong: Double,
        donGiaNhap: Double,
        giaBanMoi: Long = 0L,
        soChungTu: String = "",
        ghiChu: String = "",
        actorUsername: String = "",
        actorName: String = ""
    ): D_FOOD_MON = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            LocalSqliteService.requirePermissionInternal(conn, actorUsername, StaffPermission.NHAP_KHO)
        }
        if (soLuong <= 0.0) throw Exception("Số lượng nhập hàng phải lớn hơn 0!")
        val mon = LocalSqliteService.getMonByIdInternal(conn, idFood)
            ?: throw Exception("Không tìm thấy mặt hàng cần nhập!")

        val tonSau = mon.slTon + soLuong
        val giaNhapLong = if (donGiaNhap > 0.0) round(donGiaNhap).toLong() else mon.giaVon
        val giaVonBinhQuan = tinhGiaVonBinhQuan(mon.slTon, mon.giaVon, soLuong, giaNhapLong)
        val donGiaBanCapNhat = if (giaBanMoi > 0L) giaBanMoi else mon.donGia

        conn.prepare(
            "UPDATE mon_dich_vu SET sl_ton = ?, gia_von = ?, don_gia = ?, quan_ly_ton = CASE WHEN quan_ly_ton = 2 THEN 2 ELSE 1 END WHERE id_food = ?"
        ).use { st ->
            st.bindDouble(1, tonSau)
            st.bindLong(2, giaVonBinhQuan)
            st.bindLong(3, donGiaBanCapNhat)
            st.bindLong(4, idFood)
            st.step()
        }

        insertPhieuInternal(
            conn = conn,
            idVtu = 0L,
            tenVtu = mon.tenFood,
            dvt = mon.dviTinh,
            loai = LoaiPhieuKho.NHAP,
            soLuong = soLuong,
            donGia = giaNhapLong.toDouble(),
            tonSau = tonSau,
            soChungTu = soChungTu.trim(),
            ghiChu = ghiChu.trim().ifBlank {
                if (giaBanMoi > 0L && giaBanMoi != mon.donGia) "Nhập hàng • Cập nhật giá bán: ${groupThousands(giaBanMoi)} đ"
                else "Nhập hàng Shop"
            },
            nguoiTao = actorName.ifBlank { nguoiThaoTac() },
            idFood = idFood,
            giaBanMoi = donGiaBanCapNhat
        )

        LocalSqliteService.getMonByIdInternal(conn, idFood) ?: mon.copy(
            slTon = tonSau,
            giaVon = giaVonBinhQuan,
            donGia = donGiaBanCapNhat
        )
    }

    /**
     * Giá vốn bình quân gia quyền sau mỗi lần nhập:
     *   (Tồn cũ × Vốn cũ + SL nhập × Giá nhập) / (Tồn cũ + SL nhập)
     * Tồn cũ âm hoặc vốn cũ = 0 thì lấy luôn giá nhập mới.
     */
    internal fun tinhGiaVonBinhQuan(tonCu: Double, vonCu: Long, slNhap: Double, giaNhap: Long): Long {
        if (giaNhap <= 0L) return vonCu
        val ton = tonCu.coerceAtLeast(0.0)
        if (ton <= 0.0 || vonCu <= 0L || slNhap <= 0.0) return giaNhap
        return round((ton * vonCu + slNhap * giaNhap) / (ton + slNhap)).toLong()
    }

    suspend fun xuatHuyHangShop(
        idFood: Long,
        soLuong: Double,
        ghiChu: String,
        actorUsername: String = "",
        actorName: String = "",
        idPhieuLo: Long = 0L,
        loaiXuat: String = LoaiPhieuKho.XUAT_HUY.code,
        idNcc: Long = 0L
    ): Double = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            LocalSqliteService.requirePermissionInternal(conn, actorUsername, StaffPermission.KIEM_KE_SUA_KHO)
        }
        if (soLuong <= 0.0) throw Exception("Số lượng xuất kho phải lớn hơn 0!")
        val mon = LocalSqliteService.getMonByIdInternal(conn, idFood)
            ?: throw Exception("Không tìm thấy mặt hàng!")
        if (soLuong > mon.slTon + 1e-6) {
            throw Exception("Số lượng xuất (${formatSo(soLuong)}) vượt quá tồn kho hiện tại (${formatSo(mon.slTon)} ${mon.dviTinh})!")
        }
        val resolvedLoai = when (loaiXuat) {
            LoaiPhieuKho.XUAT_NOI_BO.code -> LoaiPhieuKho.XUAT_NOI_BO
            LoaiPhieuKho.XUAT_TRA_NCC.code -> LoaiPhieuKho.XUAT_TRA_NCC
            else -> LoaiPhieuKho.XUAT_HUY
        }
        val targetNccId = if (resolvedLoai == LoaiPhieuKho.XUAT_TRA_NCC) {
            if (idNcc > 0L) idNcc else mon.idNcc
        } else 0L
        val nccObj = if (targetNccId > 0L) LocalNccService.getNccInternal(conn, targetNccId) else null
        val nccName = nccObj?.tenNcc ?: (if (resolvedLoai == LoaiPhieuKho.XUAT_TRA_NCC) mon.tenNcc else "")

        val tonSau = (mon.slTon - soLuong).coerceAtLeast(0.0)
        conn.prepare("UPDATE mon_dich_vu SET sl_ton = ? WHERE id_food = ?").use { st ->
            st.bindDouble(1, tonSau)
            st.bindLong(2, idFood)
            st.step()
        }
        val defaultNote = when (resolvedLoai) {
            LoaiPhieuKho.XUAT_NOI_BO -> "Xuất dùng nội bộ"
            LoaiPhieuKho.XUAT_TRA_NCC -> if (nccName.isNotBlank()) "Xuất trả hàng cho $nccName" else "Xuất trả nhà cung cấp"
            else -> "Xuất hủy / hao hụt"
        }
        insertPhieuInternal(
            conn = conn,
            idVtu = 0L,
            tenVtu = mon.tenFood,
            dvt = mon.dviTinh,
            loai = resolvedLoai,
            soLuong = -soLuong,
            donGia = mon.giaVon.toDouble(),
            tonSau = tonSau,
            soChungTu = "",
            ghiChu = ghiChu.trim().ifBlank { defaultNote },
            nguoiTao = actorName.ifBlank { nguoiThaoTac() },
            idFood = idFood,
            idNcc = nccObj?.idNcc ?: 0L,
            tenNcc = nccName
        )
        consumeLotsFefoInternal(conn, idFood, soLuong, specificLotId = idPhieuLo)
        tonSau
    }

    /**
     * Hủy phiếu kho thủ công (NHAP, XUAT_HUY, XUAT_NOI_BO, XUAT_TRA_NCC, KIEM_KE, DAU_KY) khi gõ nhầm:
     *  - Đảo ngược số lượng tồn kho tương ứng
     *  - Tính lại Giá vốn bình quân của mặt hàng / nguyên vật liệu và đồng bộ lại công nợ NCC (nếu là phiếu nhập)
     */
    suspend fun huyPhieuKho(
        idPhieu: Long,
        lyDo: String = "",
        actorUsername: String = "",
        actorName: String = ""
    ): String = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        var target: D_PHIEU_KHO? = null
        conn.prepare("SELECT $PHIEU_SELECT_COLUMNS FROM phieu_kho WHERE id_phieu = ?").use { st ->
            st.bindLong(1, idPhieu)
            if (st.step()) target = readPhieuRow(st)
        }
        val phieu = target ?: throw Exception("Không tìm thấy phiếu kho #$idPhieu!")
        val lp = phieu.loaiPhieu
        if (!lp.canCancelManually) {
            throw Exception("Phiếu '${lp.label}' gắn với hóa đơn bán hàng, vui lòng dùng chức năng Hoàn/Hủy hóa đơn bên Báo cáo!")
        }
        if (actorUsername.isNotBlank()) {
            val perm = if (lp == LoaiPhieuKho.NHAP) StaffPermission.NHAP_KHO else StaffPermission.KIEM_KE_SUA_KHO
            val hasDirect = runCatching {
                LocalSqliteService.requirePermissionInternal(conn, actorUsername, perm)
                true
            }.getOrDefault(false)
            if (!hasDirect) {
                LocalSqliteService.requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_NHAN_SU)
            }
        }

        var txCommitted = false
        conn.execSQL("BEGIN IMMEDIATE TRANSACTION;")
        try {
            val resultMsg = if (phieu.idFood > 0L) {
                val mon = LocalSqliteService.getMonByIdInternal(conn, phieu.idFood)
                    ?: throw Exception("Không tìm thấy mặt hàng '${phieu.tenVtu}'!")
                val tonMoi = mon.slTon - phieu.soLuong
                if (phieu.soLuong > 0.0 && tonMoi < -1e-6 && OperatingMode.chanBanHetHang) {
                    throw Exception(
                        "Không thể hủy phiếu '${lp.label}' của '${mon.tenFood}' vì hàng trong phiếu đã xuất bán (Tồn hiện tại: ${formatSo(mon.slTon)} < ${formatSo(phieu.soLuong)} ${mon.dviTinh})!"
                    )
                }
                conn.prepare("DELETE FROM phieu_kho WHERE id_phieu = ?").use { st ->
                    st.bindLong(1, idPhieu)
                    st.step()
                }
                if (lp == LoaiPhieuKho.NHAP && phieu.soChungTu.isNotBlank() && phieu.idNcc > 0L) {
                    var remainSameDoc = 0L
                    conn.prepare("SELECT COUNT(*) FROM phieu_kho WHERE so_chung_tu = ? AND id_ncc = ?").use { st ->
                        st.bindText(1, phieu.soChungTu)
                        st.bindLong(2, phieu.idNcc)
                        if (st.step()) remainSameDoc = st.getLong(0)
                    }
                    if (remainSameDoc == 0L) {
                        conn.prepare("DELETE FROM phieu_chi_ncc WHERE so_chung_tu_nhap = ? AND id_ncc = ?").use { st ->
                            st.bindText(1, phieu.soChungTu)
                            st.bindLong(2, phieu.idNcc)
                            st.step()
                        }
                    }
                }
                // Tính lại giá vốn bình quân từ chuỗi phiếu còn lại của mặt hàng
                var runningTon = 0.0
                var runningVon = 0L
                var hasCostReceipt = false
                conn.prepare(
                    "SELECT loai, so_luong, don_gia FROM phieu_kho WHERE id_food = ? ORDER BY id_phieu ASC"
                ).use { st ->
                    st.bindLong(1, phieu.idFood)
                    while (st.step()) {
                        val l = st.getText(0)
                        val sl = st.getDouble(1)
                        val dg = round(st.getDouble(2)).toLong()
                        if ((l == "DAU_KY" || l == "NHAP") && sl > 0.0 && dg > 0L) {
                            runningVon = tinhGiaVonBinhQuan(runningTon, runningVon, sl, dg)
                            hasCostReceipt = true
                        }
                        runningTon += sl
                    }
                }
                val finalVon = if (hasCostReceipt) runningVon else if (lp == LoaiPhieuKho.NHAP || lp == LoaiPhieuKho.DAU_KY) 0L else mon.giaVon
                conn.prepare("UPDATE mon_dich_vu SET sl_ton = ?, gia_von = ? WHERE id_food = ?").use { st ->
                    st.bindDouble(1, tonMoi)
                    st.bindLong(2, finalVon)
                    st.bindLong(3, phieu.idFood)
                    st.step()
                }
                syncLotsWithStockInternal(conn, phieu.idFood, tonMoi)
                "Đã hủy phiếu ${lp.label} '${mon.tenFood}' → Tồn mới: ${formatSo(tonMoi)} ${mon.dviTinh}"
            } else if (phieu.idVtu > 0L) {
                val vt = getVatTuInternal(conn, phieu.idVtu)
                    ?: throw Exception("Không tìm thấy vật liệu '${phieu.tenVtu}'!")
                val tonMoi = vt.slTon - phieu.soLuong
                if (phieu.soLuong > 0.0 && tonMoi < -1e-6 && OperatingMode.chanBanHetHang) {
                    throw Exception("Không thể hủy phiếu này vì vật liệu đã được xuất dùng (Tồn hiện tại: ${formatSo(vt.slTon)} < ${formatSo(phieu.soLuong)} ${vt.dviTinh})!")
                }
                conn.prepare("DELETE FROM phieu_kho WHERE id_phieu = ?").use { st ->
                    st.bindLong(1, idPhieu)
                    st.step()
                }
                var runningTon = 0.0
                var runningGia = 0.0
                var hasCostReceipt = false
                conn.prepare(
                    "SELECT loai, so_luong, don_gia FROM phieu_kho WHERE id_vtu = ? ORDER BY id_phieu ASC"
                ).use { st ->
                    st.bindLong(1, phieu.idVtu)
                    while (st.step()) {
                        val l = st.getText(0)
                        val sl = st.getDouble(1)
                        val dg = st.getDouble(2)
                        if ((l == "DAU_KY" || l == "NHAP") && sl > 0.0 && dg > 0.0) {
                            val baseTon = runningTon.coerceAtLeast(0.0)
                            val avg = if (baseTon > 0.0 && runningGia > 0.0) {
                                (baseTon * runningGia + sl * dg) / (baseTon + sl)
                            } else dg
                            runningGia = round(avg * 100.0) / 100.0
                            hasCostReceipt = true
                        }
                        runningTon += sl
                    }
                }
                val finalGia = if (hasCostReceipt) runningGia else vt.donGia
                conn.prepare("UPDATE vat_tu SET sl_ton = ?, don_gia = ? WHERE id_vtu = ?").use { st ->
                    st.bindDouble(1, tonMoi)
                    st.bindDouble(2, finalGia)
                    st.bindLong(3, phieu.idVtu)
                    st.step()
                }
                recalcMonDungVatTuInternal(conn, phieu.idVtu)
                "Đã hủy phiếu ${lp.label} '${vt.tenVtu}' → Tồn mới: ${formatSo(tonMoi)} ${vt.dviTinh}"
            } else {
                conn.prepare("DELETE FROM phieu_kho WHERE id_phieu = ?").use { st ->
                    st.bindLong(1, idPhieu)
                    st.step()
                }
                "Đã hủy phiếu kho #$idPhieu"
            }

            conn.execSQL("COMMIT;")
            txCommitted = true
            KitLog.i("LocalKhoService", "Hủy phiếu kho #$idPhieu (${actorName.ifBlank { actorUsername }}): $lyDo")
            resultMsg
        } catch (ex: Throwable) {
            if (!txCommitted) runCatching { conn.execSQL("ROLLBACK;") }
            throw ex
        }
    }

    suspend fun kiemKeHangShop(
        idFood: Long,
        slThucTe: Double,
        ghiChu: String,
        actorUsername: String = "",
        actorName: String = ""
    ): Double = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            LocalSqliteService.requirePermissionInternal(conn, actorUsername, StaffPermission.KIEM_KE_SUA_KHO)
        }
        if (slThucTe < 0.0) throw Exception("Số lượng tồn thực tế không được âm!")
        val mon = LocalSqliteService.getMonByIdInternal(conn, idFood)
            ?: throw Exception("Không tìm thấy mặt hàng!")
        val delta = slThucTe - mon.slTon
        if (abs(delta) < 1e-6) return@withLock mon.slTon
        conn.prepare("UPDATE mon_dich_vu SET sl_ton = ? WHERE id_food = ?").use { st ->
            st.bindDouble(1, slThucTe)
            st.bindLong(2, idFood)
            st.step()
        }
        insertPhieuInternal(
            conn = conn,
            idVtu = 0L,
            tenVtu = mon.tenFood,
            dvt = mon.dviTinh,
            loai = LoaiPhieuKho.KIEM_KE,
            soLuong = delta,
            donGia = mon.giaVon.toDouble(),
            tonSau = slThucTe,
            soChungTu = "",
            ghiChu = ghiChu.trim().ifBlank { "Kiểm kê thực tế: ${formatSo(slThucTe)} ${mon.dviTinh}" },
            nguoiTao = actorName.ifBlank { nguoiThaoTac() },
            idFood = idFood
        )
        syncLotsWithStockInternal(conn, idFood, slThucTe)
        slThucTe
    }

    /**
     * Báo cáo cân đối Xuất - Nhập - Tồn trực tiếp theo mặt hàng (không định lượng) cho Shop
     */
    suspend fun getShopXntReport(fromEpochMs: Long = 0L, toEpochMs: Long = Long.MAX_VALUE): List<ShopXntRow> =
        LocalSqliteService.dbMutex.withLock {
            val conn = LocalSqliteService.getOrOpenConnection()
            val mons = LocalSqliteService.getAllMonInternal(conn)
            val recipeFoodIds = mutableSetOf<Long>()
            conn.prepare("SELECT DISTINCT id_food FROM thanh_phan_mon").use { st ->
                while (st.step()) recipeFoodIds.add(st.getLong(0))
            }

            // Doanh thu & giá vốn thực tế các mặt hàng đã bán trong kỳ từ hóa đơn đã thanh toán
            data class SoldStat(var qty: Double = 0.0, var revenue: Long = 0L, var cost: Long = 0L)
            val soldMap = mutableMapOf<Long, SoldStat>()
            conn.prepare(
                """
                SELECT ct.id_food,
                       COALESCE(SUM(CASE WHEN COALESCE(ct.is_kmai, 0) = 0 THEN ct.so_luong ELSE 0 END), 0),
                       COALESCE(SUM(ct.thanh_tien), 0),
                       COALESCE(SUM(CASE WHEN COALESCE(ct.is_kmai, 0) = 0 THEN ct.so_luong * CASE WHEN ct.gia_von_luc_ban > 0 THEN ct.gia_von_luc_ban ELSE COALESCE(m.gia_von, 0) END ELSE 0 END), 0)
                FROM chi_tiet_mon ct
                INNER JOIN hoa_don h ON h.id_hdon = ct.id_hdon
                LEFT JOIN mon_dich_vu m ON m.id_food = ct.id_food
                WHERE h.tinh_trang = 'DA_THANH_TOAN' AND h.paid_at >= ? AND h.paid_at <= ? AND COALESCE(ct.id_nvien_huy, 0) = 0
                GROUP BY ct.id_food
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, fromEpochMs)
                st.bindLong(2, toEpochMs)
                while (st.step()) {
                    val fid = st.getLong(0)
                    soldMap[fid] = SoldStat(
                        qty = st.getDouble(1),
                        revenue = st.getLong(2),
                        cost = round(st.getDouble(3)).toLong()
                    )
                }
            }

            // Biến động kho trong kỳ và sau kỳ từ phieu_kho (id_food > 0)
            data class MoveStat(
                var nhapQty: Double = 0.0,
                var nhapTien: Long = 0L,
                var banKhoQty: Double = 0.0,
                var hoanDonQty: Double = 0.0,
                var xuatKhacQty: Double = 0.0,
                var kiemKeQty: Double = 0.0,
                var afterPeriodDelta: Double = 0.0
            )
            val moveMap = mutableMapOf<Long, MoveStat>()
            conn.prepare(
                "SELECT id_food, loai, so_luong, thanh_tien, created_at FROM phieu_kho WHERE id_food > 0"
            ).use { st ->
                while (st.step()) {
                    val fid = st.getLong(0)
                    val loai = st.getText(1)
                    val sl = st.getDouble(2)
                    val tt = st.getLong(3)
                    val ts = st.getLong(4)
                    val m = moveMap.getOrPut(fid) { MoveStat() }
                    if (ts > toEpochMs) {
                        if (loai != "DAU_KY") m.afterPeriodDelta += sl
                    } else if (ts >= fromEpochMs) {
                        when (loai) {
                            "NHAP" -> {
                                m.nhapQty += sl
                                m.nhapTien += tt
                            }
                            "BAN_HANG" -> {
                                m.banKhoQty += abs(sl)
                            }
                            "HOAN_DON" -> {
                                m.hoanDonQty += abs(sl)
                            }
                            "XUAT_HUY", "XUAT_NOI_BO", "XUAT_TRA_NCC" -> {
                                m.xuatKhacQty += abs(sl)
                            }
                            "KIEM_KE" -> {
                                m.kiemKeQty += sl
                            }
                        }
                    }
                }
            }

            mons.map { mon ->
                val mv = moveMap[mon.idFood] ?: MoveStat()
                val sd = soldMap[mon.idFood]
                val hasRecipe = mon.idFood in recipeFoodIds
                val slBanHoaDon = sd?.qty ?: 0.0
                val slBan = if (mon.coQuanLyTon) (mv.banKhoQty - mv.hoanDonQty).coerceAtLeast(0.0) else slBanHoaDon
                val doanhThu = sd?.revenue ?: 0L
                val giaVonBan = sd?.cost ?: 0L
                val tonCuoi = if (mon.coQuanLyTon) (mon.slTon - mv.afterPeriodDelta) else 0.0
                val tonDau = if (mon.coQuanLyTon) {
                    tonCuoi - mv.nhapQty + mv.banKhoQty - mv.hoanDonQty + mv.xuatKhacQty - mv.kiemKeQty
                } else 0.0
                val dieuChinhNet = mv.kiemKeQty - mv.xuatKhacQty

                ShopXntRow(
                    idFood = mon.idFood,
                    maFood = mon.maFood.ifBlank { "SP${mon.idFood % 10000}" },
                    tenFood = mon.tenFood,
                    dviTinh = mon.dviTinh.ifBlank { "Cái" },
                    loai = mon.loai,
                    tenNcc = mon.tenNcc,
                    giaNhap = mon.giaVon,
                    giaBan = mon.donGia,
                    tonDauKy = tonDau,
                    slNhap = mv.nhapQty,
                    tienNhap = mv.nhapTien,
                    slXuatBan = slBan,
                    slBanHoaDon = slBanHoaDon,
                    isTheoDoiDinhLuong = hasRecipe,
                    doanhThuBan = doanhThu,
                    giaVonHangBan = giaVonBan,
                    slDieuChinhHuy = dieuChinhNet,
                    slXuatKhac = mv.xuatKhacQty,
                    slKiemKe = mv.kiemKeQty,
                    tonCuoiKy = tonCuoi,
                    slToiThieu = mon.slToiThieu,
                    quanLyTon = mon.quanLyTon
                )
            }
        }

    // ---------------------------- ĐỊNH LƯỢNG MÓN ----------------------------

    suspend fun getThanhPhanMon(idFood: Long): List<D_FOOD_THANHPHAN_MON> = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        val list = mutableListOf<D_FOOD_THANHPHAN_MON>()
        conn.prepare(
            """
            SELECT tp.id_tpm, tp.id_food, tp.id_vtu, COALESCE(vt.ten_vtu, 'Vật tư #' || tp.id_vtu),
                   COALESCE(vt.dvi_tinh, ''), COALESCE(vt.don_gia, 0), tp.dinh_luong, COALESCE(vt.sl_ton, 0)
            FROM thanh_phan_mon tp LEFT JOIN vat_tu vt ON vt.id_vtu = tp.id_vtu
            WHERE tp.id_food = ?
            ORDER BY tp.id_tpm ASC
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, idFood)
            while (st.step()) {
                list.add(
                    D_FOOD_THANHPHAN_MON(
                        idTpm = st.getLong(0),
                        idFood = st.getLong(1),
                        idVtu = st.getLong(2),
                        tenVtu = st.getText(3),
                        dviTinh = st.getText(4),
                        donGia = st.getDouble(5),
                        dinhLuong = st.getDouble(6),
                        slTon = st.getDouble(7)
                    )
                )
            }
        }
        list
    }

    /** Thêm / sửa định lượng (nếu nguyên liệu đã có trong món thì cập nhật định lượng mới) */
    suspend fun saveDinhLuong(idFood: Long, idVtu: Long, dinhLuong: Double): Long = LocalSqliteService.dbMutex.withLock {
        if (dinhLuong <= 0.0) throw Exception("Định lượng nguyên vật liệu phải lớn hơn 0!")
        val conn = LocalSqliteService.getOrOpenConnection()
        var existing = 0L
        conn.prepare("SELECT id_tpm FROM thanh_phan_mon WHERE id_food = ? AND id_vtu = ?").use { st ->
            st.bindLong(1, idFood)
            st.bindLong(2, idVtu)
            if (st.step()) existing = st.getLong(0)
        }
        if (existing > 0L) {
            conn.prepare("UPDATE thanh_phan_mon SET dinh_luong = ? WHERE id_tpm = ?").use { st ->
                st.bindDouble(1, dinhLuong)
                st.bindLong(2, existing)
                st.step()
            }
        } else {
            conn.prepare("INSERT INTO thanh_phan_mon (id_food, id_vtu, dinh_luong) VALUES (?, ?, ?)").use { st ->
                st.bindLong(1, idFood)
                st.bindLong(2, idVtu)
                st.bindDouble(3, dinhLuong)
                st.step()
            }
        }
        recalcGiaVonInternal(conn, idFood)
    }

    suspend fun deleteThanhPhan(idTpm: Long, idFood: Long): Long = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        conn.prepare("DELETE FROM thanh_phan_mon WHERE id_tpm = ?").use { st ->
            st.bindLong(1, idTpm)
            st.step()
        }
        recalcGiaVonInternal(conn, idFood)
    }

    /** Copy định lượng từ món khác (chỉ khi món đích chưa có thành phần - giống Vaadin) */
    suspend fun copyDinhLuong(targetFood: Long, sourceFood: Long): Int = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        var targetCount = 0L
        conn.prepare("SELECT COUNT(*) FROM thanh_phan_mon WHERE id_food = ?").use { st ->
            st.bindLong(1, targetFood)
            if (st.step()) targetCount = st.getLong(0)
        }
        if (targetCount > 0L) throw Exception("Chỉ copy khi món chưa có thành phần nào!")
        val src = mutableListOf<Pair<Long, Double>>()
        conn.prepare("SELECT id_vtu, dinh_luong FROM thanh_phan_mon WHERE id_food = ?").use { st ->
            st.bindLong(1, sourceFood)
            while (st.step()) src.add(st.getLong(0) to st.getDouble(1))
        }
        src.forEach { (idVtu, dl) ->
            conn.prepare("INSERT OR REPLACE INTO thanh_phan_mon (id_food, id_vtu, dinh_luong) VALUES (?, ?, ?)").use { st ->
                st.bindLong(1, targetFood)
                st.bindLong(2, idVtu)
                st.bindDouble(3, dl)
                st.step()
            }
        }
        recalcGiaVonInternal(conn, targetFood)
        src.size
    }

    suspend fun getDinhLuongSummary(): Map<Long, DinhLuongSummary> = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        val map = mutableMapOf<Long, DinhLuongSummary>()
        conn.prepare(
            """
            SELECT tp.id_food, COUNT(*), COALESCE(SUM(tp.dinh_luong * COALESCE(vt.don_gia, 0)), 0)
            FROM thanh_phan_mon tp LEFT JOIN vat_tu vt ON vt.id_vtu = tp.id_vtu
            GROUP BY tp.id_food
            """.trimIndent()
        ).use { st ->
            while (st.step()) {
                val idFood = st.getLong(0)
                map[idFood] = DinhLuongSummary(idFood, st.getLong(1).toInt(), round(st.getDouble(2)).toLong())
            }
        }
        map
    }

    /** Trừ kho khi thanh toán ở chế độ máy chủ LAN / Firebase (dựa trên chi tiết món đã tải về) */
    suspend fun truKhoTheoDanhSach(items: List<Pair<Long, Double>>, idHdon: Long, tenBan: String): Int =
        LocalSqliteService.dbMutex.withLock {
            val conn = LocalSqliteService.getOrOpenConnection()
            if (!OperatingMode.dinhLuong && !OperatingMode.demTon) return@withLock 0
            runCatching {
                var count = 0
                if (OperatingMode.dinhLuong) count += truKhoInternal(conn, items, idHdon, tenBan)
                if (OperatingMode.demTon) {
                    val shopItems = items.filter { (fid, _) -> isDirectStockItemInternal(conn, fid) }
                    if (shopItems.isNotEmpty()) count += truKhoShopInternal(conn, shopItems, idHdon, tenBan)
                }
                count
            }
                .onFailure { KitLog.e("LocalKhoService", "Lỗi trừ kho hóa đơn $idHdon", it) }
                .getOrDefault(0)
        }

    // ---------------------------- SAO LƯU / KHÔI PHỤC ----------------------------

    internal fun exportKhoInternal(conn: SQLiteConnection): Triple<List<D_VATTU>, List<D_FOOD_THANHPHAN_MON>, List<D_PHIEU_KHO>> {
        val vatTu = mutableListOf<D_VATTU>()
        conn.prepare(
            "SELECT id_vtu, ma_vtu, ten_vtu, dvi_tinh, don_gia, sl_ton, sl_toi_thieu, ten_nhom, ten_ncc, ghi_chu, ko_sdung, hinh_anh FROM vat_tu"
        ).use { st -> while (st.step()) vatTu.add(readVatTu(st, withUsage = false)) }

        val tp = mutableListOf<D_FOOD_THANHPHAN_MON>()
        conn.prepare("SELECT id_tpm, id_food, id_vtu, dinh_luong FROM thanh_phan_mon").use { st ->
            while (st.step()) {
                tp.add(D_FOOD_THANHPHAN_MON(idTpm = st.getLong(0), idFood = st.getLong(1), idVtu = st.getLong(2), dinhLuong = st.getDouble(3)))
            }
        }

        val phieu = mutableListOf<D_PHIEU_KHO>()
        conn.prepare(
            "SELECT $PHIEU_SELECT_COLUMNS FROM phieu_kho ORDER BY id_phieu ASC"
        ).use { st ->
            while (st.step()) phieu.add(readPhieuRow(st))
        }
        return Triple(vatTu, tp, phieu)
    }

    internal fun importKhoInternal(
        conn: SQLiteConnection,
        vatTu: List<D_VATTU>,
        thanhPhan: List<D_FOOD_THANHPHAN_MON>,
        phieuKho: List<D_PHIEU_KHO>,
        replaceExisting: Boolean = true
    ) {
        if (replaceExisting) {
            conn.execSQL("DELETE FROM thanh_phan_mon;")
            conn.execSQL("DELETE FROM phieu_kho;")
            conn.execSQL("DELETE FROM vat_tu;")
        }
        vatTu.forEach { v ->
            conn.prepare(
                """
                INSERT OR REPLACE INTO vat_tu (id_vtu, ma_vtu, ten_vtu, dvi_tinh, don_gia, sl_ton, sl_toi_thieu, ten_nhom, ten_ncc, ghi_chu, ko_sdung, hinh_anh)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, v.idVtu)
                st.bindText(2, v.maVtu)
                st.bindText(3, v.tenVtu)
                st.bindText(4, v.dviTinh)
                st.bindDouble(5, v.donGia)
                st.bindDouble(6, v.slTon)
                st.bindDouble(7, v.slToiThieu)
                st.bindText(8, v.tenNhom)
                st.bindText(9, v.tenNcc)
                st.bindText(10, v.ghiChu)
                st.bindLong(11, v.koSdung.toLong())
                st.bindText(12, v.hinhAnh)
                st.step()
            }
        }
        thanhPhan.forEach { t ->
            conn.prepare("INSERT OR REPLACE INTO thanh_phan_mon (id_food, id_vtu, dinh_luong) VALUES (?, ?, ?)").use { st ->
                st.bindLong(1, t.idFood)
                st.bindLong(2, t.idVtu)
                st.bindDouble(3, t.dinhLuong)
                st.step()
            }
        }
        phieuKho.forEach { p ->
            insertPhieuInternal(
                conn = conn, idVtu = p.idVtu, tenVtu = p.tenVtu, dvt = p.dviTinh,
                loai = p.loaiPhieu, soLuong = p.soLuong, donGia = p.donGia, tonSau = p.tonSau,
                soChungTu = p.soChungTu, ghiChu = p.ghiChu, ngay = p.ngay, createdAt = p.createdAt,
                idHdon = p.idHdon, nguoiTao = p.nguoiTao, idFood = p.idFood, giaBanMoi = p.giaBanMoi,
                idNcc = p.idNcc, tenNcc = p.tenNcc, hanSuDung = p.hanSuDung, soLo = p.soLo, slConLai = p.slConLai
            )
        }
        thanhPhan.map { it.idFood }.distinct().forEach { recalcGiaVonInternal(conn, it) }
        KitStorage.putBoolean(KEY_KHO_SEEDED, true)
    }
}
