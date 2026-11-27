package dev.multisystem.client

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur as blurContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import android.os.Build
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlinx.serialization.Serializable
import com.materialkolor.rememberDynamicColorScheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.kyant.capsule.ContinuousCapsule
import com.kyant.capsule.ContinuousRoundedRectangle
import top.yukonga.miuix.kmp.basic.Button as MButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MButtonDefaults
import top.yukonga.miuix.kmp.basic.SwitchDefaults
import top.yukonga.miuix.kmp.basic.Icon as MIcon
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator as MProgress
import top.yukonga.miuix.kmp.basic.Text as MText
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDarkColors
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColors
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Serializable
internal sealed interface Page : NavKey {
    @Serializable data object Main : Page
    @Serializable data object Theme : Page
    @Serializable data object About : Page
    @Serializable data object Import : Page
    @Serializable data object Sources : Page
    @Serializable data object CompatibilityFlash : Page
}

private val LocalInk = staticCompositionLocalOf { Color.Black }
private val LocalMuted = staticCompositionLocalOf { Color.Gray }
private val LocalNight = staticCompositionLocalOf { false }
private val LocalGlassTransparency = staticCompositionLocalOf { 82 }
private val LocalBottomBarVisible = staticCompositionLocalOf { false }
// Chrome samples background + current page content, from outside that layer. Content glass normally samples
// only the background; page overlays instead sample the underlying Main entry, never a layer containing themselves.
private val LocalChromeBackdrop = staticCompositionLocalOf<Backdrop?> { null }
private val LocalContentBackdrop = staticCompositionLocalOf<Backdrop?> { null }
// Miuix's own blur engine uses a distinct Backdrop type, so the Miuix style needs its own layer.
private val LocalUiStyle = staticCompositionLocalOf { UiStyle.Liquid }
/** True when the user has set a photo background, i.e. glass has something real to refract. */
private val LocalHasBackdropImage = staticCompositionLocalOf { false }
private enum class CardTone { Normal, Ready, Warning }

/** Stable no-op shadow so `drawBackdrop` never rebuilds its node on an unrelated recomposition. */
private val NoShadow: () -> Shadow? = { null }
private val NoHighlight: () -> Highlight? = { null }
private const val GLASS_TWEEN = 280

@Composable
internal fun ElysiaApp(model: ManagerViewModel, onFiles: () -> Unit,
                       onSelectionReady: (() -> Unit) -> Unit, onOpenUrl: (String) -> Unit, onJoinGroup: () -> Unit,
                       onPickBackground: () -> Unit = {}) {
    val stack = rememberNavBackStack<Page>(Page.Main)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    fun push(page: Page) { if (page !in stack) stack.add(page) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    SideEffect { onSelectionReady { while (stack.size > 1) stack.removeAt(stack.lastIndex); tab = 0 } }
    val page = stack.last()
    val title = when (page) {
        Page.CompatibilityFlash -> "备份并刷入引导分区"
        Page.Theme -> "主题设置"
        Page.About -> "关于"
        Page.Import -> "添加镜像"
        Page.Sources -> "开源项目"
        else -> "Elysia 多系统工具箱"
    }
    ElysiaTheme(model) {
        val swipe = if (LocalLayoutDirection.current == LayoutDirection.Rtl) NavSwipeDirection.RightToLeft else NavSwipeDirection.LeftToRight
        val mainBackdrop = rememberLayerBackdrop { drawContent() }
        val mainBlur by animateDpAsState(
            if (Page.About in stack || Page.Import in stack) 2.dp else 0.dp,
            animationSpec = tween(GLASS_TWEEN, easing = FastOutSlowInEasing), label = "MainUnderlayBlur")
        AppScaffold(title, page != Page.Main, { if (page != Page.CompatibilityFlash || !model.busy) back() },
            if (page == Page.Main) tab else null, { tab = it },
            model.glassBlur, model.glassRefraction, model.glassTransparency, model.backgroundUri,
            overlay = { ConfirmationDialog(model) }) { padding, backgroundImage ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                NavDisplay(backStack = stack, modifier = Modifier.fillMaxSize(), onBack = ::back,
                    transition = NavTransitions.MiuixDefault,
                    // No opaque backdropColor: NavDisplay would paint a solid sheet over the background image for
                    // the whole page area, which is why only the chrome strips showed the picture.
                    effects = NavDisplayEffects(blockInputDuringTransition = true, backdropColor = Color.Transparent)) {
                    entry<Page.Main> {
                        BackHandler(enabled = page == Page.Main && tab != 0) { tab = 0 }
                        // Record the existing tab, including its background and scroll position, not a second copy.
                        // Keep root-page insets unchanged when the foreground route hides the navigation bar.
                        CompositionLocalProvider(LocalBottomBarVisible provides true) {
                            // Blur only the underlay, inside its recording, so both the page gaps and the glass
                            // cards see the same subtle softness while foreground labels and controls stay sharp.
                            Box(Modifier.fillMaxSize().layerBackdrop(mainBackdrop).blurContent(mainBlur)
                                .then(if (page != Page.Main) Modifier.clearAndSetSemantics { } else Modifier)) {
                                AppBackground(backgroundImage)
                                AnimatedContent(targetState = tab to model.mode, transitionSpec = {
                                    val direction = if (targetState.first >= initialState.first) 1 else -1
                                    (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { direction * it / 6 } +
                                        fadeIn(tween(220))) togetherWith
                                        (slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { -direction * it / 6 } +
                                            fadeOut(tween(180)))
                                }, label = "MainTabs") { selected ->
                                    if (selected.first == 0 && selected.second == ManagerMode.Compatibility) {
                                        CompatibilityPage(model) {
                                            model.resetCompatibilityFlash()
                                            push(Page.CompatibilityFlash)
                                            model.startCompatibilityFlash()
                                        }
                                    }
                                    else if (selected.first == 0) HomePage(model) { push(Page.Import) }
                                    else SettingsPage(model, { push(Page.Theme) }, { push(Page.About) }, onPickBackground)
                                }
                            }
                        }
                    }
                    entry<Page.Theme>(swipeDismiss = swipe) { ThemePage(model) }
                    entry<Page.About>(transition = GlassPageTransition, swipeDismiss = swipe) {
                        GlassPageOverlay(mainBackdrop) {
                            AboutPage(onOpenUrl, onJoinGroup, { push(Page.Sources) })
                        }
                    }
                    entry<Page.Import>(transition = GlassPageTransition, swipeDismiss = swipe) {
                        GlassPageOverlay(mainBackdrop) { ImportPage(model, onFiles) }
                    }
                    entry<Page.Sources>(swipeDismiss = swipe) { SourcePage(onOpenUrl) }
                    entry<Page.CompatibilityFlash>(swipeDismiss = swipe) {
                        CompatibilityFlashPage(model) {
                            model.resetCompatibilityFlash()
                            while (stack.size > 1) stack.removeAt(stack.lastIndex)
                            tab = 0
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassPageOverlay(backdrop: Backdrop, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        // Keep the whole route transparent, including the space outside its cards. The underlying page remains
        // visible in place; the separate recording only supplies card refraction without sampling the overlay itself.
        CompositionLocalProvider(LocalContentBackdrop provides backdrop, content = content)
    }
}

@Composable
private fun ElysiaTheme(model: ManagerViewModel, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val night = model.themeMode == 2 || model.themeMode == 3 || (model.themeMode == 0 && systemDark)
    val amoled = model.themeMode == 3
    val context = LocalContext.current
    // Monet / Material You: Android 12+ derives the whole palette from the user's wallpaper. We read the system's
    // own Monet seed (system_accent1_100 is the source colour the platform generated its palette from) and feed it
    // to MaterialKolor, which then produces the complete tonal set. Selecting a manual colour opts out.
    val monetSeedRaw = monetSeeds(context)
    val monetSeed = if (model.useMonet) monetSeedRaw else null
    val seed = monetSeed ?: Color(model.accent)
    val primary = if (night) lerp(seed, Color.White, 0.3f) else seed
    val onPrimary = if (primary.luminance() > 0.45f) Color.Black else Color.White
    SideEffect {
        (context as? android.app.Activity)?.window?.let { window ->
            WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = !night
                isAppearanceLightNavigationBars = !night
            }
        }
    }
    val materialColors = rememberDynamicColorScheme(seedColor = seed, isDark = night, isAmoled = amoled,
        style = PaletteStyle.Vibrant, specVersion = ColorSpec.SpecVersion.SPEC_2025)
    // When Monet is active the Miuix surfaces follow the generated tonal roles instead of a fixed grey, so cards,
    // dialogs and preference rows all pick up the wallpaper's hue.
    val monetOn = monetSeed != null
    val lightSurface = if (monetOn) withLuminance(materialColors.surface, 0.965f) else Color.White
    val lightContainer = if (monetOn) withLuminance(materialColors.surfaceContainerLow, 0.935f)
        else Color(0xfff4f4f4)
    val darkSurface = if (amoled) Color.Black else if (monetOn) withLuminance(materialColors.surface, 0.075f)
        else Color(0xff121212)
    val darkContainer = if (amoled) Color(0xff101010)
        else if (monetOn) withLuminance(materialColors.surfaceContainer, 0.135f) else Color(0xff242424)
    val miuix = if (night) miuixDarkColors(primary = primary, onPrimary = onPrimary,
        primaryVariant = primary, disabledPrimaryButton = lerp(primary, Color.Black, 0.65f),
        surface = darkSurface, surfaceContainer = darkContainer,
        background = darkSurface,
        tertiaryContainer = materialColors.tertiaryContainer, onTertiaryContainer = materialColors.onTertiaryContainer,
        primaryContainer = materialColors.primaryContainer, onPrimaryContainer = materialColors.onPrimaryContainer)
    else miuixLightColors(primary = primary, onPrimary = onPrimary,
        primaryVariant = primary, disabledPrimaryButton = lerp(primary, Color.White, 0.7f),
        surface = lightSurface, surfaceContainer = lightContainer,
        background = lightSurface,
        primaryContainer = materialColors.primaryContainer, onPrimaryContainer = materialColors.onPrimaryContainer,
        tertiaryContainer = materialColors.tertiaryContainer, onTertiaryContainer = materialColors.onTertiaryContainer)
    CompositionLocalProvider(LocalNight provides night, LocalGlassTransparency provides model.glassTransparency,
        LocalUiStyle provides model.uiStyle,
        LocalInk provides if (night) Color(0xffeeeeee) else Color(0xff202020),
        LocalMuted provides if (night) Color(0xffb0b0b0) else Color(0xff6a6a6a)) {
        MaterialExpressiveTheme(colorScheme = materialColors) { MiuixTheme(colors = miuix) { content() } }
    }
}

/** Reads the platform's Monet source colour (Android 12+). Returns null when unavailable. */
@Composable
private fun monetSeeds(context: android.content.Context): Color? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return remember(context) {
        val attrs = intArrayOf(android.R.color.system_accent1_500)
        val typed = context.obtainStyledAttributes(attrs)
        try {
            val value = typed.getColor(0, 0)
            if (value == 0) null else Color(value)
        } catch (_: Exception) {
            null
        } finally {
            typed.recycle()
        }
    }
}

/** Pins a colour's perceptual lightness so Monet-derived neutrals stay behind content at a predictable contrast. */
private fun withLuminance(color: Color, target: Float): Color {
    val y = color.luminance().coerceIn(0.01f, 0.99f)
    val factor = target / y
    return Color(
        red = (color.red * factor).coerceIn(0f, 1f),
        green = (color.green * factor).coerceIn(0f, 1f),
        blue = (color.blue * factor).coerceIn(0f, 1f))
}

@Composable
private fun AppScaffold(title: String, showBack: Boolean, onBack: () -> Unit, tab: Int?, onTab: (Int) -> Unit,
                         glassBlur: Int, glassRefraction: Int, glassTransparency: Int, backgroundUri: String?,
                         overlay: @Composable () -> Unit,
                          content: @Composable (PaddingValues, ImageBitmap?) -> Unit) {
    val context = LocalContext.current
    val backgroundImage by produceState<ImageBitmap?>(initialValue = null, key1 = backgroundUri) {
        value = withContext(Dispatchers.IO) { decodeBackgroundImage(context, backgroundUri) }
    }
    // Chrome samples the full page so the top and bottom glass refract content behind them.
    val chrome = rememberLayerBackdrop {
        drawContent()
    }
    // Cards sample only the background layer to avoid sampling themselves recursively.
    val contentBackdrop = rememberLayerBackdrop {
        drawContent()
    }
    val pagePadding = PaddingValues()
    var lastTab by remember { mutableIntStateOf(0) }
    if (tab != null) lastTab = tab
    CompositionLocalProvider(LocalBottomBarVisible provides (tab != null),
        LocalChromeBackdrop provides chrome, LocalContentBackdrop provides contentBackdrop,
        LocalHasBackdropImage provides (backgroundImage != null)) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(chrome)) {
            Box(Modifier.fillMaxSize().layerBackdrop(contentBackdrop)) {
                AppBackground(backgroundImage)
            }
            // Chrome records the current page, while page surfaces keep sampling the background-only layer above.
            Box(Modifier.fillMaxSize()) { content(pagePadding, backgroundImage) }
        }
        GlassHeader(chrome, title, showBack, onBack, glassBlur, glassRefraction, glassTransparency,
            Modifier.align(Alignment.TopCenter))
        AnimatedVisibility(visible = tab != null,
            enter = fadeIn(tween(240)) + slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter)) {
            GlassNavigationBar(chrome, lastTab, onTab, glassBlur, glassRefraction, glassTransparency)
        }
        // Dialog glass samples chrome. Keep the whole overlay (including its scrim and buttons) outside
        // that recording, or the RenderNode graph contains itself and crashes RenderThread on dialog open.
        overlay()
    }
    }
}

