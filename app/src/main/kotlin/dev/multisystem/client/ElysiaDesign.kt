package dev.multisystem.client

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp

/**
 * 设计系统契约。
 *
 * 页面只面向本文件声明的组件编程，具体渲染由当前 [UiStyle] 决定：
 * Material 3 走 `ElysiaMd3.kt`，COUI 走 `ElysiaCoui.kt`。
 * 两套实现互不引用对方的视觉资源，切换风格时页面结构保持不变。
 */

internal val LocalStyle = staticCompositionLocalOf { UiStyle.Material3 }
internal val LocalNight = staticCompositionLocalOf { false }
internal val LocalInk = staticCompositionLocalOf { Color.Unspecified }
internal val LocalMuted = staticCompositionLocalOf { Color.Unspecified }
internal val LocalError = staticCompositionLocalOf { Color(0xFFB3261E) }
internal val LocalAccent = staticCompositionLocalOf { Color(0xFF2196F3) }

/** 每个导航条目自带的不透明底色；转场缩放时不能露出下层页面。 */
internal val LocalPageBackground = staticCompositionLocalOf { Color.Black }

/**
 * 页面骨架交给正文的一帧布局信息。
 * [insets] 是 Scaffold 原始占位（用于 consumeWindowInsets）；
 * [content] 是内容真正要留出的空白，COUI 折叠顶栏会随滚动变化；
 * [scroll] 供沉浸式内容与折叠顶栏共享同一个滚动状态。
 */
internal class PageFrame(
    val insets: PaddingValues = PaddingValues(0.dp),
    val content: PaddingValues = PaddingValues(0.dp),
    val scroll: ScrollState = ScrollState(0),
)

internal val LocalPageFrame = staticCompositionLocalOf { PageFrame() }

/** 当前可见的底栏标签页；null 表示这是二级页面。 */
internal val LocalBottomTab = staticCompositionLocalOf<Int?> { null }

internal enum class CardTone { Neutral, Positive, Warning }

/**
 * Material Icons 的一组语义图标。列表行用 Outlined（次要、克制），
 * 底栏按 Material 3 规范在选中时切换为 Filled。
 */
internal object ElysiaIcons {
    val Home = Icons.Outlined.Home
    val Settings = Icons.Outlined.Settings
    val Device = Icons.Outlined.Smartphone
    val Tool = Icons.Outlined.Build
    val Storage = Icons.Outlined.Storage
    val Theme = Icons.Outlined.Palette
    val Log = Icons.Outlined.Receipt
    val Info = Icons.Outlined.Info
    val Security = Icons.Outlined.Shield
    val Guide = Icons.Outlined.MenuBook
    val Source = Icons.Outlined.Code
    val Add = Icons.Outlined.Add
    val Install = Icons.Outlined.Download
    val InstallSystem = Icons.Outlined.SystemUpdateAlt
    val Back = Icons.AutoMirrored.Outlined.ArrowBack
    val Chevron = Icons.AutoMirrored.Outlined.KeyboardArrowRight

    val HomeFilled = Icons.Filled.Home
    val SettingsFilled = Icons.Filled.Settings
}

// region 骨架

@Composable
internal fun ElysiaScaffold(
    title: String,
    showBack: Boolean,
    onBack: () -> Unit,
    tab: Int?,
    onTab: (Int) -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Scaffold(title, showBack, onBack, tab, onTab, content)
    }
}

/** 页面可滚动内容列，已避让系统栏与栏位。 */
@Composable
internal fun ElysiaContent(content: @Composable ColumnScope.() -> Unit) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Content(content)
    }
}

/** 多选一对话框；列表较长时由实现自行滚动。 */
@Composable
internal fun ElysiaChoiceDialog(
    visible: Boolean,
    title: String,
    values: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    Md3ChoiceDialog(visible, title, values, selected, onSelect, onDismiss)
}

// endregion

// region 容器

@Composable
internal fun ElysiaCard(tone: CardTone = CardTone.Neutral, content: @Composable ColumnScope.() -> Unit) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Card(tone, content)
    }
}

