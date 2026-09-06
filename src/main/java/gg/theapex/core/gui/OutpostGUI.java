package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.TeamUpgrade;
import gg.theapex.core.data.Clan;
import gg.theapex.core.data.Outpost;
import gg.theapex.core.data.Outpost.BuffConfig;
import gg.theapex.core.data.Outpost.OutpostBuffType;
import gg.theapex.core.data.Outpost.OutpostRewardType;
import gg.theapex.core.data.Outpost.RewardConfig;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.GuiTitles;
import gg.theapex.core.utils.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Player outpost overview. Title must stay in sync with {@link #TITLE}.
 */
public class OutpostGUI {

    public static final String TITLE = GuiTitles.action("OUTPOSTS");

    private static final String RULE = ChatUtil.color("&8&m--------------------");

    private final ApexCore plugin;

    public OutpostGUI(ApexCore plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        plugin.getOutpostManager().refreshRegionCoordinates();
        List<Outpost> visible = plugin.getOutpostManager().getMenuOutposts();

        Inventory inv = Bukkit.createInventory(null, 54, TITLE);
        fillFrame(inv);

        inv.setItem(4, buildHeaderItem());

        int[] slots = centeredSlots(visible.size());
        Clan playerClan = plugin.getClanManager() != null
                ? plugin.getClanManager().getClanByPlayer(p) : null;

        for (int i = 0; i < visible.size() && i < slots.length; i++) {
            inv.setItem(slots[i], buildOutpostItem(visible.get(i), playerClan));
        }

        inv.setItem(49, buildInfoItem());

        p.openInventory(inv);
    }

    /** Centers up to 7 items in the inner slots (19–25) of row 2. */
    private int[] centeredSlots(int count) {
        int[] inner = {19, 20, 21, 22, 23, 24, 25};
        int n = Math.min(count, inner.length);
        if (n == 0) return new int[0];
        int start = (inner.length - n) / 2;
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = inner[start + i];
        return out;
    }

    private ItemStack buildOutpostItem(Outpost op, Clan viewerClan) {
        Clan owner = plugin.getOutpostManager().getOutpostOwner(op.getId());
        int pct = op.getPercentage();
        boolean contested = pct > 0 && pct < 100;
        boolean secured = owner != null && !contested;
        boolean isYours = secured && viewerClan != null && owner.getId().equals(viewerClan.getId());

        List<String> lore = new ArrayList<String>();
        String role = roleTagline(op.getId());
        if (role != null) {
            lore.add(role);
        }
        lore.add(formatCoordinatesLine(op));
        lore.add("");

        Map<OutpostBuffType, BuffConfig> buffs = op.getBuffs();
        if (!buffs.isEmpty()) {
            lore.add(c("&fBuffs"));
            for (BuffConfig buff : buffs.values()) {
                lore.add(c(" &8» " + formatBuff(buff)));
            }
            lore.add("");
        }

        Map<OutpostRewardType, RewardConfig> rewards = op.getRewards();
        boolean mintNeedsSynthetic = "mint".equalsIgnoreCase(op.getId())
                && !rewards.containsKey(OutpostRewardType.MONEY_PERIODIC);
        boolean showOutpostKeys = isYours && viewerClan.hasUpgrade(TeamUpgrade.OUTPOST_KEYS);
        if (!rewards.isEmpty() || mintNeedsSynthetic || showOutpostKeys) {
            lore.add(c("&fRewards"));
            for (Map.Entry<OutpostRewardType, RewardConfig> e : rewards.entrySet()) {
                lore.add(c(" &8» " + formatReward(op, e.getValue(), viewerClan)));
                if (e.getKey() == OutpostRewardType.MONEY_PERIODIC
                        && "mint".equalsIgnoreCase(op.getId())
                        && (viewerClan == null || !viewerClan.hasUpgrade(TeamUpgrade.MINT_PRESS))) {
                    lore.add(c("    &7Requires &fMint Press"));
                }
                if (secured) {
                    String timer = plugin.getOutpostManager().getNextRewardTime(op.getId(), e.getKey());
                    if (timer != null && !timer.isEmpty() && !timer.equals("N/A")) {
                        lore.add(c("    &7Next &8» &e" + timer));
                    }
                }
            }
            if (mintNeedsSynthetic) {
                int amount = plugin.getConfig().getInt("team-upgrades.mint-press.amount", 250);
                int interval = plugin.getConfig().getInt("team-upgrades.mint-press.interval-seconds", 300);
                int mins = Math.max(1, interval / 60);
                lore.add(c(" &8» &a$" + String.format("%,d", amount) + " &7to team bank every &f" + mins + "m"));
                lore.add(c("    &7Requires &fMint Press"));
            }
            if (showOutpostKeys) {
                lore.add(c(" &8» &eVote key &7to leader while you hold"));
                String keyTimer = plugin.getOutpostManager().getNextOutpostKeyTime(op.getId());
                if (keyTimer != null && !keyTimer.isEmpty() && !keyTimer.equals("N/A")) {
                    lore.add(c("    &7Next &8» &e" + keyTimer));
                }
            }
            lore.add("");
        }

        lore.add(c("&fHold"));
        lore.add(c(" &8» " + lockSummary(op)));
        int holdCap = plugin.getOutpostManager().getMaxHoldMinutes(op);
        if (holdCap > 0) {
            lore.add(c(" &8» &f" + holdCap + "m &7max hold, then neutral"));
        }
        lore.add("");
        lore.add(RULE);

        if (plugin.getOutpostManager().isPopulationClosed(op)) {
            int min = plugin.getOutpostManager().getPopulationMinOnline(op);
            lore.add(c("&7Status &8» &c&lCLOSED"));
            lore.add(c("&7Need &f" + min + " &7online to capture"));
        } else if (contested && owner == null) {
            lore.add(c("&7Status &8» &e&lCAPTURING"));
            lore.add(c("&7Progress &8» " + progressBar(pct)));
        } else if (contested) {
            lore.add(c("&7Status &8» &c&lCONTESTED"));
            lore.add(c("&7Held by &8» &6" + owner.getName()));
            lore.add(c("&7Progress &8» " + progressBar(pct)));
            String holdLeft = plugin.getOutpostManager().getMaxHoldRemainingCompact(op.getId());
            if (holdLeft != null) {
                lore.add(c("&7Drops in &8» &e" + holdLeft));
            }
        } else if (secured) {
            String statusLabel = isYours ? "&a&lYOURS" : "&a&lSECURED";
            lore.add(c("&7Status &8» " + statusLabel));
            lore.add(c("&7Held by &8» &6" + owner.getName()));
            String holdLeft = plugin.getOutpostManager().getMaxHoldRemainingCompact(op.getId());
            if (holdLeft != null) {
                lore.add(c("&7Drops in &8» &e" + holdLeft));
            }
        } else {
            lore.add(c("&7Status &8» &7NEUTRAL"));
            lore.add(c("&7Held by &8» &7None"));
        }

        lore.add(RULE);
        lore.add(ChatColor.DARK_GRAY + op.getId());

        String prefix;
        if (plugin.getOutpostManager().isPopulationClosed(op)) prefix = "&c&l";
        else if (isYours) prefix = "&a&l";
        else if (secured) prefix = "&c&l";
        else if (contested) prefix = "&e&l";
        else prefix = "&7&l";

        ItemBuilder builder = new ItemBuilder(iconMaterial(op.getId()))
                .setName(prefix + op.getDisplayName())
                .setLore(lore)
                .addItemFlag(ItemFlag.HIDE_ATTRIBUTES);
        if (owner != null && !plugin.getOutpostManager().isPopulationClosed(op)) {
            builder.addGlow();
        }
        return builder.build();
    }

    private Material iconMaterial(String id) {
        switch (id.toLowerCase(Locale.ROOT)) {
            case "arsenal":
                return Material.IRON_SWORD;
            case "forge":
                return Material.ANVIL;
            case "shrine":
                return Material.ENCHANTMENT_TABLE;
            case "mint":
                return Material.EMERALD;
            case "well":
                return Material.WATER_BUCKET;
            default:
                return Material.BEACON;
        }
    }

    private String roleTagline(String id) {
        switch (id.toLowerCase(Locale.ROOT)) {
            case "arsenal":
                return c("&8Combat &8· &7harder on points");
            case "forge":
                return c("&8Team points &8· &7season ranking");
            case "shrine":
                return c("&8XP & defence &8· &7always open");
            case "mint":
                return c("&8Kill money &8· &7coin multiplier");
            case "well":
                return c("&8Team Points &8· &7every 10 minutes");
            default:
                return null;
        }
    }

    private String lockSummary(Outpost op) {
        switch (op.getPostCaptureLockMode()) {
            case NONE:
                return c("&aNone &8· &7contestable after capture");
            case REWARD_AWARE: {
                long skipMs = op.getLockSkipRewardWithinMs() >= 0L
                        ? op.getLockSkipRewardWithinMs()
                        : plugin.getConfig().getLong("outposts.reward-lock-skip-within-ms", 900000L);
                return c("&eSkipped &7if payout is within &f" + (skipMs / 60000L) + "m");
            }
            case NORMAL:
            default: {
                long globalLock = plugin.getConfig().getLong("outposts.lock-duration-ms", 900000L);
                long lockMs = op.resolvePostCaptureLockMs(globalLock);
                return c("&f" + (lockMs / 60000L) + "m &7post-capture, then open");
            }
        }
    }

    private String formatBuff(BuffConfig buff) {
        switch (buff.getType()) {
            case DAMAGE_BOOST:
                return c("&c+" + fmtPct(buff.getDouble("percent", 0)) + "% Damage on capture points");
            case DAMAGE_REDUCTION:
                return c("&b-" + fmtPct(buff.getDouble("percent", 0)) + "% Damage taken on capture points");
            case COIN_BOOST: {
                double pct = buff.getDouble("percent", 0);
                return c("&6" + String.format(Locale.US, "%.2fx", 1.0 + pct / 100.0) + " Kill Money");
            }
            case POINTS_BOOST:
                return c("&e+" + fmtPct(buff.getDouble("percent", 0)) + "% Team Points");
            case XP_BOOST: {
                double pct = buff.getDouble("percent", 0);
                return c("&b" + String.format(Locale.US, "%.1fx", 1.0 + pct / 100.0) + " Vanilla XP");
            }
            case NO_HUNGER:
                return c("&aNo Hunger Loss");
            case SPEED:
                return c("&aSpeed " + roman(buff.getInt("level", 1)));
            case REGENERATION:
                return c("&dRegeneration " + roman(buff.getInt("level", 1)));
            case FIRE_RESISTANCE:
                return c("&6Fire Resistance");
            case ABSORPTION:
                return c("&eAbsorption " + roman(buff.getInt("level", 1)));
            default:
                return c("&7" + buff.getType().name());
        }
    }

    private String fmtPct(double percent) {
        if (Math.abs(percent - Math.rint(percent)) < 0.001) {
            return String.valueOf((int) Math.rint(percent));
        }
        return String.format(Locale.US, "%.1f", percent);
    }

    private String formatReward(Outpost op, RewardConfig reward, Clan viewerClan) {
        String cadence = plugin.getOutpostManager().describeRewardCadence(reward);
        switch (reward.getType()) {
            case MONEY_PERIODIC:
                return c("&a$" + String.format("%,d", reward.getInt("amount", 1000))
                        + " &7to team bank " + cadence);
            case CRATE_KEYS:
                if (reward.getBoolean("use-weighted-keys", false)) {
                    int bk = reward.getInt("base-keys", 1);
                    if (viewerClan != null && viewerClan.hasUpgrade(TeamUpgrade.FORGE_SURPLUS)
                            && "forge".equalsIgnoreCase(op.getId())) {
                        bk += Math.max(0, plugin.getConfig().getInt("team-upgrades.forge-surplus.extra-keys", 1));
                    }
                    double ch = reward.getDouble("bonus-third-chance", 0.0) * 100.0;
                    return c("&e" + bk + " weighted key" + (bk != 1 ? "s" : "")
                            + " &8(+" + String.format("%.0f", ch) + "% bonus) &7to leader " + cadence);
                }
                return c("&e" + reward.getInt("amount", 1) + "x "
                        + reward.getString("crate", "vote").toUpperCase()
                        + " key &7to leader " + cadence);
            case LOOT_DROP:
                return c("&6Mix plate + util &7to vault " + cadence);
            case CLAN_POINTS_DRIP: {
                String next = plugin.getOutpostManager().getClanPointsDripNextAmountColored(op.getId());
                return c(next + " &7team pts " + cadence);
            }
            default:
                return c("&7" + reward.getType().name());
        }
    }

    private String progressBar(int percent) {
        int total = 10;
        int filled = (int) Math.round((percent / 100.0) * total);
        if (filled > total) filled = total;
        if (filled < 0) filled = 0;
        StringBuilder sb = new StringBuilder();
        sb.append(ChatColor.YELLOW);
        for (int i = 0; i < filled; i++) sb.append("|");
        sb.append(ChatColor.DARK_GRAY);
        for (int i = filled; i < total; i++) sb.append("|");
        sb.append(ChatColor.WHITE).append(" ").append(percent).append("%");
        return sb.toString();
    }

    private ItemStack buildHeaderItem() {
        List<String> lore = new ArrayList<String>();
        lore.add(c("&8Season 3 sites"));
        lore.add("");
        lore.add(c("&7Capture a site to grant your team"));
        lore.add(c("&7buffs while you hold it."));
        lore.add("");
        lore.add(c("&7Held sites drop after &f1 hour"));
        lore.add(c("&7The Well drops after &f30 minutes"));
        lore.add(c("&7Loot to vault. Keys to the team leader."));
        lore.add(RULE);

        return new ItemBuilder(Material.BEACON)
                .setName("&6&lOutposts")
                .setLore(lore)
                .addGlow()
                .addItemFlag(ItemFlag.HIDE_ATTRIBUTES)
                .build();
    }

    private ItemStack buildInfoItem() {
        List<String> lore = new ArrayList<String>();
        lore.add(c("&8How to take a site"));
        lore.add(RULE);
        lore.add("");
        lore.add(c("&61. &7Stand in the capture zone."));
        lore.add(c("&62. &7Bring teammates &8— &7solo cannot cap."));
        lore.add(c("&63. &7Reach &a100% &7to take control."));
        lore.add("");
        lore.add(c("&7Enemies in the zone contest the bar."));
        lore.add(c("&7Click a site to refresh this menu."));
        lore.add(RULE);

        return new ItemBuilder(Material.EMPTY_MAP)
                .setName("&e&lCapture")
                .setLore(lore)
                .build();
    }

    private void fillFrame(Inventory inv) {
        ItemStack inner = pane((short) 8);
        ItemStack edge = pane((short) 15);

        for (int i = 0; i < 54; i++) {
            inv.setItem(i, inner);
        }

        int[] edges = {
                0, 1, 2, 3, 5, 6, 7, 8,
                9, 17,
                18, 26,
                27, 35,
                36, 37, 38, 39, 40, 41, 42, 43, 44,
                45, 46, 47, 48, 50, 51, 52, 53
        };
        for (int s : edges) {
            inv.setItem(s, edge);
        }
    }

    private ItemStack pane(short data) {
        return new ItemBuilder(Material.STAINED_GLASS_PANE, 1, data).setName(" ").build();
    }

    private String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private String formatCoordinatesLine(Outpost outpost) {
        if (outpost != null && outpost.getCenterEffectLocation() != null) {
            org.bukkit.Location center = outpost.getCenterEffectLocation();
            return c("&7Coords &8» &f" + center.getBlockX() + ", "
                    + center.getBlockY() + ", " + center.getBlockZ());
        }

        String outpostId = outpost == null ? "" : outpost.getId();
        ConfigurationSection coords = plugin.getConfig()
                .getConfigurationSection("outposts." + outpostId + ".coords");
        if (coords == null) {
            return c("&7Coords &8» &cRegion not found");
        }

        String x = valueOrDefault(coords.get("x"), "SET_X");
        String y = valueOrDefault(coords.get("y"), "SET_Y");
        String z = valueOrDefault(coords.get("z"), "SET_Z");
        boolean hasPlaceholder = x.startsWith("SET_")
                || y.startsWith("SET_")
                || z.startsWith("SET_");

        return c("&7Coords &8» " + (hasPlaceholder ? "&c" : "&f") + x + ", " + y + ", " + z);
    }

    private String valueOrDefault(Object raw, String fallback) {
        if (raw == null) {
            return fallback;
        }
        String val = String.valueOf(raw).trim();
        return val.isEmpty() ? fallback : val;
    }

    private String roman(int n) {
        switch (n) {
            case 1:
                return "I";
            case 2:
                return "II";
            case 3:
                return "III";
            default:
                return String.valueOf(n);
        }
    }

    public static String getOutpostIdFromItem(ApexCore plugin, ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
        if (meta.hasLore()) {
            List<String> lore = meta.getLore();
            for (int i = lore.size() - 1; i >= 0; i--) {
                String stripped = ChatColor.stripColor(lore.get(i)).trim().toLowerCase(Locale.ROOT);
                if (stripped.isEmpty()) continue;
                if (plugin.getOutpostManager().getOutpost(stripped) != null) return stripped;
            }
        }
        if (meta.hasDisplayName()) {
            String disp = ChatColor.stripColor(meta.getDisplayName()).trim();
            for (Outpost op : plugin.getOutpostManager().getAllOutposts()) {
                if (op.getDisplayName().equalsIgnoreCase(disp)) return op.getId();
            }
        }
        return null;
    }
}
