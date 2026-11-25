# Miuix Compose UI (`top.yukonga.miuix.kmp`) 0.9.4 — UI polish notes

Scope: verified against the **published 0.9.4 AARs** in the WSL Gradle cache
(`top.yukonga.miuix.kmp:{miuix-ui-android, miuix-preference-android, miuix-nav-android, miuix-squircle-android}:0.9.4`)
via `javap -p` / `javap -p -c` on the extracted `classes.jar`, cross-checked against the upstream `main` source tree.
Our app pins exactly these three artifacts (`app/build.gradle:59-61`).

## Evidence legend

- **[V]** = verified in the 0.9.4 artifact (javap on the published AAR; quoting upstream source only where the
  0.9.4 bytecode proves the same call is present).
- **[M]** = only in upstream `main` (source tree), **not available in 0.9.4** — do not use.
- Upstream paths are relative to the `miuix` repo root (`/tmp/ghsrc/miuix`).

> **Line-number caveat.** The upstream tree is `main`, which is newer than 0.9.4. Upstream line numbers below are
> cited for *conceptual* orientation (which modifier draws the fill). The **authoritative** claim for every item is
> the javap result on the 0.9.4 AAR, which I ran for each one. Where `main` has since been refactored, I say so.

---

## TL;DR — the five things that matter

1. **Miuix `Button` and `Card` draw NO shadow and NO elevation.** [V] Their only paint is `Modifier.squircleSurface(...)`.
   There is nothing to "suppress". Any shadow you see around a Miuix button/card is **ours**, not Miuix's.
2. **`Button`/`Card` fills are not overridable by a `Modifier`.** [V] The fill is applied *inside* the composable as
   `.squircleSurface(color = ...)`, appended **after** your `modifier`. A passed `Modifier.background(...)` is drawn
   *under* the opaque container. Transparency must come from the **`colors=` parameter**, not from a modifier.
3. **Preference rows (`ArrowPreference` / `RadioButtonPreference` / `SwitchPreference`) draw no background at all.** [V]
   They are `BasicComponent` (a bare `Row`/`Layout`); they already show whatever is behind them. Nothing to strip.
   Our `AppCard` wrapper is the only opaque thing there — and it already passes `Color.Transparent` to `MCard`.
4. **`OverlayDialog` cannot be made translucent for its *surface* in 0.9.4.** [V] It has `backgroundColor` (default
   `DialogDefaults.backgroundColor()` = `colorScheme.background`, **opaque**) and `enableWindowDim`, but **no**
   `dimColor` and **no** `surface` override — those are [M] only. Passing `backgroundColor = Color.Transparent` gives a
   translucent panel but keeps the opaque `windowDimming` scrim unless you also pass `enableWindowDim = false`.
5. **`miuix-glass` / `miuix-blur` do not exist in 0.9.4.** [V] They are separate upstream modules with no 0.9.4 AAR
   in the cache. Our app's glass is `com.kyant.backdrop` (`rememberLayerBackdrop`), which is the right call.

---

## 1. `Button` — is there a default shadow/elevation?

**No.** [V] `javap -p -c` on 0.9.4 `top/yukonga/miuix/kmp/basic/ButtonKt.class` yields exactly one paint-ish symbol:

```
squircleSurface ... 1     # the only modifier that paints
shadow/drawShadow/Surface/background/elevation ... 0   # absent
```

`ButtonDefaults` [V] exposes only sizes + colors — **no elevation/shadow field exists**:

| member | 0.9.4 value [V] |
|---|---|
| `ButtonDefaults.MinWidth` | `58.dp` |
| `ButtonDefaults.MinHeight` | `40.dp` |
| `ButtonDefaults.CornerRadius` | `16.dp` |
| `ButtonDefaults.InsideMargin` | `PaddingValues(horizontal = 16.dp, vertical = 13.dp)` |
| `ButtonDefaults.buttonColors(color, disabledColor, contentColor, disabledContentColor)` | defaults: `secondaryVariant`, `disabledSecondaryVariant`, `onSecondaryVariant`, `disabledOnSecondaryVariant` [V] |
| `ButtonDefaults.buttonColorsPrimary(...)` | defaults: `primary`, `disabledPrimaryButton`, `onPrimary`, `disabledOnPrimaryButton` [V] |

