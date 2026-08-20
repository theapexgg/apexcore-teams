package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.Punishment;
import gg.theapex.core.managers.JailManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.*;

public class JailGUI implements Listener {

    private final ApexCore plugin;
    private final JailManager jailManager;
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    public JailGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.jailManager = plugin.getJailManager();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void openSetLocation(Player player) {
        JailHolder holder = new JailHolder(MenuType.SETUP, null, null);
        Inventory inv = Bukkit.createInventory(holder, 27, ChatUtil.color("&8Jail Setup"));

        fillBorder(inv);

        inv.setItem(13, createItem(Material.BEACON, "&a&lSet Jail Location",
                "&7Click to set the jail spawn",
                "&7at your current location."));

        player.openInventory(inv);
    }

    public void openGlobalSettings(Player player) {
        JailHolder holder = new JailHolder(MenuType.SETTINGS, null, null);
        Inventory inv = Bukkit.createInventory(holder, 45, ChatUtil.color("&8Jail Settings"));

        fillBorder(inv);

        String locStr = formatLoc(jailManager.getJailLocation());
        inv.setItem(4, createItem(Material.COMPASS, "&e&lJail Location", "&7Current: &f" + locStr, "", "&eClick to update location"));

        inv.setItem(20, createToggleItem("break-blocks", Material.COBBLESTONE, "Block Breaking"));
        inv.setItem(21, createToggleItem("place-blocks", Material.STONE, "Block Placing"));
        inv.setItem(22, createToggleItem("drop-items", Material.HOPPER, "Item Dropping"));
        inv.setItem(23, createToggleItem("pickup-items", Material.CHEST, "Item Pickup"));
        inv.setItem(24, createToggleItem("chatting", Material.BOOK_AND_QUILL, "Chatting"));

        player.openInventory(inv);
    }

    public void openPlayerJailMenu(Player admin, Player target) {
        JailHolder holder = new JailHolder(MenuType.JAIL_PLAYER, target.getUniqueId(), target.getName());
        Inventory inv = Bukkit.createInventory(holder, 45, ChatUtil.color("&8Jail: &8" + target.getName()));

        fillBorder(inv);

        int credits = jailManager.getRequiredCredits(target.getUniqueId());

        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        meta.setOwner(target.getName());
        meta.setDisplayName(ChatUtil.color("&e&lTarget: &f" + target.getName()));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&7Credits Required: &f" + credits));
        lore.add("");
        lore.add(ChatUtil.color("&7Click confirm below to"));
        lore.add(ChatUtil.color("&7jail this player."));
        meta.setLore(lore);
        skull.setItemMeta(meta);
        inv.setItem(13, skull);

        inv.setItem(29, createClayItem(5, "&a&lCONFIRM JAIL",
                "&7Jail player &f" + target.getName(),
                "&7for &fManual Jail&7."));

        inv.setItem(33, createClayItem(14, "&c&lCANCEL", "&7Cancel and close."));

        admin.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getInventory() == null || !(e.getInventory().getHolder() instanceof JailHolder)) return;

        e.setCancelled(true);

        if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;
        if (e.getClickedInventory() != e.getInventory()) return;

        Player p = (Player) e.getWhoClicked();
        JailHolder holder = (JailHolder) e.getInventory().getHolder();

        if (isOnCooldown(p)) return;

        int slot = e.getSlot();

        if (e.getCurrentItem().getType() == Material.STAINED_CLAY && slot == 33) {
            p.closeInventory();
            playSound(p, Sound.CLICK);
            return;
        }

        playSound(p, Sound.CLICK);

