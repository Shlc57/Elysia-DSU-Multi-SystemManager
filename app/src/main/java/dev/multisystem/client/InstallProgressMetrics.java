package dev.multisystem.client;

import java.util.Locale;

/** Measures real output bytes; unknown sizes stay indeterminate and completion is never inferred. */
final class InstallProgressMetrics {
    private final long started;
    private long sampledAt;
    private long sampledBytes;
    private double speed;

    InstallProgressMetrics(long nowNanos) { started = sampledAt = nowNanos; }

    synchronized void resetStage(long nowNanos) {
        sampledAt = nowNanos;
        sampledBytes = 0;
        speed = 0;
    }

    synchronized String[] describe(long done, long total, long nowNanos, boolean finished) {
        long delta = nowNanos - sampledAt;
        if (delta >= 250_000_000L) {
            double measured = Math.max(0, done - sampledBytes) * 1_000_000_000d / delta;
            speed = measured == 0 ? 0 : speed == 0 ? measured : speed * 0.65 + measured * 0.35;
            sampledAt = nowNanos;
            sampledBytes = done;
        }
        String data = bytes(done) + (total > 0 ? " / " + bytes(total) : " 已处理");
        if (!finished && speed > 0) data += "  ·  " + bytes((long) speed) + "/s";
        String time = "已用 " + duration(Math.max(0, (nowNanos - started) / 1_000_000_000L));
        if (!finished && total > done && speed > 0) {
            time += "  ·  预计剩余 " + duration((long) Math.ceil((total - done) / speed));
        }
        return new String[]{data, time};
    }

    static int percent(long done, long total) {
        if (total <= 0) return -1;
        return (int) Math.max(0, Math.min(99, done * 100d / total));
    }

    static String bytes(long bytes) {
        if (bytes < 1024) return Math.max(0, bytes) + " B";
        if (bytes < 1024L * 1024) return String.format(Locale.ROOT, "%.1f KiB", bytes / 1024d);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1f MiB", bytes / 1048576d);
        return String.format(Locale.ROOT, "%.2f GiB", bytes / 1073741824d);
    }

    static String duration(long seconds) {
        return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }
}
