package com.yunqi.renju;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 一块棋盘上的对局：座位、光标、输入处理与胜负结算。
 * 输入机制参考 Roulette：玩家坐在 marker 盔甲架上时，
 * WASD / 空格 / Shift 的按键状态可通过 Player#getCurrentInput 读取。
 */
public class Game {

    public enum State { WAITING, PLAYING }

    public enum Result { WIN, TIMEOUT, SURRENDER, QUIT, DRAW }

    private final YunqiRenju plugin;
    private final Board board;

    private State state = State.WAITING;
    private boolean disposed;
    private long roundId;

    public boolean hasPlayers() {
        return !players.isEmpty();
    }

    public long getRoundId() {
        return roundId;
    }

    public boolean canConfirm(Player player, long menuRoundId) {
        return !disposed && state == State.PLAYING && roundId == menuRoundId && isSeated(player);
    }

    private final Map<PieceColor, UUID> players = new EnumMap<>(PieceColor.class);
    private final Map<PieceColor, String> playerNames = new EnumMap<>(PieceColor.class);
    private final Map<PieceColor, ArmorStand> seats = new EnumMap<>(PieceColor.class);
    private final Set<UUID> confirmedExit = new HashSet<>();

    private int[][] grid;
    private int placedCount;
    private PieceColor current;

    private final Map<PieceColor, int[]> cursorPos = new EnumMap<>(PieceColor.class);
    private BlockDisplay cursor;
    // 已落下的棋子（混凝土方块形态的 BlockDisplay）
    private final List<BlockDisplay> pieces = new ArrayList<>();

    private long lastMoveAt;
    private long lastPlaceAt;
    private long lastWarnAt;
    private long deadline;
    private long lastBarAt;
    // 双方均在座时的重赛开始时刻（小于等于 0 表示无重赛）
    private long rematchAt;
    // 各座位"允许判定离座"的时间（刚入座/拉回时不判，等 addPassenger 完成）
    private final Map<PieceColor, Long> seatGrace = new EnumMap<>(PieceColor.class);
    // 上次兜底弹投降菜单的时刻（防重复弹窗）
    private long lastForceMenuAt;

    Game(YunqiRenju plugin, Board board) {
        this.plugin = plugin;
        this.board = board;
        for (PieceColor color : PieceColor.values()) {
            cursorPos.put(color, new int[]{board.getSize() / 2, board.getSize() / 2});
        }
    }

    public Board getBoard() {
        return board;
    }

    public State getState() {
        return state;
    }

    public boolean ownsSeat(ArmorStand stand) {
        return seats.containsValue(stand);
    }

    public boolean isSeated(Player player) {
        return players.containsValue(player.getUniqueId());
    }

    public PieceColor colorOf(Player player) {
        for (Map.Entry<PieceColor, UUID> entry : players.entrySet()) {
            if (entry.getValue().equals(player.getUniqueId())) return entry.getKey();
        }
        return null;
    }

    /** 某一侧座位上的玩家名（菜单显示用）。 */
    public String getSeatName(PieceColor color) {
        return playerNames.get(color);
    }

    public boolean isConfirmedExit(UUID uuid) {
        return confirmedExit.contains(uuid);
    }

    /** 加入某一方并自动入座；双方就位后自动开局。 */
    public void join(Player player, PieceColor color) {
        if (disposed || plugin.getBoardManager().get(board.getName()) != board
                || plugin.getGameManager().byBoard(board) != this) {
            plugin.send(player, "messages.board.removed-while-playing");
            return;
        }
        UUID existing = players.get(color);
        if (existing != null) {
            if (existing.equals(player.getUniqueId())) return;
            plugin.send(player, "messages.game.seat-taken",
                    "%player%", playerNames.getOrDefault(color, existing.toString()));
            return;
        }
        players.put(color, player.getUniqueId());
        playerNames.put(color, player.getName());
        spawnSeat(color);
        seatPlayer(player, color);
        playSound(player, plugin.raw("sounds.join"));
        plugin.send(player, "messages.game.joined", "%color%", color.display(plugin));
        if (players.size() == 2) startGame();
        else updateHologram();
    }

