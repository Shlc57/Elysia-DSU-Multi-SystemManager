package dev.multisystem.client;

import java.io.StringReader;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Properties;

/** Build timestamps come from this slot's system properties, never file/installation timestamps. */
final class SlotBuildTime {
    static long parse(String text) {
        Properties properties = new Properties();
        try { properties.load(new StringReader(text)); }
        catch (Exception ignored) { return 0; }
        for (String key : new String[]{"ro.system.build.date.utc", "ro.build.date.utc"}) {
            long result = fromSeconds(properties.getProperty(key, ""));
            if (result > 0) return result;
        }
        for (String key : new String[]{"ro.system.build.date", "ro.build.date"}) {
            try {
                String date = properties.getProperty(key, "").trim().replaceAll("\\s+", " ");
                return ZonedDateTime.parse(date, DateTimeFormatter.ofPattern("EEE MMM d HH:mm:ss z yyyy", Locale.US))
                        .toInstant().toEpochMilli();
            } catch (Exception ignored) { }
        }
        return 0;
    }

    static long fromSeconds(String value) {
        try {
            long seconds = Long.parseLong(value.trim());
            // Reject unset, overflowed and millisecond-valued properties.
            return seconds > 0 && seconds < 32_503_680_000L ? seconds * 1000L : 0;
        } catch (Exception ignored) { return 0; }
    }

    static String label(long milliseconds) {
        if (milliseconds <= 0) return "未知";
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(milliseconds));
    }
}
