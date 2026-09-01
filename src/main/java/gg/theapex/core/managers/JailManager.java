package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.BukkitSerialization;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.TimeUnit;

public class JailManager {

    private final ApexCore plugin;
    private final File file;
    private FileConfiguration jailConfig;

    private Location jailLocation;
    private Location minePos1;
    private Location minePos2;

    private final Map<String, Boolean> flags = new HashMap<>();

    // jailedPlayers = players who are explicitly in the jail system (not just banned)
    private final Set<UUID> jailedPlayers = new HashSet<>();
    /** Offline unjail/unban: last loc is still jail until they join — send to spawn then. */
    private final Set<UUID> pendingReleaseTeleport = new HashSet<>();

    private final Map<UUID, Integer> blocksMined    = new HashMap<>();
    private final Map<UUID, Integer> blocksRequired  = new HashMap<>();
    private final Map<Location, Material> regeneratingBlocks = new HashMap<>();

    private final Map<Integer, Integer> tierScaling = new TreeMap<>();
    private int defaultBlocks   = 8000;
    private int permanentBlocks = 25000;
    private List<String> whitelistedCommands = new ArrayList<>();

    private boolean creditsEnabled    = true;
    private long    creditReduceMs    = 86_400_000L;
    private int     permanentCredits  = 30;

    public JailManager(ApexCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "jails.yml");

        flags.put("break-blocks", false);
        flags.put("place-blocks", false);
        flags.put("chatting",     false);
        flags.put("use-commands", false);
        flags.put("drop-items",   false);
        flags.put("pickup-items", false);

