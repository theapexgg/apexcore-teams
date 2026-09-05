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

public class PetRepairGUI implements Listener {

    private final ApexCore plugin;

    private static final String GUI_TITLE = ChatUtil.color("&8[&6&lPET REPAIR&8]");

    // Track open GUIs: UUID → snapshot of item at open time
    private final Map<UUID, ItemStack> pendingRepairs = new HashMap<>();

    // Durability bar slots (9 slots across row 2: slots 9–17)
    private static final int[] DUR_BAR_SLOTS = {9, 10, 11, 12, 13, 14, 15, 16, 17};
    // Pet preview slot
    private static final int PREVIEW_SLOT = 4;
    // Confirm / Cancel slots
    private static final int CONFIRM_SLOT  = 20;
    private static final int CANCEL_SLOT   = 24;
    // Info slot (center bottom row)
    private static final int INFO_SLOT     = 22;

    public PetRepairGUI(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    // ── Open ─────────────────────────────────────────────────────────────────

    public void open(Player player) {
        plugin.getPetManager().ensureRepairedPetInHand(player);
        ItemStack hand = player.getItemInHand();

        if (hand == null || hand.getType() == Material.AIR) {
            player.sendMessage(ChatUtil.color("&cHold your pet item to repair it."));
            return;
        }

        NBTItem nbt = new NBTItem(hand);
        if (!nbt.hasKey("apex_pet")) {
            player.sendMessage(ChatUtil.color("&cThat is not a pet item."));
            return;
        }

        PetType type  = PetType.valueOf(nbt.getString("apex_pet"));
        if (type == PetType.LION) {
            player.sendMessage(ChatUtil.color("&6&lPET &8» &cThe Lion pet was retired. Keep it as a trophy."));
            return;
        }
        int level     = nbt.getInteger("apex_pet_lvl");
        int maxUses   = type.getMaxUses(level);
        int curUses   = nbt.hasKey("apex_pet_uses") ? nbt.getInteger("apex_pet_uses") : maxUses;

        if (curUses >= maxUses) {
            player.sendMessage(ChatUtil.color("&aYour &l" + type.name() + " Pet &ais already at full durability!"));
            return;
        }

        int cost = calculateCost(type, level, curUses);
        pendingRepairs.put(player.getUniqueId(), hand.clone());

        Inventory gui = Bukkit.createInventory(null, 27, GUI_TITLE);

        // Gray filler everywhere
        ItemStack filler = new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 7)
                .setName("&8").build();
        for (int i = 0; i < 27; i++) gui.setItem(i, filler);

        // Pet preview (top center)
        gui.setItem(PREVIEW_SLOT, buildPreviewItem(plugin.getPetManager().createPetItem(type, level, curUses), type, level, curUses, maxUses, cost));

        // Durability bar (row 2)
        buildDurabilityBar(gui, curUses, maxUses);

        // Info item (center bottom)
        gui.setItem(INFO_SLOT, buildInfoItem(type, level, curUses, maxUses, cost));

        // Confirm (green) — disabled if cost is 0
        if (cost > 0) {
            double balance = plugin.getEconomyManager().getBalance(player);
            boolean canAfford = balance >= cost;
            gui.setItem(CONFIRM_SLOT, buildConfirmItem(cost, canAfford, balance));
        } else {
            gui.setItem(CONFIRM_SLOT, new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 7)
                    .setName("&8").build());
        }

