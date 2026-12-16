package com.zaneriis.colorblindpack;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public final class PlayerConnectionListener implements Listener {

    private final ColorblindPackPlugin plugin;

    public PlayerConnectionListener(ColorblindPackPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        plugin.handleJoin(event.getPlayer());
    }
}
