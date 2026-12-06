package dev.multisystem.client

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Color

// 页面内容只依赖设计系统契约。

private val paletteStyles = listOf("TonalSpot", "Neutral", "Vibrant", "Expressive",
    "Rainbow", "FruitSalad", "Monochrome", "Fidelity")

@Composable
internal fun HomeScreen(model: ManagerViewModel, onImport: () -> Unit) {
    val status = model.snapshot
    val slots = model.installedSlots
    ElysiaContent {
        StatusCard(model)
        AnimatedVisibility(visible = model.error.isNotBlank(),
            enter = fadeIn(tween(200)) + expandVertically(tween(240)),
            exit = fadeOut(tween(150)) + shrinkVertically(tween(200))) {
            ElysiaCard(CardTone.Warning) { ElysiaText(model.error, 14) }
        }
        if (status?.rootGranted != true) {
            ElysiaButton("请求 Root 授权", model::requestRoot, enabled = !model.busy, fill = true)
        }
        ElysiaSection(title = "设备信息") {
            item { shape -> ElysiaInfoRow("设备型号", model.deviceLabel, shape) }
            item { shape ->
                ElysiaInfoRow("gsi_tool",
                    status?.gsiToolPath?.ifEmpty { "未检测到" } ?: "检测中", shape)
            }
            item { shape ->
                ElysiaInfoRow("可用空间",
                    status?.freeBytes?.takeIf { it > 0 }?.let(::formatBytes) ?: "未知", shape)
            }
        }
        InstallCard(model, onImport)
        if (status?.runningDsu == true) {
            ElysiaNote("当前运行 DSU；安装新槽位前需要先回到主系统。")
            ElysiaButton("回主系统", model::confirmReturn, enabled = !model.busy, primary = false, fill = true)
        }
        AnimatedVisibility(visible = model.pendingNames.isNotEmpty(),
            enter = fadeIn(tween(220)) + expandVertically(tween(260)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(220))) {
            ElysiaCard {
                ElysiaText("待安装镜像", 16, bold = true)
                Spacer(Modifier.height(8.dp))
                model.pendingNames.forEach { ElysiaText(it, 13, muted = true) }
                Spacer(Modifier.height(12.dp))
                ElysiaButton("清除镜像", model::clearSelection, enabled = !model.busy, primary = false, fill = true)
            }
        }
        AnimatedVisibility(visible = model.serviceBusy && model.installMessage.isNotEmpty(),
            enter = fadeIn(tween(220)) + expandVertically(tween(260)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(220))) {
            ElysiaCard {
                ElysiaText(model.installMessage, 14)
                if (model.installPartitionProgress >= 0) {
                    ElysiaText("当前分区 ${model.installPartitionProgress}%", 12, muted = true)
                    ElysiaProgress(model.installPartitionProgress / 100f)
                }
                if (model.installProgress >= 0) {
                    ElysiaText("${model.installProgressLabel} ${model.installProgress}%", 12, muted = true)
                    ElysiaProgress(model.installProgress / 100f)
                } else if (model.serviceBusy) {
                    ElysiaProgress(-1f)
                }
                if (model.installProgressDetail.isNotEmpty()) ElysiaText(model.installProgressDetail, 12, muted = true)
                if (model.installTimingDetail.isNotEmpty()) ElysiaText(model.installTimingDetail, 12, muted = true)
            }
        }
        ElysiaHeading("已安装系统", "${slots.size} 个槽位")
        if (slots.isEmpty()) {
            ElysiaNote(if (model.loading) "正在检测设备…" else "暂无已安装系统，或尚未授予 Root 权限。")
        }
        if (status != null) slots.forEach { slot ->
            ElysiaCard(if (slot.active) CardTone.Positive else CardTone.Neutral) {
                SlotContent(slot, status, model)
            }
        }
    }
}