    /** 按对局状态刷新棋盘上方悬浮字：无人 / 单人等待 / 双人对阵（对局中附当前执子方）。 */
    private void updateHologram() {
        String raw;
        if (state == State.PLAYING || players.size() >= 2) {
            raw = Text.format(plugin.raw("hologram.playing"),
                    "%black%", playerNames.getOrDefault(PieceColor.BLACK, "?"),
                    "%white%", playerNames.getOrDefault(PieceColor.WHITE, "?"));
            if (state == State.PLAYING) {
                // 第二行：正在等待谁落子（随执子方切换）
                String turnKey = current == PieceColor.BLACK ? "hologram.turn-black" : "hologram.turn-white";
                raw = raw + "\n" + Text.format(plugin.raw(turnKey),
                        "%player%", playerNames.getOrDefault(current, "?"));
            }
        } else if (players.size() == 1) {
            String solo = "?";
            for (PieceColor color : PieceColor.values()) {
                String seated = playerNames.get(color);
                if (seated != null) {
                    solo = seated;
                    break;
                }
            }
            raw = Text.format(plugin.raw("hologram.waiting"), "%player%", solo);
        } else {
            raw = plugin.raw("hologram.no-players");
        }
        board.updateHologram(raw);
    }

    private void spawnSeat(PieceColor color) {
        ArmorStand old = seats.get(color);
        if (old != null) old.remove();
        Location loc = board.seatLocation(plugin, color);
        World world = loc.getWorld();
        if (world == null) return;
        ArmorStand stand = world.spawn(loc, ArmorStand.class, s -> {
            s.setMarker(true);
            s.setInvisible(true);
            s.setGravity(false);
            s.setInvulnerable(true);
            s.setPersistent(false);
            s.setSilent(true);
        });
        seats.put(color, stand);
    }

    private void seatPlayer(Player player, PieceColor color) {
        ArmorStand stand = seats.get(color);
        if (stand == null) return;
        Location target = board.seatLocation(plugin, color);
        target.setPitch((float) plugin.getConfig().getDouble("seat.pitch", 22));
        player.teleport(target);
        // 入座宽限：等 addPassenger 完成，期间不判定离座
        seatGrace.put(color, System.currentTimeMillis() + 3000L);
        Bukkit.getScheduler().runTask(plugin, () -> trySeat(player, stand, 6));
    }

    /** 尝试把玩家放到座位盔甲架上，失败（下座冷却/区块未加载）则稍后重试。 */
    private void trySeat(Player player, ArmorStand stand, int retries) {
        if (!player.isOnline() || !stand.isValid() || colorOf(player) == null) return;
        if (stand.getPassengers().contains(player)) return;
        stand.addPassenger(player);
        if (!stand.getPassengers().contains(player) && retries > 0) {
            Bukkit.getScheduler().runTask(plugin, () -> trySeat(player, stand, retries - 1));
        }
    }

    /** 被外部传送等意外离开座位时，把玩家送回座位。 */
    public void ensureSeated(Player player) {
        PieceColor color = colorOf(player);
        if (color == null) return;
        ArmorStand stand = seats.get(color);
        if (stand == null || !stand.isValid()) return;
        if (!stand.getPassengers().contains(player)) {
            seatGrace.put(color, System.currentTimeMillis() + 3000L);
            seatPlayer(player, color);
            plugin.send(player, "messages.game.seat-teleport-back");
        }
    }

    private void startGame() {
        roundId++;
        clearPieces();
        int size = board.getSize();
        grid = new int[size][size];
        placedCount = 0;
        for (PieceColor color : PieceColor.values()) {
            cursorPos.put(color, new int[]{size / 2, size / 2});
        }
        state = State.PLAYING;
        sendBoth("messages.game.game-start",
                "%black%", playerNames.getOrDefault(PieceColor.BLACK, "?"),
                "%white%", playerNames.getOrDefault(PieceColor.WHITE, "?"));
        sendBoth("messages.game.controls");
        PieceColor first = plugin.raw("game.first-color").equalsIgnoreCase("WHITE")
                ? PieceColor.WHITE : PieceColor.BLACK;
        beginTurn(first);
    }

