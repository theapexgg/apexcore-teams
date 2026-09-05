package gg.theapex.core.events;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Clan;
import gg.theapex.core.hooks.NametagHook;
import gg.theapex.core.managers.EventManager;
import gg.theapex.core.utils.ActionBar;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.DeathRespawnUtil;
import gg.theapex.core.utils.TitleUtils;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Keep-away minigame: hold the Relic to score. OITC-style respawns.
 */
public class RelicEvent extends GameEvent implements Listener {

    private static final String NBT_KEY = "apex_relic";
    private static final int DEFAULT_TARGET_SECONDS = 45;
    private static final int DEFAULT_DURATION_SECONDS = 240;
    private static final int DEFAULT_PICKUP_DELAY_TICKS = 40;
    private static final int DEFAULT_RETURN_SECONDS = 12;
    private static final int DEFAULT_COUNTDOWN_SECONDS = 5;

    private final List<UUID> alivePlayers = new ArrayList<UUID>();
    private final List<Location> spawnPoints = new ArrayList<Location>();
    private final Map<UUID, Integer> holdSeconds = new HashMap<UUID, Integer>();
    private final Map<UUID, List<BukkitTask>> pendingRespawnTasks = new HashMap<UUID, List<BukkitTask>>();

    private Location relicBase;
    private UUID holderId;
    private Item groundItem;
    private Location groundHover;
    private ArmorStand hologramTitle;
    private ArmorStand hologramSub;
    private BukkitTask tickTask;
    private BukkitTask returnTask;
    private BukkitTask countdownTask;
    private BukkitTask visualTask;
    private boolean ended = false;
    private boolean gracePeriod = false;
    private int timeLeft;
    private final int targetSeconds;
    private final int pickupDelayTicks;
    private final int returnSeconds;
    private final int slownessAmplifier;
    private final int countdownSeconds;

    public RelicEvent(ApexCore plugin, EventManager manager, String mapName) {
        super(plugin, manager);
        this.mapName = mapName;
        for (int i = 1; i <= 4; i++) {
            Location loc = manager.getLocation("relic", mapName, "L" + i);
            if (loc != null) spawnPoints.add(loc);
        }
        this.relicBase = manager.getLocation("relic", mapName, "relic");
        if (this.relicBase == null) {
            this.relicBase = midpoint(spawnPoints);
        }
        this.targetSeconds = Math.max(10, plugin.getConfig().getInt("events.relic.target-seconds", DEFAULT_TARGET_SECONDS));
        this.timeLeft = Math.max(30, plugin.getConfig().getInt("events.relic.duration-seconds", DEFAULT_DURATION_SECONDS));
        this.pickupDelayTicks = Math.max(0, plugin.getConfig().getInt("events.relic.pickup-delay-ticks", DEFAULT_PICKUP_DELAY_TICKS));
        this.returnSeconds = Math.max(3, plugin.getConfig().getInt("events.relic.return-seconds", DEFAULT_RETURN_SECONDS));
        this.slownessAmplifier = Math.max(0, plugin.getConfig().getInt("events.relic.slowness-amplifier", 0));
        this.countdownSeconds = Math.max(0, plugin.getConfig().getInt("events.relic.countdown-seconds", DEFAULT_COUNTDOWN_SECONDS));
    }

    @Override
    public String getName() {
        return "Relic";
    }

    @Override
    public boolean useSpectatorRespawnOnDeath() {
        return false;
    }

    @Override
    public Location getInGameRespawnLocation(Player p) {
        if (spawnPoints.isEmpty()) return null;
        return spawnPoints.get(ThreadLocalRandom.current().nextInt(spawnPoints.size())).clone();
    }

    @Override
    public void onStart() {
        Set<UUID> lobbyPlayers = manager.getPlayers();
        if (lobbyPlayers.size() < 2 || spawnPoints.isEmpty() || relicBase == null) {
            manager.endEvent("Setup error: Not enough players or Relic spawns.");
            return;
        }

        Bukkit.getPluginManager().registerEvents(this, plugin);
        ended = false;
        gracePeriod = countdownSeconds > 0;
        alivePlayers.addAll(lobbyPlayers);
        holdSeconds.clear();
        holderId = null;

        List<Player> validPlayers = new ArrayList<Player>();
        for (UUID uuid : lobbyPlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) validPlayers.add(p);
        }
        Collections.shuffle(validPlayers);
        List<Location> shuffledSpawns = new ArrayList<Location>(spawnPoints);
        Collections.shuffle(shuffledSpawns);