@Composable
private fun StatusCard(model: ManagerViewModel) {
    val status = model.snapshot
    val tone = when {
        status == null -> CardTone.Neutral
        status.ready() -> CardTone.Positive
        else -> CardTone.Warning
    }
    ElysiaCard(tone) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ElysiaText("当前系统", 12, muted = true, modifier = Modifier.weight(1f))
            ElysiaButton(if (model.loading) "检测中…" else "刷新", model::refresh,
                enabled = !model.busy, primary = false)
        }
        Spacer(Modifier.height(4.dp))
        ElysiaText(model.currentSlot, 24, bold = true)
        Spacer(Modifier.height(2.dp))
        ElysiaText("${model.deviceLabel} · 版本 ${BuildConfig.VERSION_NAME}", 12, muted = true)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ElysiaPill(if (status?.rootGranted == true) "Root 已授权" else "Root 未授权")
            ElysiaPill(if (status?.gsiToolAvailable == true) "DSU 就绪" else "DSU 未就绪")
        }
        Spacer(Modifier.height(16.dp))
        ElysiaText("运行模式", 12, muted = true)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ElysiaChip(ManagerMode.Standard.title, model.mode == ManagerMode.Standard,
                { model.updateMode(ManagerMode.Standard) }, enabled = !model.busy, modifier = Modifier.weight(1f))
            ElysiaChip(ManagerMode.Compatibility.title, model.mode == ManagerMode.Compatibility,
                { model.updateMode(ManagerMode.Compatibility) }, enabled = !model.busy, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun InstallCard(model: ManagerViewModel, onImport: () -> Unit) {
    ElysiaCard {
        ElysiaText("镜像安装", 16, bold = true)
        Spacer(Modifier.height(4.dp))
        ElysiaText("创建新的命名槽位与独立 userdata", 12, muted = true)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ElysiaButton("添加镜像", onImport, enabled = model.canAdd, modifier = Modifier.weight(1f))
            ElysiaButton("安装系统", model::confirmInstall, enabled = model.canInstall,
                primary = false, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SlotContent(slot: SystemSlot, status: MultiSystemBackend.Snapshot, model: ManagerViewModel) {
    ElysiaText(slot.name, 18, bold = true)
    Spacer(Modifier.height(2.dp))
    ElysiaText("DSU · ${slot.sizeLabel()}", 12, muted = true)
    ElysiaText("构建时间：${slot.buildTimeLabel()}", 12, muted = true)
    if (slot.partitions.isNotEmpty()) ElysiaText("分区：${slot.partitions}", 12, muted = true)
    val state = when {
        slot.state == "INSTALL_INCOMPLETE" -> "安装未完成"
        slot.active -> "正在运行"
        slot.selected -> "下次启动目标"
        slot.bootable -> "可启动"
        slot.state == "DETAILS_UNAVAILABLE" -> "详情暂不可读"
        else -> "完整性未核验"
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ElysiaPill(state)
        ElysiaPill(if (slot.dataIsolated) "独立 userdata" else "userdata 未核验")
    }
    if (!slot.active) {
        Spacer(Modifier.height(12.dp))
        ElysiaButton(if (status.runningDsu) "切换到此系统并重启" else "启动此系统并重启",
            { model.confirmSwitch(slot) }, enabled = model.canSwitch(slot), fill = true)
        if (!status.runningDsu) {
            Spacer(Modifier.height(8.dp))
            ElysiaButton("重命名", { model.confirmRename(slot) },
                enabled = !model.busy, primary = false, fill = true)
            Spacer(Modifier.height(8.dp))
            ElysiaButton("删除该槽位", { model.confirmDelete(slot) },
                enabled = !model.busy, primary = false, fill = true)
        }
    }
}

@Composable
internal fun SettingsScreen(model: ManagerViewModel, onTheme: () -> Unit, onAbout: () -> Unit) {
    ElysiaContent {
        ElysiaSection(title = "外观") {
            item { shape ->
                ElysiaNavRow("界面风格与主题", "颜色模式、调色板与强调色",
                    onTheme, ElysiaIcons.Theme, shape)
            }
        }
        ElysiaCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ElysiaText("安装日志", 16, bold = true, modifier = Modifier.weight(1f))
                ElysiaButton("清空", model::confirmClearLogs, enabled = !model.busy, primary = false)
                Spacer(Modifier.size(4.dp))
                ElysiaButton("导出", model::exportLogs, enabled = !model.busy, primary = false)
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(min = 48.dp, max = 212.dp)) {
                if (model.logs.isEmpty()) {
                    item { ElysiaText("暂无操作记录", 13, muted = true) }
                }
                items(model.logs) { line ->
                    SelectionContainer {
                        ElysiaText(line, 13, modifier = Modifier.padding(vertical = 6.dp))
                    }
                }
            }
        }
        ElysiaSection {
            item { shape ->
                ElysiaNavRow("关于 Elysia", "版本 ${BuildConfig.VERSION_NAME}", onAbout,
                    ElysiaIcons.Info, shape)
            }
            item { shape ->
                ElysiaNavRow("安全策略", "镜像写入与槽位保护", model::showSafety,
                    ElysiaIcons.Log, shape)
            }
        }
        if (model.error.isNotBlank()) ElysiaNote(model.error, error = true)
    }
}

@Composable
internal fun ThemeScreen(model: ManagerViewModel) {
    var showPalette by remember { mutableStateOf(false) }
    ElysiaChoiceDialog(
        visible = showPalette,
        title = "调色板风格",
        values = paletteStyles,
        selected = paletteStyles.indexOf(model.paletteStyle).coerceAtLeast(0),
        onSelect = { model.updatePaletteStyle(paletteStyles[it]) },
        onDismiss = { showPalette = false },
    )
    ElysiaContent {
        ElysiaSection(title = "颜色模式") {
            listOf("跟随系统", "浅色", "深色", "AMOLED").forEachIndexed { index, name ->
                item { shape ->
                    ElysiaChoiceRow(name, model.themeMode == index, { model.setTheme(index) }, shape)
                }
            }
        }
        ElysiaSection(title = "配色方案",
            footer = "由系统强调色生成，切换后全局生效。") {
            item { shape ->
                ElysiaNavRow("调色板风格", model.paletteStyle, { showPalette = true },
                    ElysiaIcons.Theme, shape)
            }
        }
    }
}

@Composable
internal fun ImportScreen(model: ManagerViewModel, onFiles: () -> Unit) {
    ElysiaContent {
        ElysiaCard {
            ElysiaField(model.slotInput, "DSU 槽位命名", model::setSlot)
            Spacer(Modifier.height(8.dp))
            AnimatedVisibility(visible = model.slotError.isNotEmpty(),
                enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(180))) {
                ElysiaNote(model.slotError, error = true)
            }
            if (model.slotError.isEmpty()) ElysiaText("支持中文、字母、数字和下划线，最多 48 个字符", 12, muted = true)
            Spacer(Modifier.height(16.dp))
            ElysiaField(model.userdataInput, "DSU 用户空间（GiB）", model::setUserdata, number = true)
        }
        ElysiaButton("选择镜像或 ZIP", onFiles,
            enabled = !model.busy && model.snapshot?.runningDsu != true, fill = true)
        ElysiaNote("支持 system.img、分区 ZIP 和 super.img（含 sparse、.gz）。不支持 payload.bin、boot/vbmeta 或整包 OTA。")
        AnimatedVisibility(visible = model.error.isNotBlank(),
            enter = fadeIn(tween(180)) + expandVertically(tween(220)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180))) {
            ElysiaNote(model.error, error = true)
        }
    }
}