/**
 * The one glass surface used across the manager, with a real implementation per 外观风格:
 *
 * - 液态玻璃 (Liquid): Kyant Backdrop with the catalog recipe — `vibrancy()`, `blur(8.dp)`, `lens(24.dp, 24.dp)`
 *   and `Highlight.Default` (see `catalog/components/LiquidBottomTabs.kt`). Refracts as well as blurs.
 * - 磨砂玻璃 (Frosted): same Backdrop pipeline but blur-only — no lens, so the backdrop is softened and tinted
 *   without edge refraction, which is what "frosted" means in this stack.
 * - Material: opaque tonal panel, no backdrop sampling at all (Material surfaces are flat by definition).
 * - Miuix: the library's own glass engine (`miuix-blur` + `miuix-material` + `miuix-glass`), i.e.
 *   `Modifier.glass(backdrop, GlassShape, GlassStyles.…)`. This is a different implementation from Kyant's,
 *   with its own AGSL shaders, edge/reflection lighting and noise dithering.
 *
 * Two Kyant-backdrop behaviours are load-bearing and must not be "simplified" away:
 *  - `highlight`/`shadow`/`innerShadow` default to [Highlight.Default] / [Shadow.Default]. The default shadow is a
 *    heavily blurred silhouette drawn through a padded offscreen layer; at pill scale it spills past the shape and
 *    reads as the detached square block that was reported. Surfaces pass [NoShadow] and keep the shape-following
 *    [Highlight.Default] rim.
 *  - the effect lambdas are compared by identity in `DrawBackdropElement.equals`, so they must be stable across
 *    recompositions; callers pass a remembered [GlassStyle].
 */
@Composable
private fun Modifier.glassSurface(backdrop: Backdrop?, style: GlassStyle): Modifier {
    val uiStyle = LocalUiStyle.current
    val shape = style.shape
    if (uiStyle == UiStyle.Material) {
        // Material 3: a solid tonal surface with a hairline. No sampling, no blur.
        // NB: it must be a real surface colour. `style.tint.copy(alpha = 1f)` on a transparent tint yields opaque
        // *black* (Color.Transparent is #00000000), which is why these two styles showed black cards.
        val base = style.tint.takeIf { it.alpha > 0f }?.copy(alpha = 1f)
            ?: MiuixTheme.colorScheme.surfaceContainer
        return this.clip(shape).background(base, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), shape)
    }
    if (uiStyle == UiStyle.Miuix) {
        // Miuix look: its own squircle surface. Same trap as Material — raising the alpha of a transparent tint
        // produces black, so the surface colour comes from the scheme instead.
        val base = style.tint.takeIf { it.alpha > 0f }?.copy(alpha = 1f)
            ?: MiuixTheme.colorScheme.surfaceContainer
        return this.clip(shape).background(base, shape)
    }
    if (backdrop == null) return this
    val frosted = uiStyle == UiStyle.Frosted
    val night = LocalNight.current
    // Liquid keeps a small amount of blur under the lens so real page content bends at the rim without turning milky.
    // Frosted uses a much heavier blur and intentionally omits the lens and rim.
    val blurDp = if (frosted) style.blurDp * 2.2f + 10f else style.blurDp * 0.04f
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            if (blurDp > 0f) blur(blurDp.dp.toPx())
            if (!frosted && Build.VERSION.SDK_INT >= 33 && style.refraction > 0) {
                // Keep most of the catalog lens while avoiding the high-dispersion full-strength look on busy photos.
                lens(style.lensHeight.dp.toPx() * 0.9f, style.lensAmount.dp.toPx() * 0.78f,
        depthEffect = style.depth, chromaticAberration = true)
            }
        },
        highlight = if (frosted) NoHighlight else style.highlight,
        shadow = NoShadow,
        // Blur pads its sampling layer (`BackdropEffectScope.padding`) so the kernel has room. That padded layer is
        // drawn unclipped, so the blurred backdrop leaks out as a rectangular veil around the shape — visible as a
        // band beside the nav capsule and as haze outside the header. Clip the sampled layer to the shape as well.
        onDrawBackdrop = { drawBackdrop ->
            clipPath(outlinePath(shape)) { drawBackdrop() }
        },
        // `onDrawSurface` runs OUTSIDE the shape clip (only `drawContent` is clipped to the shape), so a plain
        // drawRect here paints an unclipped rectangle: that rectangle is the "square shadow" around the pill and
        // the haze around the top-left of the header. Clip to the outline path explicitly.
        onDrawSurface = {
            clipPath(outlinePath(shape)) {
                // Fully transparent glass draws no fill at all; an alpha-0 drawRect would still leave the surface
                // painted in the offscreen layer on some renderers.
                if (style.tint.alpha > 0f) drawRect(style.tint)
                if (style.sheenTop > 0f) {
                    drawRect(Brush.verticalGradient(listOf(
                        Color.White.copy(alpha = style.sheenTop),
                        style.tint.copy(alpha = style.sheenBottom))))
                }
                if (!frosted) {
                    drawRect(Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.White.copy(alpha = if (night) 0.08f else 0.10f),
                            0.10f to Color.White.copy(alpha = if (night) 0.025f else 0.035f),
                            0.52f to Color.Transparent,
                            0.86f to Color.Black.copy(alpha = if (night) 0.018f else 0.022f),
                            1f to Color.Black.copy(alpha = if (night) 0.035f else 0.04f)),
                        startY = 0f, endY = size.height))
                    drawPath(outlinePath(shape),
                        brush = Brush.linearGradient(
                            colors = listOf(Color.White.copy(alpha = if (night) 0.55f else 0.78f),
                                Color.Black.copy(alpha = if (night) 0.15f else 0.13f),
                                Color.White.copy(alpha = if (night) 0.18f else 0.28f)),
                            start = Offset.Zero, end = Offset(size.width, size.height)),
                        style = Stroke(width = 0.9f.dp.toPx()))
                    val grain = if (night) Color.White.copy(alpha = 0.022f)
                        else Color.Black.copy(alpha = 0.022f)
                    repeat(64) { index ->
                        val x = ((index * 37) % 101) / 100f * size.width
                        val y = ((index * 61) % 97) / 96f * size.height
                        drawCircle(grain, radius = 0.42f.dp.toPx(), center = Offset(x, y))
                    }
                }
            }
        }
    )
}

