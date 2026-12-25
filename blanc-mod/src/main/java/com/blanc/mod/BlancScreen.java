package com.blanc.mod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Blanc Multiplayer: host the open world, or join a friend with a 5-letter room code. Plain buttons only, so it survives small UI API changes. */
public final class BlancScreen extends Screen {
    private final Screen parent;
    private EditBox box;
    private Button join, status, host;
    private int tick;

    public BlancScreen(Screen parent) {
        super(Component.literal("Blanc Multiplayer"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int y = this.height / 2 - 70;
        status = Button.builder(Component.literal(""), b -> copyCode()).bounds(cx - 110, y, 220, 20).build();
        this.addRenderableWidget(status);
        host = Button.builder(Component.literal("Host World"), b -> doHost()).bounds(cx - 110, y + 26, 220, 20).build();
        this.addRenderableWidget(host);
        box = new EditBox(this.font, cx - 110, y + 60, 220, 20, Component.literal("Room code"));
        box.setMaxLength(24);
        box.setHint(Component.literal("Room code, e.g. RX57T"));
        this.addRenderableWidget(box);
        join = Button.builder(Component.literal("Join World"), b -> doJoin()).bounds(cx - 110, y + 86, 220, 20).build();
        this.addRenderableWidget(join);
        Button voice = Button.builder(Component.literal("Voice Chat (coming next)"), b -> { }).bounds(cx - 110, y + 112, 220, 20).build();
        voice.active = false;
        this.addRenderableWidget(voice);
        this.addRenderableWidget(Button.builder(Component.literal("Back"), b -> Minecraft.getInstance().setScreen(parent))
                .bounds(cx - 110, y + 142, 220, 20).build());
        refresh();
    }

    @Override
    public void tick() {
        if (++tick % 10 == 0) refresh();
    }

    private void refresh() {
        if (BlancHost.hosting()) {
            String st = BlancHost.state == BlancHost.State.ONLINE ? "ONLINE" : "Connecting...";
            status.setMessage(Component.literal("Room code: " + BlancHost.code + "  (" + st + ")  - click to copy"));
            host.setMessage(Component.literal("Stop Hosting"));
        } else if (BlancHost.state == BlancHost.State.ERROR) {
            status.setMessage(Component.literal("Error: " + BlancHost.error));
            host.setMessage(Component.literal("Host World"));
        } else {
            status.setMessage(Component.literal(Minecraft.getInstance().getSingleplayerServer() != null ? "World is private" : "Not hosting"));
            host.setMessage(Component.literal("Host World"));
        }
        status.active = BlancHost.hosting();
    }

    private void copyCode() {
        if (BlancHost.hosting()) Minecraft.getInstance().keyboardHandler.setClipboard(BlancHost.code);
    }

    private void doHost() {
        Minecraft mc = Minecraft.getInstance();
        if (BlancHost.hosting()) { BlancHost.stop(); refresh(); return; }
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null) {
            host.active = false;
            Thread t = new Thread(() -> { BlancHost.start(server); mc.execute(() -> { host.active = true; refresh(); }); }, "blanc-host-start");
            t.setDaemon(true);
            t.start();
        } else {
            // From the title screen: pick a world and it goes online by itself once it loads.
            BlancHost.autoHost = true;
            mc.setScreen(new SelectWorldScreen(this));
        }
    }

    private void doJoin() {
        String raw = box.getValue().trim();
        if (raw.isEmpty()) return;
        join.active = false;
        join.setMessage(Component.literal("Looking for room..."));
        Minecraft mc = Minecraft.getInstance();
        Thread t = new Thread(() -> {
            String code = raw.toUpperCase().replaceAll("[^A-Z0-9]", "");
            String target = code.length() == 5 ? RoomCloud.resolve(code) : null;
            if (target == null) target = BlancCode.resolve(raw);
            final String addr = target;
            mc.execute(() -> {
                join.active = true;
                if (addr == null) { join.setMessage(Component.literal("Room not found (host offline?)")); return; }
                join.setMessage(Component.literal("Join World"));
                ServerData data = new ServerData("Blanc Room " + code, addr, ServerData.Type.OTHER);
                connect(parent, mc, ServerAddress.parseString(addr), data);
            });
        }, "blanc-room-join");
        t.setDaemon(true);
        t.start();
    }

    /** ConnectScreen.startConnecting changed its parameter list between versions, so fill it by type. */
    private static void connect(Screen parent, Minecraft mc, ServerAddress addr, ServerData data) {
        try {
            Class<?> cls = Class.forName("net.minecraft.client.gui.screens.ConnectScreen");
            for (Method m : cls.getDeclaredMethods()) {
                if (!m.getName().equals("startConnecting") || !Modifier.isStatic(m.getModifiers())) continue;
                Class<?>[] types = m.getParameterTypes();
                Object[] args = new Object[types.length];
                for (int i = 0; i < types.length; i++) {
                    Class<?> t = types[i];
                    if (t.isAssignableFrom(Screen.class) && Screen.class.isAssignableFrom(t) || t == Screen.class) args[i] = parent;
                    else if (t == Minecraft.class) args[i] = mc;
                    else if (t == ServerAddress.class) args[i] = addr;
                    else if (t == ServerData.class) args[i] = data;
                    else if (t == boolean.class) args[i] = Boolean.FALSE;
                    else args[i] = null;
                }
                m.setAccessible(true);
                m.invoke(null, args);
                return;
            }
        } catch (ReflectiveOperationException ignored) {
        }
    }
}
