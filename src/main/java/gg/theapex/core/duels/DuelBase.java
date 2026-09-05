package gg.theapex.core.duels;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.DuelKitManager;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.util.*;
import java.util.Locale;

public class DuelBase {
    private final List<Player> players;
    private final List<Player> alivePlayers;
    private final Location spawnLocation;
    private final DuelPreviewInventory opponentPreview;
    private boolean lost = false;
    private String kitId = DuelKitManager.DEFAULT_TOURNAMENT_KIT;

    private final Map<UUID, ItemStack[]>              savedContents = new HashMap<>();
    private final Map<UUID, ItemStack[]>              savedArmor    = new HashMap<>();
    private final Map<UUID, Collection<PotionEffect>> savedEffects  = new HashMap<>();

    public DuelBase(Player player, Location spawnLocation) {
        this.players = new ArrayList<>();
        this.players.add(player);
        this.alivePlayers = new ArrayList<>();
        this.alivePlayers.add(player);
        this.opponentPreview = new DuelPreviewInventory(player);
        this.spawnLocation = spawnLocation;
    }

    /**
     * Deep-clones inventory + armor + effects before the duel starts.
     * Called once in prepareDuelists(), BEFORE im.saveInventoryOnly().
     */
    public void saveState() {
        for (Player p : players) {
            savedContents.put(p.getUniqueId(), deepClone(p.getInventory().getContents()));
            savedArmor.put(p.getUniqueId(),    deepClone(p.getInventory().getArmorContents()));
            savedEffects.put(p.getUniqueId(),  new ArrayList<>(p.getActivePotionEffects()));
        }
    }

    /** @deprecated Use saveState() */
    public void saveInventories() { saveState(); }

    /**
     * Applies kit loadout to all players in this base.
     * No-op for OWN_ITEMS — player keeps their own items.
     * 1v1 duels also get practice Web x32 (tournaments use DuelKitManager directly).
     */
    public void applyKit() {
        ApexCore core = ApexCore.getInstance();
        if (core == null || core.getDuelKitManager().isOwnItems(kitId)) return;
        for (Player p : players) {
            core.getDuelKitManager().applyTo(p, kitId);
            givePracticeWebs(core, p);
        }
    }

    /** Named combat Web stack for trap practice — hotbar first; packed kits use slot 7. */
    private static void givePracticeWebs(ApexCore core, Player player) {
        if (player == null || !player.isOnline()) return;
        if (core.getItemManager() == null) return;
        ItemStack webs = core.getItemManager().getCombatWeb(32);
        if (webs == null) return;

        ItemStack[] contents = player.getInventory().getContents();
        int slot = -1;
        for (int i = 0; i < 9; i++) {
            if (contents[i] == null) {
                slot = i;
                break;
            }
        }
        if (slot < 0) {
            slot = 7; // NoDebuff fills every slot — one splash heal for practice webs
        }
        player.getInventory().setItem(slot, webs);
        player.updateInventory();
    }

    /**
     * Removes the pre-duel snapshot so {@link #restoreState} is a no-op.
     *
     * @param out length-2 array; {@code out[0]} contents, {@code out[1]} armor (either may be null)
     * @return true if a contents or armor snapshot existed
     */
    public boolean takeSavedLoadout(UUID uuid, ItemStack[][] out) {
        if (uuid == null || out == null || out.length < 2) return false;
        out[0] = savedContents.remove(uuid);
        out[1] = savedArmor.remove(uuid);
        savedEffects.remove(uuid);
        return out[0] != null || out[1] != null;
    }

    /**
     * Restores inventory + armor + effects for a single player.
     * Called from DuelArena.leave() for participants.
     * No-op once {@link #takeSavedLoadout} has consumed the snapshot.
     */
    public void restoreState(Player p) {
        if (!p.isOnline()) return;

        UUID id = p.getUniqueId();
        if (!savedContents.containsKey(id) && !savedArmor.containsKey(id)) return;

        ItemStack[] contents = savedContents.get(id);
        ItemStack[] armor    = savedArmor.get(id);

        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[4]);

        if (contents != null) p.getInventory().setContents(deepClone(contents));
        if (armor    != null) p.getInventory().setArmorContents(deepClone(armor));
        p.updateInventory();

        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
        Collection<PotionEffect> effects = savedEffects.get(id);
        if (effects != null) effects.forEach(p::addPotionEffect);
    }

    /** Restores all players in this base (used on abort/forcestop). */
    public void restoreAll() {
        players.forEach(this::restoreState);
    }

    public void removePlayer(Player player) {
        if (player == null) return;
        players.remove(player);
        alivePlayers.remove(player);
    }

    // ── Internal ──────────────────────────────────────────────────────────────

    private ItemStack[] deepClone(ItemStack[] original) {
        if (original == null) return new ItemStack[0];
        ItemStack[] copy = new ItemStack[original.length];
        for (int i = 0; i < original.length; i++) {
            copy[i] = (original[i] != null) ? original[i].clone() : null;
        }
        return copy;
    }

    // ── Getters / Setters ─────────────────────────────────────────────────────

    public String getKitId()              { return kitId; }
    public void setKitId(String kitId)    { this.kitId = kitId == null ? DuelKitManager.DEFAULT_TOURNAMENT_KIT : kitId; }

    /** @deprecated Use {@link #getKitId()} */
    public DuelKit getKit() {
        DuelKit k = DuelKitManager.enumFromId(kitId);
        return k != null ? k : DuelKit.OWN_ITEMS;
    }

    /** @deprecated Use {@link #setKitId(String)} */
    public void setKit(DuelKit kit) {
        this.kitId = kit == null ? DuelKitManager.DEFAULT_TOURNAMENT_KIT : kit.name().toLowerCase(Locale.ROOT);
    }

    public Player getPlayer()             { return players.isEmpty() ? null : players.get(0); }
    public List<Player> getPlayers()      { return players; }
    public List<Player> getAlivePlayers() { return alivePlayers; }
    public Location getSpawnLocation()    { return spawnLocation; }
    public DuelPreviewInventory getOpponentPreview() { return opponentPreview; }
    public boolean isLost()               { return lost; }
    public void setLost(boolean lost)     { this.lost = lost; }

    public void kill(Player player) {
        alivePlayers.remove(player);
        if (alivePlayers.isEmpty()) setLost(true);
    }
}