        loadData();
        loadScalingConfig();
        startActionBarTask();
    }

    // ─────────────────────────────────────────────
    // CONFIG
    // ─────────────────────────────────────────────

    public void loadScalingConfig() {
        FileConfiguration mc = plugin.getConfig();
        whitelistedCommands = mc.getStringList("jail.command-whitelist");
        if (whitelistedCommands.isEmpty())
            whitelistedCommands = Arrays.asList("msg", "r", "reply", "tell", "help", "labor", "jailinfo", "credits", "jailcredits", "jc");

        ConfigurationSection credits = mc.getConfigurationSection("jail.credits");
        if (credits != null) {
            creditsEnabled   = credits.getBoolean("enabled", true);
            permanentCredits = credits.getInt("permanent-cost", 30);
            String reduce    = credits.getString("reduce-per-credit", "1d");
            long parsed      = plugin.parseTimeToTicks(reduce) * 50L;
            creditReduceMs   = parsed > 0 ? parsed : 86_400_000L;
        }

        ConfigurationSection s = mc.getConfigurationSection("jail-scaling");
        if (s == null) return;
        defaultBlocks   = s.getInt("default-credits", 8000);
        permanentBlocks = s.getInt("permanent-credits", 25000);

        tierScaling.clear();
        if (s.contains("tiers")) {
            for (Map<?, ?> m : s.getMapList("tiers")) {
                tierScaling.put(((Number) m.get("days")).intValue(), ((Number) m.get("credits")).intValue());
            }
        }
    }

    // ─────────────────────────────────────────────
    // ACTION BAR TASK + labor bar + jail status
    // ─────────────────────────────────────────────

    private void startActionBarTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (jailedPlayers.isEmpty()) return;

                for (UUID uuid : new HashSet<>(jailedPlayers)) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p == null || !p.isOnline()) continue;

                    int mined    = blocksMined.getOrDefault(uuid, 0);
                    int required = blocksRequired.getOrDefault(uuid, 0);
                    if (required <= 0) continue;

                    Punishment active = plugin.getPunishmentManager()
                            .getActivePunishment(uuid, Punishment.Type.BAN);
                    String timeLeft = (active != null && active.getExpiry() != -1L)
                            ? formatDuration(active.getExpiry() - System.currentTimeMillis())
                            : (active != null ? "&4PERM" : "&aExpired");

                    ActionBar.send(p,
                            "&e&lLABOR: &f" + mined + "&7/&6" + required
                                    + " &8| &7Time Left: &c" + timeLeft
                                    + " &8(&c" + (required - mined) + " credits left&8)"
                    );
                }
            }
        }.runTaskTimer(plugin, 20L, 40L);
    }

    /** Full status message — sent on join and via /labor */
    public void sendJailStatus(Player p) {
        UUID u = p.getUniqueId();
        int mined    = blocksMined.getOrDefault(u, 0);
        int required = blocksRequired.getOrDefault(u, 0);

        Punishment active = plugin.getPunishmentManager()
                .getActivePunishment(u, Punishment.Type.BAN);

        String timeStr;
        if (active == null) {
            timeStr = "&aExpired";
        } else if (active.getExpiry() == -1L) {
            timeStr = "&4Permanent";
        } else {
            long msLeft = active.getExpiry() - System.currentTimeMillis();
            timeStr = msLeft > 0 ? "&c" + formatDuration(msLeft) : "&aExpired";
        }

        p.sendMessage(ChatUtil.color("&8&m                                        "));
        p.sendMessage(ChatUtil.color("  &c&lJAIL SENTENCE"));
        p.sendMessage(ChatUtil.color(""));
        p.sendMessage(ChatUtil.color("  &7Ban Time Remaining: " + timeStr));
        p.sendMessage(ChatUtil.color("  &7Mining Credits: &f" + mined + " &7/ &6" + required));
        p.sendMessage(ChatUtil.color("  &7Credits Remaining: &c" + Math.max(0, required - mined)));
        p.sendMessage(ChatUtil.color(""));
        p.sendMessage(ChatUtil.color("  &7Mine credits to &ahalve &7your ban duration."));
        p.sendMessage(ChatUtil.color("  &7Or wait for your ban to &aexpire naturally&7."));
        p.sendMessage(ChatUtil.color("&8&m                                        "));
    }

    private void sendLaborBar(Player p, int mined, int required) {
        Punishment active = plugin.getPunishmentManager()
                .getActivePunishment(p.getUniqueId(), Punishment.Type.BAN);
        String timeLeft = (active != null && active.getExpiry() != -1L)
                ? formatDuration(active.getExpiry() - System.currentTimeMillis())
                : (active != null ? "&4PERM" : "&aExpired");

        ActionBar.send(p,
                "&e&lLABOR: &f" + mined + "&7/&6" + required
                        + " &8| &c" + (required - mined) + " left &8| &7Ban: &c" + timeLeft
        );
    }

    public boolean isCreditsEnabled()    { return creditsEnabled; }
    public long    getCreditReduceMs()   { return creditReduceMs; }
    public int     getPermanentCredits() { return permanentCredits; }

    public void sendCreditInfo(Player p) {
        UUID u = p.getUniqueId();
        int balance = plugin.getPlayerDataManager().getJailCredits(u);

        p.sendMessage(ChatUtil.color("&8&m                                        "));
        p.sendMessage(ChatUtil.color("  &b&lJAIL CREDITS"));
        p.sendMessage(ChatUtil.color(""));
        p.sendMessage(ChatUtil.color("  &7Balance: &b" + balance + " &7credit" + (balance == 1 ? "" : "s")));

        Punishment active = plugin.getPunishmentManager().getActivePunishment(u, Punishment.Type.BAN);
        if (!creditsEnabled) {
            p.sendMessage(ChatUtil.color("  &cRedeeming is currently disabled."));
        } else if (active == null) {
            p.sendMessage(ChatUtil.color("  &7You have no active sentence to redeem."));
        } else if (active.getExpiry() == -1L) {
            p.sendMessage(ChatUtil.color("  &7Sentence: &4Permanent"));
            p.sendMessage(ChatUtil.color("  &7Full unban cost: &b" + permanentCredits + " &7credits"));
            p.sendMessage(ChatUtil.color(""));
            p.sendMessage(ChatUtil.color("  &7Use &f/jailcredits redeem &7to buy your freedom."));
        } else {
            long msLeft = Math.max(0L, active.getExpiry() - System.currentTimeMillis());
            int toClear = (int) Math.ceil((double) msLeft / creditReduceMs);
            p.sendMessage(ChatUtil.color("  &7Time remaining: &c" + formatDuration(msLeft)));
            p.sendMessage(ChatUtil.color("  &7Each credit removes &f" + formatDuration(creditReduceMs)));
            p.sendMessage(ChatUtil.color("  &7Credits to clear: &b" + toClear));
            p.sendMessage(ChatUtil.color(""));
            p.sendMessage(ChatUtil.color("  &7Use &f/jailcredits redeem <amount|all>&7."));
        }
        p.sendMessage(ChatUtil.color("&8&m                                        "));
    }

    public boolean redeemSentence(Player p, int requestedCredits) {
        UUID u = p.getUniqueId();

        if (!creditsEnabled) {
            p.sendMessage(ChatUtil.color("&cJail Credit redemption is currently disabled."));
            return false;
        }

        Punishment ban = plugin.getPunishmentManager().getActivePunishment(u, Punishment.Type.BAN);
        if (ban == null) {
            p.sendMessage(ChatUtil.color("&cYou don't have an active sentence to redeem."));
            return false;
        }

        int balance = plugin.getPlayerDataManager().getJailCredits(u);
        if (balance <= 0) {
            p.sendMessage(ChatUtil.color("&cYou have no Jail Credits. Pick some up in the store!"));
            return false;
        }

        if (ban.getExpiry() == -1L) {
            if (permanentCredits <= 0) {
                p.sendMessage(ChatUtil.color("&cPermanent sentences cannot be redeemed."));
                return false;
            }
            if (balance < permanentCredits) {
                p.sendMessage(ChatUtil.color("&cYou need &b" + permanentCredits
                        + " &ccredits to clear a permanent sentence &7(you have &b" + balance + "&7)."));
                return false;
            }
            if (!plugin.getPlayerDataManager().removeJailCredits(u, permanentCredits)) {
                p.sendMessage(ChatUtil.color("&cCould not deduct credits, please try again."));
                return false;
            }
            plugin.getPunishmentManager().revokePunishment(
                    Bukkit.getConsoleSender(), p.getName(), u, Punishment.Type.BAN, true);
            p.sendMessage(ChatUtil.color("&a&lFREEDOM! &7You spent &b" + permanentCredits
                    + " &7Jail Credits to clear your &4permanent &7sentence."));
            return true;
        }

        long now    = System.currentTimeMillis();
        long msLeft = Math.max(0L, ban.getExpiry() - now);
        int neededToClear = (int) Math.ceil((double) msLeft / creditReduceMs);
        if (neededToClear < 1) neededToClear = 1;

        int spend;
        if (requestedCredits < 0) {
            spend = Math.min(balance, neededToClear);
        } else {
            if (requestedCredits <= 0) {
                p.sendMessage(ChatUtil.color("&cAmount must be a positive number."));
                return false;
            }
            spend = Math.min(requestedCredits, balance);
            spend = Math.min(spend, neededToClear);
        }

        if (spend <= 0) {
            p.sendMessage(ChatUtil.color("&cYou don't have enough Jail Credits."));
            return false;
        }

        if (!plugin.getPlayerDataManager().removeJailCredits(u, spend)) {
            p.sendMessage(ChatUtil.color("&cCould not deduct credits, please try again."));
            return false;
        }

        long reduceMs = spend * creditReduceMs;
        if (reduceMs >= msLeft) {
            plugin.getPunishmentManager().revokePunishment(
                    Bukkit.getConsoleSender(), p.getName(), u, Punishment.Type.BAN, true);
            p.sendMessage(ChatUtil.color("&a&lFREEDOM! &7You spent &b" + spend
                    + " &7Jail Credit" + (spend == 1 ? "" : "s") + " to clear the rest of your sentence."));
            return true;
        }

        long newRemaining = plugin.getPunishmentManager().reduceActiveBanExpiry(u, reduceMs);
        calculateMiningGoal(p);
        p.sendMessage(ChatUtil.color("&aRedeemed &b" + spend + " &aJail Credit"
                + (spend == 1 ? "" : "s") + " &7(&a-" + formatDuration(reduceMs) + "&7)."));
        p.sendMessage(ChatUtil.color("&7Time remaining: &c" + formatDuration(newRemaining)
                + " &8| &7Balance: &b" + plugin.getPlayerDataManager().getJailCredits(u)));
        return true;
    }

    public String formatDuration(long ms) {
        if (ms <= 0) return "0s";
        long seconds = ms / 1000;
        long d = seconds / 86400; seconds %= 86400;
        long h = seconds / 3600;  seconds %= 3600;
        long m = seconds / 60;    seconds %= 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) sb.append(d).append("d ");
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (d == 0 && h == 0) sb.append(seconds).append("s");
        return sb.toString().trim();
    }

    // ─────────────────────────────────────────────
    // MINE CUBOID
    // ─────────────────────────────────────────────

    public ItemStack createJailPickaxe() {
        ItemStack pick = new ItemStack(Material.DIAMOND_PICKAXE);
        ItemMeta meta = pick.getItemMeta();
        meta.addEnchant(Enchantment.DURABILITY, 3, true);
        meta.setDisplayName(ChatUtil.color("&c&lJail Pickaxe"));
        meta.setLore(Arrays.asList(
                ChatUtil.color("&7Mine blocks to earn credits."),
                ChatUtil.color("&7Type &f/labor &7for your status.")
        ));
        pick.setItemMeta(meta);
        return pick;
    }


    public boolean isInsideMine(Location loc) {
        if (minePos1 == null || minePos2 == null) return false;
        if (!loc.getWorld().equals(minePos1.getWorld())) return false;

        int x1 = Math.min(minePos1.getBlockX(), minePos2.getBlockX());
        int y1 = Math.min(minePos1.getBlockY(), minePos2.getBlockY());
        int z1 = Math.min(minePos1.getBlockZ(), minePos2.getBlockZ());
        int x2 = Math.max(minePos1.getBlockX(), minePos2.getBlockX());
        int y2 = Math.max(minePos1.getBlockY(), minePos2.getBlockY());
        int z2 = Math.max(minePos1.getBlockZ(), minePos2.getBlockZ());

        int x = loc.getBlockX(), y = loc.getBlockY(), z = loc.getBlockZ();
        return x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2;
    }

    /**
     * Full mine reset — fills the entire cuboid with STONE.
     * Call this on server start and via /jail resetmine.
     */
    public void regenerateMine() {
        if (minePos1 == null || minePos2 == null) return;

        World world = minePos1.getWorld();
        int x1 = Math.min(minePos1.getBlockX(), minePos2.getBlockX());
        int y1 = Math.min(minePos1.getBlockY(), minePos2.getBlockY());
        int z1 = Math.min(minePos1.getBlockZ(), minePos2.getBlockZ());
        int x2 = Math.max(minePos1.getBlockX(), minePos2.getBlockX());
        int y2 = Math.max(minePos1.getBlockY(), minePos2.getBlockY());
        int z2 = Math.max(minePos1.getBlockZ(), minePos2.getBlockZ());

        // Mix of ores matching a prison mine feel
        List<Material> palette = Arrays.asList(
                Material.STONE,     Material.STONE,     Material.STONE,
                Material.STONE,     Material.STONE,     Material.STONE,
                Material.COAL_ORE,  Material.COAL_ORE,
                Material.IRON_ORE
        );
        Random rng = new Random();

        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    world.getBlockAt(x, y, z).setType(palette.get(rng.nextInt(palette.size())));
                }
            }
        }

        regeneratingBlocks.clear();
        Bukkit.getLogger().info("[JailManager] Mine regenerated.");
    }

    // ─────────────────────────────────────────────
    // CREDIT CALCULATION
    // ─────────────────────────────────────────────


    public void calculateMiningGoal(Player p) {
        UUID u = p.getUniqueId();
        Punishment active = plugin.getPunishmentManager().getActivePunishment(u, Punishment.Type.BAN);
        int goal = defaultBlocks;

        if (active != null) {
            long end = active.getExpiry();
            if (end == -1L) {
                goal = permanentBlocks;
            } else {
                long msLeft = end - System.currentTimeMillis();
                if (msLeft <= 0) {
                    // Ban expired mid-session
                    unjailPlayer(u);
                    return;
                }
                // Ceiling: 6.5 days -> 7 days tier, not 6
                int days = (int) Math.ceil((double) msLeft / 86_400_000.0);
                if (days < 1) days = 1;

                goal = defaultBlocks; // fallback if no tier matches
                for (Map.Entry<Integer, Integer> e : tierScaling.entrySet()) {
                    if (days <= e.getKey()) {
                        goal = e.getValue();
                        break;
                    }
                }
            }
        }

        blocksRequired.put(u, goal);
        blocksMined.putIfAbsent(u, 0);
        saveData();
    }

    // ─────────────────────────────────────────────
    // BLOCK BREAK HANDLER
    // ─────────────────────────────────────────────

    public void handleBlockBreak(Player p) {
        UUID u = p.getUniqueId();

        if (!blocksRequired.containsKey(u) || blocksRequired.get(u) <= 0) {
            calculateMiningGoal(p);
            // If calculateMiningGoal unjailed them (expired ban), bail out
            if (!jailedPlayers.contains(u)) return;
        }

        int current  = blocksMined.getOrDefault(u, 0) + 1;
        int required = blocksRequired.get(u);
        blocksMined.put(u, current);

        sendLaborBar(p, current, required);

        if (current % 10 == 0) saveData();

        if (current >= required) {
            blocksMined.put(u, 0);
            reduceBanDuration(p, u);
        }
    }

    private void reduceBanDuration(Player p, UUID u) {
        Punishment active = plugin.getPunishmentManager().getActivePunishment(u, Punishment.Type.BAN);

        if (active == null) {
            unjailPlayer(u);
            return;
        }

        long expiry = active.getExpiry();

        if (expiry == -1L) {
            // Permanent ban: labor completed = full revoke
            plugin.getPunishmentManager().revokePunishment(
                    Bukkit.getConsoleSender(), p.getName(), u, Punishment.Type.BAN
            );
            p.sendMessage(ChatUtil.color("&a&lLABOR COMPLETE! &aYour permanent ban has been lifted."));
            unjailPlayer(u);
            return;
        }

        long now      = System.currentTimeMillis();
        long msLeft   = expiry - now;

        if (msLeft <= 0) {
            // Already expired
            unjailPlayer(u);
            return;
        }

        // Halve remaining duration
        long newExpiry = now + (msLeft / 2);
        plugin.getPunishmentManager().updateActiveExpiry(active, newExpiry);

        p.sendMessage(ChatUtil.color("&a&lLABOR COMPLETE! &7Your ban duration has been halved."));
        p.sendMessage(ChatUtil.color("&7New remaining time: &f" + formatDuration(newExpiry - now)));

        // Recalculate credits for the new remaining duration
        calculateMiningGoal(p);
    }

    // ─────────────────────────────────────────────
    // JAIL / UNJAIL
    // ─────────────────────────────────────────────

    public void jailPlayer(UUID u) {
        jailedPlayers.add(u);
        Player p = Bukkit.getPlayer(u);
        if (p != null) {
            boolean stashTransferred = exitTemporaryLoadouts(u, p);
            if (!stashTransferred) {
                saveInventoryFromPlayer(p);
            }
            applyJailLoadout(p);
            teleportToJail(p);
            calculateMiningGoal(p);
            sendJailStatus(p);
        } else {
            OfflinePlayer offline = Bukkit.getOfflinePlayer(u);
            boolean transferred = plugin.getTournamentManager() != null
                    && plugin.getTournamentManager().transferBackupToJailOffline(u, this);
            if (!transferred) {
                saveInventoryForJail(u, offline.getName());
            }
        }
        saveData();
    }

    /**
     * Anticheat ban while combat-tagged: backup inventory, kill for PvP credit, defer loadout to respawn.
     */
    public void jailPlayerAfterAnticheatCombatDeath(UUID u) {
        jailedPlayers.add(u);
        Player p = Bukkit.getPlayer(u);
        if (p != null) {
            boolean stashTransferred = exitTemporaryLoadouts(u, p);
            if (!stashTransferred) {
                saveInventoryFromPlayer(p);
            }
            CombatManager combat = plugin.getCombatManager();
            if (combat != null) {
                combat.applyCombatPunishmentDeath(p);
            } else {
                p.setHealth(0.0);
            }
        } else {
            OfflinePlayer offline = Bukkit.getOfflinePlayer(u);
            boolean transferred = plugin.getTournamentManager() != null
                    && plugin.getTournamentManager().transferBackupToJailOffline(u, this);
            if (!transferred) {
                saveInventoryForJail(u, offline.getName());
            }
        }
        saveData();
    }

    /** Applies jail loadout and status after a jailed player respawns (e.g. anticheat combat death). */
    public void finishJailOnRespawn(Player p) {
        if (p == null || !isJailed(p)) return;
        applyJailLoadout(p);
        calculateMiningGoal(p);
        sendJailStatus(p);
    }

    /** Tournament anticheat path — stores pre-tournament loot for unjail restore. */
    public void persistTournamentBackup(UUID u, String content64, String armor64) {
        persistPreJailBackup(u, content64, armor64);
    }

    /** Persist a pre-jail PvP stash (duel / minigame / tournament). */
    public void persistPreJailBackup(UUID u, String content64, String armor64) {
        persistBackup(u, content64, armor64);
    }

    /**
     * Persist item arrays as the jail restore snapshot.
     *
     * @return true if a stash was handed off (caller should skip the live-inventory snapshot)
     */
    public boolean persistPreJailItems(UUID u, ItemStack[] contents, ItemStack[] armor) {
        if (u == null) return false;
        if (contents == null && armor == null) return false;
        persistBackup(
                u,
                contents != null ? BukkitSerialization.toBase64(contents) : "",
                armor != null ? BukkitSerialization.toBase64(armor) : ""
        );
        return true;
    }

    /**
     * Restore real PvP gear from tournament / duel / minigame before the jail snapshot.
     *
     * @return true if a RAM stash was written to jail (skip {@link #saveInventoryFromPlayer})
     */
    private boolean exitTemporaryLoadouts(UUID u, Player p) {
        boolean stashTransferred = false;
        if (plugin.getTournamentManager() != null) {
            plugin.getTournamentManager().preparePlayerForPunishment(u, p);
        }
        if (plugin.getDuelManager() != null) {
            stashTransferred |= plugin.getDuelManager().preparePlayerForPunishment(u, p);
        }
        if (plugin.getEventManager() != null) {
            stashTransferred |= plugin.getEventManager().preparePlayerForPunishment(u, p);
        }
        return stashTransferred;
    }

    public void unjailPlayer(UUID u) {
        boolean wasJailed = jailedPlayers.contains(u);
        clearJailState(u);

        Player p = Bukkit.getPlayer(u);
        if (p != null && p.isOnline()) {
            pendingReleaseTeleport.remove(u);
            if (wasJailed || hasPendingInventoryRestore(u)) {
                p.getInventory().clear();
                restoreInventory(p);
            }
            stripJailPickaxes(p);
            if (wasJailed) {
                p.sendMessage(ChatUtil.color("&a&lFREEDOM! &aYou have been released from jail."));
                teleportReleasedPlayerToSpawn(p);
            }
        } else {
            pendingReleaseTeleport.add(u);
        }
        saveData();
    }

    private void clearJailState(UUID u) {
        jailedPlayers.remove(u);
        blocksMined.remove(u);
        blocksRequired.remove(u);
    }

    public void jailPlayer(Player p, String reason)                         { jailPlayer(p.getUniqueId()); }
    public void jailPlayer(Player p, int credits, String reason)            { jailPlayer(p.getUniqueId()); }
    public void jailPlayer(String name, UUID uuid, int credits, String r)   { jailPlayer(uuid); }
    public void unjailPlayer(Player p)                                       { unjailPlayer(p.getUniqueId()); }
    public void forceOfflineUnjail(UUID uuid)                                { unjailPlayer(uuid); }

    // ─────────────────────────────────────────────
    // JAILED CHECK — only players in jailedPlayers set
    // A normal banned player is NOT jailed until jailPlayer() is called
    // ─────────────────────────────────────────────

    public boolean isJailed(UUID u) {
        return jailedPlayers.contains(u);
    }

    public boolean isJailed(Player p) {
        return p != null && isJailed(p.getUniqueId());
    }

    /**
     * Reconcile jail state on join — always run, not only when already flagged jailed.
     * Fixes offline bans joining with normal loadout, and offline revokes re-entering jail.
     */
    public void handlePlayerJoin(Player p) {
        UUID u = p.getUniqueId();
        Punishment active = plugin.getPunishmentManager().getActivePunishment(u, Punishment.Type.BAN);

        if (active == null) {
            if (jailedPlayers.contains(u)) {
                unjailPlayer(u);
            } else {
                // Released while offline: last logout is still jail. Restore gear and send to spawn.
                new BukkitRunnable() {
                    @Override
                    public void run() {
                        if (!p.isOnline() || isJailed(u)) return;
                        boolean restore = hasPendingInventoryRestore(u);
                        boolean pending = pendingReleaseTeleport.remove(u);
                        if (restore) {
                            restoreInventory(p);
                        }
                        stripJailPickaxes(p);
                        if (pending || restore || isInJailArea(p.getLocation())) {
                            teleportReleasedPlayerToSpawn(p);
                            if (pending || restore) {
                                p.sendMessage(ChatUtil.color("&a&lFREEDOM! &aYou have been released from jail."));
                            }
                        }
                        if (pending) saveData();
                    }
                }.runTaskLater(plugin, 1L);
            }
            return;
        }

        if (!jailedPlayers.contains(u)) {
            jailedPlayers.add(u);
            saveData();
        }

        ensureInventoryBackup(p);

        if (hasNonJailGear(p)) {
            applyJailLoadout(p);
        }

        if (!blocksRequired.containsKey(u) || blocksRequired.get(u) <= 0) {
            calculateMiningGoal(p);
            if (!jailedPlayers.contains(u)) return;
        }

        teleportToJail(p);
        sendJailStatus(p);
    }

    /** @deprecated use {@link #handlePlayerJoin(Player)} */
    public void checkAndUnjail(Player p) {
        handlePlayerJoin(p);
    }

    private void applyJailLoadout(Player p) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(false);
        p.setFlying(false);
        p.getInventory().setItem(0, createJailPickaxe());
        p.updateInventory();
    }

    private Location resolveJailLocation() {
        if (jailLocation == null && jailConfig != null && jailConfig.contains("location")) {
            jailLocation = parseLoc("location");
        }
        if (jailLocation == null) {
            return null;
        }
        if (jailLocation.getWorld() == null && jailConfig != null && jailConfig.contains("location")) {
            World world = Bukkit.getWorld(jailConfig.getString("location.world", "world"));
            if (world != null) {
                jailLocation = new Location(world,
                        jailLocation.getX(), jailLocation.getY(), jailLocation.getZ(),
                        jailLocation.getYaw(), jailLocation.getPitch());
            }
        }
        if (jailLocation.getWorld() == null) {
            return null;
        }
        return jailLocation;
    }

    private void teleportToJail(Player p) {
        Location dest = resolveJailLocation();
        if (dest == null) {
            plugin.getLogger().warning("[JailManager] Jail location not set or world missing — cannot teleport "
                    + p.getName());
            return;
        }
        CombatManager combat = plugin.getCombatManager();
        if (combat != null) {
            combat.clearTag(p);
            combat.allowNextTeleport(p);
        }
        p.teleport(dest);
    }

    /**
     * Join spawn override: banned players land in jail; offline releases land at /spawn
     * instead of their last jail logout. Null means keep vanilla last-location.
     */
    public Location resolveJoinSpawnOverride(UUID u, Location current) {
        if (u == null) return null;
        Punishment active = plugin.getPunishmentManager().getActivePunishment(u, Punishment.Type.BAN);
        if (active != null) {
            return resolveJailLocation();
        }
        if (jailedPlayers.contains(u)
                || pendingReleaseTeleport.contains(u)
                || hasPendingInventoryRestore(u)
                || isInJailArea(current)) {
            return resolvePluginSpawn();
        }
        return null;
    }

    private void teleportReleasedPlayerToSpawn(Player p) {
        if (p == null || !p.isOnline()) return;
        CombatManager combat = plugin.getCombatManager();
        if (combat != null) {
            combat.clearTag(p);
            combat.allowNextTeleport(p);
        }
        Location spawn = resolvePluginSpawn();
        if (spawn != null) {
            p.teleport(spawn);
            return;
        }
        if (plugin.getSpawnManager() != null) {
            plugin.getSpawnManager().teleportToSpawnDirect(p);
        } else {
            p.teleport(p.getWorld().getSpawnLocation());
        }
    }

    private Location resolvePluginSpawn() {
        if (plugin.getSpawnManager() != null) {
            Location spawn = plugin.getSpawnManager().getSpawnLocation();
            if (spawn != null && spawn.getWorld() != null) return spawn;
        }
        if (!Bukkit.getWorlds().isEmpty()) {
            return Bukkit.getWorlds().get(0).getSpawnLocation();
        }
        return null;
    }

    /** True if this logout/join point is the jail compound (mine or around jail spawn). */
    private boolean isInJailArea(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        Location jail = resolveJailLocation();
        if (jail == null || jail.getWorld() == null) return false;
        if (!loc.getWorld().equals(jail.getWorld())) return false;

        Location spawn = resolvePluginSpawn();
        if (spawn != null && spawn.getWorld() != null && !spawn.getWorld().equals(jail.getWorld())) {
            return true;
        }

        if (isInsideMine(loc)) return true;

        double dx = loc.getX() - jail.getX();
        double dz = loc.getZ() - jail.getZ();
        return (dx * dx) + (dz * dz) <= 48.0 * 48.0;
    }

    // ─────────────────────────────────────────────
    // INVENTORY SAVE / RESTORE
    // ─────────────────────────────────────────────

    private void saveInventory(Player p) {
        saveInventoryFromPlayer(p);
    }

    private void saveInventoryForJail(UUID u, String nameHint) {
        Player online = Bukkit.getPlayer(u);
        if (online != null) {
            saveInventoryFromPlayer(online);
            return;
        }

        PlayerData data = plugin.getPlayerDataManager().getOrLoadData(u, nameHint);
        if (data == null) {
            plugin.getLogger().warning("[JailManager] No profile data to snapshot inventory for jailed offline player "
                    + u + (nameHint != null ? " (" + nameHint + ")" : ""));
            return;
        }

        String content = data.getInventoryData();
        String armor   = data.getArmorData();
        if ((content == null || content.isEmpty()) && (armor == null || armor.isEmpty())) {
            plugin.getLogger().warning("[JailManager] No saved inventory found for jailed offline player "
                    + u + (nameHint != null ? " (" + nameHint + ")" : "") + " — loadout may not restore on unjail.");
            return;
        }

        persistBackup(u, content, armor);
    }

    private void saveInventoryFromPlayer(Player p) {
        // Never persist the jail pickaxe into a backup — it would be restored on release.
        ItemStack[] contents = p.getInventory().getContents();
        ItemStack[] armor = p.getInventory().getArmorContents();
        stripJailPickaxes(contents);
        stripJailPickaxes(armor);
        persistBackup(
                p.getUniqueId(),
                BukkitSerialization.toBase64(contents),
                BukkitSerialization.toBase64(armor)
        );
    }

    /** Ensures a jail backup exists when a jailed player joins without one (e.g. offline ban). */
    private void ensureInventoryBackup(Player p) {
        UUID u = p.getUniqueId();
        if (hasYamlBackup(u) || hasMongoJailBackup(u)) return;

        if (hasNonJailGear(p)) {
            saveInventoryFromPlayer(p);
            return;
        }

        PlayerData data = plugin.getPlayerDataManager().getData(u);
        if (data == null) {
            data = plugin.getPlayerDataManager().getOrLoadData(u, p.getName());
        }
        if (data == null) {
            plugin.getLogger().warning("[JailManager] Could not ensure inventory backup for jailed player "
                    + p.getName() + " (" + u + ")");
            return;
        }

        String content = data.getInventoryData();
        String armor   = data.getArmorData();
        if ((content == null || content.isEmpty()) && (armor == null || armor.isEmpty())) {
            plugin.getLogger().warning("[JailManager] No inventory source for jailed player "
                    + p.getName() + " (" + u + ") — loadout may not restore on unjail.");
            return;
        }

        persistBackup(u, content, armor);
    }

    private void persistBackup(UUID u, String content64, String armor64) {
        if (hasYamlBackup(u) || hasMongoJailBackup(u)) return;

        String path = "inventories." + u;
        jailConfig.set(path + ".content", content64);
        jailConfig.set(path + ".armor", armor64);
        try {
            jailConfig.save(file);
        } catch (Exception e) {
            plugin.getLogger().warning("[JailManager] Failed to save jail inventory to jails.yml for " + u);
        }

        PlayerData data = plugin.getPlayerDataManager().getData(u);
        if (data == null) {
            OfflinePlayer offline = Bukkit.getOfflinePlayer(u);
            data = plugin.getPlayerDataManager().getOrLoadData(u, offline.getName());
        }
        if (data != null) {
            data.setJailInventoryBackup(content64);
            data.setJailArmorBackup(armor64);
            plugin.getPlayerDataManager().saveData(u);
        }
    }

    private void clearMongoJailBackup(UUID u) {
        if (!hasMongoJailBackup(u)) return;
        plugin.getPlayerDataManager().unsetJailBackups(u, false);
    }

    public boolean hasPendingInventoryRestore(UUID u) {
        return hasYamlBackup(u) || hasMongoJailBackup(u);
    }

    private boolean hasYamlBackup(UUID u) {
        String path = "inventories." + u;
        if (!jailConfig.contains(path)) return false;
        String content = jailConfig.getString(path + ".content");
        String armor   = jailConfig.getString(path + ".armor");
        return (content != null && !content.isEmpty()) || (armor != null && !armor.isEmpty());
    }

    private boolean hasMongoJailBackup(UUID u) {
        PlayerData data = plugin.getPlayerDataManager().getData(u);
        if (data == null) {
            data = plugin.getPlayerDataManager().getOrLoadData(u, null);
        }
        if (data == null) return false;
        String content = data.getJailInventoryBackup();
        String armor   = data.getJailArmorBackup();
        return (content != null && !content.isEmpty()) || (armor != null && !armor.isEmpty());
    }

    private boolean isJailPickaxe(ItemStack item) {
        if (item == null || item.getType() != Material.DIAMOND_PICKAXE || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta.hasDisplayName() && ChatColor.stripColor(meta.getDisplayName()).contains("Jail Pickaxe");
    }

    /** Nulls out any jail pickaxes in the array. @return true if anything was removed. */
    private boolean stripJailPickaxes(ItemStack[] items) {
        if (items == null) return false;
        boolean removed = false;
        for (int i = 0; i < items.length; i++) {
            if (isJailPickaxe(items[i])) {
                items[i] = null;
                removed = true;
            }
        }
        return removed;
    }

    /** Removes every jail pickaxe from a live player's inventory, armor and cursor. */
    public void stripJailPickaxes(Player p) {
        if (p == null) return;
        boolean removed = false;

        ItemStack[] contents = p.getInventory().getContents();
        if (stripJailPickaxes(contents)) {
            p.getInventory().setContents(contents);
            removed = true;
        }
        ItemStack[] armor = p.getInventory().getArmorContents();
        if (stripJailPickaxes(armor)) {
            p.getInventory().setArmorContents(armor);
            removed = true;
        }
        if (isJailPickaxe(p.getItemOnCursor())) {
            p.setItemOnCursor(null);
            removed = true;
        }
        if (removed) {
            p.updateInventory();
            plugin.getLogger().info("[JailManager] Stripped leftover jail pickaxe(s) from " + p.getName());
        }
    }

    private boolean hasNonJailGear(Player p) {
        for (ItemStack item : p.getInventory().getContents()) {
            if (item == null || item.getType() == Material.AIR) continue;
            if (!isJailPickaxe(item)) return true;
        }
        for (ItemStack item : p.getInventory().getArmorContents()) {
            if (item != null && item.getType() != Material.AIR) return true;
        }
        return false;
    }

    public boolean restoreInventory(Player p) {
        UUID u = p.getUniqueId();
        String path = "inventories." + u;

        String content64 = null;
        String armor64   = null;

        if (hasYamlBackup(u)) {
            content64 = jailConfig.getString(path + ".content");
            armor64   = jailConfig.getString(path + ".armor");
        } else {
            PlayerData data = plugin.getPlayerDataManager().getData(u);
            if (data == null) {
                data = plugin.getPlayerDataManager().getOrLoadData(u, p.getName());
            }
            if (data != null) {
                content64 = data.getJailInventoryBackup();
                armor64   = data.getJailArmorBackup();
            }
        }

        if ((content64 == null || content64.isEmpty()) && (armor64 == null || armor64.isEmpty())) {
            return false;
        }

        try {
            if (content64 != null && !content64.isEmpty()) {
                ItemStack[] contents = BukkitSerialization.itemStackArrayFromBase64(content64);
                if (contents != null) {
                    stripJailPickaxes(contents);
                    p.getInventory().setContents(contents);
                }
            }
            if (armor64 != null && !armor64.isEmpty()) {
                ItemStack[] armor = BukkitSerialization.itemStackArrayFromBase64(armor64);
                if (armor != null) {
                    stripJailPickaxes(armor);
                    p.getInventory().setArmorContents(armor);
                }
            }
            p.updateInventory();

            if (jailConfig.contains(path)) {
                jailConfig.set(path, null);
                jailConfig.save(file);
            }
            clearMongoJailBackup(u);

            plugin.getLogger().info("[JailManager] Restored jail inventory backup for "
                    + p.getName() + " (" + u + ") and cleared pending backup.");
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    // ─────────────────────────────────────────────
    // PERSISTENCE
    // ─────────────────────────────────────────────

    public void loadData() {
        if (!file.exists()) { try { file.createNewFile(); } catch (IOException ignored) {} }
        jailConfig = YamlConfiguration.loadConfiguration(file);

        if (jailConfig.contains("location"))  this.jailLocation = parseLoc("location");
        if (jailConfig.contains("mine-pos1")) this.minePos1     = parseLoc("mine-pos1");
        if (jailConfig.contains("mine-pos2")) this.minePos2     = parseLoc("mine-pos2");

        jailedPlayers.clear();
        for (String s : jailConfig.getStringList("players")) {
            try { jailedPlayers.add(UUID.fromString(s)); } catch (Exception ignored) {}
        }

        pendingReleaseTeleport.clear();
        for (String s : jailConfig.getStringList("pending-release")) {
            try { pendingReleaseTeleport.add(UUID.fromString(s)); } catch (Exception ignored) {}
        }

        if (jailConfig.contains("flags")) {
            for (String k : jailConfig.getConfigurationSection("flags").getKeys(false)) {
                flags.put(k, jailConfig.getBoolean("flags." + k));
            }
        }

        if (jailConfig.contains("labor")) {
            for (String uS : jailConfig.getConfigurationSection("labor").getKeys(false)) {
                try {
                    UUID u = UUID.fromString(uS);
                    blocksMined.put(u,    jailConfig.getInt("labor." + uS + ".mined"));
                    blocksRequired.put(u, jailConfig.getInt("labor." + uS + ".required"));
                } catch (Exception ignored) {}
            }
        }

        purgeStaleYamlBackups();
        plugin.getPlayerDataManager().purgeStaleMongoJailBackups(jailedPlayers);
    }

    /** Removes jail inventory backups left behind after unban (one-time safety on startup). */
    private void purgeStaleYamlBackups() {
        if (!jailConfig.contains("inventories")) return;
        ConfigurationSection section = jailConfig.getConfigurationSection("inventories");
        if (section == null) return;

        boolean changed = false;
        for (String uuidStr : new ArrayList<>(section.getKeys(false))) {
            try {
                UUID u = UUID.fromString(uuidStr);
                if (jailedPlayers.contains(u)) continue;
                if (plugin.getPunishmentManager().getActivePunishment(u, Punishment.Type.BAN) != null) continue;

                jailConfig.set("inventories." + uuidStr, null);
                plugin.getPlayerDataManager().unsetJailBackups(u, false);
                plugin.getLogger().warning("[JailManager] Purged stale jail inventory backup for " + uuidStr);
                changed = true;
            } catch (IllegalArgumentException ignored) {}
        }
        if (changed) {
            try {
                jailConfig.save(file);
            } catch (IOException e) {
                plugin.getLogger().warning("[JailManager] Failed to save jails.yml after stale backup purge.");
            }
        }
    }

    public void saveData() {
        // Preserve inventories section in-place — don't wipe and recreate
        YamlConfiguration fresh = new YamlConfiguration();

        // Copy inventories section safely
        if (jailConfig.contains("inventories")) {
            fresh.set("inventories", jailConfig.get("inventories"));
        }

        List<String> list = new ArrayList<>();
        for (UUID u : jailedPlayers) list.add(u.toString());
        fresh.set("players", list);

        List<String> pending = new ArrayList<>();
        for (UUID u : pendingReleaseTeleport) pending.add(u.toString());
        fresh.set("pending-release", pending);

        saveLoc(fresh, "location", jailLocation);
        saveLoc(fresh, "mine-pos1", minePos1);
        saveLoc(fresh, "mine-pos2", minePos2);

        for (Map.Entry<String, Boolean> e : flags.entrySet()) {
            fresh.set("flags." + e.getKey(), e.getValue());
        }

        for (Map.Entry<UUID, Integer> entry : blocksRequired.entrySet()) {
            UUID u = entry.getKey();
            fresh.set("labor." + u + ".required", entry.getValue());
            fresh.set("labor." + u + ".mined",    blocksMined.getOrDefault(u, 0));
        }

        this.jailConfig = fresh;
        try { jailConfig.save(file); } catch (IOException ignored) {}
    }

    private Location parseLoc(String path) {
        World world = Bukkit.getWorld(jailConfig.getString(path + ".world", "world"));
        return new Location(world,
                jailConfig.getDouble(path + ".x"), jailConfig.getDouble(path + ".y"),
                jailConfig.getDouble(path + ".z"),
                (float) jailConfig.getDouble(path + ".yaw",   0),
                (float) jailConfig.getDouble(path + ".pitch", 0));
    }

    private void saveLoc(YamlConfiguration cfg, String path, Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        cfg.set(path + ".world", loc.getWorld().getName());
        cfg.set(path + ".x",     loc.getX());
        cfg.set(path + ".y",     loc.getY());
        cfg.set(path + ".z",     loc.getZ());
        cfg.set(path + ".yaw",   loc.getYaw());
        cfg.set(path + ".pitch", loc.getPitch());
    }

    // ─────────────────────────────────────────────
    // REGEN BLOCK TRACKING
    // ─────────────────────────────────────────────

    public void addRegeneratingBlock(Location loc, Material original)   { regeneratingBlocks.put(loc, original); }
    public void removeRegeneratingBlock(Location loc)                    { regeneratingBlocks.remove(loc); }
    public void restoreAllBlocks() {
        for (Map.Entry<Location, Material> e : regeneratingBlocks.entrySet()) {
            e.getKey().getBlock().setType(e.getValue());
        }
        regeneratingBlocks.clear();
    }

    // ─────────────────────────────────────────────
    // GETTERS / SETTERS
    // ─────────────────────────────────────────────

    public List<String>  getWhitelistedCommands()           { return whitelistedCommands; }
    public boolean       getGlobalFlag(String f)            { return flags.getOrDefault(f, false); }
    public void          setGlobalFlag(String f, boolean v) { flags.put(f, v); saveData(); }
    public Location      getJailLocation()                  { return jailLocation; }
    public void          setJailLocation(Location loc)      { this.jailLocation = loc; saveData(); }
    public void          setMinePos1(Location loc)          { this.minePos1 = loc; saveData(); }
    public void          setMinePos2(Location loc)          { this.minePos2 = loc; saveData(); }
    public int           getRequiredCredits(UUID u)         { return blocksRequired.getOrDefault(u, 0); }
    public int           getBlocksMined(UUID u)             { return blocksMined.getOrDefault(u, 0); }
}
