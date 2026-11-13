package com.yunqi.renju;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 战绩记录：仅保存胜场、当前连胜与最高连胜，不记录对手。 */
public class StatsManager {

    private final YunqiRenju plugin;
    // [0] 胜场 [1] 当前连胜 [2] 最高连胜
    private final Map<UUID, int[]> stats = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();

    public StatsManager(YunqiRenju plugin) {
        this.plugin = plugin;
    }

    public void load() {
        stats.clear();
        names.clear();
        File file = new File(plugin.getDataFolder(), "stats.yml");
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("stats");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                stats.put(uuid, new int[]{
                        root.getInt(key + ".wins"),
                        root.getInt(key + ".streak"),
                        root.getInt(key + ".best")});
                names.put(uuid, root.getString(key + ".name", "???"));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, int[]> entry : stats.entrySet()) {
            String path = "stats." + entry.getKey();
            int[] value = entry.getValue();
            yaml.set(path + ".name", names.get(entry.getKey()));
            yaml.set(path + ".wins", value[0]);
            yaml.set(path + ".streak", value[1]);
            yaml.set(path + ".best", value[2]);
        }
        try {
            yaml.save(new File(plugin.getDataFolder(), "stats.yml"));
        } catch (IOException e) {
            plugin.getLogger().warning("无法保存战绩文件: " + e.getMessage());
        }
    }

    public int[] get(UUID uuid) {
        return stats.computeIfAbsent(uuid, k -> new int[3]);
    }

    public String name(UUID uuid) {
        return names.get(uuid);
    }

    public void win(UUID uuid, String name) {
        int[] value = get(uuid);
        value[0]++;
        value[1]++;
        if (value[1] > value[2]) value[2] = value[1];
        names.put(uuid, name);
        save();
    }

    public void loss(UUID uuid, String name) {
        int[] value = get(uuid);
        value[1] = 0;
        names.put(uuid, name);
        save();
    }

    /** 按名字查询 UUID（大小写不敏感），找不到返回 null。 */
    public UUID findByName(String name) {
        for (Map.Entry<UUID, String> entry : names.entrySet()) {
            if (entry.getValue().equalsIgnoreCase(name)) return entry.getKey();
        }
        return null;
    }
}
