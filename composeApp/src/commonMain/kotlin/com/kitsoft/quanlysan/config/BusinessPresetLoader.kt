package com.kitsoft.quanlysan.config

import banle.composeapp.generated.resources.Res
import com.kitsoft.quanlysan.model.D_FOOD_BAN
import com.kitsoft.quanlysan.model.D_FOOD_MON
import com.kitsoft.quanlysan.model.D_FOOD_MON_CA
import com.kitsoft.quanlysan.utils.KitLog
import com.kitsoft.quanlysan.utils.KitStorage
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.jetbrains.compose.resources.ExperimentalResourceApi

@Serializable
data class PresetCaJson(
    val tenCa: String = "",
    val gioBatDau: String = "06:00",
    val gioKetThuc: String = "17:00",
    val donGiaGio: Long = 0L,
    val thuApDung: String = "ALL"
)

@Serializable
data class PresetBanJson(
    val idBan: Long = 0L,
    val tenBan: String = "",
    val loaiSan: String = "",
    val tenKvuc: String = "",
    val donGiaGio: Long = 0L,
    val isMangVe: Int = 0,
    val soCho: Int = 1,
    val stt: Int = -1,
    val idMonMacDinh: Long = 0L,
    val ghiChu: String = ""
)

@Serializable
data class PresetMonJson(
    val idFood: Long = 0L,
    val maFood: String = "",
    val tenFood: String = "",
    val dviTinh: String = "Cái",
    val giaVon: Long = 0L,
    val donGia: Long = 0L,
    val slTon: Double = 0.0,
    val slToiThieu: Double = 0.0,
    val loai: String = "Hàng bán",
    val tenNcc: String = "",
    val favourite: Int = 0,
    val quanLyTon: Int? = null,
    val baoHanhThang: Int = 0,
    val coHsd: Int = 0,
    val giaDong: Int = 0,
    val khungGio: Int = 0,
    val maVach: String = "",
    val ghiChu: String = "",
    val danhSachCa: List<PresetCaJson> = emptyList()
)

