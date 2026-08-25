package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import gg.theapex.core.commands.ReportCommand;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.managers.StaffItems;
import gg.theapex.core.managers.StaffManager;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.*;
import java.util.concurrent.TimeUnit;

public class StaffListener implements Listener {

    private final ApexCore    plugin;
    private final StaffManager staffManager;

    // Chat-input flow: UUID → pending target name (or "awaiting" for typed-name mode)
    private final Map<UUID, String>  awaitingJailTarget  = new HashMap<>();
    private final Map<UUID, UUID> awaitingEvidenceTarget = new HashMap<>();

    // Double-fire prevention: last interact timestamp per player
    private final Map<UUID, Long>    interactCooldown    = new HashMap<>();
    private static final long        INTERACT_COOLDOWN_MS = 250L;
    private final Map<UUID, Deque<Long>> swingSamples = new HashMap<>();
    private final Map<UUID, Deque<Long>> hitSamples = new HashMap<>();
    private final Map<UUID, Double> kbSamples = new HashMap<>();

    public StaffListener(ApexCore plugin) {
        this.plugin        = plugin;
        this.staffManager  = plugin.getStaffManager();
    }

    // ─────────────────────────────────────────────
    // INTERACT — Staff Item Right/Left Click
    // ─────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!staffManager.isInStaffMode(p)) return;

        // Always cancel block/item interaction in staff mode
        e.setCancelled(true);

