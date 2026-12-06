package dev.multisystem.client;

import android.os.Build;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Root DSU backend using gsi_tool's named install directories. */
final class MultiSystemBackend {
    private static final Pattern SLOT_ID = Pattern.compile("[\\p{L}\\p{M}\\p{N}_]{1,48}");
    private static final Pattern SLOT_LINE = Pattern.compile("^\\[\\d+\\]\\s+(.+)$");
    private static final Pattern PARTITION_NAME = Pattern.compile("[a-z][a-z0-9_]{0,31}");
    private static final String DATA_ROOT = "/data/gsi/dsu";
    private static final String META_ROOT = "/metadata/gsi/dsu";
    private static final long MIN_USERDATA_BYTES = 1024L * 1024L * 1024L;
    private static final long MAX_USERDATA_BYTES = 64L * 1024L * 1024L * 1024L;
    private static final String[] PARTITION_ORDER = {
            "system", "system_ext", "product", "vendor", "odm",
            "vendor_dlkm", "system_dlkm", "mi_ext"
    };

    private final CommandRunner runner;
    private final SlotBuildInfoReader buildInfo;

    MultiSystemBackend() { this(new CommandRunner()); }
    MultiSystemBackend(CommandRunner runner) { this.runner = runner; this.buildInfo = null; }
    MultiSystemBackend(android.content.Context context) {
        this.runner = new CommandRunner();
        this.buildInfo = new SlotBuildInfoReader(runner, context.getApplicationInfo().sourceDir);
    }

    static final class Snapshot {
        final boolean rootGranted;
        final boolean gsiToolAvailable;
        final String gsiToolPath;
        final String activeSlot;
        final String runningSlot;
        final boolean runningDsu;
        final boolean oneShotBoot;
        final long freeBytes;
        final List<SystemSlot> slots;
        final String buildInfoDiagnostic;

        Snapshot(boolean rootGranted, boolean gsiToolAvailable, String gsiToolPath,
                 String activeSlot, String runningSlot, boolean runningDsu,
                 boolean oneShotBoot, long freeBytes, List<SystemSlot> slots) {
            this(rootGranted, gsiToolAvailable, gsiToolPath, activeSlot, runningSlot, runningDsu,
                    oneShotBoot, freeBytes, slots, "");
        }

        Snapshot(boolean rootGranted, boolean gsiToolAvailable, String gsiToolPath,
                 String activeSlot, String runningSlot, boolean runningDsu,
                 boolean oneShotBoot, long freeBytes, List<SystemSlot> slots, String buildInfoDiagnostic) {
            this.rootGranted = rootGranted;
            this.gsiToolAvailable = gsiToolAvailable;
            this.gsiToolPath = gsiToolPath;
            this.activeSlot = activeSlot;
            this.runningSlot = runningSlot;
            this.runningDsu = runningDsu;
            this.oneShotBoot = oneShotBoot;
            this.freeBytes = freeBytes;
            this.slots = slots;
            this.buildInfoDiagnostic = buildInfoDiagnostic;
        }

        boolean ready() { return rootGranted && gsiToolAvailable; }
    }

    static final class PartitionImage {
        final String partition;
        final ImageSource image;

        PartitionImage(String partition, File image) throws java.io.IOException {
            this(partition, ImageSource.fromFile(image));
        }

        PartitionImage(String partition, ImageSource image) {
            this.partition = partition;
            this.image = image;
        }
    }

    interface InstallProgressListener {
        void onPartitionStarted(String partition, int index, int count, long totalBytes);
        void onPartitionProgress(String partition, long sentBytes, long partitionBytes,
                                 long aggregateBytes, long totalBytes);
        void onPartitionCompleted(String partition, int index, int count,
                                   long aggregateBytes, long totalBytes);
        default void onAllocationProgress(String label) { }
        default void onFinalizing() { }
    }

    Snapshot load() throws Exception {
        return load(true);
    }

