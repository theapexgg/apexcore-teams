package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.ReportManager;
import gg.theapex.core.managers.ReportManager.Report;
import gg.theapex.core.managers.ReportManager.ReportStatus;
import gg.theapex.core.managers.ReportManager.ReportType;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.text.SimpleDateFormat;
import java.util.*;

public class ReportGUI {

    // ── Inventory Holders ────────────────────────────────────────────────────

    public static class TypeSelectHolder implements InventoryHolder {
        private final UUID targetUUID;
        private final String targetName;
        public TypeSelectHolder(UUID targetUUID, String targetName) {
            this.targetUUID = targetUUID;
            this.targetName = targetName;
        }
        public UUID getTargetUUID()   { return targetUUID; }
        public String getTargetName() { return targetName; }
        @Override public Inventory getInventory() { return null; }
    }

    public static class ReasonSelectHolder implements InventoryHolder {
        private final UUID targetUUID;
        private final String targetName;
        private final ReportType type;
        public ReasonSelectHolder(UUID targetUUID, String targetName, ReportType type) {
            this.targetUUID = targetUUID;
            this.targetName = targetName;
            this.type       = type;
        }
        public UUID getTargetUUID()   { return targetUUID; }
        public String getTargetName() { return targetName; }
        public ReportType getType()   { return type; }
        @Override public Inventory getInventory() { return null; }
    }

    public static class StaffGUIHolder implements InventoryHolder {
        private final int page;
        public StaffGUIHolder(int page) { this.page = page; }
        public int getPage() { return page; }
        @Override public Inventory getInventory() { return null; }
    }

    public static class DetailGUIHolder implements InventoryHolder {
        private final String reportId;
        public DetailGUIHolder(String reportId) { this.reportId = reportId; }
        public String getReportId() { return reportId; }
        @Override public Inventory getInventory() { return null; }
    }

    // ── Titles ───────────────────────────────────────────────────────────────

    // Player-facing GUIs: lowercase, clean, branded with » separator
    private static final String TITLE_TYPE_SELECT   = ChatUtil.color("&8» &cReport &8— &7Select Category");
    private static final String TITLE_REASON_SELECT = ChatUtil.color("&8» &cReport &8— &7Select Reason");

    // Staff GUIs: authoritative, bold
    private static final String TITLE_STAFF  = ChatUtil.color("&c&lAPEX &8— &fReport Queue");
    private static final String TITLE_DETAIL = ChatUtil.color("&c&lAPEX &8— &fReport Details");

    private static final SimpleDateFormat SDF = new SimpleDateFormat("HH:mm dd/MM");

    // Dark border color: dark gray (7) for staff, black (15) for player
    private static final short BORDER_PLAYER = 15;
    private static final short BORDER_STAFF  = 7;

    private final ApexCore plugin;

    public ReportGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    // ── STEP 1: Category Selection ───────────────────────────────────────────

    public void openTypeSelect(Player reporter, Player target) {
        TypeSelectHolder holder = new TypeSelectHolder(target.getUniqueId(), target.getName());
        Inventory inv = Bukkit.createInventory(holder, 27, TITLE_TYPE_SELECT);

        fillBorder(inv, 27, BORDER_PLAYER);
        inv.setItem(4, buildTargetHead(target));

        // 6 types centered across row 1 (slots 10–15)
        int[] slots = {10, 11, 12, 13, 14, 15};
        ReportType[] types = ReportType.values();
        for (int i = 0; i < types.length && i < slots.length; i++) {
            inv.setItem(slots[i], buildTypeItem(types[i]));
        }

        reporter.openInventory(inv);
    }

    // ── STEP 2: Reason Selection ─────────────────────────────────────────────

