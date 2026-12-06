package com.yunqi.renju;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

/** 菜单点击：入座选择与投降确认。 */
public class MenuListener implements Listener {

    private final YunqiRenju plugin;

    public MenuListener(YunqiRenju plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menus.Holder holder)) return;
        // 本插件菜单一律禁止取出/放入物品
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        int raw = event.getRawSlot();
        if (raw < 0 || raw >= event.getView().getTopInventory().getSize()) return;
        switch (holder.type) {
            case JOIN -> {
                PieceColor color = holder.colorSlots.get(raw);
                if (color == null) return;
                player.closeInventory();
                holder.game.join(player, color);
            }
            case CONFIRM -> {
                if (!holder.game.canConfirm(player, holder.roundId)) {
                    player.closeInventory();
                    return;
                }
                if (holder.surrenderSlots.contains(raw)) {
                    player.closeInventory();
                    holder.game.surrender(player);
                } else if (holder.staySlots.contains(raw)) {
                    player.closeInventory();
                    if (holder.game.getState() == Game.State.PLAYING) {
                        plugin.send(player, "messages.game.stay");
                        holder.game.ensureSeated(player);
                    }
                }
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menus.Holder)) return;
        int size = event.getView().getTopInventory().getSize();
        for (int slot : event.getRawSlots()) {
            if (slot < size) {
                event.setCancelled(true);
                return;
            }
        }
    }
}
