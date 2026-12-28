package com.kitsoft.quanlysan.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.kitsoft.quanlysan.theme.PosColors

data class ChartSlice(
    val label: String,
    val value: Double,
    val formattedValue: String,
    val color: Color
)

data class BarGroupItem(
    val label: String,
    val primaryValue: Double,
    val secondaryValue: Double = 0.0,
    val formattedTotal: String = ""
)

/**
 * Thẻ biểu đồ vòng (Donut Chart) phân bổ tỷ trọng doanh thu BanLe POS
 */
@Composable
fun DonutBreakdownCard(
    title: String,
    centerTitle: String,
    centerValue: String,
    slices: List<ChartSlice>,
    modifier: Modifier = Modifier,
    ringSize: Dp = 132.dp,
    strokeWidth: Dp = 18.dp
) {
    val total = slices.sumOf { it.value }.coerceAtLeast(0.0)
    SectionCard(title = title, icon = "🍩", modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(modifier = Modifier.size(ringSize), contentAlignment = Alignment.Center) {
                val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                Canvas(modifier = Modifier.fillMaxSize().padding(strokeWidth / 2)) {
                    val strokePx = strokeWidth.toPx()
                    if (total <= 0.0) {
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = strokePx)
                        )
                    } else {
                        var startAngle = -90f
                        slices.filter { it.value > 0 }.forEach { slice ->
                            val sweep = ((slice.value / total) * 360.0).toFloat()
                            drawArc(
                                color = slice.color,
                                startAngle = startAngle,
                                sweepAngle = (sweep - 1.5f).coerceAtLeast(1f),
                                useCenter = false,
                                style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                            )
                            startAngle += sweep
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 14.dp)) {
                    Text(centerTitle, fontSize = 10.5.sp, color = PosColors.TextMuted, maxLines = 1)
                    Text(
                        text = centerValue,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val percentages = if (total > 0.0) {
                val raw = slices.map { ((it.value / total) * 100.0) }
                val rounded = raw.map { it.roundToInt() }.toMutableList()
                val diff = 100 - rounded.sum()
                if (diff != 0 && rounded.isNotEmpty()) {
                    val maxIdx = slices.indices.maxByOrNull { slices[it].value } ?: 0
                    rounded[maxIdx] = (rounded[maxIdx] + diff).coerceAtLeast(0)
                }
                rounded
            } else {
                List(slices.size) { 0 }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                slices.forEachIndexed { idx, slice ->
                    val pct = percentages.getOrElse(idx) { 0 }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(slice.color))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = slice.label,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "$pct%",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = slice.color
                                )
                            }
                            Text(
                                text = slice.formattedValue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = PosColors.TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Thẻ biểu đồ cột so sánh doanh thu theo Bàn/Sân hoặc Phương thức thanh toán
 */
@Composable
fun GroupedBarChartCard(
    title: String,
    items: List<BarGroupItem>,
    primaryLabel: String,
    primaryColor: Color = PosColors.Blue,
    secondaryLabel: String? = null,
    secondaryColor: Color = PosColors.Emerald,
    modifier: Modifier = Modifier
) {
    val maxVal = items.maxOfOrNull { it.primaryValue + it.secondaryValue }?.coerceAtLeast(1.0) ?: 1.0
    SectionCard(
        title = title,
        icon = "📊",
        modifier = modifier,
        trailingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendDot(primaryLabel, primaryColor)
                if (!secondaryLabel.isNullOrBlank()) {
                    LegendDot(secondaryLabel, secondaryColor)
                }
            }
        }
    ) {
        if (items.isEmpty()) {
            Text("Chưa có dữ liệu phát sinh trong kỳ", fontSize = 12.5.sp, color = PosColors.TextMuted)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items.forEach { item ->
                    val total = item.primaryValue + item.secondaryValue
                    val primaryFraction = (item.primaryValue / maxVal).toFloat().coerceIn(0f, 1f)
                    val secondaryFraction = (item.secondaryValue / maxVal).toFloat().coerceIn(0f, 1f)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EntityNameText(
                                text = item.label,
                                compact = true,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = item.formattedTotal,
                                style = PosText.moneyValue,
                                color = if (total > 0) PosColors.Emerald else PosColors.TextMuted
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        ) {
                            if (primaryFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(primaryFraction)
                                        .background(primaryColor)
                                )
                            }
                            if (secondaryFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(
                                            (secondaryFraction / (1f - primaryFraction).coerceAtLeast(0.001f))
                                                .coerceIn(0f, 1f)
                                        )
                                        .background(secondaryColor)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 11.sp, color = PosColors.TextMuted)
    }
}
