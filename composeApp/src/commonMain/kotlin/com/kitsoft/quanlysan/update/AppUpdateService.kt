package com.kitsoft.quanlysan.update

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kitsoft.quanlysan.AppDistributionPlatform
import com.kitsoft.quanlysan.getPlatform
import com.kitsoft.quanlysan.utils.KitStorage
import io.ktor.client.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.Clock
import kotlinx.serialization.json.*

enum class UpdateCheckStatus {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    NOT_PUBLISHED_YET,
    ERROR
}

data class UpdateCheckResult(
    val status: UpdateCheckStatus = UpdateCheckStatus.IDLE,
    val platform: AppDistributionPlatform = getPlatform().distributionPlatform,
    val currentVersion: String = getPlatform().appVersion,
    val remoteVersion: String? = null,
    val checkedEndpoint: String = "",
    val storeWebUrl: String = "",
    val nativeStoreUri: String = "",
    val releaseNotes: String = "",
    val message: String = "",
    val checkedAtMillis: Long = 0L
)

/**
 * Cấu hình sẵn kênh kiểm tra cập nhật & đường dẫn Store cho từng phiên bản nền tảng
 * (Windows -> Microsoft Store / AppInstaller, Android -> Google Play / APK JSON, iOS -> App Store).
 */
object AppUpdateService {
    private const val KEY_WIN_PRODUCT_ID = "UPD_WIN_MS_PRODUCT_ID"
    private const val KEY_WIN_MARKET = "UPD_WIN_MS_MARKET"
    private const val KEY_WIN_MANIFEST_URL = "UPD_WIN_MANIFEST_URL"
    private const val KEY_ANDROID_PKG_ID = "UPD_ANDROID_PKG_ID"
    private const val KEY_ANDROID_MANIFEST_URL = "UPD_ANDROID_MANIFEST_URL"
    private const val KEY_IOS_APP_ID = "UPD_IOS_APP_ID"
    private const val KEY_IOS_BUNDLE_ID = "UPD_IOS_BUNDLE_ID"
    private const val KEY_IOS_MANIFEST_URL = "UPD_IOS_MANIFEST_URL"
    private const val KEY_OTHER_MANIFEST_URL = "UPD_OTHER_MANIFEST_URL"

    const val DEFAULT_WINDOWS_PRODUCT_ID = "9NTTD59NL4S6"
    const val DEFAULT_ANDROID_PACKAGE = "com.kitsoft.quanlysan"
    const val DEFAULT_IOS_BUNDLE = "com.pic2ai.shop.banle"
    const val MICROSOFT_APPS_HOME = "https://apps.microsoft.com/home?hl=vi-vn&gl=VN"
    const val MICROSOFT_PARTNER_URL = "https://partner.microsoft.com/dashboard"

    var windowsMsProductId: String by mutableStateOf(DEFAULT_WINDOWS_PRODUCT_ID)
    var windowsMsMarket: String by mutableStateOf("VN")
    var windowsManifestUrl: String by mutableStateOf("")

    var androidPackageId: String by mutableStateOf(DEFAULT_ANDROID_PACKAGE)
    var androidManifestUrl: String by mutableStateOf("")

    var iosAppStoreId: String by mutableStateOf("")
    var iosBundleId: String by mutableStateOf(DEFAULT_IOS_BUNDLE)
    var iosManifestUrl: String by mutableStateOf("")

    var otherDesktopManifestUrl: String by mutableStateOf("")

    var lastResult: UpdateCheckResult by mutableStateOf(UpdateCheckResult())
        private set

    private var loaded = false
    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

    val activePlatform: AppDistributionPlatform
        get() = getPlatform().distributionPlatform

    val currentVersion: String
        get() = getPlatform().appVersion

