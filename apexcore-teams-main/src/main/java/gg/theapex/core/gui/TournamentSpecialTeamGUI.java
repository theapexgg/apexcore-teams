package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class TournamentSpecialTeamGUI implements InventoryHolder {

    public static final String TITLE_PREFIX = ChatUtil.color("&6APEX x PURE Team &8#");

    private static final int[] MEMBER_SLOTS = {11, 13, 15};

    private final ApexCore plugin;
    private final TournamentManager tm;
    private final int teamIndex;
    private final Map<Integer, Integer> slotToMember = new HashMap<>();
    private Inventory inventory;

    public TournamentSpecialTeamGUI(ApexCore plugin, int teamIndex) {
        this.plugin = plugin;
        this.tm = plugin.getTournamentManager();
        this.teamIndex = teamIndex;
    }

    public void open(Player player) {
        render(player);
    }

    public void render(Player player) {
        slotToMember.clear();
        inventory = Bukkit.createInventory(this, 27, TITLE_PREFIX + teamIndex);
        fillBorder();

        List<String> members = tm.getSpecialTeamMemberNames(teamIndex);
        for (int i = 0; i < MEMBER_SLOTS.length; i++) {
            String name = i < members.size() ? members.get(i) : "";
            inventory.setItem(MEMBER_SLOTS[i], buildMemberItem(i, name));
            slotToMember.put(MEMBER_SLOTS[i], i);
        }

        inventory.setItem(4, makeItem(Material.NAME_TAG, "&6&l" + tm.getSpecialTeamDisplayName(teamIndex),
                "&7Click a player slot to type an IGN in chat.",
                "&7Each team requires &f" + tm.getSpecialTeamSize() + " &7players.",
                "&7Refills: &f" + tm.getSpecialTeamRefillSummary(teamIndex),
                "&8/t champion refill " + teamIndex + " <username>",
                "&7Real priority: " + (tm.isSpecialRealMemberPriorityEnabled() ? "&aEnabled" : "&cDisabled")));
        inventory.setItem(18, makeItem(Material.ARROW, "&e&lBack", "&7Return to the APEX x PURE setup."));
        inventory.setItem(22, makeItem(Material.REDSTONE_BLOCK, "&c&lClear Team", "&7Remove all IGNs from this team."));
        inventory.setItem(26, makeItem(Material.EMERALD, "&a&lSave", "&7Saved automatically.", "&eClick &8→ &7Back"));

        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    public int getTeamIndex() { return teamIndex; }

    public Integer getMemberAtSlot(int slot) {
        return slotToMember.get(slot);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private ItemStack buildMemberItem(int memberIndex, String name) {
        boolean set = name != null && !name.trim().isEmpty();
        ItemStack item = new ItemStack(set ? Material.SKULL_ITEM : Material.PAPER, 1, set ? (short) 3 : (short) 0);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(set ? "&a&l" + name : "&e&lPlayer " + (memberIndex + 1)));
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8team-" + teamIndex + ":slot-" + (memberIndex + 1)));
        lore.add(ChatUtil.color(set ? "&a✔ IGN set" : "&eClick to set IGN"));
        lore.add(ChatUtil.color(""));
        lore.add(ChatUtil.color("&eLeft Click &8→ &7Type/change IGN"));
        lore.add(ChatUtil.color("&cRight Click &8→ &7Clear this slot"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void fillBorder() {
        ItemStack border = glassPane(7);
        for (int i = 0; i < inventory.getSize(); i++) inventory.setItem(i, border);
        inventory.setItem(10, glassPane(8));
        inventory.setItem(12, glassPane(8));
        inventory.setItem(14, glassPane(8));
        inventory.setItem(16, glassPane(8));
    }

    private ItemStack makeItem(Material mat, String name, String... loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(name));
        List<String> lore = new ArrayList<>();
        for (String line : loreLines) lore.add(ChatUtil.color(line));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack glassPane(int colorData) {
        ItemStack glass = new ItemStack(Material.STAINED_GLASS_PANE, 1, (short) colorData);
        ItemMeta meta = glass.getItemMeta();
        meta.setDisplayName(" ");
        glass.setItemMeta(meta);
        return glass;
    }
}