    private Snapshot load(boolean includeBuildInfo) throws Exception {
        CommandRunner.Result identity = runner.root("id");
        boolean root = identity.exitCode == 0 && identity.output.contains("uid=0");
        if (!root) return new Snapshot(false, false, "", "", "", false, false,
                0L, Collections.emptyList());

        CommandRunner.Result tool = runner.root("sh", "-c", "command -v gsi_tool");
        String path = tool.exitCode == 0 ? tool.output.trim() : "";
        if (path.isEmpty()) return new Snapshot(true, false, "", "", "", false, false,
                0L, Collections.emptyList());

        CommandRunner.Result status = runner.root("gsi_tool", "status");
        if (status.exitCode != 0) {
            throw new IllegalStateException(status.output.isEmpty()
                    ? "gsi_tool status 执行失败（退出码 " + status.exitCode + "）。" : status.output);
        }

        String script = "printf '__DSU_SELECTED__'; cat /metadata/gsi/dsu/active 2>/dev/null; "
                + "printf '\\n__DSU_RUNNING_SLOT__'; getprop ro.gsid.dsu_slot; "
                + "printf '\\n__DSU_RUNNING_FLAG__'; getprop ro.gsid.image_running; "
                + "printf '\\n__DSU_RUNNING_FLAG2__'; getprop ro.gsi.dsu; "
                + "printf '\\n__DSU_ONE_SHOT__'; [ -e /metadata/gsi/dsu/one_shot_boot ] && printf '1' || printf '0'; "
                + "printf '\\n__DSU_SIZES__\\n'; "
                + "for d in /data/gsi/dsu/*/; do [ -d \"$d\" ] || continue; "
                + "printf 'SIZE:%s:%s\\n' \"$(basename \"$d\")\" \"$(du -sk \"$d\" 2>/dev/null | cut -f1)\"; "
                + "if [ -e \"$d/.elysia-installing\" ]; then printf 'PENDING:%s\\n' \"$(basename \"$d\")\"; fi; done; "
                + "printf '__DSU_SIZES_END__\\n__DSU_SLOT_CHECKS__\\n'; "
                + "for m in /metadata/gsi/dsu/*/; do [ -d \"$m\" ] || continue; "
                + "id=$(basename \"$m\"); d=$(cat \"$m/install_dir\" 2>/dev/null); d=${d%/}; "
                + "[ \"$d\" = \"/data/gsi/dsu/$id\" ] || continue; "
                + "[ \"$(cat \"$m/complete\" 2>/dev/null)\" = OK ] && printf 'COMPLETE:%s\\n' \"$id\"; "
                + "for f in \"$d\"/system_gsi.img*; do [ -e \"$f\" ] && { printf 'SYSTEM_IMAGE:%s\\n' \"$id\"; break; }; done; "
                + "for f in \"$d\"/userdata_gsi.img*; do [ -e \"$f\" ] && { printf 'USERDATA_IMAGE:%s\\n' \"$id\"; break; }; done; "
                + "[ -r \"$m/lp_metadata\" ] && grep -a -q system_gsi \"$m/lp_metadata\" "
                + "&& printf 'SYSTEM_IMAGE:%s\\n' \"$id\"; "
                + "[ -r \"$m/lp_metadata\" ] && grep -a -q userdata_gsi \"$m/lp_metadata\" "
                + "&& printf 'USERDATA_IMAGE:%s\\n' \"$id\"; done; "
                + "printf '__DSU_SLOT_CHECKS_END__\\n__DSU_FREE__'; "
                + "df -k /data 2>/dev/null | awk 'END {print $4}'; printf '__DSU_FREE_END__'";
        CommandRunner.Result metadata = runner.root("sh", "-c", script);
        if (metadata.exitCode != 0) throw new IllegalStateException(metadata.output);

        String selected = section(metadata.output, "__DSU_SELECTED__", "__DSU_RUNNING_SLOT__").trim();
        String runningSlot = section(metadata.output, "__DSU_RUNNING_SLOT__", "__DSU_RUNNING_FLAG__").trim();
        String runningFlag = section(metadata.output, "__DSU_RUNNING_FLAG__", "__DSU_RUNNING_FLAG2__").trim();
        String runningFlag2 = section(metadata.output, "__DSU_RUNNING_FLAG2__", "__DSU_ONE_SHOT__").trim();
        boolean oneShotBoot = "1".equals(section(metadata.output,
                "__DSU_ONE_SHOT__", "__DSU_SIZES__").trim());
        String slotChecks = section(metadata.output, "__DSU_SLOT_CHECKS__", "__DSU_SLOT_CHECKS_END__");
        boolean running = !runningSlot.isEmpty() || "1".equals(runningFlag) || "1".equals(runningFlag2)
                || java.util.Arrays.asList(status.output.split("\\r?\\n")).contains("running");
        Map<String, Long> sizes = parseSizes(metadata.output);
        long freeBytes = parseLong(section(metadata.output, "__DSU_FREE__", "__DSU_FREE_END__").trim()) * 1024L;
        Set<String> complete = parseSlotChecks(slotChecks, "COMPLETE:");
        Set<String> systemImages = parseSlotChecks(slotChecks, "SYSTEM_IMAGE:");
        Set<String> userdataImages = parseSlotChecks(slotChecks, "USERDATA_IMAGE:");
        List<SystemSlot> slots = parseSlots(status.output, selected, running ? runningSlot : "", sizes,
                complete, systemImages, userdataImages, running);
        Set<String> pending = new HashSet<>();
        for (String line : metadata.output.split("\\r?\\n")) {
            if (line.startsWith("PENDING:")) pending.add(line.substring(8).trim());
        }
        for (int i = 0; i < slots.size(); i++) {
            SystemSlot item = slots.get(i);
            if (pending.contains(item.id)) slots.set(i, new SystemSlot(item.id, item.name, item.version,
                    "INSTALL_INCOMPLETE", item.partitions, item.sizeBytes, item.active,
                    item.selected, false, item.dataIsolated));
        }
        String diagnostic = includeBuildInfo && buildInfo != null ? buildInfo.populate(slots) : "";
        return new Snapshot(true, true, path, selected, runningSlot, running, oneShotBoot,
                freeBytes, slots, diagnostic);
    }