    val currentBuildCode: Long
        get() = getPlatform().appBuildCode

    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        windowsMsProductId = KitStorage.getString(KEY_WIN_PRODUCT_ID, DEFAULT_WINDOWS_PRODUCT_ID)
            .trim().ifBlank { DEFAULT_WINDOWS_PRODUCT_ID }
        windowsMsMarket = KitStorage.getString(KEY_WIN_MARKET, "VN").ifBlank { "VN" }.uppercase()
        windowsManifestUrl = KitStorage.getString(KEY_WIN_MANIFEST_URL, "").trim()
        androidPackageId = KitStorage.getString(KEY_ANDROID_PKG_ID, DEFAULT_ANDROID_PACKAGE)
            .ifBlank { DEFAULT_ANDROID_PACKAGE }
        androidManifestUrl = KitStorage.getString(KEY_ANDROID_MANIFEST_URL, "").trim()
        iosAppStoreId = KitStorage.getString(KEY_IOS_APP_ID, "").trim()
        iosBundleId = KitStorage.getString(KEY_IOS_BUNDLE_ID, DEFAULT_IOS_BUNDLE)
            .ifBlank { DEFAULT_IOS_BUNDLE }
        iosManifestUrl = KitStorage.getString(KEY_IOS_MANIFEST_URL, "").trim()
        otherDesktopManifestUrl = KitStorage.getString(KEY_OTHER_MANIFEST_URL, "").trim()
        lastResult = initialDefaultResult()
    }

    fun saveChannelConfig(
        winProductId: String = windowsMsProductId,
        winMarket: String = windowsMsMarket,
        winManifestUrl: String = windowsManifestUrl,
        androidPkg: String = androidPackageId,
        androidFeedUrl: String = androidManifestUrl,
        iosStoreId: String = iosAppStoreId,
        iosBundle: String = iosBundleId,
        iosFeedUrl: String = iosManifestUrl,
        otherFeedUrl: String = otherDesktopManifestUrl
    ) {
        ensureLoaded()
        windowsMsProductId = winProductId.trim().ifBlank { DEFAULT_WINDOWS_PRODUCT_ID }
        windowsMsMarket = winMarket.trim().ifBlank { "VN" }.uppercase()
        windowsManifestUrl = winManifestUrl.trim()
        androidPackageId = androidPkg.trim().ifBlank { DEFAULT_ANDROID_PACKAGE }
        androidManifestUrl = androidFeedUrl.trim()
        iosAppStoreId = iosStoreId.trim()
        iosBundleId = iosBundle.trim().ifBlank { DEFAULT_IOS_BUNDLE }
        iosManifestUrl = iosFeedUrl.trim()
        otherDesktopManifestUrl = otherFeedUrl.trim()

        KitStorage.putString(KEY_WIN_PRODUCT_ID, windowsMsProductId)
        KitStorage.putString(KEY_WIN_MARKET, windowsMsMarket)
        KitStorage.putString(KEY_WIN_MANIFEST_URL, windowsManifestUrl)
        KitStorage.putString(KEY_ANDROID_PKG_ID, androidPackageId)
        KitStorage.putString(KEY_ANDROID_MANIFEST_URL, androidManifestUrl)
        KitStorage.putString(KEY_IOS_APP_ID, iosAppStoreId)
        KitStorage.putString(KEY_IOS_BUNDLE_ID, iosBundleId)
        KitStorage.putString(KEY_IOS_MANIFEST_URL, iosManifestUrl)
        KitStorage.putString(KEY_OTHER_MANIFEST_URL, otherDesktopManifestUrl)
        lastResult = initialDefaultResult()
    }

    fun getTargetUrlsForPlatform(platform: AppDistributionPlatform = activePlatform): Pair<String, String> {
        ensureLoaded()
        return when (platform) {
            AppDistributionPlatform.WINDOWS -> {
                val id = windowsMsProductId.trim()
                val market = windowsMsMarket.ifBlank { "VN" }
                if (id.isNotBlank()) {
                    val web = "https://apps.microsoft.com/detail/$id?hl=vi-vn&gl=$market"
                    val uri = "ms-windows-store://pdp/?productid=$id"
                    web to uri
                } else {
                    MICROSOFT_APPS_HOME to "ms-windows-store://home"
                }
            }
            AppDistributionPlatform.ANDROID -> {
                val pkg = androidPackageId.ifBlank { DEFAULT_ANDROID_PACKAGE }
                val web = "https://play.google.com/store/apps/details?id=$pkg"
                val uri = "market://details?id=$pkg"
                web to uri
            }
            AppDistributionPlatform.IOS -> {
                val id = iosAppStoreId.trim()
                if (id.isNotBlank()) {
                    val web = "https://apps.apple.com/vn/app/id$id"
                    val uri = "itms-apps://itunes.apple.com/app/id$id"
                    web to uri
                } else {
                    "https://www.apple.com/vn/app-store/" to ""
                }
            }
            AppDistributionPlatform.MACOS, AppDistributionPlatform.LINUX -> {
                val feed = otherDesktopManifestUrl.trim()
                (feed.ifBlank { MICROSOFT_APPS_HOME }) to ""
            }
        }
    }

    fun openPlatformStorePage(preferNativeApp: Boolean = true): Boolean {
        val (webUrl, nativeUri) = getTargetUrlsForPlatform(activePlatform)
        if (preferNativeApp && nativeUri.isNotBlank()) {
            if (AppUpdatePlatform.openExternalUrl(nativeUri)) return true
        }
        return AppUpdatePlatform.openExternalUrl(webUrl)
    }

    /**
     * Trả về URL trang web tải đúng phiên bản (ưu tiên link manifest/download riêng nếu đã cấu hình,
     * mặc định dùng trang Store web của Microsoft / Google Play / Apple App Store).
     */
    fun getDownloadWebUrl(platform: AppDistributionPlatform = activePlatform): String {
        ensureLoaded()
        val customUrl = when (platform) {
            AppDistributionPlatform.WINDOWS -> windowsManifestUrl.trim()
            AppDistributionPlatform.ANDROID -> androidManifestUrl.trim()
            AppDistributionPlatform.IOS -> iosManifestUrl.trim()
            AppDistributionPlatform.MACOS, AppDistributionPlatform.LINUX -> otherDesktopManifestUrl.trim()
        }
        if (customUrl.startsWith("http://", ignoreCase = true) || customUrl.startsWith("https://", ignoreCase = true)) {
            return customUrl
        }
        return getTargetUrlsForPlatform(platform).first
    }

    private fun initialDefaultResult(): UpdateCheckResult {
        val plat = activePlatform
        val (web, uri) = getTargetUrlsForPlatform(plat)
        return UpdateCheckResult(
            status = UpdateCheckStatus.IDLE,
            platform = plat,
            currentVersion = currentVersion,
            storeWebUrl = web,
            nativeStoreUri = uri
        )
    }

    /**
     * Kết nối tới kênh cập nhật tương ứng với nền tảng đang chạy để kiểm tra phiên bản mới.
     */
    suspend fun checkForUpdates(): UpdateCheckResult {
        ensureLoaded()
        val plat = activePlatform
        val curVer = currentVersion
        val (defaultWeb, defaultNative) = getTargetUrlsForPlatform(plat)

        lastResult = lastResult.copy(
            status = UpdateCheckStatus.CHECKING,
            platform = plat,
            currentVersion = curVer,
            storeWebUrl = defaultWeb,
            nativeStoreUri = defaultNative,
            message = "Đang kết nối tới ${plat.storeName} để kiểm tra phiên bản cho ${plat.displayName}..."
        )

        val client = HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 12_000
                connectTimeoutMillis = 8_000
                socketTimeoutMillis = 12_000
            }
        }

        val finalResult = try {
            when (plat) {
                AppDistributionPlatform.WINDOWS -> checkWindowsUpdate(client, curVer, defaultWeb, defaultNative)
                AppDistributionPlatform.ANDROID -> checkAndroidUpdate(client, curVer, defaultWeb, defaultNative)
                AppDistributionPlatform.IOS -> checkIosUpdate(client, curVer, defaultWeb, defaultNative)
                AppDistributionPlatform.MACOS, AppDistributionPlatform.LINUX ->
                    checkManifestFeedUpdate(
                        client = client,
                        platform = plat,
                        curVer = curVer,
                        manifestUrl = otherDesktopManifestUrl,
                        fallbackWeb = defaultWeb,
                        fallbackNative = defaultNative
                    )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ex: Exception) {
            UpdateCheckResult(
                status = UpdateCheckStatus.ERROR,
                platform = plat,
                currentVersion = curVer,
                storeWebUrl = defaultWeb,
                nativeStoreUri = defaultNative,
                message = "Không thể kết nối máy chủ kiểm tra cập nhật: ${ex.message ?: "Lỗi mạng"}",
                checkedAtMillis = Clock.System.now().toEpochMilliseconds()
            )
        } finally {
            runCatching { client.close() }
        }

        lastResult = finalResult
        return finalResult
    }

    private suspend fun checkWindowsUpdate(
        client: HttpClient,
        curVer: String,
        defaultWeb: String,
        defaultNative: String
    ): UpdateCheckResult {
        val now = Clock.System.now().toEpochMilliseconds()
        // 1. Nếu có App Installer XML / JSON manifest riêng cho Windows thì ưu tiên kiểm tra trước
        if (windowsManifestUrl.isNotBlank()) {
            return checkManifestFeedUpdate(
                client = client,
                platform = AppDistributionPlatform.WINDOWS,
                curVer = curVer,
                manifestUrl = windowsManifestUrl,
                fallbackWeb = defaultWeb,
                fallbackNative = defaultNative
            )
        }

        val productId = windowsMsProductId.trim()
        // 2. Nếu đã gắn Microsoft Store Product ID -> gọi REST API chính thức của Microsoft
        if (productId.isNotBlank()) {
            // 2a. Store Edge Package Manifest API (trả về PackageVersion chuẩn nếu có trên Winget/Store)
            val edgeUrl = "https://storeedgefd.dsx.mp.microsoft.com/v9.0/packageManifests/$productId"
            val edgeResp = runCatching { client.get(edgeUrl) }.getOrNull()
            if (edgeResp != null && edgeResp.status.isSuccess()) {
                val body = edgeResp.bodyAsText()
                val root = runCatching { lenientJson.parseToJsonElement(body).jsonObject }.getOrNull()
                val versionsArr = root?.get("Data")?.jsonObject?.get("Versions")?.jsonArray
                val latestVer = versionsArr?.firstOrNull()?.jsonObject?.get("PackageVersion")?.jsonPrimitive?.contentOrNull
                val appTitle = versionsArr?.firstOrNull()?.jsonObject?.get("DefaultLocale")?.jsonObject
                    ?.get("PackageName")?.jsonPrimitive?.contentOrNull
                if (!latestVer.isNullOrBlank()) {
                    val cmp = compareVersions(latestVer, curVer)
                    return UpdateCheckResult(
                        status = if (cmp > 0) UpdateCheckStatus.UPDATE_AVAILABLE else UpdateCheckStatus.UP_TO_DATE,
                        platform = AppDistributionPlatform.WINDOWS,
                        currentVersion = curVer,
                        remoteVersion = latestVer,
                        checkedEndpoint = edgeUrl,
                        storeWebUrl = defaultWeb,
                        nativeStoreUri = defaultNative,
                        releaseNotes = appTitle?.let { "Ứng dụng trên Microsoft Store: $it" }.orEmpty(),
                        message = if (cmp > 0) {
                            "Có phiên bản mới $latestVer trên Microsoft Store (bản hiện tại: $curVer)."
                        } else {
                            "Bạn đang dùng phiên bản mới nhất trên Microsoft Store ($curVer)."
                        },
                        checkedAtMillis = now
                    )
                }
            }

            // 2b. Fallback: Microsoft Display Catalog API v7.0
            val market = windowsMsMarket.ifBlank { "VN" }
            val catalogUrl = "https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=$productId&market=$market&languages=vi-VN,en-US"
            val catResp = client.get(catalogUrl)
            if (catResp.status.isSuccess()) {
                val catBody = catResp.bodyAsText()
                val root = runCatching { lenientJson.parseToJsonElement(catBody).jsonObject }.getOrNull()
                val products = root?.get("Products")?.jsonArray
                val firstProduct = products?.firstOrNull()?.jsonObject
                if (firstProduct != null) {
                    val title = firstProduct["LocalizedProperties"]?.jsonArray?.firstOrNull()?.jsonObject
                        ?.get("ProductTitle")?.jsonPrimitive?.contentOrNull ?: "QuanLySanCafePOS"
                    val skuVersion = extractVersionFromDisplayCatalog(firstProduct)
                    if (!skuVersion.isNullOrBlank()) {
                        val cmp = compareVersions(skuVersion, curVer)
                        return UpdateCheckResult(
                            status = if (cmp > 0) UpdateCheckStatus.UPDATE_AVAILABLE else UpdateCheckStatus.UP_TO_DATE,
                            platform = AppDistributionPlatform.WINDOWS,
                            currentVersion = curVer,
                            remoteVersion = skuVersion,
                            checkedEndpoint = catalogUrl,
                            storeWebUrl = defaultWeb,
                            nativeStoreUri = defaultNative,
                            releaseNotes = "Đã tìm thấy \"$title\" trên Microsoft Store.",
                            message = if (cmp > 0) {
                                "Microsoft Store có phiên bản mới $skuVersion (hiện tại $curVer)."
                            } else {
                                "Ứng dụng \"$title\" trên Microsoft Store khớp bản hiện tại ($curVer)."
                            },
                            checkedAtMillis = now
                        )
                    }
                    return UpdateCheckResult(
                        status = UpdateCheckStatus.UP_TO_DATE,
                        platform = AppDistributionPlatform.WINDOWS,
                        currentVersion = curVer,
                        checkedEndpoint = catalogUrl,
                        storeWebUrl = defaultWeb,
                        nativeStoreUri = defaultNative,
                        releaseNotes = "Tìm thấy trang sản phẩm: $title (mã $productId).",
                        message = "Đã kết nối thành công trang Microsoft Store của \"$title\". Mở Microsoft Store để kiểm tra gói cập nhật mới nhất.",
                        checkedAtMillis = now
                    )
                }
                return UpdateCheckResult(
                    status = UpdateCheckStatus.NOT_PUBLISHED_YET,
                    platform = AppDistributionPlatform.WINDOWS,
                    currentVersion = curVer,
                    checkedEndpoint = catalogUrl,
                    storeWebUrl = defaultWeb,
                    nativeStoreUri = defaultNative,
                    message = "Không tìm thấy mã sản phẩm \"$productId\" trên Microsoft Store (có thể app chưa xuất bản công khai).",
                    checkedAtMillis = now
                )
            }
            return UpdateCheckResult(
                status = UpdateCheckStatus.ERROR,
                platform = AppDistributionPlatform.WINDOWS,
                currentVersion = curVer,
                checkedEndpoint = catalogUrl,
                storeWebUrl = defaultWeb,
                nativeStoreUri = defaultNative,
                message = "Microsoft Store phản hồi mã HTTP ${catResp.status.value}.",
                checkedAtMillis = now
            )
        }

        // 3. Chưa gắn Store ID (chưa up lên Microsoft Store): kiểm tra kết nối trực tiếp tới trang Microsoft Apps
        val pingResp = client.get(MICROSOFT_APPS_HOME)
        val connected = pingResp.status.isSuccess() || pingResp.status.value in 300..399
        return UpdateCheckResult(
            status = if (connected) UpdateCheckStatus.NOT_PUBLISHED_YET else UpdateCheckStatus.ERROR,
            platform = AppDistributionPlatform.WINDOWS,
            currentVersion = curVer,
            checkedEndpoint = MICROSOFT_APPS_HOME,
            storeWebUrl = defaultWeb,
            nativeStoreUri = defaultNative,
            message = if (connected) {
                "Kết nối thành công tới Microsoft (${pingResp.status.value}). Kênh Windows đã chuẩn bị sẵn, hãy nhập Microsoft Store Product ID (9N...) hoặc link AppInstaller sau khi phát hành app."
            } else {
                "Trang Microsoft Store phản hồi HTTP ${pingResp.status.value}."
            },
            checkedAtMillis = now
        )
    }

    private suspend fun checkAndroidUpdate(
        client: HttpClient,
        curVer: String,
        defaultWeb: String,
        defaultNative: String
    ): UpdateCheckResult {
        val now = Clock.System.now().toEpochMilliseconds()
        if (androidManifestUrl.isNotBlank()) {
            return checkManifestFeedUpdate(
                client = client,
                platform = AppDistributionPlatform.ANDROID,
                curVer = curVer,
                manifestUrl = androidManifestUrl,
                fallbackWeb = defaultWeb,
                fallbackNative = defaultNative
            )
        }

        val resp = client.get(defaultWeb)
        return when {
            resp.status == HttpStatusCode.NotFound -> UpdateCheckResult(
                status = UpdateCheckStatus.NOT_PUBLISHED_YET,
                platform = AppDistributionPlatform.ANDROID,
                currentVersion = curVer,
                checkedEndpoint = defaultWeb,
                storeWebUrl = defaultWeb,
                nativeStoreUri = defaultNative,
                message = "Đã kiểm tra Google Play cho gói \"$androidPackageId\": ứng dụng chưa được xuất bản lên Store. Bạn có thể gắn URL JSON phiên bản Android nếu phát hành APK trực tiếp.",
                checkedAtMillis = now
            )
            resp.status.isSuccess() -> UpdateCheckResult(
                status = UpdateCheckStatus.UP_TO_DATE,
                platform = AppDistributionPlatform.ANDROID,
                currentVersion = curVer,
                checkedEndpoint = defaultWeb,
                storeWebUrl = defaultWeb,
                nativeStoreUri = defaultNative,
                message = "Đã kết nối thành công tới trang Google Play của \"$androidPackageId\". Mở Google Play để xem/cập nhật bản Android mới nhất.",
                checkedAtMillis = now
            )
            else -> UpdateCheckResult(
                status = UpdateCheckStatus.ERROR,
                platform = AppDistributionPlatform.ANDROID,
                currentVersion = curVer,
                checkedEndpoint = defaultWeb,
                storeWebUrl = defaultWeb,
                nativeStoreUri = defaultNative,
                message = "Google Play phản hồi mã HTTP ${resp.status.value}.",
                checkedAtMillis = now
            )
        }
    }

    private suspend fun checkIosUpdate(
        client: HttpClient,
        curVer: String,
        defaultWeb: String,
        defaultNative: String
    ): UpdateCheckResult {
        val now = Clock.System.now().toEpochMilliseconds()
        if (iosManifestUrl.isNotBlank()) {
            return checkManifestFeedUpdate(
                client = client,
                platform = AppDistributionPlatform.IOS,
                curVer = curVer,
                manifestUrl = iosManifestUrl,
                fallbackWeb = defaultWeb,
                fallbackNative = defaultNative
            )
        }
        val lookupUrl = if (iosAppStoreId.isNotBlank()) {
            "https://itunes.apple.com/lookup?id=${iosAppStoreId.trim()}&country=vn"
        } else {
            "https://itunes.apple.com/lookup?bundleId=${iosBundleId.trim()}&country=vn"
        }
        val resp = client.get(lookupUrl)
        if (!resp.status.isSuccess()) {
            return UpdateCheckResult(
                status = UpdateCheckStatus.ERROR,
                platform = AppDistributionPlatform.IOS,
                currentVersion = curVer,
                checkedEndpoint = lookupUrl,
                storeWebUrl = defaultWeb,
                nativeStoreUri = defaultNative,
                message = "Apple App Store phản hồi mã HTTP ${resp.status.value}.",
                checkedAtMillis = now
            )
        }
        val root = runCatching { lenientJson.parseToJsonElement(resp.bodyAsText()).jsonObject }.getOrNull()
        val first = root?.get("results")?.jsonArray?.firstOrNull()?.jsonObject
        if (first == null) {
            return UpdateCheckResult(
                status = UpdateCheckStatus.NOT_PUBLISHED_YET,
                platform = AppDistributionPlatform.IOS,
                currentVersion = curVer,
                checkedEndpoint = lookupUrl,
                storeWebUrl = defaultWeb,
                nativeStoreUri = defaultNative,
                message = "Đã kết nối Apple App Store Lookup: chưa tìm thấy ứng dụng iOS được xuất bản.",
                checkedAtMillis = now
            )
        }
        val remoteVer = first["version"]?.jsonPrimitive?.contentOrNull
        val trackUrl = first["trackViewUrl"]?.jsonPrimitive?.contentOrNull ?: defaultWeb
        val notes = first["releaseNotes"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val cmp = if (!remoteVer.isNullOrBlank()) compareVersions(remoteVer, curVer) else 0
        return UpdateCheckResult(
            status = if (!remoteVer.isNullOrBlank() && cmp > 0) UpdateCheckStatus.UPDATE_AVAILABLE else UpdateCheckStatus.UP_TO_DATE,
            platform = AppDistributionPlatform.IOS,
            currentVersion = curVer,
            remoteVersion = remoteVer,
            checkedEndpoint = lookupUrl,
            storeWebUrl = trackUrl,
            nativeStoreUri = defaultNative,
            releaseNotes = notes,
            message = if (!remoteVer.isNullOrBlank() && cmp > 0) {
                "Có phiên bản iOS mới $remoteVer trên App Store (hiện tại $curVer)."
            } else {
                "Bạn đang dùng phiên bản iOS mới nhất ($curVer)."
            },
            checkedAtMillis = now
        )
    }

    private suspend fun checkManifestFeedUpdate(
        client: HttpClient,
        platform: AppDistributionPlatform,
        curVer: String,
        manifestUrl: String,
        fallbackWeb: String,
        fallbackNative: String
    ): UpdateCheckResult {
        val now = Clock.System.now().toEpochMilliseconds()
        val cleanUrl = manifestUrl.trim()
        if (cleanUrl.isBlank()) {
            return UpdateCheckResult(
                status = UpdateCheckStatus.NOT_PUBLISHED_YET,
                platform = platform,
                currentVersion = curVer,
                storeWebUrl = fallbackWeb,
                nativeStoreUri = fallbackNative,
                message = "Chưa cấu hình URL kiểm tra cập nhật cho phiên bản ${platform.displayName}.",
                checkedAtMillis = now
            )
        }

        val resp = client.get(cleanUrl)
        if (!resp.status.isSuccess()) {
            return UpdateCheckResult(
                status = UpdateCheckStatus.ERROR,
                platform = platform,
                currentVersion = curVer,
                checkedEndpoint = cleanUrl,
                storeWebUrl = fallbackWeb,
                nativeStoreUri = fallbackNative,
                message = "Không tải được tệp kiểm tra phiên bản (HTTP ${resp.status.value}).",
                checkedAtMillis = now
            )
        }
        val body = resp.bodyAsText().trim()

        // 1. Hỗ trợ định dạng Microsoft App Installer (.appinstaller XML) cho Windows
        if (body.startsWith("<") || cleanUrl.endsWith(".appinstaller", ignoreCase = true)) {
            val verMatch = Regex("""AppInstaller[^>]*\bVersion\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(body)
                ?: Regex("""Main(?:Package|Bundle)[^>]*\bVersion\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(body)
            val uriMatch = Regex("""\bUri\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(body)
            val remoteVer = verMatch?.groupValues?.getOrNull(1)?.trim()
            val targetUrl = uriMatch?.groupValues?.getOrNull(1)?.trim().orEmpty().ifBlank { cleanUrl }
            if (remoteVer.isNullOrBlank()) {
                return UpdateCheckResult(
                    status = UpdateCheckStatus.ERROR,
                    platform = platform,
                    currentVersion = curVer,
                    checkedEndpoint = cleanUrl,
                    storeWebUrl = fallbackWeb,
                    nativeStoreUri = fallbackNative,
                    message = "Đọc tệp AppInstaller thành công nhưng không thấy thuộc tính Version.",
                    checkedAtMillis = now
                )
            }
            val cmp = compareVersions(remoteVer, curVer)
            return UpdateCheckResult(
                status = if (cmp > 0) UpdateCheckStatus.UPDATE_AVAILABLE else UpdateCheckStatus.UP_TO_DATE,
                platform = platform,
                currentVersion = curVer,
                remoteVersion = remoteVer,
                checkedEndpoint = cleanUrl,
                storeWebUrl = targetUrl,
                nativeStoreUri = fallbackNative,
                message = if (cmp > 0) {
                    "Tìm thấy bản cập nhật Windows mới $remoteVer (hiện tại $curVer)."
                } else {
                    "Bản hiện tại ($curVer) đã là mới nhất theo AppInstaller."
                },
                checkedAtMillis = now
            )
        }

        // 2. Hỗ trợ JSON đơn lẻ hoặc JSON đa nền tảng {"windows": {...}, "android": {...}, "ios": {...}}
        val root = runCatching { lenientJson.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return UpdateCheckResult(
                status = UpdateCheckStatus.ERROR,
                platform = platform,
                currentVersion = curVer,
                checkedEndpoint = cleanUrl,
                storeWebUrl = fallbackWeb,
                nativeStoreUri = fallbackNative,
                message = "Phản hồi từ máy chủ không phải JSON/AppInstaller hợp lệ.",
                checkedAtMillis = now
            )

        val platformKeyCandidates = when (platform) {
            AppDistributionPlatform.WINDOWS -> listOf("windows", "win", "desktop")
            AppDistributionPlatform.MACOS -> listOf("macos", "mac", "desktop")
            AppDistributionPlatform.LINUX -> listOf("linux", "desktop")
            AppDistributionPlatform.ANDROID -> listOf("android")
            AppDistributionPlatform.IOS -> listOf("ios")
        }
        val scopedObj = platformKeyCandidates.firstNotNullOfOrNull { key ->
            root[key]?.let { it as? JsonObject }
        } ?: root

        val remoteVer = listOf("version", "latestVersion", "versionName", "packageVersion")
            .firstNotNullOfOrNull { k -> scopedObj[k]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() } }
        val dlUrl = listOf("downloadUrl", "storeUrl", "url")
            .firstNotNullOfOrNull { k -> scopedObj[k]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() } }
            ?: fallbackWeb
        val notes = listOf("releaseNotes", "notes", "changelog")
            .firstNotNullOfOrNull { k -> scopedObj[k]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() } }
            .orEmpty()

        if (remoteVer.isNullOrBlank()) {
            return UpdateCheckResult(
                status = UpdateCheckStatus.NOT_PUBLISHED_YET,
                platform = platform,
                currentVersion = curVer,
                checkedEndpoint = cleanUrl,
                storeWebUrl = dlUrl,
                nativeStoreUri = fallbackNative,
                message = "Tệp JSON chưa có thông tin phiên bản cho nền tảng ${platform.displayName}.",
                checkedAtMillis = now
            )
        }

        val cmp = compareVersions(remoteVer, curVer)
        return UpdateCheckResult(
            status = if (cmp > 0) UpdateCheckStatus.UPDATE_AVAILABLE else UpdateCheckStatus.UP_TO_DATE,
            platform = platform,
            currentVersion = curVer,
            remoteVersion = remoteVer,
            checkedEndpoint = cleanUrl,
            storeWebUrl = dlUrl,
            nativeStoreUri = fallbackNative,
            releaseNotes = notes,
            message = if (cmp > 0) {
                "Có phiên bản mới $remoteVer cho ${platform.displayName} (hiện tại $curVer)."
            } else {
                "Bạn đang dùng phiên bản mới nhất của ${platform.displayName} ($curVer)."
            },
            checkedAtMillis = now
        )
    }

    private fun extractVersionFromDisplayCatalog(product: JsonObject): String? {
        val skus = product["DisplaySkuAvailabilities"]?.jsonArray ?: return null
        for (entry in skus) {
            val skuObj = (entry as? JsonObject)?.get("Sku")?.jsonObject ?: continue
            val props = skuObj["Properties"]?.jsonObject ?: continue
            val packages = props["Packages"]?.jsonArray
            if (packages != null) {
                for (pkg in packages) {
                    val pkgObj = pkg as? JsonObject ?: continue
                    val fullName = pkgObj["PackageFullName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val parsedFromFull = Regex("""_(\d+\.\d+\.\d+(?:\.\d+)?)_""").find(fullName)?.groupValues?.getOrNull(1)
                    if (!parsedFromFull.isNullOrBlank()) return parsedFromFull
                }
            }
        }
        return null
    }

    fun compareVersions(remote: String, local: String): Int {
        fun parseParts(v: String): List<Long> {
            val cleaned = v.trim().removePrefix("v").removePrefix("V")
                .substringBefore('-').substringBefore('+')
            if (cleaned.isBlank()) return emptyList()
            return cleaned.split('.').map { it.trim().toLongOrNull() ?: 0L }
        }
        val a = parseParts(remote)
        val b = parseParts(local)
        val len = maxOf(a.size, b.size)
        for (i in 0 until len) {
            val va = a.getOrElse(i) { 0L }
            val vb = b.getOrElse(i) { 0L }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
