package dev.multisystem.client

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.first

// 页面内容只依赖设计系统契约，两种风格共用同一份信息结构。

private val paletteStyles = listOf("TonalSpot", "Neutral", "Vibrant", "Expressive",
    "Rainbow", "FruitSalad", "Monochrome", "Fidelity")

@Composable
internal fun HomeScreen(model: ManagerViewModel, onImport: () -> Unit) {
    val status = model.snapshot
    ElysiaContent {
        StatusCard(model)
        if (model.error.isNotBlank()) ElysiaCard(CardTone.Warning) { ElysiaText(model.error, 14) }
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
        if (model.pendingNames.isNotEmpty()) {
            ElysiaCard {
                ElysiaText("待安装镜像", 16, bold = true)
                Spacer(Modifier.height(8.dp))
                model.pendingNames.forEach { ElysiaText(it, 13, muted = true) }
                Spacer(Modifier.height(12.dp))
                ElysiaButton("清除镜像", model::clearSelection, enabled = !model.busy, primary = false, fill = true)
            }
        }
        if (model.installMessage.isNotEmpty()) {
            ElysiaCard {
                ElysiaText(model.installMessage, 14)
                Spacer(Modifier.height(12.dp))
                ElysiaProgress(model.installProgress / 100f)
            }
        }
        ElysiaHeading("已安装系统", "${status?.slots?.size ?: 0} 个槽位")
        if (status?.slots.isNullOrEmpty()) {
            ElysiaNote(if (model.loading) "正在检测设备…" else "暂无已安装系统，或尚未授予 Root 权限。")
        }
        status?.slots?.forEach { slot ->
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
internal fun ImportScreen(model: ManagerViewModel, onFiles: () -> Unit, onFolder: () -> Unit) {
    ElysiaContent {
        ElysiaCard {
            ElysiaField(model.slotInput, "DSU 槽位命名", model::setSlot)
            Spacer(Modifier.height(8.dp))
            if (model.slotError.isNotEmpty()) {
                ElysiaNote(model.slotError, error = true)
            } else {
                ElysiaText("仅允许英文字母、数字和下划线，最多 48 位", 12, muted = true)
            }
            Spacer(Modifier.height(16.dp))
            ElysiaField(model.userdataInput, "DSU 用户空间（GiB）", model::setUserdata, number = true)
        }
        ElysiaButton("选择镜像或 ZIP", onFiles,
            enabled = !model.busy && model.snapshot?.runningDsu != true, fill = true)
        ElysiaButton("选择 ROM 文件夹", onFolder,
            enabled = !model.busy && model.snapshot?.runningDsu != true, primary = false, fill = true)
        ElysiaNote("支持 system.img、分区 ZIP 或文件夹、super.img（含 sparse、.gz）。不支持 payload.bin、boot/vbmeta 或整包 OTA。")
        if (model.error.isNotBlank()) ElysiaNote(model.error, error = true)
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
                ElysiaNavRow("在 GitHub 查看源码", "Shlc57/Elysia-DSU-Multi-SystemManager",
                    { onOpenUrl("https://github.com/Shlc57/Elysia-DSU-Multi-SystemManager") },
                    ElysiaIcons.Source, shape)
            }
            item { shape ->
                ElysiaNavRow("加入 QQ 群", "群号 811309060", onJoinGroup, ElysiaIcons.Log, shape)
            }
            item { shape ->
                ElysiaNavRow("开源项目", "依赖与源码参考", onSources, ElysiaIcons.Source, shape)
            }
        }
    }
}

@Composable
internal fun CompatibilityScreen(model: ManagerViewModel, onOpenUrl: (String) -> Unit, onGuide: () -> Unit) {
    LaunchedEffect(Unit) {
        snapshotFlow { model.busy }.first { !it }
        model.inspectCompatibility()
    }
    val plan = model.compatibilityPlan
    val options = model.compatibilityOptions
    ElysiaContent {
        StatusCard(model)
        ElysiaCard(CardTone.Warning) {
            ElysiaText("DSU 启动兼容辅助", 16, bold = true)
            Spacer(Modifier.height(6.dp))
            ElysiaText("脚本修补宿主 boot/init_boot，使 DSU 启动时加载模块。它不会改变 Bootloader 的真实锁定状态；不同设备仍需匹配 KMI、模块签名和启动链。", 13)
        }
        ElysiaCard {
            ElysiaText("环境检查", 16, bold = true)
            Spacer(Modifier.height(8.dp))
            ElysiaInfoRow("内核", plan?.kernel ?: "待检测")
            Spacer(Modifier.height(10.dp))
            ElysiaInfoRow("KMI 世代", plan?.target?.ifEmpty { "不支持或无法确认" } ?: "待检测")
            Spacer(Modifier.height(10.dp))
            ElysiaInfoRow("引导分区", plan?.partition?.ifEmpty { "未识别" } ?: "待检测")
            Spacer(Modifier.height(8.dp))
            ElysiaText("外部启动链与模块签名不能由上述信息自动确认。", 12, muted = true)
            Spacer(Modifier.height(12.dp))
            ElysiaButton("重新检查环境", model::inspectCompatibility, enabled = !model.busy,
                primary = false, fill = true)
        }
        ElysiaSection {
            item { shape ->
                ElysiaNavRow("新手使用教程", "从检查环境到备份、生成补丁与刷入", onGuide,
                    ElysiaIcons.Guide, shape)
            }
        }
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
        ElysiaNote("已内置 DSU-Permissive v0.7.0 · ${
            if (model.busy) "校验中" else if (model.verifiedBundle) "SHA-256 校验通过" else "不可用"
        }")
        ElysiaButton("仅备份并生成补丁", { model.confirmCompatibilityPreparation(false) },
            enabled = !model.busy && model.verifiedBundle && plan?.canPrepare == true, fill = true)
        ElysiaButton("备份、生成并刷入引导分区…", { model.confirmCompatibilityPreparation(true) },
            enabled = !model.busy && model.verifiedBundle && plan?.canPrepare == true,
            primary = false, fill = true)
        if (model.compatibilityMessage.isNotEmpty()) {
            ElysiaCard {
                SelectionContainer { ElysiaText(model.compatibilityMessage, 12) }
            }
        }
        ElysiaSection {
            item { shape ->
                ElysiaNavRow("DSU-Permissive 源码与说明", "上游项目与最新提交",
                    { onOpenUrl(CompatibilityTool.SOURCE) }, ElysiaIcons.Source, shape)
            }
        }
    }
}

@Composable
internal fun GuideScreen(onOpenUrl: (String) -> Unit) {
    ElysiaContent {
        ElysiaCard(CardTone.Warning) {
            ElysiaText("先看这段：它不是真回锁", 16, bold = true)
            Spacer(Modifier.height(6.dp))
            ElysiaText("此模式不会解锁或重新锁定 Bootloader。只有设备启动链本来就允许启动对应的修改后 boot/init_boot，并满足上游要求时，脚本才可能帮助 DSU 启动。它不能替代解锁、签名或设备专属适配。", 13)
        }
        listOf(
            Triple("1", "确认设备条件", "先授予本管理器 Root。上游当前目标是 arm64 GKI，且待修补的宿主引导镜像已由外部启动链允许启动、已按上游要求由 KernelSU LKM 处理；Android 12 通常是 boot.img，Android 13 及以上通常是 init_boot.img。请在主系统操作，不要在 DSU 已运行时修补。出现“不支持 / 未识别 / 正在运行 DSU”就先停止，不要尝试刷入。"),
            Triple("2", "先准备好恢复办法", "确认你有原始 boot/init_boot 的完整备份，并知道如何通过自己熟悉的 Recovery 或 fastboot 恢复。刷错引导分区可能导致无法启动；不要只依赖本应用里的备份，也不要在没有恢复途径时继续。"),
            Triple("3", "回到环境检查", "返回上一页点“重新检查环境”。看清内核、KMI 世代和引导分区名称；确认当前不是 DSU、目标分区确实属于本机。若提示 avb_enforce，或你不确定这些信息，取消操作并先查设备/上游说明。"),
            Triple("4", "保持保守选项", "SELinux 启动期辅助和 AVB 启动期辅助默认开启；dm-verity 表辅助默认关闭，普通情况下先保持关闭。不要为了“兼容更多机型”而随意开关；修改选项后需要重新生成并刷入对应补丁。"),
            Triple("5", "先只生成，不写分区", "点“仅备份并生成补丁”。这一步会读取目标引导分区、制作完整备份、生成并验证补丁镜像，但不会写回分区。等操作结果显示成功后，保存结果里给出的备份路径和补丁路径；若失败就停在这里。"),
            Triple("6", "确认后才刷入", "只有在确认设备、槽位、分区名和恢复方法都正确后，才点“备份、生成并刷入引导分区…”。弹窗会再次显示目标分区和风险；逐项核对，不确定就点取消。确认后脚本会再次备份、生成补丁、刷入并回读校验。"),
            Triple("7", "根据结果处理", "只有看到“刷入并回读校验成功”才算刷写校验通过。管理器不会自动重启；请先保存备份路径和恢复命令，再按设备自己的 DSU 流程决定下一步。若刷写/回读报错或提示“请勿重启”，不要重启，保留备份并先恢复或寻求设备维护帮助。"),
        ).forEach { (number, title, description) ->
            ElysiaCard {
                ElysiaText("第 $number 步 · $title", 15, bold = true, color = LocalAccent.current)
                Spacer(Modifier.height(6.dp))
                ElysiaText(description, 13)
            }
        }
        ElysiaCard {
            ElysiaText("当前内置版本", 16, bold = true)
            Spacer(Modifier.height(6.dp))
            ElysiaText("DSU-Permissive 0.7.0，与上游最新稳定 Release 的脚本资产 SHA-256 一致。上游支持范围和设备前提可能变化；本管理器不会自动更新脚本。", 13)
            Spacer(Modifier.height(12.dp))
            ElysiaButton("打开上游项目与最新说明", { onOpenUrl(CompatibilityTool.SOURCE) },
                primary = false, fill = true)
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