    private void beginTurn(PieceColor color) {
        current = color;
        long seconds = plugin.getConfig().getLong("game.turn-seconds", 60);
        deadline = seconds > 0 ? System.currentTimeMillis() + seconds * 1000L : -1L;
        lastBarAt = 0L;
        Player player = playerOf(color);
        if (player != null) {
            playSound(player, plugin.raw("sounds.join"));
        }
        // 回合提示改在血条上方的 action bar 显示（每秒随倒计时刷新），不再刷聊天栏
        if (deadline <= 0) sendTurnBars("∞");
        spawnCursor();
        updateHologram();
    }

    /** 给双方发当前回合的 action bar：执子方 / 对方各自视角文案，含剩余秒数。 */
    private void sendTurnBars(String seconds) {
        Player player = playerOf(current);
        if (player != null) {
            String bar = Text.format(plugin.raw("messages.game.your-turn-bar"),
                    "%color%", current.display(plugin), "%seconds%", seconds);
            player.sendActionBar(Text.color(bar));
        }
        Player other = playerOf(current.other());
        if (other != null) {
            String bar = Text.format(plugin.raw("messages.game.opponent-turn-bar"),
                    "%player%", playerNames.getOrDefault(current, "?"),
                    "%color%", current.display(plugin), "%seconds%", seconds);
            other.sendActionBar(Text.color(bar));
        }
    }

    private void spawnCursor() {
        removeCursor();
        if (state != State.PLAYING) return;
        int[] pos = cursorPos.get(current);
        Location loc = board.pointLocation(plugin, pos[0], pos[1], cursorHover());
        cursor = spawnBlock(loc, board.pieceMaterial(plugin, current), pieceSize(), pieceHeightRatio());
        if (cursor != null && plugin.getConfig().getBoolean("table.cursor-glow", true)) {
            cursor.setGlowing(true);
        }
    }

    /** 在交点上放一颗方块棋子。 */
    private void spawnPiece(int row, int col, PieceColor color) {
        Location loc = board.pointLocation(plugin, row, col, pieceHover());
        BlockDisplay piece = spawnBlock(loc, board.pieceMaterial(plugin, color), pieceSize(), pieceHeightRatio());
        if (piece != null) pieces.add(piece);
    }

    /** 已落棋子的贴地高度（格，相对地面；默认即为调好的视觉高度）。 */
    private double pieceHover() {
        return plugin.getConfig().getDouble("table.piece-hover", 0.02);
    }

    /** 光标悬浮高度（格，只比已落棋子高一点点以示区分）。 */
    private double cursorHover() {
        return plugin.getConfig().getDouble("table.cursor-hover", 0.025);
    }

    /** 棋子方块边长（格）。旧版头颅的 item 模型实际几何是 8x8x8（半格），
     * piece-scale 0.16 的视觉大小 = 0.08 格，故方块默认 0.08 保持观感一致。
     */
    private double pieceSize() {
        double v = plugin.getConfig().getDouble("table.piece-size", 0.08);
        return v >= 0.02 && v <= 1.0 ? v : 0.08;
    }

    /** 棋子高度占整块方块的比例（1.0 = 完整方块，0.4 ≈ 台阶观感）。 */
    private double pieceHeightRatio() {
        double v = plugin.getConfig().getDouble("table.piece-height-ratio", 0.4);
        return v >= 0.1 && v <= 1.0 ? v : 0.4;
    }

