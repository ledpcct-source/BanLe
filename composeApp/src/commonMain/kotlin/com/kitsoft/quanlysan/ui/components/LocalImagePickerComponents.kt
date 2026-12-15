package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.data.local.LocalImagePlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hiển thị ảnh thu gọn của món/vật liệu từ đường dẫn local; tự động fallback về emoji khi chưa có ảnh hoặc tải lỗi.
 */
@Composable
fun PosEntityThumbnail(
    imagePath: String,
    fallbackEmoji: String,
    size: Dp = 44.dp,
    cornerRadius: Dp = 10.dp,
    fallbackFontSize: TextUnit = 18.sp,
    fallbackContainerColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
    modifier: Modifier = Modifier
) {
    val cleanPath = imagePath.trim()
    val bitmap by produceState<ImageBitmap?>(initialValue = null, cleanPath) {
        value = if (cleanPath.isBlank()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                LocalImagePlatform.loadImageBitmap(cleanPath)
            }
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(if (bitmap != null) Color.White else fallbackContainerColor)
            .border(1.dp, borderColor, shape),
        contentAlignment = Alignment.Center
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = fallbackEmoji.ifBlank { "🍽️" },
                fontSize = fallbackFontSize
            )
        }
    }
}

/**
 * Khối chọn & dán đường dẫn ảnh dành riêng cho chế độ dữ liệu Local (SQLITE_LOCAL).
 * Tự động tạo thư mục ảnh của phần mềm và sao chép ảnh được chọn vào thư mục đó.
 */
@Composable
fun LocalImageSelectorSection(
    imagePath: String,
    fallbackEmoji: String,
    prefix: String,
    entityIdHint: Long,
    onImagePathChanged: (String) -> Unit,
    accentColor: Color = Color(0xFF059669),
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val imagesFolder = remember { LocalImagePlatform.getImagesDirectoryPath() }
    var statusMessage by remember(entityIdHint) { mutableStateOf<String?>(null) }
    var statusIsError by remember(entityIdHint) { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PosEntityThumbnail(
                    imagePath = imagePath,
                    fallbackEmoji = fallbackEmoji,
                    size = 56.dp,
                    cornerRadius = 10.dp,
                    fallbackFontSize = 24.sp
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Hình ảnh sản phẩm (Local)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Thư mục lưu ảnh: $imagesFolder",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                LocalImagePlatform.pickImageFileDialog("Chọn hình ảnh") { picked ->
                                    if (picked.isNullOrBlank()) return@pickImageFileDialog
                                    scope.launch {
                                        val res = withContext(Dispatchers.Default) {
                                            LocalImagePlatform.importAndSaveImage(picked, prefix, entityIdHint)
                                        }
                                        res.onSuccess { savedPath ->
                                            onImagePathChanged(savedPath)
                                            statusIsError = false
                                            statusMessage = "✅ Đã lưu ảnh vào thư mục phần mềm."
                                        }.onFailure { err ->
                                            statusIsError = true
                                            statusMessage = "⚠️ ${err.message ?: "Không đọc được ảnh đã chọn"}"
                                        }
                                    }
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(
                                text = "📂 Chọn ảnh...",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = accentColor,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        if (imagePath.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    onImagePathChanged("")
                                    statusMessage = null
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Xóa ảnh",
                                    tint = Color(0xFFDC2626),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Xóa ảnh",
                                    fontSize = 11.5.sp,
                                    color = Color(0xFFDC2626),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = imagePath,
                onValueChange = {
                    onImagePathChanged(it)
                    statusMessage = null
                },
                label = { Text("Đường dẫn ảnh", fontSize = 12.sp) },
                placeholder = { Text("Dán đường dẫn ảnh trên máy hoặc bấm Chọn ảnh...", fontSize = 11.5.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accentColor,
                    focusedLabelColor = accentColor
                )
            )

            Text(
                text = statusMessage
                    ?: "💡 Khi chọn hoặc bấm Lưu, ảnh tự động được chép vào thư mục ảnh của phần mềm để hiển thị ổn định.",
                fontSize = 11.sp,
                color = if (statusIsError) Color(0xFFB45309) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
