package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;

public class VaultHubGUI implements Listener {

    private final ApexCore plugin;
    public static final String UI_TITLE = ChatUtil.color("&8&lPrivate Vaults");
    private static final int SLOT_CLOSE = 49;
    private final int[] vaultSlots = {21, 22, 23, 30, 31, 32};

    public static final class HubHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public VaultHubGUI(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void openHub(Player player) {
        openHub(player, false);
    }

    /** Reopen after Esc from a personal vault. Skips combat, quit, cursor items, and other GUIs. */
    public void openAfterVaultClose(Player player) {
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (!plugin.isEnabled() || !player.isOnline() || player.isDead()) return;
                if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player)) return;
                if (plugin.getVaultManager() != null && plugin.getVaultManager().hasOpenOrPendingVault(player)) return;
                if (hasCursorItem(player)) return;
                if (!isIdleInventory(player)) return;
                openHub(player, true);
            }
        }, 2L);
    }

    private void openHub(Player player, boolean returning) {
        Inventory inv = Bukkit.createInventory(new HubHolder(), 54, UI_TITLE);
        int unlockedVaults = plugin.getVaultManager().getTotalUnlockedVaults(player);

        ItemStack filler = new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 15).setName(" ").build();
        for (int i = 0; i < 54; i++) {
            if (i < 9 || i > 44 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, filler);
            }
        }

        inv.setItem(4, new ItemBuilder(Material.ENDER_CHEST)
                .setName("&6&lPrivate Vaults")
                .setLore(
                        "&7Click a chest to open it.",
                        "&7Esc from a vault returns here.")
                .build());

        for (int i = 0; i < vaultSlots.length; i++) {
            int vaultId = i + 1;
            boolean isUnlocked = vaultId <= unlockedVaults;

            ItemStack vaultIcon;
            if (isUnlocked) {
                vaultIcon = new ItemBuilder(Material.ENDER_CHEST)
                        .setName("&a&lVault #" + vaultId)
                        .setLore("&7Capacity: &f54 Slots", "&7Status: &aUnlocked", "",
                                "&eClick to open", "&7Esc returns here")
                        .build();
            } else {
                vaultIcon = new ItemBuilder(Material.MINECART)
                        .setName("&c&lVault #" + vaultId + " &7(Locked)")
                        .setLore("&7Capacity: &f54 Slots", "&7Status: &cLocked", "",
                                "&7Needs " + requiredRankLabel(vaultId), "&7store.theapex.gg")
                        .build();
            }
            inv.setItem(vaultSlots[i], vaultIcon);
        }

        inv.setItem(SLOT_CLOSE, new ItemBuilder(Material.BARRIER)
                .setName("&cClose")
                .setLore("&7Exit vaults.")
                .build());

        player.openInventory(inv);
        if (returning) {
            player.playSound(player.getLocation(), Sound.CLICK, 0.8f, 1.2f);
        } else {
            player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1.0f, 1.0f);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!isHub(event.getView())) return;
        event.setCancelled(true);

        Player player = (Player) event.getWhoClicked();
        int slot = event.getSlot();
        if (event.getClickedInventory() == null
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }

        if (slot == SLOT_CLOSE) {
            player.playSound(player.getLocation(), Sound.CLICK, 0.7f, 0.8f);
            Bukkit.getScheduler().runTask(plugin, new Runnable() {
                @Override
                public void run() {
                    if (player.isOnline()) player.closeInventory();
                }
            });
            return;
        }

        int clickedVaultId = -1;
        for (int i = 0; i < vaultSlots.length; i++) {
            if (slot == vaultSlots[i]) {
                clickedVaultId = i + 1;
                break;
            }
        }

        if (clickedVaultId == -1) return;

        int unlockedVaults = plugin.getVaultManager().getTotalUnlockedVaults(player);
        if (clickedVaultId <= unlockedVaults) {
            if (plugin.getCombatManager() != null && plugin.getCombatManager().isTagged(player)) {
                player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1.0f, 1.0f);
                player.sendMessage(ChatColor.RED + "You cannot use this command while in combat!");
                return;
            }
            plugin.getVaultManager().openVault(player, clickedVaultId);
            player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1.0f, 1.2f);
        } else {
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1.0f, 1.0f);
            sendUpsellMessage(player, clickedVaultId);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (isHub(event.getView())) event.setCancelled(true);
    }

    private static boolean isHub(InventoryView view) {
        if (view == null || view.getTopInventory() == null) return false;
        return view.getTopInventory().getHolder() instanceof HubHolder
                || UI_TITLE.equals(view.getTitle());
    }

    private static boolean isIdleInventory(Player player) {
        InventoryView view = player.getOpenInventory();
        if (view == null) return true;
        InventoryType type = view.getType();
        return type == InventoryType.CRAFTING || type == InventoryType.CREATIVE;
    }

    private static boolean hasCursorItem(Player player) {
        ItemStack cursor = player.getItemOnCursor();
        return cursor != null && cursor.getType() != Material.AIR && cursor.getAmount() > 0;
    }

    /** Vault 1 is free. 2–3 Warrior, 4 Vanguard, 5 Serpent, 6 APEX. */
    private static String requiredRankLabel(int vaultId) {
        if (vaultId >= 6) return "&6APEX";
        if (vaultId == 5) return "&aSerpent";
        if (vaultId == 4) return "&dVanguard";
        return "&bWarrior";
    }

    private void sendUpsellMessage(Player player, int vaultId) {
        player.sendMessage(ChatColor.translateAlternateColorCodes('&', "&8[&6APEX&8] &cYou do not have access to &lVault #" + vaultId + "&c!"));

        TextComponent upsell = new TextComponent(ChatColor.translateAlternateColorCodes('&', "&8[&6APEX&8] &e&nClick here to upgrade your rank and unlock it!"));
        upsell.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, "https://store.theapex.gg"));
        upsell.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(ChatColor.GREEN + "Click to visit the web store!").create()));

        player.spigot().sendMessage(upsell);
    }
}
