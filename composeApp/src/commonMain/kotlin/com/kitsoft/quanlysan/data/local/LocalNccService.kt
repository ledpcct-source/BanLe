package com.kitsoft.quanlysan.data.local

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.execSQL
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.utils.KitLog
import com.kitsoft.quanlysan.utils.removeVietnameseAccents
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Dịch vụ Shop mở rộng (SQLite cục bộ - nơi ghi duy nhất trên Máy quầy):
 *  - Danh bạ Nhà cung cấp (NCC) & Công nợ phải trả (tham khảo TabNhaCungCap + QuanLyCongNoDiChoView bên Vaadin)
 *  - Phiếu nhập hàng nhiều dòng: tạo mặt hàng mới ngay khi nhập, giá vốn bình quân gia quyền, ghi nợ NCC
 *  - Lô hàng có Hạn sử dụng (FEFO) & Tra cứu Bảo hành theo hóa đơn đã bán
 */
object LocalNccService {

    private fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()
    private fun nguoiThaoTac(): String = SessionManager.currentUser?.tenNhanVien ?: "Quản lý"

    // ==========================================================================
    // SCHEMA
    // ==========================================================================

    internal fun createNccSchema(conn: SQLiteConnection) {
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS nha_cung_cap (
                id_ncc INTEGER PRIMARY KEY,
                ma_ncc TEXT NOT NULL DEFAULT '',
                ten_ncc TEXT NOT NULL,
                ten_ncc_kd TEXT NOT NULL DEFAULT '',
                dien_thoai TEXT NOT NULL DEFAULT '',
                nguoi_lien_he TEXT NOT NULL DEFAULT '',
                dia_chi TEXT NOT NULL DEFAULT '',
                hinh_thuc_tt TEXT NOT NULL DEFAULT 'CHUYEN_KHOAN',
                han_thanh_toan TEXT NOT NULL DEFAULT '',
                ghi_chu TEXT NOT NULL DEFAULT '',
                is_pin INTEGER NOT NULL DEFAULT 0,
                ko_sdung INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_ncc_kd ON nha_cung_cap(ten_ncc_kd);")
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS phieu_chi_ncc (
                id_phieu_chi INTEGER PRIMARY KEY AUTOINCREMENT,
                so_phieu TEXT NOT NULL DEFAULT '',
                id_ncc INTEGER NOT NULL DEFAULT 0,
                ten_ncc TEXT NOT NULL DEFAULT '',
                so_tien INTEGER NOT NULL DEFAULT 0,
                hinh_thuc TEXT NOT NULL DEFAULT 'TIEN_MAT',
                so_chung_tu_nhap TEXT NOT NULL DEFAULT '',
                noi_dung TEXT NOT NULL DEFAULT '',
                nguoi_tao TEXT NOT NULL DEFAULT '',
                ngay TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent()
        )
        conn.execSQL("CREATE INDEX IF NOT EXISTS idx_pchi_ncc ON phieu_chi_ncc(id_ncc);")
    }

    private fun normalizeName(name: String): String =
        name.trim().removeVietnameseAccents().lowercase().replace(Regex("\\s+"), " ")

    // ==========================================================================
    // NHÀ CUNG CẤP
    // ==========================================================================

    private const val NCC_SELECT = """
        SELECT n.id_ncc, n.ma_ncc, n.ten_ncc, n.dien_thoai, n.nguoi_lien_he, n.dia_chi, n.hinh_thuc_tt, n.han_thanh_toan,
               n.ghi_chu, n.is_pin, n.ko_sdung, n.created_at, n.updated_at,
               (SELECT COUNT(DISTINCT p.so_chung_tu) FROM phieu_kho p WHERE p.id_ncc = n.id_ncc AND p.loai = 'NHAP'),
               (SELECT COUNT(*) FROM mon_dich_vu m WHERE m.id_ncc = n.id_ncc),
               MAX(0, (SELECT COALESCE(SUM(CASE WHEN p.loai = 'NHAP' THEN p.thanh_tien WHEN p.loai = 'XUAT_TRA_NCC' THEN -p.thanh_tien ELSE 0 END), 0) FROM phieu_kho p WHERE p.id_ncc = n.id_ncc AND p.loai IN ('NHAP', 'XUAT_TRA_NCC'))),
               (SELECT COALESCE(SUM(c.so_tien), 0) FROM phieu_chi_ncc c WHERE c.id_ncc = n.id_ncc),
               COALESCE((SELECT p.ngay FROM phieu_kho p WHERE p.id_ncc = n.id_ncc AND p.loai = 'NHAP' ORDER BY p.id_phieu DESC LIMIT 1), '')
        FROM nha_cung_cap n
    """

    private fun readNcc(st: SQLiteStatement): D_NHA_CUNG_CAP = D_NHA_CUNG_CAP(
        idNcc = st.getLong(0),
        maNcc = st.getText(1),
        tenNcc = st.getText(2),
        dienThoai = st.getText(3),
        nguoiLienHe = st.getText(4),
        diaChi = st.getText(5),
        hinhThucTt = st.getText(6),
        hanThanhToan = st.getText(7),
        ghiChu = st.getText(8),
        isPin = st.getLong(9).toInt(),
        koSdung = st.getLong(10).toInt(),
        createdAt = st.getLong(11),
        updatedAt = st.getLong(12),
        soPhieuNhap = st.getLong(13).toInt(),
        soMatHang = st.getLong(14).toInt(),
        tongNhap = st.getLong(15),
        daTra = st.getLong(16),
        lanNhapCuoi = st.getText(17)
    )

    internal fun getNccInternal(conn: SQLiteConnection, idNcc: Long): D_NHA_CUNG_CAP? {
        if (idNcc <= 0L) return null
        conn.prepare("$NCC_SELECT WHERE n.id_ncc = ?").use { st ->
            st.bindLong(1, idNcc)
            return if (st.step()) readNcc(st) else null
        }
    }

    suspend fun getNccList(): List<D_NHA_CUNG_CAP> = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        val list = mutableListOf<D_NHA_CUNG_CAP>()
        conn.prepare("$NCC_SELECT ORDER BY n.ko_sdung ASC, n.is_pin DESC, n.updated_at DESC, n.ten_ncc ASC").use { st ->
            while (st.step()) list.add(readNcc(st))
        }
        list
    }