        switch (holder.type) {
            case SETUP:
                if (slot == 13) {
                    jailManager.setJailLocation(p.getLocation());
                    p.closeInventory();
                    p.sendMessage(ChatUtil.color("&a&lSUCCESS! &aJail location set."));
                    playSound(p, Sound.NOTE_PLING);
                }
                break;

            case SETTINGS:
                if (slot == 4) {
                    jailManager.setJailLocation(p.getLocation());
                    p.sendMessage(ChatUtil.color("&aJail location updated to current position!"));
                    playSound(p, Sound.NOTE_PLING);
                    openGlobalSettings(p);
                }
                else if (slot == 20) handleToggle(p, "break-blocks");
                else if (slot == 21) handleToggle(p, "place-blocks");
                else if (slot == 22) handleToggle(p, "drop-items");
                else if (slot == 23) handleToggle(p, "pickup-items");
                else if (slot == 24) handleToggle(p, "chatting");
                break;

            case JAIL_PLAYER:
                if (slot == 29) {
                    if (holder.targetUUID == null || holder.targetName == null) {
                        p.sendMessage(ChatUtil.color("&cError: Target data lost."));
                        p.closeInventory();
                        return;
                    }

                    plugin.getPunishmentManager().issuePunishment(
                            holder.targetName,
                            holder.targetUUID,
                            p,
                            Punishment.Type.BAN,
                            "Manual Jail",
                            -1L
                    );

                    p.closeInventory();
                    playSound(p, Sound.ENDERDRAGON_GROWL);
                }
                break;
        }
    }

    private void handleToggle(Player p, String flag) {
        boolean current = jailManager.getGlobalFlag(flag);
        jailManager.setGlobalFlag(flag, !current);

        if (!current) playSound(p, Sound.NOTE_PLING);
        else playSound(p, Sound.NOTE_BASS);

        openGlobalSettings(p);
    }

    private void fillBorder(Inventory inv) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) 15);
        ItemMeta meta = glass.getItemMeta();
        meta.setDisplayName(" ");
        glass.setItemMeta(meta);

        int size = inv.getSize();

        for (int i = 0; i < 9; i++) inv.setItem(i, glass);
        for (int i = size - 9; i < size; i++) inv.setItem(i, glass);
        for (int i = 0; i < size; i += 9) {
            inv.setItem(i, glass);
            inv.setItem(i + 8, glass);
        }
    }

    private ItemStack createToggleItem(String flag, Material mat, String name) {
        boolean enabled = jailManager.getGlobalFlag(flag);
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&6" + name));

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8Toggle Setting"));
        lore.add("");
        lore.add(ChatUtil.color("&7Status: " + (enabled ? "&a&lENABLED" : "&c&lDISABLED")));
        lore.add("");
        lore.add(ChatUtil.color(enabled ? "&eClick to &cdisable" : "&eClick to &aenable"));
        meta.setLore(lore);

        if (enabled) {
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }

        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createItem(Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));

        List<String> l = new ArrayList<>();
        for (String s : lore) l.add(ChatUtil.color(s));
        meta.setLore(l);

        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createClayItem(int data, String name, String... lore) {
        ItemStack item = new ItemStack(Material.STAINED_CLAY, 1, (short) data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));

        List<String> l = new ArrayList<>();
        for (String s : lore) l.add(ChatUtil.color(s));
        meta.setLore(l);

        item.setItemMeta(meta);
        return item;
    }

    private String formatLoc(org.bukkit.Location loc) {
        if (loc == null) return "Not Set";
        return loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ();
    }

    private boolean isOnCooldown(Player p) {
        if (cooldowns.containsKey(p.getUniqueId())) {
            if (System.currentTimeMillis() - cooldowns.get(p.getUniqueId()) < 250) return true;
        }
        cooldowns.put(p.getUniqueId(), System.currentTimeMillis());
        return false;
    }

    private void playSound(Player p, Sound s) {
        try {
            p.playSound(p.getLocation(), s, 1f, 1f);
        } catch (Exception ignored) {}
    }

    private enum MenuType { SETUP, SETTINGS, JAIL_PLAYER }

    private static class JailHolder implements InventoryHolder {
        private final MenuType type;
        private final UUID targetUUID;
        private final String targetName;

        public JailHolder(MenuType type, UUID targetUUID, String targetName) {
            this.type = type;
            this.targetUUID = targetUUID;
            this.targetName = targetName;
        }

        @Override
        public Inventory getInventory() { return null; }
    }
}
