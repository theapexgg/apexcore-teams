package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.TeamChallenge;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.TeamChallengeManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Weekly Team Challenges GUI — 3 offered slots, claim up to 2.
 * Click routing is by slot index.
 */
public class TeamChallengeGUI {

    public static final String TITLE = ChatColor.DARK_GRAY + "Team Challenges";

    /** GUI slot → challenge list index. */
    public static final Map<Integer, Integer> SLOT_TO_INDEX;

    static {
        Map<Integer, Integer> map = new LinkedHashMap<Integer, Integer>();
        map.put(11, 0);
        map.put(13, 1);
        map.put(15, 2);
        SLOT_TO_INDEX = Collections.unmodifiableMap(map);
    }

    private final ApexCore plugin;

    public TeamChallengeGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, Clan clan) {
        TeamChallengeManager mgr = plugin.getTeamChallengeManager();
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);

        ItemStack gray = makeGlass((short) 7);
        ItemStack black = makeGlass((short) 15);
        for (int i = 0; i < 27; i++) inv.setItem(i, gray);
        for (int s : new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26}) {
            inv.setItem(s, black);
        }

        List<TeamChallenge> challenges = mgr != null
                ? mgr.getOrRefreshChallenges(clan)
                : Collections.<TeamChallenge>emptyList();

        int claimed = clan.getWeeklyChallengesClaimed();
        int maxClaim = mgr != null ? mgr.getMaxClaimable() : 2;

        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta infoMeta = info.getItemMeta();
        infoMeta.setDisplayName(color("&b&lWeekly Team Challenges"));
        List<String> infoLore = new ArrayList<String>();
        infoLore.add(color("&7Claim up to &f" + maxClaim + " &7of &f" + challenges.size() + " &7this week."));
        infoLore.add(color("&7Claimed: &f" + claimed + "/" + maxClaim));
        infoLore.add(color(""));
        infoLore.add(color("&7Tokens buy upgrades. Points score Top Team."));
        infoLore.add(color("&8Kill progress uses the live anti-farm gate."));
        infoMeta.setLore(infoLore);
        info.setItemMeta(infoMeta);
        inv.setItem(4, info);

        for (Map.Entry<Integer, Integer> entry : SLOT_TO_INDEX.entrySet()) {
            int index = entry.getValue();
            if (index >= challenges.size()) continue;
            inv.setItem(entry.getKey(), challengeItem(challenges.get(index), claimed, maxClaim));
        }

        player.openInventory(inv);
    }

    public static Integer challengeIndexAtSlot(int slot) {
        return SLOT_TO_INDEX.get(slot);
    }

    private ItemStack challengeItem(TeamChallenge challenge, int claimed, int maxClaim) {
        boolean complete = challenge.isComplete();
        boolean claimedAlready = challenge.isClaimed();
        short data = claimedAlready ? (short) 5 : (complete ? (short) 10 : (short) 8);
        ItemStack item = new ItemStack(Material.INK_SACK, 1, data);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color((claimedAlready ? "&a" : (complete ? "&e" : "&7"))
                + "&l" + challenge.getDisplayName()));

        List<String> lore = new ArrayList<String>();
        lore.add(color("&8" + challenge.typeLabel()));
        lore.add(color(""));
        lore.add(color("&7" + challenge.getDescription()));
        lore.add(color(""));
        lore.add(color("&fProgress: &b" + challenge.progressLabel()));
        if (challenge.getTokenReward() > 0) {
            lore.add(color("&fReward: &b" + challenge.getTokenReward() + " Team Tokens"));
        }
        int pointsReward = TeamChallengeManager.claimablePoints(challenge);
        if (pointsReward > 0) {
            lore.add(color((challenge.getTokenReward() > 0 ? "&f        " : "&fReward: ")
                    + "&6" + pointsReward + " Team Points"));
        }
        if (challenge.getTokenReward() <= 0 && pointsReward <= 0) {
            lore.add(color("&fReward: &7none"));
        }
        lore.add(color(""));
        if (claimedAlready) {
            lore.add(color("&a&lCLAIMED"));
        } else if (complete) {
            if (claimed >= maxClaim) {
                lore.add(color("&cWeekly claim limit reached."));
            } else {
                lore.add(color("&eClick to claim!"));
            }
        } else {
            lore.add(color("&7Keep playing to complete this."));
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack makeGlass(short data) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(" ");
        g.setItemMeta(m);
        return g;
    }

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
