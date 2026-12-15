package com.kitsoft.quanlysan.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.theme.PosColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Điều phối ưu tiên vuốt ngang cho các thanh chip / cuộn ngang lồng bên trong Pager chuyển tab:
 * Khi con đang được nhấn vào để cuộn ngang, Pager cha tạm nhường quyền kéo ngang cho con.
 */
@Stable
class NestedHorizontalPriorityState {
    var activeChildHorizontalLock by mutableStateOf(false)
}

val LocalNestedHorizontalPriority = compositionLocalOf { NestedHorizontalPriorityState() }

/**
 * Hỗ trợ kéo-vuốt danh sách / vùng cuộn mượt mà như trên Smartphone (1:1 tracking + trôi quán tính fling):
 *  - Trên cảm ứng thật (Android / iOS): giữ nguyên cơ chế vuốt + quán tính gốc của `PointerType.Touch` để không trùng lặp.
 *  - Trên Desktop / màn hình cảm ứng Windows giả lập chuột / chế độ `--android-sim`: cho phép giữ chuột trái kéo-vuốt
 *    trực tiếp mọi danh sách, tự hủy thao tác click nhầm khi kéo vượt ngưỡng `touchSlop` và tạo hiệu ứng trôi quán tính
 *    khi thả tay giống hệt smartphone.
 */
fun Modifier.smartphoneDragScroll(
    state: ScrollableState,
    orientation: Orientation,
    enabled: Boolean = true,
    deferWhenChildHorizontalActive: Boolean = false
): Modifier = if (!enabled) this else composed {
    val scope = rememberCoroutineScope()
    val horizontalPriority = LocalNestedHorizontalPriority.current
    var flingJob by remember(state) { mutableStateOf<Job?>(null) }

    pointerInput(state, orientation, deferWhenChildHorizontalActive) {
        val slop = viewConfiguration.touchSlop.coerceAtLeast(6f)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.type == PointerType.Touch) return@awaitEachGesture
            if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture

            // Chạm mới -> dừng ngay quán tính đang trôi giống giữ ngón tay trên smartphone
            flingJob?.cancel()
            flingJob = null

            var dragLocked = false
            var canceledByCrossAxis = false
            var totalDx = 0f
            var totalDy = 0f
            var lastPos = down.position
            val velocityTracker = VelocityTracker()
            velocityTracker.addPosition(down.uptimeMillis, down.position)

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break

                if (!change.pressed || change.changedToUpIgnoreConsumed()) {
                    if (orientation == Orientation.Horizontal && !deferWhenChildHorizontalActive && dragLocked) {
                        horizontalPriority.activeChildHorizontalLock = false
                    }
                    if (dragLocked) {
                        change.consume()
                        val velocity = velocityTracker.calculateVelocity()
                        val axisVelocity = if (orientation == Orientation.Vertical) velocity.y else velocity.x
                        if (abs(axisVelocity) > 130f) {
                            val clamped = axisVelocity.coerceIn(-7200f, 7200f)
                            flingJob = scope.launch {
                                runCatching {
                                    state.scroll(MutatePriority.UserInput) {
                                        var prev = 0f
                                        AnimationState(initialValue = 0f, initialVelocity = -clamped)
                                            .animateDecay(exponentialDecay(frictionMultiplier = 1.15f)) {
                                                val delta = value - prev
                                                prev = value
                                                val consumed = scrollBy(delta)
                                                if (abs(delta - consumed) > 0.5f) {
                                                    cancelAnimation()
                                                }
                                            }
                                    }
                                }
                            }
                        }
                    }
                    break
                }

                if (deferWhenChildHorizontalActive && horizontalPriority.activeChildHorizontalLock) {
                    continue
                }

                val currentPos = change.position
                val dx = currentPos.x - lastPos.x
                val dy = currentPos.y - lastPos.y
                lastPos = currentPos

                if (dx == 0f && dy == 0f) continue
                velocityTracker.addPosition(change.uptimeMillis, currentPos)

                if (!dragLocked) {
                    if (canceledByCrossAxis) continue
                    totalDx += dx
                    totalDy += dy
                    val mainTotal = if (orientation == Orientation.Vertical) totalDy else totalDx
                    val crossTotal = if (orientation == Orientation.Vertical) totalDx else totalDy

                    if (abs(mainTotal) > slop) {
                        if (abs(mainTotal) >= abs(crossTotal) * 0.9f) {
                            val canMove = if (mainTotal > 0f) state.canScrollBackward else state.canScrollForward
                            if (canMove) {
                                dragLocked = true
                                if (orientation == Orientation.Horizontal && !deferWhenChildHorizontalActive) {
                                    horizontalPriority.activeChildHorizontalLock = true
                                }
                                change.consume()
                                state.dispatchRawDelta(-mainTotal)
                            } else {
                                canceledByCrossAxis = true
                            }
                        } else {
                            canceledByCrossAxis = true
                        }
                    } else if (abs(crossTotal) > slop * 1.15f) {
                        canceledByCrossAxis = true
                    }
                } else {
                    val delta = if (orientation == Orientation.Vertical) dy else dx
                    change.consume()
                    if (delta != 0f) {
                        state.dispatchRawDelta(-delta)
                    }
                }
            }

            if (orientation == Orientation.Horizontal && !deferWhenChildHorizontalActive) {
                horizontalPriority.activeChildHorizontalLock = false
            }
        }
    }
}

