package gg.theapex.core.duels;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.DuelManager;
import gg.theapex.core.utils.PreviewInventory;

import org.bukkit.Material;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class DuelPreviewInventory extends PreviewInventory {

    public DuelPreviewInventory(Player player) {
        super(ApexCore.getInstance(), player);
    }

    @Override
    protected void prepare() {
        super.prepare();

        this.inventory.setItem(8, this.buildCanceller());
    }

    protected ItemStack buildCanceller() {
        ItemStack cancelItem = new ItemStack(Material.WOOL, 1, (short) 14);
        ItemMeta itemMeta = cancelItem.getItemMeta();
        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add("§4§lL/R Click §7to cancel the duel.");

        itemMeta.setDisplayName("§4§lCANCEL");
        itemMeta.setLore(lore);
        cancelItem.setItemMeta(itemMeta);
        return cancelItem;
    }

    // Exploit Patch: Prevent dragging preview items
    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory() != null && event.getInventory().equals(this.inventory)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onCancel(InventoryClickEvent event) {
        HumanEntity whoClicked = event.getWhoClicked();
        if (!(whoClicked instanceof Player)) {
            return;
        }

        // Exploit Patch: Prevent any form of item stealing from the preview via shift-click or hotbar swap
        if (event.getInventory() != null && event.getInventory().equals(this.inventory)) {
            event.setCancelled(true);
            if (event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY ||
                    event.getAction() == InventoryAction.HOTBAR_SWAP ||
                    event.getAction() == InventoryAction.HOTBAR_MOVE_AND_READD) {
                return;
            }
        }

        Inventory clickedInventory = event.getClickedInventory();
        if (clickedInventory == null || !clickedInventory.equals(this.inventory)) {
            return;
        }

        Player playerClicked = (Player) whoClicked;
        DuelManager duelManager = ApexCore.getInstance().getDuelManager();
        DuelArena duelArena = duelManager.getPlayerArena(playerClicked);

        if (duelArena == null) return;

        int slot = event.getSlot();
        if (slot == 8 && duelManager.isInDuel(playerClicked)) {
            playerClicked.closeInventory();
            // FIXED: Passing 'true' to trigger release and properly abort the duel setup
            duelArena.leave(playerClicked, true);
        }
    }
}