    suspend fun saveNcc(ncc: D_NHA_CUNG_CAP, actorUsername: String = ""): D_NHA_CUNG_CAP = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            LocalSqliteService.requirePermissionInternal(conn, actorUsername, StaffPermission.NHAP_KHO)
        }
        val ten = ncc.tenNcc.trim()
        if (ten.isBlank()) throw Exception("Vui lòng nhập tên nhà cung cấp!")
        val kd = normalizeName(ten)
        conn.prepare("SELECT COUNT(*) FROM nha_cung_cap WHERE ten_ncc_kd = ? AND id_ncc != ?").use { st ->
            st.bindText(1, kd)
            st.bindLong(2, ncc.idNcc)
            if (st.step() && st.getLong(0) > 0L) throw Exception("Tên nhà cung cấp '$ten' đã tồn tại!")
        }
        val now = nowMs()
        val id = if (ncc.idNcc > 0L) ncc.idNcc else now
        val ma = ncc.maNcc.trim().ifBlank {
            var count = 0L
            conn.prepare("SELECT COUNT(*) FROM nha_cung_cap").use { st -> if (st.step()) count = st.getLong(0) }
            "NCC" + (count + 1).toString().padStart(4, '0')
        }
        val existingCreated = if (ncc.idNcc > 0L) {
            var c = 0L
            conn.prepare("SELECT created_at FROM nha_cung_cap WHERE id_ncc = ?").use { st ->
                st.bindLong(1, ncc.idNcc)
                if (st.step()) c = st.getLong(0)
            }
            c
        } else 0L
        conn.prepare(
            """
            INSERT OR REPLACE INTO nha_cung_cap (id_ncc, ma_ncc, ten_ncc, ten_ncc_kd, dien_thoai, nguoi_lien_he, dia_chi, hinh_thuc_tt,
                                                 han_thanh_toan, ghi_chu, is_pin, ko_sdung, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, id)
            st.bindText(2, ma)
            st.bindText(3, ten)
            st.bindText(4, kd)
            st.bindText(5, ncc.dienThoai.trim())
            st.bindText(6, ncc.nguoiLienHe.trim())
            st.bindText(7, ncc.diaChi.trim())
            st.bindText(8, HinhThucTtNcc.fromCode(ncc.hinhThucTt).code)
            st.bindText(9, ncc.hanThanhToan.trim())
            st.bindText(10, ncc.ghiChu.trim())
            st.bindLong(11, ncc.isPin.toLong())
            st.bindLong(12, ncc.koSdung.toLong())
            st.bindLong(13, if (existingCreated > 0L) existingCreated else now)
            st.bindLong(14, now)
            st.step()
        }
        // Đồng bộ tên NCC hiển thị trên mặt hàng & phiếu kho khi đổi tên
        if (ncc.idNcc > 0L) {
            conn.prepare("UPDATE mon_dich_vu SET ten_ncc = ? WHERE id_ncc = ?").use { st ->
                st.bindText(1, ten)
                st.bindLong(2, id)
                st.step()
            }
            conn.prepare("UPDATE phieu_kho SET ten_ncc = ? WHERE id_ncc = ?").use { st ->
                st.bindText(1, ten)
                st.bindLong(2, id)
                st.step()
            }
        }
        getNccInternal(conn, id) ?: ncc.copy(idNcc = id, maNcc = ma, tenNcc = ten)
    }

    /** Xóa NCC: nếu đã phát sinh nhập hàng / trả nợ thì chỉ chuyển Ngưng giao dịch. @return "XOA" | "NGUNG" */
    suspend fun deleteNcc(idNcc: Long, actorUsername: String = ""): String = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            LocalSqliteService.requirePermissionInternal(conn, actorUsername, StaffPermission.NHAP_KHO)
        }
        var used = 0L
        conn.prepare(
            "SELECT (SELECT COUNT(*) FROM phieu_kho WHERE id_ncc = ?) + (SELECT COUNT(*) FROM phieu_chi_ncc WHERE id_ncc = ?)"
        ).use { st ->
            st.bindLong(1, idNcc)
            st.bindLong(2, idNcc)
            if (st.step()) used = st.getLong(0)
        }
        if (used > 0L) {
            conn.prepare("UPDATE nha_cung_cap SET ko_sdung = 1, updated_at = ? WHERE id_ncc = ?").use { st ->
                st.bindLong(1, nowMs())
                st.bindLong(2, idNcc)
                st.step()
            }
            "NGUNG"
        } else {
            conn.prepare("DELETE FROM nha_cung_cap WHERE id_ncc = ?").use { st ->
                st.bindLong(1, idNcc)
                st.step()
            }
            conn.prepare("UPDATE mon_dich_vu SET id_ncc = 0 WHERE id_ncc = ?").use { st ->
                st.bindLong(1, idNcc)
                st.step()
            }
            "XOA"
        }
    }

    suspend fun togglePinNcc(idNcc: Long, pin: Boolean): Boolean = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        conn.prepare("UPDATE nha_cung_cap SET is_pin = ? WHERE id_ncc = ?").use { st ->
            st.bindLong(1, if (pin) 1L else 0L)
            st.bindLong(2, idNcc)
            st.step()
        }
        true
    }

    // ==========================================================================
    // CÔNG NỢ & PHIẾU CHI TRẢ NỢ NCC
    // ==========================================================================

    private fun readPhieuChi(st: SQLiteStatement): D_PHIEU_CHI_NCC = D_PHIEU_CHI_NCC(
        idPhieuChi = st.getLong(0),
        soPhieu = st.getText(1),
        idNcc = st.getLong(2),
        tenNcc = st.getText(3),
        soTien = st.getLong(4),
        hinhThuc = st.getText(5),
        soChungTuNhap = st.getText(6),
        noiDung = st.getText(7),
        nguoiTao = st.getText(8),
        ngay = st.getText(9),
        createdAt = st.getLong(10)
    )

    private const val PHIEU_CHI_COLUMNS =
        "id_phieu_chi, so_phieu, id_ncc, ten_ncc, so_tien, hinh_thuc, so_chung_tu_nhap, noi_dung, nguoi_tao, ngay, created_at"

    suspend fun getPhieuChiNcc(idNcc: Long = 0L, limit: Int = 300): List<D_PHIEU_CHI_NCC> = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        val list = mutableListOf<D_PHIEU_CHI_NCC>()
        val sql = if (idNcc > 0L) {
            "SELECT $PHIEU_CHI_COLUMNS FROM phieu_chi_ncc WHERE id_ncc = ? ORDER BY id_phieu_chi DESC LIMIT ?"
        } else {
            "SELECT $PHIEU_CHI_COLUMNS FROM phieu_chi_ncc ORDER BY id_phieu_chi DESC LIMIT ?"
        }
        conn.prepare(sql).use { st ->
            var idx = 1
            if (idNcc > 0L) st.bindLong(idx++, idNcc)
            st.bindLong(idx, limit.toLong())
            while (st.step()) list.add(readPhieuChi(st))
        }
        list
    }

    /** Số phiếu chi tự tăng theo tháng: PC-MM/YYYY-n */
    private fun nextSoPhieuChiInternal(conn: SQLiteConnection): String {
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val prefix = "PC-${now.monthNumber.toString().padStart(2, '0')}/${now.year}-"
        var count = 0L
        conn.prepare("SELECT COUNT(*) FROM phieu_chi_ncc WHERE so_phieu LIKE ?").use { st ->
            st.bindText(1, "$prefix%")
            if (st.step()) count = st.getLong(0)
        }
        return prefix + (count + 1)
    }

    private fun insertPhieuChiInternal(
        conn: SQLiteConnection,
        ncc: D_NHA_CUNG_CAP,
        soTien: Long,
        hinhThuc: String,
        soChungTuNhap: String,
        noiDung: String,
        nguoiTao: String
    ): D_PHIEU_CHI_NCC {
        val soPhieu = nextSoPhieuChiInternal(conn)
        val ngay = LocalSqliteService.currentDateTimeDisplay()
        val created = nowMs()
        conn.prepare(
            """
            INSERT INTO phieu_chi_ncc (so_phieu, id_ncc, ten_ncc, so_tien, hinh_thuc, so_chung_tu_nhap, noi_dung, nguoi_tao, ngay, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { st ->
            st.bindText(1, soPhieu)
            st.bindLong(2, ncc.idNcc)
            st.bindText(3, ncc.tenNcc)
            st.bindLong(4, soTien)
            st.bindText(5, if (hinhThuc == "CHUYEN_KHOAN") "CHUYEN_KHOAN" else "TIEN_MAT")
            st.bindText(6, soChungTuNhap)
            st.bindText(7, noiDung)
            st.bindText(8, nguoiTao)
            st.bindText(9, ngay)
            st.bindLong(10, created)
            st.step()
        }
        var newId = 0L
        conn.prepare("SELECT last_insert_rowid()").use { st -> if (st.step()) newId = st.getLong(0) }
        return D_PHIEU_CHI_NCC(
            idPhieuChi = newId, soPhieu = soPhieu, idNcc = ncc.idNcc, tenNcc = ncc.tenNcc, soTien = soTien,
            hinhThuc = hinhThuc, soChungTuNhap = soChungTuNhap, noiDung = noiDung, nguoiTao = nguoiTao,
            ngay = ngay, createdAt = created
        )
    }

    /** Trả nợ NCC (cho phép trả một phần, không vượt quá số còn nợ) */
    suspend fun traNoNcc(
        idNcc: Long,
        soTien: Long,
        hinhThuc: String,
        noiDung: String,
        actorUsername: String = "",
        actorName: String = ""
    ): D_PHIEU_CHI_NCC = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            LocalSqliteService.requirePermissionInternal(conn, actorUsername, StaffPermission.NHAP_KHO)
        }
        if (soTien <= 0L) throw Exception("Số tiền trả nợ phải lớn hơn 0!")
        val ncc = getNccInternal(conn, idNcc) ?: throw Exception("Không tìm thấy nhà cung cấp!")
        if (soTien > ncc.conNo) {
            throw Exception("Số tiền trả (${groupThousands(soTien)} đ) vượt quá số còn nợ (${groupThousands(ncc.conNo)} đ)!")
        }
        insertPhieuChiInternal(
            conn = conn,
            ncc = ncc,
            soTien = soTien,
            hinhThuc = hinhThuc,
            soChungTuNhap = "",
            noiDung = noiDung.trim().ifBlank { "Thanh toán công nợ ${ncc.tenNcc}" },
            nguoiTao = actorName.ifBlank { nguoiThaoTac() }
        )
    }

    suspend fun deletePhieuChi(idPhieuChi: Long, actorUsername: String = ""): Boolean = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            LocalSqliteService.requirePermissionInternal(conn, actorUsername, StaffPermission.NHAP_KHO)
        }
        conn.prepare("DELETE FROM phieu_chi_ncc WHERE id_phieu_chi = ?").use { st ->
            st.bindLong(1, idPhieuChi)
            st.step()
        }
        true
    }

    // ==========================================================================
    // MẶT HÀNG SHOP: TẠO NHANH / CẬP NHẬT MÃ VẠCH - BẢO HÀNH - HSD - NCC
    // ==========================================================================

    private fun ensureMaVachUniqueInternal(conn: SQLiteConnection, maVach: String, exceptIdFood: Long) {
        val code = maVach.trim()
        if (code.isBlank()) return
        conn.prepare("SELECT ten_food FROM mon_dich_vu WHERE ma_vach = ? AND id_food != ? LIMIT 1").use { st ->
            st.bindText(1, code)
            st.bindLong(2, exceptIdFood)
            if (st.step()) throw Exception("Mã vạch '$code' đã gán cho mặt hàng '${st.getText(0)}'!")
        }
    }

    private fun nextFreeFoodIdInternal(conn: SQLiteConnection, seed: Long): Long {
        var id = seed
        while (true) {
            var exists = false
            conn.prepare("SELECT COUNT(*) FROM mon_dich_vu WHERE id_food = ?").use { st ->
                st.bindLong(1, id)
                exists = st.step() && st.getLong(0) > 0L
            }
            if (!exists) return id
            id++
        }
    }

    private fun insertNewShopMonInternal(conn: SQLiteConnection, mon: D_FOOD_MON, ncc: D_NHA_CUNG_CAP?, seed: Long): D_FOOD_MON {
        val ten = mon.tenFood.trim()
        if (ten.isBlank()) throw Exception("Vui lòng nhập tên mặt hàng mới!")
        ensureMaVachUniqueInternal(conn, mon.maVach, 0L)
        val newId = nextFreeFoodIdInternal(conn, seed)
        val ma = mon.maFood.trim().ifBlank { "SP" + (newId % 100000).toString().padStart(5, '0') }
        val savedImage = if (mon.hinhAnh.isBlank()) "" else {
            LocalImagePlatform.importAndSaveImage(mon.hinhAnh, "mon", newId).getOrDefault(mon.hinhAnh.trim())
        }
        val created = mon.copy(
            idFood = newId,
            maFood = ma,
            tenFood = ten,
            dviTinh = mon.dviTinh.trim().ifBlank { "Cái" },
            loai = mon.loai.trim().ifBlank { "Hàng hóa bán lẻ" },
            tagNhom = "SHOP",
            slTon = 0.0,
            quanLyTon = 1,
            maVach = mon.maVach.trim(),
            idNcc = ncc?.idNcc ?: mon.idNcc,
            tenNcc = ncc?.tenNcc ?: mon.tenNcc,
            hinhAnh = savedImage
        )
        LocalSqliteService.upsertMonInternal(conn, created, ma)
        return created
    }

    /** Tạo mới mặt hàng Shop đầy đủ thuộc tính (mã vạch, bảo hành, HSD, NCC) + ghi tồn đầu kỳ */
    suspend fun taoMatHangShop(
        mon: D_FOOD_MON,
        tonDauKy: Double = 0.0,
        actorUsername: String = "",
        actorName: String = ""
    ): D_FOOD_MON = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            LocalSqliteService.requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        val ncc = getNccInternal(conn, mon.idNcc)
        val created = insertNewShopMonInternal(conn, mon, ncc, nowMs())
        val ton = if (mon.quanLyTon != 0) tonDauKy.coerceAtLeast(0.0) else 0.0
        val finalMon = created.copy(slTon = ton, quanLyTon = mon.quanLyTon, giaVon = mon.giaVon, donGia = mon.donGia)
        LocalSqliteService.upsertMonInternal(conn, finalMon, finalMon.maFood)
        if (ton > 0.0) {
            LocalKhoService.insertPhieuInternal(
                conn = conn,
                idVtu = 0L,
                tenVtu = finalMon.tenFood,
                dvt = finalMon.dviTinh,
                loai = LoaiPhieuKho.DAU_KY,
                soLuong = ton,
                donGia = finalMon.giaVon.toDouble(),
                tonSau = ton,
                soChungTu = "DK-${finalMon.idFood % 10000}",
                ghiChu = "Tồn đầu kỳ khi tạo mặt hàng",
                nguoiTao = actorName.ifBlank { nguoiThaoTac() },
                idFood = finalMon.idFood,
                giaBanMoi = finalMon.donGia,
                idNcc = ncc?.idNcc ?: 0L,
                tenNcc = ncc?.tenNcc ?: ""
            )
        }
        LocalSqliteService.getMonByIdInternal(conn, finalMon.idFood) ?: finalMon
    }

    /** Cập nhật các thuộc tính Shop mở rộng của mặt hàng có sẵn */
    suspend fun capNhatThongTinShop(
        idFood: Long,
        maVach: String,
        baoHanhThang: Int,
        coHsd: Int,
        idNcc: Long,
        actorUsername: String = ""
    ): D_FOOD_MON = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        if (actorUsername.isNotBlank()) {
            LocalSqliteService.requirePermissionInternal(conn, actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
        }
        ensureMaVachUniqueInternal(conn, maVach, idFood)
        val ncc = getNccInternal(conn, idNcc)
        conn.prepare(
            """
            UPDATE mon_dich_vu SET ma_vach = ?, bao_hanh_thang = ?, co_hsd = ?, id_ncc = ?,
                   ten_ncc = CASE WHEN ? != '' THEN ? ELSE ten_ncc END
            WHERE id_food = ?
            """.trimIndent()
        ).use { st ->
            st.bindText(1, maVach.trim())
            st.bindLong(2, baoHanhThang.coerceAtLeast(0).toLong())
            st.bindLong(3, if (coHsd != 0) 1L else 0L)
            st.bindLong(4, ncc?.idNcc ?: 0L)
            st.bindText(5, ncc?.tenNcc ?: "")
            st.bindText(6, ncc?.tenNcc ?: "")
            st.bindLong(7, idFood)
            st.step()
        }
        LocalSqliteService.getMonByIdInternal(conn, idFood) ?: throw Exception("Không tìm thấy mặt hàng!")
    }

    suspend fun timMatHangTheoMa(code: String): D_FOOD_MON? = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        LocalSqliteService.findMonByCodeInternal(conn, code)
    }

    // ==========================================================================
    // PHIẾU NHẬP HÀNG SHOP NHIỀU DÒNG
    // ==========================================================================

    /**
     * Lưu phiếu nhập Shop trong 1 giao dịch duy nhất:
     *  1. Tạo mặt hàng mới cho các dòng chưa có trong danh mục (idFood = 0)
     *  2. Cộng tồn, tính giá vốn bình quân gia quyền, cập nhật giá bán & NCC mặc định
     *  3. Ghi phiếu kho loại NHAP (kèm NCC, số lô, hạn sử dụng -> theo dõi FEFO)
     *  4. Nếu có trả tiền ngay cho NCC -> ghi phiếu chi (phần còn lại tự thành công nợ)
     */
    suspend fun luuPhieuNhapShop(req: PhieuNhapShopRequest): PhieuNhapShopResult = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        if (req.lines.isEmpty()) throw Exception("Phiếu nhập chưa có mặt hàng nào!")
        if (req.actorUsername.isNotBlank()) {
            LocalSqliteService.requirePermissionInternal(conn, req.actorUsername, StaffPermission.NHAP_KHO)
            if (req.lines.any { it.idFood <= 0L }) {
                LocalSqliteService.requirePermissionInternal(conn, req.actorUsername, StaffPermission.QUAN_LY_DANH_MUC)
            }
        }
        val ncc = getNccInternal(conn, req.idNcc)
        if (req.idNcc > 0L && ncc == null) throw Exception("Nhà cung cấp đã chọn không còn tồn tại!")
        val soChungTu = req.soChungTu.trim().ifBlank { "PN-" + LocalSqliteService.currentTimestampCompact().replace("_", "-") }
        val nguoiTao = req.actorName.ifBlank { nguoiThaoTac() }
        val ngay = LocalSqliteService.currentDateTimeDisplay()
        val created = nowMs()

        var tongTien = 0L
        var soMoi = 0
        try {
            conn.execSQL("BEGIN TRANSACTION;")
            req.lines.forEachIndexed { idx, line ->
                if (line.soLuong <= 0.0) throw Exception("Dòng ${idx + 1}: số lượng nhập phải lớn hơn 0!")
                if (line.donGiaNhap < 0L) throw Exception("Dòng ${idx + 1}: giá nhập không được âm!")
                var mon = if (line.idFood > 0L) LocalSqliteService.getMonByIdInternal(conn, line.idFood) else null
                if (mon == null) {
                    val draft = line.monMoi ?: throw Exception("Dòng ${idx + 1}: không tìm thấy mặt hàng!")
                    mon = insertNewShopMonInternal(
                        conn = conn,
                        mon = draft.copy(donGia = if (line.giaBanMoi > 0L) line.giaBanMoi else draft.donGia, giaVon = 0L),
                        ncc = ncc,
                        seed = created + idx
                    )
                    soMoi++
                }
                val hsd = line.hanSuDung.trim()
                if (hsd.isNotBlank() && parseIsoDateOrNull(hsd) == null) {
                    throw Exception("Dòng ${idx + 1}: hạn sử dụng '$hsd' không hợp lệ!")
                }
                val tonSau = mon.slTon + line.soLuong
                val giaVonMoi = LocalKhoService.tinhGiaVonBinhQuan(mon.slTon, mon.giaVon, line.soLuong, line.donGiaNhap)
                val giaBan = if (line.giaBanMoi > 0L) line.giaBanMoi else mon.donGia
                conn.prepare(
                    """
                    UPDATE mon_dich_vu SET sl_ton = ?, gia_von = ?, don_gia = ?, quan_ly_ton = CASE WHEN quan_ly_ton = 2 THEN 2 ELSE 1 END,
                           co_hsd = CASE WHEN ? != '' THEN 1 ELSE co_hsd END,
                           id_ncc = CASE WHEN ? > 0 THEN ? ELSE id_ncc END,
                           ten_ncc = CASE WHEN ? != '' THEN ? ELSE ten_ncc END
                    WHERE id_food = ?
                    """.trimIndent()
                ).use { st ->
                    st.bindDouble(1, tonSau)
                    st.bindLong(2, giaVonMoi)
                    st.bindLong(3, giaBan)
                    st.bindText(4, hsd)
                    st.bindLong(5, ncc?.idNcc ?: 0L)
                    st.bindLong(6, ncc?.idNcc ?: 0L)
                    st.bindText(7, ncc?.tenNcc ?: "")
                    st.bindText(8, ncc?.tenNcc ?: "")
                    st.bindLong(9, mon.idFood)
                    st.step()
                }
                val ghiChuDong = buildString {
                    append(req.ghiChu.trim().ifBlank { if (ncc != null) "Nhập hàng từ ${ncc.tenNcc}" else "Nhập hàng Shop" })
                    if (giaBan != mon.donGia) append(" • Giá bán mới: ${groupThousands(giaBan)} đ")
                    if (hsd.isNotBlank()) append(" • HSD: ${formatNgayVn(hsd)}")
                }
                LocalKhoService.insertPhieuInternal(
                    conn = conn,
                    idVtu = 0L,
                    tenVtu = mon.tenFood,
                    dvt = mon.dviTinh,
                    loai = LoaiPhieuKho.NHAP,
                    soLuong = line.soLuong,
                    donGia = line.donGiaNhap.toDouble(),
                    tonSau = tonSau,
                    soChungTu = soChungTu,
                    ghiChu = ghiChuDong,
                    ngay = ngay,
                    createdAt = created,
                    nguoiTao = nguoiTao,
                    idFood = mon.idFood,
                    giaBanMoi = giaBan,
                    idNcc = ncc?.idNcc ?: 0L,
                    tenNcc = ncc?.tenNcc ?: "",
                    hanSuDung = hsd,
                    soLo = line.soLo.trim(),
                    slConLai = if (hsd.isNotBlank()) line.soLuong else 0.0
                )
                tongTien += line.thanhTien
            }

            var daTra = 0L
            if (ncc != null && req.soTienTraNgay > 0L) {
                daTra = minOf(req.soTienTraNgay, tongTien)
                if (daTra > 0L) {
                    insertPhieuChiInternal(
                        conn = conn,
                        ncc = ncc,
                        soTien = daTra,
                        hinhThuc = req.hinhThucTra,
                        soChungTuNhap = soChungTu,
                        noiDung = "Thanh toán ngay khi nhập phiếu $soChungTu",
                        nguoiTao = nguoiTao
                    )
                }
            }
            conn.execSQL("COMMIT;")
            PhieuNhapShopResult(
                soChungTu = soChungTu,
                soDong = req.lines.size,
                soMatHangMoi = soMoi,
                tongTien = tongTien,
                daTra = if (ncc != null) daTra else tongTien,
                tenNcc = ncc?.tenNcc ?: ""
            )
        } catch (ex: Exception) {
            runCatching { conn.execSQL("ROLLBACK;") }
            KitLog.e("LocalNccService", "Lỗi lưu phiếu nhập Shop", ex)
            throw ex
        }
    }

    // ==========================================================================
    // HẠN SỬ DỤNG & BẢO HÀNH
    // ==========================================================================

    suspend fun getLoHsdList(includeEmpty: Boolean = false): List<ShopLoHsdRow> = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        val list = mutableListOf<ShopLoHsdRow>()
        conn.prepare(
            """
            SELECT p.id_phieu, p.id_food, COALESCE(m.ten_food, p.ten_vtu), p.dvi_tinh, p.so_lo, p.han_su_dung,
                   p.so_luong, p.sl_con_lai, p.don_gia, p.ngay, p.ten_ncc, p.so_chung_tu
            FROM phieu_kho p LEFT JOIN mon_dich_vu m ON m.id_food = p.id_food
            WHERE p.id_food > 0 AND p.han_su_dung != '' AND (p.sl_con_lai > 0 OR ? = 1)
            ORDER BY p.han_su_dung ASC, p.id_phieu ASC
            LIMIT 1000
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, if (includeEmpty) 1L else 0L)
            while (st.step()) {
                list.add(
                    ShopLoHsdRow(
                        idPhieu = st.getLong(0),
                        idFood = st.getLong(1),
                        tenFood = st.getText(2),
                        dviTinh = st.getText(3),
                        soLo = st.getText(4),
                        hanSuDung = st.getText(5),
                        slNhap = st.getDouble(6),
                        slConLai = st.getDouble(7),
                        donGiaNhap = st.getDouble(8),
                        ngayNhap = st.getText(9),
                        tenNcc = st.getText(10),
                        soChungTu = st.getText(11)
                    )
                )
            }
        }
        list
    }

    suspend fun getBaoHanhList(limit: Int = 500): List<ShopBaoHanhRow> = LocalSqliteService.dbMutex.withLock {
        val conn = LocalSqliteService.getOrOpenConnection()
        val list = mutableListOf<ShopBaoHanhRow>()
        conn.prepare(
            """
            SELECT ct.id_hdct, ct.id_hdon, ct.id_food, ct.ten_food, ct.so_luong, ct.don_gia,
                   h.ten_khach, h.sdt, h.ten_ban, h.paid_at,
                   CASE WHEN ct.bao_hanh_thang > 0 THEN ct.bao_hanh_thang ELSE COALESCE(m.bao_hanh_thang, 0) END AS bh,
                   ct.ghi_chu
            FROM chi_tiet_mon ct
            INNER JOIN hoa_don h ON h.id_hdon = ct.id_hdon
            LEFT JOIN mon_dich_vu m ON m.id_food = ct.id_food
            WHERE h.tinh_trang = 'DA_THANH_TOAN'
              AND COALESCE(ct.is_kmai, 0) = 0
              AND COALESCE(ct.id_nvien_huy, 0) = 0
              AND (CASE WHEN ct.bao_hanh_thang > 0 THEN ct.bao_hanh_thang ELSE COALESCE(m.bao_hanh_thang, 0) END) > 0
            ORDER BY h.paid_at DESC
            LIMIT ?
            """.trimIndent()
        ).use { st ->
            st.bindLong(1, limit.toLong())
            while (st.step()) {
                list.add(
                    ShopBaoHanhRow(
                        idHdct = st.getLong(0),
                        idHdon = st.getLong(1),
                        idFood = st.getLong(2),
                        tenFood = st.getText(3),
                        soLuong = st.getDouble(4),
                        donGia = st.getLong(5),
                        tenKhach = st.getText(6),
                        sdt = st.getText(7),
                        tenBan = st.getText(8),
                        paidAt = st.getLong(9),
                        baoHanhThang = st.getLong(10).toInt(),
                        ghiChu = st.getText(11)
                    )
                )
            }
        }
        list
    }

    // ==========================================================================
    // SAO LƯU / KHÔI PHỤC
    // ==========================================================================

    internal fun exportNccInternal(conn: SQLiteConnection): Pair<List<D_NHA_CUNG_CAP>, List<D_PHIEU_CHI_NCC>> {
        val nccs = mutableListOf<D_NHA_CUNG_CAP>()
        runCatching {
            conn.prepare("$NCC_SELECT ORDER BY n.id_ncc ASC").use { st ->
                while (st.step()) nccs.add(readNcc(st))
            }
        }
        val chis = mutableListOf<D_PHIEU_CHI_NCC>()
        runCatching {
            conn.prepare("SELECT $PHIEU_CHI_COLUMNS FROM phieu_chi_ncc ORDER BY id_phieu_chi ASC").use { st ->
                while (st.step()) chis.add(readPhieuChi(st))
            }
        }
        return nccs to chis
    }

    internal fun importNccInternal(
        conn: SQLiteConnection,
        nccs: List<D_NHA_CUNG_CAP>,
        phieuChi: List<D_PHIEU_CHI_NCC>,
        replaceExisting: Boolean
    ) {
        if (replaceExisting) {
            conn.execSQL("DELETE FROM nha_cung_cap;")
            conn.execSQL("DELETE FROM phieu_chi_ncc;")
        }
        nccs.forEach { n ->
            conn.prepare(
                """
                INSERT OR REPLACE INTO nha_cung_cap (id_ncc, ma_ncc, ten_ncc, ten_ncc_kd, dien_thoai, nguoi_lien_he, dia_chi, hinh_thuc_tt,
                                                     han_thanh_toan, ghi_chu, is_pin, ko_sdung, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, n.idNcc)
                st.bindText(2, n.maNcc)
                st.bindText(3, n.tenNcc)
                st.bindText(4, normalizeName(n.tenNcc))
                st.bindText(5, n.dienThoai)
                st.bindText(6, n.nguoiLienHe)
                st.bindText(7, n.diaChi)
                st.bindText(8, n.hinhThucTt)
                st.bindText(9, n.hanThanhToan)
                st.bindText(10, n.ghiChu)
                st.bindLong(11, n.isPin.toLong())
                st.bindLong(12, n.koSdung.toLong())
                st.bindLong(13, n.createdAt)
                st.bindLong(14, n.updatedAt)
                st.step()
            }
        }
        phieuChi.forEach { c ->
            conn.prepare(
                """
                INSERT OR REPLACE INTO phieu_chi_ncc (id_phieu_chi, so_phieu, id_ncc, ten_ncc, so_tien, hinh_thuc, so_chung_tu_nhap, noi_dung, nguoi_tao, ngay, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { st ->
                st.bindLong(1, c.idPhieuChi)
                st.bindText(2, c.soPhieu)
                st.bindLong(3, c.idNcc)
                st.bindText(4, c.tenNcc)
                st.bindLong(5, c.soTien)
                st.bindText(6, c.hinhThuc)
                st.bindText(7, c.soChungTuNhap)
                st.bindText(8, c.noiDung)
                st.bindText(9, c.nguoiTao)
                st.bindText(10, c.ngay)
                st.bindLong(11, c.createdAt)
                st.step()
            }
        }
    }
}
