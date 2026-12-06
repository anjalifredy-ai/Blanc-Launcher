package org.bukkit;

/** Compile-time stand-in for Bukkit's Server. It is left out of the jar; the server provides the real interface. */
public interface Server {
    int getPort();
}