Upstream (conceptual orientation — same single fill call in 0.9.4):
`miuix-ui/.../basic/Button.kt:50` signature, `:76` the fill, `:152-198` `ButtonDefaults`.

```kotlin
// miuix-ui/src/commonMain/kotlin/top/yukonga/miuix/kmp/basic/Button.kt
fun Button(onClick, modifier, enabled, cornerRadius, minWidth, minHeight,
           colors: ButtonColors = ButtonDefaults.buttonColors(), insideMargin, ...) {
    ...
    Box(modifier = modifier                          // <-- YOUR modifier first
            .semantics { role = Role.Button }
            .squircleSurface(color = containerColor, cornerRadius = cornerRadius)  // <-- fill drawn here, AFTER
            .clickable(...))
}
```

### Controls that exist (0.9.4 [V])

- `colors: ButtonColors` — **the** control. `containerColor = if (enabled) colors.color else colors.disabledColor`.
- `cornerRadius: Dp`, `minWidth: Dp`, `minHeight: Dp`, `insideMargin: PaddingValues` — geometry only.
- `enabled` — selects the disabled color pair (does **not** change alpha).
- **No** `elevation`, `shadowElevation`, or `border` parameter. **No** shadow to suppress.

### Can a passed `Modifier` suppress the elevation?

There is no elevation, so the question is moot — **but** note the ordering trap that *does* bite:

```kotlin
// WRONG: your background is painted UNDER the opaque squircle fill -> invisible
MButton(onClick = ..., modifier = Modifier.background(Color.Transparent), colors = ...)

// RIGHT: make the container itself translucent via colors=
MButton(
    onClick = onClick,
    colors = MButtonDefaults.buttonColors(
        color = scheme.primary.copy(alpha = 0.72f),   // translucency lives here
        contentColor = scheme.onPrimary,
    ),
) { MText(label) }
```

To get a **glass** button: pass a transparent/near-transparent `color` and draw the blur behind the button in a
parent `Box` (the `squircleSurface` fill then acts as tint only). Note `squircleSurface` is shader-backed on
API 33+; with `Color.Transparent` the fallback path is `clip(RoundedCornerShape(...)).background(Transparent)`,
which is a true no-op fill. [V] `LocalSquircleEnabled` opt-out exists in 0.9.4
(`miuix-squircle/.../LocalSquircleEnabledKt`) if squircle vs. rounded-square matters for clip alignment.

---

## 2. `Card` — transparent/translucent container, no shadow

**No shadow, no elevation.** [V] 0.9.4 `CardKt.class` references only `squircleSurface` (+ `combinedClickable`
for the clickable overload). `CardDefaults` [V] has **only** `CornerRadius`, `InsideMargin`, `defaultColors` — no
`elevation`.

```kotlin
// miuix-ui/src/commonMain/kotlin/top/yukonga/miuix/kmp/basic/Card.kt
fun Card(modifier, cornerRadius, insideMargin, colors: CardColors = CardDefaults.defaultColors(), content) {
    BasicCard(modifier, cornerRadius, colors) {
        Column(modifier = Modifier.padding(insideMargin), content = content)
    }
}
private fun BasicCard(...) {
    Box(modifier = modifier
            .semantics { ... }
            .squircleSurface(color = colors.color, cornerRadius = cornerRadius),  // <-- only paint
        propagateMinConstraints = true) { content() }
}
object CardDefaults {                       // 0.9.4 [V]
    val CornerRadius = 16.dp
    val InsideMargin = PaddingValues(0.dp)
    @Composable fun defaultColors(
        color: Color = MiuixTheme.colorScheme.surfaceContainer,      // [V] bytecode: getSurfaceContainer
        contentColor: Color = MiuixTheme.colorScheme.onSurfaceContainer, // [V] bytecode: getOnSurfaceContainer
    ): CardColors
}
```

Our app already does this correctly in `AppCard` (`ElysiaApp.kt:427-428`): it draws its own
`.shadow(...)`/`.clip(shape)`/`.background(glassBrush)`/`.border(...)` in a **parent** `Box`, then gives `MCard`
a transparent container. Keep that pattern.

