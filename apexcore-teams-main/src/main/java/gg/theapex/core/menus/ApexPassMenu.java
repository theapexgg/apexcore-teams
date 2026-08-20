package gg.theapex.core.menus;

import gg.theapex.core.ApexCore;
import gg.theapex.core.pass.BattlePassRewardTable;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Battle Pass GUI — dual track (Free / APEX+) with 9 tiers per page.
 * Visual language matches QuestGUI: gold frame, dark rails, clean lore.
 */
public class ApexPassMenu implements Listener {

    private static final String TITLE_MARK = "Battle Pass";

    private final ApexCore plugin;
    private final Map<UUID, Integer> pageCache = new HashMap<>();

    public ApexPassMenu(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static String inventoryTitle(int page, int maxPage) {
        return ChatUtil.color("&8&l✦ &6&lBattle Pass &8&l✦ &7" + page + "/" + maxPage);
    }

    public void open(Player p) {
        int currentLvl = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());
        int maxPage = getMaxPage();
        int targetPage = Math.min(maxPage, Math.max(1, ((currentLvl - 1) / 9) + 1));
        openPage(p, targetPage);
    }

    public void openPage(Player p, int page) {
        int maxPage = getMaxPage();
        if (page < 1) page = 1;
        if (page > maxPage) page = maxPage;
        pageCache.put(p.getUniqueId(), page);

        int currentLvl = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());
        int currentXP = plugin.getPlayerDataManager().getApexXP(p.getUniqueId());
        int xpNeeded = plugin.getPlayerDataManager().getXPToNextLevel(currentLvl);
        boolean hasPlus = plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId());
        int claimable = countClaimableRewards(p, currentLvl, hasPlus);

        Inventory inv = Bukkit.createInventory(null, 54, inventoryTitle(page, maxPage));

        ItemStack gold = glass((short) 1);
        ItemStack black = glass((short) 15);
        ItemStack dark = glass((short) 7);

        for (int i = 0; i < 9; i++) inv.setItem(i, gold);
        for (int i = 45; i < 54; i++) inv.setItem(i, gold);
        for (int i = 36; i < 45; i++) inv.setItem(i, dark);

        inv.setItem(4, buildPlayerHub(p, currentLvl, currentXP, xpNeeded, hasPlus, claimable));

        // Track legends (top corners of content)
        inv.setItem(0, createItem(Material.IRON_INGOT, 0, "&7&lFree Track",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&7Top row — rewards for",
                "&7every player who ranks up.",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        inv.setItem(8, createItem(Material.GOLD_INGOT, 0, "&6&lAPEX+ Track",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                hasPlus ? "&aUnlocked &7— claim premium loot" : "&cLocked &7— needs APEX+",
                hasPlus ? "&7on the bottom reward row." : "&estore.theapex.gg",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        int startLvl = (page - 1) * 9 + 1;
        for (int i = 0; i < 9; i++) {
            int level = startLvl + i;
            if (level > BattlePassRewardTable.MAX_LEVEL) {
                inv.setItem(9 + i, black);
                inv.setItem(18 + i, black);
                inv.setItem(27 + i, black);
                continue;
            }

            boolean unlocked = currentLvl >= level;
            boolean isCurrent = currentLvl == level;

            boolean freeClaimed = plugin.getPlayerDataManager().hasClaimedPassReward(p.getUniqueId(), level);
            inv.setItem(9 + i, getRewardIcon(level, false, unlocked, freeClaimed, true));

            inv.setItem(18 + i, getTierMarker(level, unlocked, isCurrent));

            boolean premClaimed = plugin.getPlayerDataManager().hasClaimedPremiumReward(p.getUniqueId(), level);
            inv.setItem(27 + i, getRewardIcon(level, true, unlocked, premClaimed, hasPlus));
        }

        // Bottom controls
        if (page > 1) {
            inv.setItem(45, createItem(Material.ARROW, 0, "&e« Previous",
                    "&7Page &f" + (page - 1) + "&7/&f" + maxPage));
        }
        if (page < maxPage) {
            inv.setItem(53, createItem(Material.ARROW, 0, "&eNext »",
                    "&7Page &f" + (page + 1) + "&7/&f" + maxPage));
        }

        inv.setItem(47, createItem(Material.BOOK, 0, "&7How to progress",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&e1. &7Earn Pass XP from quests,",
                "&7   kills, events, and play.",
                "&e2. &7Unlock tiers as you level.",
                "&e3. &7Click a glowing reward to claim.",
                "",
                "&7Use &fQuick Claim &7for everything ready.",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        ItemStack claimAll = createItem(Material.NETHER_STAR, 0,
                claimable > 0 ? "&6&lQuick Claim" : "&8&lQuick Claim",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&7Claim every unlocked reward",
                "&7on Free" + (hasPlus ? " and APEX+" : "") + ".",
                "",
                claimable > 0
                        ? "&aReady: &f" + claimable
                        : "&7Nothing ready to claim.",
                "",
                claimable > 0 ? "&eClick to claim all" : "&8No action",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        if (claimable > 0) addGlint(claimAll);
        inv.setItem(49, claimAll);

        inv.setItem(51, createItem(Material.EXP_BOTTLE, 0, "&bPage " + page + " &8/ &b" + maxPage,
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&7Showing tiers &f" + startLvl + " &7– &f"
                        + Math.min(startLvl + 8, BattlePassRewardTable.MAX_LEVEL),
                "&7Your level: &e" + currentLvl,
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        p.openInventory(inv);
    }

    private ItemStack getTierMarker(int level, boolean unlocked, boolean isCurrent) {
        short data;
        String name;
        List<String> lore = new ArrayList<>();
        lore.add(color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        if (isCurrent) {
            data = 1; // orange
            name = "&6&l▸ Tier " + level + " ▸";
            lore.add(color("&7You are here."));
        } else if (unlocked) {
            data = 5; // lime
            name = "&aTier " + level;
            lore.add(color("&aReached"));
        } else {
            data = 15; // black
            name = "&8Tier " + level;
            lore.add(color("&7Locked — keep earning XP."));
        }
        lore.add(color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        ItemStack pane = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(name));
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            pane.setItemMeta(meta);
        }
        if (isCurrent) addGlint(pane);
        return pane;
    }

    private ItemStack getRewardIcon(int level, boolean isPremium, boolean unlocked, boolean claimed, boolean hasAccess) {
        String track = isPremium ? "&6APEX+" : "&7Free";
        String rewardName = plugin.getApexPassManager().getRewardName(level, isPremium);
        String cleanReward = ChatColor.stripColor(color(rewardName));

        if (!unlocked) {
            return createItem(Material.STAINED_GLASS_PANE, 7, "&8Tier " + level + " — Locked",
                    "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                    "&7Track: " + track,
                    "&7Reward: &f" + cleanReward,
                    "",
                    "&7Reach &fTier " + level + " &7to unlock.",
                    "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        }

        if (claimed) {
            return createItem(Material.STAINED_GLASS_PANE, 5, "&aTier " + level + " — Claimed",
                    "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                    "&7Track: " + track,
                    "&7Reward: &8&m" + cleanReward,
                    "",
                    "&aAlready collected.",
                    "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        }

        if (isPremium && !hasAccess) {
            return createItem(Material.GOLD_BLOCK, 0, "&6Tier " + level + " — APEX+ only",
                    "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                    "&7You reached this tier, but",
                    "&7premium loot needs APEX+.",
                    "",
                    "&7Reward: &f" + cleanReward,
                    "",
                    "&estore.theapex.gg",
                    "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        }

        Material iconMat = plugin.getApexPassManager().getRewardIcon(level, isPremium);
        if (iconMat == null || iconMat == Material.AIR) {
            iconMat = isPremium ? Material.GOLD_INGOT : Material.CHEST;
        }
        ItemStack claimable = createItem(iconMat, 0,
                (isPremium ? "&6" : "&e") + "Tier " + level + " — " + cleanReward,
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&7Track: " + track,
                "",
                "&aClick to claim",
                "&7Loot goes to your inventory.",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
        addGlint(claimable);
        return claimable;
    }

    private ItemStack buildPlayerHub(Player p, int level, int xp, int reqXp, boolean hasPlus, int claimable) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(p.getName());
        meta.setDisplayName(color("&6&lYour Pass"));

        List<String> lore = new ArrayList<>();
        lore.add(color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(color("&8┃ &7Pass: " + (hasPlus ? "&6APEX+" : "&fFree")));
        lore.add(color("&8┃ &7Tier: &e" + level + "&7/&e" + plugin.getPlayerDataManager().getMaxBattlePassLevel()));
        lore.add(color("&8┃ &7Claimable: " + (claimable > 0 ? "&a" + claimable : "&7None")));
        lore.add("");

        if (level >= plugin.getPlayerDataManager().getMaxBattlePassLevel()) {
            lore.add(color("&aMax tier reached."));
        } else {
            int bars = 16;
            double progress = reqXp <= 0 ? 1.0 : (double) xp / (double) reqXp;
            int filled = (int) Math.round(bars * Math.max(0.0, Math.min(1.0, progress)));
            StringBuilder bar = new StringBuilder("&8[");
            for (int i = 0; i < bars; i++) {
                bar.append(i < filled ? "&a|" : "&7|");
            }
            bar.append("&8]");
            lore.add(color("&7XP to tier &e" + (level + 1) + "&7:"));
            lore.add(color(bar.toString()));
            lore.add(color("&f" + xp + "&8/&f" + reqXp));
        }

        if (!hasPlus) {
            lore.add("");
            lore.add(color("&6Click &7→ upgrade at store"));
            lore.add(color("&estore.theapex.gg"));
        }
        lore.add(color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));

        meta.setLore(lore);
        skull.setItemMeta(meta);
        return skull;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView() == null || e.getView().getTitle() == null) return;
        String title = ChatColor.stripColor(e.getView().getTitle());
        if (title == null || !title.contains(TITLE_MARK)) return;
        e.setCancelled(true);

        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;

        int slot = e.getSlot();
        int page = pageCache.getOrDefault(p.getUniqueId(), 1);
        int maxPage = getMaxPage();

        if (slot == 4 && !plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId())) {
            p.closeInventory();
            p.sendMessage(color("&6&lAPEX+ &8» &7Upgrade at &estore.theapex.gg"));
            p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1f, 1.4f);
            return;
        }

        if (slot == 45 && page > 1) {
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 0.8f);
            openPage(p, page - 1);
            return;
        }

        if (slot == 53 && page < maxPage) {
            p.playSound(p.getLocation(), Sound.CLICK, 1f, 1.2f);
            openPage(p, page + 1);
            return;
        }

        if (slot == 49) {
            int currentLvl = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());
            boolean hasPlus = plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId());
            if (countClaimableRewards(p, currentLvl, hasPlus) <= 0) {
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }
            p.playSound(p.getLocation(), Sound.LEVEL_UP, 1f, 1.5f);
            plugin.getApexPassManager().tryClaimReward(p);
            openPage(p, page);
            return;
        }

        boolean isFreeRow = slot >= 9 && slot <= 17;
        boolean isPremRow = slot >= 27 && slot <= 35;
        if (!isFreeRow && !isPremRow) return;

        int index = slot % 9;
        int level = ((page - 1) * 9) + 1 + index;
        int currentLvl = plugin.getPlayerDataManager().getApexLevel(p.getUniqueId());

        if (level > BattlePassRewardTable.MAX_LEVEL || level > currentLvl) {
            p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
            return;
        }

        if (isPremRow) {
            if (!plugin.getPlayerDataManager().hasApexPlus(p.getUniqueId())) {
                p.sendMessage(color("&c&lAPEX+ &8» &7Premium track needs APEX+ — &estore.theapex.gg"));
                p.playSound(p.getLocation(), Sound.VILLAGER_NO, 1f, 1f);
                return;
            }
            if (plugin.getPlayerDataManager().hasClaimedPremiumReward(p.getUniqueId(), level)) return;
            plugin.getApexPassManager().claimSingleReward(p, level, true);
        } else {
            if (plugin.getPlayerDataManager().hasClaimedPassReward(p.getUniqueId(), level)) return;
            plugin.getApexPassManager().claimSingleReward(p, level, false);
        }

        p.playSound(p.getLocation(), Sound.ORB_PICKUP, 1f, 1.6f);
        openPage(p, page);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView() == null || e.getView().getTitle() == null) return;
        String title = ChatColor.stripColor(e.getView().getTitle());
        if (title == null || !title.contains(TITLE_MARK)) return;

        int top = e.getView().getTopInventory().getSize();
        for (int raw : e.getRawSlots()) {
            if (raw < top) {
                e.setCancelled(true);
                return;
            }
        }
    }

    private int getMaxPage() {
        return (BattlePassRewardTable.MAX_LEVEL + 8) / 9;
    }

    private int countClaimableRewards(Player player, int level, boolean hasPlus) {
        int claimable = 0;
        for (int i = 1; i <= level; i++) {
            if (!plugin.getPlayerDataManager().hasClaimedPassReward(player.getUniqueId(), i)) {
                claimable++;
            }
            if (hasPlus && !plugin.getPlayerDataManager().hasClaimedPremiumReward(player.getUniqueId(), i)) {
                claimable++;
            }
        }
        return claimable;
    }

    private ItemStack glass(short data) {
        return createItem(Material.STAINED_GLASS_PANE, data, " ");
    }

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private ItemStack createItem(Material mat, int data, String name, String... lore) {
        ItemStack item = new ItemStack(mat, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(name));
            if (lore != null && lore.length > 0) {
                List<String> finalLore = new ArrayList<>();
                for (String l : lore) finalLore.add(color(l));
                meta.setLore(finalLore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    private void addGlint(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            item.setItemMeta(meta);
        }
    }
}
