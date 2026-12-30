package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CategorySpend
import com.example.data.model.PeriodBarData
import com.example.ui.theme.LocalFinanceColors
import com.example.util.Formatters

@Composable
fun IncomeExpenseBarChart(
    data: List<PeriodBarData>,
    incomeLabel: String,
    expenseLabel: String,
    modifier: Modifier = Modifier
) {
    val finance = LocalFinanceColors.current
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val maxVal = remember(data) {
        data.maxOfOrNull { maxOf(it.incomePaise, it.expensePaise) }?.coerceAtLeast(100L) ?: 100L
    }
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(data) { started = true }
    val progress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 520),
        label = "bar_progress"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LegendDot(color = finance.income, label = incomeLabel)
            LegendDot(color = finance.expense, label = expenseLabel)
        }
        Spacer(modifier = Modifier.height(14.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(156.dp)
        ) {
            val w = size.width
            val h = size.height
            val slotCount = data.size.coerceAtLeast(1)
            val slotWidth = w / slotCount
            val barWidth = (slotWidth * 0.26f).coerceIn(8f, 26f)
            val gap = barWidth * 0.28f

            // Subtle horizontal grid lines
            for (i in 0..3) {
                val y = h * (i / 3f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.2f
                )
            }

            data.forEachIndexed { idx, item ->
                val centerX = slotWidth * idx + slotWidth / 2f
                val incHeight = (item.incomePaise.toFloat() / maxVal.toFloat()) * (h - 6f) * progress
                val expHeight = (item.expensePaise.toFloat() / maxVal.toFloat()) * (h - 6f) * progress

                if (incHeight > 0f) {
                    drawRoundRect(
                        color = finance.income,
                        topLeft = Offset(centerX - barWidth - gap / 2f, h - incHeight),
                        size = Size(barWidth, incHeight),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                }
                if (expHeight > 0f) {
                    drawRoundRect(
                        color = finance.expense,
                        topLeft = Offset(centerX + gap / 2f, h - expHeight),
                        size = Size(barWidth, expHeight),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            data.forEach { item ->
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = finance.mutedText,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun CategoryDonutChart(
    items: List<CategorySpend>,
    totalExpensePaise: Long,
    isHindi: Boolean,
    centerSubtitle: String,
    modifier: Modifier = Modifier
) {
    val finance = LocalFinanceColors.current
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(items) { started = true }
    val sweepAnim by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 600),
        label = "donut_sweep"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier.size(132.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 22.dp.toPx()
                val diameter = minOf(size.width, size.height) - strokeWidth
                val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val arcSize = Size(diameter, diameter)

                if (items.isEmpty() || totalExpensePaise <= 0L) {
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                    )
                } else {
                    var startAngle = -90f
                    items.take(6).forEach { spend ->
                        val sweep = (spend.totalPaise.toFloat() / totalExpensePaise.toFloat()) * 360f * sweepAnim
                        drawArc(
                            color = Color(spend.category.colorHex),
                            startAngle = startAngle,
                            sweepAngle = (sweep - 2f).coerceAtLeast(1f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                        )
                        startAngle += sweep
                    }
                    val shown = items.take(6).sumOf { it.totalPaise }
                    val rest = totalExpensePaise - shown
                    if (rest > 0L) {
                        val sweep = (rest.toFloat() / totalExpensePaise.toFloat()) * 360f * sweepAnim
                        drawArc(
                            color = trackColor,
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = Formatters.formatCompactInr(totalExpensePaise),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = centerSubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = finance.mutedText
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.take(5).forEach { spend ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(spend.category.colorHex))
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isHindi) spend.category.nameHi else spend.category.nameEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${String.format("%.0f%%", spend.percentage)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = finance.mutedText
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = LocalFinanceColors.current.mutedText
        )
    }
}
