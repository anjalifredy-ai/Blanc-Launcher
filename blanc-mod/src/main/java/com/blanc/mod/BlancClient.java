package com.blanc.mod;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;

public final class BlancClient implements ClientModInitializer {
    /** A small button with a pixel "two players" icon. */
    private static final class IconButton extends Button {
        IconButton(int x, int y, net.minecraft.client.gui.screens.Screen screen) {
            super(x, y, 20, 20, Component.literal("Blanc Multiplayer"), b -> Minecraft.getInstance().setScreen(new BlancScreen(screen)), DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            super.renderWidget(g, mx, my, pt);
            int x = getX(), y = getY();
            int on = BlancHost.hosting() ? 0xFF55FF55 : 0xFFFFFFFF;
            // back player
            g.fill(x + 11, y + 4, x + 15, y + 8, 0xFFB0B0C0);
            g.fill(x + 10, y + 9, x + 16, y + 15, 0xFFB0B0C0);
            // front player
            g.fill(x + 5, y + 5, x + 10, y + 10, on);
            g.fill(x + 4, y + 11, x + 11, y + 17, on);
        }
    }

    @Override
    public void onInitializeClient() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof TitleScreen) {
                Screens.getButtons(screen).add(new IconButton(6, 6, screen));
            } else if (screen instanceof JoinMultiplayerScreen) {
                Screens.getButtons(screen).add(new IconButton(6, 6, screen));
            } else if (screen instanceof PauseScreen) {
                Screens.getButtons(screen).add(new IconButton(6, 6, screen));
            }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (BlancHost.autoHost && server instanceof IntegratedServer is) {
                BlancHost.autoHost = false;
                Thread t = new Thread(() -> BlancHost.start(is), "blanc-host-start");
                t.setDaemon(true);
                t.start();
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (server instanceof IntegratedServer) BlancHost.stop();
        });
    }
}
