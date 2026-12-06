package dev.multisystem.client;

import java.util.Locale;
import java.util.ArrayDeque;

/** Measures real output bytes; unknown sizes stay indeterminate and completion is never inferred. */
final class InstallProgressMetrics {
    private final long started;
    private static final long WINDOW_NANOS = 3_000_000_000L;
    private final ArrayDeque<long[]> samples = new ArrayDeque<>();
    private double speed;

    InstallProgressMetrics(long nowNanos) { started = nowNanos; resetStage(nowNanos); }

    synchronized void resetStage(long nowNanos) {
        samples.clear();
        samples.add(new long[]{nowNanos, 0});
        speed = 0;
    }

    synchronized String[] describe(long done, long total, long nowNanos, boolean finished) {
        long[] latest = samples.peekLast();
        if (done < latest[1]) resetStage(nowNanos);
        if (nowNanos - samples.peekLast()[0] >= 250_000_000L) {
            samples.add(new long[]{nowNanos, done});
            while (samples.size() > 2) {
                long[] oldest = samples.removeFirst();
                if (samples.peekFirst()[0] > nowNanos - WINDOW_NANOS) {
                    samples.addFirst(oldest);
                    break;
                }
            }
            long[] first = samples.peekFirst();
            long delta = nowNanos - first[0];
            speed = delta > 0 ? Math.max(0, done - first[1]) * 1_000_000_000d / delta : 0;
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
