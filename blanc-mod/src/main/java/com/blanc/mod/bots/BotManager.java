package com.blanc.mod.bots;

import com.mojang.authlib.GameProfile;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;

/** Reads config/blanc_bots.properties (written by the launcher) and keeps that many bots in the world. */
public final class BotManager implements ModInitializer {
    private int tick;
    private long lastModified = -1;

    @Override
    public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(this::onTick);
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> { try {
            if (sender instanceof BotPlayer) return;
            String text = message.signedContent();
            String topic = BotChat.topic(text);
            List<BotPlayer> bots = bots(sender.level().getServer());
            if (bots.isEmpty()) return;
            // A line that names a bot goes to that one; otherwise one bot answers.
            BotPlayer target = null;
            for (BotPlayer b : bots)
                if (text.toLowerCase().contains(b.getGameProfile().name().toLowerCase())) target = b;
            if (target == null && topic == null) return;
            if (target == null) target = bots.get((int) (Math.random() * bots.size()));
            ServerPlayer victim = null;
            for (ServerPlayer p : sender.level().getServer().getPlayerList().getPlayers())
                if (p != sender && text.toLowerCase().contains(p.getGameProfile().name().toLowerCase()) && !(p instanceof BotPlayer && p == target)) victim = p;
            target.onChat(sender, topic, victim);
        } catch (Throwable t) { } });
    }

    private static List<BotPlayer> bots(MinecraftServer server) {
        List<BotPlayer> out = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (p instanceof BotPlayer b) out.add(b);
        return out;
    }

    private void onTick(MinecraftServer server) {
        if (++tick % 40 != 0) return;
        try {
            File f = new File(FabricLoader.getInstance().getConfigDir().toFile(), "blanc_bots.properties");
            int want = 0;
            String lang = "hinglish", level = "pro", style = "mix", names = "Rahul,Aman,Vikram,Karan";
            if (f.isFile()) {
                Properties p = new Properties();
                try (FileInputStream in = new FileInputStream(f)) { p.load(in); }
                want = Math.max(0, Math.min(8, Integer.parseInt(p.getProperty("count", "0").trim())));
                lang = p.getProperty("lang", lang).trim().toLowerCase();
                level = p.getProperty("level", level).trim().toLowerCase();
                names = p.getProperty("names", names);
                style = p.getProperty("style", style).trim().toLowerCase();
            }
            List<BotPlayer> have = bots(server);
            // A bot never starts before a real player is standing in the world.
            ServerPlayer owner = null;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) if (!(p instanceof BotPlayer) && p.tickCount > 60) { owner = p; break; }
            if (owner == null) return;
            while (have.size() > want) server.getPlayerList().remove(have.remove(have.size() - 1));
            String[] pool = names.split(",");
            for (int i = have.size(); i < want; i++) {
                String name = pool[i % pool.length].trim();
                if (name.isEmpty() || server.getPlayerList().getPlayerByName(name) != null) name = "Bot" + (i + 1);
                GameProfile profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name);
                BotPlayer bot = new BotPlayer(server, (net.minecraft.server.level.ServerLevel) owner.level(), profile, lang, level);
                bot.forcedStyle = style;
                server.getPlayerList().placeNewPlayer(bot.connectionStub(), bot,
                        new CommonListenerCookie(profile, 0, bot.clientInformation(), false));
                bot.connection.teleport(owner.getX() + 2 + i, owner.getY(), owner.getZ() + 2, owner.getYRot(), 0f);
                bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WOODEN_SWORD));
                bot.say("join");
            }
        } catch (Throwable t) {
            // Bots are a bonus: never take the world down with them.
        }
    }
}