        for (int i = 0; i < validPlayers.size(); i++) {
            Player p = validPlayers.get(i);
            p.setGameMode(GameMode.SURVIVAL);
            p.setHealth(20.0);
            p.setFoodLevel(20);
            p.setFireTicks(0);
            giveKit(p);
            p.teleport(shuffledSpawns.get(i % shuffledSpawns.size()));
        }

        spawnHolograms(hoverAt(relicBase));
        startVisualTask();

        if (gracePeriod) {
            manager.broadcast("&6&lRELIC &8» &7Hold the Relic to score. First to &e" + targetSeconds + "s &7wins.");
            startCountdown();
        } else {
            beginMatch();
        }
    }

    @Override
    public void onStop() {
        ended = true;
        gracePeriod = false;
        HandlerList.unregisterAll(this);
        if (tickTask != null) tickTask.cancel();
        if (countdownTask != null) countdownTask.cancel();
        if (visualTask != null) visualTask.cancel();
        cancelReturnTask();
        cancelPendingRespawns();
        removeGroundItem();
        removeHolograms();
        UUID wasHolder = holderId;
        holderId = null;
        refreshNametag(wasHolder);
        for (UUID uuid : new ArrayList<UUID>(alivePlayers)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                stripRelic(p);
                p.removePotionEffect(PotionEffectType.SLOW);
            }
        }
        alivePlayers.clear();
        holdSeconds.clear();
    }

    @Override
    public void onPlayerQuit(Player p) {
        removePlayer(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        removePlayer(e.getPlayer());
    }

    private void removePlayer(Player p) {
        UUID uuid = p.getUniqueId();
        cancelPendingRespawns(uuid);
        if (!alivePlayers.contains(uuid)) return;
        if (uuid.equals(holderId)) {
            dropRelicFromHolder(p.getLocation(), true);
        }
        stripRelic(p);
        p.removePotionEffect(PotionEffectType.SLOW);
        alivePlayers.remove(uuid);
        checkLastStanding();
    }

    private void startCountdown() {
        if (countdownTask != null) countdownTask.cancel();
        countdownTask = new BukkitRunnable() {
            int count = countdownSeconds;

            @Override
            public void run() {
                if (!manager.isEventRunning() || ended) {
                    cancel();
                    return;
                }
                if (count <= 0) {
                    cancel();
                    beginMatch();
                    return;
                }
                String col = count == 1 ? "&c" : count == 2 ? "&6" : "&e";
                sendTitleToAlive(col + "&l" + count, "&7Grab the Relic");
                playSound(Sound.NOTE_PLING, count == 1 ? 1.6F : 1.2F);
                sendActionBars();
                count--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void beginMatch() {
        if (ended || !manager.isEventRunning()) return;
        gracePeriod = false;
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        spawnRelicAt(relicBase, 20);
        sendTitleToAlive("&a&lGO!", "&7Hold it to score");
        playSound(Sound.ENDERDRAGON_GROWL, 1.0F);
        manager.broadcast("&6&lRELIC &8» &aGO! &7Hold the Relic. First to &e" + targetSeconds
                + "s &7wins. Kill the holder to steal it.");

        if (tickTask != null) tickTask.cancel();
        this.tickTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!manager.isEventRunning() || ended) {
                    cancel();
                    return;
                }
                tickMatch();
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void startVisualTask() {
        if (visualTask != null) visualTask.cancel();
        this.visualTask = new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                if (!manager.isEventRunning() || ended) {
                    cancel();
                    return;
                }
                pinGroundItem();
                tick++;
                if (tick % 5 != 0) return;
                updateHolograms();
                updateCompasses();
                playAmbientEffects();
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void tickMatch() {
        if (gracePeriod) {
            sendActionBars();
            return;
        }
        if (holderId != null) {
            Player holder = Bukkit.getPlayer(holderId);
            if (holder == null || !holder.isOnline() || !alivePlayers.contains(holderId) || !hasRelic(holder)) {
                Location dropAt = holder != null ? holder.getLocation() : relicBase;
                dropRelicFromHolder(dropAt, true);
            } else {
                int score = holdSeconds.containsKey(holderId) ? holdSeconds.get(holderId) + 1 : 1;
                holdSeconds.put(holderId, Integer.valueOf(score));
                applyCarrierState(holder);
                if (score >= targetSeconds) {
                    endGame(holder.getName() + " Wins!");
                    return;
                }
            }
        } else if (groundItem == null || !groundItem.isValid()) {
            spawnRelicAt(relicBase, 10);
        }

        sendActionBars();

        if (timeLeft <= 0) {
            endGame("Time Limit");
            return;
        }
        timeLeft--;
    }

    private void sendActionBars() {
        String clock = formatTime(timeLeft);
        for (UUID uuid : new ArrayList<UUID>(alivePlayers)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            int mine = holdSeconds.containsKey(uuid) ? holdSeconds.get(uuid).intValue() : 0;
            String bar;
            if (gracePeriod || holderId == null) {
                bar = "&6&lRELIC &8» &eGrab the Relic &8· &7you &f" + mine + "s &8· &e" + clock;
            } else if (holderId.equals(uuid)) {
                bar = "&6&lRELIC &8» &eyou &f" + mine + "s &7/ &e" + targetSeconds + "s &8· &e" + clock;
            } else {
                Player hp = Bukkit.getPlayer(holderId);
                String holderName = hp != null ? hp.getName() : "???";
                int holderScore = holdSeconds.containsKey(holderId) ? holdSeconds.get(holderId).intValue() : 0;
                bar = "&6&lRELIC &8» &e" + holderName + " &f" + holderScore + "s &8· &ckill them"
                        + " &8· &7you &f" + mine + "s &8· &e" + clock;
            }
            ActionBar.send(p, ChatUtil.color(bar));
        }
    }

    /**
     * GameListener cancels all event pickups (except LMS). Relic must still
     * claim the star, so this runs even when the event is already cancelled.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPickup(PlayerPickupItemEvent e) {
        if (e.getItem() == null || !isRelicStack(e.getItem().getItemStack())) return;
        Player p = e.getPlayer();
        if (!alivePlayers.contains(p.getUniqueId()) || ended || gracePeriod) {
            e.setCancelled(true);
            return;
        }
        if (holderId != null && !holderId.equals(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        e.getItem().remove();
        claimRelic(p);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent e) {
        if (!alivePlayers.contains(e.getPlayer().getUniqueId())) return;
        if (isRelicStack(e.getItemDrop().getItemStack())) {
            e.setCancelled(true);
            e.getPlayer().updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        if (!alivePlayers.contains(p.getUniqueId())) return;
        ItemStack current = e.getCurrentItem();
        ItemStack cursor = e.getCursor();
        boolean relic = isRelicStack(current) || isRelicStack(cursor);
        if (!relic) return;
        InventoryType type = e.getInventory().getType();
        if (type != InventoryType.CRAFTING && type != InventoryType.PLAYER) {
            e.setCancelled(true);
            p.updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!alivePlayers.contains(p.getUniqueId())) return;
        ItemStack hand = p.getItemInHand();
        if (hand != null && hand.getType() == Material.ENDER_PEARL) {
            e.setCancelled(true);
            p.updateInventory();
            p.sendMessage(ChatUtil.color("&6&lRELIC &8» &7No pearls in Relic."));
            return;
        }
        if (isRelicStack(hand) && e.getClickedBlock() != null) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        Player attacker = resolveAttacker(e);
        boolean victimAlive = alivePlayers.contains(victim.getUniqueId());
        boolean attackerAlive = attacker != null && alivePlayers.contains(attacker.getUniqueId());
        if (victimAlive || attackerAlive) {
            if (!victimAlive || !attackerAlive) {
                e.setCancelled(true);
                return;
            }
        }
        if (victimAlive && gracePeriod) {
            e.setCancelled(true);
        }
    }

    private Player resolveAttacker(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player) return (Player) e.getDamager();
        if (e.getDamager() instanceof Projectile) {
            ProjectileSource src = ((Projectile) e.getDamager()).getShooter();
            if (src instanceof Player) return (Player) src;
        }
        return null;
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        if (!alivePlayers.contains(victim.getUniqueId())) return;

        e.setDeathMessage(null);
        e.setKeepInventory(true);
        e.getDrops().clear();
        e.setDroppedExp(0);

        if (victim.getUniqueId().equals(holderId)) {
            dropRelicFromHolder(victim.getLocation(), true);
        }
        stripRelic(victim);
        victim.removePotionEffect(PotionEffectType.SLOW);

        final UUID victimId = victim.getUniqueId();
        BukkitTask outer = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (ended || !manager.isEventRunning()) return;
                Player p = Bukkit.getPlayer(victimId);
                if (p == null || !p.isOnline()) return;
                p.spigot().respawn();
                BukkitTask inner = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
                    @Override
                    public void run() {
                        if (ended || !manager.isEventRunning()) return;
                        Player p2 = Bukkit.getPlayer(victimId);
                        if (p2 == null || !alivePlayers.contains(victimId)) return;
                        if (!manager.isPlayerInEvent(p2)) return;
                        p2.setGameMode(GameMode.SURVIVAL);
                        p2.teleport(spawnPoints.get(ThreadLocalRandom.current().nextInt(spawnPoints.size())));
                        giveKit(p2);
                    }
                }, 2L);
                trackRespawnTask(victimId, inner);
            }
        }, (long) DeathRespawnUtil.getOitcAutoRespawnDelayTicks(plugin));
        trackRespawnTask(victimId, outer);
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (manager.isPlayerInEvent(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (manager.isPlayerInEvent(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onStandDamage(EntityDamageEvent e) {
        if (isHologramStand(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onStandManipulate(PlayerArmorStandManipulateEvent e) {
        if (isHologramStand(e.getRightClicked())) e.setCancelled(true);
    }

    private void claimRelic(Player p) {
        if (p == null || !p.isOnline()) return;
        boolean alreadyHolder = p.getUniqueId().equals(holderId);
        cancelReturnTask();
        removeGroundItem();
        removeHolograms();
        UUID previous = holderId;
        holderId = p.getUniqueId();
        if (!hasRelic(p)) {
            giveRelicItem(p);
        }
        applyCarrierFx(p);
        if (alreadyHolder) return;
        refreshNametag(previous);
        refreshNametag(holderId);
        manager.broadcast("&6&lRELIC &8» &e" + p.getName() + " &7has the Relic.");
        p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1f, 1.4f);
        sendClaimTitles(p);
    }

    private void sendClaimTitles(Player holder) {
        String name = holder.getName();
        for (UUID uuid : new ArrayList<UUID>(alivePlayers)) {
            Player pl = Bukkit.getPlayer(uuid);
            if (pl == null || !pl.isOnline()) continue;
            if (uuid.equals(holder.getUniqueId())) {
                TitleUtils.sendTitle(pl, "&6YOU HAVE THE RELIC", "&7Hold to " + targetSeconds + "s", 5, 35, 8);
            } else {
                TitleUtils.sendTitle(pl, "&e" + name, "&7has the Relic - kill them", 5, 35, 8);
            }
        }
    }

    private void applyCarrierState(Player p) {
        applyCarrierFx(p);
        if (!hasRelic(p)) {
            giveRelicItem(p);
        }
    }

    private void applyCarrierFx(Player p) {
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 40, slownessAmplifier, false, true), true);
        ItemStack helm = p.getInventory().getHelmet();
        if (helm == null || helm.getType() != Material.GOLD_HELMET) {
            p.getInventory().setHelmet(new ItemStack(Material.GOLD_HELMET));
        }
    }

    private void dropRelicFromHolder(Location at, boolean delayedPickup) {
        Player holder = holderId != null ? Bukkit.getPlayer(holderId) : null;
        UUID previous = holderId;
        if (holder != null) {
            stripRelic(holder);
            holder.removePotionEffect(PotionEffectType.SLOW);
            ItemStack helm = holder.getInventory().getHelmet();
            if (helm != null && helm.getType() == Material.GOLD_HELMET) {
                holder.getInventory().setHelmet(null);
            }
        }
        holderId = null;
        refreshNametag(previous);
        spawnRelicAt(at != null ? at : relicBase, delayedPickup ? pickupDelayTicks : 10);
        scheduleReturn();
    }

    private void spawnRelicAt(Location loc, int pickupDelay) {
        removeGroundItem();
        if (loc == null || loc.getWorld() == null) return;
        groundHover = hoverAt(loc);
        Item dropped = loc.getWorld().dropItem(groundHover, createRelicItem());
        dropped.setPickupDelay(pickupDelay);
        dropped.setVelocity(new Vector(0, 0, 0));
        dropped.setCustomName(ChatUtil.color("&6&lRelic"));
        dropped.setCustomNameVisible(false);
        groundItem = dropped;
        spawnHolograms(groundHover);
    }

    private void pinGroundItem() {
        if (groundItem == null || !groundItem.isValid() || groundHover == null) return;
        groundItem.setTicksLived(1);
        groundItem.teleport(groundHover);
        groundItem.setVelocity(new Vector(0, 0, 0));
    }

    private void spawnHolograms(Location hover) {
        if (hover == null || hover.getWorld() == null) return;
        if (isStandValid(hologramTitle) && isStandValid(hologramSub)) {
            teleportHolograms(hover);
            return;
        }
        removeHolograms();
        hologramTitle = spawnHologramLine(hover.clone().add(0.0D, 1.40D, 0.0D), "&6&lRelic", true);
        hologramSub = spawnHologramLine(hover.clone().add(0.0D, 1.15D, 0.0D), "&7Hold this item", false);
    }

    private ArmorStand spawnHologramLine(Location loc, String name, boolean trophy) {
        ArmorStand stand = loc.getWorld().spawn(loc, ArmorStand.class);
        stand.setVisible(false);
        stand.setGravity(false);
        stand.setBasePlate(false);
        stand.setArms(false);
        stand.setMarker(true);
        stand.setSmall(false);
        stand.setRemoveWhenFarAway(false);
        stand.setCanPickupItems(false);
        stand.setCustomName(ChatUtil.color(name));
        stand.setCustomNameVisible(true);
        if (trophy) {
            stand.setHelmet(new ItemStack(Material.NETHER_STAR));
        }
        return stand;
    }

    private void teleportHolograms(Location hover) {
        if (hover == null) return;
        if (isStandValid(hologramTitle)) {
            hologramTitle.teleport(hover.clone().add(0.0D, 1.40D, 0.0D));
        }
        if (isStandValid(hologramSub)) {
            hologramSub.teleport(hover.clone().add(0.0D, 1.15D, 0.0D));
        }
    }

    private void updateHolograms() {
        if (holderId != null) {
            removeHolograms();
            return;
        }
        Location hover = groundHover != null ? groundHover : hoverAt(relicBase);
        if (groundItem != null && groundItem.isValid()) {
            hover = groundHover != null ? groundHover : hoverAt(groundItem.getLocation());
        }
        spawnHolograms(hover);
    }

    private void removeHolograms() {
        if (hologramTitle != null) {
            hologramTitle.remove();
            hologramTitle = null;
        }
        if (hologramSub != null) {
            hologramSub.remove();
            hologramSub = null;
        }
    }

    private boolean isHologramStand(Entity entity) {
        if (!(entity instanceof ArmorStand)) return false;
        return entity.equals(hologramTitle) || entity.equals(hologramSub);
    }

    private static boolean isStandValid(ArmorStand stand) {
        return stand != null && stand.isValid();
    }

    private void playAmbientEffects() {
        if (holderId != null) {
            Player holder = Bukkit.getPlayer(holderId);
            if (holder == null || !holder.isOnline()) return;
            Location loc = holder.getLocation().add(0.0D, 0.2D, 0.0D);
            World world = loc.getWorld();
            if (world == null) return;
            world.spigot().playEffect(loc, Effect.WITCH_MAGIC, 0, 0, 0.25f, 0.45f, 0.25f, 0.04f, 6, 28);
            world.spigot().playEffect(loc, Effect.FIREWORKS_SPARK, 0, 0, 0.15f, 0.3f, 0.15f, 0.02f, 3, 28);
            return;
        }
        Location hover = groundHover != null ? groundHover : hoverAt(relicBase);
        if (hover == null || hover.getWorld() == null) return;
        World world = hover.getWorld();
        for (int i = 0; i < 4; i++) {
            Location spark = hover.clone().add(0.0D, i * 0.35D, 0.0D);
            world.spigot().playEffect(spark, Effect.FIREWORKS_SPARK, 0, 0, 0.08f, 0.12f, 0.08f, 0.01f, 2, 28);
        }
    }

    private void updateCompasses() {
        Location target;
        if (holderId != null) {
            Player holder = Bukkit.getPlayer(holderId);
            target = holder != null ? holder.getLocation() : hoverAt(relicBase);
        } else if (groundItem != null && groundItem.isValid()) {
            target = groundItem.getLocation();
        } else {
            target = hoverAt(relicBase);
        }
        if (target == null) return;
        for (UUID uuid : new ArrayList<UUID>(alivePlayers)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            p.setCompassTarget(target);
        }
    }

    private void scheduleReturn() {
        cancelReturnTask();
        returnTask = Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (ended || holderId != null) return;
                spawnRelicAt(relicBase, 10);
                manager.broadcast("&6&lRELIC &8» &7The Relic returned to mid.");
                sendTitleToAlive("&6&lRELIC", "&7Returned to mid");
            }
        }, returnSeconds * 20L);
    }

    private void cancelReturnTask() {
        if (returnTask != null) {
            returnTask.cancel();
            returnTask = null;
        }
    }

    private void removeGroundItem() {
        if (groundItem != null && groundItem.isValid()) {
            groundItem.remove();
        }
        groundItem = null;
        groundHover = null;
    }

    private void checkLastStanding() {
        if (ended || !manager.isEventRunning()) return;
        if (alivePlayers.size() == 0) {
            endGame("Draw");
            return;
        }
        if (alivePlayers.size() == 1) {
            Player last = Bukkit.getPlayer(alivePlayers.get(0));
            endGame(last != null ? last.getName() + " Last Standing!" : "Last Standing");
        }
    }

    private void endGame(String reason) {
        if (ended) return;
        ended = true;

        UUID winnerId = winnerByHold();
        if (winnerId == null && alivePlayers.size() == 1) {
            winnerId = alivePlayers.get(0);
        }
        Player winner = winnerId != null ? Bukkit.getPlayer(winnerId) : null;
        if (winner != null) {
            int held = holdSeconds.containsKey(winnerId) ? holdSeconds.get(winnerId).intValue() : 0;
            plugin.getStatsManager().addStat(winner.getUniqueId(), "wins", 1);
            plugin.getStatsManager().addStat(winner.getUniqueId(), "relic_wins", 1);
            EventManager.MinigameWinReward reward = manager.giveToken(winner, 1);
            manager.announceMinigameWinner(
                    "&6&l★ RELIC WINNER ★",
                    "&f" + winner.getName() + " &7held the Relic for &e" + held + "s&7!",
                    1, reward);
        }

        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                manager.endEvent(reason);
            }
        }, 3L);
    }

    private UUID winnerByHold() {
        UUID best = null;
        int bestScore = -1;
        for (Map.Entry<UUID, Integer> entry : holdSeconds.entrySet()) {
            int score = entry.getValue().intValue();
            if (score > bestScore) {
                bestScore = score;
                best = entry.getKey();
            } else if (score == bestScore && entry.getKey().equals(holderId)) {
                best = entry.getKey();
            }
        }
        if (bestScore <= 0 && holderId != null) return holderId;
        return bestScore > 0 ? best : holderId;
    }

    private void giveKit(Player p) {
        if (p == null || !p.isOnline()) return;
        if (ended || !manager.isPlayerInEvent(p)) return;
        EventKits.applyRelicKit(p);
        p.setHealth(20.0);
        p.removePotionEffect(PotionEffectType.SLOW);
        Location target = relicBase;
        if (target != null) p.setCompassTarget(target);
    }

    private void sendTitleToAlive(String title, String subtitle) {
        for (UUID uuid : alivePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            TitleUtils.sendTitle(p, title, subtitle, 2, 18, 4);
        }
    }

    private void playSound(Sound sound, float pitch) {
        for (UUID uuid : alivePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.playSound(p.getLocation(), sound, 0.8F, pitch);
        }
    }

    private void refreshNametag(UUID uuid) {
        if (uuid == null) return;
        Player p = Bukkit.getPlayer(uuid);
        if (p == null || !p.isOnline()) return;
        Clan clan = plugin.getClanManager() != null ? plugin.getClanManager().getClanByPlayer(p) : null;
        NametagHook.update(p, clan);
    }

    public static ItemStack createRelicItem() {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6&lRelic"));
        List<String> lore = new ArrayList<String>();
        lore.add(ChatUtil.color("&7Hold this to score."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        NBTItem nbt = new NBTItem(item);
        nbt.setBoolean(NBT_KEY, true);
        return nbt.getItem();
    }

    public static boolean isRelicStack(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey(NBT_KEY)) return true;
        } catch (Throwable ignored) {
        }
        if (item.getType() != Material.NETHER_STAR) return false;
        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return false;
        return ChatUtil.color("&6&lRelic").equals(item.getItemMeta().getDisplayName());
    }

    public static void stripRelic(Player p) {
        if (p == null) return;
        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            if (isRelicStack(contents[i])) {
                p.getInventory().setItem(i, null);
            }
        }
        ItemStack[] armor = p.getInventory().getArmorContents();
        for (int i = 0; i < armor.length; i++) {
            if (isRelicStack(armor[i])) {
                armor[i] = null;
            }
        }
        p.getInventory().setArmorContents(armor);
        if (isRelicStack(p.getItemOnCursor())) {
            p.setItemOnCursor(null);
        }
        p.updateInventory();
    }

    private void giveRelicItem(Player p) {
        if (p == null || hasRelic(p)) return;
        ItemStack relic = createRelicItem();
        int empty = p.getInventory().firstEmpty();
        if (empty >= 0) {
            p.getInventory().setItem(empty, relic);
            p.updateInventory();
            return;
        }
        ItemStack displaced = p.getInventory().getItem(8);
        p.getInventory().setItem(8, relic);
        p.updateInventory();
        if (displaced != null && displaced.getType() != Material.AIR && !isRelicStack(displaced)
                && p.getWorld() != null) {
            p.getWorld().dropItemNaturally(p.getLocation(), displaced).setPickupDelay(20);
        }
    }

    private boolean hasRelic(Player p) {
        if (p == null) return false;
        for (ItemStack stack : p.getInventory().getContents()) {
            if (isRelicStack(stack)) return true;
        }
        return isRelicStack(p.getItemOnCursor());
    }

    public int getTargetSeconds() {
        return targetSeconds;
    }

    public int getTimeRemaining() {
        return Math.max(0, timeLeft);
    }

    public Map<UUID, Integer> getHoldSnapshot() {
        return new HashMap<UUID, Integer>(holdSeconds);
    }

    public UUID getHolderId() {
        return holderId;
    }

    public static boolean isHolder(Player player) {
        if (player == null) return false;
        ApexCore core = ApexCore.getInstance();
        if (core == null || core.getEventManager() == null) return false;
        EventManager em = core.getEventManager();
        if (!em.isEventRunning() || !(em.getCurrentEvent() instanceof RelicEvent)) return false;
        UUID holder = ((RelicEvent) em.getCurrentEvent()).getHolderId();
        return player.getUniqueId().equals(holder);
    }

    public static String formatTimeDisplay(int seconds) {
        return formatTime(seconds);
    }

    private static String formatTime(int seconds) {
        int minutes = seconds / 60;
        int remaining = Math.max(0, seconds % 60);
        if (minutes <= 0) return remaining + "s";
        if (remaining == 0) return minutes + "m";
        return String.format(Locale.US, "%dm %02ds", minutes, remaining);
    }

    private static Location hoverAt(Location at) {
        if (at == null) return null;
        Location loc = at.clone();
        loc.setX(Math.floor(loc.getX()) + 0.5D);
        loc.setZ(Math.floor(loc.getZ()) + 0.5D);
        loc.setY(at.getY() + 0.5D);
        loc.setYaw(0.0F);
        loc.setPitch(0.0F);
        return loc;
    }

    private static Location midpoint(List<Location> spawns) {
        if (spawns == null || spawns.isEmpty()) return null;
        double x = 0, y = 0, z = 0;
        int n = 0;
        org.bukkit.World world = null;
        for (Location loc : spawns) {
            if (loc == null || loc.getWorld() == null) continue;
            world = loc.getWorld();
            x += loc.getX();
            y += loc.getY();
            z += loc.getZ();
            n++;
        }
        if (n <= 0 || world == null) return null;
        return new Location(world, x / n, y / n, z / n);
    }

    private void cancelPendingRespawns() {
        for (UUID uuid : new ArrayList<UUID>(pendingRespawnTasks.keySet())) {
            cancelPendingRespawns(uuid);
        }
    }

    private void cancelPendingRespawns(UUID uuid) {
        List<BukkitTask> list = pendingRespawnTasks.remove(uuid);
        if (list == null) return;
        for (BukkitTask task : list) {
            if (task != null) task.cancel();
        }
    }

    private void trackRespawnTask(UUID uuid, BukkitTask task) {
        List<BukkitTask> list = pendingRespawnTasks.get(uuid);
        if (list == null) {
            list = new ArrayList<BukkitTask>();
            pendingRespawnTasks.put(uuid, list);
        }
        list.add(task);
    }
}
