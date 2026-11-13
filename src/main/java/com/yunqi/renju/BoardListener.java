package com.yunqi.renju;

import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

/** 右键桌面 Interaction 实体：打开执子选择菜单。 */
public class BoardListener implements Listener {

    private final YunqiRenju plugin;

    public BoardListener(YunqiRenju plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction interaction)) return;
        Board board = plugin.getBoardManager().byInteraction(interaction);
        if (board == null) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        GameManager.SeatRef seat = plugin.getGameManager().seatOf(player);
        if (seat != null) {
            if (seat.game().getBoard() != board) {
                plugin.send(player, "messages.game.already-in-game");
            }
            return;
        }
        if (!player.hasPermission("renju.use")) {
            plugin.send(player, "messages.no-permission");
            return;
        }
        Game game = plugin.getGameManager().getOrCreate(board);
        player.openInventory(Menus.joinMenu(plugin, game));
    }
}
