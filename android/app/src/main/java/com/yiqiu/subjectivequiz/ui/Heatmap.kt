@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yiqiu.subjectivequiz.model.StudyActivity
import com.yiqiu.subjectivequiz.model.StudyDayStats
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Pure date/count logic for the calendar heatmap, kept separate so it can be unit tested. */
object StudyHeatmap {
    fun level(count: Int): Int = when {
        count <= 0 -> 0
        count < 5 -> 1
        count < 10 -> 2
        count < 20 -> 3
        else -> 4
    }

    fun dailyCounts(activities: List<StudyActivity>): Map<LocalDate, Int> = activities.groupBy { LocalDate.parse(it.day) }.mapValues { (_, items) -> items.sumOf { it.count.coerceAtLeast(0) } }

    /** Fixed 6x7 slots (Monday first) for one month; slots outside the month are null. */
    fun monthCells(year: Int, month: Int): List<LocalDate?> {
        val first = LocalDate.of(year, month, 1)
        val leading = first.dayOfWeek.value - 1
        val length = first.lengthOfMonth()
        return (0 until 42).map { index ->
            val day = index - leading + 1
            if (day in 1..length) first.withDayOfMonth(day) else null
        }
    }

    /** Total questions and active days inside one month. */
    fun monthSummary(counts: Map<LocalDate, Int>, year: Int, month: Int): Pair<Int, Int> {
        val days = counts.filterKeys { it.year == year && it.monthValue == month }
        return days.values.sum() to days.count { it.value > 0 }
    }

    /** Total questions, active days and the current streak ending today (or yesterday). */
    fun summary(counts: Map<LocalDate, Int>, today: LocalDate, days: Int = 366): Triple<Int, Int, Int> {
        val start = today.minusDays((days - 1).toLong())
        val inRange = counts.filterKeys { !it.isBefore(start) && !it.isAfter(today) }
        val total = inRange.values.sum()
        val activeDays = inRange.count { it.value > 0 }
        var streak = 0
        var cursor = if ((counts[today] ?: 0) > 0) today else today.minusDays(1)
        var guard = 0
        while ((counts[cursor] ?: 0) > 0 && guard++ < 4000) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return Triple(total, activeDays, streak)
    }
}