        // Cancel (red)
        gui.setItem(CANCEL_SLOT, new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 14)
                .setName("&c&lCANCEL")
                .setLore("&7Click to close.").build());

        player.openInventory(gui);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.5f, 1.2f);
    }

    // ── Click ─────────────────────────────────────────────────────────────────

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!GUI_TITLE.equals(event.getView().getTitle())) return;

        event.setCancelled(true);

        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();

        if (slot == CONFIRM_SLOT) {
            handleConfirm(player);
        } else if (slot == CANCEL_SLOT) {
            pendingRepairs.remove(player.getUniqueId());
            player.closeInventory();
            player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.8f);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (GUI_TITLE.equals(event.getView().getTitle())) {
            pendingRepairs.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView() == null || !GUI_TITLE.equals(event.getView().getTitle())) return;
        int top = event.getView().getTopInventory().getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < top) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // ── Confirm ───────────────────────────────────────────────────────────────

    private void handleConfirm(Player player) {
        ItemStack snapshot = pendingRepairs.remove(player.getUniqueId());
        player.closeInventory();

        // Re-validate hand item hasn't been swapped
        ItemStack hand = player.getItemInHand();
        if (hand == null || hand.getType() == Material.AIR) {
            player.sendMessage(ChatUtil.color("&cRepair failed: pet not in hand."));
            return;
        }

        NBTItem currentNBT  = new NBTItem(hand);
        NBTItem snapshotNBT = new NBTItem(snapshot);

        if (!currentNBT.hasKey("apex_pet")
                || !currentNBT.getString("apex_pet").equals(snapshotNBT.getString("apex_pet"))
                || currentNBT.getInteger("apex_pet_lvl") != snapshotNBT.getInteger("apex_pet_lvl")) {
            player.sendMessage(ChatUtil.color("&cRepair failed: item mismatch. Please try again."));
            return;
        }

        PetType type  = PetType.valueOf(currentNBT.getString("apex_pet"));
        int level     = currentNBT.getInteger("apex_pet_lvl");
        int maxUses   = type.getMaxUses(level);
        int curUses   = currentNBT.hasKey("apex_pet_uses") ? currentNBT.getInteger("apex_pet_uses") : maxUses;

        if (curUses >= maxUses) {
            player.sendMessage(ChatUtil.color("&aAlready at full durability!"));
            return;
        }

        int cost = calculateCost(type, level, curUses);

        if (!plugin.getEconomyManager().has(player, cost)) {
            player.sendMessage(ChatUtil.color(
                    "&cNot enough money! This repair costs &6$" + String.format("%,d", cost)
                            + " &c— you have &6$" + String.format("%,.0f", plugin.getEconomyManager().getBalance(player)) + "&c."));
            player.playSound(player.getLocation(), Sound.NOTE_BASS, 1f, 0.5f);
            return;
        }

        plugin.getEconomyManager().withdraw(player, cost);
        player.setItemInHand(plugin.getPetManager().createPetItem(type, level, maxUses));

        int usesRestored = maxUses - curUses;

        player.sendMessage(ChatUtil.color("&6&lPET &8» &aRepaired &l" + type.name()
                + " Pet &8(&f+" + usesRestored + " uses&8)&a!"));
        player.sendMessage(ChatUtil.color("&6&lPET &8» &6-$" + String.format("%,d", cost) + " &7deducted."));
        player.playSound(player.getLocation(), Sound.ANVIL_USE, 1f, 1.2f);
    }

    // ── Item builders ─────────────────────────────────────────────────────────

    private ItemStack buildPreviewItem(ItemStack base, PetType type, int level,
                                       int curUses, int maxUses, int cost) {
        ItemStack profileSource = base.clone();
        ItemStack item = base.clone();
        ItemMeta meta  = item.getItemMeta();
        List<String> lore = meta.getLore() == null ? new ArrayList<>() : meta.getLore();
        lore.add("");
        lore.add(ChatUtil.color("&8--- Repair Info ---"));
        lore.add(ChatUtil.color("&7Missing: &c" + (maxUses - curUses) + " uses"));
        lore.add(ChatUtil.color("&7Repair cost: &6$" + String.format("%,d", cost)));
        meta.setLore(lore);
        item.setItemMeta(meta);
        SkullTextureUtil.reapplyAfterMetaWrite(item, profileSource);
        return item;
    }

    /** 9-slot bar showing filled (colored) vs empty (dark) panes */
    private void buildDurabilityBar(Inventory gui, int curUses, int maxUses) {
        // How many of the 9 slots to fill
        int filled = (int) Math.round((curUses / (double) maxUses) * DUR_BAR_SLOTS.length);

        for (int i = 0; i < DUR_BAR_SLOTS.length; i++) {
            boolean isFilled = i < filled;
            short   color    = isFilled ? getDurabilityColor(curUses, maxUses) : 7; // 7 = gray
            String  label    = isFilled
                    ? ChatUtil.color("&aDurability: &f" + curUses + " &8/ &f" + maxUses)
                    : ChatUtil.color("&8Missing uses");

            gui.setItem(DUR_BAR_SLOTS[i], new ItemBuilder(Material.STAINED_GLASS_PANE, 1, color)
                    .setName(label).build());
        }
    }

    private ItemStack buildInfoItem(PetType type, int level, int curUses, int maxUses, int cost) {
        int pct = (int) ((curUses / (double) maxUses) * 100);
        String durColor = pct > 50 ? "&a" : pct > 25 ? "&e" : "&c";
        boolean broken  = curUses <= 0;

        return new ItemBuilder(Material.PAPER, 1)
                .setName(ChatUtil.color("&f&lRepair Details"))
                .setLore(
                        ChatUtil.color("&7Pet: &f" + type.name() + " &8(Lvl " + level + ")"),
                        ChatUtil.color("&7Current Durability: " + durColor + curUses + " &8/ &f" + maxUses
                                + " &8(" + durColor + pct + "%" + "&8)"),
                        ChatUtil.color("&7Uses to restore: &f" + (maxUses - curUses)),
                        "",
                        broken
                                ? ChatUtil.color("&c&lPET IS BROKEN")
                                : ChatUtil.color("&7Durability: " + durColor + buildTextBar(curUses, maxUses)),
                        "",
                        ChatUtil.color("&7Repair cost: &6$" + String.format("%,d", cost)),
                        ChatUtil.color("&8Cost scales with damage taken.")
                ).build();
    }

    private ItemStack buildConfirmItem(int cost, boolean canAfford, double balance) {
        if (canAfford) {
            return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 5) // green
                    .setName(ChatUtil.color("&a&lCONFIRM REPAIR"))
                    .setLore(
                            ChatUtil.color("&7Cost: &6$" + String.format("%,d", cost)),
                            ChatUtil.color("&7Balance: &f$" + String.format("%,.0f", balance)),
                            ChatUtil.color("&7Remaining: &f$" + String.format("%,.0f", balance - cost)),
                            "",
                            ChatUtil.color("&aClick to repair!")
                    ).build();
        } else {
            return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, (short) 14) // red
                    .setName(ChatUtil.color("&c&lCANNOT AFFORD"))
                    .setLore(
                            ChatUtil.color("&7Cost: &6$" + String.format("%,d", cost)),
                            ChatUtil.color("&7Your balance: &c$" + String.format("%,.0f", balance)),
                            ChatUtil.color("&cYou need &6$"
                                    + String.format("%,.0f", cost - balance) + " &cmore.")
                    ).build();
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Cost scales linearly with missing uses.
     * costPerUse = baseRepairCost / maxUses
     * total      = missingUses * costPerUse
     */
    public static int calculateCost(PetType type, int level, int curUses) {
        int maxUses        = type.getMaxUses(level);
        int missingUses    = maxUses - curUses;
        if (missingUses <= 0) return 0;
        double costPerUse  = (double) type.getRepairCost(level) / maxUses;
        return (int) Math.ceil(missingUses * costPerUse);
    }

    /** Wool/glass color code based on durability % */
    private short getDurabilityColor(int curUses, int maxUses) {
        double pct = curUses / (double) maxUses;
        if (pct > 0.50) return 5;  // green
        if (pct > 0.25) return 4;  // yellow
        return 14;                  // red
    }

    /** Text bar like [||||||||  ] */
    private String buildTextBar(int cur, int max) {
        int bars = 10;
        int filled = (int) Math.round((cur / (double) max) * bars);
        StringBuilder sb = new StringBuilder("&8[");
        for (int i = 0; i < bars; i++) {
            double pct = cur / (double) max;
            String color = pct > 0.50 ? "&a" : pct > 0.25 ? "&e" : "&c";
            sb.append(i < filled ? color + "|" : "&8|");
        }
        sb.append("&8]");
        return sb.toString();
    }
}
