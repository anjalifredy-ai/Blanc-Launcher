package com.blanc.mod;

import com.blanc.mod.net.Tunnel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.util.HttpUtil;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Puts the open singleplayer world online. Each world keeps its own room code (blanc_room.json in the world folder),
 * so the code stays the same every time the world is hosted again.
 */
public final class BlancHost {
    private static final String ALPHA = "ABCDEFGHJKMNPQRSTVWXYZ23456789";
    private static final Logger LOG = Logger.getLogger("blanc-host");

    public enum State { OFF, STARTING, ONLINE, ERROR }

    public static volatile boolean autoHost = false;
    public static volatile State state = State.OFF;
    public static volatile String code = "";
    public static volatile String address = "";
    public static volatile String error = "";

    private static Tunnel tunnel;
    private static Thread beat;
    private static String token = "";
    private static Path dir;

    public static boolean hosting() { return state == State.STARTING || state == State.ONLINE; }

    public static synchronized void start(IntegratedServer server) {
        if (hosting()) return;
        state = State.STARTING;
        error = "";
        address = "";
        try {
            loadOrCreate(server.getWorldPath(LevelResource.ROOT));
            int port = server.getPort() > 0 && server.isPublished() ? server.getPort() : HttpUtil.getAvailablePort();
            if (!server.isPublished()) {
                if (!server.publishServer(server.getDefaultGameType(), false, port)) throw new IllegalStateException("could not open the world to the network");
            }
            writePortFile(port);
            tunnel = new Tunnel(port, LOG, BlancHost::onDomain);
            tunnel.start();
            beat = new Thread(BlancHost::heartbeat, "blanc-room-heartbeat");
            beat.setDaemon(true);
            beat.start();
            Minecraft.getInstance().execute(() -> Minecraft.getInstance().gui.getChat().addMessage(
                    net.minecraft.network.chat.Component.literal("[Blanc] Room code: " + code + "  (friends: Blanc icon > Join)")));
        } catch (Throwable t) {
            state = State.ERROR;
            error = String.valueOf(t.getMessage());
            LOG.warning("host failed: " + t);
        }
    }

    public static synchronized void stop() {
        if (tunnel != null) tunnel.stop();
        clearPortFile();
        tunnel = null;
        if (beat != null) beat.interrupt();
        beat = null;
        state = State.OFF;
        address = "";
    }

    /** Tells the Blanc launcher a world is open, so it can keep it online after the player leaves. */
    private static void writePortFile(int port) {
        try {
            Path cfg = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
            Files.writeString(cfg.resolve("blanc_lan_port.txt"), String.valueOf(port), StandardCharsets.UTF_8);
        } catch (Exception ignored) { }
    }

    private static void clearPortFile() {
        try { Files.deleteIfExists(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("blanc_lan_port.txt")); } catch (Exception ignored) { }
    }

    private static void onDomain(String domain) {
        address = domain;
        publishNow();
        state = State.ONLINE;
    }

    private static void publishNow() {
        if (address.isEmpty()) return;
        String r = RoomCloud.publish(code, token, address);
        if ("taken".equals(r)) {
            // Someone else owns this random code. Pick a fresh one and keep going.
            code = randomCode();
            r = RoomCloud.publish(code, token, address);
            if (dir != null) persistIfChanged(dir);
        }
        if (r == null) LOG.warning("room registry unreachable");
    }

    private static void heartbeat() {
        try {
            while (hosting()) {
                Thread.sleep(60_000);
                publishNow();
            }
        } catch (InterruptedException ignored) { }
    }

    private static String randomCode() {
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) sb.append(ALPHA.charAt(r.nextInt(ALPHA.length())));
        return sb.toString();
    }

    private static final Pattern CODE = Pattern.compile("\"code\"\\s*:\\s*\"([A-Z0-9]{5})\"");
    private static final Pattern TOK = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"");

    private static void loadOrCreate(Path worldDir) throws Exception {
        dir = worldDir;
        Path f = worldDir.resolve("blanc_room.json");
        if (Files.exists(f)) {
            String s = Files.readString(f, StandardCharsets.UTF_8);
            Matcher c = CODE.matcher(s), t = TOK.matcher(s);
            if (c.find() && t.find()) { code = c.group(1); token = t.group(1); return; }
        }
        code = randomCode();
        token = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().substring(0, 8);
        Files.writeString(f, "{\"code\":\"" + code + "\",\"token\":\"" + token + "\"}", StandardCharsets.UTF_8);
    }

    // The code may change if it was taken: remember the final one.
    static void persistIfChanged(Path worldDir) {
        try { Files.writeString(worldDir.resolve("blanc_room.json"), "{\"code\":\"" + code + "\",\"token\":\"" + token + "\"}", StandardCharsets.UTF_8); } catch (Exception ignored) { }
    }

    private BlancHost() {}
}
