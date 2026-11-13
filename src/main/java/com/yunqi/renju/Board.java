package com.yunqi.renju;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 一张铺在地上的五子棋棋盘：实体拼装，模仿 Roulette 赌桌的点位机制。
 * n 条横线 + n 条竖线是贴地的 BlockDisplay，交点即棋位（等价赌桌的 SLOT 点位表），
 * 交互由一个贴地的 Interaction 实体承接（右键打开加入菜单）。
 * 所有实体不持久化：插件加载时重建、卸载时销毁，不占用任何真实方块。
 */
public class Board {

    // 默认筹码纹理（取自 Roulette chips.yml，黑 / 白筹码）
    public static final String BLACK_SKULL = "33bbac230ba0bd526f83c5100fcfd5cd08dab35a9844416e6d4127fa54618926";
    public static final String WHITE_SKULL = "f8dab06bb7d08660aea14be770e9044338753502a55e5e2c56f845f8658aee65";

    private final String name;
    private final String worldName;
    // 棋盘中心所在的地面方块（groundY = cy + 1 为地面高度）
    private final int cx, cy, cz;
    private final int size;
    // 棋盘朝向（创建时吸附到 90 度倍数）
    private final float yaw;

    private final List<Entity> parts = new ArrayList<>();
    private UUID interactionId;
    /** 棋盘上方悬浮字（非持久化，随棋盘重建）。 */
    private TextDisplay hologram;
    private final Map<PieceColor, ItemStack> pieceCache = new EnumMap<>(PieceColor.class);

    public Board(String name, String worldName, int cx, int cy, int cz, int size, float yaw) {
        this.name = name;
        this.worldName = worldName;
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        this.size = size;
        this.yaw = yaw;
    }

    public String getName() {
        return name;
    }

    public String getWorldName() {
        return worldName;
    }

    public int getCx() {
        return cx;
    }

    public int getCy() {
        return cy;
    }

    public int getCz() {
        return cz;
    }

    public int getSize() {
        return size;
    }

    public float getYaw() {
        return yaw;
    }

    public World world() {
        return Bukkit.getWorld(worldName);
    }

    /** 是否为本棋盘的交互实体。 */
    public boolean ownsInteraction(UUID entityId) {
        return entityId != null && entityId.equals(interactionId);
    }

    // ==================== 尺寸参数（table 配置段） ====================

    /** 指定路数的交点间距。 */
    public static double spacingOf(YunqiRenju plugin, int size) {
        boolean nine = size == 9;
        double v = plugin.getConfig().getDouble(nine ? "table.spacing-9" : "table.spacing-15", nine ? 0.18 : 0.15);
        return v > 0.02 ? v : (nine ? 0.18 : 0.15);
    }

    /** 指定路数的棋盘宽度 = (n-1)*间距 + 2*边缘留白。 */
    public static double widthOf(YunqiRenju plugin, int size) {
        double margin = plugin.getConfig().getDouble("table.margin", 0.2);
        return (size - 1) * spacingOf(plugin, size) + 2 * (margin >= 0.05 ? margin : 0.2);
    }

    public double spacing(YunqiRenju plugin) {
        return spacingOf(plugin, size);
    }

    public double tableWidth(YunqiRenju plugin) {
        return widthOf(plugin, size);
    }

    /** 地面高度（格线与棋子所在的高度面）。 */
    public double groundY() {
        return cy + 1.0;
    }

    /** 棋盘朝向象限（0-3，每 90 度一档）。 */
    public int quadrant() {
        return Math.round(yaw / 90f) & 3;
    }

    /** 布局坐标 -> 世界坐标偏移（棋盘按 yaw 旋转摆放）。 */
    private double[] rotate(double lx, double lz) {
        return switch (quadrant()) {
            case 1 -> new double[]{-lz, lx};
            case 2 -> new double[]{-lx, -lz};
            case 3 -> new double[]{lz, -lx};
            default -> new double[]{lx, lz};
        };
    }

    // ==================== 交点表 ====================

