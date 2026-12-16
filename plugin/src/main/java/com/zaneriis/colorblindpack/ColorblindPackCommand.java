package com.zaneriis.colorblindpack;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ColorblindPackCommand implements CommandExecutor, TabCompleter {

    private final ColorblindPackPlugin plugin;

    public ColorblindPackCommand(ColorblindPackPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("colorblindpack.use")) {
            plugin.send(sender, "no-permission", Map.of());
            return true;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("colorblindpack.reload")) {
                plugin.send(sender, "no-permission", Map.of());
                return true;
            }
            plugin.reloadPlugin();
            plugin.send(sender, "reloaded", Map.of());
            return true;
        }

        if (args.length != 2) {
            plugin.send(sender, "usage", Map.of());
            return true;
        }

        String targetName = args[0];
        String packArg = args[1].toLowerCase(Locale.ROOT);
        boolean clear = packArg.equals("clear") || packArg.equals("none") || packArg.equals("remove");
        if (!clear && !plugin.isValidPack(packArg)) {
            plugin.send(sender, "invalid-pack", Map.of());
            return true;
        }

        Player online = Bukkit.getPlayerExact(targetName);
        if (online != null) {
            if (clear) {
                plugin.selections().clear(online.getUniqueId());
                plugin.clearOnline(online, sender);
            } else {
                plugin.selections().set(online.getUniqueId(), packArg);
                plugin.applyOnline(online, packArg, sender);
            }
            return true;
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayerIfCached(targetName);
        if (offline == null || !offline.hasPlayedBefore()) {
            plugin.send(sender, "player-not-found", Map.of());
            return true;
        }

        if (clear) {
            plugin.selections().clear(offline.getUniqueId());
            plugin.send(sender, "offline-cleared", Map.of("player", targetName));
        } else {
            plugin.selections().set(offline.getUniqueId(), packArg);
            plugin.send(sender, "offline-saved", Map.of("player", targetName, "pack", packArg));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> suggestions = new ArrayList<>();
        if (!sender.hasPermission("colorblindpack.use")) {
            return suggestions;
        }
        if (args.length == 1) {
            if (sender.hasPermission("colorblindpack.reload") && "reload".startsWith(args[0].toLowerCase(Locale.ROOT))) {
                suggestions.add("reload");
            }
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    suggestions.add(player.getName());
                }
            }
        } else if (args.length == 2) {
            List<String> packs = new ArrayList<>(ColorblindPackPlugin.PACK_IDS);
            packs.add("clear");
            for (String pack : packs) {
                if (pack.startsWith(args[1].toLowerCase(Locale.ROOT))) {
                    suggestions.add(pack);
                }
            }
        }
        return suggestions;
    }
}
