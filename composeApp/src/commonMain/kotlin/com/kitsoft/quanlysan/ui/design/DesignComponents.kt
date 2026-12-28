package com.kitsoft.quanlysan.ui.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.theme.AppTheme
import com.kitsoft.quanlysan.theme.PosColors
import kotlin.math.abs

// =============================================================================
// AVATAR PHẲNG MÀU PASTEL NHẸ NHÀNG (SOFT FLAT AVATAR PALETTE)
// =============================================================================

private val flatAvatarPalettes = listOf(
    listOf(Color(0xFFEAF2FA), Color(0xFF3E6B9C)), // Slate Blue
    listOf(Color(0xFFE8F5F9), Color(0xFF31789C)), // Soft Sky
    listOf(Color(0xFFF1EFFA), Color(0xFF6558A6)), // Soft Lavender
    listOf(Color(0xFFFAEEF2), Color(0xFFB35472)), // Soft Rose
    listOf(Color(0xFFEAF6F1), Color(0xFF2B7D62)), // Soft Mint
    listOf(Color(0xFFFCF4E8), Color(0xFFB3792B)), // Soft Honey
    listOf(Color(0xFFE9F6F5), Color(0xFF2D7D7A)), // Soft Teal
    listOf(Color(0xFFEEEFFA), Color(0xFF4F579E))  // Soft Indigo
)

private val accentMap = mapOf(
    'à' to 'a', 'á' to 'a', 'ả' to 'a', 'ã' to 'a', 'ạ' to 'a', 'ă' to 'a', 'â' to 'a',
    'đ' to 'd', 'è' to 'e', 'é' to 'e', 'ẻ' to 'e', 'ẽ' to 'e', 'ẹ' to 'e', 'ê' to 'e',
    'ì' to 'i', 'í' to 'i', 'ỉ' to 'i', 'ĩ' to 'i', 'ị' to 'i',
    'ò' to 'o', 'ó' to 'o', 'ỏ' to 'o', 'õ' to 'o', 'ọ' to 'o', 'ô' to 'o', 'ơ' to 'o',
    'ù' to 'u', 'ú' to 'u', 'ủ' to 'u', 'ũ' to 'u', 'ụ' to 'u', 'ư' to 'u',
    'ỳ' to 'y', 'ý' to 'y', 'ỷ' to 'y', 'ỹ' to 'y', 'ỵ' to 'y',
    'Đ' to 'D'
)

/** Lấy ký hiệu ngắn cho avatar: số bàn ("Bàn 05" -> "05"), hoặc chữ cái đầu của từ quan trọng */
fun avatarInitials(name: String): String {
    val clean = name.trim()
    if (clean.isEmpty()) return "?"
    val digits = Regex("\\d+").findAll(clean).lastOrNull()?.value
    if (digits != null) return digits.takeLast(3)
    val words = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val chars = if (words.size >= 2) "${words[0].first()}${words[1].first()}" else words[0].take(2)
    return chars.map { accentMap[it.lowercaseChar()]?.let { c -> if (it.isUpperCase()) c.uppercaseChar() else c } ?: it }
        .joinToString("").uppercase()
}

fun avatarGradientFor(seed: Long, name: String): List<Color> {
    val idx = abs(seed.hashCode() + name.hashCode()) % flatAvatarPalettes.size
    return flatAvatarPalettes[idx]
}

/**
 * Avatar phẳng nền pastel dịu mắt cho Bàn (số bàn), Món (emoji), Nhân viên & Vật liệu (chữ cái đầu)
 */
@Composable
fun EntityAvatar(
    name: String,
    seed: Long = 0L,
    size: Dp = 46.dp,
    emoji: String? = null,
    gradient: List<Color>? = null,
    badgeText: String? = null,
    shapeRadius: Dp? = null
) {
    val baseSurface = MaterialTheme.colorScheme.surface
    val (bgColor, fgColor) = remember(seed, name, gradient, baseSurface) {
        if (gradient != null && gradient.isNotEmpty()) {
            val accent = gradient.first()
            accent.copy(alpha = 0.13f).compositeOver(baseSurface) to accent
        } else {
            val pair = avatarGradientFor(seed, name)
            pair[0] to pair[1]
        }
    }
    val shape = if (shapeRadius != null) RoundedCornerShape(shapeRadius) else CircleShape
    Box(modifier = Modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(bgColor)
                .border(0.8.dp, fgColor.copy(alpha = 0.22f), shape),
            contentAlignment = Alignment.Center
        ) {
            if (emoji != null) {
                Text(emoji, fontSize = (size.value * 0.46f).sp)
            } else {
                val txt = avatarInitials(name)
                Text(
                    text = txt,
                    color = fgColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * if (txt.length >= 3) 0.32f else 0.40f).sp,
                    textAlign = TextAlign.Center
                )
            }
        }
        if (!badgeText.isNullOrBlank()) {
            Surface(
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, PosColors.Border)
            ) {
                Text(
                    text = badgeText,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = PosColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
    }
}

