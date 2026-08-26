package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.crates.Crate;
import gg.theapex.core.crates.CrateReward;
import gg.theapex.core.managers.CrateManager;
import gg.theapex.core.pets.PetManager;
import gg.theapex.core.pets.PetType;
import gg.theapex.core.sets.SetBonus;
import gg.theapex.core.utils.ItemHoverChatUtil;
import gg.theapex.core.utils.SkullTextureUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CratePreviewGUI {

    public static final String PREVIEW_TITLE_PREFIX = ChatColor.translateAlternateColorCodes('&', "&f&lPREVIEW &8» ");

    /** 1.8 inventory titles truncate around this many characters (approx). */
    private static final int MAX_TITLE_PLAIN_LENGTH = 28;
    private static final Pattern ECO_AMOUNT = Pattern.compile("(?:eco\\s+give\\s+\\S+|money\\s+give\\s+\\S+)\\s+([0-9]+(?:\\.[0-9]+)?)");

    /** Slots 0-44 for loot; bottom row 45-53 is nav. */
    private static final int[] REWARD_SLOTS = lootSlots(45);

    private static int[] lootSlots(int count) {
        int[] slots = new int[count];
        for (int i = 0; i < count; i++) {
            slots[i] = i;
        }
        return slots;
    }

    public static void open(Player p, Crate crate) {
        open(p, crate, 1);
    }

    public static void open(Player p, Crate crate, int page) {
        if (p == null || crate == null) return;

        List<CrateReward> rewards = crate.getRewards();
        int totalPages = Math.max(1, (int) Math.ceil(rewards.size() / (double) REWARD_SLOTS.length));
        if (page < 1) page = 1;
        if (page > totalPages) page = totalPages;

        String title = truncateTitle(PREVIEW_TITLE_PREFIX + crate.getDisplayName());
        int size = 54;
        PreviewHolder holder = new PreviewHolder(crate.getId(), page);
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.bind(inv);

        int start = (page - 1) * REWARD_SLOTS.length;
        int end = Math.min(start + REWARD_SLOTS.length, rewards.size());
        for (int i = start; i < end; i++) {
            inv.setItem(REWARD_SLOTS[i - start], createSmartRewardDisplay(rewards.get(i)));
        }

        if (totalPages > 1 && page > 1) {
            inv.setItem(48, simpleItem(Material.ARROW, "&e« Previous",
                    "&7Page &f" + (page - 1) + "&7/&f" + totalPages,
                    "&8Click to go back"));
        }
        inv.setItem(49, simpleItem(Material.NETHER_STAR, "&6&l" + stripToPlain(crate.getDisplayName()),
                "&8&m----------------------",
                "&7Rewards in this crate: &f" + rewards.size(),
                "&7Page: &f" + page + "&7/&f" + totalPages,
                "",
                "&7Left-click a crate to browse",
                "&7what you can roll — odds stay",
                "&7hidden for the thrill.",
                "&8&m----------------------"));
        if (totalPages > 1 && page < totalPages) {
            inv.setItem(50, simpleItem(Material.ARROW, "&eNext »",
                    "&7Page &f" + (page + 1) + "&7/&f" + totalPages,
                    "&8Click to continue"));
        }

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.CHEST_OPEN, 1f, 1f);
    }

    public static boolean handlePreviewClick(Player player, int slot, CrateManager crateManager) {
        if (player == null || crateManager == null || player.getOpenInventory() == null) return false;
        Inventory top = player.getOpenInventory().getTopInventory();
        if (!isPreviewInventory(top)) return false;
        PreviewHolder holder = (PreviewHolder) top.getHolder();
        Crate crate = crateManager.getCrate(holder.getCrateId());
        if (crate == null) return false;

        int totalPages = Math.max(1, (int) Math.ceil(crate.getRewards().size() / (double) REWARD_SLOTS.length));
        if (slot == 48 && holder.getPage() > 1) {
            open(player, crate, holder.getPage() - 1);
            return true;
        }
        if (slot == 50 && holder.getPage() < totalPages) {
            open(player, crate, holder.getPage() + 1);
            return true;
        }
        return false;
    }

    public static boolean isPreviewInventory(Inventory inventory) {
        return inventory != null && inventory.getHolder() instanceof PreviewHolder;
    }

    public static Crate getCrateFromPreview(Inventory inventory, java.util.Map<String, Crate> crates) {
        if (!(inventory.getHolder() instanceof PreviewHolder)) return null;
        return crates.get(((PreviewHolder) inventory.getHolder()).crateId);
    }

    public static ItemStack createSmartRewardDisplay(CrateReward reward) {
        return createSmartRewardDisplay(reward, 0);
    }

    public static ItemStack createSmartRewardDisplay(CrateReward reward, double ignoredTotalWeight) {
        if (reward == null) {
            return simpleItem(Material.BARRIER, "&c&lInvalid Reward");
        }

        boolean randomSetPiece = isRandomSetPieceReward(reward);
        SetBonus randomSet = randomSetPiece ? resolveRandomSetBonus(reward) : null;
        ItemStack item = resolveBaseDisplayItem(reward);
        // 1.8 setItemMeta drops baked skull GameProfiles — keep a copy to reapply.
        ItemStack skullProfileSource = item.getType() == Material.SKULL_ITEM ? item.clone() : null;

        if (reward.getDisplayMaterial() == Material.GOLDEN_APPLE
                && item.getType() == Material.GOLDEN_APPLE
                && item.getDurability() == 0
                && reward.getPreviewItem() == null) {
            // Only force god-apple data when YAML asked for GOLDEN_APPLE preview and we have no rich stack.
            String namePlain = ChatColor.stripColor(reward.getName() != null ? reward.getName() : "").toLowerCase(Locale.ROOT);
            if (namePlain.contains("god")) {
                item.setDurability((short) 1);
            }
        }

        if (!reward.getItems().isEmpty()) {
            applyItemStringEnchants(item, reward.getItems().get(0));
            applyItemStringAmount(item, reward.getItems().get(0), reward.getAmount());
        } else if (reward.getAmount() > 1 && item.getMaxStackSize() > 1) {
            item.setAmount(Math.min(item.getMaxStackSize(), reward.getAmount()));
        }

        List<String> enchantLines = isCosmeticGlow(item)
                ? new ArrayList<String>()
                : ItemHoverChatUtil.enchantLoreLines(item);
        // Rare glow hides NBT enchants and used to overwrite Unbreaking — skip it on real gear.
        if (reward.getChance() < 5.0 && enchantLines.isEmpty()) addGlow(item);

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        String displayName = buildDisplayName(reward, meta);
        // Random set grants a helm/chest/legs/boots — never label the preview as "Chestplate".
        if (randomSetPiece && randomSet != null) {
            displayName = color(randomSet.getPrimaryColor() + "&l" + randomSet.getShortName() + " Piece");
        } else if (isSeasonalSpecialPieceReward(reward) && reward.getName() != null) {
            displayName = reward.getName();
        }

        List<String> lore = new ArrayList<>();
        appendUniqueLore(lore, enchantLines);
        if (reward.getPreviewItem() != null && reward.getPreviewItem().hasItemMeta()) {
            appendItemLore(lore, reward.getPreviewItem().getItemMeta());
        } else if (!reward.getItems().isEmpty()) {
            CrateManager cm = ApexCore.getInstance().getCrateManager();
            ItemStack parsed = cm != null ? cm.parseItem(reward.getItems().get(0)) : null;
            if (parsed != null && parsed.hasItemMeta()) {
                appendItemLore(lore, parsed.getItemMeta());
            } else {
                appendItemLore(lore, meta);
            }
        } else {
            appendItemLore(lore, meta);
        }

        appendCommandLore(lore, reward);

        if (randomSetPiece && randomSet != null) {
            if (!lore.isEmpty()) lore.add("");
            lore.add(color("&6&lSET BONUS"));
            lore.add(color("&r") + randomSet.describeBonus());
            lore.add(color("&7Random armor piece included."));
        } else if (lore.isEmpty() && reward.getItems().isEmpty() && reward.getCommands().isEmpty()) {
            lore.add(color("&7A mystery reward is waiting inside."));
        }

        if (!lore.isEmpty() && !isBlankLoreTail(lore)) {
            lore.add("");
        }

        String rarity = rarityLabel(reward.getChance());
        String rarityColor = rarityColor(reward.getChance());
        lore.add(color("&8&m----------------------"));
        lore.add(color(rarityColor + "&l" + rarity + " REWARD"));
        if (reward.isBroadcast()) {
            lore.add(color("&e✦ &7Winning this may broadcast."));
        }
        lore.add(color("&7Open the crate to roll for it."));
        lore.add(color("&8&m----------------------"));

        meta.setDisplayName(displayName);
        meta.setLore(lore);
        try {
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (!enchantLines.isEmpty()) {
                // Lore already lists the enchants — hide vanilla duplicates.
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }
        } catch (Throwable ignored) {}
        if (skullProfileSource != null && meta instanceof SkullMeta
                && skullProfileSource.getItemMeta() instanceof SkullMeta) {
            SkullTextureUtil.copyProfile((SkullMeta) skullProfileSource.getItemMeta(), (SkullMeta) meta);
        }
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack resolveBaseDisplayItem(CrateReward reward) {
        // Prefer rich previews (giveitem / pet / set) over bare preview-material.
        if (reward.getPreviewItem() != null) {
            return reward.getPreviewItem().clone();
        }

        if (!reward.getItems().isEmpty()) {
            CrateManager crateManager = ApexCore.getInstance().getCrateManager();
            ItemStack parsed = crateManager != null ? crateManager.parseItem(reward.getItems().get(0)) : null;
            if (parsed != null && parsed.getType() != Material.BEDROCK) {
                return parsed.clone();
            }
            return parseConfigItemMaterial(reward.getItems().get(0));
        }

        if (!reward.getCommands().isEmpty()) {
            ItemStack fromCmd = generateCommandIcon(reward);
            if (fromCmd != null) return fromCmd;
        }

        if (reward.getDisplayMaterial() != null && reward.getDisplayMaterial() != Material.PAPER) {
            return new ItemStack(reward.getDisplayMaterial());
        }

        return new ItemStack(Material.BARRIER);
    }

    private static String buildDisplayName(CrateReward reward, ItemMeta existingMeta) {
        // Rich giveitem / pet / pouch / book stacks keep their authored names + colors.
        if (reward.getPreviewItem() != null && existingMeta != null && existingMeta.hasDisplayName()) {
            return existingMeta.getDisplayName();
        }

        String rewardName = reward.getName() != null ? reward.getName() : "Unknown Reward";
        String plainReward = ChatColor.stripColor(rewardName);
        boolean rewardHasColor = rewardName.indexOf(ChatColor.COLOR_CHAR) >= 0;

        if (rewardHasColor) {
            return rewardName;
        }

        return color(rarityColor(reward.getChance()) + "&l" + plainReward);
    }

    private static void appendUniqueLore(List<String> lore, List<String> lines) {
        if (lines == null) return;
        for (String line : lines) appendUniqueLoreLine(lore, line);
    }

    private static void appendItemLore(List<String> lore, ItemMeta meta) {
        if (meta == null || !meta.hasLore()) return;
        for (String line : meta.getLore()) {
            if (line == null) continue;
            String stripped = ChatColor.stripColor(line).toLowerCase(Locale.ROOT);
            if (stripped.contains("chance") || stripped.contains("weight")) continue;
            if (stripped.contains("crate preview")) continue;
            if (stripped.contains("left-click to receive")) continue;
            if (stripped.startsWith("id: ")) continue;
            if (stripped.contains("editor")) continue;
            if (stripped.contains("roll value")) continue;
            appendUniqueLoreLine(lore, line.startsWith(String.valueOf(ChatColor.COLOR_CHAR)) ? line : color("&r") + line);
        }
    }

    private static void appendUniqueLoreLine(List<String> lore, String line) {
        if (line == null) return;
        String stripped = ChatColor.stripColor(line);
        if (stripped == null) stripped = line;
        stripped = stripped.trim();
        if (stripped.isEmpty()) {
            lore.add(line);
            return;
        }
        for (String existing : lore) {
            String existingPlain = ChatColor.stripColor(existing);
            if (existingPlain != null && stripped.equalsIgnoreCase(existingPlain.trim())) return;
        }
        lore.add(line);
    }

    /** Dummy Unbreaking/Respiration used only to make keys and pouches sparkle. */
    private static boolean isCosmeticGlow(ItemStack item) {
        if (item == null) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        try {
            if (!meta.hasItemFlag(ItemFlag.HIDE_ENCHANTS)) return false;
        } catch (Throwable ignored) {
            return false;
        }
        Map<Enchantment, Integer> enchants = item.getEnchantments();
        if (enchants == null || enchants.size() != 1) return false;
        Integer dura = enchants.get(Enchantment.DURABILITY);
        if (dura != null && dura == 1) return true;
        Integer oxy = enchants.get(Enchantment.OXYGEN);
        return oxy != null && oxy == 1;
    }

    private static boolean isBlankLoreTail(List<String> lore) {
        if (lore.isEmpty()) return true;
        String last = ChatColor.stripColor(lore.get(lore.size() - 1));
        return last == null || last.trim().isEmpty();
    }

    private static void appendCommandLore(List<String> lore, CrateReward reward) {
        if (reward.getCommands() == null || reward.getCommands().isEmpty()) return;
        boolean addedHeader = false;
        for (String cmd : reward.getCommands()) {
            if (cmd == null) continue;
            String lower = cmd.toLowerCase(Locale.ROOT);
            Matcher eco = ECO_AMOUNT.matcher(lower);
            if (eco.find()) {
                if (!addedHeader && !lore.isEmpty()) lore.add("");
                addedHeader = true;
                lore.add(color("&a&lCASH REWARD"));
                lore.add(color("&7Grants &a$" + eco.group(1) + "&7 to your balance."));
                continue;
            }
            if (lower.contains("keyall") || lower.contains("crate key")) {
                ParsedKeyGrant key = parseCrateKeyCommand(cmd);
                if (!addedHeader && !lore.isEmpty()) lore.add("");
                addedHeader = true;
                lore.add(color("&b&lCRATE KEY"));
                if (key != null) {
                    String label = crateKeyLabel(key.crateId);
                    if (key.amount > 1) {
                        lore.add(color("&7Grants &f" + key.amount + "x " + label + "&7."));
                    } else {
                        lore.add(color("&7Grants a &f" + label + "&7."));
                    }
                } else {
                    lore.add(color("&7Grants a crate key."));
                }
                continue;
            }
            if (lower.contains("mobcoin")) {
                if (!addedHeader && !lore.isEmpty()) lore.add("");
                addedHeader = true;
                lore.add(color("&6&lMOBCOINS"));
                lore.add(color("&7Adds MobCoins to your balance."));
            }
        }
    }

    private static String rarityLabel(double chance) {
        if (chance < 1.0) return "LEGENDARY";
        if (chance < 5.0) return "RARE";
        if (chance < 15.0) return "UNCOMMON";
        return "COMMON";
    }

    private static String rarityColor(double chance) {
        if (chance < 1.0) return "&6";
        if (chance < 5.0) return "&b";
        if (chance < 15.0) return "&a";
        return "&7";
    }

    private static void applyItemStringAmount(ItemStack item, String itemStr, int fallbackAmount) {
        if (item == null || itemStr == null) return;
        int amount = fallbackAmount > 0 ? fallbackAmount : 1;
        String[] parts = itemStr.split(" ");
        if (parts.length >= 2) {
            try {
                amount = Integer.parseInt(parts[1]);
            } catch (NumberFormatException ignored) {}
        }
        if (amount < 1) amount = 1;
        item.setAmount(Math.min(item.getMaxStackSize(), amount));
    }

    private static void applyItemStringEnchants(ItemStack item, String itemStr) {
        if (item == null || itemStr == null) return;
        String[] parts = itemStr.split(" ");
        for (int i = 1; i < parts.length; i++) {
            String part = parts[i];
            if (!part.contains(":")) continue;
            try {
                String[] data = part.split(":");
                if (data[0].equalsIgnoreCase("name") || data[0].equalsIgnoreCase("color") || data[0].equalsIgnoreCase("lore")) continue;
                Enchantment enchant = getEnchantment(data[0]);
                if (enchant != null) item.addUnsafeEnchantment(enchant, Integer.parseInt(data[1]));
            } catch (Exception ignored) {}
        }
    }

    private static ItemStack parseConfigItemMaterial(String itemString) {
        try {
            String[] parts = itemString.split(" ");
            Material mat = Material.matchMaterial(parts[0].split(":")[0]);
            if (mat == null) return new ItemStack(Material.STONE);

            short data = 0;
            if (parts.length >= 3 && parts[2].matches("\\d+")) {
                data = Short.parseShort(parts[2]);
            } else if (parts[0].contains(":")) {
                data = Short.parseShort(parts[0].split(":")[1]);
            }
            int amount = 1;
            if (parts.length >= 2) {
                try { amount = Integer.parseInt(parts[1]); } catch (NumberFormatException ignored) {}
            }
            return new ItemStack(mat, Math.max(1, amount), data);
        } catch (Exception e) {
            return new ItemStack(Material.STONE);
        }
    }

    private static ItemStack generateCommandIcon(CrateReward reward) {
        ItemStack icon;
        String cmdStr = reward.getCommands().toString().toLowerCase(Locale.ROOT);
        if (cmdStr.contains("eco") || cmdStr.contains("money")) icon = new ItemStack(Material.GOLD_INGOT);
        else if (cmdStr.contains("rank") || cmdStr.contains("redeem")) icon = new ItemStack(Material.NAME_TAG);
        else if (cmdStr.contains("key") || cmdStr.contains("keyall")) {
            icon = new ItemStack(Material.TRIPWIRE_HOOK);
            addGlow(icon);
        } else if (cmdStr.contains("kit") || cmdStr.contains("kittoken")) icon = new ItemStack(Material.MAGMA_CREAM);
        else if (cmdStr.contains("pet give")) icon = resolvePetCommandIcon(reward);
        else if (cmdStr.contains("money_pouch")) icon = new ItemStack(Material.ENDER_CHEST);
        else if (cmdStr.contains("set_")) icon = new ItemStack(Material.DIAMOND_CHESTPLATE);
        else if (cmdStr.contains("book_")) icon = new ItemStack(Material.ENCHANTED_BOOK);
        else if (cmdStr.contains("sword") || cmdStr.contains("damagesword")) icon = new ItemStack(Material.DIAMOND_SWORD);
        else if (cmdStr.contains("cleave") || cmdStr.contains("fury") || cmdStr.contains("damageaxe")) icon = new ItemStack(Material.DIAMOND_AXE);
        else if (cmdStr.contains("web")) icon = new ItemStack(Material.WEB);
        else if (cmdStr.contains("flare") || cmdStr.contains("supplysignal")) icon = new ItemStack(Material.REDSTONE_TORCH_ON);
        else if (cmdStr.contains("mobcoin")) icon = new ItemStack(Material.GOLD_NUGGET);
        else if (cmdStr.contains("vault_unlocker")) icon = new ItemStack(Material.PAPER);
        else if (cmdStr.contains("stattrak")) icon = new ItemStack(Material.NAME_TAG);
        else if (cmdStr.contains("enchant_removal") || cmdStr.contains("ceremoval") || cmdStr.contains("disenchant"))
            icon = new ItemStack(Material.PAPER);
        else if (cmdStr.contains("rename")) icon = new ItemStack(Material.PAPER);
        else if (cmdStr.contains("apexpass") || cmdStr.contains("pass")) icon = new ItemStack(Material.BLAZE_ROD);
        else icon = new ItemStack(Material.CHEST);

        if (reward.getChance() < 5.0) addGlow(icon);
        return icon;
    }

    /** Real pet skull (baked skin) instead of a blank Steve head. */
    private static ItemStack resolvePetCommandIcon(CrateReward reward) {
        PetManager pets = ApexCore.getInstance().getPetManager();
        if (pets != null && reward.getCommands() != null) {
            for (String cmd : reward.getCommands()) {
                if (cmd == null) continue;
                String lower = cmd.trim().toLowerCase(Locale.ROOT);
                if (!lower.startsWith("pet give ")) continue;
                String[] parts = lower.split("\\s+");
                if (parts.length < 4) continue;
                try {
                    PetType type = PetType.valueOf(parts[3].toUpperCase(Locale.ROOT));
                    int level = parts.length >= 5 ? Integer.parseInt(parts[4]) : 1;
                    return pets.createPetItem(type, Math.max(1, level));
                } catch (Exception ignored) {
                }
            }
        }
        return new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
    }

    private static void addGlow(ItemStack item) {
        if (item == null) return;
        ItemStack skullProfileSource = item.getType() == Material.SKULL_ITEM ? item.clone() : null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        meta.addEnchant(Enchantment.DURABILITY, 1, true);
        try {
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        } catch (Throwable ignored) {}
        if (skullProfileSource != null && meta instanceof SkullMeta
                && skullProfileSource.getItemMeta() instanceof SkullMeta) {
            SkullTextureUtil.copyProfile((SkullMeta) skullProfileSource.getItemMeta(), (SkullMeta) meta);
        }
        item.setItemMeta(meta);
    }

    private static ItemStack simpleItem(Material mat, String displayName, String... lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        meta.setDisplayName(color(displayName));
        if (lore != null && lore.length > 0) {
            List<String> out = new ArrayList<>();
            for (String line : lore) out.add(color(line));
            meta.setLore(out);
        }
        it.setItemMeta(meta);
        return it;
    }

    private static boolean isRandomSetPieceReward(CrateReward reward) {
        return resolveRandomSetBonus(reward) != null;
    }

    private static boolean isSeasonalSpecialPieceReward(CrateReward reward) {
        if (reward == null || reward.getCommands() == null) return false;
        for (String cmd : reward.getCommands()) {
            if (cmd == null) continue;
            String lower = cmd.toLowerCase(Locale.ROOT);
            if (lower.contains("giveitem spring_piece") || lower.contains("giveitem easter_piece")) {
                return true;
            }
        }
        return false;
    }

    private static ParsedKeyGrant parseCrateKeyCommand(String cmd) {
        if (cmd == null) return null;
        String[] parts = cmd.trim().split("\\s+");
        if (parts.length < 2) return null;
        String crateId = null;
        int amount = 1;
        String a0 = parts[0].toLowerCase(Locale.ROOT);
        if ("keyall".equals(a0)) {
            crateId = parts[1];
            if (parts.length >= 3) amount = parseIntSafe(parts[2], 1);
        } else if ("crate".equals(a0) && parts.length >= 3) {
            String a1 = parts[1].toLowerCase(Locale.ROOT);
            if ("keyall".equals(a1)) {
                crateId = parts[2];
                if (parts.length >= 4) amount = parseIntSafe(parts[3], 1);
            } else if ("key".equals(a1) && parts.length >= 4) {
                crateId = parts[3];
                if (parts.length >= 5) amount = parseIntSafe(parts[4], 1);
            }
        }
        if (crateId == null || crateId.isEmpty() || "%player%".equalsIgnoreCase(crateId)) {
            return null;
        }
        return new ParsedKeyGrant(crateId, Math.max(1, amount));
    }

    private static int parseIntSafe(String raw, int fallback) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String crateKeyLabel(String crateId) {
        CrateManager cm = ApexCore.getInstance().getCrateManager();
        if (cm != null) {
            Crate crate = cm.getCrate(crateId);
            if (crate != null && crate.getKeyItem() != null && crate.getKeyItem().hasItemMeta()
                    && crate.getKeyItem().getItemMeta().hasDisplayName()) {
                return ChatColor.stripColor(crate.getKeyItem().getItemMeta().getDisplayName());
            }
            if (crate != null && crate.getDisplayName() != null) {
                return ChatColor.stripColor(crate.getDisplayName()) + " Key";
            }
        }
        return crateId;
    }

    private static final class ParsedKeyGrant {
        private final String crateId;
        private final int amount;

        private ParsedKeyGrant(String crateId, int amount) {
            this.crateId = crateId;
            this.amount = amount;
        }
    }

    private static SetBonus resolveRandomSetBonus(CrateReward reward) {
        if (reward == null || reward.getCommands() == null) return null;
        for (String cmd : reward.getCommands()) {
            SetBonus set = SetBonus.fromRandomSetCommand(cmd);
            if (set != null) return set;
        }
        return null;
    }

    private static Enchantment getEnchantment(String name) {
        name = name.toLowerCase(Locale.ROOT);
        switch (name) {
            case "sharpness": return Enchantment.DAMAGE_ALL;
            case "protection": return Enchantment.PROTECTION_ENVIRONMENTAL;
            case "fire_protection": return Enchantment.PROTECTION_FIRE;
            case "feather_falling": return Enchantment.PROTECTION_FALL;
            case "blast_protection": return Enchantment.PROTECTION_EXPLOSIONS;
            case "projectile_protection": return Enchantment.PROTECTION_PROJECTILE;
            case "respiration": return Enchantment.OXYGEN;
            case "aqua_affinity": return Enchantment.WATER_WORKER;
            case "thorns": return Enchantment.THORNS;
            case "unbreaking": return Enchantment.DURABILITY;
            case "efficiency": return Enchantment.DIG_SPEED;
            case "silk_touch": return Enchantment.SILK_TOUCH;
            case "fortune": return Enchantment.LOOT_BONUS_BLOCKS;
            case "power": return Enchantment.ARROW_DAMAGE;
            case "punch": return Enchantment.ARROW_KNOCKBACK;
            case "flame": return Enchantment.ARROW_FIRE;
            case "infinity":
            case "infinite": return Enchantment.ARROW_INFINITE;
            case "luck":
            case "luck_of_the_sea": return Enchantment.LUCK;
            case "lure": return Enchantment.LURE;
            case "depth_strider": return Enchantment.DEPTH_STRIDER;
            case "fire_aspect": return Enchantment.FIRE_ASPECT;
            case "looting": return Enchantment.LOOT_BONUS_MOBS;
            case "knockback": return Enchantment.KNOCKBACK;
            default: return Enchantment.getByName(name.toUpperCase(Locale.ROOT));
        }
    }

    private static String truncateTitle(String title) {
        if (title == null) return "Preview";
        String plain = ChatColor.stripColor(title);
        if (plain == null) plain = title;
        if (plain.length() <= MAX_TITLE_PLAIN_LENGTH) return title;
        // Rebuild a short plain title when the colored one is too long for 1.8.
        String shortPlain = plain.substring(0, Math.max(3, MAX_TITLE_PLAIN_LENGTH - 1)) + "...";
        return color("&f&lPREVIEW &8» &f" + shortPlain.replace("PREVIEW » ", "").trim());
    }

    private static String stripToPlain(String s) {
        if (s == null) return "Crate";
        String plain = ChatColor.stripColor(s);
        return plain != null && !plain.isEmpty() ? plain : "Crate";
    }

    private static String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    public static final class PreviewHolder implements InventoryHolder {
        private final String crateId;
        private final int page;
        private Inventory inventory;

        PreviewHolder(String crateId, int page) {
            this.crateId = crateId;
            this.page = page;
        }

        public String getCrateId() { return crateId; }
        public int getPage() { return page; }

        @Override
        public Inventory getInventory() { return inventory; }

        void bind(Inventory inventory) { this.inventory = inventory; }
    }
}
