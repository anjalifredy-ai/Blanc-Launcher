package com.blanc.mod.bots;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.PacketFlow;

/** A connection that goes nowhere: a bot is a real server-side player without a client behind it. */
final class FakeConnection extends Connection {
    FakeConnection() {
        super(PacketFlow.SERVERBOUND);
        this.channel = new EmbeddedChannel();
    }

    /** Drops what the server queued for the bot's non-existent client. */
    void drain() {
        if (channel instanceof EmbeddedChannel e) e.releaseOutbound();
    }

    @Override public void setReadOnly() {}
    @Override public void handleDisconnection() {}
    @Override public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> info, T listener) {}
    @Override public void setupOutboundProtocol(ProtocolInfo<?> info) {}
}
