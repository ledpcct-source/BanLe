// =============================================================================
// BỘ MẪU CẤU HÌNH GRADLE & XCODE TỐI ƯU TỐC ĐỘ BUILD iOS (iPhone & iPad)
// =============================================================================

// -----------------------------------------------------------------------------
// 1. TRONG FILE: settings.gradle.kts
// Bỏ qua các module phụ chỉ dành cho Desktop/Admin khi build iOS trên CI
// -----------------------------------------------------------------------------
include(":composeApp")

val iosDeviceOnly = providers.gradleProperty("iosDeviceOnly")
    .map { it.toBoolean() }
    .getOrElse(false)

if (!iosDeviceOnly && file("licenseAdminTool").exists()) {
    include(":licenseAdminTool")
}


// -----------------------------------------------------------------------------
// 2. TRONG FILE: gradle/libs.versions.toml
// TUYỆT ĐỐI KHÔNG dùng compose.materialIconsExtended (~18MB Kotlin IR làm chậm
// bước compileKotlinIosArm64 & linkReleaseFrameworkIosArm64 gấp 2-3 lần).
// Chỉ dùng material-icons-core (~346KB) + trích xuất đúng các icon app sử dụng.
// -----------------------------------------------------------------------------
/*
[libraries]
compose-material-icons-core = { module = "org.jetbrains.compose.material:material-icons-core", version.ref = "compose-multiplatform" }
*/


// -----------------------------------------------------------------------------
// 3. TRONG FILE: composeApp/build.gradle.kts (khối kotlin { ... })
// Khi truyền -PiosDeviceOnly=true, Gradle chỉ đăng ký duy nhất target iosArm64()
// (thiết bị iPhone & iPad thật), loại bỏ hoàn toàn iosSimulatorArm64 & iosX64.
// -----------------------------------------------------------------------------
kotlin {
    // ... androidTarget / jvm("desktop") ...

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        compilations.configureEach {
            compileTaskProvider.configure {
                compilerOptions {
                    freeCompilerArgs.addAll(
                        "-opt-in=kotlinx.cinterop.ExperimentalForeignApi",
                        "-opt-in=kotlinx.cinterop.BetaInteropApi"
                    )
                }
            }
        }
        binaries.configureEach {
            freeCompilerArgs += listOf(
                "-opt-in=kotlinx.cinterop.ExperimentalForeignApi",
                "-opt-in=kotlinx.cinterop.BetaInteropApi"
            )
        }
    }

    val iosDeviceOnly = providers.gradleProperty("iosDeviceOnly")
        .map { it.toBoolean() }
        .getOrElse(false)
    val includeIntelIosSimulator = providers.gradleProperty("includeIntelIosSimulator")
        .map { it.toBoolean() }
        .getOrElse(false)

    val iosTargets = buildList {
        add(iosArm64())
        if (!iosDeviceOnly) {
            add(iosSimulatorArm64())
            if (includeIntelIosSimulator) {
                add(iosX64())
            }
        }
    }

    iosTargets.forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
            // Đổi bundleId khớp với BUNDLE_ID của app mới
            binaryOption("bundleId", "com.yourcompany.yourapp")
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            // Dùng material-icons-core thay vì compose.materialIconsExtended
            implementation(libs.compose.material.icons.core)
        }
    }
}


// -----------------------------------------------------------------------------
// 4. TRONG FILE: iosApp/iosApp.xcodeproj/project.pbxproj
// A) Shell Script Phase "Compile Kotlin Framework":
//    Hỗ trợ OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES (để CI dùng prebuilt cache)
//    và tự thêm -PiosDeviceOnly=true khi build cho iphoneos.
// -----------------------------------------------------------------------------
/*
if [ "YES" = "$OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED" ]; then
  echo "Skipping Gradle build task invocation due to OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES"
  exit 0
fi
cd "$SRCROOT/.."
GRADLE_IOS_ARGS=""
if [ "iphoneos" = "$PLATFORM_NAME" ]; then
  GRADLE_IOS_ARGS="-PiosDeviceOnly=true"
fi
./gradlew :composeApp:embedAndSignAppleFrameworkForXcode $GRADLE_IOS_ARGS
*/

// B) Các khóa bắt buộc trong XCBuildConfiguration (cấu hình Release):
/*
CODE_SIGN_IDENTITY = "Apple Distribution";
CODE_SIGN_STYLE = Manual;
SDKROOT = iphoneos;
SUPPORTED_PLATFORMS = iphoneos;
TARGETED_DEVICE_FAMILY = "1,2";
SUPPORTS_MACCATALYST = NO;
SUPPORTS_MAC_DESIGNED_FOR_IPHONE_IPAD = NO;
SUPPORTS_XR_DESIGNED_FOR_IPHONE_IPAD = NO;
FRAMEWORK_SEARCH_PATHS = (
    "$(inherited)",
    "$(SRCROOT)/../composeApp/build/xcode-frameworks/$(CONFIGURATION)/$(SDK_NAME)",
);
*/