    public void openReasonSelect(Player reporter, UUID targetUUID,
                                 String targetName, ReportType type) {
        ReasonSelectHolder holder = new ReasonSelectHolder(targetUUID, targetName, type);
        Inventory inv = Bukkit.createInventory(holder, 27, TITLE_REASON_SELECT);

        fillBorder(inv, 27, BORDER_PLAYER);

        // Category banner in slot 4
        inv.setItem(4, buildCategoryBanner(type, targetName));

        String[] reasons = getReasonsForType(type);
        int[] slots = {10, 11, 12, 13, 14};
        for (int i = 0; i < reasons.length && i < slots.length; i++) {
            inv.setItem(slots[i], buildReasonItem(reasons[i], type));
        }

        inv.setItem(18, buildItem(Material.ARROW, "&7« Back", false,
                "&7Return to category selection."));

        reporter.openInventory(inv);
    }

    private ItemStack buildCategoryBanner(ReportType type, String targetName) {
        String typeColor = getTypeColor(type);
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta  = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(typeColor + "&l" + type.getDisplay()));
        meta.setLore(Arrays.asList(
                ChatUtil.color("&8&m———————————————————"),
                ChatUtil.color("  &7Reporting &8» &f" + targetName),
                ChatUtil.color("  &7Select the specific reason below."),
                ChatUtil.color("&8&m———————————————————")
        ));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildReasonItem(String reason, ReportType type) {
        String typeColor = getTypeColor(type);
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta  = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&f" + reason));
        meta.setLore(Arrays.asList(
                ChatUtil.color("&8&m———————————————————"),
                ChatUtil.color("  &7Category &8» " + typeColor + type.getDisplay()),
                ChatUtil.color(""),
                ChatUtil.color("  &eClick to submit your report."),
                ChatUtil.color("&8&m———————————————————")
        ));
        item.setItemMeta(meta);
        return item;
    }

    private String[] getReasonsForType(ReportType type) {
        switch (type) {
            case HACKING:
                return new String[]{
                        "Killaura / Combat hacks",
                        "Speed / Movement hacks",
                        "Aimbot / AutoAim",
                        "Reach / Hitbox hacks",
                        "X-Ray / ESP"
                };
            case CHAT_ABUSE:
                return new String[]{
                        "Harassment / Threats",
                        "Slurs / Hate speech",
                        "Doxxing / Personal info",
                        "Advertising",
                        "Toxic behaviour"
                };
            case BUG_ABUSE:
                return new String[]{
                        "Duplication exploit",
                        "Combat / Hitbox bug",
                        "Map / Terrain exploit",
                        "Economy / Kit exploit",
                        "Other exploit"
                };
            case TEAMING:
                return new String[]{
                        "Teaming in solo mode",
                        "Cross-teaming",
                        "Assisting enemy team",
                        "Ghosting"
                };
            case SPAM:
                return new String[]{
                        "Chat flooding",
                        "Command spam",
                        "Repeat messages"
                };
            default:
                return new String[]{
                        "Rule violation",
                        "Inappropriate behaviour",
                        "Other"
                };
        }
    }

    // ── STAFF: Report Queue GUI ──────────────────────────────────────────────

    public void openStaffGUI(Player staff, int page) {
        List<Report> active = plugin.getReportManager().getActiveReports();
        List<Report> open   = plugin.getReportManager().getOpenReports();

        int perPage    = 28;
        int totalPages = Math.max(1, (int) Math.ceil(active.size() / (double) perPage));
        page           = Math.max(0, Math.min(page, totalPages - 1));

        StaffGUIHolder holder = new StaffGUIHolder(page);
        Inventory inv = Bukkit.createInventory(holder, 54, TITLE_STAFF);
        fillBorder(inv, 54, BORDER_STAFF);

        // Queue status banner
        inv.setItem(4, buildQueueBanner(open.size(), active.size(), page + 1, totalPages));

        int[] slots = buildReportSlots();
        int start   = page * perPage;
        for (int i = 0; i < perPage && (start + i) < active.size(); i++) {
            inv.setItem(slots[i], buildReportItem(active.get(start + i)));
        }

        // Pagination — bottom corners
        if (page > 0) {
            inv.setItem(45, buildItem(Material.ARROW, "&7« Previous", false,
                    "&8Page &7" + page + " &8/ &7" + totalPages));
        }
        if (page < totalPages - 1) {
            inv.setItem(53, buildItem(Material.ARROW, "&7Next »", false,
                    "&8Page &7" + (page + 2) + " &8/ &7" + totalPages));
        }

        // Center page indicator
        inv.setItem(49, buildItem(Material.STAINED_GLASS_PANE,
                "&8Page &f" + (page + 1) + " &8/ &f" + totalPages, false, (short) 7));

        staff.openInventory(inv);
    }