private fun DrawScope.outlinePath(shape: Shape): Path {
    // DrawScope.size is in physical pixels, so the shape must receive this scope's real density. Using
    // Density(1f) here makes a 24.dp corner become 24px on a high-density device and leaves a rectangular
    // backdrop clip around glass surfaces.
    val outline = shape.createOutline(size, layoutDirection, this)
    return Path().apply {
        when (outline) {
            is Outline.Generic -> addPath(outline.path)
            is Outline.Rounded -> addRoundRect(outline.roundRect)
            is Outline.Rectangle -> addRect(outline.rect)
        }
    }
}

/** Remembered, immutable glass description so the backdrop node is not invalidated on every recomposition. */
private class GlassStyle(
    val shape: Shape,
    val tint: Color,
    val blurDp: Float,
    val refraction: Int,
    val lensHeight: Float,
    val lensAmount: Float,
    val depth: Boolean,
    val sheenTop: Float,
    val sheenBottom: Float,
    val highlight: (() -> Highlight?)?,
    val cornerDp: androidx.compose.ui.unit.Dp
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GlassStyle) return false
        return shape == other.shape && tint == other.tint && blurDp == other.blurDp &&
            refraction == other.refraction && lensHeight == other.lensHeight && lensAmount == other.lensAmount &&
            depth == other.depth && sheenTop == other.sheenTop && sheenBottom == other.sheenBottom &&
            highlight === other.highlight
    }

    override fun hashCode(): Int {
        var result = shape.hashCode()
        result = 31 * result + tint.hashCode()
        result = 31 * result + blurDp.hashCode()
        result = 31 * result + refraction
        result = 31 * result + lensHeight.hashCode()
        result = 31 * result + lensAmount.hashCode()
        result = 31 * result + sheenTop.hashCode()
        result = 31 * result + sheenBottom.hashCode()
        result = 31 * result + (highlight?.hashCode() ?: 0)
        return result
    }
}

/**
 * Builds a [GlassStyle] from the catalog recipe. The three sliders in 主题设置 scale the library's own values
 * (`blur 8.dp`, `lens 24.dp/24.dp` for tabs; the dialog uses `blur 16.dp`, `lens 24.dp/48.dp`) instead of
 * introducing a second, unrelated parameterisation.
 */
@Composable
private fun rememberGlassStyle(shape: Shape, tint: Color, blur: Int, refraction: Int, transparency: Int,
                               depth: Boolean = true, sheenTop: Float = 0.0f,
                               highlight: (() -> Highlight?)? = null,
                               cornerDp: androidx.compose.ui.unit.Dp = 20.dp): GlassStyle {
    // The slider is a multiplier on the catalog's own numbers, so 80/90 (the recommended defaults) reproduce
    // exactly `blur(8.dp)` + `lens(24.dp, 24.dp)` from LiquidBottomTabs.kt.
    val blurDp = 8f * (blur.coerceIn(0, 100) / 80f)
    val lensHeight = 24f * (refraction.coerceIn(0, 100) / 90f)
    val lensAmount = 24f * (refraction.coerceIn(0, 100) / 90f)
    val sheen = sheenTop.coerceIn(0f, 0.4f)
    // Default rim is theme-aware: a white additive glow on dark, a faint dark hairline on light.
    val rim = highlight ?: glassHighlight(LocalNight.current)
    return remember(shape, tint, blurDp, refraction, lensHeight, lensAmount, depth, sheen, rim, cornerDp) {
        GlassStyle(shape, tint, blurDp, refraction, lensHeight, lensAmount, depth,
            sheen, sheen * 0.25f, rim, cornerDp)
    }
}

// The library's shape-following rim highlight (`Highlight.Default` is what LiquidBottomTabs uses).
// The catalog's rim is `Highlight.Default` at width 0.5.dp, which is ~1.75px at 560dpi — present in code but
// effectively invisible on a phone. It is also `BlendMode.Plus` white, so on a light surface it adds nothing at all;
// Widen it, and switch to a slightly darker rim when the theme is light. The surface also draws its own sheen,
// edge gradient and fine texture so it remains legible when the sampled backdrop is a flat white.
@Composable
private fun glassHighlight(night: Boolean): () -> Highlight? = remember(night) {
    if (night) {
        { Highlight.Default.copy(width = 1.4f.dp, blurRadius = 1.4f.dp, alpha = 0.9f) }
    } else {
        {
            // Light theme: no additive glow (white on white is invisible), a dark hairline instead.
            // `HighlightStyle.Plain` uses plain SrcOver compositing, so a dark colour actually lands.
            Highlight(
                width = 1.4f.dp,
                blurRadius = 1.4f.dp,
                alpha = 0.85f,
                style = com.kyant.backdrop.highlight.HighlightStyle.Plain(
                    color = Color.Black.copy(alpha = 0.12f)))
        }
    }
}