    String install(String slot, List<PartitionImage> images, long userdataBytes,
                   InstallProgressListener progress) throws Exception {
        return install(slot, images, userdataBytes, 0, progress);
    }

    String install(String slot, List<PartitionImage> images, long userdataBytes, long pendingSourceBytes,
                   InstallProgressListener progress) throws Exception {
        requireSlotId(slot);
        images = new ArrayList<>(images);
        validatePartitionImages(images);
        if (userdataBytes < MIN_USERDATA_BYTES || userdataBytes > MAX_USERDATA_BYTES) {
            throw new IllegalArgumentException("userdata 大小需在 1–64 GiB 之间。");
        }
        if (pendingSourceBytes < 0 || pendingSourceBytes > ImageSource.MAX_BYTES) throw new IllegalArgumentException("镜像缓存空间异常。");
        Snapshot current = load(false);
        ensureReady(current);
        if (current.runningDsu) throw new IllegalStateException("不能在 DSU 副系统中安装；请先重启回主系统，再安装新槽位。");
        long imageBytes = 0L;
        for (PartitionImage item : images) imageBytes = Math.addExact(imageBytes, item.image.sizeBytes);
        long safetyMargin = 256L * 1024L * 1024L;
        if (imageBytes > (Long.MAX_VALUE - userdataBytes - safetyMargin) / 2L) {
            throw new IllegalArgumentException("镜像过大，空间需求计算溢出。");
        }
        // Images are streamed directly to gsid; no additional root-side image copy is needed.
        long estimatedPeakBytes = imageBytes + userdataBytes + safetyMargin + pendingSourceBytes;
        if (current.freeBytes <= 0) throw new IllegalStateException("无法读取 /data 可用空间，为安全起见取消安装。");
        if (estimatedPeakBytes > current.freeBytes) {
            throw new IllegalStateException("剩余 /data 空间不足以创建多分区 DSU（分区镜像、userdata、剩余 super 缓存和余量）。");
        }
        for (SystemSlot item : current.slots) {
            if (item.id.equals(slot) && !canResumeUserdataOnly(item)) {
                throw new IllegalStateException("该槽位已存在，请换一个槽位名称。");
            }
        }

        String installPath = DATA_ROOT + "/" + slot;
        requireSuccess(runner.root("sh", "-c", buildStaleMappingCleanupScript()));
        CommandRunner.Result preflight = runner.root("sh", "-c",
                buildInstallPreflightScript(slot, userdataBytes));
        if (preflight.exitCode != 0) {
            if (preflight.output.contains("ERR_SLOT_EXISTS")) throw new IllegalStateException("该槽位已存在；没有覆盖旧系统。");
            throw new IllegalStateException(preflight.output.isEmpty() ? "设备缺少 gsi_tool。" : preflight.output);
        }

        long completedBytes = 0L;
        StringBuilder operationLog = new StringBuilder();
        try {
            int partitionIndex = 0;
            for (PartitionImage item : images) {
                partitionIndex++;
                final long aggregateBefore = completedBytes;
                final long totalImageBytes = imageBytes;
                if (progress != null) progress.onPartitionStarted(item.partition,
                        partitionIndex, images.size(), imageBytes);
                CommandRunner.ProgressListener transfer = progress == null ? null
                        : (sent, total) -> progress.onPartitionProgress(item.partition, sent,
                                item.image.sizeBytes, aggregateBefore + sent, totalImageBytes);
                CommandRunner.Result result = installPartition(slot, item, userdataBytes, transfer, progress);
                if (result.exitCode != 0) throw installationError(item.partition, result);
                completedBytes += item.image.sizeBytes;
                operationLog.append(item.partition).append(": ").append(result.output).append('\n');
                if (progress != null) progress.onPartitionCompleted(item.partition,
                        partitionIndex, images.size(), completedBytes, imageBytes);
            }
        } catch (Exception failure) {
            try {
                requireSuccess(runner.root("gsi_tool", "cancel"));
                requireSuccess(runner.root("gsi_tool", "disable"));
            } catch (Exception cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            // Keep the named slot marked incomplete; never remove user data on a failed write.
            throw failure;
        }

        if (progress != null) progress.onFinalizing();
        CommandRunner.Result disabled = runner.root("gsi_tool", "disable");
        if (disabled.exitCode != 0) {
            throw new IllegalStateException("分区已写入，但无法清除安装启动标记。请先检查 gsi_tool status。\n" + disabled.output);
        }
        Snapshot installed = load(false);
        SystemSlot target = findSlot(installed, slot);
        if (target == null || !target.dataIsolated) throw new IllegalStateException("写入结束但未检测到槽位的 userdata，保留未完成标记。");
        Set<String> found = new HashSet<>(java.util.Arrays.asList(target.partitions.split(", ")));
        for (PartitionImage image : images) {
            if (!found.contains(image.partition)) throw new IllegalStateException("写入结束但缺少分区：" + image.partition + "，保留未完成标记。");
        }
        requireSuccess(runner.root("rm", "-f", installPath + "/.elysia-installing"));
        return operationLog.toString();
    }

    static boolean canResumeUserdataOnly(SystemSlot slot) {
        return !slot.active && !slot.bootable && "INSTALL_INCOMPLETE".equals(slot.state) && slot.partitions.isEmpty();
    }

    static String buildStaleMappingCleanupScript() {
        StringBuilder names = new StringBuilder("userdata_gsi");
        for (String partition : PARTITION_ORDER) names.append(' ').append(partition).append("_gsi");
        return "set -e; [ \"$(getprop ro.gsid.image_running)\" != 1 ] || exit 12; "
                + "[ -z \"$(pidof gsi_tool)\" ] || { echo ERR_INSTALL_BUSY; exit 12; }; "
                + "for name in " + names + "; do prop=gsid.mapped_image.$name; "
                + "[ -n \"$(getprop \"$prop\")\" ] || continue; "
                + "[ ! -e \"/dev/block/mapper/$name\" ] || { echo ERR_IMAGE_BUSY:$name; exit 12; }; "
                + "for dm in /sys/block/dm-*/dm/name; do [ -r \"$dm\" ] || continue; "
                + "[ \"$(cat \"$dm\")\" != \"$name\" ] || { echo ERR_IMAGE_BUSY:$name; exit 12; }; done; "
                + "for status in /metadata/gsi/dsu/*/\"$name.status\"; do "
                + "[ ! -e \"$status\" ] || { echo ERR_MAPPING_STATUS_EXISTS:$name; exit 12; }; done; "
                + "setprop \"$prop\" '' || exit 12; echo CLEARED_STALE_MAPPING:$name; done";
    }

    static String buildInstallPreflightScript(String slot, long userdataBytes) {
        requireSlotId(slot);
        String data = CommandRunner.quote(DATA_ROOT + "/" + slot);
        String meta = CommandRunner.quote(META_ROOT + "/" + slot);
        StringBuilder images = new StringBuilder();
        for (String partition : PARTITION_ORDER) images.append(" \"$D\"/").append(partition).append("_gsi.img*");
        return "set -e; D=" + data + "; M=" + meta + "; "
                + "command -v gsi_tool >/dev/null 2>&1 || { echo ERR_NO_GSI_TOOL; exit 8; }; "
                + "if [ -e \"$D\" ] || [ -e \"$M\" ]; then "
                + "[ ! -L \"$D\" ] && [ ! -L \"$M\" ] && [ -f \"$D/.elysia-installing\" ] "
                + "&& [ ! -e \"$M/complete\" ] || { echo ERR_SLOT_EXISTS; exit 9; }; "
                + "[ \"$(cat \"$M/install_dir\" 2>/dev/null)\" = \"$D/\" ] || { echo ERR_SLOT_EXISTS; exit 9; }; "
                + "for f in" + images + "; do [ ! -e \"$f\" ] || { echo ERR_SLOT_EXISTS; exit 9; }; done; "
                + "bytes=0; for f in \"$D\"/userdata_gsi.img.[0-9][0-9][0-9][0-9]; do "
                + "[ -f \"$f\" ] && [ ! -L \"$f\" ] || { echo ERR_SLOT_EXISTS; exit 9; }; "
                + "n=$(stat -c %s \"$f\"); bytes=$((bytes+n)); done; "
                + "[ \"$bytes\" -eq " + userdataBytes + " ] || { echo ERR_SLOT_EXISTS; exit 9; }; "
                + "echo REUSING_UNWRITTEN_USERDATA; "
                + "else mkdir -p " + CommandRunner.quote(DATA_ROOT) + "; mkdir \"$D\"; touch \"$D/.elysia-installing\"; fi; echo PREFLIGHT_OK";
    }

    private CommandRunner.Result installPartition(String slot, PartitionImage part, long userdataBytes,
                                                   CommandRunner.ProgressListener progress,
                                                   InstallProgressListener stages) throws Exception {
        String[] lastAllocation = {""};
        return runner.rootWithWriter(buildInstallCommand(slot, part.partition, part.image.sizeBytes, userdataBytes),
                output -> ImageWritePipeline.write(part.image::writeTo, output), part.image.sizeBytes, progress, line -> {
                    String allocation = GsiToolProgress.allocationLabel(line);
                    if (stages != null && !allocation.isEmpty() && !allocation.equals(lastAllocation[0])) {
                        lastAllocation[0] = allocation;
                        stages.onAllocationProgress(allocation);
                    }
                });
    }

    static String buildInstallCommand(String slot, String partition, long bytes, long userdataBytes) {
        requireSlotId(slot);
        if (!isSupportedPartition(partition) || bytes <= 0 || bytes > ImageSource.MAX_BYTES || bytes % 512 != 0) {
            throw new IllegalArgumentException("无效的分区或镜像大小。");
        }
        return CommandRunner.relayRootInput("gsi_tool install --install-dir=" + CommandRunner.quote(DATA_ROOT + "/" + slot)
                + " --gsi-size=" + bytes + " --userdata-size=" + userdataBytes
                + " --partition-name " + CommandRunner.quote(partition) + " --no-reboot");
    }

    private IllegalStateException installationError(String partition, CommandRunner.Result result) {
        return new IllegalStateException(partition + " 分区安装失败（退出码 " + result.exitCode + "）。\n" + result.output);
    }

    static void validatePartitionImages(List<PartitionImage> images) throws Exception {
        if (images == null || images.isEmpty()) throw new IllegalArgumentException("未选择任何分区镜像。");
        Set<String> seen = new HashSet<>();
        boolean hasSystem = false;
        for (PartitionImage item : images) {
            if (item == null || item.image == null || item.image.sizeBytes <= 0
                    || item.image.sizeBytes > ImageSource.MAX_BYTES || item.image.sizeBytes % 512 != 0) {
                throw new IllegalArgumentException("分区镜像缺失或为空。");
            }
            if (item.partition == null || !PARTITION_NAME.matcher(item.partition).matches() || !isSupportedPartition(item.partition)) {
                throw new IllegalArgumentException("不支持的 DSU 分区名称：" + item.partition);
            }
            if (!seen.add(item.partition)) throw new IllegalArgumentException("镜像中包含重复分区：" + item.partition);
            if ("system".equals(item.partition)) hasSystem = true;
        }
        if (!hasSystem) throw new IllegalArgumentException("多分区 ROM 必须包含 system.img。");
        images.sort((a, b) -> partitionOrder(a.partition) - partitionOrder(b.partition));
    }

    static String partitionFromFilename(String filename) {
        if (filename == null) return null;
        String name = filename.toLowerCase(java.util.Locale.ROOT);
        if (name.endsWith(".gz")) name = name.substring(0, name.length() - 3);
        if (!name.endsWith(".img")) return null;
        name = name.substring(0, name.length() - 4);
        if (name.endsWith("_a") || name.endsWith("_b")) name = name.substring(0, name.length() - 2);
        return isSupportedPartition(name) ? name : null;
    }

    static boolean isSupportedPartition(String name) {
        for (String supported : PARTITION_ORDER) if (supported.equals(name)) return true;
        return false;
    }

    static int partitionOrder(String name) {
        for (int i = 0; i < PARTITION_ORDER.length; i++) if (PARTITION_ORDER[i].equals(name)) return i;
        return PARTITION_ORDER.length;
    }

    String enableOnce(String slot) throws Exception {
        requireSlotId(slot);
        Snapshot current = load();
        ensureReady(current);
        if (current.runningDsu) throw new IllegalStateException("请先重启回主系统，再选择另一个 DSU 槽位。");
        SystemSlot target = findSlot(current, slot);
        if (target == null || !target.bootable) throw new IllegalStateException("槽位不存在，或完整镜像未通过设备端核验。");
        return requireSuccess(runner.root("gsi_tool", "enable", "-d", slot, "-s"));
    }

    String enableOnceFromDsu(String slot) throws Exception {
        requireSlotId(slot);
        Snapshot current = load();
        ensureReady(current);
        if (!current.runningDsu || current.runningSlot.isEmpty()) {
            throw new IllegalStateException("无法确认当前运行的 DSU 槽位，已取消直切。");
        }
        if (!current.runningSlot.equals(current.activeSlot)) {
            throw new IllegalStateException("DSU 活动槽与运行槽不一致，已取消直切。");
        }
        if (slot.equals(current.runningSlot)) throw new IllegalStateException("目标就是当前运行槽位。");
        SystemSlot target = findSlot(current, slot);
        if (target == null || !target.bootable || !target.dataIsolated) {
            throw new IllegalStateException("目标槽缺少已核验的完整标记、system 或 userdata 镜像，已取消直切。");
        }
        return requireSuccess(runner.root("gsi_tool", "enable", "-d", slot, "-s"));
    }

    String disableAndReboot() throws Exception {
        Snapshot current = load();
        ensureReady(current);
        requireSuccess(runner.root("gsi_tool", "disable"));
        return requireSuccess(runner.root("reboot"));
    }

    String reboot() throws Exception { return requireSuccess(runner.root("reboot")); }

    String delete(String slot) throws Exception {
        requireSlotId(slot);
        Snapshot current = load();
        ensureReady(current);
        if (current.runningDsu) throw new IllegalStateException("请先回到主系统，再删除 DSU 槽位。");
        SystemSlot target = findSlot(current, slot);
        if (target == null) throw new IllegalStateException("该 DSU 槽位不存在。");
        if (target.active || slot.equals(current.runningSlot)) {
            throw new IllegalStateException("不能删除当前活动或正在运行的系统。");
        }

        String dataPath = DATA_ROOT + "/" + slot;
        String metaPath = META_ROOT + "/" + slot;
        if (slot.equals(current.activeSlot)) requireSuccess(runner.root("gsi_tool", "disable"));
        String script = "set -e; test -d " + CommandRunner.quote(dataPath) + "; "
                + "test ! -L " + CommandRunner.quote(dataPath) + "; test ! -L " + CommandRunner.quote(metaPath) + "; "
                + "rm -rf " + CommandRunner.quote(dataPath) + " " + CommandRunner.quote(metaPath) + "; "
                + "if [ \"$(cat " + CommandRunner.quote(META_ROOT + "/active") + " 2>/dev/null)\" = "
                + CommandRunner.quote(slot) + " ]; then : > " + CommandRunner.quote(META_ROOT + "/active")
                + "; rm -f " + CommandRunner.quote(META_ROOT + "/one_shot_boot") + "; fi; echo DELETE_OK";
        return requireSuccess(runner.root("sh", "-c", script));
    }

    String rename(String oldSlot, String newSlot) throws Exception {
        requireSlotId(oldSlot);
        requireSlotId(newSlot);
        if (oldSlot.equals(newSlot)) throw new IllegalArgumentException("新名称与当前名称相同。");

        Snapshot current = load();
        ensureReady(current);
        if (current.runningDsu) throw new IllegalStateException("请先回到主系统，再重命名 DSU 槽位。");
        SystemSlot target = findSlot(current, oldSlot);
        if (target == null) throw new IllegalStateException("该 DSU 槽位不存在。");
        if (target.active || oldSlot.equals(current.runningSlot)) {
            throw new IllegalStateException("不能重命名当前正在运行的系统。");
        }
        if ("INSTALL_INCOMPLETE".equals(target.state)) {
            throw new IllegalStateException("该槽位标记为安装未完成，请先检查或删除未完成槽位，再重命名。");
        }
        if (findSlot(current, newSlot) != null) throw new IllegalStateException("目标名称已被其他 DSU 槽位使用。");

        String output = requireSuccess(runner.root("sh", "-c", buildRenameScript(oldSlot, newSlot)));
        Snapshot renamed = load();
        if (findSlot(renamed, oldSlot) != null || findSlot(renamed, newSlot) == null) {
            throw new IllegalStateException("槽位目录已迁移，但 gsi_tool status 未能确认新名称；请检查设备端槽位状态。");
        }
        if (target.selected && !findSlot(renamed, newSlot).selected) {
            throw new IllegalStateException("槽位已改名，但设备端未保留其下次启动选择状态；请检查 gsi_tool status。");
        }
        return output;
    }

    static String buildRenameScript(String oldSlot, String newSlot) {
        requireSlotId(oldSlot);
        requireSlotId(newSlot);
        if (oldSlot.equals(newSlot)) throw new IllegalArgumentException("新名称与当前名称相同。");

        String oldValue = CommandRunner.quote(oldSlot);
        String newValue = CommandRunner.quote(newSlot);
        return "D=" + CommandRunner.quote(DATA_ROOT) + "; M=" + CommandRunner.quote(META_ROOT)
                + "; K='/metadata/vold/metadata_encryption/dsu'; OLD=" + oldValue + "; NEW=" + newValue + "; "
                + "fail() { echo \"$1\"; exit \"$2\"; }; "
                + "[ -d \"$D/$OLD\" ] && [ ! -L \"$D/$OLD\" ] || fail ERR_NO_DATA 10; "
                + "[ -d \"$M/$OLD\" ] && [ ! -L \"$M/$OLD\" ] || fail ERR_NO_METADATA 11; "
                + "[ ! -L \"$K\" ] || fail ERR_ENCRYPTION_ROOT 9; "
                + "if [ -e \"$D/$NEW\" ] || [ -L \"$D/$NEW\" ]; then fail ERR_TARGET_DATA 12; fi; "
                + "if [ -e \"$M/$NEW\" ] || [ -L \"$M/$NEW\" ]; then fail ERR_TARGET_META 13; fi; "
                + "if [ -e \"$K/$NEW\" ] || [ -L \"$K/$NEW\" ]; then fail ERR_TARGET_ENCRYPTION 14; fi; "
                + "[ -f \"$M/$OLD/install_dir\" ] && [ ! -L \"$M/$OLD/install_dir\" ] || fail ERR_INSTALL_DIR 15; "
                + "old_install=$(cat \"$M/$OLD/install_dir\" 2>/dev/null) || fail ERR_INSTALL_DIR 15; "
                + "case \"$old_install\" in \"$D/$OLD\"|\"$D/$OLD/\") ;; *) fail ERR_INSTALL_DIR_PATH 16 ;; esac; "
                + "[ ! -L \"$M/active\" ] || fail ERR_ACTIVE_LINK 15; "
                + "has_enc_file=0; old_enc=; "
                + "if [ -e \"$M/$OLD/metadata_encryption_dir\" ] || [ -L \"$M/$OLD/metadata_encryption_dir\" ]; then "
                + "[ -f \"$M/$OLD/metadata_encryption_dir\" ] && [ ! -L \"$M/$OLD/metadata_encryption_dir\" ] || fail ERR_ENCRYPTION_METADATA 17; "
                + "old_enc=$(cat \"$M/$OLD/metadata_encryption_dir\") || fail ERR_ENCRYPTION_METADATA 17; "
                + "case \"$old_enc\" in \"$K/$OLD\"|\"$K/$OLD/\") has_enc_file=1 ;; *) fail ERR_ENCRYPTION_PATH 18 ;; esac; fi; "
                + "has_enc_dir=0; if [ -e \"$K/$OLD\" ] || [ -L \"$K/$OLD\" ]; then "
                + "[ -d \"$K/$OLD\" ] && [ ! -L \"$K/$OLD\" ] || fail ERR_ENCRYPTION_DIR 19; has_enc_dir=1; fi; "
                + "old_active=$(cat \"$M/active\" 2>/dev/null); "
                + "moved_data=0; moved_meta=0; moved_enc=0; changed_install=0; changed_enc=0; changed_active=0; "
                + "rollback() { rollback_error=0; "
                + "if [ \"$changed_active\" = 1 ]; then printf '%s\\n' \"$old_active\" > \"$M/active\" || rollback_error=1; fi; "
                + "if [ \"$changed_enc\" = 1 ]; then printf '%s\\n' \"$old_enc\" > \"$M/$NEW/metadata_encryption_dir\" || rollback_error=1; fi; "
                + "if [ \"$changed_install\" = 1 ]; then printf '%s\\n' \"$old_install\" > \"$M/$NEW/install_dir\" || rollback_error=1; fi; "
                + "if [ \"$moved_enc\" = 1 ]; then mv \"$K/$NEW\" \"$K/$OLD\" || rollback_error=1; fi; "
                + "if [ \"$moved_meta\" = 1 ]; then mv \"$M/$NEW\" \"$M/$OLD\" || rollback_error=1; fi; "
                + "if [ \"$moved_data\" = 1 ]; then mv \"$D/$NEW\" \"$D/$OLD\" || rollback_error=1; fi; "
                + "return \"$rollback_error\"; }; "
                + "abort() { reason=$1; code=$2; if ! rollback; then echo ERR_ROLLBACK_INCOMPLETE; fi; fail \"$reason\" \"$code\"; }; "
                + "mv \"$D/$OLD\" \"$D/$NEW\" || fail ERR_MV_DATA 20; moved_data=1; "
                + "if ! mv \"$M/$OLD\" \"$M/$NEW\"; then abort ERR_MV_METADATA 21; fi; moved_meta=1; "
                + "if [ \"$has_enc_dir\" = 1 ]; then "
                + "if ! mv \"$K/$OLD\" \"$K/$NEW\"; then abort ERR_MV_ENCRYPTION 22; fi; moved_enc=1; fi; "
                + "case \"$old_install\" in */) new_install=\"$D/$NEW/\" ;; *) new_install=\"$D/$NEW\" ;; esac; "
                + "changed_install=1; if ! printf '%s\\n' \"$new_install\" > \"$M/$NEW/install_dir\"; then abort ERR_WRITE_INSTALL_DIR 23; fi; "
                + "if [ \"$has_enc_file\" = 1 ]; then "
                + "case \"$old_enc\" in */) new_enc=\"$K/$NEW/\" ;; *) new_enc=\"$K/$NEW\" ;; esac; "
                + "changed_enc=1; if ! printf '%s\\n' \"$new_enc\" > \"$M/$NEW/metadata_encryption_dir\"; then abort ERR_WRITE_ENCRYPTION_PATH 24; fi; fi; "
                + "if [ \"$old_active\" = \"$OLD\" ]; then "
                + "changed_active=1; if ! printf '%s\\n' \"$NEW\" > \"$M/active\"; then abort ERR_WRITE_ACTIVE 25; fi; fi; "
                + "status=$(gsi_tool status 2>&1) || { echo \"$status\"; abort ERR_STATUS 26; }; "
                + "if ! printf '%s\\n' \"$status\" | awk -v old=\"$OLD\" -v new=\"$NEW\" "
                + "'/^\\[[0-9]+\\] / { name=$0; sub(/^\\[[0-9]+\\] /, \"\", name); if (name == old) old_found=1; if (name == new) new_found=1 } "
                + "END { exit (new_found && !old_found) ? 0 : 1 }'; then abort ERR_VERIFY_SLOT 27; fi; "
                + "echo RENAMED_OK";
    }

    String hostLabel() {
        String display = Build.DISPLAY == null ? "Android 主系统" : Build.DISPLAY.trim();
        return display.isEmpty() ? "Android 主系统" : display;
    }

    String deviceLabel() { return Build.MODEL + " · " + Build.DEVICE; }

    static String validateSlotId(String value) {
        if (value == null) return null;
        String id = value.trim();
        return SLOT_ID.matcher(id).matches() ? id : null;
    }

    private static void requireSlotId(String slot) {
        if (validateSlotId(slot) == null || !slot.equals(validateSlotId(slot))) {
            throw new IllegalArgumentException("槽位名称需为 1–48 个中文、字母、数字或下划线。");
        }
    }

    private static void ensureReady(Snapshot current) {
        if (!current.rootGranted) throw new IllegalStateException("未获得 Root 授权。请在 KernelSU/Magisk/APatch 中允许本应用。");
        if (!current.gsiToolAvailable) throw new IllegalStateException("未找到 gsi_tool；当前系统可能没有启用 DSU/gsid。");
    }

    private static SystemSlot findSlot(Snapshot snapshot, String id) {
        for (SystemSlot slot : snapshot.slots) if (slot.id.equals(id)) return slot;
        return null;
    }

    private static List<SystemSlot> parseSlots(String output, String selected,
                                                String running, Map<String, Long> sizes,
                                                Set<String> complete, Set<String> systemImages,
                                                Set<String> userdataImages, boolean runningDsu) {
        List<SystemSlot> slots = new ArrayList<>();
        String slotName = null;
        boolean hasSystem = false;
        boolean hasUserdata = false;
        LinkedHashSet<String> partitions = new LinkedHashSet<>();
        for (String sourceLine : output.split("\\r?\\n")) {
            String line = sourceLine.trim();
            Matcher matcher = SLOT_LINE.matcher(line);
            if (matcher.matches()) {
                if (slotName != null) addSlot(slots, slotName, hasSystem, hasUserdata,
                        partitions, selected, running, sizes, complete, systemImages, userdataImages,
                        runningDsu);
                slotName = matcher.group(1).trim();
                hasSystem = false;
                hasUserdata = false;
                partitions.clear();
            } else if (slotName != null && line.startsWith("installed: ")) {
                String partition = line.substring("installed: ".length()).trim();
                if (partition.startsWith("system_gsi")) hasSystem = true;
                if (partition.startsWith("userdata_gsi")) hasUserdata = true;
                for (String supported : PARTITION_ORDER) {
                    if (partition.startsWith(supported + "_gsi")) partitions.add(supported);
                }
            }
        }
        if (slotName != null) addSlot(slots, slotName, hasSystem, hasUserdata,
                partitions, selected, running, sizes, complete, systemImages, userdataImages,
                runningDsu);
        return slots;
    }

    private static void addSlot(List<SystemSlot> slots, String id, boolean hasSystem,
                                boolean hasUserdata, Set<String> partitions,
                                String selected, String running, Map<String, Long> sizes,
                                Set<String> complete, Set<String> systemImages,
                                Set<String> userdataImages, boolean runningDsu) {
        if (validateSlotId(id) == null) return;
        boolean active = id.equals(running);
        boolean hasSystemImage = hasSystem || systemImages.contains(id);
        boolean hasUserdataImage = hasUserdata || userdataImages.contains(id);
        boolean bootable = complete.contains(id) && systemImages.contains(id) && userdataImages.contains(id);
        String state = bootable ? "READY"
                : runningDsu ? "DETAILS_UNAVAILABLE"
                : hasSystemImage && !hasUserdataImage ? "USERDATA_MISSING"
                : "INCOMPLETE";
        String partitionSummary = partitions.isEmpty() ? "" : String.join(", ", partitions);
        slots.add(new SystemSlot(id, id, "DSU", state, partitionSummary,
                sizes.containsKey(id) ? sizes.get(id) : 0L,
                active, id.equals(selected), bootable, hasUserdataImage));
    }

    private static Set<String> parseSlotChecks(String output, String prefix) {
        Set<String> slots = new HashSet<>();
        for (String line : output.split("\\r?\\n")) {
            if (!line.startsWith(prefix)) continue;
            String id = line.substring(prefix.length()).trim();
            if (validateSlotId(id) != null) slots.add(id);
        }
        return slots;
    }

    private static Map<String, Long> parseSizes(String output) {
        Map<String, Long> sizes = new HashMap<>();
        for (String line : output.split("\\r?\\n")) {
            if (!line.startsWith("SIZE:")) continue;
            String[] fields = line.split(":");
            if (fields.length != 3 || validateSlotId(fields[1]) == null) continue;
            try { sizes.put(fields[1], Long.parseLong(fields[2]) * 1024L); }
            catch (NumberFormatException ignored) { }
        }
        return sizes;
    }

    private static long parseLong(String value) {
        try { return Long.parseLong(value.trim()); }
        catch (Exception ignored) { return 0L; }
    }

    private static String section(String text, String start, String end) {
        int from = text.indexOf(start);
        if (from < 0) return "";
        from += start.length();
        int to = text.indexOf(end, from);
        return to < 0 ? text.substring(from) : text.substring(from, to);
    }

    private static String requireSuccess(CommandRunner.Result result) {
        if (result.exitCode != 0) throw new IllegalStateException(result.output.isEmpty()
                ? "设备命令失败（退出码 " + result.exitCode + "）。" : result.output);
        return result.output;
    }
}