    /** 生成一枚方块棋子（底面贴 loc，XZ 居中于交点，高度按 heightRatio 压扁成矮块）。 */
    private BlockDisplay spawnBlock(Location loc, Material material, double size, double heightRatio) {
        World world = loc.getWorld();
        if (world == null) return null;
        return world.spawn(loc, BlockDisplay.class, display -> {
            display.setBlock(material.createBlockData());
            display.setTransformation(new Transformation(
                    new Vector3f((float) (-size / 2), 0f, (float) (-size / 2)),
                    new AxisAngle4f(0f, 0f, 0f, 1f),
                    new Vector3f((float) size, (float) (size * heightRatio), (float) size),
                    new AxisAngle4f(0f, 0f, 0f, 1f)));
            display.setPersistent(false);
            display.setShadowRadius(0f);
            display.setInvulnerable(true);
        });
    }

    /** 清空桌面上全部已落棋子。 */
    private void clearPieces() {
        for (BlockDisplay piece : pieces) {
            if (piece.isValid()) piece.remove();
        }
        pieces.clear();
    }

    /** 当前盘面快照（逻辑数组中的全部棋子，[行, 列, 1黑/2白]），供持久化保存。 */
    public List<int[]> pieceSnapshot() {
        List<int[]> list = new ArrayList<>();
        if (grid == null) return list;
        for (int r = 0; r < grid.length; r++) {
            for (int c = 0; c < grid[r].length; c++) {
                if (grid[r][c] != 0) list.add(new int[]{r, c, grid[r][c]});
            }
        }
        return list;
    }

    /**
     * 从持久化恢复残局：仅重建棋子显示与逻辑数组，不恢复对局状态（仍为等待中），
     * 玩家再次开始对局时照常清盘。
     */
    public void restorePieces(List<int[]> snapshot) {
        int size = board.getSize();
        if (grid == null || grid.length != size) grid = new int[size][size];
        for (int[] p : snapshot) {
            int r = p[0], c = p[1];
            if (r < 0 || r >= size || c < 0 || c >= size) continue;
            PieceColor color = p[2] == 1 ? PieceColor.BLACK : PieceColor.WHITE;
            if (grid[r][c] == 0) grid[r][c] = p[2] == 1 ? 1 : 2;
            spawnPiece(r, c, color);
        }
    }

    private void removeCursor() {
        if (cursor != null) {
            cursor.remove();
            cursor = null;
        }
    }

    private Player playerOf(PieceColor color) {
        UUID uuid = players.get(color);
        return uuid == null ? null : Bukkit.getPlayer(uuid);
    }

    /** 每刻调用：离座兜底、重赛倒计时、落子倒计时与当前玩家的键盘输入。 */
    public void tick() {
        checkSeats();
        if (state == State.WAITING) {
            if (rematchAt > 0) tickRematch();
            return;
        }
        long now = System.currentTimeMillis();
        if (deadline > 0) {
            long remain = deadline - now;
            if (remain <= 0) {
                endGame(current.other(), Result.TIMEOUT);
                return;
            }
            if (now - lastBarAt >= 1000) {
                lastBarAt = now;
                sendTurnBars(String.valueOf((remain + 999) / 1000));
            }
        }
        Player player = playerOf(current);
        if (player == null || !player.isOnline()) return;
        // 打开任何界面时不处理按键，避免误操作
        if (player.getOpenInventory().getType() != InventoryType.CRAFTING) return;
        handleInput(player, player.getCurrentInput(), now);
    }

    /**
     * 离座兜底：无论因为什么原因（下车事件失效、被传送、被挤出）
     * 玩家已不在自己的座位盔甲架上，就按 Shift 离座的规则处理：
     * 等待中直接离局，对局中拉回座位并弹投降确认。
     */
    private void checkSeats() {
        long now = System.currentTimeMillis();
        for (PieceColor color : PieceColor.values()) {
            UUID id = players.get(color);
            ArmorStand stand = seats.get(color);
            if (id == null || stand == null || !stand.isValid()) continue;
            Long grace = seatGrace.get(color);
            if (grace != null && now < grace) continue;
            Player player = Bukkit.getPlayer(id);
            if (player == null || !player.isOnline()) continue; // 掉线走退出监听
            if (stand.getPassengers().contains(player)) continue;
            if (state == State.PLAYING) {
                if (now - lastForceMenuAt >= 3000L) {
                    lastForceMenuAt = now;
                    player.openInventory(Menus.confirmMenu(plugin, this));
                }
                seatGrace.put(color, now + 3000L);
                seatPlayer(player, color);
            } else {
                idleLeave(player);
            }
        }
    }

