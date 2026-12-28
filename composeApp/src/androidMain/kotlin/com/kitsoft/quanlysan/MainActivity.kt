package com.kitsoft.quanlysan

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.theme.AppTheme
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.AppLifecycle
import com.kitsoft.quanlysan.utils.KitStorage
import com.kitsoft.quanlysan.utils.LogFilePlatform
import java.lang.ref.WeakReference

class MainActivity : ComponentActivity() {

    companion object {
        var currentActivity: WeakReference<MainActivity>? = null

        fun hasBluetoothPermission(): Boolean {
            val act = currentActivity?.get() ?: return true
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ContextCompat.checkSelfPermission(
                    act,
                    Manifest.permission.BLUETOOTH_CONNECT
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun requestBluetoothPermissions() {
            val act = currentActivity?.get() ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ActivityCompat.requestPermissions(
                    act,
                    arrayOf(Manifest.permission.BLUETOOTH_CONNECT),
                    101
                )
            }
        }

        fun openAppSettings() {
            val act = currentActivity?.get() ?: return
            try {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", act.packageName, null)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                act.startActivity(intent)
            } catch (_: Exception) {}
        }

        fun openBluetoothSettings() {
            val act = currentActivity?.get() ?: return
            try {
                val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                act.startActivity(intent)
            } catch (_: Exception) {}
        }

        fun launchImagePicker(onPicked: (String?) -> Unit): Boolean {
            val act = currentActivity?.get() ?: return false
            val launcher = act.imagePickerLauncher ?: return false
            act.runOnUiThread {
                act.pendingImagePickerCallback = onPicked
                try {
                    launcher.launch(
                        androidx.activity.result.PickVisualMediaRequest(
                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                } catch (_: Exception) {
                    act.pendingImagePickerCallback = null
                    onPicked(null)
                }
            }
            return true
        }

        fun ensureRecordAudioPermission(onResult: (Boolean) -> Unit) {
            val act = currentActivity?.get()
            if (act == null) {
                onResult(false)
                return
            }
            if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                onResult(true)
                return
            }
            val launcher = act.audioPermissionLauncher
            if (launcher == null) {
                ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 102)
                onResult(false)
                return
            }
            act.runOnUiThread {
                act.pendingAudioPermissionCallback = onResult
                try {
                    launcher.launch(Manifest.permission.RECORD_AUDIO)
                } catch (_: Exception) {
                    act.pendingAudioPermissionCallback = null
                    onResult(false)
                }
            }
        }
    }

    private var pendingImagePickerCallback: ((String?) -> Unit)? = null
    private var imagePickerLauncher: androidx.activity.result.ActivityResultLauncher<androidx.activity.result.PickVisualMediaRequest>? = null
    private var pendingAudioPermissionCallback: ((Boolean) -> Unit)? = null
    private var audioPermissionLauncher: androidx.activity.result.ActivityResultLauncher<String>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!isTaskRoot &&
            intent?.hasCategory(Intent.CATEGORY_LAUNCHER) == true &&
            intent?.action == Intent.ACTION_MAIN
        ) {
            finish()
            return
        }
        currentActivity = WeakReference(this)
        KitStorage.init(applicationContext)
        imagePickerLauncher = registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            val cb = pendingImagePickerCallback
            pendingImagePickerCallback = null
            cb?.invoke(uri?.toString())
        }
        audioPermissionLauncher = registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
        ) { granted ->
            val cb = pendingAudioPermissionCallback
            pendingAudioPermissionCallback = null
            cb?.invoke(granted)
        }

        // Gắn bộ ghi nhận crash toàn cục ra tệp .log & SQLite trước khi chuyển tiếp cho hệ thống Android
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                AppDiagnosticLogger.fatal(
                    source = "ANDROID_CRASH",
                    msg = "Crash trên luồng '${thread.name}': ${AppDiagnosticLogger.rootCauseMessage(throwable)}",
                    tr = throwable,
                    showRecoverableBanner = false
                )
            }
            previousHandler?.uncaughtException(thread, throwable)
        }

        LocalSqliteService.registerDiagnosticSinkOnce()
        AppConfig.loadFromStorage()
        ShopPreferences.loadFromStorage()
        ThemePreferences.loadFromStorage()
        AppDiagnosticLogger.startup(
            step = "Khởi động Android MainActivity",
            detail = "Model=${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT}) | ServerType=${AppConfig.serverType.name} | UsePrinter=${ShopPreferences.usePrinter} | LogsDir=${LogFilePlatform.getLogsDirPath()}"
        )
        LocalSqliteService.warmUpOnStartupAsync()

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )

        // Chỉ yêu cầu quyền Bluetooth khi quán bật tùy chọn sử dụng máy in hóa đơn
        if (ShopPreferences.usePrinter) {
            checkAndRequestBluetoothPermissions()
        }

        setContent {
            var showExitConfirmDialog by remember { mutableStateOf(false) }

            BackHandler(enabled = true) {
                showExitConfirmDialog = true
            }

            App()

            if (showExitConfirmDialog) {
                AppTheme {
                    AlertDialog(
                        onDismissRequest = { showExitConfirmDialog = false },
                        icon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                contentDescription = null,
                                tint = PosColors.Rose,
                                modifier = Modifier.size(28.dp)
                            )
                        },
                        title = {
                            Text(
                                text = "Thoát phần mềm?",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp
                            )
                        },
                        text = {
                            Text(
                                text = "Bạn có chắc chắn muốn thoát phần mềm không?",
                                fontSize = 13.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showExitConfirmDialog = false
                                    finish()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PosColors.Rose,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(9.dp)
                            ) {
                                Text("Thoát phần mềm", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        },
                        dismissButton = {
                            OutlinedButton(
                                onClick = { showExitConfirmDialog = false },
                                shape = RoundedCornerShape(9.dp)
                            ) {
                                Text("Ở lại", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        currentActivity = WeakReference(this)
    }

    override fun onStart() {
        super.onStart()
        AppLifecycle.onForeground()
    }

    override fun onResume() {
        super.onResume()
        currentActivity = WeakReference(this)
        AppLifecycle.onForeground()
    }

    override fun onStop() {
        super.onStop()
        AppLifecycle.onBackground()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (currentActivity?.get() == this) {
            currentActivity = null
        }
    }

    private fun checkAndRequestBluetoothPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 101)
            }
        }
    }
}
