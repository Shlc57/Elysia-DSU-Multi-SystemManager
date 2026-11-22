package dev.multisystem.client

internal enum class CompatibilityFlashPhase(val title: String) {
    Checking("复核环境与脚本"), Backup("备份原始引导分区"), Patch("生成并验证补丁"), Flash("刷入并回读校验")
}

internal data class CompatibilityFlashProgress(
    val phase: CompatibilityFlashPhase = CompatibilityFlashPhase.Checking,
    val backupDirectory: String? = null,
    val backupPath: String? = null,
)

internal data class CompatibilityFlashResult(
    val progress: CompatibilityFlashProgress,
    val succeeded: Boolean,
    val detail: String = "",
)

/** Only reports milestones actually emitted by the pinned script. */
internal class CompatibilityFlashOutput(private val directory: String) {
    var progress = CompatibilityFlashProgress(backupDirectory = directory)
        private set
    private var candidate: String? = null
    private var verified = false

    fun accept(line: String) {
        when (progress.phase) {
            CompatibilityFlashPhase.Checking -> if (line.startsWith("开始完整备份：")) {
                val path = line.substringAfter('：')
                val name = path.removePrefix("$directory/")
                candidate = path.takeIf { name != path && BACKUP_NAME.matches(name) }
                progress = progress.copy(phase = CompatibilityFlashPhase.Backup)
            }
            CompatibilityFlashPhase.Backup -> if (line == "开始修补备份镜像") {
                // The script has completed the backup, size check and hash by this point.
                progress = progress.copy(phase = CompatibilityFlashPhase.Patch, backupPath = candidate)
            }
            CompatibilityFlashPhase.Patch -> if (line.startsWith("开始刷入：")) {
                progress = progress.copy(phase = CompatibilityFlashPhase.Flash)
            }
            CompatibilityFlashPhase.Flash -> if (line == "刷入并回读校验成功") verified = true
        }
    }

    fun succeeded(exitCode: Int): Boolean = exitCode == 0 && verified && progress.backupPath != null

    private companion object {
        val BACKUP_NAME = Regex("[A-Za-z0-9_.-]+-original\\.img")
    }
}
