package gg.theapex.core.managers;

import de.tr7zw.changeme.nbtapi.NBTItem;
import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.MoneyPouchRevealUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class MoneyPouchManager {

    public static final String NBT_TYPE = "money_pouch";
    public static final String NBT_TIER = "apex_money_pouch_tier";
    public static final String NBT_AMOUNT = "apex_money_pouch_amount";
    private static final Material POUCH_MATERIAL = Material.ENDER_CHEST;

    private final ApexCore plugin;
    private final Map<String, Tier> tiers = new LinkedHashMap<>();
    private final Map<UUID, PendingOpen> pendingOpens = new ConcurrentHashMap<>();

    public MoneyPouchManager(ApexCore plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        tiers.clear();
        if (plugin.getConfig().isConfigurationSection("money-pouches.tiers")) {
            for (String tierId : plugin.getConfig().getConfigurationSection("money-pouches.tiers").getKeys(false)) {
                String path = "money-pouches.tiers." + tierId + ".";
                String displayName = plugin.getConfig().getString(path + "display-name", "&a&lMoney Pouch");
                int min = plugin.getConfig().getInt(path + "min", 1);
                int max = plugin.getConfig().getInt(path + "max", min);
                boolean broadcast = plugin.getConfig().getBoolean(path + "broadcast", true);
                boolean broadcastFramed = plugin.getConfig().getBoolean(path + "broadcast-framed", false);
                String broadcastMessage = plugin.getConfig().getString(path + "broadcast-message", "");
                tiers.put(tierId.toLowerCase(Locale.ROOT), new Tier(
                        tierId.toLowerCase(Locale.ROOT),
                        displayName,
                        POUCH_MATERIAL,
                        min,
                        max,
                        broadcast,
                        broadcastFramed,
                        broadcastMessage
                ));
            }
        }
        if (tiers.isEmpty()) {
            loadDefaultTiers();
        }
    }

    private void loadDefaultTiers() {
        tiers.put("small", new Tier("small", "&a&lSmall Money Pouch", POUCH_MATERIAL,
                250, 1000, true, false,
                "&f%player% &7received &a$%amount% &7from a &aSmall Money Pouch&7!"));
        tiers.put("medium", new Tier("medium", "&e&lMedium Money Pouch", POUCH_MATERIAL,
                1000, 5000, true, false,
                "&f%player% &7received &a$%amount% &7from a &eMedium Money Pouch&7!"));
        tiers.put("large", new Tier("large", "&6&lLarge Money Pouch", POUCH_MATERIAL,
                5000, 50000, true, true,
                "&f%player% &7received &a&l$%amount% &7from a &6&lLarge Money Pouch&7!"));
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("money-pouches.enabled", true);
    }

    public boolean shouldStripFromDuels() {
        return plugin.getConfig().getBoolean("money-pouches.strip-from-duels", true);
    }

    public Map<String, Tier> getTiers() {
        return Collections.unmodifiableMap(tiers);
    }

    public Tier getTier(String tierId) {
        if (tierId == null) return null;
        return tiers.get(tierId.toLowerCase(Locale.ROOT));
    }

    public ItemStack createPouch(String tierId) {
        Tier tier = getTier(tierId);
        if (tier == null) return null;

        int rolled = rollAmount(tier);
        return buildPouchItem(tier, rolled, false);
    }

    /**
     * Display-only pouch for crate previews / GUIs — does not roll a live payout amount.
     * Amount NBT is 0 so a leaked preview stack cannot be opened for cash.
     */
    public ItemStack createPreviewPouch(String tierId) {
        Tier tier = getTier(tierId);
        if (tier == null) return null;
        return buildPouchItem(tier, 0, true);
    }

    private ItemStack buildPouchItem(Tier tier, int amount, boolean previewOnly) {
        ItemStack item = new ItemStack(POUCH_MATERIAL, 1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatUtil.color(tier.getDisplayName()));
        List<String> lore = new ArrayList<>(buildPouchLore(tier));
        if (previewOnly) {
            lore.add(ChatUtil.color("&8Crate preview — open a crate to earn a real pouch."));
        }
        meta.setLore(lore);
        meta.addEnchant(org.bukkit.enchantments.Enchantment.DURABILITY, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);

        NBTItem nbt = new NBTItem(item);
        nbt.setString("apex_item_type", NBT_TYPE);
        nbt.setString(NBT_TIER, tier.getId());
        nbt.setInteger(NBT_AMOUNT, Math.max(0, amount));
        return nbt.getItem();
    }

    private List<String> buildPouchLore(Tier tier) {
        String moneyColor;
        String tierLine;
        switch (tier.getId()) {
            case "medium":
                moneyColor = "&e";
                tierLine = "&e| &7Medium tier &8- &ebalanced payouts";
                break;
            case "large":
                moneyColor = "&6";
                tierLine = "&6| &7Large tier &8- &6high roller rewards";
                break;
            default:
                moneyColor = "&a";
                tierLine = "&a| &7Small tier &8- &aquick cash drops";
                break;
        }

        List<String> lore = new ArrayList<>();
        lore.add(ChatUtil.color("&8&m─────────────────"));
        lore.add(ChatUtil.color("  &7A sealed &5ender pouch &7holding"));
        lore.add(ChatUtil.color("  &7mystery currency. Open it to"));
        lore.add(ChatUtil.color("  &7reveal your balance reward."));
        lore.add(ChatUtil.color(tierLine));
        lore.add("");
        lore.add(ChatUtil.color("  &7Possible payout:"));
        lore.add(ChatUtil.color("  " + moneyColor + "&l$"
                + formatMoney(tier.getMin())
                + " &8» " + moneyColor + "&l$"
                + formatMoney(tier.getMax())));
        if (tier.isBroadcast()) {
            lore.add("");
            lore.add(ChatUtil.color("  &7Result &emay broadcast &7to chat."));
        }
        lore.add(ChatUtil.color("&8&m─────────────────"));
        lore.add(ChatUtil.color("  &eRight-click &7to open"));
        return lore;
    }

    private static String formatMoney(int amount) {
        return String.format(Locale.US, "%,d", amount);
    }

    public boolean isMoneyPouch(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) {
            return false;
        }
        try {
            NBTItem nbt = new NBTItem(item);
            return NBT_TYPE.equalsIgnoreCase(nbt.getString("apex_item_type"))
                    && nbt.hasKey(NBT_TIER)
                    && nbt.hasKey(NBT_AMOUNT);
        } catch (Exception ignored) {
            return false;
        }
    }

    public String getTierId(ItemStack item) {
        if (!isMoneyPouch(item)) return null;
        try {
            return new NBTItem(item).getString(NBT_TIER);
        } catch (Exception ignored) {
            return null;
        }
    }

    public int getAmount(ItemStack item) {
        if (!isMoneyPouch(item)) return 0;
        try {
            return Math.max(0, new NBTItem(item).getInteger(NBT_AMOUNT));
        } catch (Exception ignored) {
            return 0;
        }
    }

    public void openPouch(Player player, ItemStack hand) {
        if (player == null || !isMoneyPouch(hand)) return;

        UUID uuid = player.getUniqueId();
        String tierId = getTierId(hand);
        Tier tier = getTier(tierId);
        if (tier == null) {
            player.sendMessage(ChatColor.RED + "This money pouch is invalid.");
            return;
        }

        double amount = getAmount(hand);
        if (amount <= 0) {
            player.sendMessage(ChatColor.RED + "This money pouch is empty.");
            return;
        }

        // Reserve the pending slot BEFORE consuming the item so a second open
        // during reveal cannot burn pouch B or overwrite pouch A's payout.
        PendingOpen pending = new PendingOpen(tier, amount, player.getName());
        if (pendingOpens.putIfAbsent(uuid, pending) != null) {
            player.sendMessage(ChatColor.RED + "Wait for your current money pouch to finish opening!");
            return;
        }

        consumeOne(player, hand);
        MoneyPouchRevealUtil.play(plugin, player, amount, tier, () -> completeOpen(uuid));
    }

    private void completeOpen(UUID uuid) {
        PendingOpen pending = pendingOpens.remove(uuid);
        if (pending == null) return;

        Player player = Bukkit.getPlayer(uuid);
        if (player != null && player.isOnline()) {
            if (plugin.getEconomyManager() != null) {
                plugin.getEconomyManager().deposit(player, pending.amount);
            }
            MoneyPouchRevealUtil.sendOpenerMessage(plugin, player, pending.amount);
            if (pending.shouldBroadcast()) {
                MoneyPouchRevealUtil.broadcastOpen(plugin, pending.tier, player.getName(), pending.amount);
            }
            return;
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        if (plugin.getEconomyManager() != null) {
            plugin.getEconomyManager().deposit(offline, pending.amount);
        }
        if (pending.shouldBroadcast()) {
            MoneyPouchRevealUtil.broadcastOpen(plugin, pending.tier, pending.playerName, pending.amount);
        }
    }

    public void flushPending(UUID uuid) {
        PendingOpen pending = pendingOpens.remove(uuid);
        if (pending == null) return;

        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        if (plugin.getEconomyManager() != null) {
            plugin.getEconomyManager().deposit(offline, pending.amount);
        }
        if (pending.shouldBroadcast()) {
            MoneyPouchRevealUtil.broadcastOpen(plugin, pending.tier, pending.playerName, pending.amount);
        }
    }

    /** Forfeits a pending money-pouch reveal without paying out. Returns true if one was pending. */
    public boolean forfeitPending(UUID uuid) {
        if (uuid == null) return false;
        return pendingOpens.remove(uuid) != null;
    }

    public boolean hasPendingOpen(UUID uuid) {
        return uuid != null && pendingOpens.containsKey(uuid);
    }

    /** Forfeits all pending money-pouch reveals. Returns count removed. */
    public int clearAllPending() {
        int count = pendingOpens.size();
        pendingOpens.clear();
        return count;
    }

    public void stripFromInventory(Player player) {
        if (player == null || !shouldStripFromDuels()) return;
        ItemStack[] contents = player.getInventory().getContents();
        boolean changed = false;
        for (int i = 0; i < contents.length; i++) {
            if (contents[i] != null && isMoneyPouch(contents[i])) {
                contents[i] = null;
                changed = true;
            }
        }
        if (changed) {
            player.getInventory().setContents(contents);
            player.updateInventory();
        }
    }

    public ItemStack[] strip(ItemStack[] stacks) {
        if (stacks == null) return new ItemStack[0];
        ItemStack[] copy = new ItemStack[stacks.length];
        for (int i = 0; i < stacks.length; i++) {
            ItemStack slot = stacks[i];
            copy[i] = (slot != null && isMoneyPouch(slot)) ? null : (slot != null ? slot.clone() : null);
        }
        return copy;
    }

    private int rollAmount(Tier tier) {
        int min = Math.min(tier.getMin(), tier.getMax());
        int max = Math.max(tier.getMin(), tier.getMax());
        if (min == max) return min;
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }

    private void consumeOne(Player player, ItemStack item) {
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
            player.setItemInHand(item);
        } else {
            player.setItemInHand(new ItemStack(Material.AIR));
        }
        Bukkit.getScheduler().runTask(plugin, player::updateInventory);
    }

    private static final class PendingOpen {
        final Tier tier;
        final double amount;
        final String playerName;

        PendingOpen(Tier tier, double amount, String playerName) {
            this.tier = tier;
            this.amount = amount;
            this.playerName = playerName != null ? playerName : "Unknown";
        }

        boolean shouldBroadcast() {
            return tier.isBroadcast();
        }
    }

    public static final class Tier {
        private final String id;
        private final String displayName;
        private final Material material;
        private final int min;
        private final int max;
        private final boolean broadcast;
        private final boolean broadcastFramed;
        private final String broadcastMessage;

        public Tier(String id, String displayName, Material material, int min, int max,
                    boolean broadcast, boolean broadcastFramed, String broadcastMessage) {
            this.id = id;
            this.displayName = displayName;
            this.material = material;
            this.min = min;
            this.max = max;
            this.broadcast = broadcast;
            this.broadcastFramed = broadcastFramed;
            this.broadcastMessage = broadcastMessage;
        }

        public String getId() { return id; }
        public String getDisplayName() { return displayName; }
        public Material getMaterial() { return material; }
        public int getMin() { return min; }
        public int getMax() { return max; }
        public boolean isBroadcast() { return broadcast; }
        public boolean isBroadcastFramed() { return broadcastFramed; }
        public String getBroadcastMessage() { return broadcastMessage; }
    }
}
