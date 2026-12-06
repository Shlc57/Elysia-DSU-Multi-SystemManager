package dev.multisystem.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;

/** Invokes a bounded root probe; an unavailable optional build date must never hide a slot. */
final class SlotBuildInfoReader {
    private final CommandRunner runner;
    private final String apkPath;

    SlotBuildInfoReader(CommandRunner runner, String apkPath) {
        this.runner = runner;
        this.apkPath = apkPath;
    }

    String populate(List<SystemSlot> slots) {
        List<SystemSlot> completed = new ArrayList<>();
        for (SystemSlot slot : slots) if (slot.bootable || slot.active) completed.add(slot);
        if (completed.isEmpty()) return "";
        // Android toybox needs both source and target even for propagation-only mounts.
        StringBuilder command = new StringBuilder("mount -o rprivate none / || exit 1; CLASSPATH=")
                .append(CommandRunner.quote(apkPath))
                .append(" app_process /system/bin dev.multisystem.client.SlotBuildInfoProbe");
        for (SystemSlot slot : completed) command.append(' ').append(CommandRunner.quote(slot.id));
        try {
            CommandRunner.Result result = runner.root("unshare", "-m", "sh", "-c", command.toString());
            Map<String, Long> times = new HashMap<>();
            for (String line : result.output.split("\\r?\\n")) {
                if (!line.startsWith("BUILD_TIME:")) continue;
                String[] fields = line.split(":", 3);
                if (fields.length != 3 || MultiSystemBackend.validateSlotId(fields[1]) == null) continue;
                long time = SlotBuildTime.fromSeconds(fields[2]);
                if (time > 0) times.put(fields[1], time);
            }
            for (int i = 0; i < slots.size(); i++) {
                SystemSlot slot = slots.get(i);
                if (times.containsKey(slot.id)) slots.set(i, slot.withBuildTime(times.get(slot.id)));
            }
            List<String> missing = new ArrayList<>();
            for (SystemSlot slot : completed) if (!times.containsKey(slot.id)) missing.add(slot.id);
            if (missing.isEmpty()) return "";
            String output = result.output.length() > 2400 ? result.output.substring(result.output.length() - 2400) : result.output;
            return "构建时间读取未完成（" + String.join("、", missing) + "，退出码 " + result.exitCode + "）：\n"
                    + (output.isEmpty() ? "探测程序没有返回构建属性。" : output);
        } catch (Exception error) {
            // Keep optional metadata errors in Settings logs without hiding installed systems.
            return "构建时间读取失败：" + error;
        }
    }
}
