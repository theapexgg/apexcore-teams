package gg.theapex.core.managers;

import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.BukkitSerialization;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;

/**
 * Player gifts stored as YAML string list of Base64 {@link ItemStack} arrays (usually length 1).
 * Each {@link GiftEntry} carries the real YAML line index so claiming never desyncs when some lines fail to load.
 */
public class GiftManager {

    private static final String STORED_PREFIX = "apexgift_v1|";

    private final File file;
    private FileConfiguration config;

    public GiftManager(ApexCore plugin) {
        this.file = new File(plugin.getDataFolder(), "gifts.yml");
        load();
    }

    private void load() {
        if (!file.exists()) {
            try { file.createNewFile(); } catch (IOException ignored) {}
        }
        config = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        try {
            config.save(file);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /** Wipes all pending gift inbox entries (season / map reset). */
    public void clearAllStoredGifts() {
        config = new YamlConfiguration();
        save();
    }

    /**
     * One stored package: one Base64 blob (serialized {@link ItemStack} array).
     */
    public void addGift(UUID receiver, ItemStack item) {
        addGift(receiver, item, null, null);
    }

    public void addGift(UUID receiver, ItemStack item, UUID senderUuid, String senderName) {
        if (item == null || item.getType() == Material.AIR) return;
        ItemStack put = item.clone();
        storeGiftLine(receiver, encodeStoredLine(senderUuid, senderName,
                BukkitSerialization.toBase64(new ItemStack[]{put})));
    }

    /**
     * Stores several items as a single gift (one inbox slot / one claim delivers all).
     */
    public void addGiftBundle(UUID receiver, ItemStack[] items) {
        addGiftBundle(receiver, items, null, null);
    }

    public void addGiftBundle(UUID receiver, ItemStack[] items, UUID senderUuid, String senderName) {
        if (items == null || items.length == 0) return;
        List<ItemStack> nonAir = new ArrayList<>();
        for (ItemStack it : items) {
            if (it != null && it.getType() != Material.AIR) {
                nonAir.add(it.clone());
            }
        }
        if (nonAir.isEmpty()) return;
        storeGiftLine(receiver, encodeStoredLine(senderUuid, senderName,
                BukkitSerialization.toBase64(nonAir.toArray(new ItemStack[0]))));
    }

    private void storeGiftLine(UUID receiver, String encodedLine) {
        List<String> gifts = config.getStringList(receiver.toString());
        gifts.add(encodedLine);
        config.set(receiver.toString(), gifts);
        save();
    }

    /**
     * Gifts in display order, each tagged with its YAML line index for correct removal on claim.
     * Corrupt lines are pruned from disk (reverse order) so storage stays aligned with reality.
     */
    public List<GiftEntry> listGifts(UUID receiver) {
        List<String> lines = new ArrayList<>(config.getStringList(receiver.toString()));
        List<Integer> corrupt = new ArrayList<>();

        for (int i = 0; i < lines.size(); i++) {
            StoredGiftLine stored = parseStoredLine(lines.get(i));
            if (stored == null) {
                corrupt.add(i);
                continue;
            }
            try {
                ItemStack[] arr = BukkitSerialization.itemStackArrayFromBase64(stored.itemsBase64);
                if (arr == null || arr.length == 0) {
                    corrupt.add(i);
                    continue;
                }
                boolean any = false;
                for (ItemStack st : arr) {
                    if (st != null && st.getType() != Material.AIR) {
                        any = true;
                        break;
                    }
                }
                if (!any) {
                    corrupt.add(i);
                }
            } catch (Exception ex) {
                corrupt.add(i);
            }
        }

        if (!corrupt.isEmpty()) {
            Collections.sort(corrupt, Collections.reverseOrder());
            for (int idx : corrupt) {
                lines.remove(idx);
            }
            config.set(receiver.toString(), lines);
            save();
        }

        List<GiftEntry> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            try {
                StoredGiftLine stored = parseStoredLine(lines.get(i));
                if (stored == null) continue;
                ItemStack[] arr = BukkitSerialization.itemStackArrayFromBase64(stored.itemsBase64);
                if (arr == null || arr.length == 0) continue;
                ItemStack[] clone = new ItemStack[arr.length];
                for (int j = 0; j < arr.length; j++) {
                    clone[j] = arr[j] == null ? null : arr[j].clone();
                }
                out.add(new GiftEntry(i, clone, stored.senderUuid, stored.senderName));
            } catch (Exception ignored) {}
        }
        return out;
    }

    public boolean removeGiftAtYamlIndex(UUID receiver, int yamlLineIndex) {
        List<String> gifts = config.getStringList(receiver.toString());
        if (yamlLineIndex >= 0 && yamlLineIndex < gifts.size()) {
            gifts.remove(yamlLineIndex);
            config.set(receiver.toString(), gifts);
            save();
            return true;
        }
        return false;
    }

    /** Wipes all pending gifts for one receiver. Returns how many entries were removed. */
    public int clearGiftsForReceiver(UUID receiver) {
        if (receiver == null) return 0;
        List<String> gifts = config.getStringList(receiver.toString());
        int count = gifts.size();
        if (count == 0) return 0;
        config.set(receiver.toString(), new ArrayList<String>());
        save();
        return count;
    }

    /**
     * Removes pending gift entries sent by this player from every inbox.
     * Matches sender UUID first, then sender name for older tagged lines.
     */
    public int purgeGiftsFromSender(UUID senderUuid, String senderName) {
        int removed = 0;
        boolean changed = false;
        for (String key : new HashSet<String>(config.getKeys(false))) {
            int n = purgeGiftsFromSenderForKey(key, senderUuid, senderName, false);
            if (n > 0) {
                removed += n;
                changed = true;
            }
        }
        if (changed) save();
        return removed;
    }

    public int purgeGiftsFromSenderForReceiver(UUID receiver, UUID senderUuid, String senderName) {
        if (receiver == null) return 0;
        return purgeGiftsFromSenderForKey(receiver.toString(), senderUuid, senderName, true);
    }

    private int purgeGiftsFromSenderForKey(String key, UUID senderUuid, String senderName, boolean saveNow) {
        List<String> gifts = new ArrayList<String>(config.getStringList(key));
        if (gifts.isEmpty()) return 0;

        int before = gifts.size();
        List<String> kept = new ArrayList<String>();
        for (String line : gifts) {
            StoredGiftLine stored = parseStoredLine(line);
            if (senderMatches(stored, senderUuid, senderName)) continue;
            kept.add(line);
        }
        int removed = before - kept.size();
        if (removed == 0) return 0;

        config.set(key, kept);
        if (saveNow) save();
        return removed;
    }

    private static boolean senderMatches(StoredGiftLine stored, UUID senderUuid, String senderName) {
        if (stored == null) return false;
        if (senderUuid != null && stored.senderUuid != null && senderUuid.equals(stored.senderUuid)) {
            return true;
        }
        if (senderName != null && !senderName.isEmpty() && stored.senderName != null
                && senderName.equalsIgnoreCase(stored.senderName)) {
            return true;
        }
        return false;
    }

    public GiftPurgeResult purgeMatchingItems(Predicate<ItemStack> matcher, boolean execute) {
        GiftPurgeResult result = new GiftPurgeResult();
        if (matcher == null) return result;

        for (String key : config.getKeys(false)) {
            List<String> gifts = new ArrayList<>(config.getStringList(key));
            if (gifts.isEmpty()) continue;
            result.receiversScanned++;

            boolean receiverAffected = false;
            boolean receiverChanged = false;

            for (int i = 0; i < gifts.size(); i++) {
                if (purgeGiftLine(gifts, i, matcher, execute, result)) {
                    receiverAffected = true;
                    receiverChanged = true;
                }
            }

            if (receiverAffected) result.receiversAffected++;
            if (execute && receiverChanged) {
                config.set(key, gifts);
            }
        }

        if (execute) save();
        return result;
    }

    public Set<String> getAllReceiverKeys() {
        return new HashSet<>(config.getKeys(false));
    }

    /**
     * Purges matching items from one receiver's gift inbox only.
     */
    public GiftPurgeResult purgeMatchingItemsForReceiver(UUID receiver, Predicate<ItemStack> matcher, boolean execute) {
        GiftPurgeResult result = new GiftPurgeResult();
        if (receiver == null || matcher == null) return result;

        String key = receiver.toString();
        List<String> gifts = new ArrayList<>(config.getStringList(key));
        if (gifts.isEmpty()) return result;

        result.receiversScanned = 1;
        boolean receiverChanged = false;

        for (int i = 0; i < gifts.size(); i++) {
            if (purgeGiftLine(gifts, i, matcher, execute, result)) {
                receiverChanged = true;
            }
        }

        if (receiverChanged) result.receiversAffected = 1;
        if (execute && receiverChanged) {
            config.set(key, gifts);
            save();
        }
        return result;
    }

    public static final class GiftPurgeResult {
        private int receiversScanned;
        private int receiversAffected;
        private int giftEntriesTouched;
        private int itemsRemoved;
        private int errors;

        public int getReceiversScanned() { return receiversScanned; }
        public int getReceiversAffected() { return receiversAffected; }
        public int getGiftEntriesTouched() { return giftEntriesTouched; }
        public int getItemsRemoved() { return itemsRemoved; }
        public int getErrors() { return errors; }
    }

    private boolean purgeGiftLine(List<String> gifts, int index, Predicate<ItemStack> matcher,
                                    boolean execute, GiftPurgeResult result) {
        String encoded = gifts.get(index);
        if (encoded == null || encoded.isEmpty()) return false;

        try {
            StoredGiftLine stored = parseStoredLine(encoded);
            if (stored == null) return false;

            ItemStack[] arr = BukkitSerialization.itemStackArrayFromBase64(stored.itemsBase64);
            if (arr == null || arr.length == 0) return false;

            boolean giftChanged = false;
            int removedInGift = 0;
            for (int slot = 0; slot < arr.length; slot++) {
                ItemStack item = arr[slot];
                if (item == null || item.getType() == Material.AIR) continue;
                if (!matcher.test(item)) continue;
                removedInGift += Math.max(1, item.getAmount());
                giftChanged = true;
                if (execute) arr[slot] = null;
            }

            if (!giftChanged) return false;

            result.giftEntriesTouched++;
            result.itemsRemoved += removedInGift;

            if (execute) {
                gifts.set(index, encodeStoredLine(stored.senderUuid, stored.senderName,
                        BukkitSerialization.toBase64(arr)));
            }
            return true;
        } catch (Exception ignored) {
            result.errors++;
            return false;
        }
    }

    private static String normalizeItemsBase64(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("\\s+", "");
    }

    private static String encodeStoredLine(UUID senderUuid, String senderName, String itemsBase64) {
        String uuidPart = senderUuid != null ? senderUuid.toString() : "";
        String safeName = senderName != null && !senderName.isEmpty() ? senderName : "Unknown";
        String namePart = Base64.getEncoder().encodeToString(safeName.getBytes(StandardCharsets.UTF_8));
        return STORED_PREFIX + uuidPart + "|" + namePart + "|" + normalizeItemsBase64(itemsBase64);
    }

    private static StoredGiftLine parseStoredLine(String line) {
        if (line == null || line.isEmpty()) return null;

        if (line.startsWith(STORED_PREFIX)) {
            String rest = line.substring(STORED_PREFIX.length());
            int firstSep = rest.indexOf('|');
            int secondSep = firstSep >= 0 ? rest.indexOf('|', firstSep + 1) : -1;
            if (firstSep < 0 || secondSep < 0) return null;

            String uuidPart = rest.substring(0, firstSep);
            String namePart = rest.substring(firstSep + 1, secondSep);
            String itemsPart = normalizeItemsBase64(rest.substring(secondSep + 1));
            if (itemsPart.isEmpty()) return null;

            UUID senderUuid = null;
            if (!uuidPart.isEmpty()) {
                try {
                    senderUuid = UUID.fromString(uuidPart);
                } catch (IllegalArgumentException ignored) {
                    return null;
                }
            }

            String senderName = "Unknown";
            if (!namePart.isEmpty()) {
                try {
                    senderName = new String(Base64.getDecoder().decode(namePart), StandardCharsets.UTF_8);
                } catch (IllegalArgumentException ignored) {
                    senderName = "Unknown";
                }
            }
            return new StoredGiftLine(senderUuid, senderName, itemsPart);
        }

        String legacy = normalizeItemsBase64(line);
        if (legacy.isEmpty()) return null;
        return new StoredGiftLine(null, null, legacy);
    }

    private static final class StoredGiftLine {
        private final UUID senderUuid;
        private final String senderName;
        private final String itemsBase64;

        private StoredGiftLine(UUID senderUuid, String senderName, String itemsBase64) {
            this.senderUuid = senderUuid;
            this.senderName = senderName;
            this.itemsBase64 = itemsBase64;
        }
    }

    public static final class GiftEntry {
        private final int yamlLineIndex;
        private final ItemStack[] contents;
        private final UUID senderUuid;
        private final String senderName;

        public GiftEntry(int yamlLineIndex, ItemStack[] contents) {
            this(yamlLineIndex, contents, null, null);
        }

        public GiftEntry(int yamlLineIndex, ItemStack[] contents, UUID senderUuid, String senderName) {
            this.yamlLineIndex = yamlLineIndex;
            this.contents = contents;
            this.senderUuid = senderUuid;
            this.senderName = senderName;
        }

        public int getYamlLineIndex() {
            return yamlLineIndex;
        }

        public UUID getSenderUuid() {
            return senderUuid;
        }

        public String getSenderName() {
            return senderName;
        }

        /** Best-effort sender label for inbox/admin display. */
        public String getSenderDisplayName() {
            if (senderName != null && !senderName.isEmpty() && !"Unknown".equalsIgnoreCase(senderName)) {
                return senderName;
            }
            if (senderUuid != null) {
                OfflinePlayer offline = Bukkit.getOfflinePlayer(senderUuid);
                if (offline.getName() != null && !offline.getName().isEmpty()) {
                    return offline.getName();
                }
            }
            if (senderUuid != null || (senderName != null && !senderName.isEmpty())) {
                return "Unknown";
            }
            return "Unknown sender";
        }

        public boolean hasKnownSender() {
            return senderUuid != null
                    || (senderName != null && !senderName.isEmpty() && !"Unknown".equalsIgnoreCase(senderName));
        }

        /** Defensive copy — safe to mutate for {@link org.bukkit.inventory.Inventory#addItem}. */
        public ItemStack[] getContents() {
            ItemStack[] out = new ItemStack[contents.length];
            for (int i = 0; i < contents.length; i++) {
                out[i] = contents[i] == null ? null : contents[i].clone();
            }
            return out;
        }

        /** Icon for inbox: first non-air, or chest for multi-type bundles. */
        public ItemStack getDisplayIcon() {
            int nonNull = 0;
            ItemStack first = null;
            for (ItemStack s : contents) {
                if (s != null && s.getType() != Material.AIR) {
                    nonNull++;
                    if (first == null) first = s;
                }
            }
            if (nonNull == 0) {
                return new ItemStack(Material.BARRIER);
            }
            if (nonNull == 1) {
                return first.clone();
            }
            ItemStack chest = new ItemStack(Material.CHEST);
            org.bukkit.inventory.meta.ItemMeta meta = chest.getItemMeta();
            meta.setDisplayName(org.bukkit.ChatColor.GOLD + "" + org.bukkit.ChatColor.BOLD + "Gift Bundle");
            List<String> lore = new ArrayList<>();
            lore.add(org.bukkit.ChatColor.GRAY + "Contains " + org.bukkit.ChatColor.WHITE + nonNull + org.bukkit.ChatColor.GRAY + " item types.");
            lore.add(org.bukkit.ChatColor.DARK_GRAY + "Click to claim all.");
            meta.setLore(lore);
            chest.setItemMeta(meta);
            return chest;
        }

        public int countNonEmptyTypes() {
            int n = 0;
            for (ItemStack s : contents) {
                if (s != null && s.getType() != Material.AIR) n++;
            }
            return n;
        }
    }
}
