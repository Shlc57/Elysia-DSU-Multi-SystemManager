package dev.multisystem.client

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import kotlinx.serialization.Serializable

@Serializable
internal sealed interface Page {
    @Serializable data object Main : Page
    @Serializable data object Theme : Page
    @Serializable data object About : Page
    @Serializable data object Import : Page
    @Serializable data object Sources : Page
    @Serializable data object CompatibilityFlash : Page
}

private fun pageTitle(page: Page): String = when (page) {
    Page.Main -> "Elysia 多系统工具箱"
    Page.Theme -> "主题设置"
    Page.About -> "关于"
    Page.Import -> "添加镜像"
    Page.Sources -> "开源项目"
    Page.CompatibilityFlash -> "备份并刷入引导分区"
}

@Composable
internal fun ElysiaApp(
    model: ManagerViewModel,
    onFiles: () -> Unit,
    onSelectionReady: (() -> Unit) -> Unit,
    onOpenUrl: (String) -> Unit,
    onJoinGroup: () -> Unit,
) {
    var stack by remember { mutableStateOf(listOf<Page>(Page.Main)) }
    var tab by remember { mutableIntStateOf(0) }
    val page = stack.last()

    // 顶栏与内容同步：返回时等转场收尾再切换标题与返回键，避免两者挤在同一帧。
    var barPage: Page by remember { mutableStateOf(Page.Main) }
    LaunchedEffect(page) {
        if (page == Page.Main && barPage != Page.Main) {
            kotlinx.coroutines.delay(280)
        }
        barPage = page
    }

    fun push(target: Page) {
        if (target !in stack) stack = stack + target
    }

    fun back() {
        if (page == Page.CompatibilityFlash && model.busy) return
        if (stack.size > 1) stack = stack.dropLast(1)
    }

    SideEffect {
        onSelectionReady {
            stack = listOf(Page.Main)
            tab = 0
        }
    }

    BackHandler(enabled = stack.size > 1 || (page == Page.Main && tab != 0)) {
        if (stack.size > 1) back() else tab = 0
    }

    ElysiaTheme(model) {
        ElysiaScaffold(
            title = pageTitle(barPage),
            showBack = barPage != Page.Main,
            onBack = ::back,
            tab = if (barPage == Page.Main) tab else null,
            onTab = { tab = it },
        ) { _ ->
            StackScene(stack = stack) { target ->
                Screen {
                    when (target) {
                        Page.Main -> MainTabs(model, tab, ::push)
                        Page.Theme -> ThemeScreen(model)
                        Page.About -> AboutScreen(onOpenUrl, onJoinGroup) { push(Page.Sources) }
                        Page.Import -> ImportScreen(model, onFiles)
                        Page.Sources -> SourcesScreen(onOpenUrl)
                        Page.CompatibilityFlash -> CompatibilityFlashScreen(model) {
                            model.resetCompatibilityFlash()
                            stack = listOf(Page.Main)
                            tab = 0
                        }
                    }
                }
            }
            ConfirmationDialog(model)
        }
    }
}

/** 导航条目必须有界：转场的缩放以条目大小为基准，内容不能反过来撑开条目。 */
@Composable
private fun Screen(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(LocalPageBackground.current)) { content() }
}

@Composable
private fun MainTabs(
    model: ManagerViewModel,
    tab: Int,
    push: (Page) -> Unit,
) {
    when {
        tab != 0 -> SettingsScreen(model, onTheme = { push(Page.Theme) }, onAbout = { push(Page.About) })
        model.mode == ManagerMode.Compatibility -> CompatibilityScreen(model) {
            model.resetCompatibilityFlash()
            push(Page.CompatibilityFlash)
            model.startCompatibilityFlash()
        }
        else -> HomeScreen(model) { push(Page.Import) }
    }
}

@Composable
private fun ConfirmationDialog(model: ManagerViewModel) {
    val request = model.confirmation
    val dismiss = { model.confirmation = null }
    val rename = request?.action == "rename"
    val label = when (request?.action) {
        "switch" -> "切换并重启"
        "return" -> "回主系统"
        "delete" -> "删除"
        "rename" -> "保存名称"
        "install" -> "安装"
        "info" -> "知道了"
        else -> "确认"
    }
    val info = request?.action == "info"
    ElysiaDialog(
        visible = request != null,
        title = request?.title,
        message = request?.message,
        confirmLabel = label,
        onConfirm = { if (info) dismiss() else model.executeConfirmation() },
        onDismiss = dismiss,
        cancelLabel = if (info) "关闭" else "取消",
        confirmEnabled = !rename || (model.renameInput.isNotBlank() && model.renameError.isEmpty()),
        content = if (rename) {
            {
                ElysiaField(model.renameInput, "新系统名称", model::updateRenameInput)
                if (model.renameError.isNotEmpty()) ElysiaNote(model.renameError, error = true)
            }
        } else null,
    )
}