    private ItemStack buildQueueBanner(int openCount, int activeCount, int page, int totalPages) {
        String urgency = openCount == 0 ? "&a&lCLEAR" : openCount < 5 ? "&e&lACTIVE" : "&c&lBUSY";
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta  = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&c&lREPORT QUEUE &8— " + urgency));
        meta.setLore(Arrays.asList(
                ChatUtil.color("&8&m——————————————————————————"),
                ChatUtil.color("  &7Open        &8» &c" + openCount),
                ChatUtil.color("  &7In Progress &8» &e" + (activeCount - openCount)),
                ChatUtil.color("  &7Total Active &8» &f" + activeCount),
                ChatUtil.color("  &7Page        &8» &f" + page + " &8/ &f" + totalPages),
                ChatUtil.color("&8&m——————————————————————————"),
                ChatUtil.color("  &aLeft-click  &8» &fHandle report"),
                ChatUtil.color("  &eRight-click &8» &fView details"),
                ChatUtil.color("  &cShift-click &8» &fDismiss report"),
                ChatUtil.color("&8&m——————————————————————————")
        ));
        item.setItemMeta(meta);
        return item;
    }

    private int[] buildReportSlots() {
        List<Integer> slots = new ArrayList<>();
        for (int row = 1; row <= 4; row++)
            for (int col = 1; col <= 7; col++)
                slots.add(row * 9 + col);
        int[] arr = new int[slots.size()];
        for (int i = 0; i < slots.size(); i++) arr[i] = slots.get(i);
        return arr;
    }