```kotlin
// Fully transparent Card over a glass backdrop (no shadow — Card never adds one)
Box(
    Modifier.fillMaxWidth()
        .shadow(5.dp, shape, ambientColor = tint, spotColor = tint)   // OUR shadow, optional
        .clip(shape)
        .background(glassBrush, shape)                                 // OUR glass
        .border(1.dp, outlineBrush, shape)
) {
    MCard(
        Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        insideMargin = PaddingValues(16.dp),
        colors = MCardDefaults.defaultColors(
            color = Color.Transparent,   // kills the surfaceContainer fill
            contentColor = ink,
        ),
    ) { content() }
}
```

**Translucent** instead of fully transparent (lets the glass tint through while keeping text contrast):
`color = miuix.surfaceContainer.copy(alpha = 0.55f)`. `insideMargin` is *inner padding* only, not a margin, and it
does not affect the fill. `CardDefaults.InsideMargin` is `0.dp` — the composable never pads by default.

> Gotcha: `Card` has **two** overloads [V] — `Card-EUb7tLY` (no `onClick`) and `Card-y8mjxYs` (with
> `pressFeedbackType`, `showIndication`, `holdDownState`, `onClick`, `onLongPress`). Passing `onClick` switches to
> the pressable one; `pressFeedbackType` defaults to `PressFeedbackType.None` and `showIndication` to `false`, so
> the clickable overload is visually inert unless you opt in. `PressFeedbackType` = `{None, Sink, Tilt}` [V].

---

## 3. Preference rows — what surface do they draw?

**None.** [V] `javap -p -c` on 0.9.4 `ArrowPreferenceKt`, `SwitchPreferenceKt`, `RadioButtonPreferenceKt` all
report **zero** references to `squircleSurface`, `background`, `Surface`, or `shadow`. They delegate to
`BasicComponent` (`miuix-ui/.../basic/Component.kt`), which is a bare `Layout`/`Row` with `clickable` +
`indication` and **no paint modifier** (upstream `Component.kt` contains no `background`/`squircleSurface` at all).

Consequence: **glass already shows through preference rows.** If a preference block looks opaque, the opaque layer
is our own `AppCard`/`Card` wrapper, not the preference. No "make preferences transparent" work is needed — do not
replace them with custom rows.

What they *do* draw, and the knobs that matter for polish:

- Title color → `titleColor: BasicComponentColors = BasicComponentDefaults.titleColor()`
  default `miuix.onBackground` [V]
- Summary color → `summaryColor` default `miuix.onSurfaceVariantSummary` [V]
- `insideMargin: PaddingValues = BasicComponentDefaults.InsideMargin` = `PaddingValues(16.dp)` [V] — the row's
  inner padding; shrink it (`PaddingValues(horizontal = 16.dp, vertical = 4.dp)`) to tighten a dense glass list.
- `startAction`, `endActions`, `bottomAction`, `holdDownState`, `enabled`.

Verified 0.9.4 signatures [V] (parameter **order** matters for positional calls):

```kotlin
// ArrowPreferenceKt.ArrowPreference  [V]
ArrowPreference(title, modifier, titleColor, summary, summaryColor,
                startAction, endActions, bottomAction, insideMargin, onClick, holdDownState, enabled)

// SwitchPreferenceKt.SwitchPreference  [V]
SwitchPreference(checked, onCheckedChange, title, modifier, titleColor, summary, summaryColor,
                 startAction, endActions, bottomAction, switchColors, insideMargin, holdDownState, enabled)

// RadioButtonPreferenceKt.RadioButtonPreference  [V]
RadioButtonPreference(title, selected, onClick, modifier, summary, colors, radioButtonColors,
                      startAction, endActions, radioButtonLocation, bottomAction, insideMargin,
                      holdDownState, enabled)
```

Row text styling is already theme-driven, so the actionable polish is spacing + separators:

```kotlin
// Transparent-by-nature preference row inside our glass card; separate with a themed divider.
ArrowPreference(
    title = title,
    summary = summary.takeIf { it.isNotEmpty() },
    titleColor = BasicComponentDefaults.titleColor(color = ink),
    summaryColor = BasicComponentDefaults.summaryColor(color = ink.copy(alpha = 0.7f)),
    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    startAction = leading,
    onClick = onClick,
)
MDivider(color = MiuixTheme.colorScheme.dividerLine)   // dividerLine is the themed separator slot [V]
```

---

