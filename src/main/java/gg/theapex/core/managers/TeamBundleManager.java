package gg.theapex.core.managers;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.clans.TeamPermission;
import gg.theapex.core.data.Clan;
import gg.theapex.core.utils.ApexTheme;
import gg.theapex.core.utils.ChatUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Config-driven Team Bundle enderchest items. Admin-given into the team vault;
 * claimed once when enough of the roster is online.
 */
public class TeamBundleManager {

    public static final String NBT_TYPE = "team_bundle";
    public static final String NBT_BUNDLE_ID = "apex_team_bundle_id";
    private static final Material BUNDLE_MATERIAL = Material.ENDER_CHEST;

    private final ApexCore plugin;
    private final Map<String, BundleDefinition> bundles = new LinkedHashMap<String, BundleDefinition>();
    private final ConcurrentHashMap<String, Object> claimLocks = new ConcurrentHashMap<String, Object>();

    public TeamBundleManager(ApexCore plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        bundles.clear();
        FileConfiguration config = plugin.getConfig();
        ConfigurationSection root = config.getConfigurationSection("team-bundles.bundles");
        if (root != null) {
            for (String id : root.getKeys(false)) {
                BundleDefinition def = loadDefinition(id, root.getConfigurationSection(id));
                if (def != null) {
                    bundles.put(def.getId(), def);
                }
            }
        }
        if (bundles.isEmpty()) {
            loadDefaultBundles();
        }
    }

    private void loadDefaultBundles() {
        bundles.put("small", new BundleDefinition(
                "small",
                "&a&lTEAM BUNDLE &8» &aSMALL",
                defaultLore("&7Scout pack &8· &fVanguard 30d &8· &fkeys &8· &fSmall Pouch"),
                defaultRewards(
                        "money_pouch small 1",
                        "key vote 4",
                        "key spring 1",
                        "command lp user %leader% parent addtemp vanguard 30d",
                        "message &aSMALL &7claimed &8» &7check the vault."
                )
        ));
        bundles.put("medium", new BundleDefinition(
                "medium",
                "&e&lTEAM BUNDLE &8» &eMEDIUM",
                defaultLore("&7Vanguard pack &8· &fAPEX 30d &8· &fVanguard tag &8· &fMedium Pouch"),
                defaultRewards(
                        "money_pouch medium 1",
                        "item redeemvanguard 1",
                        "key apex 1",
                        "key spring 2",
                        "key vote 4",
                        "command lp user %leader% parent addtemp apex 30d",
                        "message &eMEDIUM &7claimed &8» &7check the vault."
                )
        ));
        bundles.put("large", new BundleDefinition(
                "large",
                "&6&lTEAM BUNDLE &8» &6LARGE",
                defaultLore("&7Warlord pack &8· &fAPEX 30d &8· &f2 Vanguard tags &8· &fLarge Pouch"),
                defaultRewards(
                        "money_pouch large 1",
                        "item redeemvanguard 2",
                        "item team_token_booster 1",
                        "key apex 2",
                        "key spring 4",
                        "key vote 8",
                        "command lp user %leader% parent addtemp apex 30d",
                        "message &6LARGE &7claimed &8» &7check the vault."
                )
        ));
        bundles.put("tailored", new BundleDefinition(
                "tailored",
                "&d&lTEAM BUNDLE &8» &dTAILORED",
                defaultLore("&7Staff-built for this roster."),
                defaultRewards(
                        "message &dTAILORED &7claimed &8» &7check the vault."
                )
        ));
    }

    private static List<String> defaultLore(String summaryLine) {
        List<String> lore = new ArrayList<String>();
        lore.add("&7Click in the &fteam vault &7to claim.");
        lore.add("&7Requires &e75%&7 of roster online.");
        lore.add("&7One claim per team.");
        lore.add("");
        lore.add(summaryLine);
        return lore;
    }

    private static List<String> defaultRewards(String... lines) {
        List<String> rewards = new ArrayList<String>();
        Collections.addAll(rewards, lines);
        return rewards;
    }

