package dev.multisystem.client


import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/*
 * Material 3 实现，页面语言对齐 M3 Expressive 设置页：
 * surfaceContainer 页面底色、折叠大标题、分段卡片（首尾 16dp、中间 5dp 圆角 + 2dp 间隙）、
 * surfaceBright 行容器、标题 titleSmall + primary。
 */

private val navTabs = listOf("首页" to ElysiaIcons.Home, "设置" to ElysiaIcons.Settings)
private val SectionCorner = 16.dp
private val SectionJoin = 5.dp
private val SectionGap = 2.dp

/** 由 Material 3 色板派生 COUI 色板：凝光材质用当前主题强调色，表面层级仍走库预设。 */
private fun couiFromMd3(scheme: ColorScheme, night: Boolean): CouiColorScheme {
    val base = if (night) CouiPresets.Dark else CouiPresets.Light
    return base.copy(
        accent = scheme.primary,
        onAccent = scheme.onPrimary,
        accentOnSurface = scheme.primary,
        checkboxAccent = scheme.primary,
        menuCheckboxAccent = scheme.primary,
        background = scheme.surfaceContainer,
        surface = scheme.surfaceContainer,
        container = scheme.surfaceContainerHigh,
        card = scheme.surfaceContainerHigh,
    )
}

/**
 * Material 3 风格复用 COUI 的页面骨架：折叠凝光顶栏 + 悬浮玻璃底栏，
 * 用库自带色板保证材质表现与原版一致；差异体现在正文里的 M3 组件。
 */
@Composable
internal fun Md3Scaffold(
    title: String,
    showBack: Boolean,
    onBack: () -> Unit,
    tab: Int?,
    onTab: (Int) -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    // 只下发明暗状态，让 COUI 材质跟随应用主题；色板仍用库预设，材质表现最接近原版。
    CompositionLocalProvider(
        com.itos.coui.theme.LocalCouiDarkTheme provides LocalNight.current,
    ) {
        CouiScaffold(title, showBack, onBack, tab, onTab,
            couiFromMd3(MaterialTheme.colorScheme, LocalNight.current),
            Color.Transparent, content)
    }
}

@Composable
internal fun Md3Content(content: @Composable ColumnScope.() -> Unit) {
    val frame = LocalPageFrame.current
    Column(Modifier.fillMaxSize()
        .consumeWindowInsets(frame.insets)
        .verticalScroll(rememberScrollState())
        .padding(frame.content)
        .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 56.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
internal fun Md3Card(tone: CardTone, content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val night = LocalNight.current
    val container = when (tone) {
        CardTone.Neutral -> scheme.surfaceBright
        CardTone.Positive -> scheme.primaryContainer
        CardTone.Warning -> scheme.errorContainer
    }
    val ink = when (tone) {
        CardTone.Neutral -> scheme.onSurface
        CardTone.Positive -> scheme.onPrimaryContainer
        CardTone.Warning -> scheme.onErrorContainer
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SectionCorner),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = ink),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        CompositionLocalProvider(LocalInk provides ink, LocalMuted provides ink.copy(alpha = 0.70f),
            LocalNight provides night) {
            Column(Modifier.fillMaxWidth().padding(16.dp), content = content)
        }
    }
}

@Composable
internal fun Md3Section(title: String?, footer: String?, content: ElysiaSectionScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val items = ElysiaSectionScope().apply(content).items
    if (items.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        if (!title.isNullOrEmpty()) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = scheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 8.dp))
        }
        items.forEachIndexed { index, item ->
            key(item.key) {
                val topRadius = if (index == 0) SectionCorner else SectionJoin
                val bottomRadius = if (index == items.lastIndex) SectionCorner else SectionJoin
                val shape = remember(topRadius, bottomRadius) {
                    RoundedCornerShape(topRadius, topRadius, bottomRadius, bottomRadius)
                }
                Column(Modifier.padding(top = if (index == 0) 0.dp else SectionGap)) {
                    item.content(shape)
                }
            }
        }
        if (!footer.isNullOrEmpty()) {
            Text(footer, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp))
        }
    }
}