## 4. `OverlayDialog` — container background, radius, scrim, translucency

**0.9.4 signature** [V] — `OverlayDialogKt.OverlayDialog-k3vBe-k`, 18 parameters, in this order:

```kotlin
OverlayDialog(
    show: Boolean,
    modifier: Modifier = Modifier,
    title: String? = null,
    titleColor: Color = DialogDefaults.titleColor(),      // default onBackground      [V]
    summary: String? = null,
    summaryColor: Color = DialogDefaults.summaryColor(),  // default onSurfaceSecondary[V]
    backgroundColor: Color = DialogDefaults.backgroundColor(), // default colorScheme.background [V]
    enableWindowDim: Boolean = true,
    onDismissRequest: (() -> Unit)? = null,
    onDismissFinished: (() -> Unit)? = null,
    outsideMargin: DpSize = DialogDefaults.outsideMargin,  // 12.dp, 12.dp   [V]
    insideMargin: DpSize = DialogDefaults.insideMargin,    // 24.dp, 24.dp   [V]
    defaultWindowInsetsPadding: Boolean = true,
    renderInRootScaffold: Boolean = true,
    maxWidth: Dp = DialogDefaults.MaxWidth,                // 420.dp         [V]
    cornerRadius: Dp? = null,
    content: @Composable () -> Unit,
)
```

Container / scrim facts:

- **Container fill**: `Modifier.squircleSurface(color = backgroundColor, cornerRadius = resolvedCornerRadius)`
  (upstream `DialogContentLayout.kt:384`; 0.9.4 bytecode contains exactly one `squircleSurface` +
  `getCornerRadius` in `DialogContentLayoutKt` [V]). No shadow [V].
- **Corner radius**: `cornerRadius = null` ⇒ derived: large screen → `DialogDefaults.CornerRadius` = **32.dp** [V];
  small screen → `(systemScreenCorner - outsideMargin.width).coerceIn(32.dp, 48.dp)`.
- **Scrim**: only when `enableWindowDim = true`; drawn as `drawRect(scrimColor)` full-screen
  (upstream `DialogContentLayout.kt:294`; 0.9.4 `DialogContentLayoutKt` has exactly one `drawRect` and one
  `getWindowDimming` [V]). Scrim base color is `MiuixTheme.colorScheme.windowDimming` [V] —
  light default `Color.Black.copy(alpha = 0.3f)`, dark `Color.Black.copy(alpha = 0.6f)`.
- **No `dimColor`, no `motion`, no `surface` parameter in 0.9.4** [V] (`javap` grep for `DialogMotion` in
  `OverlayDialogKt` = 0 hits; upstream `main` added all three at `OverlayDialog.kt:72-74`). [M]
  `DialogMotion` / `DialogSurfaceScope` classes are **absent** from the 0.9.4 artifacts.

Making it translucent in 0.9.4 — you must handle panel **and** scrim separately:

```kotlin
// Translucent panel, GLASS-friendly: kill the opaque scrim, tint the panel.
OverlayDialog(
    show = request != null,
    title = request?.title,
    summary = request?.message,
    backgroundColor = MiuixTheme.colorScheme.background.copy(alpha = 0.62f), // panel  (translucent)
    enableWindowDim = false,                    // scrim off — the only 0.9.4 lever
    cornerRadius = 28.dp,                       // optional; else 32.dp / derived 32..48
    onDismissRequest = dismiss,
) { ... }
```

If you want a dim *and* a translucent panel in 0.9.4, you cannot tint the scrim: either accept the stock
`windowDimming` (`enableWindowDim = true` + translucent `backgroundColor` → the scrim still sits behind the glass,
which usually kills the blur) or set `colorScheme.windowDimming = Color.Transparent` **globally** via the theme
(see §6) and keep `enableWindowDim = true`. [V] — `windowDimming` is a real theme slot, so that works.

---

## 5. Navigation runtime — `NavDisplay`, `NavTransitions`, `NavDisplayEffects`, `entry`

### `NavDisplay` [V]

Three overloads in 0.9.4 (`NavDisplayKt`): `(backStack, modifier, onBack, transition, effects, content)`,
`(navController, ...)`, and `(backStack, entryProvider, ...)`. Our call uses the first.

