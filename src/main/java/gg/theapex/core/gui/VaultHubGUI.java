package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;

public class VaultHubGUI implements Listener {

    private final ApexCore plugin;
    private static final String UI_TITLE = ChatColor.translateAlternateColorCodes('&', "&8&lYour Storage Vaults");
    // Definer slots centralt så de er nemme at ændre ét sted
    private final int[] vaultSlots = {21, 22, 23, 30, 31, 32};

    public VaultHubGUI(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void openHub(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, UI_TITLE);
        int unlockedVaults = plugin.getVaultManager().getTotalUnlockedVaults(player);

        // UI Border
        ItemStack filler = new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 15).setName(" ").build();
        for (int i = 0; i < 54; i++) {
            if (i < 9 || i > 44 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, filler);
            }
        }

        // Vault Placements
        for (int i = 0; i < vaultSlots.length; i++) {
            int vaultId = i + 1;
            boolean isUnlocked = vaultId <= unlockedVaults;

            ItemStack vaultIcon;
            if (isUnlocked) {
                vaultIcon = new ItemBuilder(Material.ENDER_CHEST)
                        .setName("&a&lVault #" + vaultId)
                        .setLore("&7Capacity: &f54 Slots", "&7Status: &aUnlocked", "", "&eClick to open!")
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

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1.0f, 1.0f);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!event.getView().getTitle().equals(UI_TITLE)) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        int slot = event.getSlot();

        // Dynamisk mapping af slot til Vault ID
        int clickedVaultId = -1;
        for (int i = 0; i < vaultSlots.length; i++) {
            if (slot == vaultSlots[i]) {
                clickedVaultId = i + 1;
                break;
            }
        }

        if (clickedVaultId != -1) {
            int unlockedVaults = plugin.getVaultManager().getTotalUnlockedVaults(player);

            if (clickedVaultId <= unlockedVaults) {
                player.closeInventory();
                plugin.getVaultManager().openVault(player, clickedVaultId);
                player.playSound(player.getLocation(), Sound.ENDERMAN_TELEPORT, 1.0f, 1.2f);
            } else {
                player.closeInventory();
                player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1.0f, 1.0f);
                sendUpsellMessage(player, clickedVaultId);
            }
        }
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
