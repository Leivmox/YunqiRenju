package com.yunqi.renju;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 全部对局的总管理：查找、每刻调度、棋局持久化与生命周期。 */
public class GameManager {

    private final YunqiRenju plugin;
    private final Map<String, Game> games = new LinkedHashMap<>();
    private BukkitTask tickTask;
    private BukkitTask saveTask;

    public GameManager(YunqiRenju plugin) {
        this.plugin = plugin;
    }

    public Game getOrCreate(Board board) {
        return games.computeIfAbsent(board.getName(), name -> new Game(plugin, board));
    }

    public Game byBoard(Board board) {
        return games.get(board.getName());
    }

    public record SeatRef(Game game, PieceColor color) {
    }

    /** 玩家所在的对局与执子颜色，未入座返回 null。 */
    public SeatRef seatOf(Player player) {
        for (Game game : games.values()) {
            PieceColor color = game.colorOf(player);
            if (color != null) return new SeatRef(game, color);
        }
        return null;
    }

    /** 根据座位盔甲架反查对局（用于下座事件）。 */
    public Game bySeatStand(ArmorStand stand) {
        for (Game game : games.values()) {
            if (game.ownsSeat(stand)) return game;
        }
        return null;
    }

    public void handleQuit(Player player) {
        SeatRef ref = seatOf(player);
        if (ref != null) ref.game().handleQuit(player);
    }

    public void removeBoard(String boardName, boolean notify) {
        Game game = games.remove(boardName);
        if (game != null) game.voidGame(notify);
    }

    public boolean reloadSettings() {
        for (Game game : games.values()) {
            if (game.hasPlayers()) return false;
        }
        Map<String, List<int[]>> snapshots = new LinkedHashMap<>();
        for (Map.Entry<String, Game> entry : games.entrySet()) {
            snapshots.put(entry.getKey(), entry.getValue().pieceSnapshot());
            entry.getValue().voidGame(false);
        }
        games.clear();
        plugin.getBoardManager().destroyAll();
        plugin.reloadConfig();
        for (Board board : plugin.getBoardManager().all()) {
            board.setForceLoaded(plugin, true);
            board.spawnTable(plugin);
            List<int[]> snapshot = snapshots.get(board.getName());
            if (snapshot != null && !snapshot.isEmpty()) getOrCreate(board).restorePieces(snapshot);
        }
        startSaveTask();
        return true;
    }

    public void startTickTask() {
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Game game : new ArrayList<>(games.values())) {
                game.tick();
            }
        }, 1L, 1L);
    }

    /** 启动棋局定期落盘（game.save-interval-seconds，默认 10 秒）。 */
    public void startSaveTask() {
        if (saveTask != null) saveTask.cancel();
        long interval = plugin.getConfig().getLong("game.save-interval-seconds", 10) * 20L;
        if (interval < 100L) interval = 200L;
        saveTask = Bukkit.getScheduler().runTaskTimer(plugin, this::saveGames, interval, interval);
    }

    /** 把全部盘面写入 games.yml（对局中与残局一并保存，空盘棋盘跳过）。 */
    public void saveGames() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<String, Game> entry : games.entrySet()) {
            List<int[]> snapshot = entry.getValue().pieceSnapshot();
            if (snapshot.isEmpty()) continue;
            List<String> list = new ArrayList<>(snapshot.size());
            for (int[] p : snapshot) {
                list.add(p[0] + "," + p[1] + "," + p[2]);
            }
            yaml.set("games." + entry.getKey() + ".pieces", list);
        }
        try {
            yaml.save(new File(plugin.getDataFolder(), "games.yml"));
        } catch (IOException e) {
            plugin.getLogger().warning("无法保存棋局文件: " + e.getMessage());
        }
    }

    /**
     * 重启后从 games.yml 恢复残局：只重建棋子显示，对局状态一律为等待中，
     * 玩家再次开新局时照常清盘。
     */
    public void loadGames() {
        File file = new File(plugin.getDataFolder(), "games.yml");
        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("games");
        if (root == null) return;
        int restored = 0;
        for (String name : root.getKeys(false)) {
            Board board = plugin.getBoardManager().get(name);
            if (board == null) continue;
            List<String> list = root.getStringList(name + ".pieces");
            if (list.isEmpty()) continue;
            List<int[]> snapshot = new ArrayList<>(list.size());
            for (String line : list) {
                String[] parts = line.split(",");
                if (parts.length != 3) continue;
                try {
                    snapshot.add(new int[]{
                            Integer.parseInt(parts[0].trim()),
                            Integer.parseInt(parts[1].trim()),
                            Integer.parseInt(parts[2].trim())});
                } catch (NumberFormatException ignored) {
                }
            }
            if (snapshot.isEmpty()) continue;
            getOrCreate(board).restorePieces(snapshot);
            restored += snapshot.size();
        }
        if (restored > 0) {
            plugin.getLogger().info("已恢复 " + restored + " 颗残局棋子（对局不恢复，需重新开局）。");
        }
    }

    public void shutdown() {
        if (tickTask != null) tickTask.cancel();
        if (saveTask != null) saveTask.cancel();
        // 停机时落盘一次，再清场
        saveGames();
        for (Game game : games.values()) {
            game.voidGame(false);
        }
        games.clear();
    }
}