@Composable
internal fun AboutScreen(onOpenUrl: (String) -> Unit, onJoinGroup: () -> Unit, onSources: () -> Unit) {
    ElysiaContent {
        Column(Modifier.fillMaxWidth().padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.elysia_icon), contentDescription = "Elysia 图标",
                modifier = Modifier.size(96.dp).clip(RoundedCornerShape(24.dp)))
            Spacer(Modifier.height(20.dp))
            ElysiaText("Elysia 多系统工具箱", 22, bold = true)
            Spacer(Modifier.height(4.dp))
            ElysiaText("版本 ${BuildConfig.VERSION_NAME}", 14, muted = true)
        }
        ElysiaSection {
            item { shape ->
                ElysiaNavRow("在 GitHub 查看源码", "",
                    { onOpenUrl("https://github.com/Shlc57/Elysia-DSU-Multi-SystemManager") },
                    ElysiaIcons.Source, shape)
            }
            item { shape ->
                ElysiaNavRow("加入 QQ 群", "", onJoinGroup, ElysiaIcons.Log, shape)
            }
            item { shape ->
                ElysiaNavRow("开源项目", "依赖与源码参考", onSources, ElysiaIcons.Source, shape)
            }
            item { shape ->
                ElysiaNavRow("DSU-Permissive v0.7.0", "DSU 启动期兼容辅助 · 源码与说明",
                    { onOpenUrl(CompatibilityTool.SOURCE) }, ElysiaIcons.Source, shape)
            }
        }
    }
}