Defaults: `transition = NavTransitions.MiuixDefault`, `effects = NavDisplayEffects()`,
`onBack = { backStack.removeLastOrNull() }`. Parameter order is `backStack, modifier, onBack, transition, effects,
content` — **`modifier` is 2nd**, so a positional `NavDisplay(stack, Modifier.fillMaxSize(), ::back, ...)` matches
our current call. `content: NavEntryBuilder.() -> Unit`.

### `NavTransitions` presets — exactly three [V]

| preset | notes |
|---|---|
| `NavTransitions.MiuixDefault` | `navGraphicsTransition(opaqueDepth = 1f)`; the stock slide+fade |
| `NavTransitions.Modal` | `navGraphicsTransition(opaqueDepth = 2f)`; bottom-up modal presentation |
| `NavTransitions.None` | `opaqueDepth = 1f, dismissDirection = NavSwipeDirection.None`; no transition |

`NavSwipeDirection` values [V]: `None, LeftToRight, RightToLeft, TopToBottom, BottomToTop`.

### `NavDisplayEffects` — all six fields [V]

```kotlin
data class NavDisplayEffects(
    val enableCornerClip: Boolean = true,
    val cornerClipRadius: Dp = 0.dp,
    val cornerClipMode: NavCornerClipMode = NavCornerClipMode.Leading, // {Leading, All} [V]
    val dimAmount: Float = 0.5f,
    val blockInputDuringTransition: Boolean = false,
    val backdropColor: Color = Color.Unspecified,
)
```
Companion presets [V]: `NavDisplayEffects.Default` (= all defaults) and `NavDisplayEffects.None`.

**`backdropColor` can absolutely be transparent — and by default it already is.** `Color.Unspecified` means
*no backdrop is drawn at all*. The field is documented as "solid color drawn behind every entry layer … pass the
theme background … `Color.Unspecified` (default) draws no backdrop."

> **Actionable bug in our app** (`ElysiaApp.kt:157`): we pass
> `backdropColor = MaterialTheme.colorScheme.background` — an **opaque** color. During card-style/`Modal`
> transitions the layers scale below full size and that opaque backdrop is what shows, so the glass page can
> never reveal anything behind it. For a glass look, prefer **not** passing it (or pass `Color.Transparent`):
>
> ```kotlin
> effects = NavDisplayEffects(
>     blockInputDuringTransition = true,
>     dimAmount = 0.35f,              // soften the transition scrim (0f disables)
>     // backdropColor omitted => Color.Unspecified => no backdrop
> )
> ```

### `entry<T>(...)` / `swipeDismiss` [V]

```kotlin
inline fun <reified T : NavKey> entry(
    noinline contentKey: ((T) -> Any)? = null,
    transition: NavTransition? = null,
    swipeDismiss: NavSwipeDirection? = null,   // null => inherit NavDisplay's transition default
    metadata: Map<String, Any> = emptyMap(),
    noinline content: @Composable (T) -> Unit,
)
```
Bytecode-confirmed present in 0.9.4 as `NavEntryBuilder.entry(Function1, NavTransition, NavSwipeDirection, Map,
Function3)` + `entry$default`. `swipeDismiss` is `NavSwipeDirection?` — `null` inherits, `None` disables the
interactive swipe for that entry, `LeftToRight`/`RightToLeft`/`TopToBottom`/`BottomToTop` pick the physical drag
direction (not auto-mirrored by layout direction — our app computes it from `LocalLayoutDirection`, which is right).

```kotlin
entry<Page.Detail>(
    transition = NavTransitions.Modal,
    swipeDismiss = NavSwipeDirection.TopToBottom,   // bottom-sheet feel
) { page -> DetailScreen(page) }
```

---

## 6. Theme — `MiuixTheme(colors = ...)`, `lightColorScheme` / `darkColorScheme`

**`MiuixTheme`** [V] has exactly two overloads, each with 3 params:
`MiuixTheme(controller: ThemeController, textStyles: TextStyles = ..., content)` and
**`MiuixTheme(colors: Colors, textStyles: TextStyles = ..., content)`** — ours uses the `colors` one, correct.

`lightColorScheme` and `darkColorScheme` each take **53** `Color` parameters [V] (both `-KOU1aag` descriptors), in
this order — full list, verified identical in 0.9.4 and upstream:

