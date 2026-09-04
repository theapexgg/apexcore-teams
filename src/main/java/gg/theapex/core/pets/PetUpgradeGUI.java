package gg.theapex.core.pets;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.ItemBuilder;
import gg.theapex.core.utils.SkullTextureUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class PetUpgradeGUI implements Listener {

    private final ApexCore plugin;

    // Track who has the upgrade GUI open and what item they're upgrading
    // UUID -> snapshot of the pet item from their hand at open time
    private final Map<UUID, ItemStack> pendingUpgrades = new HashMap<>();

    // Upgrade costs per target level (cost to reach that level)
    // Level 2 costs 5000, Level 3 costs 10000
    private static final Map<Integer, Integer> UPGRADE_COSTS = new HashMap<>();
    static {
        UPGRADE_COSTS.put(2, 5000);
        UPGRADE_COSTS.put(3, 10000);
    }

    private static final String GUI_TITLE = ChatUtil.color("&8[&6&lPET UPGRADE&8]");

    public PetUpgradeGUI(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    // ─────────────────────────────────────────────
    // OPEN GUI
    // ─────────────────────────────────────────────

    public void openUpgradeGUI(Player player) {
        plugin.getPetManager().ensureRepairedPetInHand(player);
        ItemStack hand = player.getItemInHand();

        if (hand == null || hand.getType() == Material.AIR) {
            player.sendMessage(ChatUtil.color("&cHold your pet item to upgrade it."));
            return;
        }

        NBTItem nbt = new NBTItem(hand);
        if (!nbt.hasKey("apex_pet")) {
            player.sendMessage(ChatUtil.color("&cThat is not a pet item."));
            return;
        }

        int level = nbt.getInteger("apex_pet_lvl");
        if (level >= 3) {
            player.sendMessage(ChatUtil.color("&cYour pet is already &lMax Level&c!"));
            return;
        }

        PetType type = PetType.valueOf(nbt.getString("apex_pet"));
        int targetLevel = level + 1;
        int cost = UPGRADE_COSTS.getOrDefault(targetLevel, 0);

        // Snapshot the item so we can verify it hasn't been swapped when they click confirm
        pendingUpgrades.put(player.getUniqueId(), hand.clone());

        Inventory gui = Bukkit.createInventory(null, 27, GUI_TITLE);

        // Filler
        ItemStack filler = new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 7)
                .setName("&8").build();
        for (int i = 0; i < 27; i++) gui.setItem(i, filler);

        // Pet preview (center top)
        ItemStack petPreview = plugin.getPetManager().createPetItem(type, level);
        ItemStack profileSource = petPreview.clone();
        ItemMeta previewMeta = petPreview.getItemMeta();
        List<String> previewLore = previewMeta.getLore() == null ? new ArrayList<>() : previewMeta.getLore();
        previewLore.add("");
        previewLore.add(ChatUtil.color("&7Upgrading to: &eLvl " + targetLevel));
        previewLore.add(ChatUtil.color("&7Cost: &6$" + String.format("%,d", cost)));
        previewMeta.setLore(previewLore);
        petPreview.setItemMeta(previewMeta);
        SkullTextureUtil.reapplyAfterMetaWrite(petPreview, profileSource);
        gui.setItem(13, petPreview);

        // CONFIRM — Green block (slot 11)
        ItemStack confirm = new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 5)
                .setName("&a&lCONFIRM UPGRADE")
                .setLore(
                        "&7Upgrade to &eLvl " + targetLevel,
                        "&7Cost: &6$" + String.format("%,d", cost),
                        "",
                        "&aClick to confirm!"
                ).build();
        gui.setItem(11, confirm);

        // CANCEL — Red block (slot 15)
        ItemStack cancel = new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 14)
                .setName("&c&lCANCEL")
                .setLore("&7Click to cancel the upgrade.").build();
        gui.setItem(15, cancel);

        player.openInventory(gui);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.2f);
    }

    // ─────────────────────────────────────────────
    // CLICK HANDLER
    // ─────────────────────────────────────────────

    @EventHandler
    public void onGUIClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        if (!event.getView().getTitle().equals(GUI_TITLE)) return;
        event.setCancelled(true);

        if (!pendingUpgrades.containsKey(player.getUniqueId())) return;

        int slot = event.getRawSlot();

        if (slot == 11) {
            // CONFIRM
            handleConfirm(player);
        } else if (slot == 15) {
            // CANCEL
            player.closeInventory();
            player.sendMessage(ChatUtil.color("&7Upgrade cancelled."));
            player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.8f);
        }
    }

    @EventHandler
    public void onGUIClose(InventoryCloseEvent event) {
        // Clean up pending state if player closes without clicking
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();
        if (event.getView().getTitle().equals(GUI_TITLE)) {
            pendingUpgrades.remove(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onGUIDrag(InventoryDragEvent event) {
        if (event.getView() == null || !GUI_TITLE.equals(event.getView().getTitle())) return;
        int top = event.getView().getTopInventory().getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < top) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // ─────────────────────────────────────────────
    // CONFIRM LOGIC
    // ─────────────────────────────────────────────

    private void handleConfirm(Player player) {
        ItemStack snapshot = pendingUpgrades.remove(player.getUniqueId());
        player.closeInventory();

        // Verify item in hand hasn't been swapped since GUI opened
        ItemStack currentHand = player.getItemInHand();
        if (currentHand == null || currentHand.getType() == Material.AIR) {
            player.sendMessage(ChatUtil.color("&cUpgrade failed: pet item not in hand."));
            return;
        }

        NBTItem currentNBT = new NBTItem(currentHand);
        NBTItem snapshotNBT = new NBTItem(snapshot);
        if (!currentNBT.hasKey("apex_pet") ||
                !currentNBT.getString("apex_pet").equals(snapshotNBT.getString("apex_pet")) ||
                currentNBT.getInteger("apex_pet_lvl") != snapshotNBT.getInteger("apex_pet_lvl")) {
            player.sendMessage(ChatUtil.color("&cUpgrade failed: item mismatch. Please try again."));
            return;
        }

        int level = currentNBT.getInteger("apex_pet_lvl");
        int targetLevel = level + 1;
        int cost = UPGRADE_COSTS.getOrDefault(targetLevel, 0);

        // Economy check — hook your vault/economy provider here
        if (!plugin.getEconomyManager().has(player, cost)) {
            player.sendMessage(ChatUtil.color(
                    "&cInsufficient funds! You need &6$" + String.format("%,d", cost) +
                            " &cto upgrade. You have &6$" + String.format("%,.0f", plugin.getEconomyManager().getBalance(player)) + "&c."
            ));
            player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            return;
        }

        // Deduct cost
        plugin.getEconomyManager().withdraw(player, cost);

        // Apply upgrade
        PetType type = PetType.valueOf(currentNBT.getString("apex_pet"));
        ItemStack upgraded = plugin.getPetManager().createPetItem(type, targetLevel);
        player.setItemInHand(upgraded);

        // Feedback
        player.sendMessage(ChatUtil.color("&6&lPET &8» &aUpgraded &l" + type.name() + " Pet &ato &eLvl " + targetLevel + "&a!"));
        player.sendMessage(ChatUtil.color("&6&lPET &8» &6-$" + String.format("%,d", cost) + " &7deducted."));
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 1f, 1f);
    }

    public static int getUpgradeCost(int targetLevel) {
        return UPGRADE_COSTS.getOrDefault(targetLevel, 0);
    }
}
