package net.kdt.pojavlaunch.aerix.worldshare;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure rules for the VoxelPort tunnel mod and the DuckDNS name in front of it. */
public final class VoxelPortPolicy {
    private VoxelPortPolicy() { }

    /** VoxelPort 1.5.0 (final release) ships one jar for these versions only. */
    public static boolean supports(String mcVersion) {
        return mcVersion != null && mcVersion.matches("26\\.1(?:\\.[12])?|26\\.[23]");
    }

    private static final Pattern STARTED = Pattern.compile(
        "^\\[\\d{2}:\\d{2}:\\d{2}\\] \\[[^\\]\\r\\n]+/INFO\\](?: \\[[^\\]\\r\\n]+\\]| \\([^()\\r\\n]+\\))?:? (?:\\(voxelport\\) )?"
        + "VoxelPort server relay started\\. Players connect via (play(?:-eu)?\\.voxelport\\.in:[0-9]{1,5})$");

    /** The public address from a logger line, or null. Chat lines are ignored so they cannot forge one. */
    public static String addressEvent(String line) {
        if (line == null || line.toLowerCase(java.util.Locale.ROOT).contains("[chat]")) return null;
        Matcher m = STARTED.matcher(line.trim());
        return m.matches() ? m.group(1) : null;
    }

    /** Accepts "rikky" or "rikky.duckdns.org"; returns the bare label, or null if invalid. */
    public static String subdomain(String text) {
        if (text == null) return null;
        String s = text.trim().toLowerCase(java.util.Locale.ROOT);
        if (s.endsWith(".duckdns.org")) s = s.substring(0, s.length() - ".duckdns.org".length());
        return s.matches("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?") ? s : null;
    }
}
