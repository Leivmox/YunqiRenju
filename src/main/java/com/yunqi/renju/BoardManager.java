package com.yunqi.renju;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Interaction;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 棋桌的创建、删除、保存与查询。 */
public class BoardManager {

    private final YunqiRenju plugin;
    private final Map<String, Board> boards = new LinkedHashMap<>();

    public BoardManager(YunqiRenju plugin) {
        this.plugin = plugin;
    }

    public void load() {
        boards.clear();
        File file = new File(plugin.getDataFolder(), "boards.yml");
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("boards");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            String world = root.getString(key + ".world");
            int size = root.getInt(key + ".size");
            if (world == null || (size != 9 && size != 15)) continue;
            float yaw = (float) root.getDouble(key + ".yaw", 0.0);
            Board board = new Board(key, world,
                    root.getInt(key + ".cx"),
                    root.getInt(key + ".cy"),
                    root.getInt(key + ".cz"),
                    size, yaw);
            board.spawnTable(plugin);
            // 棋盘实体为非持久化：必须强制加载所在区块，否则区块卸载后棋盘消失
            board.setForceLoaded(plugin, true);
            boards.put(key, board);
        }
        plugin.getLogger().info("已加载 " + boards.size() + " 张棋桌。");
    }

    public void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Board board : boards.values()) {
            String path = "boards." + board.getName();
            yaml.set(path + ".world", board.getWorldName());
            yaml.set(path + ".cx", board.getCx());
            yaml.set(path + ".cy", board.getCy());
            yaml.set(path + ".cz", board.getCz());
            yaml.set(path + ".size", board.getSize());
            yaml.set(path + ".yaw", (double) board.getYaw());
        }
        try {
            yaml.save(new File(plugin.getDataFolder(), "boards.yml"));
        } catch (IOException e) {
            plugin.getLogger().warning("无法保存棋盘文件: " + e.getMessage());
        }
    }

    public Board get(String name) {
        return boards.get(name);
    }

    public Collection<Board> all() {
        return boards.values();
    }

    public void add(Board board) {
        boards.put(board.getName(), board);
        save();
    }

    /** 删除棋桌记录（实体清理由调用方先行处理）。 */
    public Board remove(String name) {
        Board removed = boards.remove(name);
        if (removed != null) save();
        return removed;
    }

    /** 与现有棋桌是否重叠（同一世界，桌面宽度 + 预留座位空间）。 */
    public boolean overlaps(String worldName, int cx, int cy, int cz, int size) {
        double w = Board.widthOf(plugin, size) / 2 + 0.8;
        for (Board board : boards.values()) {
            if (!board.getWorldName().equals(worldName)) continue;
            if (Math.abs(board.getCy() - cy) > 3) continue;
            double bw = board.tableWidth(plugin) / 2 + 0.8;
            if (Math.abs(board.getCx() - cx) <= w + bw
                    && Math.abs(board.getCz() - cz) <= w + bw) {
                return true;
            }
        }
        return false;
    }

    /** 按交互实体反查棋桌（右键桌面时调用）。 */
    public Board byInteraction(Interaction interaction) {
        if (interaction == null) return null;
        for (Board board : boards.values()) {
            if (board.ownsInteraction(interaction.getUniqueId())) return board;
        }
        return null;
    }

    /** 所有棋桌名称（用于补全）。 */
    public List<String> names() {
        return new ArrayList<>(boards.keySet());
    }

    /** 销毁全部棋盘实体（插件卸载/热重载时调用，防止实体残留）。 */
    public void destroyAll() {
        for (Board board : boards.values()) {
            board.setForceLoaded(plugin, false);
            board.destroy();
        }
    }
}
