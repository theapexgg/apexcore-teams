package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.TeamUpgrade;
import gg.theapex.core.data.Clan;
import gg.theapex.core.managers.ClanManager;
import gg.theapex.core.utils.GuiTitles;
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
 * Three-branch Team Upgrade tree. Click routing is by inventory slot index
 * (see {@link #SLOT_TO_UPGRADE}) — not by Material — so nodes stay unambiguous.
 */
public class ClanUpgradeGUI {

    private final ApexCore plugin;
    public static final String TITLE = GuiTitles.action("TEAM UPGRADES");

    /** Slot → upgrade. Outpost left, Team center/right, Yield between vault and bank. */
    public static final Map<Integer, TeamUpgrade> SLOT_TO_UPGRADE;

    static {
        Map<Integer, TeamUpgrade> map = new LinkedHashMap<Integer, TeamUpgrade>();
        // Outpost (linear)
        map.put(10, TeamUpgrade.OUTPOST_ALARM);
        map.put(19, TeamUpgrade.GARRISON);
        map.put(28, TeamUpgrade.ENTRENCHMENT);
        map.put(37, TeamUpgrade.OUTPOST_RECOVERY);

        // Series era: Expanded Roster retired — clans cap at 8, the Series
        // slate is 4 from your 8. Slots 12/21 stay empty (no locked tease).

        // Team — vault column
        map.put(14, TeamUpgrade.VAULT_EXPANSION_I);
        map.put(23, TeamUpgrade.VAULT_EXPANSION_II);
        map.put(32, TeamUpgrade.VAULT_EXPANSION_III);

        // Yield — hold payouts
        map.put(15, TeamUpgrade.MINT_PRESS);
        map.put(24, TeamUpgrade.FORGE_SURPLUS);
        map.put(33, TeamUpgrade.OUTPOST_KEYS);

        // Team — bank storage column
        map.put(16, TeamUpgrade.BANK_STORAGE_I);
        map.put(25, TeamUpgrade.BANK_STORAGE_II);
        map.put(34, TeamUpgrade.BANK_STORAGE_III);
        SLOT_TO_UPGRADE = Collections.unmodifiableMap(map);
    }

    private static final int TOKEN_INFO_SLOT = 4;
    private static final int NAMETAG_SLOT = 40;
    private static final int HELP_SLOT = 49;
    private static final int BRANCH_OUTPOST_SLOT = 1;
    private static final int BRANCH_YIELD_SLOT = 5;
    private static final int BRANCH_TEAM_SLOT = 7;
    private static final int PROGRESS_SLOT = 45;

    public ClanUpgradeGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, Clan clan) {
        Inventory inv = Bukkit.createInventory(null, 54, TITLE);

        ItemStack soft = makeGlass((short) 7);
        ItemStack hard = makeGlass((short) 15);
        for (int i = 0; i < 54; i++) inv.setItem(i, soft);
        int[] borders = {
                0, 1, 2, 3, 4, 5, 6, 7, 8,
                9, 17, 18, 26, 27, 35, 36, 44,
                45, 46, 47, 48, 49, 50, 51, 52, 53
        };
        for (int s : borders) inv.setItem(s, hard);

        // Soft divider between Outpost and Team branches
        ItemStack divider = makeGlass((short) 1); // orange
        for (int s : new int[]{11, 20, 29, 38}) inv.setItem(s, divider);

        // Vertical connectors on Outpost column (subtle)
        ItemStack outpostRail = makeNamedGlass((short) 4, "&6┃");
        inv.setItem(18, outpostRail);
        inv.setItem(27, outpostRail);
        inv.setItem(36, outpostRail);

        // Team branch rails
        ItemStack teamRail = makeNamedGlass((short) 3, "&b┃");
        inv.setItem(22, teamRail);
        inv.setItem(31, teamRail);

        inv.setItem(BRANCH_OUTPOST_SLOT, labelItem(Material.BEACON, "&6&lOutpost Branch",
                "&8Coordination path",
                "",
                "&7Zone control & defense tools.",
                "&7No damage, armour, or potion power.",
                "",
                "&eBuy top → bottom &7(each unlocks the next)."));

        inv.setItem(BRANCH_YIELD_SLOT, labelItem(Material.EMERALD, "&e&lYield Branch",
                "&8Hold payouts",
                "",
                "&7Mint cash, Forge keys, Vote keys",
                "&7while you hold sites.",
                "&7No damage, armour, or potion power.",
                "",
                "&eBuy top → bottom &7(each unlocks the next)."));

        inv.setItem(BRANCH_TEAM_SLOT, labelItem(Material.BOOK, "&b&lTeam Branch",
                "&8Quality-of-life path",
                "",
                "&7Roster, vault pages, bank capacity.",
                "&7Bank access + Vault page 1 stay &afree&7.",
                "&7Free bank cap is limited — upgrade storage.",
                "",
                "&eEach column unlocks separately."));

        inv.setItem(TOKEN_INFO_SLOT, tokenInfoItem(clan));

        ClanManager cm = plugin.getClanManager();
        for (Map.Entry<Integer, TeamUpgrade> entry : SLOT_TO_UPGRADE.entrySet()) {
            inv.setItem(entry.getKey(), buildNodeItem(clan, cm, entry.getValue()));
        }

        inv.setItem(NAMETAG_SLOT, nametagItem(clan));
        inv.setItem(HELP_SLOT, helpItem());
        inv.setItem(PROGRESS_SLOT, progressItem(clan, cm));

        player.openInventory(inv);
    }

    public static TeamUpgrade upgradeAtSlot(int slot) {
        return SLOT_TO_UPGRADE.get(slot);
    }

    public static boolean isNametagSlot(int slot) {
        return slot == NAMETAG_SLOT;
    }

    private ItemStack buildNodeItem(Clan clan, ClanManager cm, TeamUpgrade upgrade) {
        boolean owned = clan.hasUpgrade(upgrade);
        TeamUpgrade prereq = upgrade.getPrerequisite();
        boolean locked = prereq != null && !clan.hasUpgrade(prereq);
        int cost = cm != null ? cm.getUpgradeCost(upgrade) : 0;
        boolean canAfford = clan.getTeamTokens() >= cost;

        Material mat;
        short data;
        if (locked) {
            mat = Material.STAINED_GLASS;
            data = 14; // red
        } else if (owned) {
            mat = upgrade.getIcon();
            data = upgrade.getIcon() == Material.SKULL_ITEM ? (short) 3 : 0;
        } else if (!canAfford) {
            mat = Material.INK_SACK;
            data = 8; // gray dye — can't afford yet
        } else {
            mat = upgrade.getIcon() == Material.SKULL_ITEM ? Material.SKULL_ITEM : upgrade.getIcon();
            data = upgrade.getIcon() == Material.SKULL_ITEM ? (short) 3 : 0;
        }

        ItemStack item = new ItemStack(mat, 1, data);
        ItemMeta meta = item.getItemMeta();

        String titlePrefix;
        if (owned) titlePrefix = "&a&l✔ ";
        else if (locked) titlePrefix = "&c&l✘ ";
        else if (canAfford) titlePrefix = "&e&l✦ ";
        else titlePrefix = "&7&l✦ ";
        meta.setDisplayName(color(titlePrefix + upgrade.getDisplayName()));

        List<String> lore = new ArrayList<String>();
        lore.add(color(branchTag(upgrade)));
        lore.add(color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(color(""));
        lore.add(color("&f&lWhat it does"));
        for (String line : effectLines(upgrade, cm)) {
            lore.add(color(" &8» &7" + line));
        }
        lore.add(color(""));

        if (prereq != null) {
            if (clan.hasUpgrade(prereq)) {
                lore.add(color("&a✔ Prerequisite: &f" + prereq.getDisplayName()));
            } else {
                lore.add(color("&c✘ Requires: &f" + prereq.getDisplayName()));
                lore.add(color("  &8Buy that node first."));
            }
            lore.add(color(""));
        }

        if (owned) {
            lore.add(color("&a&lOWNED"));
            lore.add(color("&7This upgrade is active for your team."));
        } else if (locked) {
            lore.add(color("&c&lLOCKED"));
            lore.add(color("&7Unlock the previous node to reveal this."));
        } else {
            lore.add(color("&f&lCost"));
            lore.add(color(" &8» &b" + cost + " Team Tokens"));
            lore.add(color(" &8» &7Balance: &b" + clan.getTeamTokens()));
            lore.add(color(""));
            if (canAfford) {
                lore.add(color("&e&lClick to purchase!"));
            } else {
                int need = Math.max(0, cost - clan.getTeamTokens());
                lore.add(color("&cNeed &b" + need + " &cmore Team Tokens."));
                lore.add(color("&8Earn via KoTH, Hardpoint, votes, streaks…"));
            }
        }

        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private String[] effectLines(TeamUpgrade upgrade, ClanManager cm) {
        switch (upgrade) {
            case OUTPOST_ALARM:
                return new String[]{
                        "Alerts your team when enemies",
                        "start pushing your outpost bar.",
                        "Per-site cooldown stops spam."
                };
            case GARRISON:
                return new String[]{
                        "Idle-neutralize window on your",
                        "outposts: &f2 hours → 3 hours&7.",
                        "Hold sites longer when offline."
                };
            case ENTRENCHMENT:
                return new String[]{
                        "Enemies drain your control bar at",
                        "&fhalf speed&7 while you own the site.",
                        "Solo can still peel — takes longer."
                };
            case OUTPOST_RECOVERY:
                return new String[]{
                        "Neutral sites you last held",
                        "recover toward &f50%&7 while empty,",
                        "then stop. Can't self-recapture."
                };
            case EXPANDED_ROSTER_I:
                return new String[]{
                        "Raise roster cap &f8 → 12&7 members.",
                        "Invite more teammates this map."
                };
            case EXPANDED_ROSTER_II:
                return new String[]{
                        "Raise roster cap &f12 → 16&7 members.",
                        "Map ceiling — full war roster."
                };
            case VAULT_EXPANSION_I:
                return new String[]{
                        "Team Vault grows &f9 → 18&7 slots.",
                        "Page 1 was always free."
                };
            case VAULT_EXPANSION_II:
                return new String[]{
                        "Team Vault grows &f18 → 27&7 slots.",
                        "More shared storage for loot."
                };
            case VAULT_EXPANSION_III:
                return new String[]{
                        "Team Vault grows &f27 → 36&7 slots.",
                        "Full 4-page vault."
                };
            case BANK_STORAGE_I:
                return new String[]{
                        "Raise bank capacity",
                        "&f$" + fmtCap(cm, null) + " → $" + fmtCap(cm, TeamUpgrade.BANK_STORAGE_I) + "&7.",
                        "Free tier is not infinite."
                };
            case BANK_STORAGE_II:
                return new String[]{
                        "Raise bank capacity",
                        "&f$" + fmtCap(cm, TeamUpgrade.BANK_STORAGE_I)
                                + " → $" + fmtCap(cm, TeamUpgrade.BANK_STORAGE_II) + "&7."
                };
            case BANK_STORAGE_III:
                return new String[]{
                        "Raise bank capacity",
                        "&f$" + fmtCap(cm, TeamUpgrade.BANK_STORAGE_II)
                                + " → $" + fmtCap(cm, TeamUpgrade.BANK_STORAGE_III) + "&7.",
                        "Map max bank storage."
                };
            case MINT_PRESS: {
                int amt = plugin.getConfig().getInt("team-upgrades.mint-press.amount", 250);
                int every = Math.max(1, plugin.getConfig().getInt("team-upgrades.mint-press.interval-seconds", 300) / 60);
                int first = Math.max(1, plugin.getConfig().getInt("team-upgrades.mint-press.first-interval-seconds", 240) / 60);
                return new String[]{
                        "While you hold &fThe Mint&7,",
                        "&a$" + String.format("%,d", amt) + " &7drops to the team bank",
                        "every &f" + every + " minutes &7(first drop &f" + first + "m&7).",
                        "Skipped if the bank is full."
                };
            }
            case FORGE_SURPLUS: {
                int extra = Math.max(1, plugin.getConfig().getInt("team-upgrades.forge-surplus.extra-keys", 1));
                return new String[]{
                        "While you hold &fThe Forge&7,",
                        "each key tick grants &f+" + extra + " extra",
                        "&7crate key" + (extra == 1 ? "" : "s") + " from the same pool."
                };
            }
            case OUTPOST_KEYS: {
                int first = Math.max(1, plugin.getConfig().getInt("team-upgrades.outpost-keys.first-interval-seconds", 1800) / 60);
                int every = Math.max(1, plugin.getConfig().getInt("team-upgrades.outpost-keys.interval-seconds", 3600) / 60);
                return new String[]{
                        "Hold &fany site&7: a &eVote key",
                        "&7goes to the team leader.",
                        "First drop after &f" + first + "m&7, then",
                        "every &f" + every + "m &7while you keep it."
                };
            }
            default:
                return new String[]{upgrade.getDescription()};
        }
    }

    private String fmtCap(ClanManager cm, TeamUpgrade tier) {
        int value = cm != null ? cm.getConfiguredBankCapacity(tier) : 15000;
        return String.format("%,d", value);
    }

    private String branchTag(TeamUpgrade upgrade) {
        if (upgrade.getBranch() == TeamUpgrade.Branch.OUTPOST) {
            return "&6Outpost Branch &8· &7zone control";
        }
        if (upgrade.getBranch() == TeamUpgrade.Branch.YIELD) {
            return "&eYield Branch &8· &7hold payouts";
        }
        return "&bTeam Branch &8· &7roster & vault";
    }

    private ItemStack tokenInfoItem(Clan clan) {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color("&b&lTeam Tokens"));
        List<String> lore = new ArrayList<String>();
        lore.add(color("&8Spendable upgrade currency"));
        lore.add(color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        lore.add(color(""));
        lore.add(color("&fBalance: &b&l" + clan.getTeamTokens()));
        lore.add(color(""));
        lore.add(color("&f&lHow to earn"));
        lore.add(color(" &8» &7KoTH / Hardpoint / DTC / The Well"));
        lore.add(color(" &8» &7Official event wins"));
        lore.add(color(" &8» &7Weekly Team Challenges"));
        lore.add(color(" &8» &7Voting (&b+3&7)"));
        lore.add(color(" &8» &7Killstreaks 100–1000"));
        lore.add(color(" &8» &7Voting (&b+3&7)"));
        lore.add(color(" &8» &7Killstreaks 100–1000"));
        lore.add(color(""));
        lore.add(color("&7Tokens buy upgrades &8— &7points do not."));
        lore.add(color("&7Points = Top Team score."));
        lore.add(color(""));
        lore.add(color("&e/team tokens &7— full audit trail"));
        lore.add(color("&e/team challenges &7— weekly goals"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack helpItem() {
        ItemStack item = new ItemStack(Material.EMPTY_MAP);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color("&e&lUpgrades"));
        List<String> lore = new ArrayList<String>();
        lore.add(color("&8How it works"));
        lore.add(color("&8--------------------"));
        lore.add(color(""));
        lore.add(color("&61. &7Outpost path is &elinear&7 —"));
        lore.add(color("   &7each node unlocks the next."));
        lore.add(color(""));
        lore.add(color("&e2. &7Yield path is &elinear&7 —"));
        lore.add(color("   &7Mint Press → Forge Surplus → Outpost Keys."));
        lore.add(color(""));
        lore.add(color("&b3. &7Team path has &ecolumns&7 —"));
        lore.add(color("   &7Roster, Vault, and Bank unlock apart."));
        lore.add(color(""));
        lore.add(color("&e4. &7Upgrades wipe with the &fmap&7."));
        lore.add(color(""));
        lore.add(color("&a+ &7Nothing here buffs PvP damage."));
        lore.add(color("&a+ &7Bank access + first vault page stay free."));
        lore.add(color("&e! &7Bank &fbalance cap&7 starts limited."));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack progressItem(Clan clan, ClanManager cm) {
        int owned = 0;
        int remainingCost = 0;
        for (TeamUpgrade u : TeamUpgrade.values()) {
            if (clan.hasUpgrade(u)) {
                owned++;
            } else if (cm != null) {
                remainingCost += cm.getUpgradeCost(u);
            }
        }
        int total = TeamUpgrade.values().length;

        ItemStack item = new ItemStack(Material.EXP_BOTTLE);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color("&a&lUpgrade Progress"));
        List<String> lore = new ArrayList<String>();
        lore.add(color("&8This map"));
        lore.add(color("&8--------------------"));
        lore.add(color(""));
        lore.add(color("&fUnlocked: &a" + owned + "&7/&f" + total));
        lore.add(color("&fTokens on hand: &b" + clan.getTeamTokens()));
        if (owned >= total) {
            lore.add(color(""));
            lore.add(color("&a&lTree complete!"));
        } else {
            lore.add(color("&fTo finish remaining: &b~" + remainingCost));
            lore.add(color("  &8(if buying every locked node)"));
        }
        lore.add(color(""));
        int bankCap = cm != null ? cm.getBankCapacity(clan) : 15000;
        lore.add(color("&7Roster: &f" + clan.getMaxMembers()
                + " &8· &7Vault: &f" + (clan.getVaultLevel() * 9) + " slots"));
        lore.add(color("&7Bank: &a$" + String.format("%,.0f", clan.getBalance())
                + "&7/&f$" + String.format("%,d", bankCap)));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack nametagItem(Clan clan) {
        boolean hasNametagColor = clan.getNametagColorCode() != null;
        ItemStack nametagItem = new ItemStack(Material.INK_SACK, 1, (short) (hasNametagColor ? 10 : 8));
        ItemMeta nametagMeta = nametagItem.getItemMeta();
        nametagMeta.setDisplayName(color("&d&lNametag Colour"));
        List<String> nametagLore = new ArrayList<String>();
        nametagLore.add(color("&8Team Bank purchase &7(not tokens)"));
        nametagLore.add(color("&8▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"));
        nametagLore.add(color(""));
        nametagLore.add(color("&7Custom colour for member names"));
        nametagLore.add(color("&7in tab + above-head nametag."));
        nametagLore.add(color(""));
        if (hasNametagColor) {
            nametagLore.add(color("&a✔ Unlocked"));
            nametagLore.add(color("&7Current: &r§" + clan.getNametagColorCode()
                    + "■ §" + clan.getNametagColorCode() + "this colour"));
            nametagLore.add(color(""));
            nametagLore.add(color("&eClick to cycle colours."));
        } else {
            nametagLore.add(color("&f&lCost"));
            nametagLore.add(color(" &8» &a$5,000 &7from team bank"));
            nametagLore.add(color(""));
            nametagLore.add(color("&eClick to unlock!"));
        }
        nametagMeta.setLore(nametagLore);
        nametagItem.setItemMeta(nametagMeta);
        return nametagItem;
    }

    private ItemStack labelItem(Material mat, String title, String... lines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(title));
        List<String> lore = new ArrayList<String>();
        for (String line : lines) lore.add(color(line));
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

    private ItemStack makeNamedGlass(short data, String name) {
        ItemStack g = new ItemStack(Material.STAINED_GLASS_PANE, 1, data);
        ItemMeta m = g.getItemMeta();
        m.setDisplayName(color(name));
        g.setItemMeta(m);
        return g;
    }

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