@Serializable
data class BusinessPresetJson(
    val maMoHinh: String = "",
    val tenMoHinh: String = "",
    val icon: String = "",
    val baseEngineModel: String = "",
    val cheDoMacDinh: String = "",
    val donViBan: String = "",
    val khoGiayGoiY: String = "",
    val isRetailShop: Boolean? = null,
    val sortOrder: Int = 0,
    val isActive: Boolean = true,
    val updatedAt: Long = 0L,
    val danhSachBan: List<PresetBanJson> = emptyList(),
    val danhSachMon: List<PresetMonJson> = emptyList()
) {
    fun resolveEngineBusinessModel(): BusinessModel {
        val cleanMa = maMoHinh.trim().uppercase()
        BusinessModel.entries.firstOrNull { it.name == cleanMa }?.let { return it }
        val cleanEngine = baseEngineModel.trim().uppercase()
        BusinessModel.entries.firstOrNull { it.name == cleanEngine }?.let { return it }
        return if (isRetailShop == true) BusinessModel.SHOP_BAN_HANG else BusinessModel.CAFE_QUAN_AN
    }

    fun resolvedIcon(): String = icon.trim().ifBlank { resolveEngineBusinessModel().icon }

    fun resolvedTitle(): String = tenMoHinh.trim().ifBlank { resolveEngineBusinessModel().title }

    fun resolvedUnitTitle(): String = donViBan.trim().ifBlank { resolveEngineBusinessModel().unitTitle }

    fun resolvedUnitLower(): String = resolvedUnitTitle().lowercase()

    fun toBanList(model: BusinessModel = resolveEngineBusinessModel()): List<D_FOOD_BAN> {
        val defaultLoaiSan = when {
            model.isRetailShop -> "SHOP_BAN_LE"
            model == BusinessModel.SAN_THE_THAO -> "PICKLEBALL"
            else -> "CAFE"
        }
        val baseId = (model.ordinal + 1) * 1000L + 100L
        return danhSachBan.mapIndexedNotNull { idx, item ->
            val cleanName = item.tenBan.trim()
            if (cleanName.isEmpty()) return@mapIndexedNotNull null
            val resolvedId = if (item.idBan > 0L) item.idBan else (baseId + idx)
            D_FOOD_BAN(
                idBan = resolvedId,
                tenBan = cleanName,
                loaiSanStr = item.loaiSan.trim().ifBlank { defaultLoaiSan },
                donGiaGio = item.donGiaGio.coerceAtLeast(0L),
                tenKvuc = item.tenKvuc.trim().ifBlank { if (model.isRetailShop) "Quầy bán hàng" else "Khu chính" },
                isMangVe = if (item.isMangVe != 0) 1 else 0,
                soCho = item.soCho.coerceAtLeast(1),
                stt = if (item.stt >= 0) item.stt else idx,
                idMonMdinh = item.idMonMacDinh.coerceAtLeast(0L),
                ghiChu = item.ghiChu.trim()
            )
        }
    }

    fun toMonList(model: BusinessModel = resolveEngineBusinessModel()): List<D_FOOD_MON> {
        val defaultTag = if (model.isRetailShop) "SHOP" else "CAFE"
        val defaultQuanLyTon = if (model.isRetailShop) 1 else 0
        val baseId = (model.ordinal + 1) * 1000L + 201L
        return danhSachMon.mapIndexedNotNull { idx, item ->
            val cleanName = item.tenFood.trim()
            if (cleanName.isEmpty()) return@mapIndexedNotNull null
            val resolvedId = if (item.idFood > 0L) item.idFood else (baseId + idx)
            val resolvedMa = item.maFood.trim().ifBlank { "SP${resolvedId}" }
            val hasShifts = item.danhSachCa.isNotEmpty()
            val resolvedKhungGio = if (item.khungGio != 0 || hasShifts) 1 else 0
            val mappedShifts = item.danhSachCa.mapIndexed { caIdx, ca ->
                D_FOOD_MON_CA(
                    idCa = caIdx.toLong() + 1L,
                    idFood = resolvedId,
                    tenCa = ca.tenCa.trim(),
                    gioBatDau = ca.gioBatDau.trim().ifBlank { "06:00" },
                    gioKetThuc = ca.gioKetThuc.trim().ifBlank { "17:00" },
                    donGiaGio = ca.donGiaGio.coerceAtLeast(0L),
                    thuApDung = ca.thuApDung.trim().ifBlank { "ALL" }
                )
            }
            D_FOOD_MON(
                idFood = resolvedId,
                maFood = resolvedMa,
                tenFood = cleanName,
                dviTinh = item.dviTinh.trim().ifBlank { if (model.isRetailShop) "Cái" else "Phần" },
                giaVon = item.giaVon.coerceAtLeast(0L),
                donGia = item.donGia.coerceAtLeast(0L),
                slTon = item.slTon.coerceAtLeast(0.0),
                slToiThieu = item.slToiThieu.coerceAtLeast(0.0),
                loai = item.loai.trim().ifBlank { "Hàng bán" },
                tenNcc = item.tenNcc.trim(),
                tagNhom = defaultTag,
                favourite = if (item.favourite != 0) 1 else 0,
                quanLyTon = item.quanLyTon ?: defaultQuanLyTon,
                baoHanhThang = item.baoHanhThang.coerceAtLeast(0),
                coHsd = if (item.coHsd != 0) 1 else 0,
                giaDong = if (item.giaDong != 0) 1 else 0,
                khungGio = resolvedKhungGio,
                maVach = item.maVach.trim(),
                ghiChu = item.ghiChu.trim(),
                danhSachCa = mappedShifts
            )
        }
    }
}

/**
 * Bộ nạp dữ liệu mẫu theo Loại hình kinh doanh từ các file JSON trong `composeResources/files/presets/`.
 * Người phát triển có thể chỉnh sửa trực tiếp các file `.json` (danh sách bàn, món và giá mẫu) mà không cần sửa code Kotlin.
 */
object BusinessPresetLoader {
    private const val NODE_BUSINESS_CATALOG = "pos_business_catalog"
    private const val KEY_ONBOARDED_SLOTS = "KS_SAMPLE_ONBOARDED_SLOTS_V1"

