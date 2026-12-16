package com.zaneriis.colorblindpack;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;

public final class ColorblindPackPlugin extends JavaPlugin {

    public static final List<String> PACK_IDS = List.of("wool", "concrete", "all");

    private final Map<String, UUID> packUuids = new LinkedHashMap<>();
    private final Map<UUID, Integer> requestVersions = new ConcurrentHashMap<>();
    private PackService packService;
    private SelectionStore selectionStore;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        for (String id : PACK_IDS) {
            packUuids.put(id, UUID.nameUUIDFromBytes(("colorblindpack:" + id).getBytes(StandardCharsets.UTF_8)));
        }
        selectionStore = new SelectionStore(new File(getDataFolder(), "selections.yml"));
        packService = new PackService(this);

        ColorblindPackCommand command = new ColorblindPackCommand(this);
        var pluginCommand = getCommand("colorblindpack");
        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            pluginCommand.setTabCompleter(command);
        }
        getServer().getPluginManager().registerEvents(new PlayerConnectionListener(this), this);

        preloadPacks();
    }

    public void reloadPlugin() {
        reloadConfig();
        packService.reload();
        preloadPacks();
    }

    public void preloadPacks() {
        if (!getConfig().getBoolean("preload-packs", true)) {
            return;
        }
        for (String id : PACK_IDS) {
            packService.resolve(id).whenComplete((pack, error) -> {
                if (error != null) {
                    getLogger().warning("Prechargement du pack " + id + " impossible : " + describe(error));
                } else {
                    getLogger().info("Pack " + id + " pret (" + pack.url() + ")");
                }
            });
        }
    }

    public PackService packService() {
        return packService;
    }

    public SelectionStore selections() {
        return selectionStore;
    }

    public boolean isValidPack(String id) {
        return packUuids.containsKey(id);
    }

    public void applyOnline(Player target, String packId, CommandSender feedback) {
        if (!isValidPack(packId)) {
            throw new IllegalArgumentException("Unknown pack: " + packId);
        }
        int version = requestVersions.merge(target.getUniqueId(), 1, Integer::sum);
        removePackLayers(target);
        if (feedback != null && feedback != target) {
            send(feedback, "loading", Map.of("player", target.getName(), "pack", packId));
        }

        packService.resolve(packId).whenComplete((pack, error) -> {
            if (!isEnabled()) {
                return;
            }
            if (error != null) {
                String message = describe(error);
                getLogger().warning("Application du pack " + packId + " a " + target.getName() + " impossible : " + message);
                Bukkit.getScheduler().runTask(this, () -> {
                    if (feedback != null) {
                        send(feedback, "error", Map.of("error", message));
                    }
                });
                return;
            }
            Bukkit.getScheduler().runTask(this, () -> {
                if (!target.isOnline()) {
                    return;
                }
                if (requestVersions.getOrDefault(target.getUniqueId(), 0) != version) {
                    return;
                }
                addPackLayer(target, packId, pack);
                Map<String, String> placeholders = Map.of("player", target.getName(), "pack", packId);
                if (feedback != null && feedback != target) {
                    send(feedback, "applied", placeholders);
                }
                send(target, "applied-target", placeholders);
            });
        });
    }

    public void clearOnline(Player target, CommandSender feedback) {
        requestVersions.merge(target.getUniqueId(), 1, Integer::sum);
        removePackLayers(target);
        Map<String, String> placeholders = Map.of("player", target.getName());
        if (feedback != null && feedback != target) {
            send(feedback, "cleared", placeholders);
        }
        send(target, "cleared-target", placeholders);
    }

    public void handleJoin(Player player) {
        if (!getConfig().getBoolean("persist-on-rejoin", true)) {
            return;
        }
        String packId = selectionStore.get(player.getUniqueId());
        if (packId == null || !isValidPack(packId)) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (player.isOnline()) {
                applyOnline(player, packId, null);
            }
        }, 20L);
    }

    private void addPackLayer(Player player, String packId, ResolvedPack pack) {
        String prompt = getConfig().getString("resource-pack.prompt", "");
        if (prompt != null && prompt.isBlank()) {
            prompt = null;
        }
        boolean force = getConfig().getBoolean("resource-pack.force", true);
        player.addResourcePack(packUuids.get(packId), pack.url(), pack.sha1(), prompt, force);
    }

    private void removePackLayers(Player player) {
        for (UUID uuid : packUuids.values()) {
            player.removeResourcePack(uuid);
        }
    }

    public void send(CommandSender receiver, String key, Map<String, String> placeholders) {
        if (receiver == null) {
            return;
        }
        String raw = getConfig().getString("messages." + key, key);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            raw = raw.replace("%" + entry.getKey() + "%", entry.getValue());
        }
        receiver.sendMessage(MiniMessage.miniMessage().deserialize(raw));
    }

    public static String describe(Throwable error) {
        Throwable current = error;
        while ((current instanceof CompletionException || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.isBlank() ? current.getClass().getSimpleName() : message;
    }
}
