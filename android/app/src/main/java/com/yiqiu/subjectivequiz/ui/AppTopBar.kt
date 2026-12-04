@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.yiqiu.subjectivequiz.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The wallpaper remains continuous behind every page header, including when scrolled. */
@Composable
internal fun appTopBarColors() = TopAppBarDefaults.topAppBarColors(
    containerColor = Color.Transparent,
    scrolledContainerColor = Color.Transparent,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
    actionIconContentColor = MaterialTheme.colorScheme.onSurface
)

@Composable
internal fun AppTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    backLabel: String = "返回",
    backIcon: ImageVector = Icons.AutoMirrored.Filled.ArrowBack,
    backEnabled: Boolean = true,
    titleStyle: TextStyle = MaterialTheme.typography.titleLarge,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = { Text(title, style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = appTopBarColors(),
        navigationIcon = {
            if (onBack != null) AppBarIconAction(backIcon, backLabel, onBack, enabled = backEnabled,
                modifier = Modifier.padding(start = 4.dp))
        },
        actions = {
            Row(Modifier.padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    )
}

/** Only the button gets a thin glass surface; the title and the rest of the row stay clear. */
@Composable
internal fun AppBarIconAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    destructive: Boolean = false,
    activeTint: Color? = null
) {
    val scheme = MaterialTheme.colorScheme
    val effects = LocalEffects.current
    val interaction = remember { MutableInteractionSource() }
    val animSpec = if (effects.duration(AppMotion.state) == 0) snap<Color>() else tween(AppMotion.state)
    val bgTint by animateColorAsState(
        when {
            destructive -> scheme.errorContainer.copy(alpha = .72f)
            active && activeTint != null -> activeTint.copy(alpha = .18f)
            active -> scheme.primaryContainer.copy(alpha = .86f)
            else -> scheme.surface.copy(alpha = .88f)
        }, animSpec, label = "顶栏图标底色"
    )
    val fgTint by animateColorAsState(
        when {
            !enabled -> scheme.onSurfaceVariant.copy(alpha = .38f)
            destructive -> scheme.error
            active && activeTint != null -> activeTint
            active -> scheme.onPrimaryContainer
            else -> scheme.onSurface
        }, animSpec, label = "顶栏图标前景色"
    )
    IconButton(onClick = onClick, enabled = enabled,
        interactionSource = interaction,
        modifier = modifier.size(48.dp).buttonMotion(interaction, enabled).liquidGlass(RoundedCornerShape(16.dp), bgTint, 1.dp),
        colors = IconButtonDefaults.iconButtonColors(contentColor = fgTint)) {
        Icon(icon, label, Modifier.size(21.dp))
    }
}

@Composable
internal fun AppBarTextAction(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    primary: Boolean = false,
    destructive: Boolean = false,
    icon: ImageVector? = null,
    accent: Color? = null
) {
    val shape = RoundedCornerShape(16.dp)
    val content: @Composable RowScope.() -> Unit = {
        if (icon != null) { Icon(icon, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
    }
    if (primary) AppButton(onClick, enabled = enabled, shape = shape,
        colors = if (accent != null) ButtonDefaults.buttonColors(
            containerColor = accent,
            contentColor = if (accent.luminance() > .52f) Color(0xFF1F160A) else Color.White
        ) else ButtonDefaults.buttonColors(),
        modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), content = content)
    else AppOutlinedButton(onClick, enabled = enabled, shape = shape,
        modifier = Modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .94f),
            contentColor = accent ?: if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 10.dp), content = content)
}
