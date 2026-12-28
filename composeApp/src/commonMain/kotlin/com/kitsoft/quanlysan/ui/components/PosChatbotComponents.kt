package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.ai.*
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.headerGradientBrush
import com.kitsoft.quanlysan.update.AppUpdatePlatform
import com.kitsoft.quanlysan.ui.design.FilterPill
import com.kitsoft.quanlysan.ui.design.PosCard
import com.kitsoft.quanlysan.ui.design.smartphoneHorizontalScroll
import com.kitsoft.quanlysan.ui.design.smartphoneVerticalDrag
import com.kitsoft.quanlysan.ui.design.smartphoneVerticalScroll
import com.kitsoft.quanlysan.ui.design.swipeRightToDismiss
import com.kitsoft.quanlysan.utils.containsVietnamese
import com.kitsoft.quanlysan.voice.ChatbotTtsPlatform
import com.kitsoft.quanlysan.voice.VoiceOrderPlatform
import kotlinx.coroutines.launch

data class ChatBubbleItem(
    val id: Long,
    val isUser: Boolean,
    val markdown: String,
    val quickActions: List<AiQuickAction> = emptyList(),
    val copyableSummary: String? = null
)

/**
 * Giữ trạng thái hội thoại sống suốt phiên làm việc kể cả khi người dùng thu gọn rồi mở lại Panel bên phải.
 */
@Stable
class PosChatbotState(
    val listState: LazyListState
) {
    var activeView by mutableStateOf(0) // 0: Chat AI, 1: Cẩm nang toàn bộ chức năng, 2: Cấu hình Ollama Local
    var inputQuestion by mutableStateOf("")
    var isThinking by mutableStateOf(false)
    var isWideExpanded by mutableStateOf(false)
    var suggestedChips by mutableStateOf(PosLocalAiService.defaultSuggestedPrompts)

    val messages = mutableStateListOf(
        ChatBubbleItem(
            id = 1L,
            isUser = false,
            markdown = """
                👋 Xin chào! Mình là **Trợ lý AI Nội bộ KitSoft POS**.
                • 🎙️ **Thêm món bằng giọng nói:** Bấm nút **Micro** và nói *"Thêm món sinh tố mãng cầu"* — AI sẽ tự mở hộp thoại, gợi ý ĐVT (**Ly, Chai, Tô...**) từ dữ liệu quán và đặt con trỏ thẳng vào ô Giá!
                • 🛒 **Tổng hợp Đi chợ & 🚨 Quét Bất thường:** Gợi ý nguyên liệu cần nhập, kiểm tra trượt giá, hủy món, âm kho.
                • 📚 **Hỏi đáp thao tác:** *Tính tiền, in POS 58/PDF, chi phí, tồn kho, nhân viên...*
            """.trimIndent()
        )
    )
}

@Composable
fun rememberPosChatbotState(): PosChatbotState {
    val listState = rememberLazyListState()
    return remember { PosChatbotState(listState = listState) }
}

/**
 * Panel Chatbot Trợ lý AI Nội Bộ gắn bên phải màn hình:
 *  - Không chặn màn hình chính (không dùng modal Dialog), cho phép người dùng vừa xem hướng dẫn từng bước vừa thao tác bán hàng / thêm món / cài đặt ngay bên trái.
 *  - Hỗ trợ Hỏi đáp Offline, Tổng hợp Đi chợ, Quét Bất thường và Ollama AI Local.
 */
