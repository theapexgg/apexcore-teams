package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.util.SupplyDropLoot;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.VanillaXpUtil;
import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.FireworkEffect;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class SupplySignalManager {

    private final ApexCore plugin;
    private final Random random = new Random();
    private final Map<Location, UUID> lockedChests = new HashMap<>();
    private final Map<Location, String> airdropLootLabels = new HashMap<>();
    private final Map<Location, SupplyDropLoot.Rarity> signalRarity = new HashMap<>();
    private final Set<String> activeSupplyChestKeys = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private final Map<UUID, Long> punchCooldown = new ConcurrentHashMap<>();

    public SupplySignalManager(ApexCore plugin) {
        this.plugin = plugin;
    }

    private SupplyCacheManager manager() {
        return plugin.getSupplyCacheManager();
    }

    private SupplyCacheManager.SignalSettings settings() {
        SupplyCacheManager mgr = manager();
        if (mgr != null) return mgr.getSignalSettings();
        return new SupplyCacheManager.SignalSettings(25, 7, 120, 400L,
                Collections.singletonList("spawn"), 6, 8, true,
                Arrays.asList("item:diamond_piece:chestplate", "item:diamond_piece:leggings", "EXP_BOTTLE 8-12"));
    }

    public boolean isFlare(ItemStack item) {
        return item != null
                && item.getType() == Material.REDSTONE_TORCH_ON
                && item.hasItemMeta()
                && item.getItemMeta().hasDisplayName()
                && ChatColor.stripColor(item.getItemMeta().getDisplayName()).contains("Supply Signal");
    }

    public boolean startSignal(final Location loc, final Player owner) {
        final Location blockLoc = toBlockLocation(loc);
        final SupplyCacheManager.SignalSettings ss = settings();
        // Player-called signals stay quiet in chat. Fireworks / lightning / hologram still mark the drop.

        new BukkitRunnable() {
            int seconds = ss.getDropDelaySeconds();
            @Override
            public void run() {
                if (seconds % 10 == 0 || seconds <= 5) {
                    spawnFirework(blockLoc);
                    blockLoc.getWorld().playSound(blockLoc, Sound.NOTE_PLING, 2f, 2f);
                }
                if (seconds == 0) {
                    spawnCrate(blockLoc, owner);
                    cancel();
                }
                seconds--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
        return true;
    }

    private void spawnCrate(final Location loc, final Player owner) {
        final Location chestLoc = toBlockLocation(loc);
        final SupplyCacheManager.SignalSettings ss = settings();
        Block b = chestLoc.getBlock();
        b.setType(Material.CHEST);

        if (!(b.getState() instanceof Chest)) return;
        Chest chest = (Chest) b.getState();
        SupplyDropLoot.Rarity rarity = fillChest(chest.getInventory());
        chest.update();

        lockedChests.put(chestLoc, owner.getUniqueId());
        registerSupplyChest(chestLoc);
        signalRarity.put(chestLoc, rarity);
        createSupplyHologram(chestLoc, owner.getName(), ss.getOwnerLockSeconds(), rarity);

        chestLoc.getWorld().strikeLightningEffect(chestLoc);

        long lockTicks = ss.getOwnerLockSeconds() * 20L;
        if (lockTicks > 0) {
            new BukkitRunnable() {
                @Override public void run() {
                    lockedChests.remove(chestLoc);
                    updateSupplyHologram(chestLoc);
                }
            }.runTaskLater(plugin, lockTicks);
        }

        new BukkitRunnable() {
            @Override public void run() {
                lockedChests.remove(chestLoc);
                if (chestLoc.getBlock().getType() == Material.CHEST && chestLoc.getBlock().getState() instanceof Chest) {
                    Chest c = (Chest) chestLoc.getBlock().getState();
                    c.getInventory().clear();
                    chestLoc.getBlock().setType(Material.AIR);
                    chestLoc.getWorld().playEffect(chestLoc, Effect.SMOKE, 0);
                }
                unregisterSupplyChest(chestLoc);
                removeSupplyHologram(chestLoc);
            }
        }.runTaskLater(plugin, ss.getDespawnSeconds() * 20L);
    }

    private SupplyDropLoot.Rarity fillChest(Inventory inv) {
        SupplyCacheManager mgr = manager();
        if (mgr != null) {
            return mgr.fillSignalChest(inv, random);
        }
        return SupplyDropLoot.Rarity.COMMON;
    }

    private void createSupplyHologram(Location loc, String ownerName, int lockSeconds,
                                      SupplyDropLoot.Rarity rarity) {
        String id = holoId(loc);
        if (DHAPI.getHologram(id) != null) return;

        Location holoLoc = loc.clone().add(0.5, 2.5, 0.5);
        SupplyDropLoot.Rarity shown = rarity != null ? rarity : SupplyDropLoot.Rarity.COMMON;
        List<String> lines = Arrays.asList(
                "&6&lSupply Cache",
                shown.getColor() + "" + ChatColor.BOLD + shown.getDisplay().toUpperCase(),
                "&7By &f" + ownerName,
                "&e" + lockSeconds + "s &7first claim"
        );
        DHAPI.createHologram(id, holoLoc, true, lines);
    }

    private void updateSupplyHologram(Location loc) {
        String id = holoId(loc);
        Hologram holo = DHAPI.getHologram(id);
        if (holo == null) return;

        Location key = toBlockLocation(loc);
        if (airdropLootLabels.containsKey(key)) {
            String loot = airdropLootLabels.get(key);
            DHAPI.setHologramLines(holo, Arrays.asList(
                    "&6&lLocked Airdrop",
                    "&e" + loot,
                    "&aPunch to claim"
            ));
            return;
        }

        List<String> lines = Arrays.asList(
                "&6&lSupply Cache",
                rarityLine(signalRarity.get(key)),
                "&aPunch to claim"
        );
        DHAPI.setHologramLines(holo, lines);
    }

    public boolean isSupplyCacheChest(Location loc) {
        return activeSupplyChestKeys.contains(locKey(toBlockLocation(loc)));
    }

    public boolean tryClaimCache(Player player, Block block) {
        if (player == null || block == null || block.getType() != Material.CHEST) return false;
        Location loc = toBlockLocation(block.getLocation());
        if (!isSupplyCacheChest(loc)) return false;

        if (isChestLocked(loc, player)) {
            player.sendMessage(ChatUtil.color("&6&lAPEX &8» &cLocked &7— &f"
                    + getOwnerName(loc) + " &7has first claim."));
            return true;
        }

        long cooldown = settings().getPunchCooldownMs();
        long now = System.currentTimeMillis();
        Long last = punchCooldown.get(player.getUniqueId());
        if (last != null && now - last < cooldown) return true;
        punchCooldown.put(player.getUniqueId(), now);

        Chest chest = (Chest) block.getState();
        List<ItemStack> loot = new ArrayList<>();
        for (ItemStack item : chest.getInventory().getContents()) {
            if (item != null && item.getType() != Material.AIR) loot.add(item);
        }
        chest.getInventory().clear();
        chest.update(true);

        block.setType(Material.AIR);
        String presetLabel = airdropLootLabels.get(loc);
        lockedChests.remove(loc);
        unregisterSupplyChest(loc);
        removeSupplyHologram(loc);

        if (plugin.getCrateManager() != null) {
            loot = plugin.getCrateManager().separatePhysicalKeysFromLoot(player, loot);
        }

        SupplyCacheManager.notifyLuckyFromLoot(player, loot);
        for (ItemStack item : loot) {
            loc.getWorld().dropItemNaturally(loc.clone().add(0.5, 0.5, 0.5), item);
        }

        loc.getWorld().spigot().playEffect(loc.clone().add(0.5, 0.5, 0.5), Effect.EXPLOSION_HUGE, 0, 0, 0, 0, 0, 0.1f, 1, 30);
        loc.getWorld().spigot().playEffect(loc.clone().add(0.5, 0.5, 0.5), Effect.FIREWORKS_SPARK, 0, 0, 0.5f, 0.5f, 0.5f, 0.1f, 30, 30);
        loc.getWorld().playSound(loc, Sound.EXPLODE, 0.8f, 1.2f);
        loc.getWorld().playSound(loc, Sound.CHEST_OPEN, 1f, 0.5f);

        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
        if (presetLabel != null) {
            player.sendMessage(ChatUtil.color("&6&lAPEX &8» &e" + presetLabel
                    + " &7airdrop opened. Loot at your feet."));
        } else {
            player.sendMessage(ChatUtil.color("&&7Supply cache opened. Loot at your feet"));
        }
        VanillaXpUtil.awardRangeFromConfig(plugin, player,
                "vanilla-xp.envoy-claim-min", "vanilla-xp.envoy-claim-max");
        VanillaXpUtil.giveBottles(plugin, player, "supply-cache-claim");
        return true;
    }

    private void registerSupplyChest(Location loc) {
        activeSupplyChestKeys.add(locKey(toBlockLocation(loc)));
    }

    private void unregisterSupplyChest(Location loc) {
        activeSupplyChestKeys.remove(locKey(toBlockLocation(loc)));
    }

    private String locKey(Location loc) {
        return loc.getWorld().getName() + "_" + loc.getBlockX() + "_" + loc.getBlockY() + "_" + loc.getBlockZ();
    }

    private String rarityLine(SupplyDropLoot.Rarity rarity) {
        SupplyDropLoot.Rarity shown = rarity != null ? rarity : SupplyDropLoot.Rarity.COMMON;
        return shown.getColor() + "" + ChatColor.BOLD + shown.getDisplay().toUpperCase();
    }

    private void removeSupplyHologram(Location loc) {
        Location key = toBlockLocation(loc);
        airdropLootLabels.remove(key);
        signalRarity.remove(key);
        String id = holoId(loc);
        Hologram holo = DHAPI.getHologram(id);
        if (holo != null) {
            holo.delete();
        }
    }

    private String holoId(Location loc) {
        return "supply_" + loc.getBlockX() + "_" + loc.getBlockY() + "_" + loc.getBlockZ();
    }

    public boolean isChestLocked(Location chestLoc, Player player) {
        UUID ownerId = lockedChests.get(toBlockLocation(chestLoc));
        return ownerId != null && !ownerId.equals(player.getUniqueId());
    }

    public String getOwnerName(Location chestLoc) {
        UUID ownerId = lockedChests.get(toBlockLocation(chestLoc));
        if (ownerId == null) return "FREE";
        if (AIRDROP_LOCK.equals(ownerId)) return "Locked";
        Player owner = Bukkit.getPlayer(ownerId);
        return owner != null ? owner.getName() : "UNKNOWN";
    }

    /** Global lock for scheduled locked airdrops (no owner first-claim). */
    private static final UUID AIRDROP_LOCK =
            UUID.fromString("00000000-0000-0000-0000-000000000001");

    public void spawnLockedAirdropChest(Location loc, int lockSeconds) {
        spawnLockedAirdropChest(loc, lockSeconds, null);
    }

    public void spawnLockedAirdropChest(Location loc, int lockSeconds, String lootDisplay) {
        Location chestLoc = toBlockLocation(loc);
        lockedChests.put(chestLoc, AIRDROP_LOCK);
        registerSupplyChest(chestLoc);
        String label = lootDisplay != null && !lootDisplay.isEmpty() ? lootDisplay : "Airdrop";
        airdropLootLabels.put(chestLoc, label);

        Location holoLoc = chestLoc.clone().add(0.5, 2.5, 0.5);
        String id = holoId(chestLoc);
        if (DHAPI.getHologram(id) == null) {
            DHAPI.createHologram(id, holoLoc, true, Arrays.asList(
                    "&6&lLocked Airdrop",
                    "&e" + label,
                    "&cLocked &7— &e" + lockSeconds + "s"
            ));
        }

        chestLoc.getWorld().strikeLightningEffect(chestLoc);
        long lockTicks = Math.max(20L, lockSeconds * 20L);
        new BukkitRunnable() {
            @Override public void run() {
                lockedChests.remove(chestLoc);
                updateSupplyHologram(chestLoc);
            }
        }.runTaskLater(plugin, lockTicks);

        int despawn = Math.max(lockSeconds + 60,
                plugin.getConfig().getInt("locked-airdrop.despawn-seconds", 600));
        new BukkitRunnable() {
            @Override public void run() {
                lockedChests.remove(chestLoc);
                if (chestLoc.getBlock().getType() == Material.CHEST
                        && chestLoc.getBlock().getState() instanceof Chest) {
                    Chest c = (Chest) chestLoc.getBlock().getState();
                    c.getInventory().clear();
                    chestLoc.getBlock().setType(Material.AIR);
                }
                unregisterSupplyChest(chestLoc);
                removeSupplyHologram(chestLoc);
            }
        }.runTaskLater(plugin, despawn * 20L);
    }

    private Location toBlockLocation(Location loc) {
        return new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    private void spawnFirework(Location loc) {
        Firework fw = (Firework) loc.getWorld().spawnEntity(loc.clone().add(0.5, 1, 0.5), EntityType.FIREWORK);
        FireworkMeta fm = fw.getFireworkMeta();
        FireworkEffect effect = FireworkEffect.builder().withColor(Color.RED).with(FireworkEffect.Type.BALL_LARGE).build();
        fm.addEffect(effect);
        fm.setPower(1);
        fw.setFireworkMeta(fm);
    }
}
