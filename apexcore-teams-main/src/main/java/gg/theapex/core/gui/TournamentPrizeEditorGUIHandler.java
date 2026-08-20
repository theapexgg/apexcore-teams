package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.tournament.TournamentMessages;
import gg.theapex.core.tournament.TournamentPrizePreset;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class TournamentPrizeEditorGUIHandler implements Listener {

    private static final long CONFIRM_MS = 30_000L;

    private final ApexCore plugin;
    private final TournamentManager tournamentManager;

    private final Map<UUID, String> pendingDelete = new HashMap<>();
    private final Map<UUID, Long> pendingDeleteExpiry = new HashMap<>();
    private final Set<UUID> awaitingPresetId = new HashSet<>();
    private final Map<UUID, String> awaitingDisplayName = new HashMap<>();
    private final Map<UUID, EditPrompt> awaitingLines = new HashMap<>();

    private static final class EditPrompt {
        final String prizeKey;
        final String tier;

        EditPrompt(String prizeKey, String tier) {
            this.prizeKey = prizeKey;
            this.tier = tier;
        }
    }

    public TournamentPrizeEditorGUIHandler(ApexCore plugin) {
        this.plugin = plugin;
        this.tournamentManager = plugin.getTournamentManager();
    }

    public void openList(Player player) {
        clearChatState(player.getUniqueId());
        new TournamentPrizeEditorGUI(plugin).openList(player);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!(holder instanceof TournamentPrizeEditorGUI)) return;

        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        TournamentPrizeEditorGUI gui = (TournamentPrizeEditorGUI) holder;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;

        if (gui.isEditMode()) {
            handleEditClick(player, gui, slot);
            return;
        }

        if (slot == 45 && gui.prevPage()) {
            gui.renderList(player);
            return;
        }
        if (slot == 53 && gui.nextPage()) {
            gui.renderList(player);
            return;
        }
        if (slot == 49) {
            awaitingPresetId.add(player.getUniqueId());
            player.closeInventory();
            TournamentMessages.send(player, "&7Type a new prize preset id in chat &8(e.g. &fsaturday-2v2&8).");
            return;
        }

        String key = gui.getPrizeAtSlot(slot);
        if (key != null) {
            gui.openEdit(player, key);
        }
    }

    private void handleEditClick(Player player, TournamentPrizeEditorGUI gui, int slot) {
        String key = gui.getEditingKey();
        if (key == null) return;

        if (slot == 40) {
            gui.openList(player);
            return;
        }
        if (slot == 4) {
            awaitingDisplayName.put(player.getUniqueId(), key);
            player.closeInventory();
            TournamentMessages.send(player, "&7Type the display name for &f" + key + "&7.");
            return;
        }
        if (slot == 20) {
            promptLines(player, key, "first");
            return;
        }
        if (slot == 22) {
            promptLines(player, key, "second");
            return;
        }
        if (slot == 24) {
            promptLines(player, key, "third");
            return;
        }
        if (slot == 49) {
            pendingDelete.put(player.getUniqueId(), key);
            pendingDeleteExpiry.put(player.getUniqueId(), System.currentTimeMillis() + CONFIRM_MS);
            player.closeInventory();
            TournamentMessages.send(player, "&cDelete preset &f" + key + "&c? Run &f/t yes &7to confirm.");
        }
    }

    private void promptLines(Player player, String key, String tier) {
        awaitingLines.put(player.getUniqueId(), new EditPrompt(key, tier));
        player.closeInventory();
        TournamentMessages.send(player, "&7Type prize lines for &f" + tier + " &7(&f" + key + "&7).");
        TournamentMessages.send(player, "&7Separate lines with &f| &7or send &fclear &7to remove.");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (awaitingPresetId.contains(uuid)) {
            event.setCancelled(true);
            String id = event.getMessage().trim().toLowerCase(Locale.ROOT).replace(' ', '-');
            if (!id.matches("[a-z0-9\\-_]+")) {
                Bukkit.getScheduler().runTask(plugin, new Runnable() {
                    @Override public void run() {
                        TournamentMessages.error(player, "Invalid id. Use letters, numbers, - or _.");
                    }
                });
                return;
            }
            awaitingPresetId.remove(uuid);
            Bukkit.getScheduler().runTask(plugin, new Runnable() {
                @Override public void run() {
                    TournamentPrizePreset preset = new TournamentPrizePreset(id);
                    preset.setDisplayName(id);
                    tournamentManager.savePrizePreset(preset);
                    TournamentMessages.send(player, "&aCreated prize preset &f" + id + "&a.");
                    new TournamentPrizeEditorGUI(plugin).openEdit(player, id);
                }
            });
            return;
        }

        if (awaitingDisplayName.containsKey(uuid)) {
            event.setCancelled(true);
            String key = awaitingDisplayName.remove(uuid);
            String name = event.getMessage().trim();
            Bukkit.getScheduler().runTask(plugin, new Runnable() {
                @Override public void run() {
                    TournamentPrizePreset preset = tournamentManager.loadPrizePreset(key);
                    preset.setDisplayName(name);
                    tournamentManager.savePrizePreset(preset);
                    TournamentMessages.send(player, "&aUpdated display name.");
                    new TournamentPrizeEditorGUI(plugin).openEdit(player, key);
                }
            });
            return;
        }

        EditPrompt prompt = awaitingLines.remove(uuid);
        if (prompt != null) {
            event.setCancelled(true);
            String raw = event.getMessage().trim();
            Bukkit.getScheduler().runTask(plugin, new Runnable() {
                @Override public void run() {
                    TournamentPrizePreset preset = tournamentManager.loadPrizePreset(prompt.prizeKey);
                    if ("clear".equalsIgnoreCase(raw)) {
                        setTierLines(preset, prompt.tier, Arrays.asList());
                    } else {
                        String[] parts = raw.split("\\|");
                        setTierLines(preset, prompt.tier, Arrays.asList(parts));
                    }
                    tournamentManager.savePrizePreset(preset);
                    TournamentMessages.send(player, "&aUpdated &f" + prompt.tier + " &aprize lines.");
                    new TournamentPrizeEditorGUI(plugin).openEdit(player, prompt.prizeKey);
                }
            });
        }
    }

    private void setTierLines(TournamentPrizePreset preset, String tier, java.util.List<String> lines) {
        if ("first".equals(tier)) preset.setFirst(lines);
        else if ("second".equals(tier)) preset.setSecond(lines);
        else if ("third".equals(tier)) preset.setThird(lines);
    }

    public boolean confirmPendingDelete(Player player) {
        UUID uuid = player.getUniqueId();
        if (!pendingDelete.containsKey(uuid)) return false;
        Long expiry = pendingDeleteExpiry.get(uuid);
        if (expiry == null || System.currentTimeMillis() > expiry) {
            pendingDelete.remove(uuid);
            pendingDeleteExpiry.remove(uuid);
            TournamentMessages.send(player, "&cDelete confirmation expired.");
            return true;
        }
        String key = pendingDelete.remove(uuid);
        pendingDeleteExpiry.remove(uuid);
        if ("default".equalsIgnoreCase(key)) {
            TournamentMessages.send(player, "&cCannot delete the default preset.");
            openList(player);
            return true;
        }
        tournamentManager.deletePrizePreset(key);
        TournamentMessages.send(player, "&aDeleted prize preset &f" + key + "&a.");
        openList(player);
        return true;
    }

    public boolean cancelPendingAction(Player player) {
        UUID uuid = player.getUniqueId();
        boolean had = pendingDelete.remove(uuid) != null;
        pendingDeleteExpiry.remove(uuid);
        awaitingPresetId.remove(uuid);
        awaitingDisplayName.remove(uuid);
        awaitingLines.remove(uuid);
        if (had) TournamentMessages.send(player, "&7Delete cancelled.");
        return had;
    }

    public boolean hasPendingAction(UUID uuid) {
        return pendingDelete.containsKey(uuid);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        clearChatState(event.getPlayer().getUniqueId());
    }

    private void clearChatState(UUID uuid) {
        awaitingPresetId.remove(uuid);
        awaitingDisplayName.remove(uuid);
        awaitingLines.remove(uuid);
    }
}