    /** 双方在座时的重赛倒计时；任何一方离开座位即取消。 */
    private void tickRematch() {
        if (players.size() < 2) {
            rematchAt = -1L;
            if (plugin.getConfig().getBoolean("game.auto-stand-on-end", true)) {
                // 重赛取消（有人提前离座）：开了自动下座时把另一位也请下座，避免单人占座挂着
                clearSeat(PieceColor.BLACK);
                clearSeat(PieceColor.WHITE);
            }
            return;
        }
        long now = System.currentTimeMillis();
        if (now >= rematchAt) {
            rematchAt = -1L;
            startGame();
            return;
        }
        if (now - lastBarAt >= 1000) {
            lastBarAt = now;
            sendBothActionBar("messages.game.rematch",
                    "%seconds%", String.valueOf((rematchAt - now + 999) / 1000));
        }
    }

    private void handleInput(Player player, org.bukkit.Input input, long now) {
        long interval = Math.max(50, plugin.getConfig().getLong("game.move-interval-ms", 200));
        // 把玩家朝向映射到棋盘行/列：先从世界方向逆旋转回桌子布局方向（桌子按 90 度倍数摆放）
        Vector dir = player.getLocation().getDirection();
        double dx = dir.getX(), dz = dir.getZ();
        double lx = dx, lz = dz;
        switch (board.quadrant()) {
            case 1 -> { lx = dz; lz = -dx; }
            case 2 -> { lx = -dx; lz = -dz; }
            case 3 -> { lx = -dz; lz = dx; }
        }
        int fx = Math.abs(lx) >= Math.abs(lz) ? (lx >= 0 ? 1 : -1) : 0;
        int fz = fx == 0 ? (lz >= 0 ? 1 : -1) : 0;
        if (fx == 0 && fz == 0) fz = 1;
        int dr = 0, dc = 0;
        if (input.isForward()) { dr += fz; dc += fx; }
        if (input.isBackward()) { dr -= fz; dc -= fx; }
        // 左 = 面朝方向左转 90 度后的朝向：位移 (x,z)=(fz,-fx)，即 dc+=fz、dr-=fx
        if (input.isLeft()) { dr -= fx; dc += fz; }
        if (input.isRight()) { dr += fx; dc -= fz; }
        if (dr != 0 || dc != 0) {
            if (now - lastMoveAt >= interval) {
                lastMoveAt = now;
                int[] pos = cursorPos.get(current);
                int size = board.getSize();
                int nr = Math.max(0, Math.min(size - 1, pos[0] + dr));
                int nc = Math.max(0, Math.min(size - 1, pos[1] + dc));
                if (nr != pos[0] || nc != pos[1]) {
                    pos[0] = nr;
                    pos[1] = nc;
                    if (cursor != null && cursor.isValid()) {
                        cursor.teleport(board.pointLocation(plugin, nr, nc, cursorHover()));
                    }
                }
            }
        }
        if (input.isJump() && now - lastPlaceAt >= Math.max(300, interval)) {
            lastPlaceAt = now;
            tryPlace();
        }
    }

    private void tryPlace() {
        if (state != State.PLAYING) return;
        int[] pos = cursorPos.get(current);
        if (grid[pos[0]][pos[1]] != 0) {
            long now = System.currentTimeMillis();
            if (now - lastWarnAt >= 1000) {
                lastWarnAt = now;
                Player player = playerOf(current);
                if (player != null) plugin.send(player, "messages.game.cell-occupied");
            }
            return;
        }
        grid[pos[0]][pos[1]] = current == PieceColor.BLACK ? 1 : 2;
        placedCount++;
        spawnPiece(pos[0], pos[1], current);
        // 落子声以落子点为中心向附近所有人播放（不再只给下棋双方）
        Location spot = board.pointLocation(plugin, pos[0], pos[1], 0);
        World world = spot.getWorld();
        if (world != null) {
            world.playSound(spot, plugin.raw("sounds.place"), 1f, 1f);
        }
        // 落子者挥动主手臂（附近玩家也能看到挥手动作）
        Player mover = playerOf(current);
        if (mover != null) mover.swingMainHand();
        if (checkWin(pos[0], pos[1])) {
            endGame(current, Result.WIN);
            return;
        }
        if (placedCount >= board.getSize() * board.getSize()) {
            endGame(null, Result.DRAW);
            return;
        }
        beginTurn(current.other());
    }

