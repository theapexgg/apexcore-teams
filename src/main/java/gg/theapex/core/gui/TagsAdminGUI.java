package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.data.ChatTag;
import gg.theapex.core.managers.ChatTagManager;
import gg.theapex.core.utils.ApexTheme;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Admin console for editing chat tags in tags.yml.
 */
public final class TagsAdminGUI implements Listener {

    public static final String MAIN_TITLE = color("&8\u00BB &6&lTAGS ADMIN &8\u00AB");
    public static final String EDITOR_TITLE = color("&8\u00BB &6&lTAG EDITOR &8\u00AB &f");

    private static final Pattern TAG_ID_PATTERN = Pattern.compile("[a-z0-9_]+");
    private static final int PAGE_SIZE = 36;

    private final ApexCore plugin;
    private final Map<UUID, AdminSession> sessions = new HashMap<>();

    public TagsAdminGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public static class MainHolder implements InventoryHolder {
        private final int page;
        private final Map<Integer, String> slotToTagId = new HashMap<>();

        public MainHolder(int page) {
            this.page = page;
        }

        public int getPage() { return page; }

        public void mapSlot(int slot, String tagId) {
            slotToTagId.put(slot, tagId);
        }

        public String getTagId(int slot) {
            return slotToTagId.get(slot);
        }

        @Override
        public Inventory getInventory() { return null; }
    }

    public static class TagEditorHolder implements InventoryHolder {
        private final String tagId;

        public TagEditorHolder(String tagId) {
            this.tagId = tagId;
        }

        public String getTagId() { return tagId; }

        @Override
        public Inventory getInventory() { return null; }
    }

    private enum AwaitingInput {
        CREATE_ID, DISPLAY, TAG_TEXT, DESCRIPTION
    }

    private static final class TagDraft {
        String id;
        String displayRaw;
        String formattedTagRaw;
        String descriptionRaw;
        int costDollars;
        boolean free;
        boolean purchaseable;
        boolean voucherRequired;
        boolean dirty;

        static TagDraft fromTag(ChatTag tag) {
            TagDraft d = new TagDraft();
            d.id = tag.id;
            d.displayRaw = tag.displayRaw;
            d.formattedTagRaw = tag.formattedTagRaw;
            d.descriptionRaw = tag.descriptionRaw;
            d.costDollars = tag.costDollars;
            d.free = tag.free;
            d.purchaseable = tag.purchaseable;
            d.voucherRequired = tag.voucherRequired;
            d.dirty = false;
            return d;
        }

        ChatTag toTag() {
            return new ChatTag(
                    id,
                    displayRaw,
                    formattedTagRaw,
                    Material.NAME_TAG,
                    costDollars,
                    free,
                    purchaseable,
                    voucherRequired,
                    descriptionRaw
            );
        }
    }

    private static final class AdminSession {
        int listPage = 1;
        TagDraft draft;
        AwaitingInput awaiting;
    }

    public void openMain(Player player) {
        openMain(player, 1);
    }

    public void openMain(Player player, int page) {
        if (player == null || !player.hasPermission("apex.admin")) {
            if (player != null) {
                player.sendMessage(ApexTheme.prefix("&cNo permission."));
            }
            return;
        }
        ChatTagManager tags = plugin.getChatTagManager();
        if (tags == null) {
            player.sendMessage(ApexTheme.prefix("&cTag manager is not loaded."));
            return;
        }

        List<String> ids = tags.getAllTagIds();
        int totalPages = Math.max(1, (int) Math.ceil(ids.size() / (double) PAGE_SIZE));
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;

        MainHolder holder = new MainHolder(page);
        Inventory inv = Bukkit.createInventory(holder, 54,
                MAIN_TITLE + color(" &7(" + page + "/" + totalPages + ")"));

        int start = (page - 1) * PAGE_SIZE;
        int end = Math.min(start + PAGE_SIZE, ids.size());
        int slot = 0;
        for (int i = start; i < end; i++) {
            String id = ids.get(i);
            ChatTag tag = tags.getTag(id);
            if (tag == null) continue;
            inv.setItem(slot, listTagItem(tag));
            holder.mapSlot(slot, id);
            slot++;
        }

        inv.setItem(40, simpleItem(Material.BOOK, "&6&lTag Count",
                "&7Total tags: &f" + ids.size(),
                "&7Page: &f" + page + "/" + totalPages));

        inv.setItem(45, page > 1
                ? simpleItem(Material.ARROW, "&e\u00AB Previous Page")
                : simpleItem(Material.STAINED_GLASS_PANE, "&8", (short) 7));
        inv.setItem(46, simpleItem(Material.EMERALD, "&a&lCreate Tag",
                "&7Type a new tag ID in chat.",
                "&7Format: &fa-z, 0-9, underscore",
                "",
                "&eClick to start"));
        inv.setItem(47, simpleItem(Material.REDSTONE, "&c&lReload tags.yml",
                "&7Re-read from disk.",
                "&7Discards unsaved editor changes.",
                "",
                "&eClick to reload"));
        inv.setItem(49, simpleItem(Material.PAPER, "&b&lPreview Format",
                "&7Shows sample chat layout:",
                "&7[Level] [Team] Rank Name &f[TAG]",
                "",
                "&eClick for sample"));
        if (page < totalPages) {
            inv.setItem(53, simpleItem(Material.ARROW, "&eNext Page \u00BB"));
        }

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 0.6f, 1.2f);