@Composable
fun ContributionHeatmap(breakdown: Map<LocalDate, StudyDayStats>, modifier: Modifier = Modifier) {
    var today by remember { mutableStateOf(LocalDate.now()) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) today = LocalDate.now() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(today) {
        val next = today.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        delay((next - System.currentTimeMillis()).coerceAtLeast(1000L))
        today = LocalDate.now()
    }
    val counts = remember(breakdown) { breakdown.mapValues { it.value.total } }
    val currentMonth = remember(today) { YearMonth.from(today) }
    var selected by rememberSaveable(currentMonth.toString(), stateSaver = Saver<YearMonth, String>(save = { it.toString() }, restore = { YearMonth.parse(it) })) { mutableStateOf(currentMonth) }
    var selectedDay by rememberSaveable(selected.toString(), stateSaver = Saver<LocalDate, String>(save = { it.toString() }, restore = { LocalDate.parse(it) })) { mutableStateOf(if (selected == currentMonth) today else selected.atDay(1)) }
    var picker by rememberSaveable { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < .4f
    val duration = LocalEffects.current.duration(AppMotion.state)
    val palette = listOf(scheme.surfaceVariant, lerp(scheme.surface, scheme.primaryContainer, .65f), scheme.primaryContainer,
        lerp(scheme.primaryContainer, scheme.primary, .55f), scheme.primary)
    val summary = remember(counts, today) { val recent = StudyHeatmap.summary(counts, today); Triple(counts.values.sum(), counts.count { it.value > 0 }, recent.third) }
    val cells = remember(selected) { StudyHeatmap.monthCells(selected.year, selected.monthValue) }
    val monthSummary = remember(counts, selected) { StudyHeatmap.monthSummary(counts, selected.year, selected.monthValue) }

    var monthTransition by remember { mutableStateOf(PageTransition.FADE) }
    if (picker) MonthPickerDialog(selected, currentMonth, onDismiss = { picker = false }, onPick = {
        monthTransition = if (it > selected) PageTransition.TAB_RIGHT else if (it < selected) PageTransition.TAB_LEFT else PageTransition.FADE
        selected = it; picker = false
    })

    Column(modifier.fillMaxWidth()) {
        Text("学习打卡", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "共 ${summary.first} 次学习 · 活跃 ${summary.second} 天 · 连续 ${summary.third} 天",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Surface(shape = RoundedCornerShape(18.dp), color = scheme.primary.copy(alpha = .07f)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            AppIconButton(Icons.Default.KeyboardArrowLeft, "上个月", { monthTransition = PageTransition.TAB_LEFT; selected = selected.minusMonths(1) }, iconSize = 22.dp)
            AppTextButton(onClick = { picker = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text("${selected.year}年${selected.monthValue}月", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            AppIconButton(Icons.Default.KeyboardArrowRight, "下个月", { monthTransition = PageTransition.TAB_RIGHT; selected = selected.plusMonths(1) }, enabled = selected < currentMonth, iconSize = 22.dp)
        }
        }
        Spacer(Modifier.height(12.dp))
        val monthEntered = breakdown.filterKeys { it.year == selected.year && it.monthValue == selected.monthValue }.values.sumOf { it.entered }
        val monthReviewed = breakdown.filterKeys { it.year == selected.year && it.monthValue == selected.monthValue }.values.sumOf { it.reviewed }
        Text("本月题目录入 $monthEntered · 复习 $monthReviewed · 活跃 ${monthSummary.second} 天", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val monthKnowledge = breakdown.filterKeys { it.year == selected.year && it.monthValue == selected.monthValue }.values
        Text("知识录入 ${monthKnowledge.sumOf { it.knowledgeEntered }} 条 · 复习 ${monthKnowledge.sumOf { it.knowledgeReviewed }} 次",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        PageEntrance(selected, transition = monthTransition) {
        Column {
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    val count = date?.let { counts[it] } ?: 0
                    val isToday = date == today
                    val isFuture = date != null && date.isAfter(today)
                    val isSelected = date != null && date == selectedDay
                    val background = when {
                        date == null -> palette[0].copy(alpha = if (dark) 0.35f else 0.45f)
                        isFuture -> Color.Transparent
                        else -> palette[StudyHeatmap.level(count)]
                    }
                    val textColor = when {
                        date == null -> Color.Transparent
                        count == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                        background.luminance() > .179f -> Color.Black
                        else -> Color.White
                    }
                    val outline by animateColorAsState(when {
                        isSelected -> if (StudyHeatmap.level(count) == 4) scheme.onPrimary else scheme.primary
                        isToday -> scheme.primary.copy(alpha = .60f)
                        else -> Color.Transparent
                    }, tween(duration), label = "打卡日期选择")
                    val cellScale by animateFloatAsState(
                        targetValue = if (isSelected && duration > 0) 1.06f else 1f,
                        animationSpec = if (duration == 0) snap() else AppMotion.snappySpring,
                        label = "打卡日期弹性"
                    )
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).padding(3.dp)
                            .graphicsLayer { scaleX = cellScale; scaleY = cellScale }
                            .clip(RoundedCornerShape(9.dp))
                            .background(background)
                            .border(2.dp, outline, RoundedCornerShape(9.dp))
                            .then(if (date != null && !isFuture) Modifier
                                .pressFeedback()
                                .semantics { contentDescription = "${date.year}年${date.monthValue}月${date.dayOfMonth}日，录入${breakdown[date]?.entered ?: 0}题，复习${breakdown[date]?.reviewed ?: 0}题，知识录入${breakdown[date]?.knowledgeEntered ?: 0}条，知识复习${breakdown[date]?.knowledgeReviewed ?: 0}次" }
                                .clickable(role = Role.Button, onClickLabel = "查看当天题目和知识学习统计") { selectedDay = date }
                            else Modifier),
                        contentAlignment = Alignment.Center
                    ) {
                        if (date != null) Text(
                            "${date.dayOfMonth}",
                            fontSize = 12.sp,
                            color = textColor.copy(alpha = if (isFuture) 0.4f else 1f),
                            fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
        }
        }
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.animation.Crossfade(selectedDay, animationSpec = tween(duration), label = "选中日期标题") { dayDate ->
                Text("${dayDate.year}年${dayDate.monthValue}月${dayDate.dayOfMonth}日", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
            val day = breakdown[selectedDay] ?: StudyDayStats()
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = 2,
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Triple("当天录入", day.entered, "题"), Triple("当天复习", day.reviewed, "题"),
                    Triple("知识录入", day.knowledgeEntered, "条"), Triple("知识复习", day.knowledgeReviewed, "次")).forEach { (label, value, unit) ->
                    val animValue by androidx.compose.animation.core.animateIntAsState(value, tween(duration), label = label)
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .48f), modifier = Modifier.weight(1f).widthIn(min = 112.dp)) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("$animValue $unit", style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Text("少", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(4.dp))
            palette.forEach { color ->
                Box(Modifier.padding(horizontal = 1.dp).size(10.dp).clip(RoundedCornerShape(2.dp)).background(color))
            }
            Spacer(Modifier.width(4.dp))
            Text("多", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MonthPickerDialog(initial: YearMonth, currentMonth: YearMonth, onDismiss: () -> Unit, onPick: (YearMonth) -> Unit) {
    var year by remember { mutableStateOf(initial.year) }
    ComfortAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { year-- }) { Icon(Icons.Default.KeyboardArrowLeft, "上一年") }
                Text("$year 年", modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                IconButton(onClick = { year++ }, enabled = year < currentMonth.year) { Icon(Icons.Default.KeyboardArrowRight, "下一年") }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..12).chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { month ->
                            val target = YearMonth.of(year, month)
                            val selected = target == initial
                            FilterChip(
                                selected = selected,
                                onClick = { if (!target.isAfter(currentMonth)) onPick(target) },
                                enabled = !target.isAfter(currentMonth),
                                label = { Text("$month 月", maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { AppButton(onClick = onDismiss) { Text("关闭") } }
    )
}