    private BundleDefinition loadDefinition(String id, ConfigurationSection section) {
        if (section == null || id == null || id.isEmpty()) {
            return null;
        }
        String display = section.getString("display-name", "&d&lTeam Bundle");
        List<String> lore = section.getStringList("lore");
        if (lore == null) {
            lore = new ArrayList<String>();
        }
        List<String> rewards = section.getStringList("rewards");
        if (rewards == null) {
            rewards = new ArrayList<String>();
        }
        return new BundleDefinition(id.toLowerCase(Locale.ROOT), display, lore, rewards);
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("team-bundles.enabled", true);
    }

    public double getMinOnlinePercent() {
        return plugin.getConfig().getDouble("team-bundles.min-online-percent", 75.0);
    }

    public boolean requiresWithdrawPermission() {
        return plugin.getConfig().getBoolean("team-bundles.claim-requires-withdraw-perm", true);
    }

    public Map<String, BundleDefinition> getBundles() {
        return Collections.unmodifiableMap(bundles);
    }

    public BundleDefinition getBundle(String id) {
        if (id == null) {
            return null;
        }
        return bundles.get(id.toLowerCase(Locale.ROOT));
    }

    public boolean isTeamBundle(ItemStack item) {
        if (item == null || item.getType() != BUNDLE_MATERIAL) {
            return false;
        }
        try {
            NBTItem nbt = new NBTItem(item);
            return NBT_TYPE.equals(nbt.getString("apex_item_type"))
                    && nbt.hasKey(NBT_BUNDLE_ID);
        } catch (Exception e) {
            return false;
        }
    }

    public String getBundleId(ItemStack item) {
        if (!isTeamBundle(item)) {
            return null;
        }
        try {
            NBTItem nbt = new NBTItem(item);
            String id = nbt.getString(NBT_BUNDLE_ID);
            return id == null || id.isEmpty() ? null : id.toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return null;
        }
    }

    public ItemStack createBundleItem(String bundleId) {
        BundleDefinition def = getBundle(bundleId);
        if (def == null) {
            return null;
        }
        return buildItem(def);
    }

    private ItemStack buildItem(BundleDefinition def) {
        ItemStack item = new ItemStack(BUNDLE_MATERIAL, 1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(def.getDisplayName()));
        List<String> lore = new ArrayList<String>();
        for (String line : def.getLore()) {
            lore.add(ChatUtil.color(line));
        }
        lore.add("");
        lore.add(ChatUtil.color("&7Rewards"));
        for (String reward : def.getRewards()) {
            if (isHiddenReward(reward)) {
                continue;
            }
            lore.add(ChatUtil.color("&8» &f" + summarizeReward(reward)));
        }
        lore.add("");
        lore.add(ChatUtil.color("&eClick in team vault &7to claim"));
        meta.setLore(lore);
        meta.addEnchant(org.bukkit.enchantments.Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);

        NBTItem nbt = new NBTItem(item);
        nbt.setString("apex_item_type", NBT_TYPE);
        nbt.setString(NBT_BUNDLE_ID, def.getId());
        return nbt.getItem();
    }

    private static boolean isHiddenReward(String raw) {
        if (raw == null) {
            return true;
        }
        String type = raw.trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
        return type.equals("message") || type.equals("broadcast");
    }

