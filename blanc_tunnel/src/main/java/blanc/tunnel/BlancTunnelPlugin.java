package blanc.tunnel;

import org.bukkit.plugin.java.JavaPlugin;

/**
 * Blanc Launcher's public-address tunnel. Speaks the open e4mc/"quiclime" relay protocol
 * (the e4all client is MIT licensed) so a Paper server gets an address like name.sg.e4mc.link.
 * Prints "[BlancTunnel] address: ..." for the launcher to read.
 */
public final class BlancTunnelPlugin extends JavaPlugin {
    private E4Tunnel tunnel;

    @Override
    public void onEnable() {
        int port = getServer().getPort();
        tunnel = new E4Tunnel(port, getLogger());
        tunnel.start();
    }

    @Override
    public void onDisable() {
        if (tunnel != null) tunnel.stop();
    }
}