fun Modifier.smartphoneVerticalDrag(
    state: ScrollableState,
    enabled: Boolean = true
): Modifier = smartphoneDragScroll(state = state, orientation = Orientation.Vertical, enabled = enabled)

fun Modifier.smartphoneHorizontalDrag(
    state: ScrollableState,
    enabled: Boolean = true,
    deferWhenChildHorizontalActive: Boolean = false
): Modifier = smartphoneDragScroll(
    state = state,
    orientation = Orientation.Horizontal,
    enabled = enabled,
    deferWhenChildHorizontalActive = deferWhenChildHorizontalActive
)

@Composable
fun Modifier.smartphoneVerticalScroll(
    state: ScrollState = rememberScrollState(),
    enabled: Boolean = true
): Modifier = this
    .smartphoneVerticalDrag(state = state, enabled = enabled)
    .verticalScroll(state = state, enabled = enabled)

@Composable
fun Modifier.smartphoneHorizontalScroll(
    state: ScrollState = rememberScrollState(),
    enabled: Boolean = true
): Modifier = this
    .smartphoneHorizontalDrag(state = state, enabled = enabled)
    .horizontalScroll(state = state, enabled = enabled)

/**
 * Vuốt sang phải (`->`) để thu gọn / đóng nhanh bảng điều khiển gắn mép phải (như Chatbot AI).
 * Có hiệu ứng kéo dịch chuyển theo tay/chuột và tự thu về nếu chưa kéo qua ngưỡng `thresholdDp`.
 */
fun Modifier.swipeRightToDismiss(
    enabled: Boolean = true,
    thresholdDp: Dp = 76.dp,
    onDismiss: () -> Unit
): Modifier = if (!enabled) this else composed {
    var dragOffsetPx by remember { mutableStateOf(0f) }
    val animatedOffset by animateFloatAsState(
        targetValue = dragOffsetPx,
        animationSpec = tween(durationMillis = 120)
    )

    this
        .pointerInput(enabled, thresholdDp) {
            val slop = viewConfiguration.touchSlop.coerceAtLeast(8f)
            val thresholdPx = thresholdDp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (down.type != PointerType.Touch && !currentEvent.buttons.isPrimaryPressed) {
                    return@awaitEachGesture
                }
                var locking = false
                var aborted = false
                var totalDx = 0f
                var totalDy = 0f
                var lastPos = down.position

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || change.changedToUpIgnoreConsumed()) {
                        if (locking) {
                            change.consume()
                            if (dragOffsetPx >= thresholdPx) {
                                dragOffsetPx = 0f
                                onDismiss()
                            } else {
                                dragOffsetPx = 0f
                            }
                        }
                        break
                    }
                    val dx = change.position.x - lastPos.x
                    val dy = change.position.y - lastPos.y
                    lastPos = change.position
                    if (!locking) {
                        if (aborted) continue
                        totalDx += dx
                        totalDy += dy
                        if (abs(totalDy) > slop) {
                            aborted = true
                        } else if (totalDx > slop * 1.4f && totalDx > abs(totalDy) * 1.5f) {
                            locking = true
                            change.consume()
                            dragOffsetPx = (totalDx - slop).coerceAtLeast(0f)
                        } else if (totalDx < -slop) {
                            aborted = true
                        }
                    } else {
                        change.consume()
                        dragOffsetPx = (dragOffsetPx + dx).coerceAtLeast(0f)
                    }
                }
            }
        }
        .graphicsLayer {
            translationX = if (dragOffsetPx > 0f) dragOffsetPx else animatedOffset
        }
}