@Composable
internal fun CompatibilityScreen(model: ManagerViewModel, onFlash: () -> Unit) {
    val options = model.compatibilityOptions
    ElysiaContent {
        StatusCard(model)
        ElysiaSection(title = "启动期辅助") {
            item { shape ->
                ElysiaToggleRow("SELinux 启动期辅助", "仅用于 DSU 启动期，不持续拦截 setenforce",
                    options.selinux, !model.busy,
                    { model.updateCompatibilityOptions(options.copy(selinux = it)) }, shape)
            }
            item { shape ->
                ElysiaToggleRow("AVB 启动期辅助", "临时调整 first-stage PID 1 读取视图，不签名 vbmeta",
                    options.avb, !model.busy,
                    { model.updateCompatibilityOptions(options.copy(avb = it)) }, shape)
            }
            item { shape ->
                ElysiaToggleRow("dm-verity 表辅助", "高级选项，默认关闭，依赖 AVB 辅助",
                    options.verity, !model.busy && options.avb,
                    { model.updateCompatibilityOptions(options.copy(verity = it)) }, shape)
            }
        }
        ElysiaButton(if (model.busy) "正在准备…" else "备份、生成并刷入引导分区", onFlash,
            enabled = !model.busy, fill = true)
    }
}

@Composable
internal fun CompatibilityFlashScreen(model: ManagerViewModel, onComplete: () -> Unit) {
    val options = model.compatibilityOptions
    val progress = model.compatibilityFlashProgress
    val result = model.compatibilityFlashResult
    BackHandler(enabled = model.busy && result == null) { }
    ElysiaContent {
        ElysiaCard(CardTone.Warning) {
            ElysiaText("危险操作：写入 boot/init_boot", 17, bold = true)
            Spacer(Modifier.height(6.dp))
            ElysiaText("将先完整备份目标分区，再生成并校验补丁，随后写入并回读校验。刷写失败或校验未通过时请勿重启。管理器不会自动重启。", 13)
        }
        ElysiaCard {
            ElysiaText("本次设置", 17, bold = true)
            ElysiaText("SELinux ${if (options.selinux) "开" else "关"} · AVB ${if (options.avb) "开" else "关"} · dm-verity ${if (options.verity) "开" else "关"}", 12, muted = true)
        }
        AnimatedVisibility(visible = progress != null,
            enter = fadeIn(tween(220)) + expandVertically(tween(260)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(220))) {
            val current = progress ?: return@AnimatedVisibility
            ElysiaCard {
                val phase = current.phase
                ElysiaText(if (result == null) phase.title + "…" else if (result.succeeded)
                    "刷入和回读校验完成" else "操作未完成", 17, bold = true)
                if (model.busy) {
                    ElysiaProgress(-1f)
                    ElysiaText("等待脚本报告下一阶段；请勿退出或重启。", 12, muted = true)
                }
                CompatibilityFlashPhase.entries.forEachIndexed { index, step ->
                    val marker = when {
                        index < phase.ordinal || result?.succeeded == true -> "✓"
                        index == phase.ordinal && result == null -> "●"
                        index == phase.ordinal -> "!"
                        else -> "○"
                    }
                    ElysiaText("$marker  ${step.title}", 13,
                        color = if (index <= phase.ordinal) LocalAccent.current else LocalMuted.current)
                }
                current.backupPath?.let { path ->
                    ElysiaText("原始备份文件", 12, bold = true)
                    SelectionContainer { ElysiaText(path, 12) }
                } ?: current.backupDirectory?.let { ElysiaText("备份目录：$it", 11, muted = true) }
            }
        }
        AnimatedVisibility(visible = progress == null && result == null,
            enter = fadeIn(tween(200)) + expandVertically(tween(220)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180))) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ElysiaCard {
                    ElysiaText("等待操作", 16, bold = true)
                    ElysiaText("尚无执行输出。", 13)
                }
                ElysiaButton("返回首页", onComplete, enabled = !model.busy, primary = false, fill = true)
            }
        }
        AnimatedVisibility(visible = result != null,
            enter = fadeIn(tween(240)) + expandVertically(tween(300)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(220))) {
            val done = result ?: return@AnimatedVisibility
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ElysiaCard(if (done.succeeded) CardTone.Positive else CardTone.Warning) {
                    ElysiaText(if (done.succeeded) "执行完毕" else "执行未成功", 17, bold = true)
                    if (done.succeeded) {
                        ElysiaText("请保存下面的原始备份地址。管理器没有重启设备。", 13)
                        done.progress.backupPath?.let { path -> SelectionContainer { ElysiaText(path, 12, bold = true) } }
                    } else ElysiaText("请勿重启。原始备份目录：${done.progress.backupDirectory ?: "请查看脚本输出"}", 13)
                    SelectionContainer { ElysiaText(done.detail, 11, muted = true) }
                }
                ElysiaButton(if (done.succeeded) "完成，返回首页" else "返回首页", onComplete,
                    enabled = !model.busy, fill = true)
            }
        }
    }
}

