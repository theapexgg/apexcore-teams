package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.listeners.FishingCaptchaListener;
import gg.theapex.core.utils.ChatUtil;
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
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Anti-autofish check: click the named wool colour. Closing the menu is a fishing ban.
 */
public class FishingCaptchaGUI implements Listener {

    private static final int SIZE = 27;
    private static final int INFO_SLOT = 4;
    private static final int DECOY_COUNT = 8;
    private static final Integer[] COLOR_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24
    };

    private final ApexCore plugin;

    public FishingCaptchaGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, CaptchaColor target) {
        Inventory inv = Bukkit.createInventory(new Holder(target), SIZE, title(target));

        ItemStack filler = pane((short) 15);
        for (int i = 0; i < SIZE; i++) {
            inv.setItem(i, filler);
        }
        inv.setItem(INFO_SLOT, infoItem(target));

        List<Integer> slots = new ArrayList<Integer>(Arrays.asList(COLOR_SLOTS));
        Collections.shuffle(slots, ThreadLocalRandom.current());

        List<CaptchaColor> palette = CaptchaColor.paletteWith(target, DECOY_COUNT);
        Collections.shuffle(palette, ThreadLocalRandom.current());

        int place = Math.min(palette.size(), slots.size());
        for (int i = 0; i < place; i++) {
            inv.setItem(slots.get(i), palette.get(i).toWool());
        }

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.NOTE_PLING, 1f, 1.4f);
    }

    public static boolean isViewing(Player player) {
        if (player == null || player.getOpenInventory() == null) return false;
        Inventory top = player.getOpenInventory().getTopInventory();
        return top != null && top.getHolder() instanceof Holder;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (event.getInventory() == null || !(event.getInventory().getHolder() instanceof Holder)) return;

        event.setCancelled(true);
        if (event.getClickedInventory() != null
                && event.getClickedInventory().equals(event.getWhoClicked().getInventory())) {
            ((Player) event.getWhoClicked()).updateInventory();
            return;
        }

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getInventory().getSize()) return;

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() != Material.WOOL) return;

        CaptchaColor picked = CaptchaColor.fromWoolData(clicked.getDurability());
        if (picked == null) return;

        Player player = (Player) event.getWhoClicked();
        FishingCaptchaListener listener = plugin.getFishingCaptchaListener();
        if (listener == null) return;
        listener.onCaptchaClick(player, picked);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory() == null || !(event.getInventory().getHolder() instanceof Holder)) return;
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        if (event.getInventory() == null || !(event.getInventory().getHolder() instanceof Holder)) return;

        Player player = (Player) event.getPlayer();
        FishingCaptchaListener listener = plugin.getFishingCaptchaListener();
        if (listener == null) return;
        listener.onCaptchaClosed(player);
    }

    static String title(CaptchaColor color) {
        return ChatUtil.color("&8Click the " + color.chatCode + color.displayName);
    }

    private ItemStack infoItem(CaptchaColor target) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color("&e&lClick the " + target.chatCode + "&l" + target.displayName));
        meta.setLore(Arrays.asList(
                ChatUtil.color("&7Pick the matching wool."),
                ChatUtil.color("&7Wrong colour uses an attempt."),
                ChatUtil.color("&cLeave this menu and fishing is banned.")
        ));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack pane(short data) {
        ItemStack item = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(" ");
        item.setItemMeta(meta);
        return item;
    }

    public static final class Holder implements InventoryHolder {
        private final CaptchaColor target;

        Holder(CaptchaColor target) {
            this.target = target;
        }

        public CaptchaColor getTarget() {
            return target;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    /**
     * Distinct 1.8 wool colours. Names stay short so the inventory title fits 32 chars.
     */
    public enum CaptchaColor {
        RED("Red", "&c", 14),
        ORANGE("Orange", "&6", 1),
        YELLOW("Yellow", "&e", 4),
        LIME("Lime", "&a", 5),
        CYAN("Cyan", "&3", 9),
        BLUE("Blue", "&9", 11),
        PURPLE("Purple", "&5", 10),
        PINK("Pink", "&d", 6),
        WHITE("White", "&f", 0),
        BLACK("Black", "&8", 15);

        final String displayName;
        final String chatCode;
        final short woolData;

        CaptchaColor(String displayName, String chatCode, int woolData) {
            this.displayName = displayName;
            this.chatCode = chatCode;
            this.woolData = (short) woolData;
        }

        public String displayName() {
            return displayName;
        }

        public String chatCode() {
            return chatCode;
        }

        ItemStack toWool() {
            ItemStack wool = new ItemStack(Material.WOOL, 1, woolData);
            ItemMeta meta = wool.getItemMeta();
            meta.setDisplayName(ChatUtil.color(chatCode + "&l" + displayName));
            meta.setLore(Collections.singletonList(ChatUtil.color("&7Click if this is the colour.")));
            wool.setItemMeta(meta);
            return wool;
        }

        public static CaptchaColor random() {
            CaptchaColor[] values = values();
            return values[ThreadLocalRandom.current().nextInt(values.length)];
        }

        static CaptchaColor fromWoolData(short data) {
            CaptchaColor[] values = values();
            for (int i = 0; i < values.length; i++) {
                if (values[i].woolData == data) return values[i];
            }
            return null;
        }

        static List<CaptchaColor> paletteWith(CaptchaColor target, int decoys) {
            List<CaptchaColor> pool = new ArrayList<CaptchaColor>(Arrays.asList(values()));
            pool.remove(target);
            Collections.shuffle(pool, ThreadLocalRandom.current());
            int take = Math.min(decoys, pool.size());
            List<CaptchaColor> out = new ArrayList<CaptchaColor>(take + 1);
            out.add(target);
            for (int i = 0; i < take; i++) {
                out.add(pool.get(i));
            }
            return out;
        }
    }
}
