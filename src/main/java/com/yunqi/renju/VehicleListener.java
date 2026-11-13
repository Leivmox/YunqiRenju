package com.yunqi.renju;

import org.bukkit.Bukkit;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;

/**
 * 座位状态保护：
 * 1. Shift 下座拦截（参考赌桌的离开确认）——对局中弹投降确认菜单并拉回座位，等待中直接离开。
 *    新版 Paper 玩家下车不再触发 VehicleExitEvent，必须监听 EntityDismountEvent。
 * 2. 已入座玩家禁止右键乘骑其他玩家（GSit 的 PlayerSit 走
 *    PlayerInteractAtEntityEvent 且在 HIGH/HIGHEST 优先级处理、ignoreCancelled=true，
 *    故在 LOW 优先级取消事件即可让 GSit 跳过；同时禁止他人乘骑已入座的玩家）。
 */
public class VehicleListener implements Listener {

    private final YunqiRenju plugin;

    public VehicleListener(YunqiRenju plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = true)
    public void onDismount(EntityDismountEvent event) {
        if (!(event.getDismounted() instanceof ArmorStand stand)) return;
        if (!(event.getEntity() instanceof Player player)) return;
        Game game = plugin.getGameManager().bySeatStand(stand);
        if (game == null) return;
        // 已确认投降/掉线清理流程，放行正常下座
        if (game.isConfirmedExit(player.getUniqueId())) return;
        if (event.isCancellable() && game.getState() == Game.State.PLAYING) {
            event.setCancelled(true);
            player.openInventory(Menus.confirmMenu(plugin, game));
            // 双保险：若个别客户端版本仍出现下座，下一刻送回座位
            Bukkit.getScheduler().runTask(plugin, () -> game.ensureSeated(player));
        } else {
            game.idleLeave(player);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        blockPlayerRide(event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        blockPlayerRide(event);
    }

    /** 已入座（等待/对局中）的玩家不能乘骑其他玩家，也不能被其他玩家乘骑。 */
    private void blockPlayerRide(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Player)) {
            return;
        }
        if (plugin.getGameManager().seatOf(event.getPlayer()) != null
                || plugin.getGameManager().seatOf((Player) event.getRightClicked()) != null) {
            event.setCancelled(true);
        }
    }
}
