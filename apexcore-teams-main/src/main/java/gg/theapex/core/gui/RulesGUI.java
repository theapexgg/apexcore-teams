package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.RulesManager;
import gg.theapex.core.managers.RulesManager.RuleSection;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Paginated network rules GUI — hub + per-section detail views.
 */
public class RulesGUI implements Listener {

    public static final String HUB_TITLE_PREFIX = ChatUtil.color("&8▎ &c&lNETWORK RULES");
    private static final String DETAIL_TITLE_PREFIX = ChatUtil.color("&8▎ &7Rules &8▎ ");

    private static final int SLOT_PREV = 36;
    private static final int SLOT_BACK = 40;
    private static final int SLOT_NEXT = 44;
    private static final int SLOT_CONTENT = 4;

    private static final int[] HUB_SLOTS = {
            20, 21, 22, 23, 24,
            30, 31, 32, 33
    };

    private final ApexCore plugin;
    private final RulesManager rules;

    public RulesGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.rules = plugin.getRulesManager();
    }

    public static final class HubHolder implements InventoryHolder {
        private final Map<Integer, String> slotToSection = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public static final class DetailHolder implements InventoryHolder {
        final String sectionId;
        final int page;

        DetailHolder(String sectionId, int page) {
            this.sectionId = sectionId;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public void openHub(Player player) {
        HubHolder holder = new HubHolder();
        String title = ChatUtil.color(rules.getHubTitle());
        Inventory inv = Bukkit.createInventory(holder, 54, title);

        fillFrame(inv, (short) 14, (short) 15);

        inv.setItem(4, icon(Material.BOOK, "&c&lNetwork Rules",
                "&7Read before you play.",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&7These rules apply to every player.",
                "&7Breaking them may result in punishment.",
                "&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬",
                "&7Appeals: &9discord.gg/theapex"));

        List<RuleSection> sections = rules.getSections();
        for (int i = 0; i < sections.size() && i < HUB_SLOTS.length; i++) {
            RuleSection section = sections.get(i);
            int slot = HUB_SLOTS[i];
            holder.slotToSection.put(slot, section.getId());
            inv.setItem(slot, sectionIcon(section));
        }

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.LEVEL_UP, 0.15f, 1.2f);
    }

    public void openSection(Player player, String sectionId) {
        openSection(player, sectionId, 0);
    }

    public void openSection(Player player, String sectionId, int page) {
        RuleSection section = rules.getSection(sectionId);
        if (section == null) {
            player.sendMessage(ChatUtil.color("&cUnknown rules section. Use &e/rules &cfor the menu."));
            return;
        }

        int maxPage = rules.getPageCount(section) - 1;
        int safePage = Math.max(0, Math.min(page, maxPage));

        DetailHolder holder = new DetailHolder(section.getId(), safePage);
        String plainTitle = ChatColor.stripColor(ChatUtil.color(section.getTitle()));
        String title = DETAIL_TITLE_PREFIX + plainTitle;
        if (title.length() > 32) {
            title = DETAIL_TITLE_PREFIX + section.getId();
        }
        Inventory inv = Bukkit.createInventory(holder, 45, title);

        fillFrame(inv, (short) 7, (short) 15);

        List<String> pageLines = rules.getPageLines(section, safePage);
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        for (String line : pageLines) {
            lore.add(ChatUtil.color(line));
        }
        lore.add(ChatUtil.color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(ChatUtil.color("&7Page &f" + (safePage + 1) + "&7/&f" + rules.getPageCount(section)));

        ItemStack book = new ItemStack(Material.BOOK, 1);
        ItemMeta meta = book.getItemMeta();
        meta.setDisplayName(ChatUtil.color(section.getTitle()));
        meta.setLore(lore);
        meta.addEnchant(Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        book.setItemMeta(meta);
        inv.setItem(SLOT_CONTENT, book);

        if (safePage > 0) {
            inv.setItem(SLOT_PREV, icon(Material.ARROW, "&e&lPrevious Page",
                    "&7Go to page " + safePage));
        }
        inv.setItem(SLOT_BACK, icon(Material.BARRIER, "&c&lBack",
                "&7Return to rules menu"));
        if (safePage < maxPage) {
            inv.setItem(SLOT_NEXT, icon(Material.ARROW, "&e&lNext Page",
                    "&7Go to page " + (safePage + 2)));
        }

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.25f);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;

        Inventory top = e.getView().getTopInventory();
        if (top == null) return;

        InventoryHolder holder = top.getHolder();
        if (holder instanceof HubHolder) {
            e.setCancelled(true);
            Player player = (Player) e.getWhoClicked();
            if (e.getCurrentItem() == null || e.getCurrentItem().getType() == Material.AIR) return;

            HubHolder hub = (HubHolder) holder;
            String sectionId = hub.slotToSection.get(e.getSlot());
            if (sectionId != null) {
                player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.25f);
                openSection(player, sectionId, 0);
            }
            return;
        }

        if (holder instanceof DetailHolder) {
            e.setCancelled(true);
            Player player = (Player) e.getWhoClicked();
            DetailHolder detail = (DetailHolder) holder;

            if (e.getSlot() == SLOT_BACK) {
                player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.25f);
                openHub(player);
            } else if (e.getSlot() == SLOT_PREV) {
                player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.25f);
                openSection(player, detail.sectionId, detail.page - 1);
            } else if (e.getSlot() == SLOT_NEXT) {
                player.playSound(player.getLocation(), Sound.CLICK, 0.4f, 1.25f);
                openSection(player, detail.sectionId, detail.page + 1);
            }
        }
    }

    public boolean isRulesInventory(String title) {
        if (title == null) return false;
        return title.equals(ChatUtil.color(rules.getHubTitle()))
                || title.startsWith(DETAIL_TITLE_PREFIX);
    }

    private ItemStack sectionIcon(RuleSection section) {
        ItemStack item = new ItemStack(section.getIcon(), 1, section.getIconData());
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(section.getTitle()));
        List<String> lore = new ArrayList<>();
        if (section.getSummary() != null && !section.getSummary().isEmpty()) {
            lore.add(ChatUtil.color(section.getSummary()));
        }
        lore.add("");
        lore.add(ChatUtil.color("&8▸ &7Click to read"));
        meta.setLore(lore);
        meta.addEnchant(Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        return item;
    }

    private static void fillFrame(Inventory inv, short fillerData, short edgeData) {
        ItemStack filler = pane(fillerData);
        ItemStack edge = pane(edgeData);
        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            inv.setItem(i, filler);
        }
        int cols = 9;
        int rows = size / cols;
        for (int i = 0; i < cols; i++) {
            inv.setItem(i, edge);
            inv.setItem(size - cols + i, edge);
        }
        for (int r = 0; r < rows; r++) {
            inv.setItem(r * cols, edge);
            inv.setItem(r * cols + (cols - 1), edge);
        }
    }

    private static ItemStack pane(short data) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(" ");
        g.setItemMeta(m);
        return g;
    }

    private static ItemStack icon(Material mat, String name, String... lore) {
        ItemStack it = new ItemStack(mat, 1);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lines = new ArrayList<>();
        for (String s : lore) {
            lines.add(ChatUtil.color(s));
        }
        meta.setLore(lines);
        meta.addEnchant(Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        it.setItemMeta(meta);
        return it;
    }
}
