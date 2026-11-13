package com.yunqi.renju;

import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class YunqiRenju extends JavaPlugin {

    private BoardManager boardManager;
    private GameManager gameManager;
    private StatsManager statsManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        statsManager = new StatsManager(this);
        statsManager.load();
        boardManager = new BoardManager(this);
        boardManager.load();
        gameManager = new GameManager(this);
        gameManager.loadGames();
        gameManager.startTickTask();
        gameManager.startSaveTask();

        RenjuCommand command = new RenjuCommand(this);
        PluginCommand renju = getCommand("renju");
        if (renju != null) {
            renju.setExecutor(command);
            renju.setTabCompleter(command);
        }

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new BoardListener(this), this);
        pm.registerEvents(new VehicleListener(this), this);
        pm.registerEvents(new MenuListener(this), this);
        pm.registerEvents(new QuitListener(this), this);

        getLogger().info("云栖连珠已启用！");
    }

    @Override
    public void onDisable() {
        // 先清对局（座位/棋子/任务），再销毁棋盘实体（防热重载后残留双份），最后落盘
        if (gameManager != null) gameManager.shutdown();
        if (boardManager != null) {
            boardManager.destroyAll();
            boardManager.save();
        }
        if (statsManager != null) statsManager.save();
    }

    public BoardManager getBoardManager() {
        return boardManager;
    }

    public GameManager getGameManager() {
        return gameManager;
    }

    public StatsManager getStatsManager() {
        return statsManager;
    }

    /** 读取配置原文。 */
    public String raw(String path) {
        return getConfig().getString(path, path);
    }

    /** 发送带前缀的消息，kv 为成对出现的 %key% 占位符替换值。 */
    public void send(CommandSender to, String path, String... kv) {
        String prefix = getConfig().getString("prefix", "");
        to.sendMessage(Text.color(prefix + Text.format(raw(path), kv)));
    }

    /** 发送不带前缀的消息。 */
    public void sendRaw(CommandSender to, String path, String... kv) {
        to.sendMessage(Text.color(Text.format(raw(path), kv)));
    }

    /** 发送消息列表（如帮助）。 */
    public void sendList(CommandSender to, String path) {
        List<String> lines = getConfig().getStringList(path);
        for (String line : lines) {
            to.sendMessage(Text.color(line));
        }
    }
}