        ItemStack hand = p.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) return;

        // Apex owns the styled hotbar actions even when Pool owns the
        // underlying staff-mode state. This keeps the custom item metadata
        // from breaking Pool's exact item comparisons.

        // Debounce double-fire
        long now = System.currentTimeMillis();
        Long last = interactCooldown.get(p.getUniqueId());
        if (last != null && (now - last) < INTERACT_COOLDOWN_MS) return;
        interactCooldown.put(p.getUniqueId(), now);

        boolean isRight = e.getAction() == Action.RIGHT_CLICK_AIR
                || e.getAction() == Action.RIGHT_CLICK_BLOCK;
        /*
         * Apex hotbar behavior. Item similarity is used so ordinary books,
         * clocks, compasses and dyes can never trigger staff actions.
         */
        if (isRight && hand.isSimilar(StaffItems.RANDOM_TP.build())) {
            if (!staffManager.teleportToRandomPlayer(p)) {
                p.sendMessage(ChatUtil.color("&cThere are no players found."));
            }
            return;
        }

        if (isRight && (hand.isSimilar(StaffItems.VANISH_ON.build())
                || hand.isSimilar(StaffItems.VANISH_OFF.build()))) {
            staffManager.toggleVanish(p);
            return;
        }

        if (isRight && hand.isSimilar(StaffItems.STAFF_MENU.build())) {
            openStaffMenuGUI(p);
            return;
        }

        if (hand.isSimilar(StaffItems.ZOOM.build())
                || hand.isSimilar(StaffItems.INVENTORY_VIEWER.build())
                || hand.isSimilar(StaffItems.FREEZE.build())
                || hand.isSimilar(StaffItems.BETTER_VIEW.build())) {
            return;
        }

        // No legacy Apex hotbar actions remain.
    }

    // ─────────────────────────────────────────────
    // HIT — Freeze Stick, Jail Stick, Inspect
    // ─────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player)) return;
        Player staff = (Player) e.getDamager();
        if (!staffManager.isInStaffMode(staff)) return;

        // Pool staff cannot damage players; tools are activated by right-click.
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPoolStylePlayerInteract(PlayerInteractAtEntityEvent e) {
        Player staff = e.getPlayer();
        if (!staffManager.isInStaffMode(staff)) return;
        if (!(e.getRightClicked() instanceof Player)) return;

        Player target = (Player) e.getRightClicked();
        ItemStack hand = staff.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) return;

        if (hand.isSimilar(StaffItems.FREEZE.build())) {
            e.setCancelled(true);
            if (staffManager.isFrozen(target)) {
                staffManager.unfreezePlayer(target, staff);
            } else {
                staffManager.freezePlayer(target, staff);
            }
            return;
        }

        if (hand.isSimilar(StaffItems.INVENTORY_VIEWER.build())) {
            e.setCancelled(true);
            openTargetInventoryView(staff, target);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPoolStyleItemHeld(PlayerItemHeldEvent e) {
        Player staff = e.getPlayer();
        if (!staffManager.isInStaffMode(staff)) return;

        ItemStack selected = staff.getInventory().getItem(e.getNewSlot());
        if (selected != null
                && selected.isSimilar(StaffItems.BETTER_VIEW.build())) {
            staff.addPotionEffect(new PotionEffect(
                    PotionEffectType.NIGHT_VISION,
                    Integer.MAX_VALUE, 255, false, false));
        } else {
            staff.removePotionEffect(PotionEffectType.NIGHT_VISION);
        }
    }

    // ─────────────────────────────────────────────
    // CHAT INTERCEPT — Jail confirm flow
    // ─────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();

        if (awaitingEvidenceTarget.containsKey(p.getUniqueId())) {
            e.setCancelled(true);
            String note = e.getMessage().trim();
            UUID targetUuid = awaitingEvidenceTarget.remove(p.getUniqueId());
            if (note.equalsIgnoreCase("cancel")) {
                p.sendMessage(ChatUtil.color("&cEvidence note cancelled."));
                return;
            }
            Player target = Bukkit.getPlayer(targetUuid);
            String targetName = target != null ? target.getName() : "Unknown";
            String staffMsg = ChatUtil.color("&8[&6EVIDENCE&8] &7" + p.getName() + " &f-> &e" + targetName + "&8: &f" + note);
            p.sendMessage(ChatUtil.color("&aEvidence note saved for &f" + targetName + "&a."));
            staffManager.broadcastToStaff(staffMsg, null);
            return;
        }

        if (!awaitingJailTarget.containsKey(p.getUniqueId())) return;

        e.setCancelled(true);
        String input  = e.getMessage().trim();
        String stored = awaitingJailTarget.get(p.getUniqueId());

        if (input.equalsIgnoreCase("cancel")) {
            awaitingJailTarget.remove(p.getUniqueId());
            p.sendMessage(ChatUtil.color("&cJail action cancelled."));
            return;
        }

        // Step 1: received player name
        if (stored.equals("awaiting")) {
            awaitingJailTarget.put(p.getUniqueId(), input);
            p.sendMessage(ChatUtil.color("&8[&c&lJAIL&8] &7Jail &f" + input + "&7? Type &aconfirm &7or &ccancel&7."));
            return;
        }

        // Step 2: received confirm
        if (input.equalsIgnoreCase("confirm")) {
            String targetName = stored;
            awaitingJailTarget.remove(p.getUniqueId());

            Bukkit.getScheduler().runTask(plugin, () -> {
                Player target = Bukkit.getPlayer(targetName);
                if (target == null) {
                    p.sendMessage(ChatUtil.color("&cPlayer &f" + targetName + " &cis not online."));
                    return;
                }
                plugin.getJailManager().jailPlayer(target.getUniqueId());
                p.sendMessage(ChatUtil.color("&a✔ Jailed &f" + targetName + "&a."));
                staffManager.broadcastToStaff(
                        ChatUtil.color("&8[&c&lJAIL&8] &7" + p.getName() + " &fjailed &7" + targetName), p);
            });
        }
    }

    // ─────────────────────────────────────────────
    // PROTECTION — no item drop, restricted inv click
    // ─────────────────────────────────────────────

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (staffManager.isInStaffMode(e.getPlayer())) e.setCancelled(true);
    }

    /**
     * Vanished or staff-mode players should never pick up items — otherwise
     * their presence becomes visible (items "teleporting" to invisible
     * players) or they pollute the inventory snapshot we took on enter.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(PlayerPickupItemEvent e) {
        Player p = e.getPlayer();
        if (staffManager.isInStaffMode(p) || staffManager.isVanished(p)) {
            e.setCancelled(true);
        }
    }

    /**
     * Block modification is never allowed while in staff mode. Prevents
     * accidental builds, greifs while ghost-fast-flying, and creative-mode
     * item pushes into the world.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (staffManager.isInStaffMode(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (staffManager.isInStaffMode(e.getPlayer())) e.setCancelled(true);
    }

    /**
     * Staff-mode players are invulnerable (fall, drown, void, cactus, fire,
     * etc.) and frozen players are invulnerable to PvP damage — otherwise a
     * staff investigating a cheater can be chain-killed while frozen.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        if (staffManager.isInStaffMode(victim) || staffManager.isFrozen(victim)) {
            e.setCancelled(true);
        }
    }

    /**
     * Block projectile-shooter cases where a staff-mode member would
     * otherwise deal damage (the existing {@link #onHit} only covers direct
     * melee). Also stops projectile damage against frozen victims.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPvpProjectile(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Projectile) {
            Projectile proj = (Projectile) e.getDamager();
            if (proj.getShooter() instanceof Player) {
                Player shooter = (Player) proj.getShooter();
                if (staffManager.isInStaffMode(shooter)) { e.setCancelled(true); return; }
            }
        }
        if (e.getEntity() instanceof Player) {
            Player victim = (Player) e.getEntity();
            if (staffManager.isFrozen(victim)) e.setCancelled(true);
        }
    }

    /**
     * Only cancel clicks inside the player's own hotbar/inventory while in staff mode.
     * Do NOT cancel when the player has a GUI open (top inventory = a chest/GUI).
     */
    @EventHandler
    public void onInvClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        if (!staffManager.isInStaffMode(p)) return;

        // If they have a custom GUI open (holder is one of ours), let the specific handlers deal with it
        if (e.getInventory().getHolder() instanceof TeleportHolder
                || e.getInventory().getHolder() instanceof AnticheatHolder
                || e.getInventory().getHolder() instanceof StaffMenuHolder
                || e.getInventory().getHolder() instanceof InspectHolder
                || e.getInventory().getHolder() instanceof InspectViewHolder
                || e.getInventory().getHolder() instanceof InspectPunishHolder
                || e.getInventory().getHolder() instanceof InspectWarnConfirmHolder
                || e.getInventory().getHolder() instanceof EventUtilityHolder
                || e.getInventory().getHolder() instanceof RollbackTargetHolder
                || e.getInventory().getHolder() instanceof CommandLogTargetHolder
                || e.getInventory().getHolder() instanceof PunishTargetHolder
                || e.getInventory().getHolder() instanceof PunishPresetHolder
                || e.getInventory().getHolder() instanceof TelemetryHolder) return;

        // Only cancel clicks in their own inventory (bottom inv)
        if (e.getClickedInventory() == p.getInventory()) e.setCancelled(true);
    }

    // ─────────────────────────────────────────────
    // FREEZE — movement + command lock
    // ─────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!staffManager.isFrozen(p)) return;

        if (e.getFrom().getBlockX() != e.getTo().getBlockX()
                || e.getFrom().getBlockY() != e.getTo().getBlockY()
                || e.getFrom().getBlockZ() != e.getTo().getBlockZ()) {
            e.setTo(e.getFrom());
            p.sendMessage(ChatUtil.color("&c&lFROZEN! &7Join Discord: &bdiscord.gg/theapex"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFrozenCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!staffManager.isFrozen(p)) return;
        String cmd = e.getMessage().toLowerCase();
        // Allow a small whitelist so the player can actually talk to staff
        // while frozen (msg/reply) and read onboarding info.
        boolean allowed = cmd.startsWith("/discord")
                || cmd.startsWith("/help")
                || cmd.startsWith("/helpop")
                || cmd.startsWith("/msg ")
                || cmd.startsWith("/m ")
                || cmd.startsWith("/tell ")
                || cmd.startsWith("/w ")
                || cmd.startsWith("/r ")
                || cmd.startsWith("/reply ");
        if (!allowed) {
            e.setCancelled(true);
            p.sendMessage(ChatUtil.color("&c&lFROZEN! &7Join Discord: &bdiscord.gg/theapex"));
        }
    }

    // ─────────────────────────────────────────────
    // JOIN / QUIT
    // ─────────────────────────────────────────────

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        staffManager.applyVanishToNewPlayer(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent e) {
        staffManager.handleQuit(e.getPlayer());
        awaitingJailTarget.remove(e.getPlayer().getUniqueId());
        awaitingEvidenceTarget.remove(e.getPlayer().getUniqueId());
        interactCooldown.remove(e.getPlayer().getUniqueId());
        swingSamples.remove(e.getPlayer().getUniqueId());
        hitSamples.remove(e.getPlayer().getUniqueId());
        kbSamples.remove(e.getPlayer().getUniqueId());
    }

    // ═══════════════════════════════════════════════════════════════
    // GUI: PLAYER TELEPORT
    // ═══════════════════════════════════════════════════════════════

    private void openPlayerTeleportGUI(Player staff) {
        List<Player> others = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers())
            if (!online.equals(staff)) others.add(online);

        if (others.isEmpty()) { staff.sendMessage(ChatUtil.color("&cNo players online.")); return; }

        int size = Math.min(54, (int) Math.ceil(others.size() / 9.0) * 9);
        Inventory inv = Bukkit.createInventory(new TeleportHolder(), Math.max(size, 9),
                ChatUtil.color("&8» Teleport to Player"));

        for (Player online : others) {
            ItemStack head = skull(online,
                    ChatUtil.color("&e" + online.getName()),
                    Arrays.asList(
                            ChatUtil.color("&7World: &f" + online.getWorld().getName()),
                            ChatUtil.color("&7Staff: " + (staffManager.isInStaffMode(online) ? "&aYes" : "&cNo")),
                            ChatUtil.color("&7Vanish: " + (staffManager.isVanished(online) ? "&aYes" : "&cNo")),
                            "",
                            ChatUtil.color("&eClick to teleport.")
                    ));
            inv.addItem(head);
        }
        staff.openInventory(inv);
    }

    @EventHandler
    public void onTeleportGUIClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof TeleportHolder)) return;
        e.setCancelled(true);
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() != Material.SKULL_ITEM) return;
        if (e.getCurrentItem().getItemMeta() == null) return;

        Player staff = (Player) e.getWhoClicked();
        String name  = ChatColor.stripColor(e.getCurrentItem().getItemMeta().getDisplayName());
        Player target = Bukkit.getPlayer(name);

        staff.closeInventory();
        if (target == null) { staff.sendMessage(ChatUtil.color("&cPlayer is no longer online.")); return; }
        staff.teleport(target.getLocation());
        staff.sendMessage(ChatUtil.color("&8[&e&lTP&8] &7Teleported to &f" + target.getName() + "&7."));
    }

    // ═══════════════════════════════════════════════════════════════
    // GUI: INSPECT INVENTORY (player picker)
    // ═══════════════════════════════════════════════════════════════

    private void openInspectGUI(Player staff) {
        List<Player> others = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers())
            if (!online.equals(staff)) others.add(online);

        if (others.isEmpty()) { staff.sendMessage(ChatUtil.color("&cNo players to inspect.")); return; }

        int size = Math.min(54, Math.max(9, (int) Math.ceil(others.size() / 9.0) * 9));
        Inventory inv = Bukkit.createInventory(new InspectHolder(), size,
                ChatUtil.color("&8» Inspect Player"));

        for (Player online : others) {
            inv.addItem(skull(online,
                    ChatUtil.color("&b" + online.getName()),
                    Arrays.asList("", ChatUtil.color("&eClick to inspect inventory."))));
        }
        staff.openInventory(inv);
    }

    @EventHandler
    public void onInspectGUIClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof InspectHolder)) return;
        e.setCancelled(true);
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() != Material.SKULL_ITEM) return;
        if (e.getCurrentItem().getItemMeta() == null) return;

        Player staff = (Player) e.getWhoClicked();
        String name  = ChatColor.stripColor(e.getCurrentItem().getItemMeta().getDisplayName());
        Player target = Bukkit.getPlayer(name);

        staff.closeInventory();
        if (target == null) { staff.sendMessage(ChatUtil.color("&cPlayer is no longer online.")); return; }
        openTargetInventoryView(staff, target);
    }

    /**
     * Pool/FFA-style live inventory viewer.
     */
    private void openTargetInventoryView(final Player staff, final Player target) {
        final InspectViewHolder holder =
                new InspectViewHolder(target.getUniqueId());
        final Inventory inv = Bukkit.createInventory(holder, 54,
                ChatUtil.color("&b" + target.getName() + "'s &eInventory"));

        updatePoolInventoryView(inv, staff, target);
        staff.openInventory(inv);

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!staff.isOnline() || !target.isOnline()
                        || !(staff.getOpenInventory().getTopInventory()
                        .getHolder() instanceof InspectViewHolder)) {
                    cancel();
                    return;
                }

                InspectViewHolder openHolder = (InspectViewHolder)
                        staff.getOpenInventory().getTopInventory().getHolder();
                if (!target.getUniqueId().equals(openHolder.getTargetUUID())) {
                    cancel();
                    return;
                }

                updatePoolInventoryView(
                        staff.getOpenInventory().getTopInventory(),
                        staff, target);
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void updatePoolInventoryView(
            Inventory inv, Player staff, Player target) {
        inv.clear();

        ItemStack blackPane = new ItemStack(
                Material.STAINED_GLASS_PANE, 1, (short) 15);
        for (int slot = 0; slot < 9; slot++) {
            inv.setItem(slot, blackPane);
        }
        for (int slot = 45; slot < 54; slot++) {
            inv.setItem(slot, blackPane);
        }

        ItemStack[] armor = target.getInventory().getArmorContents();
        for (int i = 0; i < 4; i++) {
            ItemStack piece = armor[i];
            inv.setItem(i, piece != null && piece.getType() != Material.AIR
                    ? piece.clone()
                    : new ItemStack(Material.STAINED_GLASS_PANE,
                            1, (short) 14));
        }

        if (staff.hasPermission("core.command.refund")
                || staff.hasPermission("apex.staff.refund")) {
            inv.setItem(7, new ItemBuilder(Material.CHEST)
                    .setName("&6&lRefund Inventory")
                    .setLore(
                            "&8Apex Staff Tool",
                            "",
                            "&7Click to view saved death inventories",
                            "&7for &f" + target.getName() + "&7."
                    )
                    .addGlow()
                    .build());
        }

        inv.setItem(6, new ItemBuilder(Material.BOOK_AND_QUILL)
                .setName("&6&lPlayer Editor")
                .setLore(
                        "&8Apex Staff Tool",
                        "",
                        "&7Click to edit &f" + target.getName() + "&7."
                )
                .addGlow()
                .build());

        inv.setItem(5, new ItemBuilder(Material.IRON_FENCE)
                .setName("&c&lPunish Player")
                .setLore(
                        "&8Apex Staff Tool",
                        "",
                        "&7Manage punishments for &f" + target.getName() + "&7.",
                        "",
                        "&eClick to open."
                )
                .addGlow()
                .build());
        if (staff.hasPermission("core.command.freeze")
                || staff.hasPermission("apex.staff.freeze")) {
            inv.setItem(8, createFreezeInspectorItem(target));
        }

        ItemStack[] contents = target.getInventory().getContents();
        for (int i = 0; i < contents.length && i < 36; i++) {
            ItemStack item = contents[i];
            inv.setItem(i + 9, item == null ? null : item.clone());
        }

        int food = target.getFoodLevel();
        inv.setItem(48, new ItemBuilder(
                Material.COOKED_BEEF, Math.max(food, 1))
                .setName("&aHunger")
                .setLore("&7" + food + " / 20")
                .build());

        double health = target.getHealth();
        double maxHealth = target.getMaxHealth();
        inv.setItem(49, new ItemBuilder(
                Material.SPECKLED_MELON,
                Math.max((int) health, 1))
                .setName("&aHealth")
                .setLore("&7" + displayNumber(health)
                        + " / " + displayNumber(maxHealth))
                .build());

        List<PotionEffect> activePotions = new ArrayList<>(target.getActivePotionEffects());
        Collections.sort(activePotions, new Comparator<PotionEffect>() {
            @Override
            public int compare(PotionEffect first, PotionEffect second) {
                return friendlyPotionName(first.getType()).compareToIgnoreCase(
                        friendlyPotionName(second.getType()));
            }
        });

        List<String> potionLore = new ArrayList<>();
        potionLore.add(ChatUtil.color("&8Apex Player Inspector"));
        potionLore.add("");
        potionLore.add(ChatUtil.color("&7Player: &f" + target.getName()));
        potionLore.add(ChatUtil.color("&7Active Effects: &f" + activePotions.size()));
        potionLore.add("");

        if (activePotions.isEmpty()) {
            potionLore.add(ChatUtil.color("&8• &7No active potion effects."));
        } else {
            for (PotionEffect effect : activePotions) {
                potionLore.add(ChatUtil.color("&8• " + potionColor(effect.getType())
                        + "&l" + friendlyPotionName(effect.getType())));
                potionLore.add(ChatUtil.color("  &7Level: &f"
                        + roman(effect.getAmplifier() + 1)
                        + " &8• &7Time: &f"
                        + formatPotionDuration(effect.getDuration() / 20)));
            }
        }

        potionLore.add("");
        potionLore.add(ChatUtil.color("&8Updates every second."));

        inv.setItem(50, new ItemBuilder(Material.BREWING_STAND_ITEM)
                .setName("&a&lActive Effects &8(&f" + activePotions.size() + "&8)")
                .setLore(potionLore)
                .build());
    }

    private String displayNumber(double value) {
        return value % 1.0D == 0.0D
                ? String.valueOf((int) value)
                : String.format(Locale.ENGLISH, "%.1f", value);
    }

    private ItemStack createFreezeInspectorItem(Player target) {
        UUID targetId = target.getUniqueId();
        boolean currentlyFrozen = staffManager.isFrozen(target);
        long lastFreezeTimestamp = staffManager.getLastFreezeTimestamp(targetId);

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8Apex Staff Tool"));
        lore.add("");
        lore.add(ChatUtil.color("&7Player: &f" + target.getName()));

        if (currentlyFrozen) {
            lore.add(ChatUtil.color("&7Status: &cCurrently Frozen"));
        } else {
            lore.add(ChatUtil.color("&7Status: &aAvailable"));
        }

        if (lastFreezeTimestamp > 0L) {
            lore.add("");
            lore.add(ChatUtil.color("&7Last frozen: &f"
                    + formatFreezeElapsed(lastFreezeTimestamp)));
            lore.add(ChatUtil.color("&7Frozen by: &f"
                    + staffManager.getLastFreezeStaff(targetId)));
        } else {
            lore.add("");
            lore.add(ChatUtil.color("&7Last frozen: &8Never"));
        }

        lore.add("");
        String name;
        if (currentlyFrozen) {
            name = "&a&lUnfreeze Player";
            lore.add(ChatUtil.color("&eClick to unfreeze."));
        } else {
            name = "&b&lFreeze Player";
            lore.add(ChatUtil.color("&eClick to freeze."));
        }

        return new ItemBuilder(Material.PACKED_ICE)
                .setName(name)
                .setLore(lore)
                .build();
    }

    private String formatFreezeElapsed(long timestamp) {
        long elapsed = Math.max(0L, System.currentTimeMillis() - timestamp);
        return formatFreezeDuration(elapsed) + " ago";
    }

    private String formatFreezeDuration(long millis) {
        long totalSeconds = Math.max(0L, millis / 1000L);
        long days = totalSeconds / 86400L;
        long hours = (totalSeconds % 86400L) / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;

        if (days > 0L) return days + "d " + hours + "h";
        if (hours > 0L) return hours + "h " + minutes + "m";
        if (minutes > 0L) return minutes + "m " + seconds + "s";
        return seconds + "s";
    }

    private String friendlyPotionName(PotionEffectType type) {
        String raw = type == null ? "Unknown" : type.getName();
        if ("INCREASE_DAMAGE".equals(raw)) return "Strength";
        if ("DAMAGE_RESISTANCE".equals(raw)) return "Resistance";
        if ("FAST_DIGGING".equals(raw)) return "Haste";
        if ("SLOW_DIGGING".equals(raw)) return "Mining Fatigue";
        if ("CONFUSION".equals(raw)) return "Nausea";
        if ("JUMP".equals(raw)) return "Jump Boost";
        if ("HEAL".equals(raw)) return "Instant Health";
        if ("HARM".equals(raw)) return "Instant Damage";
        return ChatUtil.formatMaterial(raw);
    }

    private String potionColor(PotionEffectType type) {
        String raw = type == null ? "Unknown" : type.getName();
        switch (raw) {
            case "SPEED":            return "&b";
            case "SLOW":             return "&7";
            case "FAST_DIGGING":     return "&6";
            case "SLOW_DIGGING":     return "&8";
            case "INCREASE_DAMAGE":  return "&c";
            case "HEAL":             return "&d";
            case "HARM":             return "&4";
            case "JUMP":             return "&a";
            case "CONFUSION":        return "&5";
            case "REGENERATION":     return "&d";
            case "DAMAGE_RESISTANCE":return "&e";
            case "FIRE_RESISTANCE":  return "&6";
            case "WATER_BREATHING":  return "&3";
            case "INVISIBILITY":     return "&f";
            case "BLINDNESS":        return "&8";
            case "NIGHT_VISION":     return "&9";
            case "HUNGER":           return "&2";
            case "WEAKNESS":         return "&7";
            case "POISON":           return "&a";
            case "WITHER":           return "&5";
            case "HEALTH_BOOST":     return "&c";
            case "ABSORPTION":       return "&e";
            case "SATURATION":       return "&6";
            default:                 return "&7";
        }
    }

    private String roman(int value) {
        String[] numerals = {
                "", "I", "II", "III", "IV", "V", "VI",
                "VII", "VIII", "IX", "X"
        };
        return value >= 1 && value < numerals.length
                ? numerals[value] : String.valueOf(value);
    }

    private String formatPotionDuration(int totalSeconds) {
        int safe = Math.max(0, totalSeconds);
        if (safe >= 3600) return "*";
        int minutes = safe / 60;
        int seconds = safe % 60;
        if (minutes > 0) return minutes + "m " + seconds + "s";
        return seconds + "s";
    }

    @EventHandler
    public void onInspectViewClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder()
                instanceof InspectViewHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;

        Player staff = (Player) e.getWhoClicked();
        InspectViewHolder holder =
                (InspectViewHolder) e.getInventory().getHolder();
        Player target = Bukkit.getPlayer(holder.getTargetUUID());
        if (target == null) {
            staff.closeInventory();
            staff.sendMessage(ChatUtil.color("&cPlayer is no longer online."));
            return;
        }

        int slot = e.getRawSlot();
        if (slot == 5) {
            openInspectPunishGUI(staff, target);
            return;
        }
        if (slot == 6) {
            openPlayerEditorActionGUI(staff, target);
            return;
        }

        if (slot == 7 && (staff.hasPermission("core.command.refund")
                || staff.hasPermission("apex.staff.refund"))) {
            plugin.getRefundManager().openRefundMenu(staff, target);
            return;
        }

        if (slot == 8 && (staff.hasPermission("core.command.freeze")
                || staff.hasPermission("apex.staff.freeze"))) {
            if (staffManager.isFrozen(target)) {
                staffManager.unfreezePlayer(target, staff);
            } else {
                staffManager.freezePlayer(target, staff);
            }
        }
    }
    private void openInspectPunishGUI(Player staff, Player target) {
        InspectPunishHolder holder = new InspectPunishHolder(
                target.getUniqueId(), target.getName());
        Inventory inv = Bukkit.createInventory(holder, 27,
                ChatUtil.color("&8Punish &c" + target.getName()));
        fillPunishMenu(inv);

        inv.setItem(4, skull(target,
                ChatUtil.color("&6&l" + target.getName()),
                Arrays.asList(
                        ChatUtil.color("&8Punishment Target"),
                        "",
                        ChatUtil.color("&7Choose an action below.")
                )));

        inv.setItem(11, new ItemBuilder(Material.STAINED_CLAY, 1, (short) 14)
                .setName("&c&lBan Player")
                .setLore(
                        "&8Punishment Action",
                        "",
                        "&7Select a reason and the",
                        "&7appropriate ban sentence.",
                        "",
                        "&eClick to continue."
                ).build());
        inv.setItem(13, new ItemBuilder(Material.STAINED_CLAY, 1, (short) 4)
                .setName("&e&lMute Player")
                .setLore(
                        "&8Punishment Action",
                        "",
                        "&7Select a reason and the",
                        "&7appropriate mute sentence.",
                        "",
                        "&eClick to continue."
                ).build());
        inv.setItem(15, new ItemBuilder(Material.STAINED_CLAY, 1, (short) 5)
                .setName("&a&lWarn Player")
                .setLore(
                        "&8Punishment Action",
                        "",
                        "&7Send an official warning to",
                        "&f" + target.getName() + "&7.",
                        "",
                        "&eClick to continue."
                ).build());

        inv.setItem(18, new ItemBuilder(Material.ARROW)
                .setName("&7&lBack to Inventory")
                .setLore("&7Return to the inventory inspector.")
                .build());
        inv.setItem(22, new ItemBuilder(Material.BOOK)
                .setName("&b&lPunishment History")
                .setLore(
                        "&8Player Records",
                        "",
                        "&7View previous punishments for",
                        "&f" + target.getName() + "&7.",
                        "",
                        "&eClick to view."
                ).build());
        inv.setItem(26, new ItemBuilder(Material.BARRIER)
                .setName("&c&lClose")
                .setLore("&7Close this menu.")
                .build());

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CHEST_OPEN, 1F, 1F);
    }

    private void fillPunishMenu(Inventory inv) {
        ItemStack filler = new ItemBuilder(
                Material.STAINED_GLASS_PANE, 1, (short) 15)
                .setName("&7")
                .build();
        for (int slot = 0; slot < inv.getSize(); slot++) {
            inv.setItem(slot, filler);
        }
    }

    @EventHandler
    public void onInspectPunishClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof InspectPunishHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;

        Player staff = (Player) e.getWhoClicked();
        InspectPunishHolder holder = (InspectPunishHolder) e.getInventory().getHolder();
        int slot = e.getRawSlot();

        if (slot == 26) {
            staff.closeInventory();
            return;
        }
        if (slot == 18) {
            Player target = Bukkit.getPlayer(holder.getTargetUUID());
            if (target == null) {
                staff.closeInventory();
                staff.sendMessage(ChatUtil.color("&c✖ &f" + holder.getTargetName()
                        + " &7is no longer online."));
                return;
            }
            openTargetInventoryView(staff, target);
            return;
        }
        if (slot == 11 || slot == 13) {
            if (!staff.hasPermission("apex.punish.use")) {
                denyPunishAction(staff);
                return;
            }
            if (plugin.getPunishmentCommand() == null) {
                staff.sendMessage(ChatUtil.color("&c✖ &7The punishment menu is not ready."));
                return;
            }
            if (slot == 11) {
                plugin.getPunishmentCommand().getPunishmentGUI()
                        .openBanMenu(staff, holder.getTargetName());
            } else {
                plugin.getPunishmentCommand().getPunishmentGUI()
                        .openMuteMenu(staff, holder.getTargetName());
            }
            return;
        }
        if (slot == 15) {
            if (!staff.hasPermission("apex.punish.warn")) {
                denyPunishAction(staff);
                return;
            }
            openInspectWarnConfirm(staff, holder);
            return;
        }
        if (slot == 22) {
            if (!staff.hasPermission("apex.punish.history")) {
                denyPunishAction(staff);
                return;
            }
            if (plugin.getPunishmentCommand() == null) {
                staff.sendMessage(ChatUtil.color("&c✖ &7The punishment history is not ready."));
                return;
            }
            plugin.getPunishmentCommand().getHistoryGUI().openMainMenu(
                    staff, holder.getTargetName(), holder.getTargetUUID(), false);
        }
    }

    private void openInspectWarnConfirm(Player staff, InspectPunishHolder target) {
        InspectWarnConfirmHolder holder = new InspectWarnConfirmHolder(
                target.getTargetUUID(), target.getTargetName());
        Inventory inv = Bukkit.createInventory(holder, 27,
                ChatUtil.color("&8Warn &c" + target.getTargetName()));
        fillPunishMenu(inv);

        inv.setItem(4, new ItemBuilder(Material.PAPER)
                .setName("&e&lWarn " + target.getTargetName() + "?")
                .setLore(
                        "&8Confirmation",
                        "",
                        "&7This will issue an official warning",
                        "&7to &f" + target.getTargetName() + "&7."
                ).build());
        inv.setItem(11, new ItemBuilder(Material.STAINED_CLAY, 1, (short) 5)
                .setName("&a&lConfirm Warning")
                .setLore("&7Click to issue the warning.")
                .addGlow()
                .build());
        inv.setItem(15, new ItemBuilder(Material.STAINED_CLAY, 1, (short) 14)
                .setName("&c&lCancel")
                .setLore("&7Return to the punishment menu.")
                .build());

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), Sound.CLICK, 1F, 1F);
    }

    @EventHandler
    public void onInspectWarnConfirmClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof InspectWarnConfirmHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;

        Player staff = (Player) e.getWhoClicked();
        InspectWarnConfirmHolder holder =
                (InspectWarnConfirmHolder) e.getInventory().getHolder();
        int slot = e.getRawSlot();

        if (slot == 15) {
            Player target = Bukkit.getPlayer(holder.getTargetUUID());
            if (target == null) {
                staff.closeInventory();
                staff.sendMessage(ChatUtil.color("&c✖ &f" + holder.getTargetName()
                        + " &7is no longer online."));
                return;
            }
            openInspectPunishGUI(staff, target);
            return;
        }
        if (slot != 11) return;
        if (!staff.hasPermission("apex.punish.warn")) {
            denyPunishAction(staff);
            return;
        }

        Player target = Bukkit.getPlayer(holder.getTargetUUID());
        if (target == null || !target.isOnline()) {
            staff.closeInventory();
            staff.sendMessage(ChatUtil.color("&c✖ &f" + holder.getTargetName()
                    + " &7is no longer online."));
            return;
        }

        plugin.getPunishmentManager().issuePunishment(
                target.getName(), target.getUniqueId(), staff,
                Punishment.Type.WARN, "Warned by staff", 0L);
        staff.playSound(staff.getLocation(), Sound.LEVEL_UP, 1F, 1.2F);
        staff.closeInventory();
    }

    private void denyPunishAction(Player staff) {
        staff.sendMessage(ChatUtil.color(
                "&c✖ &7You do not have permission to use this action."));
        staff.playSound(staff.getLocation(), Sound.VILLAGER_NO, 1F, 1F);
    }

    // ═══════════════════════════════════════════════════════════════
    // GUI: ANTICHEAT LOGS
    // ═══════════════════════════════════════════════════════════════

    private void openAntiCheatLogsGUI(Player staff) {
        int size = Math.max(9, Math.min(54, (int) Math.ceil(Bukkit.getOnlinePlayers().size() / 9.0) * 9));
        Inventory inv = Bukkit.createInventory(new AnticheatHolder(), size,
                ChatUtil.color("&8» AntiCheat Logs"));

        for (Player online : Bukkit.getOnlinePlayers()) {
            inv.addItem(skull(online,
                    ChatUtil.color("&d" + online.getName()),
                    Arrays.asList("", ChatUtil.color("&eClick to view AC logs."))));
        }
        staff.openInventory(inv);
    }

    @EventHandler
    public void onAnticheatGUIClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof AnticheatHolder)) return;
        e.setCancelled(true);
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() != Material.SKULL_ITEM) return;
        if (e.getCurrentItem().getItemMeta() == null) return;

        Player staff = (Player) e.getWhoClicked();
        String name  = ChatColor.stripColor(e.getCurrentItem().getItemMeta().getDisplayName());
        staff.closeInventory();
        staff.performCommand("karhu logs " + name);
    }

    // ═══════════════════════════════════════════════════════════════
    // GUI: STAFF MENU (NETHER_STAR — central item)
    // Layout: 3-row GUI, decorative glass border + functional buttons
    // ═══════════════════════════════════════════════════════════════

    private void openStaffMenuGUI(Player staff) {
        Inventory inv = Bukkit.createInventory(new StaffMenuHolder(), 54,
                ChatUtil.color("&8&lAPEX STAFF &8» &7Control Hub"));

        // Glass border
        ItemStack glass = new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 15)
                .setName("&7").build();
        for (int i = 0; i < 54; i++) {
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, glass);
        }

        inv.setItem(10, StaffItems.CHAT_CONTROLS.build());
        inv.setItem(11, StaffItems.ANTICHEAT_MENU.build());
        inv.setItem(12, StaffItems.HOST_EVENTS.build());
        inv.setItem(13, StaffItems.VANISH_TOGGLE.build());
        inv.setItem(14, StaffItems.REPORTS.build());
        inv.setItem(15, new ItemBuilder(Material.EYE_OF_ENDER).setName("&b&lCombat Telemetry")
                .setLore("&7Open player telemetry panel", "&7(health, potion, CPS, KB)").addGlow().build());
        inv.setItem(16, new ItemBuilder(Material.IRON_SWORD).setName("&c&lPunish Presets")
                .setLore("&7One-click punishment flow", "&7with reason/evidence actions.").addGlow().build());
        inv.setItem(30, new ItemBuilder(Material.CHEST).setName("&d&lInventory Rollback")
                .setLore("&7Open rollback player picker", "&7restore death backup inventories").addGlow().build());
        inv.setItem(31, new ItemBuilder(Material.NAME_TAG).setName("&e&lQuick Utilities")
                .setLore("&7- Random TP", "&7- Refresh Tools", "&7- Inspect / Invsee").addGlow().build());
        inv.setItem(32, new ItemBuilder(Material.BOOK_AND_QUILL).setName("&6&lCommand History")
                .setLore("&7Open player command history", "&7for investigation").addGlow().build());
        inv.setItem(33, new ItemBuilder(Material.BOOK).setName("&e&lAudit Logs")
                .setLore("&7Browse trades, gifts, auctions,", "&7crates, vaults, and admin actions").addGlow().build());
        inv.setItem(49, StaffItems.EXIT_STAFF_MODE.build());

        staff.openInventory(inv);
    }

    public void openStaffMenuDirect(Player staff) {
        openStaffMenuGUI(staff);
    }

    @EventHandler
    public void onStaffMenuClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof StaffMenuHolder)) return;
        e.setCancelled(true);

        Player staff = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR
                || item.getType() == Material.STAINED_GLASS_PANE) return;

        staff.closeInventory();

        int clickedSlot = e.getRawSlot();

        if (clickedSlot == 33 && item.getType() == Material.BOOK) {
            plugin.getStaffLogHubGUI().open(staff);
            return;
        }

        switch (item.getType()) {

            case BOOK: // Chat Controls (slot 10)
                staff.sendMessage(ChatUtil.color("&8[&a&lCHAT&8] &7Use: &f/chat lock &8| &f/chat clear &8| &f/chat slow <s>"));
                break;

            case WATCH: // AntiCheat
                openAntiCheatLogsGUI(staff);
                break;

            case FIREWORK: // Host Events
                openEventUtilityGUI(staff);
                break;

            case INK_SACK: // Vanish
                staffManager.toggleVanish(staff);
                break;

            case PAPER: // Reports
                staff.performCommand("report list");
                break;

            case EYE_OF_ENDER:
                openTelemetryGUI(staff);
                break;

            case IRON_SWORD:
                openPunishTargetGUI(staff);
                break;
            case CHEST:
                openRollbackTargetGUI(staff);
                break;

            case NAME_TAG:
                staff.sendMessage(ChatUtil.color("&8[&6APEX STAFF&8] &7Use the Pool staff hotbar for teleporting and inventory inspection."));
                break;
            case BOOK_AND_QUILL:
                openCommandLogTargetGUI(staff);
                break;

            case BARRIER: // Exit
                staffManager.disableStaffMode(staff);
                break;

            default:
                break;
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // PLAYER EDITOR GUI
    // ═══════════════════════════════════════════════════════════════

    private void openPlayerEditorSelectorGUI(Player staff) {
        List<Player> targets = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.equals(staff)) targets.add(online);
        }
        int size = Math.max(9, Math.min(54, ((targets.size() + 8) / 9) * 9));
        Inventory inv = Bukkit.createInventory(new PlayerEditorSelectorHolder(), size,
                ChatUtil.color("&8APEX &6Player Editor"));
        for (Player t : targets) {
            inv.addItem(skull(t, ChatUtil.color("&6" + t.getName()),
                    Arrays.asList(ChatUtil.color("&7Click to edit this player"))));
        }
        staff.openInventory(inv);
    }

    @EventHandler
    public void onPlayerEditorSelectorClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof PlayerEditorSelectorHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() != Material.SKULL_ITEM || item.getItemMeta() == null) return;
        String targetName = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        Player target = Bukkit.getPlayer(targetName);
        if (target == null) {
            staff.closeInventory();
            staff.sendMessage(ChatUtil.color("&cPlayer is offline."));
            return;
        }
        openPlayerEditorActionGUI(staff, target);
    }

    private void openPlayerEditorActionGUI(Player staff, Player target) {
        Inventory inv = Bukkit.createInventory(new PlayerEditorActionHolder(target.getUniqueId()), 54,
                ChatUtil.color("&8Edit &6" + target.getName()));
        ItemStack filler = new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 7).setName("&7").build();
        for (int i = 0; i < 54; i++) {
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, filler);
        }

        inv.setItem(10, new ItemBuilder(Material.EXP_BOTTLE).setName("&e&lSet Level")
                .setLore("&7Click to set profile level.", "&7Uses: &f/player " + target.getName() + " setlevel <amount>").addGlow().build());
        inv.setItem(11, new ItemBuilder(Material.ENCHANTMENT_TABLE).setName("&a&lSet XP")
                .setLore("&7Click to set profile XP.", "&7Uses: &f/player " + target.getName() + " setxp <amount>").addGlow().build());
        inv.setItem(12, new ItemBuilder(Material.GOLD_INGOT).setName("&6&lSet Balance")
                .setLore("&7Click to set economy balance.", "&7Uses: &f/player " + target.getName() + " setbalance <amount>").addGlow().build());
        inv.setItem(13, new ItemBuilder(Material.EMERALD).setName("&a&lGive Money")
                .setLore("&7Click to give money.", "&7Uses: &f/player " + target.getName() + " addmoney <amount>").addGlow().build());
        inv.setItem(14, new ItemBuilder(Material.REDSTONE).setName("&c&lTake Money")
                .setLore("&7Click to take money.", "&7Uses: &f/player " + target.getName() + " takemoney <amount>").addGlow().build());
        inv.setItem(15, new ItemBuilder(Material.IRON_SWORD).setName("&c&lSet Kills")
                .setLore("&7Click to set kill count.", "&7Uses: &f/player " + target.getName() + " setkills <amount>").addGlow().build());
        inv.setItem(16, new ItemBuilder(Material.SKULL_ITEM, 1, (short) 0).setName("&7&lSet Deaths")
                .setLore("&7Click to set death count.", "&7Uses: &f/player " + target.getName() + " setdeaths <amount>").addGlow().build());
        inv.setItem(19, new ItemBuilder(Material.BARRIER).setName("&c&lReset Stats")
                .setLore("&7Reset all PvP stats to 0.", "&7Uses: &f/player " + target.getName() + " resetstats").addGlow().build());
        inv.setItem(20, new ItemBuilder(Material.CHEST).setName("&b&lClear Inventory")
                .setLore("&7Clear player's inventory.", "&7Uses: &f/player " + target.getName() + " clearinv").addGlow().build());
        inv.setItem(21, new ItemBuilder(Material.ENDER_CHEST).setName("&5&lClear Ender Chest")
                .setLore("&7Clear player's ender chest.", "&7Uses: &f/player " + target.getName() + " clearec").addGlow().build());
        inv.setItem(22, new ItemBuilder(Material.GOLDEN_APPLE, 1, (short) 1).setName("&d&lHeal")
                .setLore("&7Full heal + feed.", "&7Uses: &f/player " + target.getName() + " heal").addGlow().build());
        inv.setItem(23, new ItemBuilder(Material.COOKED_BEEF).setName("&6&lFeed")
                .setLore("&7Full hunger.", "&7Uses: &f/player " + target.getName() + " feed").addGlow().build());
        inv.setItem(24, new ItemBuilder(Material.TNT).setName("&4&lKill")
                .setLore("&7Instantly kill player.", "&7Uses: &f/player " + target.getName() + " kill").addGlow().build());
        inv.setItem(25, new ItemBuilder(Material.PAPER).setName("&e&lShow Info")
                .setLore("&7Display player stats.", "&7Uses: &f/player " + target.getName() + " info").addGlow().build());
        inv.setItem(31, new ItemBuilder(Material.BOOK).setName("&a&lOpen Inventory")
                .setLore("&7View/edit live inventory.", "&7Uses: &f/invsee " + target.getName()).addGlow().build());
        inv.setItem(32, new ItemBuilder(Material.ENDER_PEARL).setName("&5&lOpen Ender Chest")
                .setLore("&7View/edit live ender chest.", "&7Uses: &f/endersee " + target.getName()).addGlow().build());
        inv.setItem(49, new ItemBuilder(Material.ARROW).setName("&7Back").build());

        staff.openInventory(inv);
    }

    @EventHandler
    public void onPlayerEditorActionClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof PlayerEditorActionHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        PlayerEditorActionHolder holder = (PlayerEditorActionHolder) e.getInventory().getHolder();
        Player target = Bukkit.getPlayer(holder.target);
        if (target == null) {
            staff.closeInventory();
            staff.sendMessage(ChatUtil.color("&cTarget is offline."));
            return;
        }
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.STAINED_GLASS_PANE) return;

        staff.closeInventory();
        String targetName = target.getName();

        Material type = item.getType();
        if (type == Material.EXP_BOTTLE) {
            staff.sendMessage(ChatUtil.color("&7Type in chat: &f/player " + targetName + " setlevel <amount>"));
            return;
        }
        if (type == Material.ENCHANTMENT_TABLE) {
            staff.sendMessage(ChatUtil.color("&7Type in chat: &f/player " + targetName + " setxp <amount>"));
            return;
        }

        switch (type) {
            case GOLD_INGOT:
                staff.sendMessage(ChatUtil.color("&7Type in chat: &f/player " + targetName + " setbalance <amount>"));
                break;
            case EMERALD:
                staff.sendMessage(ChatUtil.color("&7Type in chat: &f/player " + targetName + " addmoney <amount>"));
                break;
            case REDSTONE:
                staff.sendMessage(ChatUtil.color("&7Type in chat: &f/player " + targetName + " takemoney <amount>"));
                break;
            case IRON_SWORD:
                staff.sendMessage(ChatUtil.color("&7Type in chat: &f/player " + targetName + " setkills <amount>"));
                break;
            case SKULL_ITEM:
                staff.sendMessage(ChatUtil.color("&7Type in chat: &f/player " + targetName + " setdeaths <amount>"));
                break;
            case BARRIER:
                staff.performCommand("player " + targetName + " resetstats");
                break;
            case CHEST:
                staff.performCommand("player " + targetName + " clearinv");
                break;
            case ENDER_CHEST:
                staff.performCommand("player " + targetName + " clearec");
                break;
            case GOLDEN_APPLE:
                staff.performCommand("player " + targetName + " heal");
                break;
            case COOKED_BEEF:
                staff.performCommand("player " + targetName + " feed");
                break;
            case TNT:
                staff.performCommand("player " + targetName + " kill");
                break;
            case PAPER:
                staff.performCommand("player " + targetName + " info");
                break;
            case BOOK:
                staff.performCommand("invsee " + targetName);
                break;
            case ENDER_PEARL:
                staff.performCommand("endersee " + targetName);
                break;
            case ARROW:
                openPlayerEditorSelectorGUI(staff);
                break;
            default:
                break;
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // UTILITY
    // ═══════════════════════════════════════════════════════════════

    @SuppressWarnings("deprecation")
    private ItemStack skull(Player player, String name, List<String> lore) {
        ItemStack head = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwner(player.getName());
        meta.setDisplayName(name);
        meta.setLore(lore);
        head.setItemMeta(meta);
        return head;
    }

    private void openEventUtilityGUI(Player staff) {
        Inventory inv = Bukkit.createInventory(new EventUtilityHolder(), 27, ChatUtil.color("&8APEX &6Event Utilities"));
        ItemStack filler = new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 7).setName("&7").build();
        for (int i = 0; i < 27; i++) inv.setItem(i, filler);
        inv.setItem(10, new ItemBuilder(Material.NETHER_STAR).setName("&eStart Random Event").setLore("&7Runs /event force").addGlow().build());
        inv.setItem(12, new ItemBuilder(Material.BARRIER).setName("&cStop Event").setLore("&7Runs /event stop").addGlow().build());
        inv.setItem(14, new ItemBuilder(Material.LADDER).setName("&6Start KOTL").setLore("&7Runs /kotl start").addGlow().build());
        inv.setItem(13, new ItemBuilder(Material.BEACON).setName("&6Supply Cache Editor").setLore("&7Runs /supply admin").addGlow().build());
        inv.setItem(16, new ItemBuilder(Material.CHEST).setName("&dStart Envoy").setLore("&7Runs /envoy start").addGlow().build());
        inv.setItem(22, new ItemBuilder(Material.ARROW).setName("&7Back").build());
        staff.openInventory(inv);
    }

    @EventHandler
    public void onEventUtilityClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof EventUtilityHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();
        if (item == null) return;
        if (item.getType() == Material.ARROW) {
            openStaffMenuGUI(staff);
            return;
        }
        if (item.getType() == Material.NETHER_STAR) staff.performCommand("event force");
        if (item.getType() == Material.BARRIER) staff.performCommand("event stop");
        if (item.getType() == Material.LADDER) staff.performCommand("kotl start");
        if (item.getType() == Material.BEACON) staff.performCommand("supply admin");
        if (item.getType() == Material.CHEST) staff.performCommand("envoy start");
        staff.closeInventory();
    }

    private void openRollbackTargetGUI(Player staff) {
        List<Player> targets = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.equals(staff)) targets.add(online);
        }
        int size = Math.max(9, Math.min(54, ((targets.size() + 8) / 9) * 9));
        Inventory inv = Bukkit.createInventory(new RollbackTargetHolder(), size,
                ChatUtil.color("&8APEX &dRollback Targets"));
        for (Player t : targets) {
            inv.addItem(skull(t, ChatUtil.color("&d" + t.getName()),
                    Arrays.asList(ChatUtil.color("&7Click to open rollback history"))));
        }
        staff.openInventory(inv);
    }

    @EventHandler
    public void onRollbackTargetClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof RollbackTargetHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() != Material.SKULL_ITEM || item.getItemMeta() == null) return;
        String targetName = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        Player target = Bukkit.getPlayer(targetName);
        staff.closeInventory();
        if (target == null) {
            staff.sendMessage(ChatUtil.color("&cPlayer is offline."));
            return;
        }
        staff.performCommand("rollback " + target.getName());
    }

    public void openCommandLogTargetGUI(Player staff) {
        List<Player> targets = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.equals(staff)) targets.add(online);
        }
        int size = Math.max(9, Math.min(54, ((targets.size() + 8) / 9) * 9));
        Inventory inv = Bukkit.createInventory(new CommandLogTargetHolder(), size,
                ChatUtil.color("&8APEX &6Command Logs"));
        for (Player t : targets) {
            inv.addItem(skull(t, ChatUtil.color("&6" + t.getName()),
                    Arrays.asList(ChatUtil.color("&7Click to inspect command history"))));
        }
        staff.openInventory(inv);
    }

    @EventHandler
    public void onCommandLogTargetClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof CommandLogTargetHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() != Material.SKULL_ITEM || item.getItemMeta() == null) return;
        String targetName = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        Player target = Bukkit.getPlayer(targetName);
        staff.closeInventory();
        if (target == null) {
            staff.sendMessage(ChatUtil.color("&cPlayer is offline."));
            return;
        }
        staff.performCommand("apexlog " + target.getName());
    }

    private void openPunishTargetGUI(Player staff) {
        List<Player> targets = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.equals(staff)) targets.add(online);
        }
        int size = Math.max(9, Math.min(54, ((targets.size() + 8) / 9) * 9));
        Inventory inv = Bukkit.createInventory(new PunishTargetHolder(), size, ChatUtil.color("&8APEX &cPunish Targets"));
        for (Player t : targets) {
            inv.addItem(skull(t, ChatUtil.color("&c" + t.getName()), Arrays.asList(ChatUtil.color("&7Click for quick punish presets"))));
        }
        staff.openInventory(inv);
    }

    @EventHandler
    public void onPunishTargetClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof PunishTargetHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() != Material.SKULL_ITEM || item.getItemMeta() == null) return;
        String targetName = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        Player target = Bukkit.getPlayer(targetName);
        if (target == null) {
            staff.sendMessage(ChatUtil.color("&cPlayer is offline."));
            return;
        }
        openPunishPresetGUI(staff, target);
    }

    private void openPunishPresetGUI(Player staff, Player target) {
        Inventory inv = Bukkit.createInventory(new PunishPresetHolder(target.getUniqueId()), 27, ChatUtil.color("&8Punish &c" + target.getName()));
        ItemStack filler = new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 15).setName("&7").build();
        for (int i = 0; i < 27; i++) inv.setItem(i, filler);
        inv.setItem(10, new ItemBuilder(Material.IRON_SWORD).setName("&cCheating (Jail Ban)")
                .setLore("&7Tiered jail ban", "&7Reason: Combat Cheating").addGlow().build());
        inv.setItem(12, new ItemBuilder(Material.TNT).setName("&cExploiting (Jail Ban)")
                .setLore("&7Tiered jail ban", "&7Reason: Exploit Abuse").addGlow().build());
        inv.setItem(14, new ItemBuilder(Material.SIGN).setName("&eChat Abuse (Mute)")
                .setLore("&7Quick mute preset").addGlow().build());
        inv.setItem(16, new ItemBuilder(Material.BOOK_AND_QUILL).setName("&6Add Evidence Note")
                .setLore("&7Attach evidence note via chat.").addGlow().build());
        inv.setItem(22, new ItemBuilder(Material.ARROW).setName("&7Back").build());
        staff.openInventory(inv);
    }

    @EventHandler
    public void onPunishPresetClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof PunishPresetHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        PunishPresetHolder holder = (PunishPresetHolder) e.getInventory().getHolder();
        Player target = Bukkit.getPlayer(holder.target);
        if (target == null) {
            staff.closeInventory();
            staff.sendMessage(ChatUtil.color("&cTarget is offline."));
            return;
        }
        ItemStack item = e.getCurrentItem();
        if (item == null) return;
        if (item.getType() == Material.ARROW) {
            openPunishTargetGUI(staff);
            return;
        }
        if (item.getType() == Material.BOOK_AND_QUILL) {
            awaitingEvidenceTarget.put(staff.getUniqueId(), target.getUniqueId());
            staff.closeInventory();
            staff.sendMessage(ChatUtil.color("&6Type evidence note for &f" + target.getName() + "&6 in chat. Type &ccancel &6to abort."));
            return;
        }
        if (item.getType() == Material.IRON_SWORD) {
            plugin.getPunishmentManager().issuePunishment(target.getName(), target.getUniqueId(), staff,
                    gg.theapex.core.data.Punishment.Type.BAN, "Combat Cheating (Preset)", TimeUnit.DAYS.toMillis(7));
            staff.closeInventory();
            return;
        }
        if (item.getType() == Material.TNT) {
            plugin.getPunishmentManager().issuePunishment(target.getName(), target.getUniqueId(), staff,
                    gg.theapex.core.data.Punishment.Type.BAN, "Exploit Abuse (Preset)", TimeUnit.DAYS.toMillis(14));
            staff.closeInventory();
            return;
        }
        if (item.getType() == Material.SIGN) {
            plugin.getPunishmentManager().issuePunishment(target.getName(), target.getUniqueId(), staff,
                    gg.theapex.core.data.Punishment.Type.MUTE, "Chat Abuse (Preset)", TimeUnit.HOURS.toMillis(12));
            staff.closeInventory();
        }
    }

    private void openTelemetryGUI(Player staff) {
        List<Player> others = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) if (!online.equals(staff)) others.add(online);
        int size = Math.max(9, Math.min(54, ((others.size() + 8) / 9) * 9));
        Inventory inv = Bukkit.createInventory(new TelemetryHolder(), size, ChatUtil.color("&8APEX &bCombat Telemetry"));
        for (Player t : others) {
            inv.addItem(skull(t, ChatUtil.color("&b" + t.getName()), Arrays.asList(
                    ChatUtil.color("&7Click for PvP snapshot"),
                    ChatUtil.color("&7Armor/Potions/CPS/KB")
            )));
        }
        staff.openInventory(inv);
    }

    @EventHandler
    public void onTelemetryClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof TelemetryHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() != Material.SKULL_ITEM || item.getItemMeta() == null) return;
        String targetName = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        Player target = Bukkit.getPlayer(targetName);
        if (target == null) {
            staff.sendMessage(ChatUtil.color("&cPlayer is offline."));
            return;
        }
        staff.closeInventory();
        sendCombatSnapshot(staff, target);
    }

    private void sendCombatSnapshot(Player staff, Player target) {
        cleanupOldSamples(target.getUniqueId());
        int cps = swingSamples.getOrDefault(target.getUniqueId(), new ArrayDeque<Long>()).size();
        int hitRate = hitSamples.getOrDefault(target.getUniqueId(), new ArrayDeque<Long>()).size();
        double kb = kbSamples.getOrDefault(target.getUniqueId(), 0.0D);
        StringBuilder potions = new StringBuilder();
        for (PotionEffect effect : target.getActivePotionEffects()) {
            if (potions.length() > 0) potions.append(", ");
            potions.append(effect.getType().getName()).append(" ").append(effect.getAmplifier() + 1);
        }
        if (potions.length() == 0) potions.append("None");

        int armorPoints = 0;
        for (ItemStack armor : target.getInventory().getArmorContents()) {
            if (armor != null && armor.getType() != Material.AIR) armorPoints++;
        }

        staff.sendMessage(ChatUtil.color("&8&m--------------------------------------"));
        staff.sendMessage(ChatUtil.color("&b&lAPEX COMBAT SNAPSHOT &7» &f" + target.getName()));
        staff.sendMessage(ChatUtil.color("&7Health: &c" + String.format("%.1f", target.getHealth()) + "&7/&c" + String.format("%.1f", target.getMaxHealth())));
        staff.sendMessage(ChatUtil.color("&7Tagged: " + (plugin.getCombatManager().isTagged(target) ? "&cYes" : "&aNo")));
        staff.sendMessage(ChatUtil.color("&7Potions: &f" + potions));
        staff.sendMessage(ChatUtil.color("&7Armor Pieces: &f" + armorPoints + "/4"));
        staff.sendMessage(ChatUtil.color("&7CPS(1s): &f" + cps + " &8| &7Hits Taken(10s): &f" + hitRate));
        staff.sendMessage(ChatUtil.color("&7KB Sample: &f" + String.format("%.3f", kb)));
        staff.sendMessage(ChatUtil.color("&7Location: &f" + target.getWorld().getName() + " "
                + target.getLocation().getBlockX() + ","
                + target.getLocation().getBlockY() + ","
                + target.getLocation().getBlockZ()));
        staff.sendMessage(ChatUtil.color("&8&m--------------------------------------"));
    }

    public void sendCombatSnapshotDirect(Player staff, Player target) {
        sendCombatSnapshot(staff, target);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwing(PlayerAnimationEvent e) {
        Deque<Long> swings = swingSamples.computeIfAbsent(e.getPlayer().getUniqueId(), k -> new ArrayDeque<Long>());
        swings.addLast(System.currentTimeMillis());
        cleanupOldSamples(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCombatTelemetry(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player victim = (Player) e.getEntity();
        Deque<Long> hits = hitSamples.computeIfAbsent(victim.getUniqueId(), k -> new ArrayDeque<Long>());
        hits.addLast(System.currentTimeMillis());
        Bukkit.getScheduler().runTask(plugin, () -> kbSamples.put(victim.getUniqueId(), victim.getVelocity().length()));
        cleanupOldSamples(victim.getUniqueId());
    }

    private void cleanupOldSamples(UUID uuid) {
        long now = System.currentTimeMillis();
        Deque<Long> swings = swingSamples.computeIfAbsent(uuid, k -> new ArrayDeque<Long>());
        while (!swings.isEmpty() && now - swings.peekFirst() > 1000L) swings.pollFirst();
        Deque<Long> hits = hitSamples.computeIfAbsent(uuid, k -> new ArrayDeque<Long>());
        while (!hits.isEmpty() && now - hits.peekFirst() > 10000L) hits.pollFirst();
    }

    // ═══════════════════════════════════════════════════════════════
    // HOLDERS
    // ═══════════════════════════════════════════════════════════════

    public static class TeleportHolder    implements InventoryHolder { @Override public Inventory getInventory() { return null; } }
    public static class AnticheatHolder   implements InventoryHolder { @Override public Inventory getInventory() { return null; } }
    public static class StaffMenuHolder   implements InventoryHolder { @Override public Inventory getInventory() { return null; } }
    public static class InspectHolder     implements InventoryHolder { @Override public Inventory getInventory() { return null; } }
    public static class EventUtilityHolder implements InventoryHolder { @Override public Inventory getInventory() { return null; } }
    public static class RollbackTargetHolder implements InventoryHolder { @Override public Inventory getInventory() { return null; } }
    public static class CommandLogTargetHolder implements InventoryHolder { @Override public Inventory getInventory() { return null; } }
    public static class PunishTargetHolder implements InventoryHolder { @Override public Inventory getInventory() { return null; } }
    public static class TelemetryHolder implements InventoryHolder { @Override public Inventory getInventory() { return null; } }

    public static class InspectViewHolder implements InventoryHolder {
        private final UUID targetUUID;
        public InspectViewHolder(UUID uuid) { this.targetUUID = uuid; }
        public UUID getTargetUUID() { return targetUUID; }
        @Override public Inventory getInventory() { return null; }
    }

    public static class InspectPunishHolder implements InventoryHolder {
        private final UUID targetUUID;
        private final String targetName;

        public InspectPunishHolder(UUID targetUUID, String targetName) {
            this.targetUUID = targetUUID;
            this.targetName = targetName;
        }

        public UUID getTargetUUID() { return targetUUID; }
        public String getTargetName() { return targetName; }
        @Override public Inventory getInventory() { return null; }
    }

    public static class InspectWarnConfirmHolder implements InventoryHolder {
        private final UUID targetUUID;
        private final String targetName;

        public InspectWarnConfirmHolder(UUID targetUUID, String targetName) {
            this.targetUUID = targetUUID;
            this.targetName = targetName;
        }

        public UUID getTargetUUID() { return targetUUID; }
        public String getTargetName() { return targetName; }
        @Override public Inventory getInventory() { return null; }
    }

    public static class PunishPresetHolder implements InventoryHolder {
        private final UUID target;
        public PunishPresetHolder(UUID target) { this.target = target; }
        @Override public Inventory getInventory() { return null; }
    }

    public static class PlayerEditorSelectorHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    public static class PlayerEditorActionHolder implements InventoryHolder {
        private final UUID target;
        public PlayerEditorActionHolder(UUID target) { this.target = target; }
        @Override public Inventory getInventory() { return null; }
    }
}
