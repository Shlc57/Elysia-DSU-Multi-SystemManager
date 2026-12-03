package dev.multisystem.client

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.core.view.WindowInsetsControllerCompat
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.material3.dynamicColorScheme
import java.util.concurrent.ConcurrentHashMap

private val schemeCache = ConcurrentHashMap<String, ColorScheme>()

/** 取色缓存键与参考实现一致：源色 + 明暗 + 调色板。 */
private fun generateScheme(seed: Color, dark: Boolean, style: PaletteStyle): ColorScheme =
    schemeCache.getOrPut("${seed.value}_${dark}_${style.name}") {
        dynamicColorScheme(
            seedColor = seed,
            isDark = dark,
            style = style,
            contrastLevel = 0.0,
            specVersion = ColorSpec.SpecVersion.SPEC_2025,
        )
    }

/** 切换明暗或调色板时让整套颜色平滑过渡，而不是瞬切。 */
@Composable
private fun ColorScheme.animated(): ColorScheme {
    @Composable
    fun of(color: Color): Color = animateColorAsState(color, spring(), label = "theme").value
    return copy(
        primary = of(primary), onPrimary = of(onPrimary),
        primaryContainer = of(primaryContainer), onPrimaryContainer = of(onPrimaryContainer),
        inversePrimary = of(inversePrimary),
        secondary = of(secondary), onSecondary = of(onSecondary),
        secondaryContainer = of(secondaryContainer), onSecondaryContainer = of(onSecondaryContainer),
        tertiary = of(tertiary), onTertiary = of(onTertiary),
        tertiaryContainer = of(tertiaryContainer), onTertiaryContainer = of(onTertiaryContainer),
        background = of(background), onBackground = of(onBackground),
        surface = of(surface), onSurface = of(onSurface),
        surfaceVariant = of(surfaceVariant), onSurfaceVariant = of(onSurfaceVariant),
        surfaceTint = of(surfaceTint),
        inverseSurface = of(inverseSurface), inverseOnSurface = of(inverseOnSurface),
        error = of(error), onError = of(onError),
        errorContainer = of(errorContainer), onErrorContainer = of(onErrorContainer),
        outline = of(outline), outlineVariant = of(outlineVariant),
        scrim = of(scrim),
        surfaceBright = of(surfaceBright), surfaceDim = of(surfaceDim),
        surfaceContainer = of(surfaceContainer),
        surfaceContainerHigh = of(surfaceContainerHigh),
        surfaceContainerHighest = of(surfaceContainerHighest),
        surfaceContainerLow = of(surfaceContainerLow),
        surfaceContainerLowest = of(surfaceContainerLowest),
    )
}

/** materialkolor 6 的 PaletteStyle 是 sealed interface（含无参对象与 Cmf 类），按名字映射。 */
private fun paletteOf(name: String): PaletteStyle = when (name) {
    "TonalSpot" -> PaletteStyle.TonalSpot
    "Neutral" -> PaletteStyle.Neutral
    "Vibrant" -> PaletteStyle.Vibrant
    "Rainbow" -> PaletteStyle.Rainbow
    "FruitSalad" -> PaletteStyle.FruitSalad
    "Monochrome" -> PaletteStyle.Monochrome
    "Fidelity" -> PaletteStyle.Fidelity
    else -> PaletteStyle.Expressive
}

@Composable
internal fun ElysiaTheme(model: ManagerViewModel, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val night = model.themeMode == 2 || model.themeMode == 3 || (model.themeMode == 0 && systemDark)
    val amoled = model.themeMode == 3
    // 与参考实现一致：以内置系统强调色作为取色源。
    val seed = colorResource(android.R.color.system_accent1_500)
    val style = remember(model.paletteStyle) { paletteOf(model.paletteStyle) }
    val context = LocalContext.current
    SideEffect {
        (context as? android.app.Activity)?.window?.let { window ->
            WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = !night
                isAppearanceLightNavigationBars = !night
            }
        }
    }
    val generated = remember(seed, night, style) { generateScheme(seed, night, style) }
    val scheme = generated.animated().let { if (amoled) it.copy(background = Color.Black, surface = Color.Black,
        surfaceContainerLowest = Color.Black, surfaceContainerLow = Color.Black) else it }
    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive()) {
        ElysiaLocals(night, scheme.onSurface, scheme.onSurfaceVariant, scheme.error,
            scheme.primary, scheme.surfaceContainer, model.uiStyle, content)
    }
}

@Composable
private fun ElysiaLocals(
    night: Boolean,
    ink: Color,
    muted: Color,
    error: Color,
    accent: Color,
    pageBackground: Color,
    style: UiStyle,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalNight provides night,
        LocalInk provides ink,
        LocalMuted provides muted,
        LocalError provides error,
        LocalAccent provides accent,
        LocalPageBackground provides pageBackground,
        LocalStyle provides style,
        content = content,
    )
}