/**
 * 设置分组。Material 3 用分段卡片表现「同一组内相邻」，COUI 用 Group + Divider，
 * 因此行组件统一接收 [Shape]，只有 Material 3 会真正使用它。
 */
internal class ElysiaSectionScope {
    internal val items = mutableListOf<ElysiaSectionItem>()

    fun item(key: Any? = null, content: @Composable (Shape) -> Unit) {
        items += ElysiaSectionItem(key ?: items.size, content)
    }
}

internal class ElysiaSectionItem(val key: Any?, val content: @Composable (Shape) -> Unit)

@Composable
internal fun ElysiaSection(
    title: String? = null,
    footer: String? = null,
    content: ElysiaSectionScope.() -> Unit,
) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Section(title, footer, content)
    }
}

// endregion

// region 列表行

@Composable
internal fun ElysiaNavRow(
    title: String,
    summary: String,
    onClick: () -> Unit,
    icon: ImageVector = ElysiaIcons.Settings,
    shape: Shape = RectangleShape,
) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3NavRow(title, summary, onClick, icon, shape)
    }
}

/** 只展示值的设置行（无点击）。 */
@Composable
internal fun ElysiaInfoRow(title: String, value: String, shape: Shape = RectangleShape) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3InfoRow(title, value, shape)
    }
}

@Composable
internal fun ElysiaToggleRow(
    title: String,
    summary: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
    shape: Shape = RectangleShape,
) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3ToggleRow(title, summary, checked, enabled, onChange, shape)
    }
}

@Composable
internal fun ElysiaChoiceRow(title: String, selected: Boolean, onClick: () -> Unit, shape: Shape = RectangleShape) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3ChoiceRow(title, selected, onClick, shape)
    }
}

// endregion

// region 文本与标记

@Composable
internal fun ElysiaText(
    value: String,
    size: Int = 14,
    bold: Boolean = false,
    muted: Boolean = false,
    modifier: Modifier = Modifier,
    color: Color = if (muted) LocalMuted.current else LocalInk.current,
) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Text(value, size, bold, modifier, color)
    }
}

/** 段落级说明文字，自动对齐所在页面内容的左右边线。 */
@Composable
internal fun ElysiaNote(value: String, error: Boolean = false) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Note(value, error)
    }
}

/** 页面内的小节标题行，可带右侧计数等次要信息。 */
@Composable
internal fun ElysiaHeading(text: String, trailing: String? = null) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Heading(text, trailing)
    }
}

@Composable
internal fun ElysiaPill(label: String) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Pill(label)
    }
}

@Composable
internal fun ElysiaMetric(icon: ImageVector, label: String, value: String) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Metric(icon, label, value)
    }
}

// endregion

// region 操作控件

@Composable
internal fun ElysiaButton(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    primary: Boolean = true,
    fill: Boolean = false,
    modifier: Modifier = Modifier,
) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Button(label, onClick, enabled, primary, fill, modifier)
    }
}

/** 紧凑切换钮，用于模式、分段选择等窄场景。 */
@Composable
internal fun ElysiaChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Chip(label, selected, onClick, enabled, modifier)
    }
}

@Composable
internal fun ElysiaField(value: String, label: String, onValueChange: (String) -> Unit, number: Boolean = false) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Field(value, label, onValueChange, number)
    }
}

@Composable
internal fun ElysiaSwatch(value: Int, selected: Boolean, onClick: () -> Unit) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Swatch(value, selected, onClick)
    }
}

@Composable
internal fun ElysiaProgress(fraction: Float) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Progress(fraction)
    }
}

@Composable
internal fun ElysiaDivider() {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Divider()
    }
}

/** 常驻调用的确认框，内部自行管理进出场动画。 */
@Composable
internal fun ElysiaDialog(
    visible: Boolean,
    title: String?,
    message: String?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cancelLabel: String = "取消",
    confirmEnabled: Boolean = true,
    content: (@Composable () -> Unit)? = null,
) {
    when (LocalStyle.current) {
        UiStyle.Material3 -> Md3Dialog(visible, title, message, confirmLabel, cancelLabel, onConfirm, onDismiss,
            confirmEnabled, content)
    }
}

// endregion