@Composable
private fun GlassHeader(backdrop: Backdrop, title: String, showBack: Boolean, onBack: () -> Unit,
                        blurStrength: Int, refraction: Int, transparency: Int,
                        modifier: Modifier = Modifier) {
    val surface = MiuixTheme.colorScheme.surface
    val night = LocalNight.current
    val style = rememberGlassStyle(ContinuousRoundedRectangle(24.dp),
        glassTint(surface, night, transparency, LocalUiStyle.current),
        blurStrength, refraction, transparency,
        depth = false, sheenTop = 0.09f)
    // One shared progress value drives the back button, the title offset and the title cross-fade, so the three
    // land together instead of each easing on its own timeline (that mismatch read as "not smooth").
    val reveal = animateFloatAsState(if (showBack) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow), label = "HeaderReveal")
    // A spring overshoots below 0 and above 1; padding() rejects negative values, so the value is clamped and
    // applied as an offset (offsets tolerate any sign) instead of as padding.
    val titleStart = (reveal.value.coerceIn(0f, 1.15f) * 48).dp
    Box(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp)
        .height(54.dp).glassSurface(backdrop, style)
        .padding(horizontal = 8.dp)) {
        // Fixed 40dp slot: the title never jumps when the button appears, it only slides.
        Box(Modifier.align(Alignment.CenterStart).size(40.dp)) {
            AnimatedVisibility(visible = showBack,
                enter = fadeIn(tween(220)) + scaleIn(tween(300, easing = FastOutSlowInEasing), initialScale = 0.8f),
                exit = fadeOut(tween(140)) + scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.86f)) {
                Box(Modifier.size(40.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = if (night) 0.10f else 0.30f))
                    .border(1.dp, Color.White.copy(alpha = if (night) 0.18f else 0.55f), CircleShape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onBack() }
                    .semantics { contentDescription = "返回" },
                    contentAlignment = Alignment.Center) {
                    MText("←", fontSize = 24.sp, color = MiuixTheme.colorScheme.onSurface)
                }
            }
        }
        // SizeTransform(clip = false) with a soft slide keeps both titles on one line, so the width change reads as
        // a fade-through instead of a solid rectangle sliding over the glass.
        AnimatedContent(targetState = title,
            // Reserve the back-button slot with non-negative padding (layout), and slide with an offset (animation).
            // The spring overshoot only ever touches the offset, so padding() never sees a negative value.
            modifier = Modifier.align(Alignment.CenterStart)
                .padding(start = if (showBack) 48.dp else 0.dp)
                .offset(x = titleStart - if (showBack) 48.dp else 0.dp),
            transitionSpec = {
                ((fadeIn(tween(260, delayMillis = 60, easing = LinearOutSlowInEasing)) +
                    slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it / 10 }) togetherWith
                    (fadeOut(tween(170, easing = LinearOutSlowInEasing)) +
                        slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { -it / 16 }))
                    .using(SizeTransform(clip = false))
            }, label = "HeaderTitle") { current ->
            AppText(current, 18, bold = true, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun GlassNavigationBar(backdrop: Backdrop, tab: Int, onTab: (Int) -> Unit,
                               blurStrength: Int, refraction: Int, transparency: Int,
                               modifier: Modifier = Modifier) {
    val night = LocalNight.current
    // Chrome sits over page content that is itself near-white, so glass alone leaves the bar invisible. A slightly
    // deeper base plus a stronger rim keeps it legible while the blur/refraction still reads through the surface.
    val style = rememberGlassStyle(ContinuousCapsule,
        glassTint(MiuixTheme.colorScheme.surface, night, transparency, LocalUiStyle.current),
        blurStrength, refraction, transparency,
        depth = false, sheenTop = 0.10f)
    BoxWithConstraints(modifier.navigationBarsPadding().padding(bottom = 8.dp).widthIn(max = 232.dp).fillMaxWidth()
        .height(58.dp).glassSurface(backdrop, style)
        .padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
        val segmentWidth = maxWidth / 2
        val indicatorSize = 48.dp
        val indicatorX by animateDpAsState(
            targetValue = segmentWidth * tab + (segmentWidth - indicatorSize) / 2,
            animationSpec = tween(360, easing = FastOutSlowInEasing), label = "BottomNavIndicator")
        // The moving pill is now a soft translucent disc with a hairline that fades with selection, so switching
        // tabs never flashes a hard-edged block over the glass.
        val indicatorFill by animateColorAsState(
            if (night) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.045f),
            animationSpec = tween(320), label = "BottomNavIndicatorFill")
        val indicatorEdge by animateColorAsState(
            if (night) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.62f),
            animationSpec = tween(320), label = "BottomNavIndicatorEdge")
        Box(Modifier.offset(x = indicatorX).size(indicatorSize)) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(indicatorFill)
                drawCircle(indicatorEdge, radius = size.minDimension / 2f - 0.5f.dp.toPx(),
                    style = Stroke(width = 1.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("首页" to R.drawable.ic_nav_home, "设置" to R.drawable.ic_nav_settings)
                .forEachIndexed { index, (label, drawable) ->
                    val selected = tab == index
                    val tint by animateColorAsState(
                        if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceContainer.copy(alpha = 0.78f),
                        animationSpec = tween(220), label = "BottomNavTint$index")
                    val iconScale by animateFloatAsState(if (selected) 1.12f else 1f,
                        animationSpec = tween(260, easing = FastOutSlowInEasing), label = "BottomNavIcon$index")
                    Column(Modifier.weight(1f).fillMaxHeight().clickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null) { onTab(index) },
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        MIcon(imageVector = ImageVector.vectorResource(drawable), contentDescription = label,
                            modifier = Modifier.size(19.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale }, tint = tint)
                        MText(label, fontSize = 9.sp, color = tint)
                    }
                }
        }
    }
}

@Composable
private fun glassTint(surface: Color, night: Boolean, transparency: Int, uiStyle: UiStyle): Color {
    if (uiStyle == UiStyle.Liquid) {
        return liquidSurfaceTint(night, transparency)
    }
    val openness = transparency.coerceIn(0, 100) / 100f
    val maximum = if (night) 0.42f else 0.38f
    return surface.copy(alpha = (maximum * (1f - openness)).coerceIn(0.10f, maximum))
}

private fun liquidSurfaceTint(night: Boolean, transparency: Int): Color {
    val openness = transparency.coerceIn(0, 100) / 100f
    val alpha = (0.42f * (1f - openness)).coerceIn(0.025f, 0.42f)
    val tint = if (night) Color(0xffa9c9ed) else Color(0xff568fd2)
    return tint.copy(alpha = alpha)
}

@Composable
private fun AppBackground(image: ImageBitmap?, modifier: Modifier = Modifier) {
    val surface = MiuixTheme.colorScheme.surface
    if (image != null) {
        Image(BitmapPainter(image), contentDescription = null, modifier = modifier.fillMaxSize(),
            contentScale = ContentScale.Crop)
    } else {
        // Solid surface, by request. The glass still reads through its own tint, blur and edge highlight rather
        // than through background structure.
        Canvas(modifier.fillMaxSize()) {
            drawRect(surface)
        }
    }
}