@Composable
internal fun SourcesScreen(onOpenUrl: (String) -> Unit) {
    val projects = listOf(
        Triple("Jetpack Compose", "Apache-2.0", "https://github.com/androidx/androidx"),
        Triple("Material 3", "Apache-2.0", "https://github.com/androidx/androidx"),
        Triple("COUI-Kit", "MPL-2.0", "https://github.com/ItosEO/COUI-Kit"),
        Triple("MaterialKolor", "Apache-2.0", "https://github.com/jordond/MaterialKolor"),
        Triple("KernelSU Manager（界面参考）", "GPL-3.0", "https://github.com/KOWX712/KernelSU"),
        Triple("Material Icons（源码参考）", "Apache-2.0", "https://github.com/google/material-design-icons"),
        Triple("Kotlin Coroutines", "Apache-2.0", "https://github.com/Kotlin/kotlinx.coroutines"),
        Triple("Kotlin Serialization", "Apache-2.0", "https://github.com/Kotlin/kotlinx.serialization"),
        Triple("DSUManager 镜像解析", "MIT", "https://github.com/XZY-01/DSUManager"),
    )
    ElysiaContent {
        ElysiaNote("应用依赖与源码参考。标注“未直接依赖”的项目仅提供源码入口。")
        ElysiaSection {
            projects.forEach { (name, license, url) ->
                item { shape -> ElysiaNavRow(name, license, { onOpenUrl(url) }, ElysiaIcons.Source, shape) }
            }
        }
    }
}
