package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.ChatTag;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.PlayerData;
import gg.theapex.core.hooks.NametagHook;
import gg.theapex.core.utils.ApexTypography;
import gg.theapex.core.utils.RankDisplay;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.logging.Level;

public class ChatTagManager {

    private final ApexCore plugin;

    // tagId (lowercase) -> tag data
    private final Map<String, ChatTag> availableTags = new LinkedHashMap<>();

    // Everyone has these by default
    private final List<String> defaultTags = Arrays.asList("default", "player");
    
    // UUID -> filter state (true = owned only, false = all tags)
    private final Map<UUID, Boolean> filterOwnedOnly = new HashMap<>();

    public ChatTagManager(ApexCore plugin) {
        this.plugin = plugin;
        loadTags();
    }

    public void loadTags() {
        // Load from tags.yml (not config.yml)
        File tagsFile = new File(plugin.getDataFolder(), "tags.yml");

        if (!tagsFile.exists()) {
            plugin.saveResource("tags.yml", false);
        }

        FileConfiguration config = YamlConfiguration.loadConfiguration(tagsFile);

        availableTags.clear();

        // Built-ins
        // Config tags from tags.yml
        ConfigurationSection sec = config.getConfigurationSection("chat-tags");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection tagSec = sec.getConfigurationSection(key);
                if (tagSec == null) continue;

                ChatTag tag = ChatTag.fromConfig(tagSec);
                if (tag == null) continue;

                availableTags.put(key.toLowerCase(), tag);
            }
        }

        plugin.getLogger().info("Loaded " + availableTags.size() + " chat tags from tags.yml");
    }

    public Collection<ChatTag> getAllTags() {
        return Collections.unmodifiableCollection(availableTags.values());
    }

    public ChatTag getTag(String id) {
        if (id == null) return null;
        return availableTags.get(id.toLowerCase());
    }

    /**
     * Name color only (rank labels live on chat hover). Used by
     * {@code %apex_prefix%} / TAB so the list shows {@code &4MIXTRAY}, not {@code [Owner]}.
     */
    public String getVaultPrefix(Player player) {
        return ChatColor.translateAlternateColorCodes('&', getNameColorLegacy(player));
    }

    /** Legacy {@code &} name color, including {@code /rankcolor} when allowed. */
    public String getNameColorLegacy(Player player) {
        return RankDisplay.nameColorLegacy(plugin, player);
    }

    /**
     * Player name in rank / {@code /rankcolor} color
     * (same rule as {@link gg.theapex.core.listeners.ChatListener} public chat names).
     */
    public String getRankColoredName(Player player) {
        if (player == null) return "";
        return ChatColor.translateAlternateColorCodes('&', getNameColorLegacy(player) + player.getName());
    }

    // ============================================================
    // OWNED / ACTIVE
    // ============================================================

    public List<String> getOwnedTags(Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        List<String> owned = new ArrayList<>();

        // Add defaults
        for (String def : defaultTags) owned.add(def.toLowerCase());

        // Add saved
        if (data != null) {
            for (String t : data.getOwnedTags()) {
                if (t == null) continue;
                String id = t.toLowerCase();
                if (!owned.contains(id)) owned.add(id);
            }
        }
        return owned;
    }

    public List<String> getAllTagIds() {
        return new ArrayList<>(availableTags.keySet());
    }

    public boolean isProtectedTag(String id) {
        return id != null && defaultTags.contains(id.toLowerCase());
    }

    /** True when this id means "no tag" (chat + nametag). */
    public boolean isNoneTag(String tagId) {
        if (tagId == null || tagId.isEmpty()) return true;
        String id = tagId.toLowerCase();
        return id.equals("default") || id.equals("player") || id.equals("none") || id.equals("off");
    }

    /**
     * Unequips the cosmetic tag in chat and on the Lunar / TAB nametag.
     * {@code /tags clear} used to set {@code default}, which is not in tags.yml,
     * so the equipped word never actually dropped.
     */
    public void clearActiveTag(Player player) {
        if (player == null) return;
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (data == null) {
            player.sendMessage(ApexTypography.channelLine("TAGS", "&cData not loaded."));
            return;
        }

        if (data.getActiveTag() != null) {
            data.setActiveTag(null);
            plugin.getPlayerDataManager().savePlayer(player.getUniqueId());
        }
        refreshPlayerTag(player);
        player.sendMessage(ApexTypography.channelLine("TAGS", "&7Tag cleared."));
    }

    public void setActiveTag(Player player, String tagId) {
        if (player == null) return;
        if (isNoneTag(tagId)) {
            clearActiveTag(player);
            return;
        }
        tagId = tagId.toLowerCase();

        if (!availableTags.containsKey(tagId)) {
            player.sendMessage(ApexTypography.channelLine("TAGS", "&cTag not found."));
            return;
        }
        if (!getOwnedTags(player).contains(tagId)) {
            player.sendMessage(ApexTypography.channelLine("TAGS", "&cYou don't own this tag."));
            return;
        }

        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (data == null) {
            player.sendMessage(ApexTypography.channelLine("TAGS", "&cData not loaded."));
            return;
        }

        if (!tagId.equalsIgnoreCase(data.getActiveTag())) {
            data.setActiveTag(tagId);
            plugin.getPlayerDataManager().savePlayer(player.getUniqueId());
        }
        refreshPlayerTag(player);
        player.sendMessage(ApexTypography.channelLine("TAGS",
                "&aEquipped " + ChatColor.stripColor(getDisplayName(tagId)) + "&a."));
    }

    private void refreshPlayerTag(Player player) {
        if (player == null) return;
        try {
            if (plugin.getStaffManager() != null
                    && (plugin.getStaffManager().isInStaffMode(player)
                    || plugin.getStaffManager().isFrozen(player))) {
                return;
            }
            Clan clan = plugin.getClanManager() != null
                    ? plugin.getClanManager().getClanByPlayer(player)
                    : null;
            NametagHook.update(player, clan);
        } catch (Throwable ignored) {
        }
    }

    public String getActiveTagId(Player player) {
        if (player == null) return "default";
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (data == null) return "default";

        String id = data.getActiveTag();
        if (id == null || id.isEmpty()) return "default";
        id = id.toLowerCase();
        if (!availableTags.containsKey(id)) return "default";
        if (!getOwnedTags(player).contains(id)) return "default";
        return id;
    }

    public String getActiveTagDisplay(Player player) {
        String id = getActiveTagId(player);
        ChatTag tag = availableTags.get(id);
        if (tag == null) tag = availableTags.get("default");
        if (tag == null) return "";
        return ChatColor.translateAlternateColorCodes('&', tag.formattedTag);
    }

    private String getDisplayName(String tagId) {
        ChatTag tag = availableTags.get(tagId.toLowerCase());
        if (tag == null) return tagId;
        return ChatColor.translateAlternateColorCodes('&', tag.displayName);
    }

    // ============================================================
    // PURCHASE
    // ============================================================

    /**
     * Attempts to purchase a tag with in-game currency.
     * Only works if tag.purchaseable is true.
     */
    public boolean purchaseTag(Player player, String tagId) {
        if (tagId == null) return false;
        tagId = tagId.toLowerCase();

        ChatTag tag = availableTags.get(tagId);
        if (tag == null) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &cTag not found."));
            return false;
        }

        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (data == null) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &cData not loaded."));
            return false;
        }

        if (getOwnedTags(player).contains(tagId)) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &cYou already own this tag!"));
            return false;
        }

        // Check if tag can be purchased
        if (!tag.purchaseable) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &cThis tag requires a voucher to unlock!"));
            return false;
        }

        double balance = plugin.getEconomyManager().getBalance(player);
        if (tag.costDollars > 0 && balance < tag.costDollars) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &cNeed &a$" + tag.costDollars + " &c(you have &a$" + (int)balance + "&c)"));
            return false;
        }

        if (!tag.free && tag.costDollars > 0) {
            plugin.getEconomyManager().withdraw(player, tag.costDollars);
            plugin.getLogger().info(player.getName() + " bought tag '" + tagId + "' for $" + tag.costDollars);
        }

        data.addOwnedTag(tagId);
        plugin.getPlayerDataManager().savePlayer(player.getUniqueId());

        setActiveTag(player, tagId);
        openTagsGUI(player, 1); // Refresh GUI (Page 1 or keep current if passed)
        player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                "&6&lAPEX &8» &aUnlocked " + ChatColor.stripColor(tag.displayName) + " &atag!"));
        return true;
    }

    /**
     * Unlocks a tag via voucher. Bypasses purchase requirements.
     * Used when redeeming tag voucher items.
     */
    public boolean unlockTagViaVoucher(Player player, String tagId) {
        if (tagId == null) return false;
        tagId = tagId.toLowerCase();

        ChatTag tag = availableTags.get(tagId);
        if (tag == null) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &cTag not found."));
            return false;
        }

        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());
        if (data == null) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &cData not loaded."));
            return false;
        }

        if (getOwnedTags(player).contains(tagId)) {
            player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                    "&6&lAPEX &8» &cYou already own this tag!"));
            return false;
        }

        data.addOwnedTag(tagId);
        plugin.getPlayerDataManager().savePlayer(player.getUniqueId());

        setActiveTag(player, tagId);
        player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                "&6&lAPEX &8» &aSuccessfully unlocked " + tag.displayName + " &atag!"));
        player.sendMessage(ChatColor.translateAlternateColorCodes('&', 
                "&6&lAPEX &8» &7Use &f/tags &7to manage your tags."));
        player.playSound(player.getLocation(), org.bukkit.Sound.LEVEL_UP, 1f, 2f);
        
        plugin.getLogger().info(player.getName() + " unlocked tag '" + tagId + "' via voucher");
        return true;
    }

    // ============================================================
    // GUI WITH PAGINATION
    // ============================================================

    public void openTagsGUI(Player player) {
        openTagsGUI(player, 1);
    }

    public void openTagsGUI(Player player, int page) {
        List<String> owned = getOwnedTags(player);
        String activeId = getActiveTagId(player);
        boolean showOwnedOnly = filterOwnedOnly.getOrDefault(player.getUniqueId(), false);

        // Filter tags based on owned-only setting (skip reserved none IDs)
        List<String> allTagIds = new ArrayList<>();
        for (String id : availableTags.keySet()) {
            if (isNoneTag(id)) continue;
            if (!showOwnedOnly || owned.contains(id)) {
                allTagIds.add(id);
            }
        }

        // 36 tags per page (Rows 1-4), Rows 5-6 for nav/filter
        int pageSize = 36;
        int totalTags = allTagIds.size();
        int totalPages = Math.max(1, (int) Math.ceil((double) totalTags / pageSize));

        // Clamp page
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;

        String filterMode = showOwnedOnly ? "OWNED" : "ALL";
        Inventory gui = Bukkit.createInventory(
                null, 54,
                ChatColor.translateAlternateColorCodes('&',
                        "&6&lAPEX TAGS &8(" + page + "/" + totalPages + ") &7[" + filterMode + "]")
        );

        int startIndex = (page - 1) * pageSize;
        int endIndex = Math.min(startIndex + pageSize, totalTags);

        // Fill Tags (rows 1-4)
        int slot = 0;
        for (int i = startIndex; i < endIndex; i++) {
            String id = allTagIds.get(i);
            ChatTag tag = availableTags.get(id);

            boolean isOwned = owned.contains(id);
            boolean isActive = id.equalsIgnoreCase(activeId);
            String status = isActive ? "&a&lACTIVE" : (isOwned ? "&e&lSELECT" : "&c&lLOCKED");

            gui.setItem(slot++, createTagItem(id, tag, status, isOwned, player));
        }

        // Row 5: Clear, filter (slots 36-44)
        gui.setItem(39, createClearButton(!isNoneTag(activeId)));
        gui.setItem(40, createFilterButton(showOwnedOnly, owned.size(), availableTags.size()));

        // Row 6: Navigation (slots 45-53)
        if (page > 1) {
            gui.setItem(45, createNavItem("&e« Previous Page", page - 1));
        }

        if (page < totalPages) {
            gui.setItem(53, createNavItem("&eNext Page »", page + 1));
        }

        player.openInventory(gui);
    }

    private ItemStack createNavItem(String name, int targetPage) {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
        // Hide page number in lore for Listener to read
        meta.setLore(Collections.singletonList(ChatColor.BLACK + "Page " + targetPage));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createClearButton(boolean hasTag) {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&c&lNone"));
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m-----------------"));
            lore.add(ChatColor.translateAlternateColorCodes('&', "  &7No word on chat or nametag"));
            lore.add(ChatColor.translateAlternateColorCodes('&', ""));
            if (hasTag) {
                lore.add(ChatColor.translateAlternateColorCodes('&', "  &eClick to clear"));
            } else {
                lore.add(ChatColor.translateAlternateColorCodes('&', "  &aNo tag equipped"));
            }
            lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m-----------------"));
            lore.add(ChatColor.BLACK + "CLEAR");
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createFilterButton(boolean ownedOnly, int ownedCount, int totalCount) {
        ItemStack item = new ItemStack(ownedOnly ? Material.EMERALD : Material.REDSTONE);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', 
                "&6&lFilter: " + (ownedOnly ? "&aOwned Only" : "&7All Tags")));
        
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m-----------------"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &7You own: &e" + ownedCount + " &8/ &7" + totalCount));
        lore.add(ChatColor.translateAlternateColorCodes('&', ""));
        if (ownedOnly) {
            lore.add(ChatColor.translateAlternateColorCodes('&', "  &aShowing only owned tags"));
        } else {
            lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Showing all tags"));
        }
        lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m-----------------"));
        lore.add(ChatColor.translateAlternateColorCodes('&', "  &eClick to toggle filter"));
        lore.add(ChatColor.BLACK + "FILTER");
        
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createTagItem(String id, ChatTag tag, String status, boolean owned, Player player) {
        ItemStack item = new ItemStack(Material.NAME_TAG);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', tag.displayName));

            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m-----------------"));
            lore.add(ChatColor.GRAY + "Status: " + ChatColor.translateAlternateColorCodes('&', status));

            if (!tag.description.isEmpty()) {
                lore.add(ChatColor.translateAlternateColorCodes('&', "  " + tag.description));
            }

            if (!owned) {
                lore.add(ChatColor.translateAlternateColorCodes('&', ""));

                if (tag.voucherRequired) {
                    lore.add(ChatColor.translateAlternateColorCodes('&', "  &dRequires voucher"));
                    lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Store, events, or crates"));
                } else if (tag.purchaseable) {
                    double balance = plugin.getEconomyManager().getBalance(player);
                    if (tag.costDollars > 0) {
                        String canAfford = (balance >= tag.costDollars) ? "&a" : "&c";
                        lore.add(ChatColor.translateAlternateColorCodes('&',
                                "  &7Price: " + canAfford + "$" + tag.costDollars));
                    } else {
                        lore.add(ChatColor.translateAlternateColorCodes('&', "  &a&lFREE"));
                    }
                    lore.add(ChatColor.translateAlternateColorCodes('&', "  &eClick to purchase"));
                } else {
                    lore.add(ChatColor.translateAlternateColorCodes('&', "  &eUnlock only"));
                    lore.add(ChatColor.translateAlternateColorCodes('&', "  &7Cannot buy in /tags"));
                }
            } else {
                lore.add(ChatColor.translateAlternateColorCodes('&', ""));
                lore.add(ChatColor.translateAlternateColorCodes('&', "  &a&l\u00BB &fClick to equip"));
            }

            lore.add(ChatColor.translateAlternateColorCodes('&', "&8&m-----------------"));

            // IMPORTANT: Add ID back invisibly for the Listener to identify the tag
            lore.add(ChatColor.BLACK + "ID:" + id);

            if (owned) {
                meta.addEnchant(org.bukkit.enchantments.Enchantment.DURABILITY, 1, true);
                meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
            }

            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }
    
    /**
     * Toggles the filter state for a player between "owned only" and "all tags".
     */
    public void toggleFilter(Player player) {
        boolean current = filterOwnedOnly.getOrDefault(player.getUniqueId(), false);
        filterOwnedOnly.put(player.getUniqueId(), !current);
        openTagsGUI(player, 1); // Reset to page 1 when toggling filter
    }

    // ============================================================
    // ADMIN API (TagsAdminGUI)
    // ============================================================

    public synchronized void saveTagsToFile() {
        File tagsFile = new File(plugin.getDataFolder(), "tags.yml");
        YamlConfiguration yaml = tagsFile.exists()
                ? YamlConfiguration.loadConfiguration(tagsFile)
                : new YamlConfiguration();

        ConfigurationSection sec = yaml.getConfigurationSection("chat-tags");
        if (sec == null) {
            sec = yaml.createSection("chat-tags");
        }

        for (String key : new ArrayList<>(sec.getKeys(false))) {
            if (!availableTags.containsKey(key.toLowerCase())) {
                sec.set(key, null);
            }
        }

        for (ChatTag tag : availableTags.values()) {
            ConfigurationSection tagSec = sec.getConfigurationSection(tag.id);
            if (tagSec == null) {
                tagSec = sec.createSection(tag.id);
            }
            tagSec.set("display", tag.displayRaw);
            tagSec.set("tag", tag.formattedTagRaw);
            tagSec.set("description", tag.descriptionRaw);
            tagSec.set("costDollars", tag.costDollars);
            tagSec.set("free", tag.free);
            tagSec.set("purchaseable", tag.purchaseable);
            tagSec.set("voucherRequired", tag.voucherRequired);
            tagSec.set("icon", "NAME_TAG");
        }

        try {
            yaml.save(tagsFile);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "[Tags] Failed to save tags.yml", e);
        }
    }

    public synchronized ChatTag upsertTag(ChatTag tag, boolean saveToFile) {
        if (tag == null || tag.id == null) return null;
        availableTags.put(tag.id.toLowerCase(), tag);
        if (saveToFile) {
            saveTagsToFile();
        }
        return tag;
    }

    public synchronized boolean deleteTag(String id) {
        if (id == null) return false;
        id = id.toLowerCase();
        if (isProtectedTag(id)) return false;
        if (!availableTags.containsKey(id)) return false;
        availableTags.remove(id);
        saveTagsToFile();
        return true;
    }

    public synchronized ChatTag createTag(String id) {
        if (id == null) return null;
        id = id.toLowerCase();
        String display = "&b&l" + id.toUpperCase();
        ChatTag tag = new ChatTag(
                id,
                display,
                display,
                Material.NAME_TAG,
                0,
                false,
                false,
                true,
                "&7New tag"
        );
        availableTags.put(id, tag);
        return tag;
    }
}