package dev.multisystem.client

import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection

/*
 * 堆栈场景转场。生命周期交给 AnimatedContent，视觉参数对齐参考实现：
 * 退出层压缩到 0.74、左移 6% 宽度、按压缩量模糊（最大 24dp，二次曲线）；
 * 进入层从 0.5 缩放 + 整屏宽度从右侧推入，圆角按 1 - p^8 收敛到 0。
 * 弹簧 stiffness 300 / DampingRatioNoBouncy，与参考实现一致。
 */

private const val StackSpringStiffness = 300f
private const val ProgressVisibility = 0.0005f

private fun stackSpring() = spring<Float>(
    stiffness = StackSpringStiffness,
    dampingRatio = Spring.DampingRatioNoBouncy,
    visibilityThreshold = ProgressVisibility,
)

/**
 * 只负责在 [stack] 顶层变化时播放堆栈场景；页面状态由调用方持有。
 * 进入层与退出层各自读取自己的进度，动画结束后由 AnimatedContent 移除退出层。
 */
@Composable
internal fun StackScene(
    stack: List<Page>,
    content: @Composable (Page) -> Unit,
) {
    val direction = LocalLayoutDirection.current
    AnimatedContent(
        targetState = stack.last(),
        transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        label = "stackScene",
        modifier = Modifier.fillMaxSize().background(LocalPageBackground.current),
    ) { target ->
        val progress by transition.animateFloat(
            transitionSpec = { stackSpring() },
            label = "stackProgress",
        ) { state -> if (state == EnterExitState.Visible) 1f else 0f }

        // 退出层的 targetState 是 PostExit，进入层是 Visible。
        // 层身份在首次组合时固定：PreEnter 说明这层是刚进入的，Visible 说明它正在退出。
        val entering = remember(target) { transition.currentState == EnterExitState.PreEnter }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val frame = stackPageTransform(progress, entering, size.width, density, direction)
                scaleX = frame.scale
                scaleY = frame.scale
                translationX = frame.translationX
                shape = RoundedCornerShape(frame.radiusPx)
                clip = frame.radiusPx > 0.5f
                compositingStrategy = if (entering) androidx.compose.ui.graphics.CompositingStrategy.Auto
                    else androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                renderEffect = if (frame.blurPx > 0.1f) RenderEffect
                    .createBlurEffect(frame.blurPx, frame.blurPx, Shader.TileMode.CLAMP)
                    .asComposeRenderEffect() else null
            },
        ) { content(target) }
    }
}
