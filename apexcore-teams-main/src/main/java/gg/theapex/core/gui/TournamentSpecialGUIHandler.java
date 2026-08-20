package gg.theapex.core.gui;

import gg.theapex.core.ApexCore;
import gg.theapex.core.managers.TournamentManager;
import gg.theapex.core.tournament.TournamentMessages;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class TournamentSpecialGUIHandler implements Listener {

    private final ApexCore plugin;
    private final TournamentManager tm;
    private final Map<UUID, PendingInput> pendingInputs = new HashMap<>();

    private static final class PendingInput {
        final int teamIndex;
        final int memberIndex;

        PendingInput(int teamIndex, int memberIndex) {
            this.teamIndex = teamIndex;
            this.memberIndex = memberIndex;
        }
    }

    public TournamentSpecialGUIHandler(ApexCore plugin) {
        this.plugin = plugin;
        this.tm = plugin.getTournamentManager();
    }

    public void open(Player player) {
        pendingInputs.remove(player.getUniqueId());
        new TournamentSpecialGUI(plugin).open(player);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!(holder instanceof TournamentSpecialGUI) && !(holder instanceof TournamentSpecialTeamGUI)) return;

        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();
        int topSize = event.getView().getTopInventory().getSize();
        if (slot < 0 || slot >= topSize) return;

        if (holder instanceof TournamentSpecialGUI) {
            handleHubClick(player, (TournamentSpecialGUI) holder, slot, event.getClick(), event.isShiftClick());
            return;
        }

        handleTeamClick(player, (TournamentSpecialTeamGUI) holder, slot, event.getClick());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!(holder instanceof TournamentSpecialGUI) && !(holder instanceof TournamentSpecialTeamGUI)) return;
        int topSize = event.getView().getTopInventory().getSize();
        for (int slot : event.getRawSlots()) {
            if (slot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private void handleHubClick(Player player, TournamentSpecialGUI gui, int slot, ClickType click, boolean shift) {
        Integer teamIndex = gui.getTeamAtSlot(slot);
        if (teamIndex != null) {
            if (shift) {
                tm.clearSpecialTeam(teamIndex);
                TournamentMessages.send(player, "&cCleared &fTeam " + teamIndex + "&c.");
                gui.render(player);
                player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 0.8f);
                return;
            }
            new TournamentSpecialTeamGUI(plugin, teamIndex).open(player);
            return;
        }

        if (slot == 45) {
            plugin.getTournamentArenaGUIHandler().open(player);
            return;
        }
        if (slot == 47) {
            plugin.getTournamentKitEditorGUIHandler().openList(player);
            return;
        }
        if (slot == 49) {
            if (tm.countCompleteSpecialTeams() < tm.getSpecialTeamCount()) {
                TournamentMessages.send(player, "&cFill all &f" + tm.getSpecialTeamCount() + " &cteams before starting.");
                player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 0.8f);
                gui.render(player);
                return;
            }
            player.closeInventory();
            tm.startSpecialTournament(player);
            return;
        }
        if (slot == 51) {
            player.closeInventory();
            tm.resumeSpecialTournament(player);
            return;
        }
        if (slot == 53 || click == ClickType.DROP) {
            player.closeInventory();
        }
    }

    private void handleTeamClick(Player player, TournamentSpecialTeamGUI gui, int slot, ClickType click) {
        if (slot == 18 || slot == 26) {
            new TournamentSpecialGUI(plugin).open(player);
            return;
        }
        if (slot == 22) {
            tm.clearSpecialTeam(gui.getTeamIndex());
            TournamentMessages.send(player, "&cCleared &fTeam " + gui.getTeamIndex() + "&c.");
            gui.render(player);
            player.playSound(player.getLocation(), Sound.VILLAGER_NO, 1f, 0.8f);
            return;
        }

        Integer memberIndex = gui.getMemberAtSlot(slot);
        if (memberIndex == null) return;

        if (click == ClickType.RIGHT || click == ClickType.SHIFT_RIGHT) {
            tm.setSpecialTeamMember(gui.getTeamIndex(), memberIndex, "");
            TournamentMessages.send(player, "&7Cleared player slot &f" + (memberIndex + 1) + "&7.");
            gui.render(player);
            return;
        }

        pendingInputs.put(player.getUniqueId(), new PendingInput(gui.getTeamIndex(), memberIndex));
        player.closeInventory();
        TournamentMessages.send(player, "&7Type the IGN for &fTeam " + gui.getTeamIndex() + " Player " + (memberIndex + 1) + "&7.");
        TournamentMessages.send(player, "&8Type &fcancel &8to abort. Only letters, numbers and underscores are allowed.");
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        final Player player = event.getPlayer();
        final PendingInput input = pendingInputs.remove(player.getUniqueId());
        if (input == null) return;

        event.setCancelled(true);
        final String raw = event.getMessage() == null ? "" : event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (raw.equalsIgnoreCase("cancel")) {
                    TournamentMessages.send(player, "&7APEX x PURE team input cancelled.");
                    new TournamentSpecialTeamGUI(plugin, input.teamIndex).open(player);
                    return;
                }
                if (!TournamentManager.isValidSpecialIgn(raw)) {
                    TournamentMessages.send(player, "&cInvalid IGN. Use 3-16 letters, numbers or underscores only.");
                    pendingInputs.put(player.getUniqueId(), input);
                    TournamentMessages.send(player, "&7Type a valid IGN now, or &fcancel&7.");
                    return;
                }
                tm.setSpecialTeamMember(input.teamIndex, input.memberIndex, raw);
                TournamentMessages.send(player, "&aSet &fTeam " + input.teamIndex + " Player " + (input.memberIndex + 1)
                        + " &ato &f" + raw + "&a.");
                new TournamentSpecialTeamGUI(plugin, input.teamIndex).open(player);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingInputs.remove(event.getPlayer().getUniqueId());
    }
}
