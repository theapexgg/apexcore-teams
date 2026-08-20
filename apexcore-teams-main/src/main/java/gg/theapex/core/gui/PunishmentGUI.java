package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.managers.PunishmentManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.*;

public class PunishmentGUI implements Listener {

    private final ApexCore plugin;
    private final PunishmentManager manager;
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    public PunishmentGUI(ApexCore plugin) {
        this.plugin  = plugin;
        this.manager = plugin.getPunishmentManager();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void openBanMenu(Player staff, String targetName) {
        openMenu(staff, targetName, Punishment.Type.BAN);
    }

    public void openMuteMenu(Player staff, String targetName) {
        openMenu(staff, targetName, Punishment.Type.MUTE);
    }

    private void openMenu(Player staff, String targetName, Punishment.Type type) {
        UUID targetUUID = Bukkit.getOfflinePlayer(targetName).getUniqueId();

        Map<Integer, String> slotToCategory = new LinkedHashMap<>();
        PunishHolder holder = new PunishHolder(type, targetName, targetUUID, slotToCategory);
        Inventory inv = Bukkit.createInventory(holder, 54,
                ChatUtil.color("&8" + type.name() + ": &f" + targetName));

        fillBorder(inv);

        // Player skull
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta skM = (SkullMeta) skull.getItemMeta();
        skM.setOwner(targetName);
        skM.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + targetName);
        List<String> skLore = new ArrayList<>();
        skLore.add(ChatColor.GRAY + "Type: " + ChatColor.WHITE + type.name());
        Punishment active = manager.getActivePunishment(targetUUID, type);
        if (active != null) {
            if (active.isPermanent()) {
                skLore.add(ChatColor.RED + "Active: Permanent " + type.name());
            } else {
                skLore.add(ChatColor.YELLOW + "Active: " + manager.formatDuration(manager.getRemainingMs(active))
                        + " remaining");
                if (manager.wasSentenceReduced(active)) {
                    skLore.add(ChatColor.GRAY + "Originally: " + manager.formatDuration(
                            manager.getOriginalSentenceMs(active)));
                }
            }
        }
        skLore.add(ChatColor.GRAY + "Categories below = next offence if you punish.");
        skM.setLore(skLore);
        skull.setItemMeta(skM);
        inv.setItem(4, skull);

        // Category buttons — ladders only for ban, separate for mute if needed
        // Show all ladder categories; staff picks the appropriate punishment type
        int[] slots = {
                10,11,12,13,14,15,16,
                19,20,21,22,23,24,25,
                28,29,30,31,32,33,34,
                37,38,39,40,41,42,43
        };

        Set<String> categories = new LinkedHashSet<>();
        if (type == Punishment.Type.BAN) {
            categories.addAll(manager.getCategories());
            categories.addAll(manager.getBanTemplates().keySet());
        } else if (type == Punishment.Type.MUTE) {
            categories.addAll(manager.getMuteCategories());
            categories.addAll(manager.getMuteTemplates().keySet());
        }

        int idx = 0;
        for (String category : categories) {
            if (idx >= slots.length) break;

            long duration  = manager.getNextDuration(targetUUID, category, type);
            int  nextTier  = manager.getNextTier(targetUUID, category, type);
            int  maxTier   = manager.getLadderSize(category, type);
            boolean isLadder = type == Punishment.Type.MUTE
                    ? manager.getMuteLadders().containsKey(category)
                    : manager.getLadders().containsKey(category);

            short clayData = (type == Punishment.Type.BAN) ? (short) 14 : (short) 4;
            ItemStack item = new ItemStack(Material.STAINED_CLAY, 1, clayData);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(ChatUtil.color(
                    (type == Punishment.Type.BAN ? "&c&l" : "&e&l") + category));

            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.DARK_GRAY + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
            if (isLadder) {
                lore.add(ChatColor.GRAY + "Tier: " + ChatColor.YELLOW + nextTier
                        + ChatColor.GRAY + " / " + maxTier);
            }
            lore.add(ChatColor.GRAY + "If issued now: " + ChatColor.GOLD
                    + manager.formatDuration(duration));
            lore.add("");
            lore.add(ChatColor.YELLOW + "Click to punish.");
            meta.setLore(lore);
            item.setItemMeta(meta);

            inv.setItem(slots[idx], item);
            slotToCategory.put(slots[idx], category);
            idx++;
        }

        staff.openInventory(inv);
        staff.playSound(staff.getLocation(), org.bukkit.Sound.CHEST_OPEN, 1f, 1f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof PunishHolder)) return;
        e.setCancelled(true);

        ItemStack item = e.getCurrentItem();
        if (item == null || item.getType() == Material.AIR
                || item.getType() == Material.STAINED_GLASS_PANE
                || item.getType() == Material.SKULL_ITEM) return;
        if (e.getClickedInventory() != e.getInventory()) return;

        Player staff = (Player) e.getWhoClicked();
        if (isOnCooldown(staff)) return;

        PunishHolder holder = (PunishHolder) e.getInventory().getHolder();
        String category = holder.slotToCategory.get(e.getSlot());
        if (category == null) return;

        staff.closeInventory();
        manager.issueLadderPunishment(
                holder.targetName, holder.targetUUID, staff, holder.type, category
        );
        staff.playSound(staff.getLocation(), Sound.ANVIL_LAND, 0.6f, 1.2f);
    }

    private boolean isOnCooldown(Player p) {
        long last = cooldowns.getOrDefault(p.getUniqueId(), 0L);
        if (System.currentTimeMillis() - last < 500) return true;
        cooldowns.put(p.getUniqueId(), System.currentTimeMillis());
        return false;
    }

    private void fillBorder(Inventory inv) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta meta = glass.getItemMeta();
        meta.setDisplayName(" ");
        glass.setItemMeta(meta);
        int size = inv.getSize();
        for (int i = 0; i < 9; i++) inv.setItem(i, glass);
        for (int i = size - 9; i < size; i++) inv.setItem(i, glass);
        for (int i = 9; i < size - 9; i += 9) {
            inv.setItem(i, glass);
            inv.setItem(i + 8, glass);
        }
    }

    // ── Holder ──────────────────────────────────
    public static class PunishHolder implements InventoryHolder {
        public final Punishment.Type   type;
        public final String            targetName;
        public final UUID              targetUUID;
        public final Map<Integer, String> slotToCategory;

        public PunishHolder(Punishment.Type type, String targetName,
                            UUID targetUUID, Map<Integer, String> slotToCategory) {
            this.type           = type;
            this.targetName     = targetName;
            this.targetUUID     = targetUUID;
            this.slotToCategory = slotToCategory;
        }

        @Override public Inventory getInventory() { return null; }
    }
}