```
 1 primary                 14 primaryContainer          27 onSecondaryContainerVariant  40 disabledOnSurface
 2 onPrimary               15 onPrimaryContainer         28 tertiaryContainer            41 surfaceContainer
 3 primaryVariant          16 secondary                 29 onTertiaryContainer          42 onSurfaceContainer
 4 onPrimaryVariant        17 onSecondary               30 tertiaryContainerVariant     43 onSurfaceContainerVariant
 5 error                   18 secondaryVariant          31 background                   44 surfaceContainerHigh
 6 onError                 19 onSecondaryVariant        32 onBackground                 45 onSurfaceContainerHigh
 7 errorContainer          20 disabledSecondary         33 onBackgroundVariant          46 surfaceContainerHighest
 8 onErrorContainer        21 disabledOnSecondary       34 surface                      47 onSurfaceContainerHighest
 9 disabledPrimary         22 disabledSecondaryVariant  35 onSurface                    48 outline
10 disabledOnPrimary       23 disabledOnSecondaryVariant 36 surfaceVariant              49 dividerLine
11 disabledPrimaryButton   24 secondaryContainer        37 onSurfaceSecondary           50 windowDimming
12 disabledOnPrimaryButton 25 onSecondaryContainer       38 onSurfaceVariantSummary      51 sliderKeyPoint
13 disabledPrimarySlider   26 secondaryContainerVariant 39 onSurfaceVariantActions      52 sliderKeyPointForeground
                                                         (40..)                          53 sliderBackground
```

All 53 are also exposed as `Colors` getters [V], plus `updateColorsFrom(from, to)` for animated theme changes [V].

### Which slots actually drive Card / Preference / Dialog surfaces

| surface | slot | where proven |
|---|---|---|
| `Card` container | **`surfaceContainer`** | [V] `CardDefaults.defaultColors` bytecode → `getSurfaceContainer` |
| `Card` content | **`onSurfaceContainer`** | [V] bytecode → `getOnSurfaceContainer` |
| Preference title | `onBackground` | [V] `BasicComponentDefaults.titleColor` |
| Preference summary | `onSurfaceVariantSummary` | [V] `BasicComponentDefaults.summaryColor` |
| Preference chevron | `onSurfaceVariantActions` | upstream `ArrowPreference.kt:117` |
| Dialog panel | **`background`** (via `DialogDefaults.backgroundColor()`) | [V] bytecode → `getBackground-0d7_KjU` |
| Dialog title / summary | `onBackground` / `onSurfaceSecondary` | [V] `DialogDefaults` bytecode |
| Dialog scrim | **`windowDimming`** | [V] `DialogContentLayoutKt` → `getWindowDimming` |
| Divider | `dividerLine` | themed separator slot [V] |
| Button (default) | `secondaryVariant` + `onSecondaryVariant` | [V] `buttonColors` bytecode |
| Button (primary) | `primary` + `onPrimary` | [V] `buttonColorsPrimary` bytecode |
| Error cards | `errorContainer` / `onErrorContainer` | [V] |

Note `surfaceContainerHigh` / `surfaceContainerHighest` exist but **Card/Preference/Dialog do not use them** — they
are for elevated components (menus/popups). `secondaryContainer` is a *button/chip-ish* accent, **not** the card
surface; setting it will not change Card backgrounds.

```kotlin
// Glass-first theme: keep slots opaque (text contrast) and let our own layers add alpha.
val miuix = if (night) miuixDarkColors(
    primary = primary, onPrimary = onPrimary, primaryVariant = primary,
    disabledPrimaryButton = lerp(primary, Color.Black, 0.65f),
    surface = if (amoled) Color.Black else Color(0xff121212),
    surfaceContainer = if (amoled) Color(0xff101010) else Color(0xff242424),
    windowDimming = Color.Transparent,   // [V] real slot: makes every dialog scrim vanish globally
    // ...
) else miuixLightColors(/* ... */)
MiuixTheme(colors = miuix) { content() }
```

Prefer tinting at the **component** level (`CardDefaults.defaultColors(color = ...copy(alpha = ...))`,
`ButtonDefaults.buttonColors(color = ...)`) over baking alpha into theme slots: theme slots are shared by text
(`onSurfaceContainer` etc.) and putting alpha there degrades contrast everywhere.

---

