package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.boss.BossDefinition;
import gg.theapex.core.boss.BossRarity;
import gg.theapex.core.managers.BossManager;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * In-game Boss Module Editor — /boss edit
 */
public class BossModuleEditorGUI implements Listener {

    public static final String HUB_TITLE = ChatUtil.color("&8&lBoss Module Editor");
    public static final String MODULE_TITLE_PREFIX = ChatUtil.color("&8Edit: ");
    public static final String STATS_TITLE = ChatUtil.color("&8Boss Stats");
    public static final String SPAWNS_TITLE = ChatUtil.color("&8Boss Spawns");
    public static final String SCHEDULE_TITLE = ChatUtil.color("&8Boss Schedule");
    public static final String ABILITIES_TITLE = ChatUtil.color("&8Boss Abilities");
    public static final String REWARDS_TITLE = ChatUtil.color("&8Boss Rewards");
    public static final String CONFIRM_DELETE_TITLE = ChatUtil.color("&cConfirm Delete Boss");

    private enum PromptType { CREATE_ID, RENAME, ADD_SCHEDULE, SET_HP }

    private final ApexCore plugin;
    private final Map<UUID, PromptType> prompts = new HashMap<UUID, PromptType>();
    private final Map<UUID, String> editingBoss = new HashMap<UUID, String>();