        AdminSession session = sessions.computeIfAbsent(player.getUniqueId(), k -> new AdminSession());
        session.listPage = page;
        session.awaiting = null;
    }

    public void openEditor(Player player, String tagId) {
        if (player == null || !player.hasPermission("apex.admin")) return;
        ChatTagManager tags = plugin.getChatTagManager();
        if (tags == null) return;

        ChatTag tag = tags.getTag(tagId);
        if (tag == null) {
            player.sendMessage(ApexTheme.prefix("&cTag not found."));
            openMain(player);
            return;
        }

        AdminSession session = sessions.computeIfAbsent(player.getUniqueId(), k -> new AdminSession());
        session.draft = TagDraft.fromTag(tag);
        session.awaiting = null;

        TagEditorHolder holder = new TagEditorHolder(tagId);
        Inventory inv = Bukkit.createInventory(holder, 54, EDITOR_TITLE + tagId);

        fillEditor(inv, session.draft);
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.8f, 1.1f);
    }

    private void fillEditor(Inventory inv, TagDraft draft) {
        inv.clear();

        inv.setItem(4, simpleItem(Material.NAME_TAG, "&6&lEditing: &f" + draft.id,
                "&7Unsaved: " + (draft.dirty ? "&cYes" : "&aNo"),
                "",
                "&7Chat suffix preview:",
                "&fPlayerName " + color(draft.formattedTagRaw)));

        inv.setItem(10, simpleItem(Material.BOOK_AND_QUILL, "&e&lDisplay Name",
                "&7GUI name for /tags menu.",
                "&7Current: " + color(draft.displayRaw),
                "",
                "&eClick to edit in chat"));

        inv.setItem(11, simpleItem(Material.SIGN, "&e&lChat Tag Text",
                "&7Shown as suffix after player name.",
                "&7Current: " + color(draft.formattedTagRaw),
                "",
                "&eClick to edit in chat"));

        inv.setItem(12, simpleItem(Material.PAPER, "&e&lDescription",
                "&7Lore in player /tags GUI.",
                "&7Current: " + color(draft.descriptionRaw),
                "",
                "&eClick to edit in chat"));

        inv.setItem(20, simpleItem(Material.GOLD_INGOT, "&6&lCost ($)",
                "&7Price when purchaseable.",
                "&7Current: &a$" + draft.costDollars,
                "",
                "&eLeft/Right: \u00B1$1000",
                "&eShift: \u00B1$10000"));

        inv.setItem(21, toggleItem(Material.EMERALD, "&a&lFree", draft.free,
                "&7Auto-granted on unlock."));
        inv.setItem(22, toggleItem(Material.DIAMOND, "&b&lPurchaseable", draft.purchaseable,
                "&7Buyable in /tags GUI."));
        inv.setItem(23, toggleItem(Material.NETHER_STAR, "&d&lVoucher Required", draft.voucherRequired,
                "&7Needs voucher item to unlock."));

        inv.setItem(31, simpleItem(Material.EYE_OF_ENDER, "&b&lLive Preview",
                "&7Sample: &f[12] [Team] Rank Steve " + color(draft.formattedTagRaw),
                "",
                "&eClick to print in chat"));

        inv.setItem(40, simpleItem(Material.STAINED_CLAY, "&a&lSave to tags.yml", (short) 5,
                "&7Writes this tag to disk",
                "&7and keeps it in memory.",
                "",
                "&eClick to save"));

        inv.setItem(41, simpleItem(Material.TNT, "&c&lDelete Tag",
                "&7Removes from tags.yml.",
                "",
                "&4Shift-Click to confirm"));

        inv.setItem(49, simpleItem(Material.ARROW, "&c&lBack",
                draft.dirty ? "&cYou have unsaved changes!" : "&7Return to tag list.",
                "",
                "&eClick to go back"));
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = e.getInventory().getHolder();
        if (!(holder instanceof MainHolder) && !(holder instanceof TagEditorHolder)) return;

        e.setCancelled(true);
        if (e.getClickedInventory() == null || e.getCurrentItem() == null) return;
        if (e.getCurrentItem().getType() == Material.AIR) return;

        Player player = (Player) e.getWhoClicked();
        if (!player.hasPermission("apex.admin")) {
            player.closeInventory();
            return;
        }
        ChatTagManager tags = plugin.getChatTagManager();
        if (tags == null) return;

        if (holder instanceof MainHolder) {
            handleMainClick(player, (MainHolder) holder, e.getSlot(), tags);
        } else {
            handleEditorClick(player, (TagEditorHolder) holder, e.getSlot(), e.getClick(), tags);
        }
    }

    private void handleMainClick(Player player, MainHolder holder, int slot, ChatTagManager tags) {
        if (slot >= 0 && slot < PAGE_SIZE) {
            String tagId = holder.getTagId(slot);
            if (tagId != null) {
                openEditor(player, tagId);
            }
            return;
        }

        int page = holder.getPage();
        if (slot == 45 && page > 1) {
            openMain(player, page - 1);
        } else if (slot == 53) {
            openMain(player, page + 1);
        } else if (slot == 46) {
            beginChatInput(player, AwaitingInput.CREATE_ID,
                    "&7Type the new tag ID (&fcancel&7 to abort):",
                    "&7Use lowercase letters, numbers, underscore.");
        } else if (slot == 47) {
            tags.loadTags();
            sessions.remove(player.getUniqueId());
            player.sendMessage(ApexTheme.prefix("&aReloaded tags.yml."));
            openMain(player, page);
        } else if (slot == 49) {
            player.sendMessage(ApexTheme.prefix("&7Sample: &f[12] [Team] &7Rank &fSteve &6&lOG"));
        }
    }

    private void handleEditorClick(Player player, TagEditorHolder holder, int slot, ClickType click, ChatTagManager tags) {
        AdminSession session = sessions.get(player.getUniqueId());
        if (session == null || session.draft == null) {
            openMain(player);
            return;
        }

        TagDraft draft = session.draft;
        if (!draft.id.equalsIgnoreCase(holder.getTagId())) {
            openEditor(player, holder.getTagId());
            return;
        }

        switch (slot) {
            case 10:
                beginChatInput(player, AwaitingInput.DISPLAY,
                        "&7Type the new &fdisplay name&7 (&fcancel&7 to abort):",
                        "&7Use & codes for colors.");
                break;
            case 11:
                beginChatInput(player, AwaitingInput.TAG_TEXT,
                        "&7Type the new &fchat tag text&7 (&fcancel&7 to abort):",
                        "&7Shown after the player name in chat.");
                break;
            case 12:
                beginChatInput(player, AwaitingInput.DESCRIPTION,
                        "&7Type the new &fdescription&7 (&fcancel&7 to abort):");
                break;
            case 20:
                int delta = click.isShiftClick() ? 10000 : 1000;
                if (click.isRightClick()) delta = -delta;
                draft.costDollars = Math.max(0, draft.costDollars + delta);
                draft.dirty = true;
                refreshEditor(player, draft);
                break;
            case 21:
                draft.free = !draft.free;
                draft.dirty = true;
                refreshEditor(player, draft);
                break;
            case 22:
                draft.purchaseable = !draft.purchaseable;
                if (draft.purchaseable) {
                    draft.voucherRequired = false;
                } else {
                    draft.voucherRequired = true;
                }
                draft.dirty = true;
                refreshEditor(player, draft);
                break;
            case 23:
                draft.voucherRequired = !draft.voucherRequired;
                if (draft.voucherRequired) {
                    draft.purchaseable = false;
                }
                draft.dirty = true;
                refreshEditor(player, draft);
                break;
            case 31:
                player.sendMessage(ApexTheme.prefix("&7Preview: &f[12] [Team] Rank Steve " + color(draft.formattedTagRaw)));
                break;
            case 40:
                tags.upsertTag(draft.toTag(), true);
                draft.dirty = false;
                player.sendMessage(ApexTheme.prefix("&aSaved tag &f" + draft.id + " &ato tags.yml."));
                refreshEditor(player, draft);
                player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.8f, 1.5f);
                break;
            case 41:
                if (click.isShiftClick()) {
                    if (tags.deleteTag(draft.id)) {
                        sessions.remove(player.getUniqueId());
                        player.sendMessage(ApexTheme.prefix("&cDeleted tag &f" + draft.id + "&c."));
                        openMain(player);
                    } else {
                        player.sendMessage(ApexTheme.prefix("&cCannot delete this tag."));
                    }
                } else {
                    player.sendMessage(ApexTheme.prefix("&7Shift-click Delete to confirm."));
                }
                break;
            case 49:
                if (draft.dirty) {
                    player.sendMessage(ApexTheme.prefix("&eUnsaved changes were discarded."));
                }
                AdminSession s = sessions.get(player.getUniqueId());
                int returnPage = s != null ? s.listPage : 1;
                openMain(player, returnPage);
                break;
            default:
                break;
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder holder = e.getInventory().getHolder();
        if (holder instanceof MainHolder || holder instanceof TagEditorHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        Player player = e.getPlayer();
        AdminSession session = sessions.get(player.getUniqueId());
        if (session == null || session.awaiting == null) return;

        e.setCancelled(true);
        AwaitingInput type = session.awaiting;
        session.awaiting = null;
        String input = e.getMessage().trim();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (input.equalsIgnoreCase("cancel")) {
                player.sendMessage(ApexTheme.prefix("&7Input cancelled."));
                if (type == AwaitingInput.CREATE_ID) {
                    openMain(player, session.listPage);
                } else if (session.draft != null) {
                    refreshEditor(player, session.draft);
                }
                return;
            }

            ChatTagManager tags = plugin.getChatTagManager();
            if (tags == null) return;

            switch (type) {
                case CREATE_ID:
                    String id = input.toLowerCase();
                    if (!TAG_ID_PATTERN.matcher(id).matches()) {
                        player.sendMessage(ApexTheme.prefix("&cInvalid ID. Use a-z, 0-9, underscore only."));
                        openMain(player, session.listPage);
                        return;
                    }
                    if (tags.getTag(id) != null) {
                        player.sendMessage(ApexTheme.prefix("&cTag ID already exists."));
                        openMain(player, session.listPage);
                        return;
                    }
                    tags.createTag(id);
                    openEditor(player, id);
                    AdminSession created = sessions.get(player.getUniqueId());
                    if (created != null && created.draft != null) {
                        created.draft.dirty = true;
                        refreshEditor(player, created.draft);
                    }
                    player.sendMessage(ApexTheme.prefix("&aCreated tag &f" + id + "&a. Save when done editing."));
                    break;
                case DISPLAY:
                case TAG_TEXT:
                case DESCRIPTION:
                    if (session.draft == null) {
                        openMain(player, session.listPage);
                        return;
                    }
                    if (type == AwaitingInput.DISPLAY) {
                        session.draft.displayRaw = input;
                    } else if (type == AwaitingInput.TAG_TEXT) {
                        session.draft.formattedTagRaw = input;
                    } else {
                        session.draft.descriptionRaw = input;
                    }
                    session.draft.dirty = true;
                    refreshEditor(player, session.draft);
                    break;
                default:
                    break;
            }
        });
    }

    private void beginChatInput(Player player, AwaitingInput type, String... lines) {
        AdminSession session = sessions.computeIfAbsent(player.getUniqueId(), k -> new AdminSession());
        session.awaiting = type;
        player.closeInventory();
        player.sendMessage(ApexTheme.prefix("&6Tags Editor"));
        for (String line : lines) {
            player.sendMessage(color(line));
        }
    }

    private void refreshEditor(Player player, TagDraft draft) {
        if (!player.isOnline()) return;
        Inventory top = player.getOpenInventory().getTopInventory();
        if (top != null && top.getHolder() instanceof TagEditorHolder) {
            fillEditor(top, draft);
        } else {
            openEditor(player, draft.id);
        }
    }

    private ItemStack listTagItem(ChatTag tag) {
        List<String> lore = new ArrayList<>();
        lore.add(color("&8&m\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500"));
        lore.add(color("&7Chat: &f" + tag.formattedTagRaw));
        lore.add(color("&7Cost: &a$" + tag.costDollars));
        lore.add(color("&7Purchaseable: " + (tag.purchaseable ? "&aYes" : "&cNo")));
        lore.add(color("&7Voucher: " + (tag.voucherRequired ? "&aYes" : "&cNo")));
        lore.add(color("&8&m\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500"));
        lore.add(color("&eClick to edit"));
        lore.add(ChatColor.BLACK + "ID:" + tag.id);

        ItemStack item = new ItemStack(Material.NAME_TAG);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(tag.displayName);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static ItemStack toggleItem(Material mat, String name, boolean on, String hint) {
        return simpleItem(mat, name + (on ? " &a&lON" : " &c&lOFF"),
                hint,
                "",
                "&eClick to toggle");
    }

    private static ItemStack simpleItem(Material mat, String displayName, String... lore) {
        return simpleItem(mat, displayName, (short) 0, lore);
    }

    private static ItemStack simpleItem(Material mat, String displayName, short data, String... lore) {
        ItemStack it = data > 0 ? new ItemStack(mat, 1, data) : new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        meta.setDisplayName(color(displayName));
        if (lore != null && lore.length > 0) {
            List<String> lines = new ArrayList<>();
            for (String l : lore) {
                if (l != null) lines.add(color(l));
            }
            meta.setLore(lines);
        }
        it.setItemMeta(meta);
        return it;
    }

    private static String color(String s) {
        return s == null ? "" : ChatColor.translateAlternateColorCodes('&', s);
    }
}