/**
 * Vuốt từ mép trái màn hình sang phải (giống thao tác Back trên iPhone/Android) để đóng màn hình toàn trang
 * (như Gọi món nhanh hoặc Thanh toán). Không xung đột với kéo lưới món hay thẻ bên trong màn hình.
 */
fun Modifier.leftEdgeSwipeBack(
    enabled: Boolean = true,
    edgeWidthDp: Dp = 32.dp,
    thresholdDp: Dp = 72.dp,
    onBack: () -> Unit
): Modifier = if (!enabled) this else composed {
    var dragOffsetPx by remember { mutableStateOf(0f) }

    this
        .pointerInput(enabled, edgeWidthDp, thresholdDp) {
            val edgePx = edgeWidthDp.toPx()
            val slop = viewConfiguration.touchSlop.coerceAtLeast(6f)
            val thresholdPx = thresholdDp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (down.position.x > edgePx) return@awaitEachGesture
                if (down.type != PointerType.Touch && !currentEvent.buttons.isPrimaryPressed) {
                    return@awaitEachGesture
                }
                var locked = false
                var aborted = false
                var totalDx = 0f
                var totalDy = 0f
                var lastPos = down.position

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || change.changedToUpIgnoreConsumed()) {
                        if (locked) {
                            change.consume()
                            val hit = dragOffsetPx >= thresholdPx
                            dragOffsetPx = 0f
                            if (hit) onBack()
                        }
                        break
                    }
                    val dx = change.position.x - lastPos.x
                    val dy = change.position.y - lastPos.y
                    lastPos = change.position
                    if (!locked) {
                        if (aborted) continue
                        totalDx += dx
                        totalDy += dy
                        if (abs(totalDy) > slop * 1.3f) {
                            aborted = true
                        } else if (totalDx > slop && totalDx > abs(totalDy) * 1.2f) {
                            locked = true
                            change.consume()
                            dragOffsetPx = totalDx.coerceAtLeast(0f)
                        }
                    } else {
                        change.consume()
                        dragOffsetPx = (dragOffsetPx + dx).coerceIn(0f, thresholdPx * 2.2f)
                    }
                }
            }
        }
        .graphicsLayer {
            if (dragOffsetPx > 0f) {
                translationX = dragOffsetPx * 0.45f
            }
        }
}

/**
 * Khung "Kéo xuống để làm mới" (Pull-to-Refresh) hoạt động đồng nhất trên cả Cảm ứng Smartphone
 * lẫn Kéo chuột Desktop khi danh sách đang ở đỉnh đầu tiên.
 */