    public BossModuleEditorGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void openHub(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, HUB_TITLE);
        fill(inv);
        BossManager bm = plugin.getBossManager();
        int slot = 10;
        if (bm != null) {
            for (BossDefinition def : bm.getDefinitions()) {
                if (slot == 17 || slot == 26 || slot == 35) slot += 2;
                if (slot >= 44) break;
                inv.setItem(slot++, moduleIcon(def));
            }
        }
        inv.setItem(45, new ItemBuilder(Material.EMERALD_BLOCK)
                .setName("&a&lCreate Boss")
                .setLore("&7Click, then type an id in chat", "&8e.g. frost-warlord").build());
        inv.setItem(49, new ItemBuilder(Material.REDSTONE)
                .setName("&eReload from config")
                .setLore("&7Hot-reload boss modules").build());
        inv.setItem(53, new ItemBuilder(Material.ARROW).setName("&7Close").build());
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CLICK, 0.6f, 1.2f);
    }

    public void openModule(Player p, BossDefinition def) {
        if (def == null) return;
        editingBoss.put(p.getUniqueId(), def.getId());
        Inventory inv = Bukkit.createInventory(null, 45, MODULE_TITLE_PREFIX + def.getId());
        fill(inv);
        inv.setItem(4, moduleIcon(def));
        inv.setItem(19, new ItemBuilder(Material.NAME_TAG)
                .setName("&eRename")
                .setLore("&7Current: &f" + def.getPlainName(), "&eClick &7then type new name").build());
        inv.setItem(20, new ItemBuilder(Material.INK_SACK, 1, (short) rarityDye(def.getRarity()))
                .setName("&dCycle Rarity")
                .setLore("&7Current: " + def.getRarity().colorTag + def.getRarity().name(),
                        "&eClick &7to cycle Standard/Elite/Apex").build());
        inv.setItem(21, new ItemBuilder(def.isEnabled() ? Material.EMERALD : Material.REDSTONE)
                .setName(def.isEnabled() ? "&aEnabled" : "&cDisabled")
                .setLore("&eClick &7to toggle").build());
        inv.setItem(23, new ItemBuilder(Material.DIAMOND_CHESTPLATE).setName("&bStats").setLore("&7HP, zone, timeout").build());
        inv.setItem(24, new ItemBuilder(Material.COMPASS).setName("&aSpawns")
                .setLore("&7Boss pads + player TP pads",
                        "&8Boss pads: where the mob spawns",
                        "&8Player TPs: /boss tp destinations").build());
        inv.setItem(25, new ItemBuilder(Material.WATCH).setName("&eSchedule").setLore("&7HH:mm slots").build());
        inv.setItem(29, new ItemBuilder(Material.BLAZE_POWDER).setName("&cAbilities").setLore("&7Toggle fight modules").build());
        inv.setItem(30, new ItemBuilder(Material.GOLD_INGOT).setName("&6Rewards").setLore("&7Team TP/Tokens overrides").build());
        inv.setItem(33, new ItemBuilder(Material.TNT)
                .setName("&c&lDelete Module")
                .setLore("&4Permanent — confirm next screen").build());
        inv.setItem(40, new ItemBuilder(Material.ARROW).setName("&7Back").build());
        p.openInventory(inv);
    }

    private void openStats(Player p, BossDefinition def) {
        Inventory inv = Bukkit.createInventory(null, 27, STATS_TITLE);
        fill(inv);
        inv.setItem(10, adj(Material.GOLDEN_APPLE, "&cHP -1000", (int) def.getHealth()));
        inv.setItem(11, adj(Material.GOLDEN_APPLE, "&aHP +1000", (int) def.getHealth()));
        inv.setItem(12, adj(Material.ENDER_PEARL, "&cZone -5", (int) def.getZoneRadius()));
        inv.setItem(13, adj(Material.ENDER_PEARL, "&aZone +5", (int) def.getZoneRadius()));
        inv.setItem(14, adj(Material.WATCH, "&cTimeout -60s", def.getTimeoutSeconds()));
        inv.setItem(15, adj(Material.WATCH, "&aTimeout +60s", def.getTimeoutSeconds()));
        inv.setItem(16, adj(Material.NOTE_BLOCK, "&eWarn " + def.getAnnounceWarningSeconds() + "s (+60)", def.getAnnounceWarningSeconds()));
        inv.setItem(22, new ItemBuilder(Material.ARROW).setName("&7Back").build());
        p.openInventory(inv);
    }

    private void openSpawns(Player p, BossDefinition def) {
        Inventory inv = Bukkit.createInventory(null, 54, SPAWNS_TITLE);
        fill(inv);

        // Boss entity pads (top rows)
        inv.setItem(4, new ItemBuilder(Material.IRON_SWORD)
                .setName("&cBoss pads")
                .setLore("&7Where the mob spawns").build());
        int slot = 10;
        List<Location> spawns = def.getSpawns();
        for (int i = 0; i < spawns.size(); i++) {
            Location loc = spawns.get(i);
            if (slot >= 16) break;
            inv.setItem(slot++, new ItemBuilder(Material.MAP)
                    .setName("&aBoss pad #" + (i + 1))
                    .setLore(
                            "&7" + fmt(loc),
                            "&eLeft &7set as primary",
                            "&cShift-Right &7remove"
                    ).build());
        }
        inv.setItem(16, new ItemBuilder(Material.EMERALD)
                .setName("&aAdd boss pad at feet")
                .setLore("&7Entity spawn location").build());

        // Player TP pads (lower rows)
        inv.setItem(22, new ItemBuilder(Material.ENDER_PEARL)
                .setName("&bPlayer TP pads")
                .setLore("&7/boss tp + hub teleport",
                        "&7Count: &f" + def.getPlayerSpawns().size()).build());
        slot = 28;
        List<Location> playerSpawns = def.getPlayerSpawns();
        for (int i = 0; i < playerSpawns.size(); i++) {
            Location loc = playerSpawns.get(i);
            if (slot >= 34) break;
            inv.setItem(slot++, new ItemBuilder(Material.EMPTY_MAP)
                    .setName("&bPlayer TP #" + (i + 1))
                    .setLore(
                            "&7" + fmt(loc),
                            "&cShift-Right &7remove"
                    ).build());
        }
        inv.setItem(34, new ItemBuilder(Material.EYE_OF_ENDER)
                .setName("&aAdd player TP at feet")
                .setLore("&7Players land here via &f/boss tp").build());

        inv.setItem(49, new ItemBuilder(Material.COMPASS)
                .setName("&eBoss pad rotation: &f" + def.getSpawnRotationIndex())
                .setLore("&7Next boss spawn uses this pad", "&eClick &7to advance").build());
        inv.setItem(53, new ItemBuilder(Material.ARROW).setName("&7Back").build());
        p.openInventory(inv);
    }

    private void openSchedule(Player p, BossDefinition def) {
        Inventory inv = Bukkit.createInventory(null, 45, SCHEDULE_TITLE);
        fill(inv);
        int slot = 10;
        for (String hhmm : def.getSchedule()) {
            if (slot >= 35) break;
            inv.setItem(slot++, new ItemBuilder(Material.PAPER)
                    .setName("&e" + hhmm)
                    .setLore("&cShift-Right &7to remove").build());
        }
        inv.setItem(40, new ItemBuilder(Material.EMERALD)
                .setName("&aAdd HH:mm")
                .setLore("&7Click then type e.g. &f21:00").build());
        inv.setItem(44, new ItemBuilder(Material.ARROW).setName("&7Back").build());
        p.openInventory(inv);
    }

    private void openAbilities(Player p, BossDefinition def) {
        Inventory inv = Bukkit.createInventory(null, 36, ABILITIES_TITLE);
        fill(inv);
        inv.setItem(10, toggle("Slam", def.isAbilitySlam()));
        inv.setItem(11, toggle("Rage", def.isAbilityRage()));
        inv.setItem(12, toggle("Guards", def.isAbilityGuards()));
        inv.setItem(13, toggle("Shield", def.isAbilityShield()));
        inv.setItem(14, toggle("Lightning", def.isAbilityLightning()));
        inv.setItem(15, toggle("Pull", def.isAbilityPull()));
        inv.setItem(16, toggle("Phases", def.isAbilityPhases()));
        inv.setItem(19, toggle("Enrage", def.isAbilityEnrage()));
        inv.setItem(20, toggle("Hazard", def.isAbilityHazard()));
        inv.setItem(31, new ItemBuilder(Material.ARROW).setName("&7Back").build());
        p.openInventory(inv);
    }

    private void openRewards(Player p, BossDefinition def) {
        Inventory inv = Bukkit.createInventory(null, 36, REWARDS_TITLE);
        fill(inv);
        inv.setItem(4, new ItemBuilder(def.isUseGlobalRewards() ? Material.EMERALD : Material.REDSTONE)
                .setName(def.isUseGlobalRewards() ? "&aUsing global reward table" : "&eUsing module overrides")
                .setLore("&eClick &7to toggle").build());
        String[] ranks = {"first", "second", "third", "fourth", "fifth"};
        int slot = 11;
        for (String rank : ranks) {
            int tp = def.getTeamPointsOverride().containsKey(rank)
                    ? def.getTeamPointsOverride().get(rank)
                    : plugin.getConfig().getInt("boss.team-rewards." + rank + ".clan-points", 0);
            int tok = def.getTeamTokensOverride().containsKey(rank)
                    ? def.getTeamTokensOverride().get(rank)
                    : plugin.getConfig().getInt("boss.team-rewards." + rank + ".team-tokens", 0);
            inv.setItem(slot++, new ItemBuilder(Material.GOLD_NUGGET)
                    .setName("&e#" + rank)
                    .setLore(
                            "&7TP: &a" + tp + ApexTypography.SEP_META + "&7Tokens: &b" + tok,
                            "&eLeft &7TP+5  &eRight &7TP-5",
                            "&eShift-L &7Tok+5  &eShift-R &7Tok-5"
                    ).build());
        }
        inv.setItem(31, new ItemBuilder(Material.ARROW).setName("&7Back").build());
        p.openInventory(inv);
    }

    private void openConfirmDelete(Player p, BossDefinition def) {
        Inventory inv = Bukkit.createInventory(null, 27, CONFIRM_DELETE_TITLE);
        inv.setItem(11, new ItemBuilder(Material.TNT).setName("&c&lDELETE " + def.getId()).build());
        inv.setItem(15, new ItemBuilder(Material.EMERALD).setName("&aCancel").build());
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        String title = e.getView().getTitle();
        if (title == null) return;

        boolean ours = title.equals(HUB_TITLE)
                || title.startsWith(MODULE_TITLE_PREFIX)
                || title.equals(STATS_TITLE)
                || title.equals(SPAWNS_TITLE)
                || title.equals(SCHEDULE_TITLE)
                || title.equals(ABILITIES_TITLE)
                || title.equals(REWARDS_TITLE)
                || title.equals(CONFIRM_DELETE_TITLE);
        if (!ours) return;
        e.setCancelled(true);
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;

        BossManager bm = plugin.getBossManager();
        if (bm == null) return;

        if (title.equals(HUB_TITLE)) {
            handleHub(p, bm, e);
            return;
        }

        BossDefinition def = currentDef(p, bm);
        if (def == null && !title.equals(HUB_TITLE)) {
            openHub(p);
            return;
        }

        if (title.startsWith(MODULE_TITLE_PREFIX)) {
            handleModule(p, bm, def, e);
        } else if (title.equals(STATS_TITLE)) {
            handleStats(p, bm, def, e);
        } else if (title.equals(SPAWNS_TITLE)) {
            handleSpawns(p, bm, def, e);
        } else if (title.equals(SCHEDULE_TITLE)) {
            handleSchedule(p, bm, def, e);
        } else if (title.equals(ABILITIES_TITLE)) {
            handleAbilities(p, bm, def, e);
        } else if (title.equals(REWARDS_TITLE)) {
            handleRewards(p, bm, def, e);
        } else if (title.equals(CONFIRM_DELETE_TITLE)) {
            if (e.getSlot() == 11) {
                bm.deleteDefinition(def.getId());
                editingBoss.remove(p.getUniqueId());
                p.sendMessage(BossManager.PREFIX + ChatUtil.color("&cDeleted &e" + def.getId()));
                openHub(p);
            } else {
                openModule(p, def);
            }
        }
    }

    private void handleHub(Player p, BossManager bm, InventoryClickEvent e) {
        int slot = e.getSlot();
        if (slot == 45) {
            prompts.put(p.getUniqueId(), PromptType.CREATE_ID);
            p.closeInventory();
            p.sendMessage(ApexTypography.channelLine("BOSS", "&7Type a new boss id (a-z0-9-), or &ccancel"));
            return;
        }
        if (slot == 49) {
            bm.reloadDefinitions();
            p.sendMessage(BossManager.PREFIX + ChatUtil.color("&aModules reloaded."));
            openHub(p);
            return;
        }
        if (slot == 53) {
            p.closeInventory();
            return;
        }
        ItemStack item = e.getCurrentItem();
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            String name = ChatUtil.color(item.getItemMeta().getDisplayName());
            // id is in lore first line sometimes — better parse from definitions by matching plain name
            for (BossDefinition def : bm.getDefinitions()) {
                if (ChatUtil.color(def.getDisplayName()).equals(name)
                        || name.contains(def.getId())) {
                    openModule(p, def);
                    return;
                }
            }
            // fallback: skull/name contains id in lore
            if (item.getItemMeta().hasLore()) {
                for (String line : item.getItemMeta().getLore()) {
                    String stripped = line.replaceAll("(?i)§[0-9a-fk-or]", "");
                    if (stripped.startsWith("id: ")) {
                        BossDefinition d = bm.getDefinition(stripped.substring(4).trim());
                        if (d != null) openModule(p, d);
                        return;
                    }
                }
            }
        }
    }

    private void handleModule(Player p, BossManager bm, BossDefinition def, InventoryClickEvent e) {
        switch (e.getSlot()) {
            case 19:
                prompts.put(p.getUniqueId(), PromptType.RENAME);
                editingBoss.put(p.getUniqueId(), def.getId());
                p.closeInventory();
                p.sendMessage(ApexTypography.channelLine("BOSS", "&7Type new display name, or &ccancel"));
                break;
            case 20:
                def.setRarity(def.getRarity().next());
                def.setDisplayName(def.getRarity().colorTag + "&l" + def.getPlainName());
                bm.saveDefinition(def);
                openModule(p, def);
                break;
            case 21:
                def.setEnabled(!def.isEnabled());
                bm.saveDefinition(def);
                openModule(p, def);
                break;
            case 23: openStats(p, def); break;
            case 24: openSpawns(p, def); break;
            case 25: openSchedule(p, def); break;
            case 29: openAbilities(p, def); break;
            case 30: openRewards(p, def); break;
            case 33: openConfirmDelete(p, def); break;
            case 40: openHub(p); break;
            default: break;
        }
    }

    private void handleStats(Player p, BossManager bm, BossDefinition def, InventoryClickEvent e) {
        switch (e.getSlot()) {
            case 10: def.setHealth(def.getHealth() - 1000); break;
            case 11: def.setHealth(def.getHealth() + 1000); break;
            case 12: def.setZoneRadius(def.getZoneRadius() - 5); break;
            case 13: def.setZoneRadius(def.getZoneRadius() + 5); break;
            case 14: def.setTimeoutSeconds(def.getTimeoutSeconds() - 60); break;
            case 15: def.setTimeoutSeconds(def.getTimeoutSeconds() + 60); break;
            case 16: def.setAnnounceWarningSeconds(def.getAnnounceWarningSeconds() + 60); break;
            case 22: openModule(p, def); return;
            default: return;
        }
        bm.saveDefinition(def);
        openStats(p, def);
    }

    private void handleSpawns(Player p, BossManager bm, BossDefinition def, InventoryClickEvent e) {
        int slot = e.getSlot();
        if (slot == 16) {
            bm.addSpawnAtFeet(def, p.getLocation(), p);
            openSpawns(p, def);
            return;
        }
        if (slot == 34) {
            bm.addPlayerSpawnAtFeet(def, p.getLocation(), p);
            openSpawns(p, def);
            return;
        }
        if (slot == 49) {
            if (!def.getSpawns().isEmpty()) {
                def.setSpawnRotationIndex((def.getSpawnRotationIndex() + 1) % def.getSpawns().size());
                bm.saveDefinition(def);
            }
            openSpawns(p, def);
            return;
        }
        if (slot == 53) {
            openModule(p, def);
            return;
        }

        // Boss pads: slots 10-15
        if (slot >= 10 && slot <= 15) {
            int idx = slot - 10;
            if (idx < 0 || idx >= def.getSpawns().size()) return;
            if (e.getClick() == ClickType.SHIFT_RIGHT) {
                def.getSpawns().remove(idx);
                bm.saveDefinition(def);
                openSpawns(p, def);
            } else if (e.isLeftClick() && idx > 0) {
                Location loc = def.getSpawns().remove(idx);
                def.getSpawns().add(0, loc);
                bm.saveDefinition(def);
                openSpawns(p, def);
            }
            return;
        }

        // Player TP pads: slots 28-33
        if (slot >= 28 && slot <= 33) {
            int idx = slot - 28;
            if (idx < 0 || idx >= def.getPlayerSpawns().size()) return;
            if (e.getClick() == ClickType.SHIFT_RIGHT) {
                def.getPlayerSpawns().remove(idx);
                bm.saveDefinition(def);
                openSpawns(p, def);
            }
        }
    }

    private void handleSchedule(Player p, BossManager bm, BossDefinition def, InventoryClickEvent e) {
        if (e.getSlot() == 40) {
            prompts.put(p.getUniqueId(), PromptType.ADD_SCHEDULE);
            editingBoss.put(p.getUniqueId(), def.getId());
            p.closeInventory();
            p.sendMessage(ApexTypography.channelLine("BOSS", "&7Type HH:mm (e.g. 21:00), or &ccancel"));
            return;
        }
        if (e.getSlot() == 44) {
            openModule(p, def);
            return;
        }
        if (e.getClick() == ClickType.SHIFT_RIGHT && e.getCurrentItem() != null
                && e.getCurrentItem().hasItemMeta()) {
            String name = e.getCurrentItem().getItemMeta().getDisplayName();
            String hhmm = name == null ? null : name.replaceAll("(?i)§[0-9a-fk-or]", "").trim();
            if (hhmm != null) {
                def.getSchedule().remove(hhmm);
                bm.saveDefinition(def);
                openSchedule(p, def);
            }
        }
    }

    private void handleAbilities(Player p, BossManager bm, BossDefinition def, InventoryClickEvent e) {
        switch (e.getSlot()) {
            case 10: def.setAbilitySlam(!def.isAbilitySlam()); break;
            case 11: def.setAbilityRage(!def.isAbilityRage()); break;
            case 12: def.setAbilityGuards(!def.isAbilityGuards()); break;
            case 13: def.setAbilityShield(!def.isAbilityShield()); break;
            case 14: def.setAbilityLightning(!def.isAbilityLightning()); break;
            case 15: def.setAbilityPull(!def.isAbilityPull()); break;
            case 16: def.setAbilityPhases(!def.isAbilityPhases()); break;
            case 19: def.setAbilityEnrage(!def.isAbilityEnrage()); break;
            case 20: def.setAbilityHazard(!def.isAbilityHazard()); break;
            case 31: openModule(p, def); return;
            default: return;
        }
        bm.saveDefinition(def);
        openAbilities(p, def);
    }

    private void handleRewards(Player p, BossManager bm, BossDefinition def, InventoryClickEvent e) {
        if (e.getSlot() == 4) {
            def.setUseGlobalRewards(!def.isUseGlobalRewards());
            bm.saveDefinition(def);
            openRewards(p, def);
            return;
        }
        if (e.getSlot() == 31) {
            openModule(p, def);
            return;
        }
        String[] ranks = {"first", "second", "third", "fourth", "fifth"};
        int idx = e.getSlot() - 11;
        if (idx < 0 || idx >= ranks.length) return;
        String rank = ranks[idx];
        int tp = def.getTeamPointsOverride().containsKey(rank) ? def.getTeamPointsOverride().get(rank)
                : plugin.getConfig().getInt("boss.team-rewards." + rank + ".clan-points", 0);
        int tok = def.getTeamTokensOverride().containsKey(rank) ? def.getTeamTokensOverride().get(rank)
                : plugin.getConfig().getInt("boss.team-rewards." + rank + ".team-tokens", 0);
        if (e.isShiftClick()) {
            tok += e.isLeftClick() ? 5 : -5;
        } else {
            tp += e.isLeftClick() ? 5 : -5;
        }
        def.setUseGlobalRewards(false);
        def.getTeamPointsOverride().put(rank, Math.max(0, tp));
        def.getTeamTokensOverride().put(rank, Math.max(0, tok));
        bm.saveDefinition(def);
        openRewards(p, def);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        final Player p = e.getPlayer();
        final PromptType type = prompts.get(p.getUniqueId());
        if (type == null) return;
        e.setCancelled(true);
        final String msg = e.getMessage() == null ? "" : e.getMessage().trim();

        new BukkitRunnable() {
            @Override public void run() {
                prompts.remove(p.getUniqueId());
                if (msg.equalsIgnoreCase("cancel")) {
                    p.sendMessage(ChatUtil.color("&7Cancelled."));
                    openHub(p);
                    return;
                }
                BossManager bm = plugin.getBossManager();
                if (bm == null) return;

                if (type == PromptType.CREATE_ID) {
                    BossDefinition created = bm.createDefinition(msg);
                    if (created == null) {
                        p.sendMessage(ChatUtil.color("&cInvalid id."));
                        openHub(p);
                        return;
                    }
                    p.sendMessage(BossManager.PREFIX + ChatUtil.color("&aCreated &e" + created.getId()));
                    openModule(p, created);
                    return;
                }

                BossDefinition def = currentDef(p, bm);
                if (def == null) {
                    openHub(p);
                    return;
                }
                if (type == PromptType.RENAME) {
                    def.setPlainName(msg.replace('&', ' ').trim());
                    def.setDisplayName(def.getRarity().colorTag + "&l" + def.getPlainName());
                    bm.saveDefinition(def);
                    openModule(p, def);
                } else if (type == PromptType.ADD_SCHEDULE) {
                    if (!msg.matches("\\d{1,2}:\\d{2}")) {
                        p.sendMessage(ChatUtil.color("&cUse HH:mm"));
                        openSchedule(p, def);
                        return;
                    }
                    String[] parts = msg.split(":");
                    String norm = String.format("%02d:%02d",
                            Integer.parseInt(parts[0]) % 24, Integer.parseInt(parts[1]) % 60);
                    if (!def.getSchedule().contains(norm)) def.getSchedule().add(norm);
                    bm.saveDefinition(def);
                    openSchedule(p, def);
                }
            }
        }.runTask(plugin);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        prompts.remove(e.getPlayer().getUniqueId());
        editingBoss.remove(e.getPlayer().getUniqueId());
    }

    private BossDefinition currentDef(Player p, BossManager bm) {
        String id = editingBoss.get(p.getUniqueId());
        return id == null ? null : bm.getDefinition(id);
    }

    private ItemStack moduleIcon(BossDefinition def) {
        return new ItemBuilder(Material.NETHER_STAR)
                .setName(def.getDisplayName())
                .setLore(
                        "&7id: " + def.getId(),
                        "&7Rarity: " + def.getRarity().colorTag + def.getRarity().name(),
                        "&7HP: &f" + (int) def.getHealth(),
                        "&7Pads: &f" + def.getSpawns().size(),
                        def.isEnabled() ? "&aEnabled" : "&cDisabled",
                        "&eClick &7to edit"
                ).build();
    }

    private ItemStack toggle(String name, boolean on) {
        return new ItemBuilder(on ? Material.EMERALD : Material.REDSTONE)
                .setName((on ? "&a" : "&c") + name)
                .setLore("&eClick &7to toggle").build();
    }

    private ItemStack adj(Material mat, String name, int value) {
        return new ItemBuilder(mat).setName(name).setLore("&7Current: &f" + value).build();
    }

    private void fill(Inventory inv) {
        ItemStack pane = new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 15).setName(" ").build();
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);
    }

    private short rarityDye(BossRarity r) {
        switch (r) {
            case APEX: return 14;
            case ELITE: return 5;
            default: return 10;
        }
    }

    private String fmt(Location loc) {
        if (loc == null || loc.getWorld() == null) return "invalid";
        return loc.getWorld().getName() + " "
                + String.format("%.0f %.0f %.0f", loc.getX(), loc.getY(), loc.getZ());
    }

    private int indexFromSlot(int slot, int size) {
        // slots 10-16, 19-25, 28-34, 37-43 roughly matching openSpawns layout starting 10
        List<Integer> slots = new ArrayList<Integer>();
        for (int s = 10; s < 44; s++) {
            if (s % 9 == 0 || s % 9 == 8) continue;
            slots.add(s);
        }
        int idx = slots.indexOf(slot);
        if (idx < 0 || idx >= size) return -1;
        return idx;
    }
}
