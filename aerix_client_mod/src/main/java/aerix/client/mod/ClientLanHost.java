package aerix.client.mod;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * Opens every single-player world to LAN by itself, for good, as soon as the player is in it.
 *
 * It then writes the LAN port to {@code config/blanc_lan_port.txt}. The launcher sees that file,
 * puts a public tunnel in front of the port and writes the address it got to
 * {@code config/blanc_lan_address.txt}. Friends join that address.
 *
 * Everything is found by signature instead of by name, so the same jar works on intermediary and
 * Mojang-mapped Minecraft versions. {@code config/blanc_lan.properties} with {@code auto=false}
 * turns it off.
 */
final class ClientLanHost {
    private Method getServer;
    private Method publish;
    private Method defaultMode;
    private Object pending;
    private Object done;
    private int waited;

    private int port;
    private int polls;
    private boolean enabled = true;

    void tick(Object mc, File runDir) {
        try {
            if (runDir == null) return;
            Object server = singleplayerServer(mc);
            if (server == null) {
                if (done != null || pending != null) clearFiles(runDir);
                done = null;
                pending = null;
                port = 0;
                return;
            }
            if (server != pending) {
                pending = server;
                waited = 0;
                port = 0;
                done = null;
            }
            // Give the world about three seconds to finish loading before opening it.
            if (waited < 30) { waited++; return; }
            if (polls++ % 10 == 0) enabled = autoEnabled(runDir);
            File portFile = new File(runDir, "config/blanc_lan_port.txt");
            if (port == 0) {
                if (!enabled || done == server) return;
                done = server;
                int p = freePort();
                if (p <= 0) return;
                if (publish == null) resolve(server);
                if (publish == null) return;
                Object mode = defaultMode != null ? defaultMode.invoke(server) : null;
                if (mode == null) mode = survival(publish.getParameterTypes()[0]);
                if (mode == null) return;
                Object ok = publish.invoke(server, mode, Boolean.FALSE, Integer.valueOf(p));
                if (Boolean.TRUE.equals(ok)) { port = p; write(portFile, String.valueOf(p)); }
                return;
            }
            // Already open to LAN: the switch only decides whether the launcher keeps a tunnel on it.
            if (enabled && !portFile.isFile()) write(portFile, String.valueOf(port));
            else if (!enabled && portFile.isFile()) clearFiles(runDir);
        } catch (Throwable ignored) {
        }
    }

    private Object singleplayerServer(Object mc) throws Exception {
        if (getServer == null) {
            for (Method m : mc.getClass().getMethods()) {
                String rt = m.getReturnType().getName();
                if (m.getParameterTypes().length == 0 && (rt.endsWith(".IntegratedServer") || rt.endsWith(".class_1132"))) {
                    getServer = m;
                    break;
                }
            }
        }
        return getServer == null ? null : getServer.invoke(mc);
    }

    private void resolve(Object server) {
        for (Method m : server.getClass().getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 3 && p[0].isEnum() && p[1] == boolean.class && p[2] == int.class && m.getReturnType() == boolean.class) {
                publish = m;
                break;
            }
        }
        if (publish == null) return;
        Class<?> modeType = publish.getParameterTypes()[0];
        for (Method m : server.getClass().getMethods()) {
            if (m.getParameterTypes().length == 0 && m.getReturnType() == modeType) {
                defaultMode = m;
                break;
            }
        }
    }

    private static Object survival(Class<?> enumType) {
        Object[] all = enumType.getEnumConstants();
        if (all == null) return null;
        for (Object o : all) {
            String n = String.valueOf(o);
            if (n.equalsIgnoreCase("survival") || n.equals("field_9215")) return o;
            if (o instanceof Enum && ((Enum<?>) o).name().equalsIgnoreCase("survival")) return o;
        }
        return all.length > 1 ? all[1] : null;
    }

    private static boolean autoEnabled(File runDir) {
        File f = new File(runDir, "config/blanc_lan.properties");
        if (!f.isFile()) return true;
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            Properties p = new Properties();
            p.load(in);
            return !"false".equalsIgnoreCase(p.getProperty("auto", "true").trim());
        } catch (Throwable t) {
            return true;
        }
    }

    private static int freePort() {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        } catch (Throwable t) {
            return -1;
        }
    }

    private static void write(File f, String text) throws Exception {
        File parent = f.getParentFile();
        if (parent != null) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void clearFiles(File runDir) {
        new File(runDir, "config/blanc_lan_port.txt").delete();
        new File(runDir, "config/blanc_lan_address.txt").delete();
    }
}
