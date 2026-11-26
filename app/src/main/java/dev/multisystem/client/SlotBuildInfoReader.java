package dev.multisystem.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Invokes a bounded root probe; an unavailable optional build date must never hide a slot. */
final class SlotBuildInfoReader {
    private final CommandRunner runner;
    private final String apkPath;

    SlotBuildInfoReader(CommandRunner runner, String apkPath) {
        this.runner = runner;
        this.apkPath = apkPath;
    }

    void populate(List<SystemSlot> slots) {
        if (slots.isEmpty()) return;
        StringBuilder command = new StringBuilder("mount --make-rprivate / || exit 1; CLASSPATH=")
                .append(CommandRunner.quote(apkPath))
                .append(" app_process /system/bin dev.multisystem.client.SlotBuildInfoProbe");
        for (SystemSlot slot : slots) command.append(' ').append(CommandRunner.quote(slot.id));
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
        } catch (Exception ignored) {
            // Device/kernel restrictions affect only the optional date, not DSU management.
        }
    }
}
