package gg.theapex.core.utils;

import de.tr7zw.changeme.nbtapi.NBTItem;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Internal item markers used to live in dark/black lore ({@code apex_lucky},
 * {@code Crate Info / From:}, {@code SpecialPotion:...}, etc.). Those lines are
 * stripped from the tooltip; the same data is kept on NBT so behaviour is unchanged.
 */
public final class HiddenItemLore {

    public static final String NBT_LUCKY = "apex_lucky";
    public static final String NBT_JACKPOT = "apex_jackpot";

    private HiddenItemLore() {}

    public static void sanitizePlayer(Player player) {
        if (player == null) return;
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack original = inv.getItem(i);
            ItemStack cleaned = sanitize(original);
            if (cleaned != original) inv.setItem(i, cleaned);
        }
        ItemStack[] armor = inv.getArmorContents();
        boolean armorChanged = false;
        for (int i = 0; i < armor.length; i++) {
            ItemStack cleaned = sanitize(armor[i]);
            if (cleaned != armor[i]) {
                armor[i] = cleaned;
                armorChanged = true;
            }
        }
        if (armorChanged) inv.setArmorContents(armor);
        Inventory ender = player.getEnderChest();
        if (ender != null) {
            sanitizeInventory(ender);
        }
    }

    public static void sanitizeInventory(Inventory inventory) {
        if (inventory == null) return;
        for (int i = 0; i < inventory.getSize(); i++) {
            ItemStack original = inventory.getItem(i);
            ItemStack cleaned = sanitize(original);
            if (cleaned != original) inventory.setItem(i, cleaned);
        }
    }

    public static ItemStack sanitize(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return item;
        item = restyleSupplyArmorName(item);
        item = CustomEnchantUtil.stripRetired(item);
        if (!item.hasItemMeta() || item.getItemMeta() == null || !item.getItemMeta().hasLore()) {
            return CustomEnchantUtil.refreshGearLore(item);
        }

        List<String> lore = item.getItemMeta().getLore();
        if (lore == null || lore.isEmpty()) return CustomEnchantUtil.refreshGearLore(item);

        boolean lucky = false;
        boolean jackpot = false;
        boolean hasSpecialPotionNbt = false;
        boolean hasLoadoutNbt = false;
        boolean hasTagNbt = false;
        boolean hasVaultNbt = false;
        boolean hasSetBoxNbt = false;
        try {
            NBTItem nbt = new NBTItem(item);
            lucky = nbt.hasKey(NBT_LUCKY) && nbt.getBoolean(NBT_LUCKY);
            jackpot = nbt.hasKey(NBT_JACKPOT) && nbt.getBoolean(NBT_JACKPOT);
            String type = nbt.hasKey("apex_item_type") ? nbt.getString("apex_item_type") : "";
            if ("special_potion".equalsIgnoreCase(type)) hasSpecialPotionNbt = true;
            if ("loadout_voucher".equalsIgnoreCase(type)) hasLoadoutNbt = true;
            if ("tag_voucher".equalsIgnoreCase(type)) hasTagNbt = true;
            if ("vault_unlocker".equalsIgnoreCase(type)) hasVaultNbt = true;
            if ("special_set_box".equalsIgnoreCase(type)) hasSetBoxNbt = true;
        } catch (Exception ignored) {}

        String loreTagId = null;
        String loreVoucherId = null;
        String loreSetBox = null;
        boolean lorePotionHyper = false;
        boolean loreVault = false;
        boolean foundLucky = lucky;
        boolean foundJackpot = jackpot;

        List<String> cleaned = new ArrayList<String>(lore.size());
        boolean changed = false;
        for (int i = 0; i < lore.size(); i++) {
            String line = lore.get(i);
            String plain = ChatColor.stripColor(line).trim();
            String lower = plain.toLowerCase(Locale.ENGLISH);

            if ("apex_lucky".equals(lower)) {
                foundLucky = true;
                changed = true;
                continue;
            }
            if ("apex_jackpot".equals(lower)) {
                foundJackpot = true;
                changed = true;
                continue;
            }
            if ("crate info".equals(lower)) {
                changed = true;
                if (i + 1 < lore.size()) {
                    String next = ChatColor.stripColor(lore.get(i + 1)).trim();
                    if (next.toLowerCase(Locale.ENGLISH).startsWith("from:")) i++;
                }
                continue;
            }
            if ("supply cache".equals(lower)) {
                changed = true;
                continue;
            }
            if ("outpost reward".equals(lower)) {
                changed = true;
                if (i + 1 < lore.size()) {
                    String next = ChatColor.stripColor(lore.get(i + 1)).trim();
                    if (next.toLowerCase(Locale.ENGLISH).startsWith("rarity:")) i++;
                }
                continue;
            }
            if (lower.startsWith("securetxid:")) {
                changed = true;
                continue;
            }
            if (lower.startsWith("specialpotion:hyper")) {
                lorePotionHyper = true;
                changed = true;
                continue;
            }
            if (lower.startsWith("specialpotion:") && hasSpecialPotionNbt) {
                changed = true;
                continue;
            }
            if (lower.startsWith("loadoutvoucher:")) {
                loreVoucherId = plain.substring("LoadoutVoucher:".length()).trim().toLowerCase(Locale.ENGLISH);
                changed = true;
                continue;
            }
            if (lower.startsWith("tagvoucher:")) {
                loreTagId = plain.substring("TagVoucher:".length()).trim().toLowerCase(Locale.ENGLISH);
                changed = true;
                continue;
            }
            if (lower.startsWith("vaultunlocker:")) {
                loreVault = true;
                changed = true;
                continue;
            }
            if (lower.startsWith("specialsetbox:")) {
                loreSetBox = plain.substring("SpecialSetBox:".length()).trim();
                changed = true;
                continue;
            }
            cleaned.add(line);
        }

        if (!changed) return CustomEnchantUtil.refreshGearLore(item);

        boolean writeNbt = foundLucky || foundJackpot || lorePotionHyper
                || (loreVoucherId != null && !loreVoucherId.isEmpty() && !hasLoadoutNbt)
                || (loreTagId != null && !loreTagId.isEmpty() && !hasTagNbt)
                || (loreVault && !hasVaultNbt)
                || (loreSetBox != null && !loreSetBox.isEmpty() && !hasSetBoxNbt);

        if (writeNbt) {
            try {
                NBTItem nbt = new NBTItem(item);
                if (foundLucky) nbt.setBoolean(NBT_LUCKY, true);
                if (foundJackpot) nbt.setBoolean(NBT_JACKPOT, true);
                if (lorePotionHyper && !hasSpecialPotionNbt) {
                    nbt.setString("apex_item_type", "special_potion");
                    nbt.setString("apex_special_potion", "apex_stim");
                }
                if (loreVoucherId != null && !loreVoucherId.isEmpty() && !hasLoadoutNbt) {
                    nbt.setString("apex_item_type", "loadout_voucher");
                    nbt.setString("apex_voucher_id", loreVoucherId);
                    nbt.setString("apex_voucher_kit", loreVoucherId);
                }
                if (loreTagId != null && !loreTagId.isEmpty() && !hasTagNbt) {
                    nbt.setString("apex_item_type", "tag_voucher");
                    nbt.setString("apex_tag_id", loreTagId);
                }
                if (loreVault && !hasVaultNbt) {
                    nbt.setString("apex_item_type", "vault_unlocker");
                    nbt.setInteger("apex_vault_unlock_amount", 1);
                }
                if (loreSetBox != null && !loreSetBox.isEmpty() && !hasSetBoxNbt) {
                    String[] parts = loreSetBox.split(":");
                    if (parts.length == 3) {
                        nbt.setString("apex_item_type", "special_set_box");
                        nbt.setString("apex_set_box_name", parts[0].toLowerCase(Locale.ENGLISH));
                        try {
                            nbt.setInteger("apex_set_box_prot", Integer.parseInt(parts[1]));
                            nbt.setInteger("apex_set_box_unb", Integer.parseInt(parts[2]));
                        } catch (NumberFormatException ignored) {}
                    }
                }
                item = nbt.getItem();
            } catch (Exception ignored) {}
        }

        while (!cleaned.isEmpty() && ChatColor.stripColor(cleaned.get(cleaned.size() - 1)).trim().isEmpty()) {
            cleaned.remove(cleaned.size() - 1);
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return CustomEnchantUtil.refreshGearLore(item);
        meta.setLore(cleaned.isEmpty() ? null : cleaned);
        item.setItemMeta(meta);
        return CustomEnchantUtil.refreshGearLore(item);
    }

    public static boolean isLucky(ItemStack item) {
        if (item == null) return false;
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey(NBT_LUCKY) && nbt.getBoolean(NBT_LUCKY)) return true;
        } catch (Exception ignored) {}
        return hasLoreLine(item, "apex_lucky");
    }

    public static boolean isJackpot(ItemStack item) {
        if (item == null) return false;
        try {
            NBTItem nbt = new NBTItem(item);
            if (nbt.hasKey(NBT_JACKPOT) && nbt.getBoolean(NBT_JACKPOT)) return true;
        } catch (Exception ignored) {}
        return hasLoreLine(item, "apex_jackpot");
    }

    public static ItemStack tagLucky(ItemStack item, boolean lucky, boolean jackpot) {
        if (item == null || !lucky) return item;
        try {
            NBTItem nbt = new NBTItem(item);
            nbt.setBoolean(NBT_LUCKY, true);
            if (jackpot) nbt.setBoolean(NBT_JACKPOT, true);
            item = nbt.getItem();
        } catch (Exception ignored) {}
        return sanitize(item);
    }

    /**
     * Supply-cache diamond was briefly named {@code P# Supply Helmet} or
     * {@code Legendary Loot}. Fold those back to {@code Supply Helmet} etc.
     */
    private static ItemStack restyleSupplyArmorName(ItemStack item) {
        String piece = supplyArmorLabel(item.getType());
        if (piece == null) return item;
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasDisplayName()) return item;
        String plain = ChatColor.stripColor(meta.getDisplayName()).trim();
        if (!shouldRestyleSupplyArmorName(plain)) return item;
        ItemStack copy = item.clone();
        ItemMeta copyMeta = copy.getItemMeta();
        if (copyMeta == null) return item;
        copyMeta.setDisplayName(ChatColor.translateAlternateColorCodes('&', "&bSupply " + piece));
        copy.setItemMeta(copyMeta);
        return copy;
    }

    private static boolean shouldRestyleSupplyArmorName(String plain) {
        String lower = plain.toLowerCase(Locale.ENGLISH);
        if ("legendary loot".equals(lower)) return true;
        return plain.matches("(?i)P\\d+\\s+Supply\\s+(Helmet|Chestplate|Leggings|Boots)");
    }

    private static String supplyArmorLabel(Material type) {
        if (type == Material.DIAMOND_HELMET) return "Helmet";
        if (type == Material.DIAMOND_CHESTPLATE) return "Chestplate";
        if (type == Material.DIAMOND_LEGGINGS) return "Leggings";
        if (type == Material.DIAMOND_BOOTS) return "Boots";
        return null;
    }

    private static boolean hasLoreLine(ItemStack item, String plainTarget) {
        if (item == null || !item.hasItemMeta() || item.getItemMeta() == null || !item.getItemMeta().hasLore()) {
            return false;
        }
        for (String line : item.getItemMeta().getLore()) {
            if (plainTarget.equalsIgnoreCase(ChatColor.stripColor(line).trim())) return true;
        }
        return false;
    }
}
