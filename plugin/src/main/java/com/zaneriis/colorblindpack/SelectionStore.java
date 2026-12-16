package com.zaneriis.colorblindpack;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

public final class SelectionStore {

    private final File file;
    private YamlConfiguration config;

    public SelectionStore(File file) {
        this.file = file;
        this.config = YamlConfiguration.loadConfiguration(file);
    }

    public synchronized String get(UUID playerId) {
        return config.getString("players." + playerId);
    }

    public synchronized void set(UUID playerId, String packId) {
        config.set("players." + playerId, packId);
        save();
    }

    public synchronized void clear(UUID playerId) {
        config.set("players." + playerId, null);
        save();
    }

    private void save() {
        try {
            File parent = file.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            config.save(file);
        } catch (IOException exception) {
            throw new IllegalStateException("Impossible de sauvegarder " + file, exception);
        }
    }
}