@Composable
fun SmartphonePullToRefreshContainer(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    canPull: () -> Boolean = { true },
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    var pullDistancePx by remember { mutableStateOf(0f) }
    val triggerThresholdPx = 110f

    val nestedConnection = remember(isRefreshing) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (pullDistancePx > 0f && available.y < 0f) {
                    val consumed = available.y.coerceAtLeast(-pullDistancePx)
                    pullDistancePx = (pullDistancePx + consumed).coerceAtLeast(0f)
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!isRefreshing && source == NestedScrollSource.UserInput && available.y > 0f && canPull()) {
                    pullDistancePx = (pullDistancePx + available.y * 0.5f).coerceAtMost(triggerThresholdPx * 1.45f)
                    return Offset(0f, available.y * 0.5f)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!isRefreshing && pullDistancePx >= triggerThresholdPx) {
                    pullDistancePx = 0f
                    onRefresh()
                } else {
                    pullDistancePx = 0f
                }
                return Velocity.Zero
            }
        }
    }

    val animatedOffset by animateFloatAsState(
        targetValue = if (isRefreshing) 54f else pullDistancePx.coerceAtMost(96f),
        animationSpec = tween(durationMillis = 160)
    )

    Box(
        modifier = modifier
            .nestedScroll(nestedConnection)
            .pointerInput(isRefreshing) {
                val slop = viewConfiguration.touchSlop.coerceAtLeast(8f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (down.type == PointerType.Touch || !currentEvent.buttons.isPrimaryPressed) {
                        return@awaitEachGesture
                    }
                    var pulling = false
                    var aborted = false
                    var totalDx = 0f
                    var totalDy = 0f
                    var lastPos = down.position

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed || change.changedToUpIgnoreConsumed()) {
                            if (pulling) {
                                change.consume()
                                val shouldRefresh = !isRefreshing && pullDistancePx >= triggerThresholdPx
                                pullDistancePx = 0f
                                if (shouldRefresh) onRefresh()
                            } else {
                                pullDistancePx = 0f
                            }
                            break
                        }
                        val dx = change.position.x - lastPos.x
                        val dy = change.position.y - lastPos.y
                        lastPos = change.position
                        if (!pulling) {
                            if (aborted) continue
                            totalDx += dx
                            totalDy += dy
                            if (abs(totalDx) > slop || totalDy < -slop) {
                                aborted = true
                            } else if (totalDy > slop * 1.4f && canPull() && !isRefreshing) {
                                pulling = true
                                change.consume()
                                pullDistancePx = ((totalDy - slop) * 0.65f).coerceIn(0f, triggerThresholdPx * 1.45f)
                            }
                        } else {
                            change.consume()
                            pullDistancePx = (pullDistancePx + dy * 0.65f).coerceIn(0f, triggerThresholdPx * 1.45f)
                        }
                    }
                }
            }
    ) {
        content()

        AnimatedVisibility(
            visible = isRefreshing || pullDistancePx > 14f,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, animatedOffset.roundToInt().coerceIn(8, 72)) }
        ) {
            val readyToRelease = pullDistancePx >= triggerThresholdPx
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (readyToRelease || isRefreshing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                ),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                        Text("Đang làm mới...", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    } else {
                        Icon(
                            imageVector = if (readyToRelease) Icons.Default.Refresh else Icons.Default.ArrowDownward,
                            contentDescription = null,
                            tint = if (readyToRelease) PosColors.Emerald else PosColors.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (readyToRelease) "Thả tay để làm mới" else "Kéo xuống để làm mới",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (readyToRelease) PosColors.EmeraldDark else PosColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

/**
 * Tự động ẩn bàn phím ảo và giải phóng con trỏ khi chạm vào vùng không nhập liệu / không phải nút tương tác:
 * - Quan sát ở `PointerEventPass.Final`: mọi `TextField`, `Button`, `IconButton`, `Clickable` con đã tiêu thụ sự kiện trước
 *   ở lượt `Main`, nên tuyệt đối không giật bàn phím khi chuyển giữa các ô nhập liệu và không cản trở thao tác cuộn.
 */
fun Modifier.dismissKeyboardOnUnhandledTap(enabled: Boolean = true): Modifier = if (!enabled) this else composed {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    pointerInput(Unit) {
        val slop = viewConfiguration.touchSlop.coerceAtLeast(8f)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            if (down.isConsumed) return@awaitEachGesture
            val startPos = down.position
            var movedBeyondSlop = false
            var upUnconsumed = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed) {
                    return@awaitEachGesture
                }
                if ((change.position - startPos).getDistance() > slop) {
                    movedBeyondSlop = true
                    return@awaitEachGesture
                }
                if (!change.pressed) {
                    upUnconsumed = !movedBeyondSlop && !change.isConsumed
                    break
                }
            }
            if (upUnconsumed) {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
            }
        }
    }
}
