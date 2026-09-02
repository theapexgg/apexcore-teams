package gg.theapex.core.listeners;

import gg.theapex.core.ApexCore;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

public class TagsGUIListener implements Listener {

    private final ApexCore plugin;

    public TagsGUIListener(ApexCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onTagsGUI(InventoryClickEvent event) {
        if (event.getView() == null || event.getView().getTitle() == null) return;
        // Check "starts with" because title now contains page numbers + filter mode
        String title = ChatColor.stripColor(event.getView().getTitle());
        if (!title.startsWith("APEX TAGS")) return;

        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;

        event.setCancelled(true);

        ItemStack item = event.getCurrentItem();
        if (item == null || !item.hasItemMeta()) return;

        Player player = (Player) event.getWhoClicked();
        ItemMeta meta = item.getItemMeta();
        List<String> lore = meta.getLore();

        // 2. PARSE LORE FOR HIDDEN DATA
        String tagId = null;
        int pageTarget = -1;
        boolean isFilter = false;
        boolean isClear = false;

        if (lore != null) {
            for (String line : lore) {
                // Strip color to read the hidden black text
                String stripped = ChatColor.stripColor(line);

                if (stripped.startsWith("ID:")) {
                    tagId = stripped.substring(3); // Remove "ID:" prefix
                }
                else if (stripped.startsWith("Page ")) {
                    try {
                        pageTarget = Integer.parseInt(stripped.substring(5)); // Remove "Page " prefix
                    } catch (NumberFormatException ignored) {}
                }
                else if (stripped.equals("FILTER")) {
                    isFilter = true;
                }
                else if (stripped.equals("CLEAR")) {
                    isClear = true;
                }
            }
        }

        // 3. HANDLE FILTER BUTTON
        if (isFilter) {
            plugin.getChatTagManager().toggleFilter(player);
            return;
        }

        if (isClear) {
            plugin.getChatTagManager().clearActiveTag(player);
            int currentPage = 1;
            try {
                String pagePart = title.substring(title.indexOf('(') + 1, title.indexOf('/'));
                currentPage = Integer.parseInt(pagePart);
            } catch (Exception ignored) {}
            plugin.getChatTagManager().openTagsGUI(player, currentPage);
            return;
        }

        // 4. HANDLE PAGINATION (If Page found)
        if (pageTarget != -1) {
            plugin.getChatTagManager().openTagsGUI(player, pageTarget);
            return;
        }

        // 5. HANDLE TAG CLICK (If ID found)
        if (tagId != null) {
            // Logic (Own vs Buy)
            if (plugin.getChatTagManager().getOwnedTags(player).contains(tagId)) {
                plugin.getChatTagManager().setActiveTag(player, tagId);

                // Refresh current page to update "ACTIVE" status visually
                int currentPage = 1;
                try {
                    // Title format: "APEX TAGS (1/3) [OWNED]"
                    String pagePart = title.substring(title.indexOf('(') + 1, title.indexOf('/'));
                    currentPage = Integer.parseInt(pagePart);
                } catch (Exception ignored) {}

                plugin.getChatTagManager().openTagsGUI(player, currentPage);

            } else {
                // Purchase handles reopening GUI automatically on success
                boolean success = plugin.getChatTagManager().purchaseTag(player, tagId);
                if (!success) player.closeInventory();
            }
        }
    }
}