    private boolean checkWin(int row, int col) {
        int color = grid[row][col];
        int need = Math.max(3, plugin.getConfig().getInt("game.win-length", 5));
        int[][] dirs = {{0, 1}, {1, 0}, {1, 1}, {1, -1}};
        for (int[] d : dirs) {
            int count = 1 + countDir(row, col, d[0], d[1], color) + countDir(row, col, -d[0], -d[1], color);
            if (count >= need) return true;
        }
        return false;
    }

    private int countDir(int row, int col, int dr, int dc, int color) {
        int size = board.getSize();
        int r = row + dr, c = col + dc, count = 0;
        while (r >= 0 && r < size && c >= 0 && c < size && grid[r][c] == color) {
            count++;
            r += dr;
            c += dc;
        }
        return count;
    }

    /** 结束对局并结算战绩；winner 为 null 表示平局。 */
    private void endGame(PieceColor winner, Result result) {
        removeCursor();
        state = State.WAITING;
        closeMenus();
        long rematchDelay = plugin.getConfig().getLong("game.rematch-seconds", 5) * 1000L;
        boolean rematch = rematchDelay > 0 && players.size() == 2;
        rematchAt = rematch ? System.currentTimeMillis() + rematchDelay : -1L;
        settleGame(winner, result);
        if (!rematch && plugin.getConfig().getBoolean("game.auto-stand-on-end", true)) {
            // 不重赛且开了自动下座（rematch-seconds 为 0 等）：结束即请双方下座，空出座位
            clearSeat(PieceColor.BLACK);
            clearSeat(PieceColor.WHITE);
        }
    }

    private void settleGame(PieceColor winner, Result result) {
        if (result == Result.DRAW) {
            sendBoth("messages.game.draw");
            sendBoth("messages.game.game-over");
            return;
        }
        PieceColor loserColor = winner.other();
        UUID winnerId = players.get(winner);
        UUID loserId = players.get(loserColor);
        String winnerName = playerNames.getOrDefault(winner, "?");
        String loserName = playerNames.getOrDefault(loserColor, "?");
        if (winnerId != null) plugin.getStatsManager().win(winnerId, winnerName);
        if (loserId != null) plugin.getStatsManager().loss(loserId, loserName);
        switch (result) {
            case TIMEOUT -> sendBoth("messages.game.timeout", "%player%", loserName);
            case SURRENDER -> sendBoth("messages.game.surrender", "%player%", loserName);
            case QUIT -> sendBoth("messages.game.opponent-quit", "%player%", loserName);
            default -> { }
        }
        Player winnerPlayer = playerOf(winner);
        Player loserPlayer = playerOf(loserColor);
        if (winnerPlayer != null) {
            int[] stats = plugin.getStatsManager().get(winnerId);
            plugin.send(winnerPlayer, "messages.game.record-win",
                    "%streak%", String.valueOf(stats[1]),
                    "%best%", String.valueOf(stats[2]),
                    "%wins%", String.valueOf(stats[0]));
            playSound(winnerPlayer, plugin.raw("sounds.win"));
        }
        if (loserPlayer != null) {
            plugin.send(loserPlayer, "messages.game.record-loss");
            playSound(loserPlayer, plugin.raw("sounds.lose"));
        }
        // 棋子一律保留在盘上供观赏，只有下一局开始（startGame）才清盘重置
        sendBoth("messages.game.game-over");
        broadcastWin(winnerName, loserName, winner, winnerId);
    }