/** Loads a persisted background URI off the main thread and bounds the bitmap used by the glass backdrop. */
private fun decodeBackgroundImage(context: android.content.Context, rawUri: String?): ImageBitmap? {
    if (rawUri.isNullOrBlank()) return null
    return try {
        val uri = android.net.Uri.parse(rawUri)
        val resolver = context.contentResolver
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { input ->
            android.graphics.BitmapFactory.decodeStream(input, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val maxDimension = 2048
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDimension) sample *= 2
        val options = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        }
        resolver.openInputStream(uri)?.use { input ->
            android.graphics.BitmapFactory.decodeStream(input, null, options)?.asImageBitmap()
        }
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun AppText(value: String, size: Int = 14, muted: Boolean = false, bold: Boolean = false,
                    modifier: Modifier = Modifier, color: Color = if (muted) LocalMuted.current else LocalInk.current) {
    MText(value, modifier = modifier, fontSize = size.sp,
        color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
}

@Composable
private fun AppCard(tone: CardTone = CardTone.Normal, padding: Int = 16,
                    forceLiquidGlass: Boolean = false, verticalPadding: Int = padding,
                    content: @Composable ColumnScope.() -> Unit) {
    val miuix = MiuixTheme.colorScheme
    val night = LocalNight.current
    val shape = ContinuousRoundedRectangle(20.dp)
    val container = when (tone) {
        CardTone.Normal -> miuix.surfaceContainer
        CardTone.Ready -> if (LocalNight.current) Color(0xff193d2b) else Color(0xffdff7e7)
        CardTone.Warning -> miuix.errorContainer
    }
    val ink = when (tone) {
        CardTone.Ready -> if (LocalNight.current) Color(0xffb8e9c7) else Color(0xff18482b)
        CardTone.Warning -> miuix.onErrorContainer
        else -> miuix.onSurfaceContainer
    }
    val transparency = LocalGlassTransparency.current.coerceIn(0, 100)
    // 液态玻璃 stays mostly transparent: the sampled backdrop shows through while the independent sheen and rim
    // keep a surface visible even over a flat background. The tone still shifts text colour, never the glass.
    // Use the same neutral liquid tint as the chrome so cards, buttons, and bars share one material.
    val hasPhoto = LocalHasBackdropImage.current
    val uiStyle = if (forceLiquidGlass) UiStyle.Liquid else LocalUiStyle.current
    val tint = if (forceLiquidGlass) Color.Transparent
    else if (uiStyle == UiStyle.Material || uiStyle == UiStyle.Miuix) container
    else if (uiStyle == UiStyle.Liquid && !hasPhoto) liquidSurfaceTint(night, transparency)
    else if (hasPhoto) Color.Transparent
    else MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.16f)
    val backdrop = LocalContentBackdrop.current
    // refraction = 90 reproduces the catalog's full-strength `lens(24.dp, 24.dp)`; anything lower shrinks the lens
    // to a few dp and the edge refraction becomes invisible on a photo backdrop.
    val style = rememberGlassStyle(shape, tint, blur = 80, refraction = 90, transparency = transparency,
        depth = true, sheenTop = 0.0f)
    CompositionLocalProvider(LocalInk provides ink, LocalMuted provides ink.copy(alpha = 0.7f)) {
        CompositionLocalProvider(LocalUiStyle provides uiStyle) {
            // No `Modifier.shadow` and no backdrop default shadow here: both draw through an outline/layer that is
            // stale for a frame while the card animates, which is exactly what produced the detached square shadow.
            Box(Modifier.fillMaxWidth().clip(shape).then(Modifier.glassSurface(backdrop, style))) {
                // Text guard: fully transparent glass lets a busy photo sit directly behind the labels. A very light
                // radial wash lifts local contrast for the text without tinting the surface, so the glass still reads as
                // completely clear while the copy stays legible.
                val guardStrength = if (forceLiquidGlass) 0f else if (uiStyle == UiStyle.Liquid) 0.12f else 0f
                if (guardStrength > 0f) {
                    Box(Modifier.matchParentSize().background(
                        Brush.radialGradient(listOf(
                            if (night) Color.Black.copy(alpha = guardStrength) else Color.White.copy(alpha = guardStrength),
                            Color.Transparent)),
                        shape))
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = padding.dp, vertical = verticalPadding.dp),
                    content = content)
            }
        }
    }
}

@Composable
private fun AppButton(label: String, onClick: () -> Unit, enabled: Boolean = true,
                      primary: Boolean = true, fullWidth: Boolean = true, modifier: Modifier = Modifier) {
    val width = if (fullWidth) Modifier.fillMaxWidth() else Modifier
    val scheme = MiuixTheme.colorScheme
    val transparency = LocalGlassTransparency.current.coerceIn(0, 100)
    val liquid = LocalUiStyle.current == UiStyle.Liquid
    val buttonAlpha = if (primary) (0.94f - transparency * 0.0024f).coerceIn(0.66f, 0.94f)
        else (0.64f - transparency * 0.0026f).coerceIn(0.30f, 0.64f)
    // Liquid buttons use the same neutral transparent surface as the bars and cards.
    val fill = if (liquid) liquidSurfaceTint(LocalNight.current, transparency)
    else if (primary) scheme.primary.copy(alpha = if (enabled) buttonAlpha else 0.42f)
    else scheme.surfaceContainer.copy(alpha = if (enabled) buttonAlpha else 0.28f)
    // On clear glass the accent has to live in the text, otherwise a primary button and a secondary one look alike.
    val foreground = when {
        liquid && !primary -> scheme.onSurfaceContainer
        liquid -> scheme.primary
        primary -> scheme.onPrimary
        else -> scheme.onSurfaceContainer
    }
    val backdrop = LocalContentBackdrop.current
    val shape = ContinuousRoundedRectangle(16.dp)
    val style = rememberGlassStyle(shape,
        if (liquid) fill
        else if (primary) fill else fill.copy(alpha = (buttonAlpha * 0.82f).coerceIn(0.24f, 0.72f)),
        blur = 40, refraction = if (primary) 0 else 34, transparency = transparency, depth = false,
        sheenTop = if (liquid) 0f else 0.07f)
    MButton(onClick = onClick, enabled = enabled,
        modifier = modifier.then(width).clip(shape).then(Modifier.glassSurface(backdrop, style)),
        // Miuix swaps in `disabledColor` when the button is disabled, which overrode the transparent glass and made
        // a disabled button the only opaque tile on the page. Keep both slots transparent; dim the label instead.
        colors = MButtonDefaults.buttonColors(
            color = Color.Transparent, contentColor = foreground,
            disabledColor = Color.Transparent,
            disabledContentColor = foreground.copy(alpha = 0.42f))) {
        MText(label)
    }
}

@Composable
private fun AppSwitch(title: String, summary: String?, checked: Boolean, enabled: Boolean = true,
                      onCheckedChange: (Boolean) -> Unit) {
    val liquid = LocalUiStyle.current == UiStyle.Liquid
    // 液态玻璃: the switch is clear glass too — only the thumb and a thin track outline carry state, so it sits on
    // a photo without cutting a coloured hole in it.
    val colors = if (!liquid) SwitchDefaults.switchColors()
    else SwitchDefaults.switchColors(
        checkedTrackColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.22f),
        uncheckedTrackColor = Color.White.copy(alpha = 0.14f),
        checkedThumbColor = MiuixTheme.colorScheme.primary,
        uncheckedThumbColor = Color.White.copy(alpha = 0.82f))
    SwitchPreference(title = title, summary = summary, checked = checked, enabled = enabled,
        switchColors = colors, onCheckedChange = onCheckedChange)
}

@Composable
private fun AppRadio(title: String, selected: Boolean, onClick: () -> Unit) {
    RadioButtonPreference(title = title, selected = selected, onClick = onClick)
}

@Composable
private fun AppField(value: String, label: String, onValueChange: (String) -> Unit,
                     number: Boolean = false, isError: Boolean = false) {
    val keyboard = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
        autoCorrectEnabled = false)
    val scheme = MiuixTheme.colorScheme
    val ink = LocalInk.current
    OutlinedTextField(value = value, onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = keyboard,
        isError = isError, shape = ContinuousRoundedRectangle(16.dp),
        label = { MaterialText(label) },
        textStyle = TextStyle(fontSize = 15.sp, color = ink),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = ink, unfocusedTextColor = ink, errorTextColor = ink,
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            errorContainerColor = Color.Transparent,
            cursorColor = scheme.primary, errorCursorColor = MaterialTheme.colorScheme.error,
            focusedBorderColor = scheme.primary,
            unfocusedBorderColor = scheme.onSurfaceContainer.copy(alpha = 0.52f),
            errorBorderColor = MaterialTheme.colorScheme.error,
            focusedLabelColor = scheme.primary,
            unfocusedLabelColor = LocalMuted.current.copy(alpha = 0.52f),
            errorLabelColor = MaterialTheme.colorScheme.error))
}

