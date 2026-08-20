package gg.theapex.core.managers.punishment;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;

import java.io.*;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class JsonPunishmentStorage implements PunishmentStorage {

    private final ApexCore plugin;
    private final Gson gson;
    private final File dataFile;

    public JsonPunishmentStorage(ApexCore plugin) {
        this.plugin   = plugin;
        this.gson     = new GsonBuilder().setPrettyPrinting().create();
        this.dataFile = new File(plugin.getDataFolder(), "data/punishments.json");
    }

    @Override
    public Map<String, List<Punishment>> loadAll() {
        if (!dataFile.exists()) return new ConcurrentHashMap<>();
        try (FileReader reader = new FileReader(dataFile)) {
            Type type = new TypeToken<ConcurrentHashMap<String, List<Punishment>>>(){}.getType();
            Map<String, List<Punishment>> loaded = gson.fromJson(reader, type);
            return loaded != null ? new ConcurrentHashMap<>(loaded) : new ConcurrentHashMap<>();
        } catch (IOException e) {
            plugin.getLogger().severe("[PunishmentStorage] Failed to load JSON: " + e.getMessage());
            return new ConcurrentHashMap<>();
        }
    }

    @Override
    public void saveAll(Map<String, List<Punishment>> cache) {
        if (!dataFile.getParentFile().exists()) dataFile.getParentFile().mkdirs();
        try (FileWriter writer = new FileWriter(dataFile)) {
            gson.toJson(cache, writer);
        } catch (IOException e) {
            plugin.getLogger().severe("[PunishmentStorage] Failed to save JSON: " + e.getMessage());
        }
    }

    @Override
    public void upsert(Punishment punishment) {
        // JSON mode persists the full cache via saveAll
    }

    @Override
    public void delete(java.util.Collection<Punishment> punishments) {
        // JSON mode rewrites the whole file via saveAll, so removals are implicit
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    public File getDataFile() {
        return dataFile;
    }
}