    public String summarizeReward(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "(empty)";
        }
        String[] parts = raw.trim().split("\\s+");
        String type = parts[0].toLowerCase(Locale.ROOT);
        if (type.equals("money_pouch") && parts.length >= 2) {
            int amount = parts.length >= 3 ? parseInt(parts[2], 1) : 1;
            return amount + "x " + capitalize(parts[1]) + " Money Pouch";
        }
        if ((type.equals("key") || type.equals("keys")) && parts.length >= 2) {
            int amount = parts.length >= 3 ? parseInt(parts[2], 1) : 1;
            return amount + "x " + parts[1].toUpperCase(Locale.ROOT) + " Key";
        }
        if (type.equals("item") && parts.length >= 2) {
            int amount = parts.length >= 3 ? parseInt(parts[2], 1) : 1;
            String label = summarizeItemId(parts[1]);
            return amount + "x " + label;
        }
        if (type.equals("command") && parts.length >= 2) {
            return "Command: " + joinFrom(parts, 1);
        }
        if (type.equals("broadcast") && parts.length >= 2) {
            return "Broadcast";
        }
        if (type.equals("message") && parts.length >= 2) {
            return "Team message";
        }
        return raw;
    }

    /**
     * Deposits a fresh bundle item into the team's vault (pending if full).
     */
    public boolean giveToTeam(Clan clan, String bundleId, Player admin) {
        if (clan == null) {
            return false;
        }
        BundleDefinition def = getBundle(bundleId);
        if (def == null) {
            return false;
        }
        ItemStack item = createBundleItem(def.getId());
        if (item == null) {
            return false;
        }
        List<ItemStack> give = new ArrayList<ItemStack>();
        give.add(item);
        List<ItemStack> leftovers = clan.depositItems(give);
        for (ItemStack left : leftovers) {
            clan.addPendingReward(left);
        }
        plugin.getClanManager().saveClan(clan);

        String where = leftovers.isEmpty()
                ? "team vault"
                : "pending rewards (vault full)";
        clan.broadcast(ApexTheme.prefix("&dBundle in the &f" + where + "&7."));
        if (admin != null) {
            admin.sendMessage(ApexTheme.prefix("&aGave &f" + def.getId()
                    + " &ato &f" + clan.getName() + " &7(" + where + ")."));
        }
        return true;
    }

    /**
     * Attempts to claim a bundle clicked in the team vault.
     * @return true if the click should be cancelled (always for recognized bundles)
     */
    public boolean tryClaimFromVault(Player player, Clan clan, Inventory vault, int slot, ItemStack clicked) {
        if (!isEnabled() || player == null || clan == null || vault == null || clicked == null) {
            return false;
        }
        String bundleId = getBundleId(clicked);
        if (bundleId == null) {
            return false;
        }

        BundleDefinition def = getBundle(bundleId);
        if (def == null) {
            player.sendMessage(ChatColor.RED + "This team bundle is no longer configured.");
            return true;
        }

        if (!clan.getMembers().containsKey(player.getUniqueId())) {
            player.sendMessage(ChatColor.RED + "Only team members can claim this bundle.");
            return true;
        }

        if (requiresWithdrawPermission()
                && !clan.hasTeamPermission(player.getUniqueId(), TeamPermission.VAULT_WITHDRAW)) {
            player.sendMessage(ChatColor.RED + "You need vault withdraw permission to claim the team bundle.");
            return true;
        }

        Object lock = claimLocks.get(clan.getId());
        if (lock == null) {
            Object created = new Object();
            Object existing = claimLocks.putIfAbsent(clan.getId(), created);
            lock = existing != null ? existing : created;
        }

        synchronized (lock) {
            if (clan.hasClaimedTeamBundle(bundleId)) {
                player.sendMessage(ChatColor.RED + "Your team has already claimed this bundle.");
                return true;
            }

            ItemStack current = vault.getItem(slot);
            if (current == null || !bundleId.equals(getBundleId(current))) {
                player.sendMessage(ChatColor.RED + "That bundle is no longer in the vault.");
                return true;
            }

            int roster = clan.getMembers().size();
            int online = clan.getOnlineMembers().size();
            double required = getMinOnlinePercent();
            double pct = roster <= 0 ? 0.0 : (100.0 * online / roster);
            if (pct + 1e-9 < required) {
                player.sendMessage(ChatColor.RED + "Need at least " + formatPercent(required)
                        + "% of the roster online to claim ("
                        + online + "/" + roster + " online, "
                        + formatPercent(pct) + "%).");
                return true;
            }

            // Claim-flag first to block double-opens, then consume + pay out.
            if (!clan.markTeamBundleClaimed(bundleId)) {
                player.sendMessage(ChatColor.RED + "Your team has already claimed this bundle.");
                return true;
            }

            vault.setItem(slot, null);
            clan.saveVaultState();
            plugin.getClanManager().saveClan(clan);

            grantRewards(player, clan, def);

            clan.broadcast(ApexTheme.prefix("&d" + player.getName()
                    + " &7claimed the &f" + ChatColor.stripColor(ChatUtil.color(def.getDisplayName()))
                    + " &7(" + online + "/" + roster + " online)."));
            ApexTheme.broadcast("&d" + clan.getName() + " &7claimed their &f"
                    + ChatColor.stripColor(ChatUtil.color(def.getDisplayName())) + "&7!");
            return true;
        }
    }

    private void grantRewards(Player claimer, Clan clan, BundleDefinition def) {
        List<ItemStack> vaultItems = new ArrayList<ItemStack>();
        String leaderName = resolveLeaderName(clan);

        for (String raw : def.getRewards()) {
            if (raw == null || raw.trim().isEmpty()) {
                continue;
            }
            String[] parts = raw.trim().split("\\s+");
            String type = parts[0].toLowerCase(Locale.ROOT);

            if (type.equals("money_pouch") && parts.length >= 2) {
                String tier = parts[1].toLowerCase(Locale.ROOT);
                int amount = parts.length >= 3 ? Math.max(1, parseInt(parts[2], 1)) : 1;
                MoneyPouchManager pouches = plugin.getMoneyPouchManager();
                if (pouches != null) {
                    for (int i = 0; i < amount; i++) {
                        ItemStack pouch = pouches.createPouch(tier);
                        if (pouch != null) {
                            vaultItems.add(pouch);
                        }
                    }
                }
            } else if ((type.equals("key") || type.equals("keys")) && parts.length >= 2) {
                String crateId = parts[1].toLowerCase(Locale.ROOT);
                int amount = parts.length >= 3 ? Math.max(1, parseInt(parts[2], 1)) : 1;
                if (plugin.getCrateManager() != null && plugin.getCrateManager().getCrate(crateId) != null) {
                    ItemStack keyTemplate = plugin.getCrateManager().getCrate(crateId).getKeyItem();
                    if (keyTemplate != null) {
                        for (int i = 0; i < amount; i++) {
                            vaultItems.add(keyTemplate.clone());
                        }
                    }
                } else {
                    plugin.getLogger().warning("[TeamBundle] Unknown crate key: " + crateId);
                }
            } else if (type.equals("item") && parts.length >= 2) {
                String itemId = parts[1].toLowerCase(Locale.ROOT);
                int amount = parts.length >= 3 ? Math.max(1, parseInt(parts[2], 1)) : 1;
                gg.theapex.core.commands.GiveItemCommand give = plugin.getGiveItemCommand();
                if (give == null) {
                    plugin.getLogger().warning("[TeamBundle] GiveItem is not loaded for: " + itemId);
                } else {
                    for (int i = 0; i < amount; i++) {
                        ItemStack stack = give.createItem(itemId);
                        if (stack != null) {
                            vaultItems.add(stack);
                        } else {
                            plugin.getLogger().warning("[TeamBundle] Unknown item: " + itemId);
                            break;
                        }
                    }
                }
            } else if (type.equals("command") && parts.length >= 2) {
                String cmd = applyPlaceholders(joinFrom(parts, 1), claimer, clan, leaderName);
                if (cmd.startsWith("/")) {
                    cmd = cmd.substring(1);
                }
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            } else if (type.equals("broadcast") && parts.length >= 2) {
                String msg = applyPlaceholders(joinFrom(parts, 1), claimer, clan, leaderName);
                ApexTheme.broadcast(msg);
            } else if (type.equals("message") && parts.length >= 2) {
                String msg = applyPlaceholders(joinFrom(parts, 1), claimer, clan, leaderName);
                clan.broadcast(ApexTheme.prefix(msg));
            } else {
                plugin.getLogger().warning("[TeamBundle] Unknown reward line: " + raw);
            }
        }

        if (!vaultItems.isEmpty()) {
            List<ItemStack> leftovers = clan.depositItems(vaultItems);
            for (ItemStack left : leftovers) {
                clan.addPendingReward(left);
            }
            plugin.getClanManager().saveClan(clan);
            if (!leftovers.isEmpty()) {
                claimer.sendMessage(ChatColor.YELLOW + "Some rewards went to pending (vault full).");
            } else {
                claimer.sendMessage(ChatColor.GREEN + "Bundle rewards were deposited into the team vault.");
            }
        }
    }

    private String applyPlaceholders(String input, Player claimer, Clan clan, String leaderName) {
        if (input == null) {
            return "";
        }
        return input
                .replace("%player%", claimer.getName())
                .replace("%claimer%", claimer.getName())
                .replace("%leader%", leaderName)
                .replace("%team%", clan.getName())
                .replace("%clan%", clan.getName())
                .replace("%online%", String.valueOf(clan.getOnlineMembers().size()))
                .replace("%roster%", String.valueOf(clan.getMembers().size()));
    }

    private String resolveLeaderName(Clan clan) {
        UUID leader = clan.getLeader();
        if (leader == null) {
            return "Unknown";
        }
        Player online = Bukkit.getPlayer(leader);
        if (online != null) {
            return online.getName();
        }
        String cached = clan.getCachedMemberName(leader);
        if (cached != null && !cached.isEmpty()) {
            return cached;
        }
        OfflinePlayer off = Bukkit.getOfflinePlayer(leader);
        return off.getName() != null ? off.getName() : leader.toString();
    }

    public boolean resetClaim(Clan clan, String bundleId) {
        if (clan == null || bundleId == null) {
            return false;
        }
        boolean removed = clan.clearTeamBundleClaim(bundleId.toLowerCase(Locale.ROOT));
        if (removed) {
            plugin.getClanManager().saveClan(clan);
        }
        return removed;
    }

    public void saveBundleToConfig(BundleDefinition def) {
        if (def == null) {
            return;
        }
        String path = "team-bundles.bundles." + def.getId();
        plugin.getConfig().set(path + ".display-name", def.getDisplayName());
        plugin.getConfig().set(path + ".lore", def.getLore());
        plugin.getConfig().set(path + ".rewards", def.getRewards());
        plugin.saveConfig();
        bundles.put(def.getId(), def);
    }

    public boolean deleteBundle(String bundleId) {
        if (bundleId == null) {
            return false;
        }
        String id = bundleId.toLowerCase(Locale.ROOT);
        if (bundles.remove(id) == null && !plugin.getConfig().contains("team-bundles.bundles." + id)) {
            return false;
        }
        plugin.getConfig().set("team-bundles.bundles." + id, null);
        plugin.saveConfig();
        return true;
    }

    private static int parseInt(String raw, int fallback) {
        try {
            return Integer.parseInt(raw);
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String joinFrom(String[] parts, int start) {
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < parts.length; i++) {
            if (i > start) {
                sb.append(' ');
            }
            sb.append(parts[i]);
        }
        return sb.toString();
    }

    private String summarizeItemId(String itemId) {
        if (plugin.getGiveItemCommand() != null) {
            ItemStack preview = plugin.getGiveItemCommand().createItem(itemId);
            if (preview != null && preview.hasItemMeta() && preview.getItemMeta().hasDisplayName()) {
                String name = ChatColor.stripColor(preview.getItemMeta().getDisplayName());
                if (name != null && !name.isEmpty()) {
                    return name;
                }
            }
        }
        return itemId;
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
    }

    private static String formatPercent(double pct) {
        if (Math.abs(pct - Math.rint(pct)) < 1e-9) {
            return String.valueOf((int) Math.rint(pct));
        }
        return String.format(Locale.US, "%.1f", pct);
    }

    public static final class BundleDefinition {
        private final String id;
        private String displayName;
        private List<String> lore;
        private List<String> rewards;

        public BundleDefinition(String id, String displayName, List<String> lore, List<String> rewards) {
            this.id = id.toLowerCase(Locale.ROOT);
            this.displayName = displayName != null ? displayName : "&d&lTeam Bundle";
            this.lore = lore != null ? new ArrayList<String>(lore) : new ArrayList<String>();
            this.rewards = rewards != null ? new ArrayList<String>(rewards) : new ArrayList<String>();
        }

        public String getId() {
            return id;
        }

        public String getDisplayName() {
            return displayName;
        }

        public void setDisplayName(String displayName) {
            this.displayName = displayName;
        }

        public List<String> getLore() {
            return lore;
        }

        public void setLore(List<String> lore) {
            this.lore = lore != null ? new ArrayList<String>(lore) : new ArrayList<String>();
        }

        public List<String> getRewards() {
            return rewards;
        }

        public void setRewards(List<String> rewards) {
            this.rewards = rewards != null ? new ArrayList<String>(rewards) : new ArrayList<String>();
        }
    }
}
