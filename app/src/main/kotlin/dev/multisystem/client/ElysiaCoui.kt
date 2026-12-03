package dev.multisystem.client

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog as CouiDialog
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiRule
import com.itos.coui.layout.Group as CouiGroup
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.layout.Scaffold as CouiScaffoldRoot
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar as CouiNavigationBar
import com.itos.coui.radiobutton.RadioButton as CouiRadioButton
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
import com.itos.coui.switch.Switch as CouiSwitch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.LargeTopAppBar as CouiLargeTopAppBar

/**
 * COUI 实现遵循库自带 demo 的装配方式：
 * 折叠大标题顶栏 + `couiVerticalScroll` 正文 + 浮动底栏，
 * 内容 padding 落在滚动容器内部，正文才能滑到栏位下方触发凝光模糊。
 */

private val couiCardShape = CouiShape(24.dp, 3f)

@Composable
private fun couiLabel(
    text: String,
    kind: CouiTextKind,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign? = null,
) {
    val base = rememberCouiTextStyle(kind)
    val resolved = color.takeOrElse { CouiTheme.colorScheme.onSurface }
    val styled = if (textAlign != null) base.copy(color = resolved, textAlign = textAlign)
    else base.copy(color = resolved)
    BasicText(text, modifier, style = styled, maxLines = maxLines)
}

@Composable
internal fun CouiScaffold(
    title: String,
    showBack: Boolean,
    onBack: () -> Unit,
    tab: Int?,
    onTab: (Int) -> Unit,
    palette: CouiColorScheme? = null,
    paletteTint: Color = Color.Transparent,
    content: @Composable (PaddingValues) -> Unit,
) {
    val night = CouiTheme.isDark
    val scheme = palette ?: CouiTheme.colorScheme
    val scrollState = rememberScrollState()
    val behavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        canScroll = { scrollState.maxValue > 0 })
    val density = LocalDensity.current
    val renderer = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { CouiFloatingRenderer() }.getOrNull()
        } else null
    }
    val ime = if (LocalWindowInfo.current.isWindowFocused) Modifier.imePadding() else Modifier

    CouiScaffoldRoot(
        modifier = Modifier.fillMaxSize().then(ime).nestedScroll(behavior.nestedScrollConnection),
        containerColor = scheme.background,
        topBar = {
            val bar = @Composable {
            CouiLargeTopAppBar(
                title = {
                    // 槽位样式来自折叠顶栏：展开为大标题，收起为紧凑标题。
                    BasicText(title, style = LocalCouiTextStyle.current,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    if (showBack) CouiBackButton(night, scheme.onSurface, onBack)
                },
                scrollBehavior = behavior,
                dark = night,
                // 展开态要同时容纳 44dp 导航按钮与 26sp 大标题，高度不足会重叠。
                expandedHeight = 104.dp,
                collapsedHeight = 52.dp,
                expandedTitleStyle = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
                collapsedTitleStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                colors = CouiTopAppBarDefaults.colors(titleColor = scheme.onSurface, dark = night),
            )
            }
            if (palette != null) CouiTheme(darkTheme = night, colorScheme = palette,
                materialTint = paletteTint) { bar() } else bar()
        },
        bottomBar = {
            if (tab != null) {
                val bar = @Composable {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && renderer != null) {
                    CouiNavigationBar(
                        renderer = renderer,
                        items = listOf(
                            CouiNavigationItem("首页", ElysiaIcons.Home, ElysiaIcons.HomeFilled),
                            CouiNavigationItem("设置", ElysiaIcons.Settings, ElysiaIcons.SettingsFilled),
                        ),
                        selectedIndex = tab,
                        onSelection = onTab,
                        dark = night,
                    )
                } else {
                    CouiFallbackBottomBar(tab, onTab, night)
                }
                }
                if (palette != null) CouiTheme(darkTheme = night, colorScheme = palette,
                materialTint = paletteTint) { bar() } else bar()
            }
        },
    ) { innerPadding ->
        val contentPadding = remember(behavior.state, innerPadding, density) {
            behavior.state.contentPadding(innerPadding, density)
        }
        val frame = remember(innerPadding, contentPadding, scrollState) {
            PageFrame(insets = innerPadding, content = contentPadding, scroll = scrollState)
        }
        CompositionLocalProvider(LocalPageFrame provides frame, LocalBottomTab provides tab) {
            content(innerPadding)
        }
    }
}

@Composable
private fun CouiBackButton(night: Boolean, tint: Color, onBack: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(Modifier.size(44.dp).clip(CouiCapsuleShape)
        .couiButtonFeedback(night, source, true)
        .clickable(source, null, true, role = Role.Button, onClick = onBack),
        contentAlignment = Alignment.Center) {
        Icon(ElysiaIcons.Back, contentDescription = "返回", tint = tint)
    }
}

/** 34 以下没有浮动材质底栏，回退为同一配色的胶囊底栏。 */
@Composable
private fun CouiFallbackBottomBar(tab: Int, onTab: (Int) -> Unit, night: Boolean) {
    val scheme = CouiTheme.colorScheme
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.Center) {
        Row(Modifier.widthIn(max = 216.dp).fillMaxWidth().padding(horizontal = 16.dp)
            .height(52.dp).clip(CouiCapsuleShape).background(scheme.card),
            verticalAlignment = Alignment.CenterVertically) {
            listOf("首页" to ElysiaIcons.Home, "设置" to ElysiaIcons.Settings)
                .forEachIndexed { index, (label, icon) ->
                    val selected = tab == index
                    val source = remember(index) { MutableInteractionSource() }
                    val tint = if (selected) scheme.accent else scheme.onSurface.copy(alpha = 0.6f)
                    Column(Modifier.weight(1f).fillMaxHeight().clip(CouiCapsuleShape)
                        .background(if (selected) scheme.accent.copy(alpha = if (night) 0.24f else 0.12f)
                        else Color.Transparent)
                        .couiButtonFeedback(night, source, true)
                        .clickable(source, null, true, role = Role.Tab, onClick = { onTab(index) }),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(icon, contentDescription = label, tint = tint,
                            modifier = Modifier.size(20.dp))
                        Spacer(Modifier.height(2.dp))
                        couiLabel(label, CouiTextKind.GroupFooter, tint, maxLines = 1)
                    }
                }
        }
    }
}

@Composable
internal fun CouiContent(content: @Composable ColumnScope.() -> Unit) {
    val frame = LocalPageFrame.current
    val overscroll = rememberCouiOverscrollEffect()
    Column(Modifier.fillMaxSize()
        .consumeWindowInsets(frame.insets)
        .couiVerticalScroll(frame.scroll, overscrollEffect = overscroll)
        .padding(frame.content)
        .padding(bottom = 40.dp), content = content)
}
