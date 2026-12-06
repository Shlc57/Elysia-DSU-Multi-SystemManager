package dev.multisystem.client;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** gsi_tool prints allocation progress with carriage returns and ANSI colors. */
final class GsiToolProgress {
    private static final Pattern ALLOCATION = Pattern.compile("^create\\s+(userdata|[a-z][a-z0-9_]*)\\s+(\\d{1,3})%.*");

    static String allocationLabel(String line) {
        String plain = line.replaceAll("\\x1b\\[[0-9;]*[A-Za-z]", "").trim();
        Matcher match = ALLOCATION.matcher(plain);
        if (!match.matches()) return "";
        int percent = Integer.parseInt(match.group(2));
        if (percent > 100) return "";
        return "正在分配 " + match.group(1) + " 空间（" + percent + "%）";
    }
}