    /**
     * 第 (row, col) 个棋位交点的世界坐标（地面上方 hover 格）。
     * 黑方座位一侧是布局 -Z，白方是 +Z。
     * table.piece-offset-x/y/z 为棋子的世界坐标整体偏移（不随棋盘朝向旋转）。
     */
    public Location pointLocation(YunqiRenju plugin, int row, int col, double hover) {
        World world = world();
        double lx = (col - (size - 1) / 2.0) * spacing(plugin);
        double lz = (row - (size - 1) / 2.0) * spacing(plugin);
        double[] r = rotate(lx, lz);
        double ox = plugin.getConfig().getDouble("table.piece-offset-x", 0);
        double oy = plugin.getConfig().getDouble("table.piece-offset-y", 0);
        double oz = plugin.getConfig().getDouble("table.piece-offset-z", 0);
        return new Location(world, cx + 0.5 + r[0] + ox, groundY() + hover + oy, cz + 0.5 + r[1] + oz);
    }

    /**
     * 座位位置：黑方坐在布局 -Z 侧、白方 +Z 侧，面朝棋盘中心。
     * 返回位置为座位盔甲架的生成点（y = 地面 + seat.height）。
     */
    public Location seatLocation(YunqiRenju plugin, PieceColor color) {
        World world = world();
        double dist = plugin.getConfig().getDouble("seat.distance", 0.55);
        double off = tableWidth(plugin) / 2 + (dist >= 0.1 ? dist : 0.55);
        double lz = color == PieceColor.BLACK ? -off : off;
        double[] r = rotate(0, lz);
        float yawFace = this.yaw + (color == PieceColor.BLACK ? 0f : 180f);
        double y = groundY() + plugin.getConfig().getDouble("seat.height", 0.55);
        return new Location(world, cx + 0.5 + r[0], y, cz + 0.5 + r[1], yawFace, 0f);
    }

    // ==================== 棋子（筹码头颅） ====================

    /** 执子颜色对应的筹码头颅物品（带缓存，返回副本）。 */
    public ItemStack pieceItem(YunqiRenju plugin, PieceColor color) {
        ItemStack cached = pieceCache.get(color);
        if (cached == null) {
            boolean black = color == PieceColor.BLACK;
            String hash = plugin.getConfig().getString(
                    black ? "table.black-skull" : "table.white-skull",
                    black ? BLACK_SKULL : WHITE_SKULL);
            cached = SkullUtil.skull(hash != null && hash.length() >= 32 ? hash : (black ? BLACK_SKULL : WHITE_SKULL));
            pieceCache.put(color, cached);
        }
        return cached.clone();
    }

    /** 执子光标的头颅：cursor-black/white-skull 留空则与落子棋子同款。 */
    public ItemStack cursorItem(YunqiRenju plugin, PieceColor color) {
        boolean black = color == PieceColor.BLACK;
        String hash = plugin.getConfig().getString(black ? "table.cursor-black-skull" : "table.cursor-white-skull", "");
        if (hash == null || hash.trim().length() < 32) return pieceItem(plugin, color);
        return SkullUtil.skull(hash.trim());
    }

    // ==================== 实体拼装 ====================

    /**
     * 在棋盘中心 spawn 一块 BlockDisplay：
     * 尺寸 (w,h,d)，布局中心偏移 (offX,offZ)，bottomY 为相对地面的底部高度，
     * (offWX,offWY,offWZ) 为额外的世界坐标偏移（不随棋盘朝向旋转）。
     */
    private void addBlock(World world, Location center, Material material,
                          double w, double h, double d, double offX, double offZ, double bottomY,
                          double offWX, double offWY, double offWZ) {
        double[] r = rotate(offX, offZ);
        // 90/270 度象限时布局 X 轴与世界 Z 轴对齐，交换长宽，让格线的伸展方向随棋盘一起旋转
        if (quadrant() % 2 == 1) {
            double swap = w;
            w = d;
            d = swap;
        }
        final double fw = w, fd = d;
        BlockDisplay display = world.spawn(center, BlockDisplay.class, disp -> {
            disp.setBlock(material.createBlockData());
            disp.setTransformation(new Transformation(
                    new Vector3f((float) (r[0] - fw / 2 + offWX), (float) (bottomY + offWY), (float) (r[1] - fd / 2 + offWZ)),
                    new AxisAngle4f(0f, 0f, 0f, 1f),
                    new Vector3f((float) fw, (float) h, (float) fd),
                    new AxisAngle4f(0f, 0f, 0f, 1f)));
            disp.setPersistent(false);
            disp.setInvulnerable(true);
            disp.setShadowRadius(0f);
        });
        parts.add(display);
    }