// =============================================================================
// FLAT HEADER NHẸ NHÀNG (NỀN SURFACE SẠCH + ĐƯỜNG KẺ MẢNH 1DP PHÍA DƯỚI)
// =============================================================================

/**
 * Quy tắc rút gọn tiêu đề in đậm trên AppHeader: tối đa [maxWords] từ;
 * nếu vượt quá sẽ giữ đúng [maxWords] từ đầu tiên và cộng thêm "...".
 */
fun truncateHeaderTitleByWords(rawTitle: String, maxWords: Int = 5): String {
    val cleaned = rawTitle.trim()
    if (cleaned.isEmpty()) return cleaned
    val tokens = cleaned.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val kept = mutableListOf<String>()
    var wordCount = 0
    var truncated = false
    for (tok in tokens) {
        val isWord = tok.any { it.isLetterOrDigit() }
        if (isWord) {
            if (wordCount >= maxWords) {
                truncated = true
                break
            }
            wordCount++
        } else if (wordCount >= maxWords) {
            truncated = true
            break
        }
        kept.add(tok)
    }
    if (!truncated) return cleaned
    while (kept.isNotEmpty() && kept.last().none { it.isLetterOrDigit() }) {
        kept.removeAt(kept.lastIndex)
    }
    return kept.joinToString(" ").trimEnd(',', ';', ':', '-', '–', '•', '/', '&') + "..."
}

@Composable
fun AppHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    leadingEmoji: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val windowInfo = LocalWindowSizeInfo.current
    val isUltraCompact = windowInfo.isFoldableCover
    val displayTitle = remember(title) { truncateHeaderTitleByWords(title, maxWords = 5) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shadowElevation = 2.dp,
        tonalElevation = 0.dp,
        color = PosColors.HeaderBg
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = if (isUltraCompact) 10.dp else 14.dp, vertical = if (isUltraCompact) 7.dp else 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    onBack != null -> {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(if (isUltraCompact) 32.dp else 34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Quay lại",
                                tint = Color.White,
                                modifier = Modifier.size(if (isUltraCompact) 17.dp else 18.dp)
                            )
                        }
                        Spacer(Modifier.width(if (isUltraCompact) 7.dp else 10.dp))
                    }
                    navigationIcon != null -> {
                        navigationIcon()
                        Spacer(Modifier.width(10.dp))
                    }
                    leadingEmoji != null -> {
                        Box(
                            modifier = Modifier
                                .size(if (isUltraCompact) 30.dp else 34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(PosColors.Crimson),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "BL",
                                color = Color.White,
                                fontSize = if (isUltraCompact) 11.sp else 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Spacer(Modifier.width(if (isUltraCompact) 8.dp else 10.dp))
                    }
                    else -> Spacer(Modifier.width(2.dp))
                }
                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                    Text(
                        text = displayTitle,
                        color = Color.White,
                        fontSize = if (isUltraCompact) 14.5.sp else 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = if (isUltraCompact) 10.5.sp else 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Row(verticalAlignment = Alignment.CenterVertically, content = actions)
                }
            }
            HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.08f))
        }
    }
}

/** Nút icon phẳng bán trong suốt dùng trên thanh AppHeader Navy VinschoolOne */
@Composable
fun HeaderIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .padding(start = 3.dp)
            .size(34.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

// =============================================================================
// TÊN ĐỐI TƯỢNG (QUY TẮC 1)
// =============================================================================

@Composable
fun EntityNameText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    maxLines: Int = 1,
    compact: Boolean = false,
    style: TextStyle? = null
) {
    Text(
        text = text,
        style = style ?: if (compact) PosText.entityNameCompact else PosText.entityName,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

@Composable
fun EntityNameBanner(
    entityName: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    emoji: String? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.20f))
    ) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (emoji != null) {
                EntityAvatar(name = entityName, emoji = emoji, size = 42.dp, shapeRadius = 11.dp)
                Spacer(Modifier.width(10.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entityName,
                    style = PosText.entityHeader,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = PosText.entitySub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (trailing != null) Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
        }
    }
}