@Composable
private fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 66.dp
    // The bottom bar is 58dp tall plus its 8dp margin, so content needs that much clearance to scroll clear of it.
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
        if (LocalBottomBarVisible.current) 86.dp else 24.dp
    Box(Modifier.fillMaxSize()) {
        // Background is drawn once by AppScaffold's backdrop layers; drawing it again here would cover a
        // user-selected background image with the solid surface.
        Column(Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState()).imePadding()
            .padding(start = 12.dp, top = topInset, end = 12.dp, bottom = bottomInset),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun HomePage(model: ManagerViewModel, onImport: () -> Unit) {
    val status = model.snapshot
    ScreenColumn {
        HomeModeCard(model)
        AnimatedVisibility(visible = model.error.isNotBlank(),
            enter = fadeIn(tween(200)) + expandVertically(tween(240)),
            exit = fadeOut(tween(150)) + shrinkVertically(tween(200))) {
            AppCard(CardTone.Warning) { AppText(model.error, 13) }
        }
        if (status?.rootGranted != true) AppButton("请求 Root 授权", model::requestRoot, !model.busy)
        AppCard {
            AppText("镜像安装", 17, bold = true)
            AppText("创建新的命名槽位与独立 userdata", 12, muted = true)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppButton("添加镜像", onImport, model.canAdd, modifier = Modifier.weight(1f), fullWidth = false)
                AppButton("安装系统", model::confirmInstall, model.canInstall, modifier = Modifier.weight(1f), fullWidth = false)
            }
        }
        if (status?.runningDsu == true) {
            AppText("当前运行 DSU；安装新槽需先回主系统。", 12, muted = true)
            AppButton("回主系统", model::confirmReturn, !model.busy, false)
        }
        AnimatedVisibility(visible = model.pendingNames.isNotEmpty(),
            enter = fadeIn(tween(220)) + expandVertically(tween(260)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(220))) {
            AppCard {
                AppText("待安装镜像", 17, bold = true)
                model.pendingNames.forEach { AppText(it, 13, muted = true) }
                Spacer(Modifier.height(8.dp)); AppButton("清除镜像", model::clearSelection, !model.busy, false)
            }
        }
        AnimatedVisibility(visible = model.installMessage.isNotEmpty(),
            enter = fadeIn(tween(220)) + expandVertically(tween(260)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(220))) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AppText(model.installMessage, 13)
                if (model.installPartitionProgress >= 0) {
                    AppText("当前分区 ${model.installPartitionProgress}%", 12, muted = true)
                    MProgress(progress = model.installPartitionProgress / 100f)
                }
                if (model.installProgress < 0) {
                    if (model.serviceBusy) androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    AppText("${model.installProgressLabel} ${model.installProgress}%", 12, muted = true)
                    MProgress(progress = model.installProgress / 100f)
                }
                if (model.installProgressDetail.isNotEmpty()) AppText(model.installProgressDetail, 12, muted = true)
                if (model.installTimingDetail.isNotEmpty()) AppText(model.installTimingDetail, 12, muted = true)
            }
        }
        // The whole “已安装系统” block — heading, count and every slot — lives in one card, so the section reads as a
        // single glass group instead of a floating heading plus detached cards.
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText("已安装系统", 19, bold = true, modifier = Modifier.weight(1f))
                AppText("${status?.slots?.size ?: 0} 个槽位", 12, muted = true)
            }
            val slots = status?.slots.orEmpty()
            if (slots.isEmpty()) {
                AppText(if (model.loading) "正在检测设备…" else "暂无已安装系统", 15, bold = true,
                    modifier = Modifier.padding(top = 10.dp))
                AppText(
                    if (model.loading) "正在读取 DSU 槽位与 Root 授权状态。"
                    else "通过上方“添加镜像”创建新的命名槽位；安装完成后会在这里列出，并可直接启动或删除。",
                    12, muted = true, modifier = Modifier.padding(top = 4.dp))
            }
            slots.forEachIndexed { index, slot ->
                MDivider(Modifier.padding(vertical = 12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppText(slot.name, 17, bold = true, modifier = Modifier.weight(1f))
                    StatusChip(if (slot.active) "正在运行" else if (slot.selected) "下次启动" else "已安装")
                }
                AppText("DSU · ${slot.sizeLabel()}", 12, muted = true)
                AppText("构建时间：${slot.buildTimeLabel()}", 12, muted = true)
                if (slot.partitions.isNotEmpty()) AppText("分区：${slot.partitions}", 12, muted = true)
                val state = when {
                    slot.state == "INSTALL_INCOMPLETE" -> "安装未完成"
                    slot.active -> "正在运行"
                    slot.selected -> "下次启动目标"
                    slot.bootable -> "可启动"
                    slot.state == "DETAILS_UNAVAILABLE" -> "详情暂不可读"
                    else -> "完整性未核验"
                }
                AppText("$state · ${if (slot.dataIsolated) "独立 userdata" else "userdata 未核验"}",
                    12, muted = true, modifier = Modifier.padding(top = 2.dp))
                if (!slot.active) {
                    Spacer(Modifier.height(10.dp))
                    if (status?.runningDsu == true) {
                        AppButton("切换到此系统并重启", { model.confirmSwitch(slot) }, model.canSwitch(slot))
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppButton("启动并重启", { model.confirmSwitch(slot) }, model.canSwitch(slot),
                                fullWidth = false, modifier = Modifier.weight(1f))
                            AppButton("重命名", { model.confirmRename(slot) }, !model.busy,
                                primary = false, fullWidth = false, modifier = Modifier.weight(1f))
                        }
                        AppButton("删除该槽位", { model.confirmDelete(slot) }, !model.busy, false)
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeModeCard(model: ManagerViewModel) {
    val status = model.snapshot
    val tone = when { status == null -> CardTone.Normal; status.ready() -> CardTone.Ready; else -> CardTone.Warning }
    AppCard(tone, padding = 12) {
        Row(Modifier.fillMaxWidth().heightIn(min = 96.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1.08f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AppText("当前系统", 12, muted = true)
                AppText(model.currentSlot, 21, bold = true)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusChip(if (status?.rootGranted == true) "Root 已授权" else "Root 未授权")
                    StatusChip(if (status?.gsiToolAvailable == true) "DSU 就绪" else "DSU 未就绪")
                }
            }
            Box(Modifier.width(1.dp).height(80.dp).background(LocalInk.current.copy(alpha = 0.16f)))
            Column(Modifier.weight(0.92f).padding(start = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AppText("模式", 12, muted = true)
                ModeButton(model, ManagerMode.Standard)
                ModeButton(model, ManagerMode.Compatibility)
            }
        }
    }
}

@Composable
private fun ModeButton(model: ManagerViewModel, mode: ManagerMode) {
    val selected = model.mode == mode
    val scheme = MiuixTheme.colorScheme
    val night = LocalNight.current
    val fill by animateColorAsState(
        if (selected) (if (night) Color.White.copy(alpha = 0.13f) else Color.White.copy(alpha = 0.62f))
        else Color.Transparent,
        animationSpec = tween(280, easing = FastOutSlowInEasing), label = "ModeFill$mode")
    val edge by animateColorAsState(
        if (selected) (if (night) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.90f))
        else Color.Transparent,
        animationSpec = tween(280, easing = FastOutSlowInEasing), label = "ModeEdge$mode")
    val tint by animateColorAsState(
        if (selected) scheme.primary else scheme.onSurfaceContainer.copy(alpha = 0.82f),
        animationSpec = tween(280, easing = FastOutSlowInEasing), label = "ModeTint$mode")
    val weight by animateIntAsState(if (selected) 700 else 400,
        animationSpec = tween(280, easing = FastOutSlowInEasing), label = "ModeWeight$mode")
    Box(Modifier.fillMaxWidth().height(34.dp).clip(ContinuousCapsule)
        .background(
            Brush.verticalGradient(listOf(
                fill.copy(alpha = fill.alpha * 1.15f), fill)),
            ContinuousCapsule)
        .border(1.dp, edge, ContinuousCapsule)
        .clickable(enabled = !model.busy,
            interactionSource = remember { MutableInteractionSource() }, indication = null) { model.updateMode(mode) },
        contentAlignment = Alignment.Center) {
        MText(mode.title, fontSize = 11.sp, color = tint, fontWeight = FontWeight(weight))
    }
}

@Composable
private fun StatusChip(label: String) {
    // Chips are frosted pills too, so they sit on the card glass instead of punching opaque holes in it.
    Box(Modifier.clip(ContinuousCapsule).background(LocalInk.current.copy(alpha = 0.07f))
        .border(1.dp, Color.White.copy(alpha = if (LocalNight.current) 0.10f else 0.34f), ContinuousCapsule)
        .padding(horizontal = 9.dp, vertical = 4.dp)) {
        AppText(label, 11, bold = true)
    }
}

@Composable
private fun SettingsPage(model: ManagerViewModel, onTheme: () -> Unit, onAbout: () -> Unit,
                         onPickBackground: () -> Unit) {
    ScreenColumn {
        AppText("外观", 13, muted = true, modifier = Modifier.padding(start = 8.dp))
        AppCard(padding = 0) {
            PreferenceItem("主题设置", "", onTheme, R.drawable.ic_nav_settings)
        }
        AppCard(verticalPadding = 10) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    AppText("外观风格", 17, bold = true)
                }
                UiStylePicker(model)
            }
        }
        AppCard(verticalPadding = 10) {
            AppText("背景图", 17, bold = true)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppButton("选择图片", onPickBackground, fullWidth = false, modifier = Modifier.weight(1f))
                AppButton("清空背景", { model.setBackground(null) }, model.backgroundUri != null,
                    primary = false, fullWidth = false, modifier = Modifier.weight(1f))
            }
        }
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppText("安装日志", 17, bold = true, modifier = Modifier.weight(1f))
                AppButton("清空", model::confirmClearLogs, !model.busy, false, false)
                AppButton("导出", model::exportLogs, !model.busy, false, false)
            }
            LazyColumn(Modifier.fillMaxWidth().height(206.dp)) {
                if (model.logs.isEmpty()) item { AppText("暂无操作记录", 13, muted = true) }
                items(model.logs) { line -> SelectionContainer { AppText(line, 13, modifier = Modifier.padding(vertical = 8.dp)) } }
            }
        }
        AppCard(padding = 0) {
            PreferenceItem("关于 Elysia", "v${BuildConfig.VERSION_NAME}", onAbout, R.drawable.ic_nav_home,
                verticalPadding = 10)
        }
        if (model.error.isNotBlank()) AppText(model.error, 13, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun UiStylePicker(model: ManagerViewModel) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val shape = ContinuousRoundedRectangle(12.dp)
    val menuShape = ContinuousRoundedRectangle(18.dp)
    val ink = LocalInk.current
    val night = LocalNight.current
    val selectedBackground = if (night) Color.White.copy(alpha = 0.10f)
        else MiuixTheme.colorScheme.primary.copy(alpha = 0.08f)
    val triggerStyle = rememberGlassStyle(shape,
        glassTint(MiuixTheme.colorScheme.surface, night, LocalGlassTransparency.current, LocalUiStyle.current),
        blur = 44, refraction = 34, transparency = LocalGlassTransparency.current,
        depth = false, sheenTop = 0.07f)
    Box {
        Row(Modifier.widthIn(min = 126.dp, max = 158.dp).height(42.dp).clip(shape)
            .then(Modifier.glassSurface(LocalContentBackdrop.current, triggerStyle))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                expanded = true
            }
            .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            AppText(model.uiStyle.title, 13, bold = true, color = ink)
            MText("⌄", fontSize = 18.sp, color = MiuixTheme.colorScheme.primary)
        }
        if (expanded) {
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(0, with(androidx.compose.ui.platform.LocalDensity.current) { 42.dp.roundToPx() }),
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true, dismissOnBackPress = true,
                    dismissOnClickOutside = true)) {
                Column(Modifier.widthIn(min = 196.dp).clip(menuShape)
                    .background(Brush.verticalGradient(listOf(
                        if (night) Color(0xff303a46).copy(alpha = 0.70f)
                        else Color.White.copy(alpha = 0.68f),
                        if (night) Color(0xff202833).copy(alpha = 0.66f)
                        else MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.62f),
                        MiuixTheme.colorScheme.primary.copy(alpha = if (night) 0.10f else 0.035f))))
                    .border(1.dp, if (night) Color.White.copy(alpha = 0.38f)
                        else MiuixTheme.colorScheme.primary.copy(alpha = 0.24f), menuShape)
                    .padding(7.dp)) {
                    UiStyle.entries.forEach { style ->
                        val selected = model.uiStyle == style
                        Row(Modifier.fillMaxWidth().clip(ContinuousRoundedRectangle(12.dp))
                            .background(if (selected) selectedBackground else Color.Transparent)
                            .border(if (selected) 1.dp else 0.dp,
                                if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.28f)
                                else Color.Transparent, ContinuousRoundedRectangle(12.dp))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                model.updateUiStyle(style)
                                expanded = false
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            MText(style.title, Modifier.weight(1f), fontSize = 14.sp,
                                color = if (selected) MiuixTheme.colorScheme.primary else ink,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                            if (selected) MText("✓", fontSize = 15.sp,
                                color = MiuixTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreferenceItem(title: String, summary: String, onClick: () -> Unit, icon: Int = R.drawable.ic_nav_settings,
                           verticalPadding: Int = 16) {
    val leading: @Composable () -> Unit = {
        MIcon(imageVector = ImageVector.vectorResource(icon), contentDescription = null, modifier = Modifier.size(24.dp), tint = MiuixTheme.colorScheme.primary)
    }
    ArrowPreference(title = title, summary = summary.takeIf { it.isNotEmpty() },
        startAction = leading, insideMargin = PaddingValues(horizontal = 16.dp, vertical = verticalPadding.dp),
        onClick = onClick)
}

private val accents = listOf(0xfff44336, 0xffe91e63, 0xff9c27b0, 0xff3f51b5, 0xff2196f3,
    0xff00a6c7, 0xff009688, 0xff4caf50, 0xffff9800, 0xffffc107, 0xff795548, 0xff607d8b)
private val accentNames = listOf("红", "粉", "紫", "靛蓝", "蓝", "青", "青绿", "绿", "橙", "琥珀", "棕", "蓝灰")

@Composable
private fun ThemePage(model: ManagerViewModel) {
    var hex by rememberSaveable(model.accent) { mutableStateOf("#%06X".format(model.accent and 0xffffff)) }
    var invalid by remember { mutableStateOf(false) }
    ScreenColumn {
        AppCard {
            AppText("颜色模式", 17, bold = true)
            listOf("跟随系统", "浅色", "深色", "AMOLED").forEachIndexed { i, name ->
                RadioButtonPreference(title = name, selected = model.themeMode == i, onClick = { model.setTheme(i) })
            }
        }
        AppCard {
            AppText("主题色", 17, bold = true)
            val monetAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            AppSwitch(
                title = "莫奈取色",
                summary = if (monetAvailable) "从系统壁纸提取主色并生成整套配色"
                else "需要 Android 12 及以上系统",
                checked = model.useMonet && monetAvailable,
                enabled = monetAvailable,
                onCheckedChange = { model.setMonet(it) })
            AnimatedVisibility(visible = model.useMonet && monetAvailable,
                enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(180))) {
                AppText("已启用莫奈取色；选择下方颜色将切换为手动配色。", 12, muted = true,
                    modifier = Modifier.padding(top = 6.dp))
            }
            accents.chunked(4).forEachIndexed { row, colors ->
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    colors.forEachIndexed { col, value ->
                        val i = row * 4 + col
                        val color = Color(value)
                        val selected = model.accent == value.toInt()
                        val choose = { model.updateAccent(value.toInt()) }
                        Column(Modifier.weight(1f).clickable(onClick = choose).padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            val foreground = if (color.luminance() > 0.45f) Color.Black else Color.White
                            MButton(onClick = choose, modifier = Modifier.size(40.dp),
                                minWidth = 40.dp, minHeight = 40.dp, cornerRadius = 20.dp, insideMargin = PaddingValues(0.dp),
                                colors = MButtonDefaults.buttonColors(color = color, contentColor = foreground)) {
                                if (selected) MText("✓", color = foreground)
                            }
                            AppText(accentNames[i], 11, muted = true, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            AppField(hex, "自定义 HEX：#RRGGBB", { hex = it; invalid = false })
            if (invalid) AppText("请输入 #RRGGBB 或 #AARRGGBB", 12, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
            AppButton("应用主题色", {
                if (hex.matches(Regex("#(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{8})"))) {
                    model.updateAccent(android.graphics.Color.parseColor(hex)); invalid = false
                } else invalid = true
            })
        }
        AppCard {
            AppText("液态玻璃", 17, bold = true)
            AppText("调整界面透明度、顶栏和底栏的玻璃强度，拖动后立即预览并自动保存。", 12, muted = true)
            GlassAdjustment("背景模糊", model.glassBlur, "越高，背景虚化越明显。", model::updateGlassBlur)
            GlassAdjustment("折射强度", model.glassRefraction,
                if (Build.VERSION.SDK_INT >= 33) "越高，边缘折射越明显。" else "当前 Android 版本仅显示模糊与高光。",
                model::updateGlassRefraction, enabled = Build.VERSION.SDK_INT >= 33)
            GlassAdjustment("透明程度", model.glassTransparency, "越高，表面越通透。", model::updateGlassTransparency)
            Spacer(Modifier.height(8.dp))
            AppButton("恢复推荐值", model::resetGlassSettings, primary = false)
        }
    }
}

@Composable
private fun GlassAdjustment(title: String, value: Int, summary: String, onChange: (Int) -> Unit,
                            enabled: Boolean = true) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText(title, 14, bold = true, modifier = Modifier.weight(1f))
            AppText("$value%", 12, muted = true)
        }
        Slider(value = value.toFloat(), onValueChange = { onChange(it.roundToInt()) },
            valueRange = 0f..100f, steps = 19, enabled = enabled, modifier = Modifier.fillMaxWidth())
        AppText(summary, 11, muted = true)
    }
}

@Composable
private fun ImportPage(model: ManagerViewModel, onFiles: () -> Unit) {
    ScreenColumn {
        AppCard(forceLiquidGlass = true) {
            AppField(model.slotInput, "DSU 槽位命名", model::setSlot,
                isError = model.slotError.isNotEmpty())
            AnimatedVisibility(visible = model.slotError.isNotEmpty(),
                enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(180))) {
                AppText(model.slotError, 12, modifier = Modifier.padding(top = 6.dp),
                    color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(16.dp))
            AppField(model.userdataInput, "DSU 用户空间（GiB）", model::setUserdata, number = true)
        }
        AppButton("选择镜像或 ZIP", onFiles, !model.busy && model.snapshot?.runningDsu != true)
        AppText("支持 system.img、分区 ZIP 和 super.img（含 sparse、.gz）。不支持 payload.bin、boot/vbmeta 或整包 OTA。", 12, muted = true)
        AnimatedVisibility(visible = model.error.isNotBlank(),
            enter = fadeIn(tween(180)) + expandVertically(tween(220)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180))) {
            AppText(model.error, 13, modifier = Modifier.padding(top = 2.dp),
                color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun AboutPage(onOpenUrl: (String) -> Unit, onJoinGroup: () -> Unit, onSources: () -> Unit) {
    ScreenColumn {
        AppCard(forceLiquidGlass = true) {
            Column(Modifier.fillMaxWidth().padding(vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(R.drawable.elysia_icon), "Elysia 图标", Modifier.size(108.dp))
                Spacer(Modifier.height(20.dp)); AppText("Elysia 多系统工具箱", 25, bold = true)
                AppText("v${BuildConfig.VERSION_NAME}", 16, muted = true)
            }
        }
        AppCard(padding = 0, forceLiquidGlass = true) {
            AboutGlassItem("在 GitHub 查看源码", R.drawable.ic_nav_settings) {
                onOpenUrl("https://github.com/Shlc57/Elysia-DSU-Multi-SystemManager")
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp)
                .background(LocalInk.current.copy(alpha = 0.12f)))
            AboutGlassItem("加入 QQ 群", R.drawable.ic_nav_home, onJoinGroup)
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp)
                .background(LocalInk.current.copy(alpha = 0.12f)))
            AboutGlassItem("开源项目", R.drawable.ic_nav_log, onSources)
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp)
                .background(LocalInk.current.copy(alpha = 0.12f)))
            AboutGlassItem("DSU-Permissive v0.7.0", R.drawable.ic_nav_settings) {
                onOpenUrl(CompatibilityTool.SOURCE)
            }
        }
    }
}

@Composable
private fun AboutGlassItem(title: String, icon: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(
        interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
        .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        MIcon(imageVector = ImageVector.vectorResource(icon), contentDescription = null,
            modifier = Modifier.size(21.dp), tint = MiuixTheme.colorScheme.primary)
        AppText(title, 14, bold = true)
    }
}

@Composable
private fun ConfirmationDialog(model: ManagerViewModel) {
    val request = model.confirmation
    val dismiss = { model.confirmation = null }
    val label = when (request?.action) {
        "switch" -> "切换并重启"; "return" -> "回主系统"; "delete" -> "删除"
        "rename" -> "保存名称"; "install" -> "安装"; "info" -> "知道了"; else -> "确认"
    }
    val visible = request != null
    val backdrop = LocalChromeBackdrop.current
    val night = LocalNight.current
    val progress = animateFloatAsState(if (visible) 1f else 0f,
        animationSpec = tween(GLASS_TWEEN, easing = FastOutSlowInEasing), label = "DialogProgress")
    if (progress.value <= 0.001f && !visible) return
    val panelShape = ContinuousRoundedRectangle(28.dp)
    // DialogContent.kt uses a distinctly more transparent panel than the tabs: 0.6 in light, 0.4 in dark.
    val tint = MiuixTheme.colorScheme.surface.copy(alpha = if (night) 0.40f else 0.60f)
    val style = rememberGlassStyle(panelShape, tint, blur = 80, refraction = 80,
        transparency = LocalGlassTransparency.current, depth = true, sheenTop = 0.0f)
    BackHandler(enabled = visible) { dismiss() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Scrim is part of the same glass system: it fades with the panel and never leaves an opaque slab behind.
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = progress.value }) {
            drawRect(if (night) Color.Black.copy(alpha = 0.42f) else Color.Black.copy(alpha = 0.20f))
        }
        Box(Modifier.fillMaxSize().clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null) { dismiss() })
        Box(Modifier.padding(horizontal = 24.dp).widthIn(max = 420.dp).fillMaxWidth()
            .graphicsLayer {
                alpha = progress.value
                val eased = progress.value
                scaleX = 0.94f + 0.06f * eased
                scaleY = 0.94f + 0.06f * eased
                translationY = (1f - eased) * 18.dp.toPx()
            }
            .clip(panelShape)
            .then(Modifier.glassSurface(backdrop, style))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                request?.title?.let { AppText(it, 18, bold = true) }
                request?.message?.let { AppText(it, 13, muted = true) }
                if (request?.action == "rename") {
                    AppField(model.renameInput, "新系统名称", model::updateRenameInput,
                        isError = model.renameError.isNotEmpty())
                    AnimatedVisibility(visible = model.renameError.isNotEmpty(),
                        enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(180))) {
                        AppText(model.renameError, 12, color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppButton("取消", dismiss, primary = false, fullWidth = false, modifier = Modifier.weight(1f))
                    AppButton(label, model::executeConfirmation, fullWidth = false, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CompatibilityPage(model: ManagerViewModel, onFlash: () -> Unit) {
    val options = model.compatibilityOptions
    ScreenColumn {
        HomeModeCard(model)
        AppCard(padding = 0) {
            AppSwitch(title = "SELinux 启动期辅助", summary = "仅用于 DSU 启动期，不持续拦截 setenforce",
                checked = options.selinux, enabled = !model.busy,
                onCheckedChange = { model.updateCompatibilityOptions(options.copy(selinux = it)) })
            AppSwitch(title = "AVB 启动期辅助", summary = "临时调整 first-stage PID 1 读取视图，不签名 vbmeta",
                checked = options.avb, enabled = !model.busy,
                onCheckedChange = { model.updateCompatibilityOptions(options.copy(avb = it)) })
            AppSwitch(title = "dm-verity 表辅助", summary = "高级选项，默认关闭，依赖 AVB 辅助",
                checked = options.verity, enabled = !model.busy && options.avb,
                onCheckedChange = { model.updateCompatibilityOptions(options.copy(verity = it)) })
        }
        AppButton(if (model.busy) "正在准备…" else "备份、生成并刷入引导分区", onFlash, !model.busy)
    }
}

@Composable
private fun CompatibilityFlashPage(model: ManagerViewModel, onComplete: () -> Unit) {
    val options = model.compatibilityOptions
    val progress = model.compatibilityFlashProgress
    val result = model.compatibilityFlashResult
    BackHandler(enabled = model.busy && result == null) { }
    ScreenColumn {
        AppCard(CardTone.Warning) {
            AppText("危险操作：写入 boot/init_boot", 17, bold = true)
            AppText("将先完整备份目标分区，再生成并校验补丁，随后写入并回读校验。刷写失败或校验未通过时请勿重启。管理器不会自动重启。", 13)
        }
        AppCard {
            AppText("本次设置", 17, bold = true)
            AppText("设置：SELinux ${if (options.selinux) "开" else "关"} · AVB ${if (options.avb) "开" else "关"} · dm-verity ${if (options.verity) "开" else "关"}", 12, muted = true)
        }
        AnimatedVisibility(visible = progress != null,
            enter = fadeIn(tween(220)) + expandVertically(tween(260)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(220))) {
            val current = progress ?: return@AnimatedVisibility
            AppCard {
                val phase = current.phase
                val steps = CompatibilityFlashPhase.entries
                AppText(if (result == null) phase.title + "…" else if (result.succeeded) "刷入和回读校验完成" else "操作未完成", 17,
                    bold = true, color = if (result?.succeeded == true) MiuixTheme.colorScheme.primary else LocalInk.current)
                Spacer(Modifier.height(8.dp))
                if (model.busy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        AppText("等待脚本报告下一阶段；请勿退出或重启。", 12, muted = true)
                    }
                }
                steps.forEachIndexed { index, step ->
                    val marker = when {
                        index < phase.ordinal -> "✓"
                        index == phase.ordinal && result == null -> "●"
                        result?.succeeded == true -> "✓"
                        index == phase.ordinal && result != null -> "!"
                        else -> "○"
                    }
                    AppText("$marker  ${step.title}", 13, muted = index > phase.ordinal && result == null,
                        color = if (index <= phase.ordinal) MiuixTheme.colorScheme.primary else LocalMuted.current)
                }
                current.backupPath?.let { path ->
                    Spacer(Modifier.height(8.dp))
                    AppText("原始备份文件", 12, bold = true)
                    SelectionContainer { AppText(path, 12) }
                } ?: current.backupDirectory?.let { AppText("备份目录：$it", 11, muted = true) }
            }
        }
        AnimatedVisibility(visible = progress == null && result == null,
            enter = fadeIn(tween(200)) + expandVertically(tween(220)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180))) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppCard {
                    AppText("等待操作", 16, bold = true)
                    AppText("尚无执行输出。", 13)
                }
                AppButton("返回首页", onComplete, primary = false)
            }
        }
        AnimatedVisibility(visible = result != null,
            enter = fadeIn(tween(240)) + expandVertically(tween(300)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(220))) {
            val done = result ?: return@AnimatedVisibility
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppCard(if (done.succeeded) CardTone.Ready else CardTone.Warning) {
                    AppText(if (done.succeeded) "执行完毕" else "执行未成功", 17, bold = true)
                    if (done.succeeded) {
                        AppText("请保存下面的原始备份地址。管理器没有重启设备。", 13)
                        done.progress.backupPath?.let { path -> SelectionContainer { AppText(path, 12, bold = true) } }
                    } else AppText("请勿重启。原始备份目录：${done.progress.backupDirectory ?: "请查看脚本输出"}", 13)
                    SelectionContainer { AppText(done.detail, 11, muted = true) }
                }
                AppButton(if (done.succeeded) "完成，返回首页" else "返回首页", onComplete)
            }
        }
    }
}

@Composable
private fun SourcePage(onOpenUrl: (String) -> Unit) {
    // Project names are shown exactly as published, with the license beneath and no parenthetical annotations.
    val projects = listOf(
        Triple("Jetpack Compose", "Apache-2.0", "https://github.com/androidx/androidx"),
        Triple("Material 3", "Apache-2.0", "https://github.com/androidx/androidx"),
        Triple("Material Icons", "Apache-2.0", "https://github.com/google/material-design-icons"),
        Triple("Material Symbols", "Apache-2.0", "https://github.com/google/material-design-icons"),
        Triple("OkHttp", "Apache-2.0", "https://github.com/square/okhttp"),
        Triple("Miuix", "Apache-2.0", "https://github.com/compose-miuix-ui/miuix"),
        Triple("Capsule", "Apache-2.0", "https://github.com/Kyant0/Capsule"),
        Triple("AndroidLiquidGlass", "Apache-2.0", "https://github.com/Kyant0/AndroidLiquidGlass"),
        Triple("Kotlin Coroutines", "Apache-2.0", "https://github.com/Kotlin/kotlinx.coroutines"),
        Triple("Kotlin Serialization", "Apache-2.0", "https://github.com/Kotlin/kotlinx.serialization"),
        Triple("MaterialKolor", "Apache-2.0", "https://github.com/jordond/MaterialKolor"),
        Triple("KernelSU", "GPL-3.0", "https://github.com/KOWX712/KernelSU"),
        Triple("DSUManager", "MIT", "https://github.com/XZY-01/DSUManager")
    )
    ScreenColumn {
        AppText("本应用使用的开源项目，点击打开项目主页。", 13, muted = true)
        AppCard(padding = 0) {
            projects.forEachIndexed { index, (name, license, url) ->
                if (index > 0) MDivider(Modifier.padding(horizontal = 16.dp))
                PreferenceItem(name, license, { onOpenUrl(url) })
            }
        }
    }
}
