import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import java.util.Properties

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

// =========================================================================
// QUẢN LÝ & TỰ ĐỘNG TĂNG VERSION MỖI LẦN BUILD ĐÓNG GÓI APK
// =========================================================================
val versionPropsFile = rootProject.file("version.properties")
val versionProps = Properties().apply {
    if (versionPropsFile.exists()) {
        versionPropsFile.inputStream().use { load(it) }
    }
}

var verMajor = versionProps.getProperty("VERSION_MAJOR", "1").trim().toIntOrNull() ?: 1
var verMinor = versionProps.getProperty("VERSION_MINOR", "0").trim().toIntOrNull() ?: 0
var verPatch = versionProps.getProperty("VERSION_PATCH", "0").trim().toIntOrNull() ?: 0
var verCode = versionProps.getProperty("VERSION_CODE", "1").trim().toIntOrNull() ?: 1

val requestedTasksLower = gradle.startParameter.taskNames.map { it.lowercase() }
val isApkPackagingTask = requestedTasksLower.any { t ->
    t.contains("assembledebug") ||
        t.contains("assemblerelease") ||
        t == "assemble" ||
        t.endsWith(":assemble")
}

if (isApkPackagingTask && !project.hasProperty("skipVersionBump")) {
    val oldVer = "$verMajor.$verMinor.$verPatch"
    val oldCode = verCode
    verPatch += 1
    verCode += 1
    val newVer = "$verMajor.$verMinor.$verPatch"
    versionPropsFile.writeText(
        buildString {
            appendLine("# Tu dong tang VERSION_PATCH va VERSION_CODE moi lan build APK")
            appendLine("VERSION_MAJOR=$verMajor")
            appendLine("VERSION_MINOR=$verMinor")
            appendLine("VERSION_PATCH=$verPatch")
            appendLine("VERSION_CODE=$verCode")
        }
    )
    println("🚀 [AutoVersion] Đã tăng phiên bản build APK: v$oldVer (code $oldCode) -> v$newVer (code $verCode)")
}

val appVersionName = "$verMajor.$verMinor.$verPatch"
val appVersionCode = verCode

val prodBuildProp = providers.gradleProperty("productionBuild")
    .map { it.trim().lowercase() }
    .orNull
val hasProdBuildOverride = prodBuildProp == "true" || prodBuildProp == "false"
val prodBuildOverrideValue = prodBuildProp == "true"

val generatedVersionDir = layout.buildDirectory.dir("generated/version/commonMain/kotlin")
val generateAppBuildVersion by tasks.registering {
    val outDir = generatedVersionDir
    val vName = appVersionName
    val vCode = appVersionCode
    val hasOverride = hasProdBuildOverride
    val overrideVal = prodBuildOverrideValue
    inputs.property("versionName", vName)
    inputs.property("versionCode", vCode)
    inputs.property("hasProdOverride", hasOverride)
    inputs.property("prodOverrideVal", overrideVal)
    outputs.dir(outDir)
    doLast {
        val pkgDir = outDir.get().asFile.resolve("com/kitsoft/quanlysan")
        pkgDir.mkdirs()
        pkgDir.resolve("AppBuildVersion.kt").writeText(
            """
            package com.kitsoft.quanlysan

            object AppBuildVersion {
                const val VERSION_NAME: String = "$vName"
                const val VERSION_CODE: Long = ${vCode}L
                const val HAS_PRODUCTION_OVERRIDE: Boolean = $hasOverride
                const val PRODUCTION_OVERRIDE_VALUE: Boolean = $overrideVal
            }
            """.trimIndent() + "\n"
        )
    }
}

tasks.withType<KotlinCompilationTask<*>>().configureEach {
    dependsOn(generateAppBuildVersion)
}

