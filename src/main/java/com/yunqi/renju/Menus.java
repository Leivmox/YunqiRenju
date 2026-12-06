package com.yunqi.renju;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 菜单构建：入座选择与投降确认（InventoryHolder 标识菜单归属）。 */
public final class Menus {

    public enum Type { JOIN, CONFIRM }

    /** 菜单持有者：点击事件据此识别本插件菜单。 */
    public static class Holder implements InventoryHolder {
        public final Type type;
        public final Game game;
        public final long roundId;
        public final Map<Integer, PieceColor> colorSlots = new HashMap<>();
        public final Set<Integer> surrenderSlots = new HashSet<>();
        public final Set<Integer> staySlots = new HashSet<>();
        private Inventory inventory;

        Holder(Type type, Game game) {
            this.type = type;
            this.game = game;
            this.roundId = game.getRoundId();
        }

        void inventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private Menus() {
    }

    private static ItemStack item(YunqiRenju plugin, Material material, String namePath, String lorePath, String... kv) {
        return item(plugin, new ItemStack(material == null ? Material.STONE : material), namePath, lorePath, kv);
    }

    /** 基于给定物品（如筹码头颅）构建菜单图标。 */
    private static ItemStack item(YunqiRenju plugin, ItemStack base, String namePath, String lorePath, String... kv) {
        ItemStack item = base.clone();
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(Text.color(Text.format(plugin.raw(namePath), kv)));
            List<String> lore = new ArrayList<>(plugin.getConfig().getStringList(lorePath));
            if (!lore.isEmpty()) {
                lore.replaceAll(line -> Text.color(Text.format(line, kv)));
                meta.setLore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private static int rows(YunqiRenju plugin, String path, int def) {
        return Math.max(1, Math.min(6, plugin.getConfig().getInt(path, def)));
    }

    private static Material material(YunqiRenju plugin, String path, String def) {
        Material m = Material.matchMaterial(plugin.getConfig().getString(path, def));
        return m == null ? Material.matchMaterial(def) : m;
    }

    /** 入座菜单：选择执黑 / 执白（占用侧显示占用提示）。 */
    public static Inventory joinMenu(YunqiRenju plugin, Game game) {
        int size = rows(plugin, "join-menu.rows", 3) * 9;
        Holder holder = new Holder(Type.JOIN, game);
        Inventory inv = Bukkit.createInventory(holder, size, Text.color(plugin.raw("join-menu.title")));
        holder.inventory(inv);
        ItemStack background = item(plugin,
                material(plugin, "join-menu.items.background.material", "GRAY_STAINED_GLASS_PANE"),
                "join-menu.items.background.display-name", "join-menu.items.background.lore");
        for (int i = 0; i < size; i++) inv.setItem(i, background);
        for (PieceColor color : PieceColor.values()) {
            String key = color == PieceColor.BLACK ? "black" : "white";
            int slot = Math.max(0, Math.min(size - 1, plugin.getConfig().getInt(
                    "join-menu.items." + key + ".slot", color == PieceColor.BLACK ? 11 : 15)));
            holder.colorSlots.put(slot, color);
            String seatName = game.getSeatName(color);
            if (seatName != null) {
                inv.setItem(slot, item(plugin, new ItemStack(game.getBoard().pieceMaterial(plugin, color)),
                        "join-menu.items.occupied.display-name", "join-menu.items.occupied.lore",
                        "%color%", color.display(plugin), "%player%", seatName));
            } else {
                inv.setItem(slot, item(plugin, new ItemStack(game.getBoard().pieceMaterial(plugin, color)),
                        "join-menu.items." + key + ".display-name", "join-menu.items." + key + ".lore"));
            }
        }
        return inv;
    }

    /** 投降确认菜单：投降离开 / 继续对局。 */
    public static Inventory confirmMenu(YunqiRenju plugin, Game game) {
        int size = rows(plugin, "confirm-menu.rows", 1) * 9;
        Holder holder = new Holder(Type.CONFIRM, game);
        Inventory inv = Bukkit.createInventory(holder, size, Text.color(plugin.raw("confirm-menu.title")));
        holder.inventory(inv);
        ItemStack background = item(plugin,
                material(plugin, "confirm-menu.items.background.material", "GRAY_STAINED_GLASS_PANE"),
                "confirm-menu.items.background.display-name", "confirm-menu.items.background.lore");
        for (int i = 0; i < size; i++) inv.setItem(i, background);
        ItemStack surrender = item(plugin,
                material(plugin, "confirm-menu.items.surrender.material", "RED_STAINED_GLASS_PANE"),
                "confirm-menu.items.surrender.display-name", "confirm-menu.items.surrender.lore");
        for (int slot : plugin.getConfig().getIntegerList("confirm-menu.items.surrender.slots")) {
            int s = Math.max(0, Math.min(size - 1, slot));
            holder.surrenderSlots.add(s);
            inv.setItem(s, surrender);
        }
        ItemStack stay = item(plugin,
                material(plugin, "confirm-menu.items.stay.material", "LIME_STAINED_GLASS_PANE"),
                "confirm-menu.items.stay.display-name", "confirm-menu.items.stay.lore");
        for (int slot : plugin.getConfig().getIntegerList("confirm-menu.items.stay.slots")) {
            int s = Math.max(0, Math.min(size - 1, slot));
            holder.staySlots.add(s);
            inv.setItem(s, stay);
        }
        return inv;
    }
}
