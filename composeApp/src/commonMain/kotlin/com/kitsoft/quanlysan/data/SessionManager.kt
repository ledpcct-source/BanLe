package com.kitsoft.quanlysan.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.model.D_NHANVIEN
import com.kitsoft.quanlysan.model.StaffPermission
import com.kitsoft.quanlysan.utils.KitStorage

/**
 * Quản lý phiên đăng nhập của người dùng / nhân viên trên ứng dụng di động
 */
object SessionManager {
    private const val KEY_SAVED_MA_QUAN = "SESSION_SAVED_MA_QUAN"
    private const val KEY_SAVED_USERNAME = "SESSION_SAVED_USERNAME"
    private const val KEY_REMEMBER_ME = "SESSION_REMEMBER_ME"
    private const val KEY_LAN_SESSION_TOKEN = "SESSION_LAN_TOKEN_V1"

    var currentUser: D_NHANVIEN? by mutableStateOf(null)
    var isLoggedIn: Boolean by mutableStateOf(false)

    fun hasPermission(permission: StaffPermission): Boolean {
        val u = currentUser ?: return false
        return u.hasPermission(permission)
    }

    val isManagerOrAdmin: Boolean
        get() {
            val role = currentUser?.loaiNhanVien.orEmpty()
            return role.equals("ADMIN", ignoreCase = true) ||
                role.equals("QUAN_LY", ignoreCase = true) ||
                hasPermission(StaffPermission.QUAN_LY_NHAN_SU)
        }

    /**
     * Token đăng nhập do máy chủ LAN (Spring Boot) cấp tại /api/san/auth/login.
     * Được gửi kèm mọi request qua header "Authorization: Bearer <token>" (xem [applyAuthHeader]).
     */
    @kotlin.concurrent.Volatile
    var apiToken: String? = null

    /** Chữ ký xác thực phiên đăng nhập nội bộ do Máy quầy cấp để chống giả mạo quyền hạn trên mạng LAN */
    @kotlin.concurrent.Volatile
    var lanSessionToken: String = ""
        private set

    fun updateLanSessionToken(token: String) {
        lanSessionToken = token.trim()
        KitStorage.putString(KEY_LAN_SESSION_TOKEN, lanSessionToken)
    }

    /** Gắn header xác thực cho request tới máy chủ LAN (không áp dụng cho Firebase / SQLite cục bộ). */
    fun applyAuthHeader(builder: io.ktor.http.HttpMessageBuilder) {
        val token = apiToken
        if (!token.isNullOrBlank() && AppConfig.serverType == com.kitsoft.quanlysan.config.ServerType.NOI_BO) {
            builder.headers.append(io.ktor.http.HttpHeaders.Authorization, "Bearer $token")
        }
    }

    var savedMaQuan: String by mutableStateOf("QUAN01")
    var savedUsername: String by mutableStateOf("admin")
    var rememberMe: Boolean by mutableStateOf(true)

    fun loginSuccess(user: D_NHANVIEN, maQuan: String) {
        Snapshot.withMutableSnapshot {
            currentUser = user
            savedMaQuan = maQuan
            savedUsername = user.tenDangNhap
            isLoggedIn = true
        }
        AppConfig.updateMaQuan(maQuan)
        com.kitsoft.quanlysan.theme.ThemePreferences.loadUserLayoutPreferences(user.tenDangNhap)

        if (rememberMe) {
            saveCredentials(maQuan, user.tenDangNhap)
        }
    }

    fun saveCredentials(maQuan: String, username: String) {
        savedMaQuan = maQuan
        savedUsername = username
        KitStorage.putString(KEY_SAVED_MA_QUAN, maQuan)
        KitStorage.putString(KEY_SAVED_USERNAME, username)
        KitStorage.putBoolean(KEY_REMEMBER_ME, rememberMe)
    }

    fun logout() {
        Snapshot.withMutableSnapshot {
            currentUser = null
            isLoggedIn = false
        }
        apiToken = null
        updateLanSessionToken("")
        com.kitsoft.quanlysan.theme.ThemePreferences.loadUserLayoutPreferences("default")
        com.kitsoft.quanlysan.license.LicenseCloudService.setAutoLoginEnabled(false)
    }

    fun loadFromStorage() {
        val q = KitStorage.getString(KEY_SAVED_MA_QUAN, "")
        if (q.isNotBlank()) {
            savedMaQuan = q
            AppConfig.maQuan = q
        }
        val u = KitStorage.getString(KEY_SAVED_USERNAME, "")
        if (u.isNotBlank()) {
            savedUsername = u
        }
        rememberMe = KitStorage.getBoolean(KEY_REMEMBER_ME, true)
        lanSessionToken = KitStorage.getString(KEY_LAN_SESSION_TOKEN, "")
    }

    init {
        loadFromStorage()
    }
}