kotlin {
    androidTarget {
        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    jvm("desktop") {
        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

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
            binaryOption("bundleId", "com.pic2ai.shop.banle")
            if (buildType == org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType.RELEASE) {
                freeCompilerArgs += listOf(
                    "-Xadd-light-debug=disable",
                    "-Xbackend-threads=0"
                )
            }
        }
    }
    
    sourceSets {
        val desktopMain by getting

        androidMain.dependencies {
            implementation(compose.preview)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.appcompat)
            implementation(libs.androidx.core.ktx)
            implementation(libs.ktor.client.okhttp)
            // Quét mã QR kết nối Máy quầy (Google Code Scanner - không cần xin quyền Camera)
            implementation(libs.gms.code.scanner)
        }
        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.ktor.client.okhttp)
            // Máy chủ nội bộ nhúng (REST + SSE) cho chế độ Máy quầy
            implementation(libs.ktor.server.core)
            implementation(libs.ktor.server.cio)
            // Sinh mã QR để điện thoại quét kết nối
            implementation(libs.zxing.core)
            // Giao tiếp trực tiếp Bluetooth RFCOMM (Winsock AF_BTH & BluetoothApis) cho máy in nhiệt POS 58/80 trên Windows
            implementation(libs.jna)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonMain {
            kotlin.srcDir(generatedVersionDir)
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(libs.compose.material.icons.core)
                implementation(compose.ui)
                implementation(compose.components.resources)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.datetime)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.kotlinx.json)
                implementation(libs.androidx.sqlite)
                implementation(libs.androidx.sqlite.bundled)
            }
        }
    }
}

android {
    namespace = "com.kitsoft.quanlysan"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.kitsoft.quanlysan"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = appVersionCode
        versionName = appVersionName
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    signingConfigs {
        create("kitsoftFixed") {
            val ksPropsFile = rootProject.file("keystore/keystore.properties")
            val ksProps = Properties()
            if (ksPropsFile.exists()) {
                ksPropsFile.inputStream().use { ksProps.load(it) }
            }
            val ksFileName = ksProps.getProperty("storeFile")?.trim()?.takeIf { it.isNotEmpty() }
                ?: "kitsoft-pos-release.jks"
            val ksFile = rootProject.file("keystore/$ksFileName")
            val ksPass = System.getenv("KITSOFT_KS_PASS")
                ?: ksProps.getProperty("storePassword")?.trim()
            val kAlias = System.getenv("KITSOFT_KEY_ALIAS")
                ?: ksProps.getProperty("keyAlias")?.trim()
            val kPass = System.getenv("KITSOFT_KEY_PASS")
                ?: ksProps.getProperty("keyPassword")?.trim()
            if (ksFile.exists() && !ksPass.isNullOrBlank() && !kAlias.isNullOrBlank() && !kPass.isNullOrBlank()) {
                storeFile = ksFile
                storePassword = ksPass
                keyAlias = kAlias
                keyPassword = kPass
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    buildTypes {
        getByName("debug") {
            val fixedCfg = signingConfigs.findByName("kitsoftFixed")
            if (fixedCfg?.storeFile?.exists() == true) {
                signingConfig = fixedCfg
            }
        }
        getByName("release") {
            val fixedCfg = signingConfigs.findByName("kitsoftFixed")
            signingConfig = if (fixedCfg?.storeFile?.exists() == true) {
                fixedCfg
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

compose.desktop {
    application {
        mainClass = "com.kitsoft.quanlysan.MainKt"

        buildTypes.release.proguard {
            isEnabled.set(true)
            obfuscate.set(true)
            optimize.set(true)
            configurationFiles.from(project.file("proguard-rules.pro"))
        }

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "QuanLySanCafePOS"
            packageVersion = appVersionName
            description = "Ban Le - Phan mem Quan Ly Ban Hang POS"
            vendor = "PIC2AI"
            includeAllModules = true

            windows {
                console = false
                perUserInstall = true
                dirChooser = true
                shortcut = true
                menuGroup = "PIC2AI"
                upgradeUuid = "9B7E4D2C-51A8-4F36-9E12-78C4A0B3D6E9"
                iconFile.set(project.file("src/desktopMain/resources/icon.ico"))
            }
        }
    }
}
