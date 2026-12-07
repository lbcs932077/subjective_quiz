@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.yiqiu.subjectivequiz.ui

import androidx.compose.material.icons.filled.MoreVert

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.BackgroundPreset
import com.yiqiu.subjectivequiz.model.ProfileBackground
import kotlinx.coroutines.delay

object UiSpacing {
    val small = 8.dp
    val medium = 12.dp
    val page = 20.dp
    val section = 24.dp
    val cardRadius = 24.dp
}

/** Shared layout rhythm for the 2.8 visual pass. */
object AppLayout {
    val page = 20.dp
    val compactPage = 16.dp
    val card = 18.dp
    val gap = 12.dp
    val section = 24.dp
    val rowMin = 76.dp
}

/** A neutral backing keeps secondary actions readable over photo backgrounds. */
@Composable
internal fun appOutlinedButtonColors() = ButtonDefaults.outlinedButtonColors(
    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .94f),
    disabledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = .80f)
)

/** The primary editor action has its own fixed app-bar space in every editing state. */
enum class EditorSaveResult { SAVED, DRAFT_SAVED, CONFIRM_REQUIRED, FAILED;
    val completed: Boolean get() = this == SAVED || this == DRAFT_SAVED
}

@Composable
fun EditorTopBar(title: String, onBack: () -> Unit, onSave: () -> EditorSaveResult, onNext: (() -> Unit)? = null) =
    EditorTopBar(title, onBack, null, onSave, onNext)

@Composable
fun EditorTopBar(title: String, onBack: () -> Unit, onSync: (() -> Unit)?, onSave: () -> EditorSaveResult, onNext: (() -> Unit)? = null) {
    var feedback by remember { mutableStateOf<EditorSaveResult?>(null) }
    var saveAttempt by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    LaunchedEffect(saveAttempt) {
        if (saveAttempt > 0) { delay(1200); feedback = null }
    }
    AppTopBar(
        title = title,
        onBack = onBack,
        actions = {
            if (onNext != null) AppBarTextAction("下一题", onNext)
            if (onSync != null) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    AppBarIconAction(androidx.compose.material.icons.Icons.Filled.MoreVert, "知识操作菜单", { menu = true })
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("和知识库同步") }, onClick = { menu = false; onSync() })
                    }
                }
            }
            val savedNow = feedback == EditorSaveResult.SAVED || feedback == EditorSaveResult.DRAFT_SAVED
            val saveContainer by animateColorAsState(
                if (savedNow) LocalAppAccents.current.success else MaterialTheme.colorScheme.primary,
                tween(LocalEffects.current.duration(AppMotion.state)), label = "保存按钮底色"
            )
            AppButton(
                onClick = {
                    feedback = runCatching(onSave).getOrElse {
                        android.widget.Toast.makeText(context, "保存失败，请重试", android.widget.Toast.LENGTH_SHORT).show()
                        EditorSaveResult.FAILED
                    }
                    saveAttempt++
                },
                colors = ButtonDefaults.buttonColors(containerColor = saveContainer, contentColor = MaterialTheme.colorScheme.onPrimary),
                modifier = Modifier.heightIn(min = 44.dp).semantics {
                    stateDescription = when (feedback) {
                        EditorSaveResult.SAVED -> "已保存"
                        EditorSaveResult.DRAFT_SAVED -> "草稿已保存"
                        EditorSaveResult.FAILED -> "保存失败"
                        EditorSaveResult.CONFIRM_REQUIRED -> "等待确认共享更新"
                        null -> "保存"
                    }
                },
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                shape = AppButtonStyle.pillShape
            ) {
                Crossfade(targetState = savedNow,
                    animationSpec = tween(LocalEffects.current.duration(180)), label = "保存反馈", modifier = Modifier.size(18.dp)) { saved ->
                    Icon(if (saved) Icons.Default.Check else Icons.Default.Save, null, Modifier.size(18.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(if (savedNow) "已保存" else "保存", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
            }
        }
    )
}

/** A compact action keeps the original single-row header and the Save button in place. */
@Composable
internal fun EditorNextAction(label: String, hint: String, onClick: () -> Unit, enabled: Boolean = true) {
    TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(hint) } }, state = rememberTooltipState()) {
        AppBarIconAction(Icons.AutoMirrored.Filled.ArrowForward, label, onClick, enabled = enabled)
    }
}

