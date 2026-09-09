package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.boss.BossDamageTracker;
import gg.theapex.core.boss.BossDefinition;
import gg.theapex.core.boss.BossEvent;
import gg.theapex.core.managers.BossManager;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTypography;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Player-facing /boss hub.
 */
public class BossGUI implements Listener {

    public static final String TITLE = ChatUtil.color("&8Boss");

    private final ApexCore plugin;

    public BossGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);
        fillBorder(inv);
        refresh(inv, p);
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.2f);
        startUpdater(p, inv);
    }

    private void startUpdater(final Player p, final Inventory inv) {
        new BukkitRunnable() {
            @Override public void run() {
                if (!p.isOnline() || p.getOpenInventory() == null
                        || !TITLE.equals(p.getOpenInventory().getTitle())) {
                    cancel();
                    return;
                }
                refresh(inv, p);
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void fillBorder(Inventory inv) {
        ItemStack gold = pane((short) 1);
        ItemStack dark = pane((short) 15);
        for (int i = 0; i < 9; i++) inv.setItem(i, gold);
        for (int i = 45; i < 54; i++) inv.setItem(i, gold);
        for (int i = 9; i < 45; i += 9) inv.setItem(i, dark);
        for (int i = 17; i < 54; i += 9) inv.setItem(i, dark);
    }

    private void refresh(Inventory inv, Player viewer) {
        BossManager bm = plugin.getBossManager();
        inv.setItem(4, buildHeader(bm));
        inv.setItem(20, buildLiveTile(bm, viewer));
        inv.setItem(22, buildTeamsTile(bm));
        inv.setItem(24, buildYouTile(bm, viewer));
        inv.setItem(29, buildTeleportTile(bm));
        inv.setItem(31, buildScheduleTile(bm));
        inv.setItem(33, buildModulesTile(bm));
        inv.setItem(49, new ItemBuilder(Material.BOOK)
                .setName("&eHow it works")
                .setLore(
                        GuiTypography.DIV,
                        GuiTypography.bullet("Team damage war. Stay in the fight."),
                        GuiTypography.bullet("Deal &a1%+ &7boss HP for &f90s+&7."),
                        GuiTypography.bullet("Top teams: &bTokens&7, cash, tiny Team Points."),
                        GuiTypography.bullet("You: keys, Boss Cache, P4U3 gear."),
                        GuiTypography.bullet("Click &fTeleport &7or &f/boss tp &7when live."),
                        GuiTypography.bullet("Boss chips gear — webs, swarms, arrows."),
                        GuiTypography.DIV
                ).build());
    }

    private ItemStack buildHeader(BossManager bm) {
        boolean live = bm != null && bm.isActive();
        return new ItemBuilder(live ? Material.DIAMOND_SWORD : Material.IRON_SWORD)
                .setName(live ? "&c&lBOSS LIVE" : "&6&lBoss Events")
                .setLore(
                        GuiTypography.DIV,
                        live ? GuiTypography.note("&aA boss is live now.")
                                : GuiTypography.note("No boss fighting right now."),
                        GuiTypography.row("Next", bm != null ? bm.getNextBossSummary() : "?"),
                        GuiTypography.DIV,
                        GuiTypography.note("Use &f/bosscrate &7for Boss Keys.")
                ).build();
    }

    private ItemStack buildLiveTile(BossManager bm, Player viewer) {
        if (bm == null || !bm.isActive()) {
            return new ItemBuilder(Material.BARRIER)
                    .setName("&7No active boss")
                    .setLore(GuiTypography.note("Check the schedule tile.")).build();
        }
        BossEvent ev = bm.getActiveEvent();
        BossDefinition def = bm.getActiveDefinition();
        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        lore.add(GuiTypography.row("Rarity", def.getRarity().colorTag + def.getRarity().name()));
        lore.add(GuiTypography.row("Health", ev.getBossHpPercentRounded() + "%"));
        lore.add(GuiTypography.row("Phase", "Phase " + (ev.getPhase().ordinal() + 1)));
        lore.add(GuiTypography.DIV);
        lore.add(GuiTypography.note("Click &fTeleport &7or use &f/boss tp&7."));
        return new ItemBuilder(Material.NETHER_STAR)
                .setName(def.getDisplayName())
                .setLore(lore).build();
    }

    private ItemStack buildTeleportTile(BossManager bm) {
        if (bm == null || !bm.isActive()) {
            return new ItemBuilder(Material.BARRIER)
                    .setName("&7Teleport")
                    .setLore(
                            GuiTypography.DIV,
                            GuiTypography.note("Available when a boss is live."),
                            GuiTypography.DIV
                    ).build();
        }
        BossDefinition def = bm.getActiveDefinition();
        int pads = def != null ? def.getPlayerSpawns().size() : 0;
        Location hint = null;
        if (def != null) {
            hint = def.randomPlayerSpawn();
            if (hint == null) hint = def.peekSpawn();
        }
        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        lore.add(GuiTypography.note("&eClick &7to teleport (&f5s&7, stand still)."));
        if (hint != null && hint.getWorld() != null) {
            lore.add(GuiTypography.row("Coords",
                    (int) hint.getX() + ", " + (int) hint.getY() + ", " + (int) hint.getZ()));
        }
        lore.add(GuiTypography.row("Pads", pads > 0 ? pads + " player TP" : "near boss (fallback)"));
        lore.add(GuiTypography.DIV);
        lore.add(GuiTypography.note("Or type &f/boss tp"));
        return new ItemBuilder(Material.ENDER_PEARL)
                .setName("&a&lTeleport to Boss")
                .setLore(lore).build();
    }

    private ItemStack buildTeamsTile(BossManager bm) {
        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        if (bm == null || !bm.isActive()) {
            lore.add(GuiTypography.note("Top Teams appear while live."));
        } else {
            BossEvent ev = bm.getActiveEvent();
            Map<String, Double> teams = ev.getTracker().eligibleTeamDamage(new BossDamageTracker.ClanResolver() {
                @Override public String resolveClanId(UUID playerId) {
                    if (plugin.getClanManager() == null) return null;
                    gg.theapex.core.data.Clan c = plugin.getClanManager().getClanByPlayer(playerId);
                    return c != null ? c.getName() : null;
                }
            });
            List<Map.Entry<String, Double>> sorted = new ArrayList<Map.Entry<String, Double>>(teams.entrySet());
            java.util.Collections.sort(sorted, new java.util.Comparator<Map.Entry<String, Double>>() {
                @Override public int compare(Map.Entry<String, Double> a, Map.Entry<String, Double> b) {
                    return Double.compare(b.getValue(), a.getValue());
                }
            });
            double total = ev.getTracker().totalEligibleDamage();
            int shown = 0;
            for (Map.Entry<String, Double> e : sorted) {
                if (shown >= 5) break;
                double pct = total > 0 ? (e.getValue() / total) * 100.0 : 0;
                lore.add("&e#" + (shown + 1) + " &f" + e.getKey()
                        + " &8(&7" + String.format("%.1f", pct) + "%&8)");
                shown++;
            }
            if (shown == 0) lore.add(GuiTypography.note("No eligible team damage yet."));
        }
        lore.add(GuiTypography.DIV);
        return new ItemBuilder(Material.BEACON).setName("&6&lTop Teams").setLore(lore).build();
    }

    private ItemStack buildYouTile(BossManager bm, Player viewer) {
        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        if (bm == null || !bm.isActive() || viewer == null) {
            lore.add(GuiTypography.note("Your damage shows during a fight."));
        } else {
            BossDamageTracker t = bm.getActiveEvent().getTracker();
            double dmg = t.getDamage(viewer.getUniqueId());
            lore.add(GuiTypography.row("Damage", String.format("%.0f", dmg)));
            lore.add(GuiTypography.row("Status", t.eligibilityHint(viewer.getUniqueId())));
        }
        lore.add(GuiTypography.DIV);
        return new ItemBuilder(Material.SKULL_ITEM, 1, (short) 3)
                .setName("&e&lYour Contribution")
                .setLore(lore).build();
    }

    private ItemStack buildScheduleTile(BossManager bm) {
        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        if (bm != null) {
            for (BossDefinition def : bm.getDefinitions()) {
                if (!def.isEnabled()) continue;
                String sched = def.getSchedule().isEmpty() ? "manual" : join(def.getSchedule());
                lore.add(def.getRarity().colorTag + def.getPlainName()
                        + ApexTypography.SEP_META + "&f" + sched);
            }
        }
        lore.add(GuiTypography.DIV);
        lore.add(GuiTypography.row("Next", bm != null ? bm.getNextBossSummary() : "?"));
        return new ItemBuilder(Material.WATCH).setName("&b&lSchedule").setLore(lore).build();
    }

    private ItemStack buildModulesTile(BossManager bm) {
        List<String> lore = new ArrayList<String>();
        lore.add(GuiTypography.DIV);
        if (bm != null) {
            for (BossDefinition def : bm.getDefinitions()) {
                lore.add((def.isEnabled() ? "&a" : "&c") + def.getPlainName()
                        + ApexTypography.SEP_META + def.getRarity().colorTag + def.getRarity().name()
                        + ApexTypography.SEP_META + "&f" + (int) def.getHealth() + " HP");
            }
        }
        lore.add(GuiTypography.DIV);
        return new ItemBuilder(Material.PAPER).setName("&7Bosses").setLore(lore).build();
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView() == null || e.getView().getTitle() == null) return;
        if (!TITLE.equals(e.getView().getTitle())) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player)) return;
        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;

        Player p = (Player) e.getWhoClicked();
        int slot = e.getSlot();
        if (slot == 29 || (slot == 20 && e.getCurrentItem().getType() == Material.NETHER_STAR)) {
            BossManager bm = plugin.getBossManager();
            if (bm == null || !bm.isActive()) {
                p.sendMessage(BossManager.PREFIX + ChatUtil.color("&cNo boss is live."));
                p.playSound(p.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
                return;
            }
            p.closeInventory();
            bm.teleportToActiveBoss(p);
        }
    }

    private ItemStack pane(short data) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName(" ").build();
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(parts.get(i));
        }
        return sb.toString();
    }
}
