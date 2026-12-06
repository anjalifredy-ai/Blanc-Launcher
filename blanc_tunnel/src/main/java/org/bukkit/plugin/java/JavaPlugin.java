package org.bukkit.plugin.java;

/** Compile-time stand-in for Bukkit's JavaPlugin. It is left out of the jar; the server provides the real class. */
public abstract class JavaPlugin {
    public void onEnable() { }

    public void onDisable() { }

    public final org.bukkit.Server getServer() { return null; }

    public java.util.logging.Logger getLogger() { return null; }
}
