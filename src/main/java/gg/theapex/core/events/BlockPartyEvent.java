package gg.theapex.core.events;

import com.sk89q.worldedit.BlockVector;
import com.sk89q.worldguard.bukkit.WGBukkit;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class BlockPartyEvent extends GameEvent implements Listener {

    private final List<UUID> alivePlayers = new ArrayList<>();
    private final List<Location> spawnPoints = new ArrayList<>();
    private final Location specSpawn;
    private final String regionName;
    private final World world;

    private boolean gracePeriod = true;
    private BukkitTask heartbeatTask;
    private BukkitTask roundTask;
    private boolean roundResolving = false;

    private int round = 0;
    private int timer = 10;
    private int roundSecondsLeft = 0;
    private byte targetColor = 0;
    private boolean isColorDrop = false;

    private boolean ended = false;

    private final Map<Byte, String> colorNames = new HashMap<>();
    private final Map<Byte, ChatColor> chatColors = new HashMap<>();

    // Cached floor Y — resolved once per game start, reused every round
    private int cachedFloorY = -1;

    /** Player inventory slots 0–8 are the hotbar (1.8). */
    private static final int HOTBAR_FIRST = 0;
    private static final int HOTBAR_LAST = 8;
    private static final String INDICATOR_LORE_TAG = ChatColor.DARK_GRAY + "apex:bp-target";

    private static boolean isPlayerHotbarSlot(int slot) {
        return slot >= HOTBAR_FIRST && slot <= HOTBAR_LAST;
    }

    public BlockPartyEvent(ApexCore plugin, EventManager manager, String mapName) {
        super(plugin, manager);
        this.mapName = mapName;
        for (int i = 1; i <= 4; i++) {
            Location loc = manager.getLocation("blockparty", mapName, "L" + i);
            if (loc != null) spawnPoints.add(loc);
        }
        this.specSpawn  = manager.getLocation("blockparty", mapName, "spectator");
        this.regionName = plugin.getConfig().getString(
                "events.blockparty.regions." + mapName.toLowerCase(), "blockparty_" + mapName.toLowerCase());
        this.world = spawnPoints.isEmpty() ? Bukkit.getWorlds().get(0) : spawnPoints.get(0).getWorld();

        initColors();
    }

    private void initColors() {
        colorNames.put((byte)  0, "White");      chatColors.put((byte)  0, ChatColor.WHITE);
        colorNames.put((byte)  1, "Orange");     chatColors.put((byte)  1, ChatColor.GOLD);
        colorNames.put((byte)  2, "Magenta");    chatColors.put((byte)  2, ChatColor.LIGHT_PURPLE);
        colorNames.put((byte)  3, "Light Blue"); chatColors.put((byte)  3, ChatColor.BLUE);
        colorNames.put((byte)  4, "Yellow");     chatColors.put((byte)  4, ChatColor.YELLOW);
        colorNames.put((byte)  5, "Lime");       chatColors.put((byte)  5, ChatColor.GREEN);
        colorNames.put((byte)  6, "Pink");       chatColors.put((byte)  6, ChatColor.LIGHT_PURPLE);
        colorNames.put((byte)  7, "Gray");       chatColors.put((byte)  7, ChatColor.DARK_GRAY);
        colorNames.put((byte)  8, "Light Gray"); chatColors.put((byte)  8, ChatColor.GRAY);
        colorNames.put((byte)  9, "Cyan");       chatColors.put((byte)  9, ChatColor.DARK_AQUA);
        colorNames.put((byte) 10, "Purple");     chatColors.put((byte) 10, ChatColor.DARK_PURPLE);
        colorNames.put((byte) 11, "Blue");       chatColors.put((byte) 11, ChatColor.DARK_BLUE);
        colorNames.put((byte) 12, "Brown");      chatColors.put((byte) 12, ChatColor.GOLD);
        colorNames.put((byte) 13, "Green");      chatColors.put((byte) 13, ChatColor.DARK_GREEN);
        colorNames.put((byte) 14, "Red");        chatColors.put((byte) 14, ChatColor.RED);
        colorNames.put((byte) 15, "Black");      chatColors.put((byte) 15, ChatColor.BLACK);
    }

    @Override public String getName() { return "Block Party"; }

    // ────────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ────────────────────────────────────────────────────────────────────────

    @Override
    public void onStart() {
        Set<UUID> lobbyPlayers = manager.getPlayers();
        ProtectedRegion reg = getRegion();

        if (lobbyPlayers.size() < 2 || spawnPoints.isEmpty() || reg == null) {
            manager.endEvent("Setup error.");
            return;
        }

        Bukkit.getPluginManager().registerEvents(this, plugin);
        setState(GameState.RUNNING);
        ended = false;
        alivePlayers.clear();
        alivePlayers.addAll(lobbyPlayers);
        gracePeriod = true;

        // Resolve and cache floor Y once at game start
        cachedFloorY = resolveFloorY();
        if (cachedFloorY == -1) {
            manager.endEvent("Could not resolve floor Y in region: " + regionName);
            return;
        }

        fillSolidFloor((byte) 0);

        for (UUID uuid : lobbyPlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            p.setGameMode(GameMode.ADVENTURE);
            p.setHealth(20);
            p.teleport(spawnPoints.get(ThreadLocalRandom.current().nextInt(spawnPoints.size())));
        }

        manager.broadcast("&d&lBLOCK PARTY STARTING! &7Stand on the correct color!");

        new BukkitRunnable() {
            int count = 5;
            @Override public void run() {
                if (!manager.isEventRunning() || ended) { cancel(); return; }
                if (count <= 0) {
                    gracePeriod = false;
                    cancel();
                    startRound();
                    return;
                }
                String color = count <= 2 ? "&c" : "&e";
                sendTitleToAll(color + "&l" + count, "&7Get ready...");
                count--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        this.heartbeatTask = new BukkitRunnable() {
            @Override public void run() {
                if (!manager.isEventRunning() || ended) { cancel(); return; }
                alivePlayers.removeIf(uuid -> Bukkit.getPlayer(uuid) == null);
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    @Override
    public void onStop() {
        ended = true;
        HandlerList.unregisterAll(this);
        if (heartbeatTask != null) heartbeatTask.cancel();
        if (roundTask    != null) roundTask.cancel();
        alivePlayers.clear();
        restoreFloor();
    }

    // ────────────────────────────────────────────────────────────────────────
    // Round Logic
    // ────────────────────────────────────────────────────────────────────────

    private void startRound() {
        if (ended || !manager.isEventRunning()) return;
        if (roundTask != null) {
            roundTask.cancel();
            roundTask = null;
        }

        round++;
        int baseSeconds = plugin.getConfig().getInt("events.blockparty.base-seconds", 10);
        int minSeconds = plugin.getConfig().getInt("events.blockparty.min-seconds", 2);
        int reductionPerRound = plugin.getConfig().getInt("events.blockparty.reduction-per-round", 1);
        timer = Math.max(minSeconds, baseSeconds - (round * reductionPerRound));
        targetColor = (byte) ThreadLocalRandom.current().nextInt(16);
        isColorDrop = false;
        roundResolving = false;

        ChatColor cc        = chatColors.getOrDefault(targetColor, ChatColor.WHITE);
        String    colorName = colorNames.getOrDefault(targetColor, "???");

        fillRandomFloor(targetColor);

        manager.broadcast("&d&lROUND " + round + " &8— &7Stand on: " + cc + "&l" + colorName);
        sendTitleToAll("&d&lSTAND ON", cc + "&l" + colorName.toUpperCase());
        sendActionBarToAll(cc + "▶ " + colorName.toUpperCase() + " &8| &7" + timer + "s");
        refreshTargetColorItems();

        this.roundSecondsLeft = timer;
        this.roundTask = new BukkitRunnable() {
            @Override public void run() {
                if (!manager.isEventRunning() || ended) { cancel(); return; }

                sendActionBarToAll(chatColors.getOrDefault(targetColor, ChatColor.WHITE)
                        + "▶ " + colorNames.getOrDefault(targetColor, "???").toUpperCase()
                        + " &8| &7" + roundSecondsLeft + "s");

                if (roundSecondsLeft <= 0) {
                    cancel();
                    roundTask = null;
                    dropOtherColors();
                    return;
                }
                roundSecondsLeft--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    /**
     * Removes all wool that is NOT the target colour and eliminates
     * any player standing on a removed block.
     */
    private void dropOtherColors() {
        if (ended || !manager.isEventRunning()) return;
        isColorDrop = true;
        roundResolving = true;

        if (cachedFloorY == -1) { endGame("Floor Y unknown"); return; }

        // ── Eliminate players not standing on target colour ──────────────
        List<UUID> eliminated = new ArrayList<>();
        for (UUID uuid : new ArrayList<>(alivePlayers)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) { eliminated.add(uuid); continue; }

            Block below = world.getBlockAt(
                    p.getLocation().getBlockX(),
                    cachedFloorY,
                    p.getLocation().getBlockZ());

            if (below.getType() != Material.WOOL || below.getData() != targetColor) {
                eliminated.add(uuid);
                p.sendMessage(ChatUtil.color("&cYou were eliminated! Wrong color."));
                clearHotbarColorItems(p);
                p.setGameMode(GameMode.SPECTATOR);
                if (specSpawn != null) p.teleport(specSpawn);
                p.playSound(p.getLocation(), Sound.HURT_FLESH, 1f, 1f);
                manager.offerSpectatorExit(p, true);
            }
        }
        alivePlayers.removeAll(eliminated);

        // ── Remove non-target wool blocks and force client updates ────────
        ProtectedRegion reg = getRegion();
        if (reg != null) {
            BlockVector min = reg.getMinimumPoint();
            BlockVector max = reg.getMaximumPoint();

            List<Player> onlinePlayers = new ArrayList<>();
            for (UUID uid : manager.getPlayers()) {
                Player op = Bukkit.getPlayer(uid);
                if (op != null && op.isOnline()) onlinePlayers.add(op);
            }

            for (int x = min.getBlockX(); x <= max.getBlockX(); x++) {
                for (int z = min.getBlockZ(); z <= max.getBlockZ(); z++) {
                    Block b = world.getBlockAt(x, cachedFloorY, z);
                    if (b.getType() == Material.WOOL && b.getData() != targetColor) {
                        b.setType(Material.AIR);
                        for (Player op : onlinePlayers) {
                            op.sendBlockChange(b.getLocation(), Material.AIR, (byte) 0);
                        }
                    }
                }
            }
        }

        manager.broadcast("&7" + eliminated.size() + " eliminated. &a" + alivePlayers.size() + " surviving.");

        new BukkitRunnable() {
            @Override public void run() {
                if (!manager.isEventRunning() || ended) { cancel(); return; }
                roundResolving = false;
                checkWin(true);
            }
        }.runTaskLater(plugin, 40L);
    }

    private void checkWin(boolean advanceRound) {
        if (ended || !manager.isEventRunning()) return;

        if (alivePlayers.isEmpty()) {
            endGame("Draw — all eliminated");
            return;
        }
        if (alivePlayers.size() == 1) {
            Player winner = Bukkit.getPlayer(alivePlayers.get(0));
            endGame(winner != null ? winner.getName() + " Wins!" : "Last standing");
            return;
        }
        if (advanceRound) startRound();
    }

    private void endGame(String reason) {
        if (ended) return;
        ended = true;

        if (!alivePlayers.isEmpty()) {
            Player winner = Bukkit.getPlayer(alivePlayers.get(0));
            if (winner != null) {
                plugin.getStatsManager().addStat(winner.getUniqueId(), "wins", 1);
                plugin.getStatsManager().addStat(winner.getUniqueId(), "blockparty_wins", 1);
                EventManager.MinigameWinReward reward = manager.giveToken(winner, 1);
                manager.announceMinigameWinner(
                        "&d&l★ BLOCK PARTY WINNER ★",
                        "&f" + winner.getName() + " &7survived all rounds and won!",
                        1, reward);
            }
        }

        Bukkit.getScheduler().runTask(plugin, () -> manager.endEvent(reason));
    }

    // ────────────────────────────────────────────────────────────────────────
    // Player removal
    // ────────────────────────────────────────────────────────────────────────

    @Override
    public void onPlayerQuit(Player p) {
        removePlayer(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        removePlayer(e.getPlayer());
    }

    private void removePlayer(Player p) {
        if (!alivePlayers.contains(p.getUniqueId())) return;
        alivePlayers.remove(p.getUniqueId());
        if (!gracePeriod && !roundResolving) checkWin(false);
    }

    // ────────────────────────────────────────────────────────────────────────
    // Block / Damage protection
    // ────────────────────────────────────────────────────────────────────────

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (manager.isPlayerInEvent(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (manager.isPlayerInEvent(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (!alivePlayers.contains(e.getPlayer().getUniqueId())) return;
        if (isTargetColorIndicator(e.getItemDrop().getItemStack())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        if (!alivePlayers.contains(p.getUniqueId())) return;

        if (e.getClick() == ClickType.NUMBER_KEY && isPlayerHotbarSlot(e.getHotbarButton())) {
            e.setCancelled(true);
            return;
        }

        ItemStack cur = e.getCurrentItem();
        ItemStack cursor = e.getCursor();
        if (isTargetColorIndicator(cur) || isTargetColorIndicator(cursor)) {
            e.setCancelled(true);
            return;
        }
        if (e.getClickedInventory() == p.getInventory() && isPlayerHotbarSlot(e.getSlot())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player && alivePlayers.contains(e.getEntity().getUniqueId())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (!alivePlayers.contains(e.getPlayer().getUniqueId())) return;
        ProtectedRegion reg = getRegion();
        if (reg == null || isColorDrop) return;
        Player p = e.getPlayer();
        if (!reg.contains(p.getLocation().getBlockX(), p.getLocation().getBlockY(), p.getLocation().getBlockZ())) {
            p.teleport(spawnPoints.get(ThreadLocalRandom.current().nextInt(spawnPoints.size())));
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // Floor utilities
    // ────────────────────────────────────────────────────────────────────────

    /**
     * Finds the Y level of the dance floor: the horizontal slice in this region
     * that contains the most wool blocks. This avoids a single-column probe missing
     * the floor when the WG cuboid includes walls, air gaps, or off-corner builds.
     * If there is no wool yet, uses the region's minimum Y (flat floor can be filled).
     */
    private int resolveFloorY() {
        ProtectedRegion reg = getRegion();
        if (reg == null) return -1;
        BlockVector min = reg.getMinimumPoint();
        BlockVector max = reg.getMaximumPoint();

        int bestY = min.getBlockY();
        int bestWool = 0;
        for (int y = min.getBlockY(); y <= max.getBlockY(); y++) {
            int woolAtY = 0;
            for (int x = min.getBlockX(); x <= max.getBlockX(); x++) {
                for (int z = min.getBlockZ(); z <= max.getBlockZ(); z++) {
                    if (world.getBlockAt(x, y, z).getType() == Material.WOOL) {
                        woolAtY++;
                    }
                }
            }
            if (woolAtY > bestWool) {
                bestWool = woolAtY;
                bestY = y;
            }
        }
        return bestY;
    }

    @SuppressWarnings("deprecation")
    private void fillSolidFloor(byte data) {
        ProtectedRegion reg = getRegion();
        if (reg == null || cachedFloorY == -1) return;
        BlockVector min = reg.getMinimumPoint();
        BlockVector max = reg.getMaximumPoint();

        // Collect online players in the event for forced client-side refreshes.
        List<Player> onlinePlayers = new ArrayList<>();
        for (UUID uid : manager.getPlayers()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null && p.isOnline()) onlinePlayers.add(p);
        }

        for (int x = min.getBlockX(); x <= max.getBlockX(); x++) {
            for (int z = min.getBlockZ(); z <= max.getBlockZ(); z++) {
                Block b = world.getBlockAt(x, cachedFloorY, z);
                b.setType(Material.WOOL);
                b.setData(data);
                // Force all participants to see the new block immediately.
                for (Player p : onlinePlayers) {
                    p.sendBlockChange(b.getLocation(), Material.WOOL, data);
                }
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void fillRandomFloor(byte requiredColor) {
        ProtectedRegion reg = getRegion();
        if (reg == null || cachedFloorY == -1) return;
        BlockVector min = reg.getMinimumPoint();
        BlockVector max = reg.getMaximumPoint();

        List<Player> onlinePlayers = new ArrayList<>();
        for (UUID uid : manager.getPlayers()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null && p.isOnline()) onlinePlayers.add(p);
        }

        boolean placedRequiredColor = false;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int x = min.getBlockX(); x <= max.getBlockX(); x++) {
            for (int z = min.getBlockZ(); z <= max.getBlockZ(); z++) {
                byte data = (byte) random.nextInt(16);
                if (data == requiredColor) placedRequiredColor = true;
                Block b = world.getBlockAt(x, cachedFloorY, z);
                b.setType(Material.WOOL);
                b.setData(data);
                for (Player p : onlinePlayers) {
                    p.sendBlockChange(b.getLocation(), Material.WOOL, data);
                }
            }
        }

        if (!placedRequiredColor) {
            int centerX = min.getBlockX() + ((max.getBlockX() - min.getBlockX()) / 2);
            int centerZ = min.getBlockZ() + ((max.getBlockZ() - min.getBlockZ()) / 2);
            Block b = world.getBlockAt(centerX, cachedFloorY, centerZ);
            b.setType(Material.WOOL);
            b.setData(requiredColor);
            for (Player p : onlinePlayers) {
                p.sendBlockChange(b.getLocation(), Material.WOOL, requiredColor);
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void restoreFloor() {
        ProtectedRegion reg = getRegion();
        if (reg == null || cachedFloorY == -1) return;
        BlockVector min = reg.getMinimumPoint();
        BlockVector max = reg.getMaximumPoint();
        for (int x = min.getBlockX(); x <= max.getBlockX(); x++) {
            for (int z = min.getBlockZ(); z <= max.getBlockZ(); z++) {
                Block b = world.getBlockAt(x, cachedFloorY, z);
                b.setType(Material.WOOL);
                b.setData((byte) 0);
                // No player send on restore — the event ended so clients will chunk-reload.
            }
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // Helpers
    // ────────────────────────────────────────────────────────────────────────

    private ProtectedRegion getRegion() {
        if (regionName == null || spawnPoints.isEmpty()) return null;
        return WGBukkit.getRegionManager(world).getRegion(regionName);
    }

    private boolean isTargetColorIndicator(ItemStack stack) {
        if (stack == null || stack.getType() != Material.WOOL || !stack.hasItemMeta()) return false;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null || !meta.hasLore()) return false;
        for (String line : meta.getLore()) {
            if (line != null && line.contains("apex:bp-target")) return true;
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    private ItemStack createTargetColorItem() {
        ItemStack stack = new ItemStack(Material.WOOL, 1, (short) (targetColor & 0xFF));
        ItemMeta meta = stack.getItemMeta();
        ChatColor cc = chatColors.getOrDefault(targetColor, ChatColor.WHITE);
        String name = colorNames.getOrDefault(targetColor, "?");
        meta.setDisplayName(cc + "" + ChatColor.BOLD + "▶ " + name.toUpperCase());
        meta.setLore(Arrays.asList(
                ChatColor.GRAY + "Stand on this wool on the floor",
                INDICATOR_LORE_TAG));
        stack.setItemMeta(meta);
        return stack;
    }

    private void clearHotbarColorItems(Player p) {
        for (int s = HOTBAR_FIRST; s <= HOTBAR_LAST; s++) {
            p.getInventory().setItem(s, null);
        }
    }

    private void refreshTargetColorItems() {
        ItemStack template = createTargetColorItem();
        for (UUID uuid : new ArrayList<>(alivePlayers)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            for (int s = HOTBAR_FIRST; s <= HOTBAR_LAST; s++) {
                p.getInventory().setItem(s, template.clone());
            }
        }
    }

    private void sendTitleToAll(String title, String subtitle) {
        for (UUID uuid : manager.getPlayers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            TitleUtils.sendTitle(p, title, subtitle, 10, 40, 10);
        }
    }

    private void sendActionBarToAll(String message) {
        for (UUID uuid : manager.getPlayers()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            ActionBar.send(p, ChatUtil.color(message));
        }
    }

    public boolean isActive() { return state == GameState.RUNNING; }

    // ── Accessors for BoardTask sidebar ──────────────────────────────────────

    public int getRound() {
        return round;
    }

    public int getRoundSecondsLeft() {
        return Math.max(0, roundSecondsLeft);
    }

    public String getTargetColorName() {
        return colorNames.getOrDefault(targetColor, "?");
    }

    public ChatColor getTargetChatColor() {
        return chatColors.getOrDefault(targetColor, ChatColor.WHITE);
    }

    public int getAliveCount() {
        return alivePlayers.size();
    }

    public boolean isAlive(UUID uuid) {
        return uuid != null && alivePlayers.contains(uuid);
    }

    public boolean isGracePeriod() {
        return gracePeriod;
    }
}