// =============================================================================
// THẺ PHẲNG (FLAT CARD - 0DP SHADOW, VIỀN MẢNH 1DP TINH TẾ), CHIP & KPI
// =============================================================================

@Composable
fun PosCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    borderWidth: Dp = 1.dp,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    elevation: Dp = 2.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val baseSurface = MaterialTheme.colorScheme.surface
    val resolvedContainerColor = if (containerColor.alpha < 1f) {
        containerColor.compositeOver(baseSurface)
    } else {
        containerColor
    }
    val effectiveBorderColor = if (borderColor.alpha <= 0.01f) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    } else {
        borderColor
    }
    val resolvedBorder = when {
        borderWidth <= 0.dp -> BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        borderWidth <= 1.dp -> BorderStroke(0.8.dp, effectiveBorderColor.copy(alpha = 0.80f))
        else -> BorderStroke(borderWidth, effectiveBorderColor)
    }
    val cardElevation = CardDefaults.cardElevation(
        defaultElevation = elevation.coerceAtLeast(0.dp),
        pressedElevation = (elevation * 0.5f).coerceAtLeast(0.dp),
        hoveredElevation = if (elevation > 0.dp) elevation + 1.dp else 0.dp,
        focusedElevation = elevation.coerceAtLeast(0.dp),
        disabledElevation = 0.dp
    )
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = resolvedContainerColor),
            border = resolvedBorder,
            elevation = cardElevation,
            content = content
        )
    } else {
        Card(
            modifier = modifier,
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = resolvedContainerColor),
            border = resolvedBorder,
            elevation = cardElevation,
            content = content
        )
    }
}