    /** 强制加载棋盘覆盖的区块：棋盘实体均为非持久化，区块卸载会被永久丢弃（棋盘消失）。 */
    public void setForceLoaded(YunqiRenju plugin, boolean on) {
        World world = world();
        if (world == null) return;
        double half = tableWidth(plugin) / 2 + 1.0;
        double centerX = cx + 0.5, centerZ = cz + 0.5;
        int minX = (int) Math.floor((centerX - half) / 16.0);
        int maxX = (int) Math.floor((centerX + half) / 16.0);
        int minZ = (int) Math.floor((centerZ - half) / 16.0);
        int maxZ = (int) Math.floor((centerZ + half) / 16.0);
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                world.getChunkAt(x, z).setForceLoaded(on);
            }
        }
    }

    /** 生成棋盘全部实体（先清理旧实体再重建）。 */
    public void spawnTable(YunqiRenju plugin) {
        destroy();
        World world = world();
        if (world == null) return;
        Location center = new Location(world, cx + 0.5, groundY(), cz + 0.5);
        double w = tableWidth(plugin);
        double sp = spacing(plugin);
        double lw = plugin.getConfig().getDouble("table.line-width", 0.02);
        if (lw < 0.01 || lw > 0.1) lw = 0.02;
        double lineFloat = plugin.getConfig().getDouble("table.line-float", 0.002);
        if (lineFloat < 0 || lineFloat > 0.02) lineFloat = 0.002;
        Material line = Material.matchMaterial(plugin.getConfig().getString("table.line-material", "BLACK_CONCRETE"));
        if (line == null || !line.isBlock()) line = Material.BLACK_CONCRETE;
        Material grid = Material.matchMaterial(plugin.getConfig().getString("table.grid-material", "GRAY_CONCRETE"));
        if (grid == null || !grid.isBlock()) grid = Material.GRAY_CONCRETE;

        // 贴地格子底板（灰色，厚 0.02，即棋盘的"格子"）
        addBlock(world, center, grid, w, 0.02, w, 0, 0, 0.002, 0, 0, 0);
        // 格线：n 条横线 + n 条竖线，浮在底板上，交点即棋位
        // line-extend 为每端外伸长度，line-offset-x/y/z 为格线的世界坐标整体偏移
        double lineExtend = plugin.getConfig().getDouble("table.line-extend", 0.04);
        if (lineExtend < 0 || lineExtend > 0.5) lineExtend = 0.04;
        double lox = plugin.getConfig().getDouble("table.line-offset-x", 0);
        double loy = plugin.getConfig().getDouble("table.line-offset-y", 0);
        double loz = plugin.getConfig().getDouble("table.line-offset-z", 0);
        double lineBottom = 0.022 + lineFloat;
        double len = (size - 1) * sp + 2 * lineExtend;
        for (int i = 0; i < size; i++) {
            double l = (i - (size - 1) / 2.0) * sp;
            addBlock(world, center, line, len, lw, lw, 0, l, lineBottom, lox, loy, loz);
            addBlock(world, center, line, lw, lw, len, l, 0, lineBottom, lox, loy, loz);
        }
        // 交互实体：覆盖整块棋盘，右键它打开加入菜单
        Interaction interaction = world.spawn(center, Interaction.class, e -> {
            e.setInteractionWidth((float) w);
            e.setInteractionHeight(0.5f);
            e.setResponsive(true);
            e.setPersistent(false);
        });
        parts.add(interaction);
        interactionId = interaction.getUniqueId();
        // 棋盘上方悬浮字（hologram.height 可自定义高度），初始显示"无人在玩"
        double holoHeight = plugin.getConfig().getDouble("hologram.height", 2.0);
        if (holoHeight < 0.5) holoHeight = 2.0;
        Location holoLoc = new Location(world, cx + 0.5, groundY() + holoHeight, cz + 0.5);
        hologram = world.spawn(holoLoc, TextDisplay.class, e -> {
            e.setBillboard(Display.Billboard.CENTER);
            e.setPersistent(false);
            e.setShadowed(false);
            e.setSeeThrough(false);
            e.setText(Text.color(plugin.raw("hologram.no-players")));
        });
        parts.add(hologram);
    }

    /** 更新悬浮字内容（raw 为未染色文本，实体已销毁时忽略）。 */
    public void updateHologram(String raw) {
        if (hologram == null || !hologram.isValid()) return;
        hologram.setText(Text.color(raw));
    }

    /** 销毁棋盘全部实体。 */
    public void destroy() {
        for (Entity part : parts) {
            if (part.isValid()) part.remove();
        }
        parts.clear();
        interactionId = null;
        hologram = null;
    }
}