## 7. Built-in "glass" / blur / backdrop integration?

**Not in 0.9.4.** [V] A filename grep for `glass|blur|backdrop|haze` across every extracted 0.9.4 class returns
**zero** hits, and the Gradle cache contains no `miuix-glass` / `miuix-blur` artifact
(present modules: `miuix-core`, `miuix-nav`, `miuix-preference`, `miuix-shader`, `miuix-squircle`, `miuix-ui`).

Upstream `main` **does** have a full glass story — [M] **only in main, do not use**:

- `miuix-glass/` module: `GlassCard`, `GlassPanel`, `GlassDialog`, `GlassDialogSurface`, `GlassBottomSheet`,
  `GlassNavigationBar`, `GlassTabRow`, `GlassTextField`, `GlassIconButton`, `GlassPopup*`, `GlassMotion`,
  `GlassPress`, `glassSurface(backdrop, visuals, cornerRadius)` (`miuix-glass/.../glass/GlassSurface.kt`).
- `miuix-blur/` module, `miuix-glass-icons/`.
- In `main`, `OverlayDialog` gained `dimColor`, `motion: DialogMotion` (incl. `DialogMotion.Glass`) and
  `surface: (@Composable DialogSurfaceScope.() -> Modifier)?` — the sanctioned hook for a custom glass panel
  (`miuix-ui/.../overlay/OverlayDialog.kt:72-74`, `DialogContentLayout.kt:384`). None of these classes exist in
  0.9.4.
- `miuix-ui` popups in `main` merely *document* "pass `glassSurface(...)` from `miuix-glass`" — no built-in glass.

**Conclusion:** our `com.kyant.backdrop` approach (`rememberLayerBackdrop` + our own
`shadow`/`clip`/`background`/`border` + transparent Miuix fills) is the correct path on 0.9.4. There is nothing in
the artifact to adopt, and nothing to fight.

---

## Appendix — reproduction commands

```bash
# 0.9.4 truth source (WSL)
for a in ~/.gradle/caches/modules-2/files-2.1/top.yukonga.miuix.kmp/*/0.9.4/*/*.aar; do
  n=$(basename "$a" .aar); mkdir -p /tmp/mx/$n
  unzip -o -q "$a" classes.jar -d /tmp/mx/$n
  (cd /tmp/mx/$n && unzip -o -q classes.jar -d cls)
done

# shadows / fills
javap -p -c /tmp/mx/miuix-ui/cls/top/yukonga/miuix/kmp/basic/ButtonKt.class | grep -oE 'squircleSurface|shadow|Surface|background'
javap -p -c /tmp/mx/miuix-ui/cls/top/yukonga/miuix/kmp/basic/CardKt.class   | grep -oE 'squircleSurface|shadow|Surface|background'
# signatures
javap -p /tmp/mx/miuix-ui/cls/top/yukonga/miuix/kmp/basic/{ButtonKt,ButtonDefaults,CardKt,CardDefaults}.class
javap -p /tmp/mx/miuix-ui/cls/top/yukonga/miuix/kmp/overlay/OverlayDialogKt.class
javap -p /tmp/mx/miuix-ui/cls/top/yukonga/miuix/kmp/theme/{Colors,MiuixThemeKt}.class
javap -p /tmp/mx/miuix-nav/cls/top/yukonga/miuix/kmp/nav/core/{NavDisplayEffects,NavEntryBuilder}.class
javap -p /tmp/mx/miuix-nav/cls/top/yukonga/miuix/kmp/nav/transition/NavTransitions.class
```

## Appendix — 0.9.4 vs upstream `main` API drift (all [M] = unavailable to us)

| API | 0.9.4 | upstream `main` |
|---|---|---|
| `OverlayDialog` params | 18 (no `dimColor`, `motion`, `surface`) [V] | 21 (+`dimColor`, `motion`, `surface`) |
| `DialogMotion` / `DialogSurfaceScope` | absent [V] | present |
| `miuix-glass` / `miuix-blur` / `miuix-glass-icons` | absent [V] | present |
| `Button` fill helper | `squircleSurface` [V] | `squircleSurface` (same single call) |
| `NavTransitions` presets | 3 [V] | 3 |
| `NavDisplayEffects` fields | 6 [V] | 6 |
| Theme slots | 53 [V] | 53 |