@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    icon: String? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    PosCard(
        modifier = modifier.fillMaxWidth(),
        borderColor = MaterialTheme.colorScheme.outlineVariant,
        borderWidth = 1.dp,
        elevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(icon, fontSize = 15.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Text(title, style = PosText.sectionTitle, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!trailing.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    ) {
                        Text(
                            text = trailing,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (trailingContent != null) Row(verticalAlignment = Alignment.CenterVertically, content = trailingContent)
            }
            content()
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    fontSize: Float = 11f
) {
    val pillShape = RoundedCornerShape(7.dp)
    Box(
        modifier = modifier
            .clip(pillShape)
            .background(color.copy(alpha = if (filled) 0.16f else 0.10f))
            .border(0.8.dp, color.copy(alpha = if (filled) 0.36f else 0.20f), pillShape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            fontSize = fontSize.sp,
            fontWeight = if (filled) FontWeight.Bold else FontWeight.SemiBold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FilterPill(
    label: String,
    selected: Boolean,
    color: Color = PosColors.Primary,
    onClick: () -> Unit
) {
    val pillShape = RoundedCornerShape(11.dp)
    Surface(
        modifier = Modifier.clip(pillShape).clickable { onClick() },
        shape = pillShape,
        color = if (selected) color else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (selected) color else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.White else PosColors.TextSecondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
fun KpiMetricCard(
    title: String,
    value: String,
    accentColor: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null
) {
    val windowInfo = LocalWindowSizeInfo.current
    val hPad = if (windowInfo.isFoldableCover) 8.dp else if (windowInfo.isPhone) 10.dp else 11.dp
    val vPad = if (windowInfo.isFoldableCover) 6.dp else 8.dp
    PosCard(
        modifier = modifier,
        onClick = onClick,
        borderColor = MaterialTheme.colorScheme.outlineVariant,
        borderWidth = 1.dp,
        elevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = hPad, vertical = vPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(if (windowInfo.isFoldableCover) 22.dp else 26.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(accentColor.copy(alpha = 0.11f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(14.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        fontSize = if (windowInfo.isFoldableCover) 10.5.sp else 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!subtitle.isNullOrBlank() && !windowInfo.isCompactScreen) {
                        Text(
                            text = subtitle,
                            fontSize = 10.sp,
                            color = PosColors.TextMuted,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
                Text(
                    text = value,
                    fontSize = if (windowInfo.isFoldableCover) 13.5.sp else if (windowInfo.isPhone) 14.5.sp else 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accentColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun MoneyText(amount: String, modifier: Modifier = Modifier, large: Boolean = false, color: Color = PosColors.Emerald) {
    Text(
        text = amount,
        style = if (large) PosText.moneyLarge else PosText.moneyValue,
        color = color,
        maxLines = 1,
        modifier = modifier
    )
}

@Composable
fun PosSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    height: Dp = 38.dp
) {
    Surface(
        modifier = modifier.height(height),
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Search, contentDescription = null, tint = PosColors.TextMuted, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(placeholder, fontSize = 12.5.sp, color = PosColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Clear, contentDescription = "Xóa", tint = PosColors.TextMuted, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

// =============================================================================
// BẢNG DỮ LIỆU QUẢN LÝ GỌN CHUẨN "BÁN LẸ" (COMPACT MATERIAL DATA TABLE)
// =============================================================================

@Composable
fun PosDataTableCard(
    modifier: Modifier = Modifier,
    headerContent: @Composable RowScope.() -> Unit,
    bodyContent: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(11.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = headerContent
            )
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            bodyContent()
        }
    }
}

@Composable
fun PosTableHeaderCell(
    text: String,
    modifier: Modifier,
    align: TextAlign = TextAlign.Start
) {
    Text(
        text = text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.ExtraBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = align,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(end = 6.dp)
    )
}

@Composable
fun PosTableBodyCell(
    text: String,
    modifier: Modifier,
    align: TextAlign = TextAlign.Start,
    bold: Boolean = false,
    color: Color = MaterialTheme.colorScheme.onSurface
) {
    Text(
        text = text,
        fontSize = 12.5.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        color = color,
        textAlign = align,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(end = 6.dp)
    )
}

@Composable
fun EmptyStateView(
    title: String,
    subtitle: String,
    icon: ImageVector = Icons.Default.Inbox,
    emoji: String? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        PosCard {
            Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(54.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        if (emoji != null) Text(emoji, fontSize = 25.sp)
                        else Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(subtitle, fontSize = 12.5.sp, color = PosColors.TextMuted, textAlign = TextAlign.Center)
                }
                if (actionLabel != null && onActionClick != null) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = onActionClick, shape = RoundedCornerShape(10.dp)) {
                        Text(actionLabel, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

// =============================================================================
// ADAPTIVE SHEET PHẲNG: Bottom sheet (điện thoại) / Flat Dialog (máy tính)
// =============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdaptiveSheet(
    title: String,
    onDismissRequest: () -> Unit,
    subtitle: String? = null,
    emoji: String? = null,
    maxWidth: Dp = 560.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val info = LocalWindowSizeInfo.current
    val header: @Composable () -> Unit = {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (emoji != null) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) { Text(emoji, fontSize = 18.sp) }
                Spacer(Modifier.width(10.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrBlank()) Text(subtitle, fontSize = 12.sp, color = PosColors.TextMuted, maxLines = 2)
            }
            IconButton(onClick = onDismissRequest) { Icon(Icons.Default.Close, contentDescription = "Đóng", tint = PosColors.TextMuted) }
        }
    }
    if (info.isPhone) {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                header()
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                content()
            }
        }
    } else {
        Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            AppTheme {
                Card(
                    modifier = Modifier
                        .systemBarsPadding()
                        .imePadding()
                        .widthIn(max = maxWidth)
                        .fillMaxWidth(0.94f)
                        .padding(vertical = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        header()
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        content()
                    }
                }
            }
        }
    }
}

/**
 * Hộp thoại xác nhận hành động quan trọng chuẩn Material Design gọn gàng, liền mạch:
 * - Icon đặt trong khung squircle bo góc gắn liền hàng tiêu đề + phụ đề (không rời rạc, không lơ lửng)
 * - Hỗ trợ danh sách điểm nhấn tác động (bullet callout) và hàng nút cân đối dưới chân hộp thoại
 * - Tuân thủ AGENTS.md Rule 3 & 6: giới hạn chiều cao <= 95% màn hình, cuộn được, nút 1 dòng không gãy chữ, đồng bộ màu chủ đề động.
 */
@Composable
fun PosConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    icon: ImageVector? = null,
    confirmIcon: ImageVector? = null,
    accentColor: Color = PosColors.Orange,
    highlights: List<String> = emptyList(),
    dismissText: String = "Hủy bỏ",
    isBusy: Boolean = false
) {
    PosAlertDialog(
        title = title,
        subtitle = subtitle,
        message = message,
        icon = icon,
        accentColor = accentColor,
        highlights = highlights,
        confirmText = confirmText,
        confirmIcon = confirmIcon,
        dismissText = dismissText,
        size = PosDialogSize.COMPACT,
        isBusy = isBusy,
        listener = object : PosDialogListener {
            override fun onConfirm() = onConfirm()
            override fun onDismiss() = onDismiss()
        }
    )
}