    private ItemStack buildReportItem(Report r) {
        boolean isOpen       = r.getStatus() == ReportStatus.OPEN;
        boolean targetOnline = Bukkit.getPlayer(r.getTargetUUID()) != null;

        // Red wool = open, yellow wool = in progress
        short woolColor = (short) (isOpen ? 14 : 4);
        ItemStack item  = new ItemStack(Material.WOOL, 1, woolColor);
        ItemMeta meta   = item.getItemMeta();

        // Display name: colored ID + target name
        meta.setDisplayName(ChatUtil.color(
                (isOpen ? "&c" : "&e") + "#" + r.getId() + " &8| &f" + r.getTargetName()
        ));

        String typeColor  = getTypeColor(r.getType());
        String onlineStr  = targetOnline ? "&a● Online" : "&8● Offline";
        String statusStr  = isOpen ? "&c&lOPEN" : "&e&lIN PROGRESS";

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m————————————————————"));
        lore.add(ChatUtil.color("  &7Status   &8» " + statusStr));
        lore.add(ChatUtil.color("  &7Target   &8» &f" + r.getTargetName() + "  " + onlineStr));
        lore.add(ChatUtil.color("  &7Reporter &8» &7" + r.getReporterName()));
        lore.add(ChatUtil.color("  &7Category &8» " + typeColor + r.getType().getDisplay()));
        lore.add(ChatUtil.color("  &7Reason   &8» &f" + truncate(r.getReason(), 30)));
        lore.add(ChatUtil.color("  &7Time     &8» &8" + SDF.format(new Date(r.getTimestamp()))));
        if (r.getHandlerName() != null) {
            lore.add(ChatUtil.color("  &7Handler  &8» &b" + r.getHandlerName()));
        }
        lore.add(ChatUtil.color("&8&m————————————————————"));
        lore.add(ChatUtil.color("  &aLeft      &8» &fHandle"));
        lore.add(ChatUtil.color("  &eRight     &8» &fDetails"));
        lore.add(ChatUtil.color("  &cShift     &8» &fDismiss"));
        lore.add(ChatUtil.color("&8&m————————————————————"));

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ── STAFF: Detail GUI ────────────────────────────────────────────────────

    public void openDetailGUI(Player staff, Report r) {
        DetailGUIHolder holder = new DetailGUIHolder(r.getId());
        Inventory inv = Bukkit.createInventory(holder, 27, TITLE_DETAIL);
        fillBorder(inv, 27, BORDER_STAFF);

        boolean targetOnline = Bukkit.getPlayer(r.getTargetUUID()) != null;
        boolean canAct = r.getStatus() != ReportStatus.RESOLVED
                && r.getStatus() != ReportStatus.DISMISSED;

        // Center: full report info book
        inv.setItem(13, buildDetailCenter(r, targetOnline));

        if (canAct) {
            // Slot 10: Handle
            inv.setItem(10, buildItem(Material.EMERALD, "&a&lHandle", true,
                    "&7Claim this report and mark",
                    "&7it as In Progress.",
                    "",
                    "&eClick to handle"));

            // Slot 12: Teleport (if online)
            if (targetOnline) {
                inv.setItem(12, buildItem(Material.ENDER_PEARL, "&b&lTeleport", false,
                        "&7Target is &aonline&8.",
                        "",
                        "&eClick to teleport"));
            }

            // Slot 14: Resolve
            inv.setItem(14, buildItem(Material.WOOL, "&a&lResolve", false, (short) 5,
                    "&7Mark this report as resolved.",
                    "&7You will type the outcome in chat.",
                    "",
                    "&eClick to resolve"));

            // Slot 16: Dismiss
            inv.setItem(16, buildItem(Material.REDSTONE, "&c&lDismiss", false,
                    "&7Mark as invalid / no action taken.",
                    "",
                    "&eClick to dismiss"));
        }

        // Bottom-center: back button
        inv.setItem(22, buildItem(Material.ARROW, "&8« Back to Queue", false,
                "&7Return to the report list."));

        staff.openInventory(inv);
    }

    private ItemStack buildDetailCenter(Report r, boolean targetOnline) {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta  = item.getItemMeta();

        String typeColor = getTypeColor(r.getType());
        meta.setDisplayName(ChatUtil.color("&c&lReport &8#" + r.getId()));

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m——————————————————————————"));
        lore.add(ChatUtil.color("  &7Reporter  &8» &f" + r.getReporterName()));
        lore.add(ChatUtil.color("  &7Target    &8» &c" + r.getTargetName()
                + "  " + (targetOnline ? "&a● Online" : "&8● Offline")));
        lore.add(ChatUtil.color("  &7Category  &8» " + typeColor + r.getType().getDisplay()));
        lore.add(ChatUtil.color("  &7Reason    &8» &f" + r.getReason()));
        lore.add(ChatUtil.color("  &7Status    &8» " + statusLabel(r.getStatus())));
        lore.add(ChatUtil.color("  &7Submitted &8» &8" + SDF.format(new Date(r.getTimestamp()))));
        if (r.getHandlerName() != null)
            lore.add(ChatUtil.color("  &7Handler   &8» &b" + r.getHandlerName()));
        if (r.getResolution() != null)
            lore.add(ChatUtil.color("  &7Outcome   &8» &a" + r.getResolution()));
        if (!r.getNotes().isEmpty()) {
            lore.add(ChatUtil.color(""));
            lore.add(ChatUtil.color("  &7Notes:"));
            for (String n : r.getNotes())
                lore.add(ChatUtil.color("    &8• &7" + n));
        }
        lore.add(ChatUtil.color("&8&m——————————————————————————"));

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ── extractReportId ──────────────────────────────────────────────────────

    /**
     * Extracts report ID from staff GUI wool item display name.
     * Format after strip: "#1001 | PlayerName"
     */
    public static String extractReportId(ItemStack item) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return null;
        String name = ChatColor.stripColor(item.getItemMeta().getDisplayName());
        if (!name.startsWith("#")) return null;
        String[] parts = name.split(" ");
        return parts.length > 0 ? parts[0].substring(1) : null;
    }

    // ── HELPERS ──────────────────────────────────────────────────────────────

    private ItemStack buildTypeItem(ReportType type) {
        Material mat     = getTypeMaterial(type);
        String color     = getTypeColor(type);
        String typeDesc  = getTypeDesc(type);

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m———————————————————"));
        lore.add(ChatUtil.color("  &7" + typeDesc));
        lore.add(ChatUtil.color(""));
        lore.add(ChatUtil.color("  &eClick to continue &8»"));
        lore.add(ChatUtil.color("&8&m———————————————————"));

        ItemStack item = new ItemStack(mat);
        ItemMeta meta  = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(color + "&l" + type.getDisplay()));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    @SuppressWarnings("deprecation")
    private ItemStack buildTargetHead(Player target) {
        ItemStack skull = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta meta  = (SkullMeta) skull.getItemMeta();
        meta.setOwner(target.getName());
        meta.setDisplayName(ChatUtil.color("&c&l" + target.getName()));
        meta.setLore(Arrays.asList(
                ChatUtil.color("&8&m———————————————————"),
                ChatUtil.color("  &7Select a category below"),
                ChatUtil.color("  &7to submit your report."),
                ChatUtil.color("&8&m———————————————————")
        ));
        skull.setItemMeta(meta);
        return skull;
    }

    private void fillBorder(Inventory inv, int size, short color) {
        ItemStack pane = new ItemStack(Material.STAINED_GLASS_PANE, 1, color);
        ItemMeta meta  = pane.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&r"));
        pane.setItemMeta(meta);
        for (int i = 0; i < 9; i++) inv.setItem(i, pane);
        for (int i = size - 9; i < size; i++) inv.setItem(i, pane);
        for (int i = 0; i < size; i += 9) inv.setItem(i, pane);
        for (int i = 8; i < size; i += 9) inv.setItem(i, pane);
    }

    private ItemStack buildItem(Material mat, String name, boolean glow, String... lore) {
        return buildItem(mat, name, glow, (short) 0, lore);
    }

    private ItemStack buildItem(Material mat, String name, boolean glow, short data, String... lore) {
        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta  = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        if (lore.length > 0) {
            List<String> l = new ArrayList<>();
            for (String line : lore) l.add(ChatUtil.color(line));
            meta.setLore(l);
        }
        if (glow) {
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        item.setItemMeta(meta);
        return item;
    }

    // ── Type presentation helpers ─────────────────────────────────────────────

    private String getTypeColor(ReportType type) {
        switch (type) {
            case HACKING:    return "&c";
            case CHAT_ABUSE: return "&e";
            case BUG_ABUSE:  return "&6";
            case TEAMING:    return "&b";
            case SPAM:       return "&a";
            default:         return "&7";
        }
    }

    private Material getTypeMaterial(ReportType type) {
        switch (type) {
            case HACKING:    return Material.DIAMOND_SWORD;
            case CHAT_ABUSE: return Material.BOOK_AND_QUILL;
            case BUG_ABUSE:  return Material.REDSTONE;
            case TEAMING:    return Material.IRON_SWORD;
            case SPAM:       return Material.PAPER;
            default:         return Material.NETHER_STAR;
        }
    }

    private String getTypeDesc(ReportType type) {
        switch (type) {
            case HACKING:    return "Hacks, cheats or illegal clients.";
            case CHAT_ABUSE: return "Harassment or toxic behaviour.";
            case BUG_ABUSE:  return "Exploiting bugs or unintended mechanics.";
            case TEAMING:    return "Illegal alliances in solo modes.";
            case SPAM:       return "Flooding chat with repeated messages.";
            default:         return "Something not listed above.";
        }
    }

    private String statusLabel(ReportStatus s) {
        switch (s) {
            case OPEN:        return ChatUtil.color("&c&lOPEN");
            case IN_PROGRESS: return ChatUtil.color("&e&lIN PROGRESS");
            case RESOLVED:    return ChatUtil.color("&a&lRESOLVED");
            case DISMISSED:   return ChatUtil.color("&7&lDISMISSED");
            default:          return s.name();
        }
    }

    private String truncate(String s, int max) {
        return s.length() > max ? s.substring(0, max) + "..." : s;
    }
}