    private val presetJsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val loadMutex = Mutex()

    @kotlin.concurrent.Volatile
    private var cachedMap: Map<BusinessModel, BusinessPresetJson> = emptyMap()

    @kotlin.concurrent.Volatile
    private var cachedCloudCatalogByCode: Map<String, BusinessPresetJson> = emptyMap()

    fun getCachedPreset(model: BusinessModel): BusinessPresetJson? =
        cachedCloudCatalogByCode[model.name] ?: cachedMap[model]

    fun hasCompletedSampleOnboarding(accountSlotId: String): Boolean {
        val clean = accountSlotId.trim().uppercase().ifBlank { "LOCAL_DEFAULT" }
        val raw = KitStorage.getString(KEY_ONBOARDED_SLOTS, "")
        return raw.split(',').any { it.trim().equals(clean, ignoreCase = true) }
    }

    fun markSampleOnboardingCompleted(accountSlotId: String) {
        val clean = accountSlotId.trim().uppercase().ifBlank { "LOCAL_DEFAULT" }
        val existing = KitStorage.getString(KEY_ONBOARDED_SLOTS, "")
            .split(',')
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() }
            .toMutableSet()
        existing.add(clean)
        KitStorage.putString(KEY_ONBOARDED_SLOTS, existing.joinToString(","))
    }

    private fun resolveFirebaseRoot(): String =
        AppConfig.firebaseUrl.trim().trimEnd('/').takeIf { it.startsWith("https://", ignoreCase = true) }
            ?: AppConfig.DEFAULT_FIREBASE_URL.trimEnd('/')

    private fun buildCatalogHttpClient(): HttpClient = HttpClient {
        install(HttpTimeout) {
            connectTimeoutMillis = 4_500
            requestTimeoutMillis = 6_000
            socketTimeoutMillis = 6_000
        }
        expectSuccess = false
    }

    private val brandDishReplacements: List<Pair<Regex, String>> = listOf(
        Regex("(?i)nước\\s+suối\\s+aquafina") to "Nước suối tinh khiết 500ml",
        Regex("(?i)\\b(aquafina|lavie|la\\s*vie|dasani)\\b") to "Nước tinh khiết 500ml",
        Regex("(?i)revive\\s+chanh\\s+muối") to "Nước điện giải Chanh muối",
        Regex("(?i)\\brevive\\b") to "Nước điện giải",
        Regex("(?i)(bò\\s+húc\\s+red\\s*bull|red\\s*bull|sting|monster\\s+energy)") to "Nước tăng lực lon 250ml",
        Regex("(?i)\\b(coca\\s*-?\\s*cola|coca|pepsi|7\\s*up|mirinda)\\b") to "Nước ngọt có gas lon 330ml",
        Regex("(?i)\\b(heineken|tiger\\s+crystal|bia\\s+tiger)\\b") to "Đồ uống lúa mạch lon 330ml",
        Regex("(?i)chuột\\s+không\\s+dây\\s+logitech(\\s+silent)?") to "Chuột Không Dây Văn Phòng",
        Regex("(?i)\\b(logitech|corsair|razer)\\b") to "Phụ kiện Văn phòng",
        Regex("(?i)vợt\\s+cầu\\s+lông\\s+yonex(\\s+astrox)?") to "Vợt Cầu Lông Carbon Công Thủ Toàn Diện",
        Regex("(?i)\\b(yonex|li-?ning|victor)\\b") to "Thể thao Tiêu chuẩn"
    )

    private val brandSupplierReplacements: List<Pair<Regex, String>> = listOf(
        Regex("(?i)\\b(yonex\\s*vn|yonex|li-?ning|victor)\\b") to "Kho Dụng cụ Thể thao",
        Regex("(?i)\\b(aquafina|lavie|pepsico|coca\\s*-?\\s*cola|suntory|red\\s*bull)\\b") to "Đại lý Nước giải khát",
        Regex("(?i)\\b(logitech|asus|dell|acer|lenovo|msi|gigabyte|kingston|corsair)\\b") to "Tổng kho Linh kiện & Phụ kiện"
    )

    internal fun sanitizeNeutralPresetSample(preset: BusinessPresetJson): BusinessPresetJson {
        fun cleanDishText(raw: String): String {
            var s = raw.trim()
            if (s.isEmpty()) return s
            for ((rx, rep) in brandDishReplacements) {
                s = rx.replace(s, rep)
            }
            return s.replace(Regex("\\s{2,}"), " ").trim()
        }

        fun cleanSupplierText(raw: String): String {
            var s = raw.trim()
            if (s.isEmpty()) return s
            for ((rx, rep) in brandSupplierReplacements) {
                s = rx.replace(s, rep)
            }
            return s.replace(Regex("\\s{2,}"), " ").trim()
        }

        return preset.copy(
            danhSachMon = preset.danhSachMon.map { m ->
                m.copy(
                    tenFood = cleanDishText(m.tenFood),
                    tenNcc = cleanSupplierText(m.tenNcc),
                    ghiChu = cleanDishText(m.ghiChu)
                )
            }
        )
    }

    @OptIn(ExperimentalResourceApi::class)
    private suspend fun readBundledPreset(model: BusinessModel): BusinessPresetJson? {
        val resourcePath = "files/presets/${model.presetJsonFile}"
        return runCatching {
            val bytes = Res.readBytes(resourcePath)
            sanitizeNeutralPresetSample(
                presetJsonParser.decodeFromString(
                    BusinessPresetJson.serializer(),
                    bytes.decodeToString()
                )
            ).let { parsed ->
                parsed.copy(
                    maMoHinh = parsed.maMoHinh.ifBlank { model.name },
                    tenMoHinh = parsed.tenMoHinh.ifBlank { model.title },
                    icon = parsed.icon.ifBlank { model.icon },
                    baseEngineModel = parsed.baseEngineModel.ifBlank { model.name },
                    donViBan = parsed.donViBan.ifBlank { model.unitTitle },
                    isRetailShop = parsed.isRetailShop ?: model.isRetailShop
                )
            }
        }.onFailure { err ->
            KitLog.e("BusinessPresetLoader", "Không thể đọc file JSON dữ liệu mẫu '$resourcePath'", err)
        }.getOrNull()
    }

    /**
     * Tải toàn bộ danh sách Loại hình & Món/Giá mẫu từ `/pos_business_catalog` trên Firebase;
     * nếu thiết bị đang Offline thì tự động dùng 6 gói JSON mẫu đóng gói sẵn trong ứng dụng.
     */
    suspend fun fetchCloudCatalogList(forceNetwork: Boolean = false): List<BusinessPresetJson> =
        withContext(Dispatchers.Default) {
            if (!forceNetwork && cachedCloudCatalogByCode.isNotEmpty()) {
                return@withContext cachedCloudCatalogByCode.values
                    .filter { it.isActive }
                    .sortedWith(compareBy<BusinessPresetJson> { it.sortOrder }.thenBy { it.resolvedTitle() })
            }
            val remoteItems = mutableListOf<BusinessPresetJson>()
            val client = buildCatalogHttpClient()
            try {
                runCatching {
                    val resp = client.get("${resolveFirebaseRoot()}/$NODE_BUSINESS_CATALOG.json")
                    if (resp.status.isSuccess()) {
                        val body = resp.bodyAsText().trim()
                        if (body.isNotEmpty() && body != "null" && body.startsWith("{")) {
                            val obj = presetJsonParser.parseToJsonElement(body).jsonObject
                            for ((key, elem) in obj.entries) {
                                runCatching {
                                    val item = sanitizeNeutralPresetSample(
                                        presetJsonParser.decodeFromString(BusinessPresetJson.serializer(), elem.toString())
                                    )
                                    val normalized = if (item.maMoHinh.isBlank()) item.copy(maMoHinh = key.uppercase()) else item.copy(maMoHinh = item.maMoHinh.uppercase())
                                    if (normalized.isActive) {
                                        remoteItems.add(normalized)
                                    }
                                }
                            }
                        }
                    }
                }
            } finally {
                runCatching { client.close() }
            }

            if (remoteItems.isNotEmpty()) {
                val mapByCode = remoteItems.associateBy { it.maMoHinh.uppercase() }
                cachedCloudCatalogByCode = cachedCloudCatalogByCode + mapByCode
                val engineUpdates = mutableMapOf<BusinessModel, BusinessPresetJson>()
                remoteItems.forEach { item ->
                    BusinessModel.entries.firstOrNull { it.name == item.maMoHinh.uppercase() }?.let { bm ->
                        engineUpdates[bm] = item
                    }
                }
                if (engineUpdates.isNotEmpty()) {
                    cachedMap = cachedMap + engineUpdates
                }
                return@withContext remoteItems.sortedWith(compareBy<BusinessPresetJson> { it.sortOrder }.thenBy { it.resolvedTitle() })
            }

            // Dự phòng Offline từ 6 file JSON có sẵn trong ứng dụng
            BusinessModel.entries.mapIndexedNotNull { index, bm ->
                (cachedMap[bm] ?: readBundledPreset(bm)?.also { cachedMap = cachedMap + (bm to it) })
                    ?.copy(sortOrder = index + 1)
            }
        }

    /**
     * Tải gói Món & Bàn mẫu theo Mã loại hình (VD: `SHOP_QUAN_AO`, `VUA_TRAI_CAY`, hoặc mã ngành tùy chỉnh trên Firebase).
     */
    suspend fun fetchPresetByCode(code: String, preferCloud: Boolean = true): BusinessPresetJson? =
        withContext(Dispatchers.Default) {
            val cleanCode = code.trim().uppercase()
            if (cleanCode.isEmpty() || cleanCode == "ALL") return@withContext null
            if (!preferCloud) {
                cachedCloudCatalogByCode[cleanCode]?.let { return@withContext it }
            }
            if (preferCloud) {
                val client = buildCatalogHttpClient()
                try {
                    val fetched = runCatching {
                        val resp = client.get("${resolveFirebaseRoot()}/$NODE_BUSINESS_CATALOG/$cleanCode.json")
                        if (resp.status.isSuccess()) {
                            val body = resp.bodyAsText().trim()
                            if (body.isNotEmpty() && body != "null" && body.startsWith("{")) {
                                sanitizeNeutralPresetSample(
                                    presetJsonParser.decodeFromString(BusinessPresetJson.serializer(), body)
                                ).let { if (it.maMoHinh.isBlank()) it.copy(maMoHinh = cleanCode) else it }
                            } else null
                        } else null
                    }.getOrNull()
                    if (fetched != null) {
                        cachedCloudCatalogByCode = cachedCloudCatalogByCode + (cleanCode to fetched)
                        BusinessModel.entries.firstOrNull { it.name == cleanCode }?.let { bm ->
                            cachedMap = cachedMap + (bm to fetched)
                        }
                        return@withContext fetched
                    }
                } finally {
                    runCatching { client.close() }
                }
            }
            cachedCloudCatalogByCode[cleanCode]?.let { return@withContext it }
            val matchedBm = BusinessModel.entries.firstOrNull { it.name == cleanCode } ?: return@withContext null
            preloadPreset(matchedBm, forceReload = false)
        }

    suspend fun preloadPreset(model: BusinessModel, forceReload: Boolean = false): BusinessPresetJson? {
        if (!forceReload) {
            cachedCloudCatalogByCode[model.name]?.let { return it }
            cachedMap[model]?.let { return it }
        }
        if (forceReload) {
            fetchPresetByCode(model.name, preferCloud = true)?.let { return it }
        }
        return loadMutex.withLock {
            if (!forceReload) {
                cachedCloudCatalogByCode[model.name]?.let { return@withLock it }
                cachedMap[model]?.let { return@withLock it }
            }
            readBundledPreset(model)?.also { parsed ->
                cachedMap = cachedMap + (model to parsed)
            }
        }
    }

    suspend fun preloadAllPresets() {
        BusinessModel.entries.forEach { bm ->
            preloadPreset(bm)
        }
    }
}
