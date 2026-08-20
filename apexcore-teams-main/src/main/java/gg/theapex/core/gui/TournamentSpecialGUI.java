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

public class TournamentSpecialGUI implements InventoryHolder {

    private static final int[] TEAM_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29
    };

    private final ApexCore plugin;
    private final TournamentManager tm;
    private final Map<Integer, Integer> slotToTeam = new HashMap<>();
    private Inventory inventory;

    public TournamentSpecialGUI(ApexCore plugin) {
        this.plugin = plugin;
        this.tm = plugin.getTournamentManager();
    }

    public void open(Player player) {
        render(player);
    }

    public void render(Player player) {
        slotToTeam.clear();
        inventory = Bukkit.createInventory(this, 54, ChatUtil.color("&4&lAdmin &8✦ &6" + tm.getSpecialShortName()));
        fillBorder();

        for (int i = 0; i < TEAM_SLOTS.length; i++) {
            int teamIndex = i + 1;
            inventory.setItem(TEAM_SLOTS[i], buildTeamItem(teamIndex));
            slotToTeam.put(TEAM_SLOTS[i], teamIndex);
        }

        int complete = tm.countCompleteSpecialTeams();
        int total = tm.getSpecialTeamCount();
        inventory.setItem(31, makeItem(Material.BOOK, "&6&l" + tm.getSpecialDisplayName(),
                "&7Teams: &f" + total + " &8(&a" + complete + " ready&8)",
                "&7Team size: &f" + tm.getSpecialTeamSize() + "v" + tm.getSpecialTeamSize(),
                "&7Week 1: &f16 teams &8→ &f8 &7winners &8(&eBO3&8)",
                "&7Week 2: &f8 teams &8→ &f4 &7winners &8(&eBO3&8)",
                "&7Week 3: &f4 teams &8→ &f2 &7finalists &8(&eBO3&8)",
                "&7Week 4: &fFinal &8(&6BO5&8)",
                "",
                "&8Staff starts the championship when players are online."));

        inventory.setItem(45, makeItem(Material.ARROW, "&e&lOpen Arena Panel",
                "&7Configure duel arenas and Team 1 / Team 2 spawns.",
                "&eClick &8→ &7Open /t arenas"));
        inventory.setItem(47, makeItem(Material.CHEST, "&b&lOpen Kit Editor",
                "&7Edit the tournament kit loadout.",
                "&eClick &8→ &7Open /t kits"));
        inventory.setItem(49, makeItem(complete >= total ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                complete >= total ? "&a&lStart Championship" : "&c&lNot Ready",
                "&7Required: &f" + total + " &7complete teams",
                "&7Current: &f" + complete + "&7/&f" + total,
                "&7Kit: &f" + tm.getSpecialKitId(),
                "&7Prize: &f" + tm.getSpecialPrizeKey(),
                "&7Refills: &fmax " + tm.getSpecialMaxRefillsPerTeam() + " per team",
                "&7Real priority: " + (tm.isSpecialRealMemberPriorityEnabled() ? "&aEnabled" : "&cDisabled"),
                "",
                complete >= total ? "&aClick to start Week 1." : "&cFill every team first."));
        inventory.setItem(51, makeItem(Material.NETHER_STAR, "&d&lResume Saved Championship",
                "&7Restarts the saved APEX x PURE bracket.",
                "&8Use only after a restart/crash."));
        inventory.setItem(53, makeItem(Material.INK_SACK, "&c&lClose", "&7Close this menu"));

        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    public Integer getTeamAtSlot(int slot) {
        return slotToTeam.get(slot);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private ItemStack buildTeamItem(int index) {
        boolean ready = tm.isSpecialTeamComplete(index);
        List<String> members = tm.getSpecialTeamMemberNames(index);
        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8apex-pure-team-" + index));
        lore.add(ChatUtil.color(ready ? "&a✔ Ready for bracket" : "&e⚠ Missing players"));
        lore.add(ChatUtil.color(""));
        for (int i = 0; i < tm.getSpecialTeamSize(); i++) {
            String name = i < members.size() ? members.get(i) : "";
            lore.add(ChatUtil.color((name == null || name.trim().isEmpty() ? "&c✖ Empty" : "&a✔ &f" + name)
                    + " &8(Player " + (i + 1) + ")"));
        }
        lore.add(ChatUtil.color(""));
        lore.add(ChatUtil.color("&7Refills: &f" + tm.getSpecialTeamRefillSummary(index)));
        lore.add(ChatUtil.color("&8/t champion refill " + index + " <username>"));
        lore.add(ChatUtil.color(""));
        lore.add(ChatUtil.color("&eClick &8→ &7Edit this team"));
        lore.add(ChatUtil.color("&cShift+Click &8→ &7Clear this team"));

        ItemStack item = new ItemStack(Material.WOOL, 1, ready ? (short) 5 : (short) 4);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color((ready ? "&a&l" : "&e&l") + tm.getSpecialTeamDisplayName(index)));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void fillBorder() {
        ItemStack border = glassPane(7);
        for (int i = 0; i < 9; i++) inventory.setItem(i, border);
        for (int i = 9; i < 45; i += 9) {
            inventory.setItem(i, border);
            inventory.setItem(i + 8, border);
        }
        for (int i = 36; i < 45; i++) {
            if (inventory.getItem(i) == null) inventory.setItem(i, glassPane(8));
        }
    }

    private ItemStack makeItem(Material mat, String name, String... loreLines) {
        ItemStack item = mat == Material.INK_SACK ? new ItemStack(mat, 1, (short) 1) : new ItemStack(mat);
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
