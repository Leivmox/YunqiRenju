package com.yunqi.renju;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** 掉线处理：判负并释放座位。 */
public class QuitListener implements Listener {

    private final YunqiRenju plugin;

    public QuitListener(YunqiRenju plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.getGameManager().handleQuit(event.getPlayer());
    }
}