@Composable
fun PosChatbotPanel(
    state: PosChatbotState,
    repository: SanRepository,
    showExpandToggle: Boolean,
    onClose: () -> Unit,
    onQuickAction: (AiQuickAction) -> Unit,
    onShowFlash: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val voiceState by VoiceOrderPlatform.stateFlow.collectAsState()
    val ttsState by ChatbotTtsPlatform.stateFlow.collectAsState()
    var autoSpeakEnabled by remember { mutableStateOf(PosLocalAiService.chatbotAutoSpeak) }
    var isChatbotVoiceActive by remember { mutableStateOf(false) }
    var sawVoiceStarted by remember { mutableStateOf(false) }

    LaunchedEffect(voiceState.isListening, voiceState.errorMessage) {
        if (voiceState.isListening) {
            sawVoiceStarted = true
        } else if (isChatbotVoiceActive && (sawVoiceStarted || !voiceState.errorMessage.isNullOrBlank())) {
            isChatbotVoiceActive = false
            sawVoiceStarted = false
        }
    }

    LaunchedEffect(ttsState.errorMessage) {
        val err = ttsState.errorMessage
        if (!err.isNullOrBlank()) {
            onShowFlash("LOA ĐỌC GIỌNG NÓI", err)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            ChatbotTtsPlatform.stop()
            if (isChatbotVoiceActive) {
                isChatbotVoiceActive = false
                VoiceOrderPlatform.stopContinuousListening()
            }
        }
    }

    fun sendQuestion(rawText: String) {
        val clean = rawText.trim()
        if (clean.isBlank() || state.isThinking) return
        ChatbotTtsPlatform.stop()
        val nextId = (state.messages.lastOrNull()?.id ?: 0L) + 1L
        state.messages.add(ChatBubbleItem(id = nextId, isUser = true, markdown = clean))
        state.inputQuestion = ""
        state.isThinking = true
        scope.launch {
            runCatching { state.listState.animateScrollToItem(state.messages.size - 1) }
            val resp = PosLocalAiService.ask(clean, repository)
            val botMsgId = nextId + 1L
            state.messages.add(
                ChatBubbleItem(
                    id = botMsgId,
                    isUser = false,
                    markdown = resp.answerMarkdown,
                    quickActions = resp.quickActions,
                    copyableSummary = resp.copyableSummary
                )
            )
            if (resp.suggestedFollowUps.isNotEmpty()) {
                state.suggestedChips = resp.suggestedFollowUps
            }
            state.isThinking = false
            runCatching { state.listState.animateScrollToItem(state.messages.size - 1) }
            if (autoSpeakEnabled && ChatbotTtsPlatform.isSupported) {
                ChatbotTtsPlatform.speak(resp.answerMarkdown, messageId = botMsgId)
            }
            // Nếu AI nhận diện lệnh hành động trực tiếp (VD: "thêm món sinh tố mãng cầu"), tự động mở dialog luôn
            resp.autoAction?.let { autoAct ->
                onQuickAction(autoAct)
            }
        }
    }

    fun toggleChatbotVoice() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        if (!VoiceOrderPlatform.isSupported) {
            onShowFlash("CHƯA HỖ TRỢ MICRO", "Thiết bị hiện tại chưa hỗ trợ thu âm trực tiếp.")
            return
        }
        ChatbotTtsPlatform.stop()
        if (isChatbotVoiceActive) {
            isChatbotVoiceActive = false
            sawVoiceStarted = false
            VoiceOrderPlatform.stopContinuousListening()
        } else {
            state.activeView = 0
            sawVoiceStarted = false
            isChatbotVoiceActive = true
            VoiceOrderPlatform.startContinuousListening { spoken ->
                scope.launch {
                    isChatbotVoiceActive = false
                    sawVoiceStarted = false
                    VoiceOrderPlatform.stopContinuousListening()
                    val clean = spoken.trim()
                    if (clean.isNotBlank()) {
                        sendQuestion(clean)
                    }
                }
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            // Header phẳng dịu mắt cho Sidebar phải (hỗ trợ kéo vuốt sang phải -> để thu gọn giống smartphone)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .swipeRightToDismiss(thresholdDp = 64.dp, onDismiss = onClose)
                    .background(MaterialTheme.colorScheme.surface)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("🤖", fontSize = 17.sp)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Trợ Lý AI Nội Bộ",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Ghim bên phải • Thao tác song song",
                                fontSize = 11.sp,
                                color = PosColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (ChatbotTtsPlatform.isSupported) {
                            IconButton(
                                onClick = {
                                    val next = !autoSpeakEnabled
                                    autoSpeakEnabled = next
                                    PosLocalAiService.chatbotAutoSpeak = next
                                    if (!next) {
                                        ChatbotTtsPlatform.stop()
                                    }
                                    onShowFlash(
                                        if (next) "ĐÃ BẬT LOA ĐỌC CHATBOT" else "ĐÃ TẮT TỰ ĐỘNG ĐỌC",
                                        if (next) "Chatbot sẽ tự đọc câu trả lời bằng giọng Tiếng Việt của máy." else "Bạn vẫn có thể bấm nút Nghe trên từng câu trả lời."
                                    )
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = if (autoSpeakEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                    contentDescription = if (autoSpeakEnabled) "Tắt tự động đọc" else "Bật tự động đọc",
                                    tint = if (ttsState.isSpeaking) PosColors.Emerald else if (autoSpeakEnabled) MaterialTheme.colorScheme.primary else PosColors.TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Surface(
                            onClick = { state.activeView = if (state.activeView == 1) 0 else 1 },
                            shape = RoundedCornerShape(14.dp),
                            color = if (state.activeView == 1) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(
                                1.dp,
                                if (state.activeView == 1) MaterialTheme.colorScheme.primary.copy(alpha = 0.38f) else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Text(
                                text = if (state.activeView == 1) "💬 Chat" else "📚 Sổ tay",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (state.activeView == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                        if (showExpandToggle) {
                            IconButton(
                                onClick = { state.isWideExpanded = !state.isWideExpanded },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = if (state.isWideExpanded) Icons.Default.CloseFullscreen else Icons.Default.OpenInFull,
                                    contentDescription = if (state.isWideExpanded) "Thu hẹp" else "Mở rộng",
                                    tint = PosColors.TextSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { state.activeView = if (state.activeView == 2) 0 else 2 },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SettingsSuggest,
                                contentDescription = "Cấu hình AI Local",
                                tint = if (state.activeView == 2) MaterialTheme.colorScheme.primary else PosColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                ChatbotTtsPlatform.stop()
                                onClose()
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Thu gọn Trợ lý AI",
                                tint = PosColors.TextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }

            when (state.activeView) {
                1 -> KnowledgeHandbookListView(
                    onAskQuestion = { q ->
                        state.activeView = 0
                        sendQuestion(q)
                    },
                    onQuickAction = onQuickAction,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )

                2 -> LocalOllamaConfigView(
                    onSaved = {
                        onShowFlash("ĐÃ LƯU CẤU HÌNH AI LOCAL", "Đã cập nhật kết nối mô hình Ollama Local!")
                        state.activeView = 0
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )

                else -> {
                    // Thanh kỹ năng AI Thông minh (Đi chợ / Bất thường / Chi tiêu / Lãi)
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .smartphoneHorizontalScroll()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SmartActionPill(
                                    emoji = "🛒",
                                    label = "Đi chợ",
                                    accent = PosColors.Emerald,
                                    onClick = { sendQuestion("Hôm nay cần đi chợ mua gì?") }
                                )
                                SmartActionPill(
                                    emoji = "🚨",
                                    label = "Bất thường",
                                accent = PosColors.Rose,
                                onClick = { sendQuestion("Kiểm tra bất thường hôm nay") }
                            )
                            SmartActionPill(
                                emoji = "📈",
                                label = "Chi phí tuần",
                                accent = PosColors.Amber,
                                onClick = { sendQuestion("Tuần này đi chợ bao nhiêu?") }
                            )
                                SmartActionPill(
                                    emoji = "📊",
                                    label = "Lãi hôm nay",
                                    accent = PosColors.Blue,
                                    onClick = { sendQuestion("Doanh thu hôm nay") }
                                )
                            }
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }

                    // Vùng hội thoại (hỗ trợ kéo vuốt & trôi quán tính như smartphone)
                    LazyColumn(
                        state = state.listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .smartphoneVerticalDrag(state.listState)
                            .padding(horizontal = 10.dp),
                        contentPadding = PaddingValues(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        items(state.messages, key = { it.id }) { msg ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(
                                        topStart = 13.dp,
                                        topEnd = 13.dp,
                                        bottomStart = if (msg.isUser) 13.dp else 4.dp,
                                        bottomEnd = if (msg.isUser) 4.dp else 13.dp
                                    ),
                                    color = if (msg.isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (msg.isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f) else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    shadowElevation = 0.dp,
                                    modifier = Modifier.fillMaxWidth(0.94f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        SelectionContainer {
                                            Text(
                                                text = renderSimpleMarkdown(msg.markdown),
                                                fontSize = 12.5.sp,
                                                lineHeight = 18.sp,
                                                color = if (msg.isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        val showSpeakerAction = !msg.isUser && ChatbotTtsPlatform.isSupported
                                        if (showSpeakerAction || msg.copyableSummary != null || msg.quickActions.isNotEmpty()) {
                                            val isThisSpeaking = ttsState.isSpeaking && ttsState.speakingMessageId == msg.id
                                            Row(
                                                modifier = Modifier.smartphoneHorizontalScroll(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (showSpeakerAction) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            if (isThisSpeaking) {
                                                                ChatbotTtsPlatform.stop()
                                                            } else {
                                                                ChatbotTtsPlatform.speak(msg.markdown, messageId = msg.id)
                                                            }
                                                        },
                                                        shape = RoundedCornerShape(8.dp),
                                                        border = BorderStroke(
                                                            1.dp,
                                                            if (isThisSpeaking) PosColors.Rose.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant
                                                        ),
                                                        colors = ButtonDefaults.outlinedButtonColors(
                                                            contentColor = if (isThisSpeaking) PosColors.Rose else MaterialTheme.colorScheme.primary
                                                        ),
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                        modifier = Modifier.height(30.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = if (isThisSpeaking) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                                            contentDescription = if (isThisSpeaking) "Dừng đọc" else "Nghe đọc",
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                        Spacer(Modifier.width(4.dp))
                                                        Text(
                                                            text = if (isThisSpeaking) "Dừng" else "Nghe",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    }
                                                }
                                                if (msg.copyableSummary != null) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            clipboard.setText(AnnotatedString(msg.copyableSummary))
                                                            onShowFlash("ĐÃ SAO CHÉP PHIẾU ĐI CHỢ", "Đã chép vào bộ nhớ tạm để gửi cho nhân viên đi chợ!")
                                                        },
                                                        shape = RoundedCornerShape(8.dp),
                                                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                                                        modifier = Modifier.height(30.dp)
                                                    ) {
                                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(13.dp))
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("Sao chép phiếu", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                                    }
                                                }

                                                msg.quickActions.forEach { act ->
                                                    val isDialogAction = act.actionId.startsWith("DIALOG_")
                                                    val isWebDownloadAction = act.actionId.startsWith("OPEN_DOWNLOAD_")
                                                    Button(
                                                        onClick = { onQuickAction(act) },
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = when {
                                                                isWebDownloadAction -> Color(0xFF0284C7)
                                                                isDialogAction -> MaterialTheme.colorScheme.primary
                                                                else -> PosColors.Emerald
                                                            }
                                                        ),
                                                        shape = RoundedCornerShape(8.dp),
                                                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                                                        modifier = Modifier.height(30.dp)
                                                    ) {
                                                        Text(act.label, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (state.isThinking) {
                            item {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                                    Text("AI đang phân tích dữ liệu...", fontSize = 12.sp, color = PosColors.TextMuted)
                                }
                            }
                        }
                    }

                    // Gợi ý câu hỏi nhanh + Ô nhập câu hỏi
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                state.suggestedChips.forEach { chip ->
                                    Surface(
                                        onClick = { sendQuestion(chip) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                                    ) {
                                        Text(
                                            text = chip,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            if (isChatbotVoiceActive || !voiceState.errorMessage.isNullOrBlank()) {
                                val hasErr = !voiceState.errorMessage.isNullOrBlank() && !isChatbotVoiceActive
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (hasErr) PosColors.Rose.copy(alpha = 0.10f) else PosColors.Emerald.copy(alpha = 0.11f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (hasErr) PosColors.Rose.copy(alpha = 0.45f) else PosColors.Emerald.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f).padding(end = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(if (hasErr) "⚠️" else "🎙️", fontSize = 13.sp)
                                            Text(
                                                text = when {
                                                    hasErr -> voiceState.errorMessage.orEmpty()
                                                    voiceState.partialTranscript.isNotBlank() -> voiceState.partialTranscript
                                                    else -> "Đang nghe... Nói: \"Thêm món sinh tố mãng cầu\""
                                                },
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (hasErr) PosColors.Rose else PosColors.EmeraldDark,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (isChatbotVoiceActive) {
                                            TextButton(
                                                onClick = { toggleChatbotVoice() },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                modifier = Modifier.height(26.dp)
                                            ) {
                                                Text(
                                                    "Dừng",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = PosColors.Rose,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedTextField(
                                    value = state.inputQuestion,
                                    onValueChange = { state.inputQuestion = it },
                                    placeholder = {
                                        Text(
                                            "Nói micro hoặc nhập: thêm món sinh tố...",
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(onSend = { sendQuestion(state.inputQuestion) }),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                if (VoiceOrderPlatform.isSupported) {
                                    FilledIconButton(
                                        onClick = { toggleChatbotVoice() },
                                        enabled = !state.isThinking,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = if (isChatbotVoiceActive) PosColors.Rose else PosColors.Emerald,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isChatbotVoiceActive) Icons.Default.Stop else Icons.Default.Mic,
                                            contentDescription = if (isChatbotVoiceActive) "Dừng thu âm" else "Nói bằng giọng nói",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Button(
                                    onClick = { sendQuestion(state.inputQuestion) },
                                    enabled = state.inputQuestion.isNotBlank() && !state.isThinking,
                                    shape = RoundedCornerShape(12.dp),
                                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Gửi", modifier = Modifier.size(18.dp))
                                }
                            }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartActionPill(
    emoji: String,
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.40f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(emoji, fontSize = 12.sp)
            Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, color = accent)
        }
    }
}

@Composable
private fun KnowledgeHandbookListView(
    onAskQuestion: (String) -> Unit,
    onQuickAction: (AiQuickAction) -> Unit,
    modifier: Modifier = Modifier
) {
    var search by remember { mutableStateOf("") }
    val handbookListState = rememberLazyListState()
    val filtered = remember(search) {
        if (search.isBlank()) PosAiKnowledgeCatalog.entries
        else PosAiKnowledgeCatalog.entries.filter {
            it.title.containsVietnamese(search) ||
                it.category.containsVietnamese(search) ||
                it.answerMarkdown.containsVietnamese(search)
        }
    }

    Column(modifier = modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Tìm nhanh trong Sổ tay chức năng...", fontSize = 12.5.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        )

        LazyColumn(
            state = handbookListState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .smartphoneVerticalDrag(handbookListState),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.id }) { item ->
                PosCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.category, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PosColors.Blue)
                                Text(item.title, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            if (item.quickAction != null) {
                                val act = item.quickAction
                                TextButton(
                                    onClick = { onQuickAction(act) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = when {
                                            act.actionId.startsWith("OPEN_DOWNLOAD_") -> "Mở web →"
                                            act.actionId.startsWith("DIALOG_") -> "Mở form →"
                                            else -> "Mở →"
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Text(
                            text = renderSimpleMarkdown(item.answerMarkdown),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = PosColors.TextSecondary
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(
                                onClick = { onAskQuestion(item.title) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("💬 Hỏi chi tiết trong Chat", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalOllamaConfigView(
    onSaved: () -> Unit,
    modifier: Modifier = Modifier
) {
    var enabled by remember { mutableStateOf(PosLocalAiService.ollamaEnabled) }
    var url by remember { mutableStateOf(PosLocalAiService.ollamaBaseUrl) }
    var model by remember { mutableStateOf(PosLocalAiService.ollamaModel) }

    Column(
        modifier = modifier
            .smartphoneVerticalScroll()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("⚙️ Tích hợp Mô hình AI Local (Ollama / LM Studio)", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            text = "Mặc định Chatbot đã chạy 100% Offline (< 5ms). Nếu máy chủ có cài Ollama, bật tùy chọn dưới đây để nạp toàn bộ docs/AI_TRI_THUC_PHAN_MEM_POS.md cho AI suy luận nâng cao:",
            fontSize = 12.sp,
            color = PosColors.TextSecondary
        )

        Row(
            modifier = Modifier.fillMaxWidth().clickable { enabled = !enabled },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Switch(checked = enabled, onCheckedChange = { enabled = it })
            Spacer(Modifier.width(8.dp))
            Text("Kết nối Ollama Local cho câu hỏi tự do", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
        }

        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Địa chỉ Ollama HTTP API", fontSize = 12.sp) },
            placeholder = { Text("http://127.0.0.1:11434") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("Tên Model Local", fontSize = 12.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.smartphoneHorizontalScroll(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("qwen2.5:3b", "qwen2.5:7b", "llama3.2", "gemma2:2b").forEach { m ->
                FilterPill(label = m, selected = model == m, onClick = { model = m })
            }
        }

        Button(
            onClick = {
                PosLocalAiService.ollamaEnabled = enabled
                PosLocalAiService.ollamaBaseUrl = url
                PosLocalAiService.ollamaModel = model
                onSaved()
            },
            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Lưu cấu hình AI Local", fontWeight = FontWeight.ExtraBold)
        }
    }
}

private fun renderSimpleMarkdown(raw: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    val len = raw.length
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = Color(0xFF0284C7),
            fontWeight = FontWeight.SemiBold,
            textDecoration = TextDecoration.Underline
        )
    )
    while (i < len) {
        if (i + 1 < len && raw[i] == '*' && raw[i + 1] == '*') {
            val end = raw.indexOf("**", i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) {
                    append(raw.substring(i + 2, end))
                }
                i = end + 2
                continue
            }
        }
        if (raw[i] == '`') {
            val end = raw.indexOf('`', i + 1)
            if (end > i + 1) {
                val inner = raw.substring(i + 1, end)
                if (inner.startsWith("http://", ignoreCase = true) || inner.startsWith("https://", ignoreCase = true)) {
                    withLink(
                        LinkAnnotation.Url(
                            url = inner,
                            styles = linkStyles,
                            linkInteractionListener = { AppUpdatePlatform.openExternalUrl(inner) }
                        )
                    ) {
                        append(inner)
                    }
                } else {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color(0xFF0369A1))) {
                        append(inner)
                    }
                }
                i = end + 1
                continue
            }
        }
        if (raw.startsWith("https://", startIndex = i, ignoreCase = true) || raw.startsWith("http://", startIndex = i, ignoreCase = true)) {
            var end = i
            while (end < len && !raw[end].isWhitespace() && raw[end] !in charArrayOf(')', ']', '>', '"', '\'', ',')) {
                end++
            }
            val url = raw.substring(i, end).trimEnd('.')
            if (url.length > 8) {
                withLink(
                    LinkAnnotation.Url(
                        url = url,
                        styles = linkStyles,
                        linkInteractionListener = { AppUpdatePlatform.openExternalUrl(url) }
                    )
                ) {
                    append(url)
                }
                i += url.length
                continue
            }
        }
        append(raw[i])
        i++
    }
}