/** 分段行容器：整行可点，按下时轻微缩放，形状保持分段圆角。 */
@Composable
private fun Md3SegmentSurface(
    shape: Shape,
    enabled: Boolean,
    onClick: (() -> Unit)?,
    interactionSource: MutableInteractionSource,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.985f else 1f, label = "segment_press")
    Surface(
        modifier = Modifier.fillMaxWidth()
            .scale(scale)
            .clip(shape),
        shape = shape,
        color = scheme.surfaceBright,
        contentColor = scheme.onSurface,
    ) {
        Box(Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
internal fun Md3NavRow(title: String, summary: String, onClick: () -> Unit, icon: ImageVector, shape: Shape) {
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    Md3SegmentSurface(shape, true, onClick, source) {
        ListItem(
            headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
            supportingContent = summary.takeIf { it.isNotEmpty() }?.let {
                { Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant) }
            },
            leadingContent = {
                Icon(icon, contentDescription = null, tint = scheme.onSurfaceVariant)
            },
            trailingContent = {
                Icon(ElysiaIcons.Chevron, contentDescription = null, tint = scheme.onSurfaceVariant)
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(interactionSource = source, indication = null, onClick = onClick),
        )
    }
}

/** 只展示值的分段行，对应参考实现的 title/description 双行布局。 */
@Composable
internal fun Md3InfoRow(title: String, value: String, shape: Shape) {
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    Md3SegmentSurface(shape, false, null, source) {
        ListItem(
            headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
            supportingContent = {
                Text(value, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

@Composable
internal fun Md3ToggleRow(title: String, summary: String, checked: Boolean, enabled: Boolean,
                          onChange: (Boolean) -> Unit, shape: Shape) {
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    Md3SegmentSurface(shape, enabled, { onChange(!checked) }, source) {
        ListItem(
            headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
            supportingContent = {
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            },
            trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.toggleable(value = checked, enabled = enabled,
                interactionSource = source, indication = null, role = Role.Switch) { onChange(it) },
        )
    }
}

@Composable
internal fun Md3ChoiceRow(title: String, selected: Boolean, onClick: () -> Unit, shape: Shape) {
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val container = if (selected) scheme.primaryContainer else scheme.surfaceBright
    val ink = if (selected) scheme.onPrimaryContainer else scheme.onSurface
    Surface(modifier = Modifier.fillMaxWidth().clip(shape), shape = shape, color = container,
        contentColor = ink) {
        ListItem(
            headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
            trailingContent = { RadioButton(selected = selected, onClick = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent, contentColor = ink),
            modifier = Modifier.selectable(selected = selected, interactionSource = source,
                indication = null, role = Role.RadioButton, onClick = onClick),
        )
    }
}

@Composable
internal fun Md3Text(value: String, size: Int, bold: Boolean, modifier: Modifier, color: Color) {
    val typography = MaterialTheme.typography
    val base = when {
        size >= 24 -> typography.headlineSmall
        size >= 20 -> typography.titleLarge
        size >= 17 -> typography.titleMedium
        size >= 15 -> typography.bodyLarge
        size >= 13 -> typography.bodyMedium
        else -> typography.bodySmall
    }
    Text(value, modifier = modifier, color = color,
        style = if (bold) base.copy(fontWeight = FontWeight.SemiBold) else base)
}

@Composable
internal fun Md3Note(value: String, error: Boolean) {
    Text(value, style = MaterialTheme.typography.bodyMedium,
        color = if (error) LocalError.current else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp))
}

@Composable
internal fun Md3Heading(text: String, trailing: String?) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface,
            modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun Md3Pill(label: String) {
    val accent = LocalAccent.current
    Surface(shape = RoundedCornerShape(8.dp), color = accent.copy(alpha = 0.14f), contentColor = accent) {
        Text(label, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
internal fun Md3Metric(icon: ImageVector, label: String, value: String) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
        }
    }
}

@Composable
internal fun Md3Button(label: String, onClick: () -> Unit, enabled: Boolean, primary: Boolean,
                       fill: Boolean, modifier: Modifier) {
    val width = if (fill) Modifier.fillMaxWidth() else Modifier
    if (primary) {
        Button(onClick = onClick, enabled = enabled, modifier = modifier.then(width)) { Text(label) }
    } else {
        FilledTonalButton(onClick = onClick, enabled = enabled, modifier = modifier.then(width)) { Text(label) }
    }
}

@Composable
internal fun Md3Chip(label: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean, modifier: Modifier) {
    FilterChip(selected = selected, onClick = onClick, enabled = enabled, label = { Text(label) },
        modifier = modifier.fillMaxWidth())
}

@Composable
internal fun Md3Field(value: String, label: String, onValueChange: (String) -> Unit, number: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(SectionCorner),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
            autoCorrectEnabled = false,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun Md3Swatch(value: Int, selected: Boolean, onClick: () -> Unit) {
    val color = Color(value)
    val foreground = if (color.luminance() > 0.45f) Color.Black else Color.White
    Box(Modifier.size(40.dp).clip(CircleShape).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        if (selected) Text("✓", color = foreground, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
internal fun Md3Progress(fraction: Float) {
    if (fraction < 0f) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
internal fun Md3Divider() {
    HorizontalDivider(Modifier.padding(start = 16.dp))
}

/** 选择框对齐参考实现的 SelectionDialog：居中标题、分段选项行、右对齐操作。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Md3ChoiceDialog(visible: Boolean, title: String, values: List<String>, selected: Int,
                             onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    if (!visible || values.isEmpty()) return
    var pending by remember(selected, values) { mutableIntStateOf(selected.coerceIn(values.indices)) }
    val shapes = remember(values.size) {
        List(values.size) { index ->
            val top = if (index == 0) SectionCorner else SectionJoin
            val bottom = if (index == values.lastIndex) SectionCorner else SectionJoin
            RoundedCornerShape(top, top, bottom, bottom)
        }
    }
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.sizeIn(minWidth = 280.dp, maxWidth = 560.dp).padding(horizontal = 32.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(24.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)
                        .padding(top = 16.dp).selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    items(values.size, key = { it }) { index ->
                        val isSelected = pending == index
                        Surface(shape = shapes[index],
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceBright,
                            modifier = Modifier.fillMaxWidth().selectable(selected = isSelected,
                                role = Role.RadioButton, onClick = { pending = index })) {
                            ListItem(
                                headlineContent = { Text(values[index], style = MaterialTheme.typography.titleMedium) },
                                leadingContent = { RadioButton(selected = isSelected, onClick = null) },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    TextButton(onClick = { onSelect(pending); onDismiss() }) { Text("确定") }
                }
            }
        }
    }
}

/** 对话框架对齐参考实现的设置选择框：surfaceContainerHigh 面板、extraLarge 圆角、居中标题、右对齐操作。 */
@Composable
internal fun Md3Dialog(visible: Boolean, title: String?, message: String?, confirmLabel: String,
                       cancelLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit,
                       confirmEnabled: Boolean = true, content: (@Composable () -> Unit)? = null) {
    if (!visible) return
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.sizeIn(minWidth = 280.dp, maxWidth = 560.dp).padding(horizontal = 32.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(24.dp)) {
                if (title != null) {
                    Text(title, style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
                if (message != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(message, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth())
                }
                if (content != null) {
                    Spacer(Modifier.height(12.dp))
                    content()
                }
                Row(Modifier.fillMaxWidth().padding(top = 20.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) { Text(cancelLabel) }
                    TextButton(onClick = onConfirm, enabled = confirmEnabled) { Text(confirmLabel) }
                }
            }
        }
    }
}