/** Compatibility entry for localized glass surfaces. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(UiSpacing.cardRadius),
    colors: CardColors? = null,
    content: @Composable ColumnScope.() -> Unit
) = AppCard(modifier, CardRole.GLASS, shape, colors, content)

@Composable
fun SectionTitle(title: String, supporting: String? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.width(5.dp).height(if (supporting == null) 24.dp else 34.dp)
            .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary,
                MaterialTheme.colorScheme.tertiary)), RoundedCornerShape(50)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun EmptyMessage(message: String, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = .72f),
        border = BorderStroke(.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .42f))) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 22.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(4.dp).height(20.dp).background(
                MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50)))
            Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

internal fun palette(preset: BackgroundPreset, dark: Boolean): Pair<Color, Color> = when (preset) {
    BackgroundPreset.LAVENDER -> if (dark) Color(0xFF29223A) to Color(0xFF171421) else Color(0xFFEEE8FF) to Color(0xFFF8F6FF)
    BackgroundPreset.MINT -> if (dark) Color(0xFF16372F) to Color(0xFF10241F) else Color(0xFFDDF4EC) to Color(0xFFF7FCFA)
    BackgroundPreset.SUNRISE -> if (dark) Color(0xFF3C2C21) to Color(0xFF211A16) else Color(0xFFFFEBD9) to Color(0xFFFFFAF4)
    BackgroundPreset.DUSK -> if (dark) Color(0xFF1B2C45) to Color(0xFF111B2B) else Color(0xFFDDEAFF) to Color(0xFFF5F8FF)
}

@Composable
fun ProfileBackgroundLayer(background: ProfileBackground, modifier: Modifier = Modifier) {
    val dark = LocalDarkTheme.current
    Crossfade(background, modifier = modifier, animationSpec = tween(LocalEffects.current.duration(280)), label = "我的背景") { selected ->
        when (selected) {
            ProfileBackground.Default -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
            is ProfileBackground.Preset -> {
                val (top, bottom) = palette(selected.id, dark)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, bottom))))
            }
            is ProfileBackground.Image -> Box(Modifier.fillMaxSize()) {
                val bitmap = rememberLocalImage(selected.localPath, 1600)
                if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
                Box(Modifier.fillMaxSize().background(if (dark) Color.Black.copy(alpha = 0.38f) else Color.White.copy(alpha = 0.18f)))
            }
        }
    }
}

@Composable
fun BackgroundChooser(background: ProfileBackground, busy: Boolean, message: String, onSelect: (ProfileBackground) -> Unit, onPickImage: () -> Unit, onDismiss: () -> Unit) {
    val sheetHeight = LocalConfiguration.current.screenHeightDp.dp * 0.72f
    KnowledgeSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = sheetHeight).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = UiSpacing.page, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(UiSpacing.medium)) {
            SectionTitle("更换应用背景", "选择后所有页面立即预览；也可以从相册添加图片")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                item { BackgroundTile("默认", background == ProfileBackground.Default, null, !busy) { onSelect(ProfileBackground.Default) } }
                items(BackgroundPreset.entries) { preset ->
                    BackgroundTile(preset.label, background == ProfileBackground.Preset(preset), preset, !busy) { onSelect(ProfileBackground.Preset(preset)) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppButton(onClick = onPickImage, enabled = !busy, modifier = Modifier.weight(1f)) { Text("从相册选择背景") }
                AppOutlinedButton(onClick = { onSelect(ProfileBackground.Default) }, enabled = !busy) { Text("恢复默认") }
            }
            if (background is ProfileBackground.Image) Text("正在使用自选图片", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun BackgroundTile(label: String, selected: Boolean, preset: BackgroundPreset?, enabled: Boolean, onClick: () -> Unit) {
    val dark = LocalDarkTheme.current
    val target = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val border by animateColorAsState(target, tween(LocalEffects.current.duration(AppMotion.state)), label = "背景选中")
    Column(Modifier.width(108.dp).pressFeedback().clickable(enabled = enabled, onClickLabel = "选择$label 背景", onClick = onClick).semantics { contentDescription = "$label 背景${if (selected) "，已选择" else ""}" }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(16.dp))
            .background(if (preset == null) Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer.copy(alpha = .45f), MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = .35f))) else {
                val (top, bottom) = palette(preset, dark); Brush.verticalGradient(listOf(top, bottom))
            })
            .border(if (selected) 2.dp else 1.dp, border, RoundedCornerShape(16.dp))) {
            androidx.compose.animation.AnimatedVisibility(selected, Modifier.align(Alignment.Center)) {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary) {
                    Icon(Icons.Default.Check, null, Modifier.padding(4.dp).size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}