    private void broadcastWin(String winnerName, String loserName, PieceColor winnerColor, UUID winnerId) {
        if (!plugin.getConfig().getBoolean("broadcast.enabled", true)) return;
        int streak = winnerId == null ? 0 : plugin.getStatsManager().get(winnerId)[1];
        String text = Text.color(Text.format(plugin.raw("broadcast.win-format"),
                "%winner%", winnerName,
                "%loser%", loserName,
                "%piece%", winnerColor.display(plugin),
                "%streak%", String.valueOf(streak)));
        for (Player online : Bukkit.getOnlinePlayers()) {
            online.sendMessage(text);
        }
        if (plugin.getConfig().getBoolean("broadcast.big-win.enabled", true)
                && streak >= plugin.getConfig().getInt("broadcast.big-win.min-streak", 3)) {
            String big = Text.color(Text.format(plugin.raw("broadcast.big-win.format"),
                    "%winner%", winnerName,
                    "%streak%", String.valueOf(streak),
                    "%loser%", loserName,
                    "%piece%", winnerColor.display(plugin)));
            for (Player online : Bukkit.getOnlinePlayers()) {
                online.sendMessage(big);
            }
        }
    }

    /** 确认投降后调用：判负并离开座位。 */
    public void surrender(Player player) {
        PieceColor color = colorOf(player);
        if (color == null) return;
        confirmedExit.add(player.getUniqueId());
        if (state == State.PLAYING) {
            endGame(color.other(), Result.SURRENDER);
        }
        clearSeat(color);
        plugin.send(player, "messages.game.left");
    }

    /** 非对局状态下正常离开座位（Shift 下座）。 */
    public void idleLeave(Player player) {
        PieceColor color = colorOf(player);
        if (color == null) return;
        confirmedExit.add(player.getUniqueId());
        clearSeat(color);
        plugin.send(player, "messages.game.left");
    }

    /** 玩家掉线/退出服务器。 */
    public void handleQuit(Player player) {
        PieceColor color = colorOf(player);
        if (color == null) return;
        confirmedExit.add(player.getUniqueId());
        if (state == State.PLAYING) {
            endGame(color.other(), Result.QUIT);
        }
        clearSeat(color);
    }

    private void closeMenus() {
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getOpenInventory().getTopInventory().getHolder() instanceof Menus.Holder holder
                    && holder.game == this) {
                online.closeInventory();
            }
        }
    }

    /** 棋盘被移除或插件关闭时清场（不计胜负）。 */
    public void voidGame(boolean notify) {
        disposed = true;
        closeMenus();
        for (PieceColor color : PieceColor.values()) {
            UUID id = players.get(color);
            if (id != null) {
                confirmedExit.add(id);
                Player player = Bukkit.getPlayer(id);
                if (notify && player != null) {
                    plugin.send(player, "messages.board.removed-while-playing");
                }
            }
            ArmorStand stand = seats.get(color);
            if (stand != null) stand.remove();
        }
        players.clear();
        playerNames.clear();
        seats.clear();
        removeCursor();
        clearPieces();
        rematchAt = -1L;
        state = State.WAITING;
    }

    private void clearSeat(PieceColor color) {
        players.remove(color);
        playerNames.remove(color);
        ArmorStand stand = seats.remove(color);
        if (stand != null) stand.remove();
        updateHologram();
    }

    private void sendBoth(String path, String... kv) {
        for (PieceColor color : PieceColor.values()) {
            Player player = playerOf(color);
            if (player != null) plugin.send(player, path, kv);
        }
    }

    private void sendBothActionBar(String path, String... kv) {
        String text = Text.color(Text.format(plugin.raw(path), kv));
        for (PieceColor color : PieceColor.values()) {
            Player player = playerOf(color);
            if (player != null) player.sendActionBar(text);
        }
    }

    private void playSound(Player player, String sound) {
        player.playSound(player.getLocation(), sound, 1f, 1f);
    }
}
